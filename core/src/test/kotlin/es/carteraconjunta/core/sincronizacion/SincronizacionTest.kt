package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Los datos de un móvil, en memoria. */
open class DatosEnMemoria : DatosSincronizacion {
    val registros = linkedMapOf<Pair<String, String>, Registro>()
    val secretos = linkedMapOf<String, Secreto>()
    val marcas = mutableMapOf<String, MarcaDeAgua>()

    fun poner(vararg rs: Registro) = rs.forEach { registros[it.tabla to it.clave] = it }

    override fun registrosDesde(marca: MarcaDeAgua): Sequence<Registro> = registros.values.toList().asSequence()
    override fun leer(tabla: String, clave: String) = registros[tabla to clave]
    override fun marcaDeAgua(idOtro: String) = marcas[idOtro] ?: MarcaDeAgua()
    override fun secretos(): Map<String, Secreto> = secretos.toMap()
    override fun aplicar(idOtro: String, registros: List<Registro>, secretos: Map<String, Secreto>, marca: MarcaDeAgua) {
        poner(*registros.toTypedArray())
        this.secretos.putAll(secretos)
        marcas[idOtro] = marca
    }
}

/**
 * Como la app sobre Room: lee tabla a tabla mientras envía, sin una foto de toda la base de datos, y otra parte de la
 * app puede guardar algo entre una tabla y la siguiente ([entreTablas], una sola vez). [corte] es lo que devuelve
 * [corteDeEnvio].
 */
class DatosTablaATabla : DatosEnMemoria() {
    var entreTablas: (() -> Unit)? = null
    var corte: Long? = null

    override fun corteDeEnvio(): Long? = corte

    override fun registrosDesde(marca: MarcaDeAgua): Sequence<Registro> = sequence {
        for (tabla in listOf("accounts", "movements", "shared_settings")) {
            yieldAll(registros.values.filter { it.tabla == tabla }.toList())
            if (tabla == "movements") entreTablas?.also { entreTablas = null }?.invoke()
        }
    }
}

class SincronizacionTest {

    private val idA = "movil-a"
    private val idB = "movil-b"
    private val clave = ClaveEmparejamiento.de(ByteArray(32) { (it * 7).toByte() })
    private val a = DatosEnMemoria()
    private val b = DatosEnMemoria()

    private fun r(tabla: String, clave: String, t: Long, origen: String, borrado: Boolean = false, valor: String = "") =
        Registro(tabla, clave, t, origen, borrado, buildJsonObject { put("valor", valor) })

    private fun sincronizar(
        iniciaA: Boolean = true,
        maximo: Int = Limites.MAXIMO_MENSAJE,
        canales: Pair<CanalEnMemoria, CanalEnMemoria> = CanalEnMemoria.par(),
        clavesB: (String) -> ClaveEmparejamiento? = { if (it == idA) clave else null },
        esquemaA: Int = 0,
        esquemaB: Int = 0,
        appA: String = "",
        appB: String = "",
    ): Pair<Result<ResultadoSincronizacion>, Result<ResultadoSincronizacion>> {
        val sa = Sincronizacion(a, idA, maximo, esquema = esquemaA, app = appA)
        val sb = Sincronizacion(b, idB, maximo, esquema = esquemaB, app = appB)
        val clavesA: (String) -> ClaveEmparejamiento? = { if (it == idB) clave else null }
        return if (iniciaA) {
            enParalelo(canales, { sa.comoIniciador(it, clavesA) }, { sb.comoRespondedor(it, clavesB) })
        } else {
            enParalelo(canales, { sb.comoIniciador(it, clavesB) }, { sa.comoRespondedor(it, clavesA) })
                .let { (rb, ra) -> ra to rb }
        }
    }

    private fun assertIguales() {
        assertEquals(a.registros, b.registros)
        assertEquals(a.secretos, b.secretos)
    }

    @Test
    fun cambiosCruzadosLleganALosDos() {
        a.poner(r("plans", "p1", 100, idA, valor = "50 EUR"), r("accounts", "c1", 100, idA, valor = "alias A"))
        b.poner(r("plans", "p2", 200, idB, valor = "25 EUR"), r("accounts", "c1", 150, idB, valor = "alias B"))
        val (ra, rb) = sincronizar()
        assertIguales()
        assertEquals(3, a.registros.size)
        assertEquals("alias B", a.leer("accounts", "c1")!!.datos["valor"].toString().trim('"'))
        assertEquals(2, ra.getOrThrow().enviados)
        assertEquals(2, rb.getOrThrow().recibidos)
        assertEquals(1, rb.getOrThrow().cambiados) // c1 de A pierde ante el de B.
        assertEquals(2, ra.getOrThrow().cambiados)
    }

    @Test
    fun losBorradosViajanComoMarcas() {
        val plan = r("plans", "p1", 100, idA, valor = "50 EUR")
        a.poner(plan)
        b.poner(plan)
        a.poner(r("plans", "p1", 300, idA, borrado = true))
        b.poner(r("plans", "p1", 200, idB, valor = "editado antes del borrado"))
        sincronizar()
        assertIguales()
        assertTrue(b.leer("plans", "p1")!!.borrado)
    }

    @Test
    fun enEmpateGanaElOrigenMenorEnLosDos() {
        a.poner(r("rules", "r1", 500, idA, valor = "de A"))
        b.poner(r("rules", "r1", 500, idB, valor = "de B"))
        sincronizar()
        assertIguales()
        assertEquals(idA, b.leer("rules", "r1")!!.origen) // "movil-a" < "movil-b"
    }

    @Test
    fun sincronizarDosVecesNoCambiaNada() {
        a.poner(r("plans", "p1", 100, idA), r("plans", "p2", 101, idA))
        b.poner(r("plans", "p3", 102, idB))
        a.secretos["eodhd.token"] = Secreto("token-inventado", 10, idA)
        sincronizar()
        val antesA = a.registros.toMap()
        val (ra, rb) = sincronizar(iniciaA = false)
        assertIguales()
        assertEquals(antesA, a.registros)
        assertEquals(0, ra.getOrThrow().cambiados)
        assertEquals(0, rb.getOrThrow().cambiados)
        assertEquals(0, ra.getOrThrow().secretosCambiados)
        assertEquals(0, rb.getOrThrow().secretosCambiados)
        // Con la marca de agua solo se reenvía lo que cae justo en ella, no todo.
        assertTrue(ra.getOrThrow().enviados <= 1)
    }

    @Test
    fun elOrdenNoImporta() {
        val inicialA = listOf(r("plans", "p1", 10, idA, valor = "a"), r("plans", "p2", 20, idA, valor = "a"))
        val inicialB = listOf(r("plans", "p1", 15, idB, valor = "b"), r("plans", "p3", 5, idB, valor = "b"))
        a.poner(*inicialA.toTypedArray()); b.poner(*inicialB.toTypedArray())
        sincronizar(iniciaA = true)
        val resultado1 = a.registros.toMap()

        val a2 = DatosEnMemoria().apply { poner(*inicialA.toTypedArray()) }
        val b2 = DatosEnMemoria().apply { poner(*inicialB.toTypedArray()) }
        enParalelo(
            CanalEnMemoria.par(),
            { Sincronizacion(b2, idB).comoIniciador(it) { clave } },
            { Sincronizacion(a2, idA).comoRespondedor(it) { clave } },
        ).first.getOrThrow()
        assertEquals(resultado1, a2.registros)
        assertEquals(resultado1, b2.registros)
    }

    @Test
    fun soloSeEnviaLoNuevoDesdeLaUltimaVez() {
        a.poner(r("plans", "p1", 100, idA))
        sincronizar()
        a.poner(r("plans", "p2", 200, idA))
        b.poner(r("plans", "p9", 300, idB))
        val (ra, _) = sincronizar()
        assertIguales()
        assertEquals(2, ra.getOrThrow().enviados) // p1 (en la marca) y p2; nunca p9, que es de B.
        assertEquals(1, ra.getOrThrow().recibidos)
    }

    /**
     * Una lectura del banco que se guarda mientras A envía: los movimientos (hora 100) caen en una tabla ya leída y el
     * saldo apuntado (101), en una que aún no. B recibe el saldo; con su marca de A en 101, los movimientos no le
     * llegarían nunca. Con el corte de A (la hora a la que empezó a enviar, menos un margen) la marca de B se queda en
     * él y la siguiente vez llegan. Después, sin cambios, la marca alcanza lo recibido y no se reenvía de más.
     */
    @Test
    fun loQueSeGuardaMientrasSeEnviaLlegaLaVezSiguiente() {
        val a = DatosTablaATabla()
        a.poner(r("movements", "m1", 50, idA))
        a.corte = 90
        a.entreTablas = { a.poner(r("movements", "m2", 100, idA), r("shared_settings", "saldos", 101, idA)) }
        fun sincronizarCon(): ResultadoSincronizacion = enParalelo(
            CanalEnMemoria.par(),
            { Sincronizacion(a, idA).comoIniciador(it) { clave } },
            { Sincronizacion(b, idB).comoRespondedor(it) { clave } },
        ).first.getOrThrow()

        sincronizarCon()
        assertEquals(null, b.leer("movements", "m2"))
        assertEquals(90L, b.marcaDeAgua(idA).porOrigen[idA])

        val segunda = sincronizarCon()
        assertEquals(a.registros, b.registros)
        assertEquals(2, segunda.enviados) // m2 y el saldo, los de la marca en adelante.

        // Sin nada nuevo y con el corte ya por delante, solo lo que cae justo en la marca.
        a.corte = 500
        sincronizarCon()
        assertEquals(101L, b.marcaDeAgua(idA).porOrigen[idA])
        assertEquals(1, sincronizarCon().enviados)
    }

    @Test
    fun muchosCambiosViajanEnVariosLotes() {
        repeat(300) { a.poner(r("movements", "m$it", 1000L + it, idA, valor = "movimiento inventado número $it ".repeat(4))) }
        val canales = CanalEnMemoria.par()
        val (ra, _) = sincronizar(maximo = Limites.MINIMO_MENSAJE, canales = canales)
        assertEquals(300, ra.getOrThrow().enviados)
        assertIguales()
        // Saludo, respuesta, inicio, varios lotes, fin y confirmación.
        assertTrue(canales.first.enviados.size > 6)
    }

    @Test
    fun losSecretosLleganCifradosYNoSeVen() {
        val clavePrivada = "MIIE-clave-privada-inventada-para-pruebas"
        a.secretos["eb.p1.pkcs8"] = Secreto(clavePrivada, 100, idA)
        b.secretos["eodhd.token"] = Secreto("token-eodhd-inventado", 50, idB)
        b.secretos["eb.p1.pkcs8"] = Secreto("version-vieja", 10, idB)
        val canales = CanalEnMemoria.par()
        val (ra, rb) = sincronizar(canales = canales)
        assertIguales()
        assertEquals(clavePrivada, b.secretos.getValue("eb.p1.pkcs8").valor)
        assertEquals("token-eodhd-inventado", a.secretos.getValue("eodhd.token").valor)
        assertEquals(1, rb.getOrThrow().secretosCambiados)
        assertEquals(1, ra.getOrThrow().secretosCambiados)

        val textos = listOf(
            b.secretos.toString(),
            b.secretos.getValue("eb.p1.pkcs8").toString(),
            MensajeSesion.Fin(0, b.secretos).toString(),
            ra.getOrThrow().toString(),
            rb.getOrThrow().toString(),
        )
        for (t in textos) assertFalse(t, t.contains(clavePrivada) || t.contains("token-eodhd-inventado"))
        val transporte = (canales.first.enviados + canales.second.enviados).joinToString("") { String(it, Charsets.ISO_8859_1) }
        assertFalse(transporte.contains(clavePrivada))
        assertFalse(transporte.contains("eb.p1"))
    }

    @Test
    fun unSecretoBorradoSeBorraEnElOtro() {
        a.secretos["sesion.ibercaja"] = Secreto("", 200, idA, borrado = true)
        b.secretos["sesion.ibercaja"] = Secreto("sesion-inventada", 100, idB)
        sincronizar()
        assertTrue(b.secretos.getValue("sesion.ibercaja").borrado)
    }

    @Test
    fun conVersionesDistintasDeLaBaseDeDatosNoSePasaNada() {
        // Un móvil con la base de datos 7 y otro con la 8 (categorías nuevas): ninguno recibe nada, empiece quien empiece.
        for (iniciaA in listOf(true, false)) {
            a.poner(r("movements", "m1", 100, idA, valor = "viajes"))
            b.poner(r("movements", "m2", 100, idB, valor = "transporte"))
            val (ra, rb) = sincronizar(iniciaA = iniciaA, esquemaA = 8, esquemaB = 7)
            assertTrue(ra.isFailure)
            assertTrue(rb.isFailure)
            // Los dos saben que es por la versión (y la pantalla lo dice), no solo el que contesta.
            assertTrue(listOf(ra, rb).all { it.exceptionOrNull() is ErrorSincronizacion.VersionDistinta })
            assertEquals(setOf("movements" to "m1"), a.registros.keys)
            assertEquals(setOf("movements" to "m2"), b.registros.keys)
            assertTrue(a.marcas.isEmpty() && b.marcas.isEmpty())
        }
        // Con la misma versión, sí.
        val (ra, rb) = sincronizar(esquemaA = 8, esquemaB = 8)
        assertTrue(ra.isSuccess && rb.isSuccess)
        assertIguales()
    }

    @Test
    fun conVersionesDistintasCadaUnoSabeLaVersionDeLaAppDelOtro() {
        // Desde la base de datos 10, antes de cortar cada uno dice el nombre de la versión de su app.
        for (iniciaA in listOf(true, false)) {
            val (ra, rb) = sincronizar(iniciaA = iniciaA, esquemaA = 11, esquemaB = 10, appA = "1.0.130", appB = "1.0.120")
            assertEquals("1.0.120", (ra.exceptionOrNull() as ErrorSincronizacion.VersionDistinta).appOtro)
            assertEquals("1.0.130", (rb.exceptionOrNull() as ErrorSincronizacion.VersionDistinta).appOtro)
            assertTrue(a.marcas.isEmpty() && b.marcas.isEmpty())
        }
        // Con una app anterior a la base de datos 10, que no la dice, no se sabe, pero sí que es la versión.
        for (iniciaA in listOf(true, false)) {
            val (ra, rb) = sincronizar(iniciaA = iniciaA, esquemaA = 10, esquemaB = 9, appA = "1.0.120")
            val deA = ra.exceptionOrNull() as ErrorSincronizacion.VersionDistinta
            assertEquals(9, deA.remota)
            assertEquals(null, deA.appOtro)
            assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.VersionDistinta)
        }
    }

    @Test
    fun unMovilNoEmparejadoNoRecibeNada() {
        a.poner(r("plans", "p1", 100, idA))
        a.secretos["eodhd.token"] = Secreto("token-inventado", 10, idA)
        val (ra, rb) = sincronizar(clavesB = { null })
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.OtroMovilDesconocido)
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.OtroMovilDesconocido)
        assertTrue(b.registros.isEmpty())
        assertTrue(b.secretos.isEmpty())
    }

    @Test
    fun unLoteManipuladoNoSeAplica() {
        a.poner(r("plans", "p1", 100, idA))
        // Mensajes de A a B: 0 saludo, 1 respuesta, 2 inicio, 3 lote.
        val canales = CanalEnMemoria.par(deAaB = { i, d -> listOf(if (i == 3) d.also { it[12] = (it[12] + 1).toByte() } else d) })
        val (_, rb) = sincronizar(canales = canales)
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.MensajeManipulado)
        assertTrue(b.registros.isEmpty())
        assertTrue(b.marcas.isEmpty())
    }

    @Test
    fun unLoteRepetidoNoSeAplica() {
        a.poner(r("plans", "p1", 100, idA))
        val canales = CanalEnMemoria.par(deAaB = { i, d -> if (i == 3) listOf(d, d.copyOf()) else listOf(d) })
        val (_, rb) = sincronizar(canales = canales)
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.MensajeManipulado)
        assertTrue(b.registros.isEmpty())
    }

    @Test
    fun datosVaciosNoRompenNada() {
        val (ra, rb) = sincronizar()
        assertEquals(0, ra.getOrThrow().enviados)
        assertEquals(0, rb.getOrThrow().enviados)
        assertEquals(MarcaDeAgua(), a.marcas[idB])
    }

    /**
     * A cambia el alias y el titular de una cuenta y B, antes de recibirlo, lee el banco. Sincronizan directamente,
     * iniciando uno u otro: los dos acaban con el alias nuevo y el saldo más reciente.
     */
    private fun elAliasNoVuelveAtras(iniciaA: Boolean) {
        val cuenta = cuentaInventada(t = 100, origen = idB, saldo = 1_000)
        b.poner(cuenta)
        sincronizar(iniciaA).first.getOrThrow()
        a.poner(cuenta.conAjustes("Casa", "p1", en = 200, origen = idA))
        val leida = cuenta.leidaDelBanco(t = 300, origen = idB, saldo = 2_000)
        b.poner(leida)

        val (ra, rb) = sincronizar(iniciaA)
        ra.getOrThrow()
        rb.getOrThrow()
        val esperada = leida.conAjustes("Casa", "p1", en = 200, origen = idA)
        assertEquals(esperada, a.leer("accounts", cuenta.clave))
        assertEquals(esperada, b.leer("accounts", cuenta.clave))

        // Otra vez, y empezando el otro: no cambia nada.
        val (ra2, rb2) = sincronizar(!iniciaA)
        assertEquals(0, ra2.getOrThrow().cambiados)
        assertEquals(0, rb2.getOrThrow().cambiados)
        assertIguales()

        // B vuelve a leer el banco con la fila ya unida: conserva el alias y A recibe el saldo.
        val otra = esperada.leidaDelBanco(t = 400, origen = idB, saldo = 3_000)
        b.poner(otra)
        sincronizar(iniciaA).first.getOrThrow()
        assertEquals(otra, a.leer("accounts", cuenta.clave))
        assertEquals("Casa", a.leer("accounts", cuenta.clave)!!.texto("alias"))
        assertIguales()
    }

    /**
     * Con la hora de un móvil mal, quien no puede guardar lo que le llega lo dice antes de cortar: los dos saben que es la
     * hora, empiece quien empiece, y no uno que es la hora y el otro que «se ha cortado la conexión».
     */
    @Test
    fun conLaHoraDeUnMovilMalLoSabenLosDos() {
        val conBuenaHora = object : DatosEnMemoria() {
            override fun aplicar(idOtro: String, registros: List<Registro>, secretos: Map<String, Secreto>, marca: MarcaDeAgua) =
                throw ErrorSincronizacion.RelojMalPuesto()
        }
        b.poner(r("plans", "p1", 100, idB))
        val sa = Sincronizacion(conBuenaHora, idA)
        val sb = Sincronizacion(b, idB)
        val (ra, rb) = enParalelo(CanalEnMemoria.par(), { sa.comoIniciador(it) { clave } }, { sb.comoRespondedor(it) { clave } })
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.RelojMalPuesto)
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.RelojMalPuesto)
        val (rb2, ra2) = enParalelo(CanalEnMemoria.par(), { sb.comoIniciador(it) { clave } }, { sa.comoRespondedor(it) { clave } })
        assertTrue(ra2.exceptionOrNull() is ErrorSincronizacion.RelojMalPuesto)
        assertTrue(rb2.exceptionOrNull() is ErrorSincronizacion.RelojMalPuesto)
    }

    @Test
    fun elAliasNoVuelveAtrasPorUnaLecturaDelBancoEnElOtroSiIniciaQuienLoCambio() = elAliasNoVuelveAtras(iniciaA = true)

    @Test
    fun elAliasNoVuelveAtrasPorUnaLecturaDelBancoEnElOtroSiIniciaQuienLeyoElBanco() = elAliasNoVuelveAtras(iniciaA = false)
}
