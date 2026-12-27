package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.banco.CuadreSaldo
import es.carteraconjunta.core.banco.SaldoLeido
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.MarcaDeAgua
import es.carteraconjunta.core.sincronizacion.Registro
import es.carteraconjunta.core.sincronizacion.Secreto
import es.carteraconjunta.core.sincronizacion.Union
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatosRoomTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")

    @After
    fun cerrar() {
        a.cerrar()
        b.cerrar()
    }

    private fun llenar(m: Movil) {
        for (tabla in TABLAS_SINCRONIZADAS) {
            m.insertar(tabla, filaInventada(m, tabla, 1, 5_000, m.id))
            m.insertar(tabla, filaInventada(m, tabla, 2, 6_000, m.id, borrado = true, conNulos = true))
        }
    }

    @Test
    fun todasLasTablasVanYVuelvenSinPerderNada() {
        llenar(a)
        val registros = a.datos.registrosDesde(MarcaDeAgua()).toList()
        assertEquals(TABLAS_SINCRONIZADAS.toSet(), registros.map { it.tabla }.toSet())
        assertEquals(TABLAS_SINCRONIZADAS.size * 2, registros.size)
        assertEquals(TABLAS_SINCRONIZADAS.size, registros.count { it.borrado })

        b.datos.aplicar(a.id, registros, emptyMap(), MarcaDeAgua().avanzar(registros))

        for (tabla in TABLAS_SINCRONIZADAS) assertEquals(tabla, a.volcar(tabla), b.volcar(tabla))
        for (r in registros) assertEquals(r, b.datos.leer(r.tabla, r.clave))
        assertEquals(1, b.avisosDeCambio)
    }

    @Test
    fun elRegistroDeTareasNoViajaYLasFotosSi() {
        a.insertar("sync_runs", mapOf("kind" to "precios", "started_at" to 1L, "ok" to true, "note" to null))
        assertTrue(a.datos.registrosDesde(MarcaDeAgua()).toList().isEmpty())
        assertNull(a.datos.leer("sync_runs", "1"))

        val foto = mapOf(
            "date" to "2026-09-30", "portfolio_value_cents" to 100L, "invested_cents" to 90L, "p1_value_cents" to 50L,
            "p2_value_cents" to 50L, "cash_cents" to 7L, "estimated" to true, "actualizado_en" to 5_000L, "origen" to a.id, "borrado" to false,
        )
        a.insertar("snapshots", foto)
        val registros = a.datos.registrosDesde(MarcaDeAgua()).toList()
        assertEquals(listOf("snapshots" to "2026-09-30"), registros.map { it.tabla to it.clave })
        b.datos.aplicar(a.id, registros, emptyMap(), MarcaDeAgua())
        assertEquals(a.volcar("snapshots"), b.volcar("snapshots"))
        assertEquals(7L, b.volcar("snapshots").single()["cash_cents"])
    }

    @Test
    fun laClaveCompuestaEsInequivoca() {
        val base = filaInventada(a, "movements", 1, 5_000, a.id)
        a.insertar("movements", base + mapOf("account_id" to "a|b", "id" to "c"))
        a.insertar("movements", base + mapOf("account_id" to "a", "id" to "b|c"))
        val registros = a.datos.registrosDesde(MarcaDeAgua()).toList()
        assertEquals(2, registros.map { it.clave }.toSet().size)

        b.datos.aplicar(a.id, registros, emptyMap(), MarcaDeAgua())
        assertEquals(a.volcar("movements"), b.volcar("movements"))
        assertTrue(registros.any { it.clave == "[\"a|b\",\"c\"]" })
    }

    @Test
    fun unBorradoMasRecienteGanaYUnCambioAntiguoNoPisa() {
        b.insertar("plans", filaInventada(b, "plans", 1, 5_000, b.id))
        val borrado = filaInventada(a, "plans", 1, 7_000, a.id, borrado = true)
        a.insertar("plans", borrado)
        b.datos.aplicar(a.id, a.datos.registrosDesde(MarcaDeAgua()).toList(), emptyMap(), MarcaDeAgua())
        assertEquals(1L, b.volcar("plans").single()[COL_BORRADO])
        assertEquals(7_000L, b.volcar("plans").single()[COL_ACTUALIZADO])

        // Algo más antiguo que llega después no deshace el borrado (se comprueba dentro de la transacción).
        val antiguo = a.datos.registrosDesde(MarcaDeAgua()).single().copy(actualizadoEn = 6_000, borrado = false)
        b.datos.aplicar(a.id, listOf(antiguo), emptyMap(), MarcaDeAgua())
        assertEquals(1L, b.volcar("plans").single()[COL_BORRADO])
    }

    @Test
    fun unBorradoSinDatosCreaLaMarcaAunqueNoExistaLaFila() {
        val r = Registro("category_rules", "regla-inventada", 9_000, a.id, true, JsonObject(emptyMap()))
        b.datos.aplicar(a.id, listOf(r), emptyMap(), MarcaDeAgua())
        val fila = b.volcar("category_rules").single()
        assertEquals(1L, fila[COL_BORRADO])
        assertEquals("regla-inventada", fila["id"])
    }

    @Test
    fun registrosDesdeSoloDevuelveLoQueElOtroPuedeNoTener() {
        a.insertar("funds", filaInventada(a, "funds", 1, 10, "movil-a"))
        a.insertar("funds", filaInventada(a, "funds", 2, 20, "movil-a"))
        a.insertar("funds", filaInventada(a, "funds", 3, 5, "movil-c"))
        val desde = a.datos.registrosDesde(MarcaDeAgua(mapOf("movil-a" to 20L))).toList()
        assertEquals(setOf(20L, 5L), desde.map { it.actualizadoEn }.toSet())
    }

    @Test
    fun aplicarEsTodoONada() {
        llenar(a)
        val buenos = a.datos.registrosDesde(MarcaDeAgua()).toList()
        val malo = buenos.first().copy(tabla = "tabla_de_otra_version")
        val secreto = mapOf("eodhd.token" to Secreto("token-inventado", 1, a.id))
        assertThrows(EsquemaDistinto::class.java) {
            b.datos.aplicar(a.id, buenos + malo, secreto, MarcaDeAgua(mapOf(a.id to 99L)))
        }
        for (tabla in TABLAS_SINCRONIZADAS) assertTrue(b.volcar(tabla).isEmpty())
        assertNull(b.secretos.leer("eodhd.token"))
        assertEquals(MarcaDeAgua(), b.emparejados.marcaDeAgua(a.id))
        assertEquals(0, b.avisosDeCambio)
    }

    @Test
    fun unaColumnaDesconocidaNoSeGuarda() {
        val r = Registro("people", "p1", 1, a.id, false, JsonObject(mapOf("name" to JsonPrimitive("Ana"), "apodo" to JsonPrimitive("x"))))
        assertThrows(EsquemaDistinto::class.java) { b.datos.aplicar(a.id, listOf(r), emptyMap(), MarcaDeAgua()) }
        assertTrue(b.volcar("people").isEmpty())
    }

    @Test
    fun secretosYMarcaDeAgua() {
        a.secretos.guardar("eodhd.token", "token-inventado")
        a.secretos.guardar("local.solo-aqui", "no-viaja")
        val enviados = a.datos.secretos()
        assertTrue("eodhd.token" in enviados)
        assertFalse(enviados.keys.any { it.startsWith("local.") })

        val marca = MarcaDeAgua(mapOf(a.id to 1234L))
        b.datos.aplicar(a.id, emptyList(), enviados, marca)
        assertEquals("token-inventado", b.secretos.leer("eodhd.token"))
        // Con la base aún vacía no se conoce nada del otro, diga lo que diga la marca: así, si Android la borra por estar
        // dañada, el otro vuelve a mandarlo todo.
        assertEquals(MarcaDeAgua(), b.datos.marcaDeAgua(a.id))
        b.insertar("accounts", filaInventada(b, "accounts", 1, 5_000, b.id))
        assertEquals(marca, b.datos.marcaDeAgua(a.id))
        // La marca va en el almacén con prefijo local: nunca viaja.
        assertFalse(b.datos.secretos().keys.any { it.startsWith("local.") })

        // Un borrado posterior también llega.
        b.datos.aplicar(a.id, emptyList(), mapOf("eodhd.token" to Secreto("", 99_999, a.id, borrado = true)), marca)
        assertNull(b.secretos.leer("eodhd.token"))
    }

    @Test
    fun losSecretosSinOrigenSeEnvianComoDeEsteMovil() {
        // Un secreto de antes de la fase 7 (sin origen) tiene que pasar la validación del otro lado.
        val almacenViejo = Movil("movil-viejo", origenSecretos = "")
        try {
            almacenViejo.secretos.guardar("eodhd.token", "token-inventado")
            val s = almacenViejo.datos.secretos().getValue("eodhd.token")
            assertEquals("movil-viejo", s.origen)
        } finally {
            almacenViejo.cerrar()
        }
    }

    @Test
    fun dosCuentasConElMismoHashAcabanIgualEnLosDosMoviles() {
        val cuentaA = filaInventada(a, "accounts", 1, 5_000, a.id) + mapOf("id" to "cuenta-a", "identification_hash" to "hash-inventado")
        val cuentaB = filaInventada(b, "accounts", 2, 6_000, b.id) + mapOf("id" to "cuenta-b", "identification_hash" to "hash-inventado")
        a.insertar("accounts", cuentaA)
        b.insertar("accounts", cuentaB)
        val deA = a.datos.registrosDesde(MarcaDeAgua()).toList()
        val deB = b.datos.registrosDesde(MarcaDeAgua()).toList()
        a.datos.aplicar(b.id, deB, emptyMap(), MarcaDeAgua())
        b.datos.aplicar(a.id, deA, emptyMap(), MarcaDeAgua())
        // Gana la más reciente (la de B) en los dos.
        assertEquals(listOf("cuenta-b"), a.volcar("accounts").map { it["id"] })
        assertEquals(a.volcar("accounts"), b.volcar("accounts"))
    }

    @Test
    fun laClaveDeUnRegistroNoSeConfundeConOtraTabla() {
        val d = DescripcionTabla.leer(a.sql, "holdings")
        assertEquals(listOf("person", "isin"), d.clave)
        assertEquals(listOf("p1", "IE00INVENTADO"), d.decodificarClave(d.codificarClave(listOf("p1", "IE00INVENTADO"))))
        assertThrows(EsquemaDistinto::class.java) { d.decodificarClave("p1") }
        assertNotEquals(d.codificarClave(listOf("a,b", "c")), d.codificarClave(listOf("a", "b,c")))
    }

    @Test
    fun rechazaDecimalesConExponenteYTiposCambiados() {
        val base = filaInventada(a, "prices", 1, 5_000, a.id)
        a.insertar("prices", base)
        val bueno = a.datos.registrosDesde(MarcaDeAgua()).first { it.tabla == "prices" }
        val gigante = bueno.copy(datos = JsonObject(bueno.datos + ("price" to JsonPrimitive("1E+999999999"))))
        assertThrows(EsquemaDistinto::class.java) { b.datos.aplicar(a.id, listOf(gigante), emptyMap(), MarcaDeAgua()) }
        val textoEnEntero = Registro("people", "p1", 1, a.id, false, JsonObject(mapOf("name" to JsonPrimitive(7))))
        assertThrows(EsquemaDistinto::class.java) { b.datos.aplicar(a.id, listOf(textoEnEntero), emptyMap(), MarcaDeAgua()) }
    }

    /** Lo más largo que guarda la app en una celda son los saldos apuntados de una cuenta: tienen que caber. */
    @Test
    fun losSaldosDeTodoElHistorialCaben() {
        val hoy = LocalDate.of(2026, 12, 27)
        val historial = (0..CuadreSaldo.DIAS).map { SaldoLeido(hoy.minusDays(it), Dinero(1_234_567_89), Dinero(-1_234_567_89), 1_798_000_000_000) }
        a.insertar("shared_settings", mapOf("id" to "bancos.saldos:cta", "value" to CuadreSaldo.aTexto(historial), "actualizado_en" to 5_000L, "origen" to a.id, "borrado" to false))
        b.datos.aplicar(a.id, a.datos.registrosDesde(MarcaDeAgua()).toList(), emptyMap(), MarcaDeAgua())
        assertEquals(a.volcar("shared_settings"), b.volcar("shared_settings"))
    }

    /** Una clave importada aquí mientras se recibe la del otro es más nueva: no se pierde. */
    @Test
    fun unaClaveCambiadaMientrasSeRecibeNoSePisa() {
        b.reloj = 9_000
        b.secretos.guardar("eodhd.token", "recien-puesta")
        b.datos.aplicar(a.id, emptyList(), mapOf("eodhd.token" to Secreto("de-antes", 5_000, a.id), "sesion.cta" to Secreto("nueva", 5_000, a.id)), MarcaDeAgua())
        assertEquals("recien-puesta", b.secretos.leer("eodhd.token"))
        assertEquals("nueva", b.secretos.leer("sesion.cta"))
    }

    @Test
    fun rechazaFechasDeCambioEnElFuturo() {
        val futuro = Registro("people", "p1", Long.MAX_VALUE, a.id, false, JsonObject(mapOf("name" to JsonPrimitive("Ana"))))
        // Es la hora de un móvil, no la versión: se dice así (antes salía como «versiones distintas»).
        assertThrows(ErrorSincronizacion.RelojMalPuesto::class.java) { b.datos.aplicar(a.id, listOf(futuro), emptyMap(), MarcaDeAgua()) }
        assertNull(b.datos.leer("people", "p1"))
    }

    /** La misma cuenta en los dos móviles, leída del banco por B y sin que nadie le haya tocado el alias. */
    private fun cuentaInicial(m: Movil) =
        filaInventada(m, "accounts", 1, 5_000, b.id) + mapOf("id" to "cta", "alias" to "de antes", "ajustes_en" to 0L, "ajustes_origen" to "")

    @Test
    fun enUnaCuentaElAliasYLoDelBancoSeUnenPorSeparado() {
        // A cambia el alias (solo sella los ajustes) y B, sin saberlo, lee después el banco.
        a.insertar("accounts", cuentaInicial(a) + mapOf("alias" to "Casa", "owner" to "p1", "ajustes_en" to 6_000L, "ajustes_origen" to a.id))
        b.insertar("accounts", cuentaInicial(b) + mapOf("balance_cents" to 250_000L, COL_ACTUALIZADO to 7_000L))
        val deA = a.datos.registrosDesde(MarcaDeAgua()).toList()
        val deB = b.datos.registrosDesde(MarcaDeAgua()).toList()
        a.datos.aplicar(b.id, deB, emptyMap(), MarcaDeAgua())
        b.datos.aplicar(a.id, deA, emptyMap(), MarcaDeAgua())

        assertEquals(a.volcar("accounts"), b.volcar("accounts"))
        val fila = a.volcar("accounts").single()
        assertEquals("Casa", fila["alias"])
        assertEquals("p1", fila["owner"])
        assertEquals(250_000L, fila["balance_cents"])
        assertEquals(7_000L, fila[COL_ACTUALIZADO])
        assertEquals(b.id, fila[COL_ORIGEN])
        assertEquals(6_000L, fila["ajustes_en"])
        assertEquals(a.id, fila["ajustes_origen"])
        assertEquals(1, a.avisosDeCambio)
        assertEquals(1, b.avisosDeCambio)

        // Lo mismo otra vez, repetido y en otro orden: no se reescribe nada.
        a.datos.aplicar(b.id, deA + deB + deB, emptyMap(), MarcaDeAgua())
        b.datos.aplicar(a.id, deB + deA, emptyMap(), MarcaDeAgua())
        assertEquals(1, a.avisosDeCambio)
        assertEquals(1, b.avisosDeCambio)
        assertEquals(fila, b.volcar("accounts").single())
    }

    @Test
    fun unaCuentaConElAliasCambiadoSeOfreceAunqueLaMarcaCubraSuFila() {
        a.insertar("accounts", cuentaInicial(a) + mapOf("alias" to "Casa", "ajustes_en" to 6_000L, "ajustes_origen" to a.id))
        a.insertar("funds", filaInventada(a, "funds", 1, 5_000, b.id))
        // B ya tiene todo lo suyo hasta 9.000: de sus filas solo vuelve la cuenta, por el alias que cambió A.
        val desde = a.datos.registrosDesde(MarcaDeAgua(mapOf(b.id to 9_000L))).toList()
        assertEquals(listOf("accounts"), desde.map { it.tabla })
        assertEquals(6_000L, desde.single().horaMasAlta)
    }

    @Test
    fun rechazaUnCambioDeAliasConFechaEnElFuturo() {
        b.insertar("accounts", cuentaInicial(b))
        val antes = b.volcar("accounts")
        val recibido = b.datos.registrosDesde(MarcaDeAgua()).single()
        val futuro = recibido.copy(
            datos = JsonObject(recibido.datos + mapOf("alias" to JsonPrimitive("Para siempre"), "ajustes_en" to JsonPrimitive(Long.MAX_VALUE), "ajustes_origen" to JsonPrimitive(a.id))),
        )
        assertThrows(ErrorSincronizacion.RelojMalPuesto::class.java) { b.datos.aplicar(a.id, listOf(futuro), emptyMap(), MarcaDeAgua()) }
        assertEquals(antes, b.volcar("accounts"))
    }

    /**
     * Lo que se envía se lee tabla a tabla: una lectura del banco que se guarda a medio envío deja sus movimientos en una
     * tabla ya leída y el saldo apuntado en una posterior. Con el corte de A, la marca de B no pasa de la hora a la que A
     * empezó a enviar (menos el margen) y los movimientos llegan la vez siguiente; con la marca en lo más reciente
     * recibido, no llegarían nunca.
     */
    @Test
    fun loQueSeGuardaAMedioEnvioLlegaLaVezSiguiente() {
        a.reloj = 10_000_000L
        val datosA = DatosRoom(a.db, a.secretos, a.emparejados, { a.id }, horaDeCambios = { a.reloj++ })
        a.insertar("movements", filaInventada(a, "movements", 1, 9_000_000L, a.id) + mapOf("categoria_en" to 0L, "categoria_origen" to ""))
        a.insertar("category_rules", filaInventada(a, "category_rules", 1, 9_000_000L, a.id))

        val corte = datosA.corteDeEnvio()!!
        assertEquals(10_000_000L - DatosRoom.MARGEN_ENVIO_MS, corte)
        val enviados = ArrayList<Registro>()
        val lectura = datosA.registrosDesde(MarcaDeAgua()).iterator()
        // Hasta la primera fila de una tabla de después de `movements`: esa ya está leída.
        while (enviados.lastOrNull()?.tabla != "category_rules") enviados += lectura.next()
        // La lectura del banco se guarda ahora: el movimiento y, con una hora posterior, el saldo apuntado.
        a.insertar("movements", filaInventada(a, "movements", 2, a.reloj++, a.id) + mapOf("categoria_en" to 0L, "categoria_origen" to ""))
        a.insertar("shared_settings", filaInventada(a, "shared_settings", 1, a.reloj++, a.id))
        lectura.forEachRemaining { enviados += it }
        assertEquals(listOf("movements", "category_rules", "shared_settings"), enviados.map { it.tabla })

        b.datos.aplicar(a.id, enviados, emptyMap(), MarcaDeAgua().avanzar(enviados, a.id, corte))
        val marcaDeB = b.datos.marcaDeAgua(a.id)
        assertEquals(corte, marcaDeB.porOrigen[a.id])
        val siguiente = Union.paraEnviar(datosA.registrosDesde(marcaDeB), marcaDeB, b.id)
        assertTrue(siguiente.any { it.tabla == "movements" && it.actualizadoEn > 9_000_000L })

        // Sin el corte, la marca de B se iría al saldo y el movimiento ya no le llegaría.
        val sinCorte = MarcaDeAgua().avanzar(enviados)
        assertTrue(Union.paraEnviar(datosA.registrosDesde(sinCorte), sinCorte, b.id).none { it.tabla == "movements" })
    }
}
