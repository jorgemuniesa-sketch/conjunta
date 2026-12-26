package es.carteraconjunta.app.bancos

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CabecerasPsu
import es.carteraconjunta.core.banco.ClaveNoValida
import es.carteraconjunta.core.seguridad.SecretosIlegibles
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LectorBancosTest {

    private val e = Entorno()
    private val dao = e.db.bancos()
    private val id = RepositorioBancos.idDeHash(Respuestas.HASH_IBERCAJA)
    private val dia = Duration.ofDays(1).toMillis()

    @After
    fun cerrar() = e.close()

    private suspend fun conectada() {
        e.conClave(Persona.P1)
        e.conectarIbercaja()
        e.avisosDeCambio = 0
        e.t += dia
    }

    private fun encolarLectura(vararg paginas: String = arrayOf(Respuestas.MOVIMIENTOS_P1, Respuestas.MOVIMIENTOS_P2, Respuestas.MOVIMIENTOS_P3)) {
        e.responder(Respuestas.SALDOS)
        paginas.forEach { e.responder(it) }
    }

    @Test
    fun sinCuentasNoLeeNiRegistra() = runTest {
        assertNull(e.lector.leerTodas(null))
        assertNull(dao.ultimaEjecucion())
    }

    @Test
    fun leeLosUltimosDiezDiasPaginandoSinDuplicar() = runTest {
        conectada()
        val lecturaAnterior = dao.cuenta(id)!!.lastSync!!
        encolarLectura()
        val r = e.lector.leerTodas(null)!!
        assertEquals(1, r.leidas)
        assertEquals(0, r.cambiados)
        assertTrue(r.ok)

        val saldo = e.recibida()
        assertEquals("/accounts/${Respuestas.UID_IBERCAJA}/balances", saldo.url.encodedPath)
        val primera = e.recibida()
        assertEquals("2026-09-22", primera.url.queryParameter("date_from"))
        assertEquals("2026-10-02", primera.url.queryParameter("date_to"))
        assertNull(primera.headers["Psu-User-Agent"])
        assertEquals("clave-pagina-2", e.recibida().url.queryParameter("continuation_key"))
        assertEquals("clave-pagina-3", e.recibida().url.queryParameter("continuation_key"))

        assertEquals(6, dao.movimientosDeCuenta(id).size)
        assertTrue(dao.cuenta(id)!!.lastSync!! >= lecturaAnterior + dia)
        // Sin movimientos nuevos no se recalculan categorías ni compras.
        assertEquals(0, e.avisosDeCambio)
        val ejecucion = dao.ultimaEjecucion()!!
        assertEquals("bancos", ejecucion.kind)
        assertTrue(ejecucion.ok)
        assertTrue(ejecucion.note!!.startsWith("Leídas 1 de 1 cuentas"))
    }

    /** Lo que apunta una pasada: cuándo pide el recálculo (con cuántos cambios ya guardados) y si lo da por hecho. */
    private inner class Apuntes : ApunteRecalculo {
        val pedidos = mutableListOf<Int>()
        val hechos = mutableListOf<Long>()
        override fun apuntar(): Long {
            pedidos += runBlocking { dao.movimientosDeCuenta(id) }.count { it.actualizadoEn >= inicioDeLaPasada }
            return pedidos.size.toLong()
        }
        override fun hecho(pedido: Long) {
            hechos += pedido
        }
    }

    private var inicioDeLaPasada = Long.MAX_VALUE

    @Test
    fun loQueSeGuardaQuedaApuntadoParaRecategorizarAntesDeGuardarlo() = runTest {
        conectada()
        val original = dao.movimientosDeCuenta(id).single { it.id == "er:ER-0001" }
        val apuntes = Apuntes()
        val lector = LectorBancos(e.repo, e.sesiones, e.clientes, e.ahora, e.reloj, apunte = apuntes) { e.avisosDeCambio++ }

        // Una pasada que trae un cambio: el recálculo se apunta antes de guardar nada (si Android cerrara la app a
        // medias, el siguiente arranque lo haría) y lo da por hecho `alCambiarMovimientos`, no la pasada.
        inicioDeLaPasada = e.t
        encolarLectura(Respuestas.MOVIMIENTOS_P1_CORREGIDO, Respuestas.MOVIMIENTOS_P2, Respuestas.MOVIMIENTOS_P3)
        assertEquals(1, lector.leerTodas(null)!!.cambiados)
        assertEquals(listOf(0), apuntes.pedidos)
        assertTrue(apuntes.hechos.isEmpty())
        assertEquals(1, e.avisosDeCambio)
        assertTrue(dao.movimientosDeCuenta(id).single { it.id == original.id }.actualizadoEn >= inicioDeLaPasada)

        // Una pasada sin nada nuevo: no queda nada pendiente.
        e.t += dia
        encolarLectura(Respuestas.MOVIMIENTOS_P1_CORREGIDO, Respuestas.MOVIMIENTOS_P2, Respuestas.MOVIMIENTOS_P3)
        assertEquals(0, lector.leerTodas(null)!!.cambiados)
        assertEquals(listOf(2L), apuntes.hechos)
        assertEquals(1, e.avisosDeCambio)
    }

    @Test
    fun unMovimientoCorregidoSeActualizaConservandoLaCategoria() = runTest {
        conectada()
        val original = dao.movimientosDeCuenta(id).single { it.id == "er:ER-0001" }
        dao.guardarMovimientos(listOf(original.copy(category = "supermercado", categorySource = "manual")))
        encolarLectura(Respuestas.MOVIMIENTOS_P1_CORREGIDO, Respuestas.MOVIMIENTOS_P2, Respuestas.MOVIMIENTOS_P3)

        val r = e.lector.leerTodas(null)!!
        assertEquals(1, r.cambiados)
        val corregido = dao.movimientosDeCuenta(id).single { it.id == "er:ER-0001" }
        assertEquals(-4570L, corregido.amountCents)
        assertEquals("COMPRA TARJETA SUPER CORREGIDA", corregido.description)
        assertEquals("supermercado", corregido.category)
        assertEquals("manual", corregido.categorySource)
        assertEquals(6, dao.movimientosDeCuenta(id).size)
        assertTrue(dao.movimientosDeCuenta(id).none { it.borrado })
        assertEquals(1, e.avisosDeCambio)
    }

    /** La ventana entera, con la compra de la ferretería contabilizada en [fecha]. */
    private fun encolarConFerreteria(fecha: String) =
        encolarLectura(Respuestas.movimientosConFerreteria(fecha), Respuestas.MOVIMIENTOS_P2, Respuestas.MOVIMIENTOS_P3)

    private suspend fun ferreterias() = dao.movimientosDeCuenta(id).filter { it.amountCents == -2340L }

    @Test
    fun siElBancoCorrigeLaFechaElViejoSeDaDeBajaYElNuevoHeredaLaCategoriaPuestaAMano() = runTest {
        conectada()
        encolarConFerreteria("2026-09-29")
        assertEquals(1, e.lector.leerTodas(null)!!.cambiados)
        val viejo = ferreterias().single()
        // Sin `entry_reference`: su identificador sale de la fecha, el importe y el texto.
        assertTrue(viejo.id.startsWith("h:"))
        dao.guardarMovimientos(listOf(viejo.copy(category = "hogar", categorySource = "manual")))
        e.avisosDeCambio = 0

        // El banco pasa la compra al día 30: llega con otro identificador y el del día 29 ya no viene.
        e.t += dia
        encolarConFerreteria("2026-09-30")
        val r = e.lector.leerTodas(null)!!
        assertTrue(r.ok)
        assertEquals(2, r.cambiados)
        assertEquals(1, e.avisosDeCambio)

        val baja = ferreterias().single { it.borrado }
        assertEquals(viejo.id, baja.id)
        assertEquals("2026-09-29", baja.date)
        assertEquals(Entorno.ORIGEN, baja.origen)
        assertTrue(baja.actualizadoEn > viejo.actualizadoEn)
        val nuevo = ferreterias().single { !it.borrado }
        assertEquals("2026-09-30", nuevo.date)
        assertEquals("COMPRA TARJETA FERRETERIA", nuevo.description)
        assertEquals("hogar", nuevo.category)
        assertEquals("manual", nuevo.categorySource)
        // Solo se ha dado de baja ese: lo demás de la ventana sigue llegando.
        assertEquals(listOf(viejo.id), dao.movimientosDeCuenta(id).filter { it.borrado }.map { it.id })

        // Repetir la lectura no cambia nada.
        val antes = dao.movimientosDeCuenta(id)
        e.avisosDeCambio = 0
        e.t += dia
        encolarConFerreteria("2026-09-30")
        assertEquals(0, e.lector.leerTodas(null)!!.cambiados)
        assertEquals(antes, dao.movimientosDeCuenta(id))
        assertEquals(0, e.avisosDeCambio)
    }

    @Test
    fun mientrasLaLecturaNoSeaCompletaNoSeDaDeBajaNada() = runTest {
        conectada()
        encolarConFerreteria("2026-09-29")
        e.lector.leerTodas(null)
        e.t += dia

        // Con tres peticiones solo caben el saldo y dos páginas: la lectura se corta antes de la tercera.
        e.responder(Respuestas.SALDOS)
        e.responder(Respuestas.movimientosConFerreteria("2026-09-30"))
        e.responder(Respuestas.MOVIMIENTOS_P2)
        // No es un fallo (la siguiente sigue donde se quedó), pero no cuenta como leída.
        assertEquals(0, e.lector.leerTodas(null, maxPeticiones = 3)!!.leidas)
        // La compra corregida ya ha llegado, pero sin la ventana entera no se sabe qué sobra: de momento hay dos.
        assertEquals(2, ferreterias().size)
        assertTrue(ferreterias().none { it.borrado })

        // La siguiente pasada la lee entera y entonces sí se da de baja la antigua.
        e.t += dia
        encolarConFerreteria("2026-09-30")
        assertTrue(e.lector.leerTodas(null)!!.ok)
        assertEquals("2026-09-29", ferreterias().single { it.borrado }.date)
        assertEquals("2026-09-30", ferreterias().single { !it.borrado }.date)
    }

    @Test
    fun unaLecturaQueSeQuedaSinPaginasNoCuentaComoLeidaYLaSiguienteVuelveAPedirTodo() = runTest {
        conectada()
        val ultima = dao.cuenta(id)!!.lastSync!!
        // Veinte días sin leer: toca recuperar 21.
        e.t = ultima + 20 * dia
        val peticiones = e.servidor.requestCount

        // Solo caben el saldo y dos páginas. La tercera, que trae un recibo que aún no está guardado, se queda sin pedir.
        e.responder(Respuestas.SALDOS)
        e.responder(Respuestas.MOVIMIENTOS_P1)
        e.responder(Respuestas.MOVIMIENTOS_P2)
        val cortada = e.lector.leerTodas(null, maxPeticiones = 3)!!
        assertEquals(0, cortada.leidas)
        assertEquals(1, cortada.total)
        // No es un fallo: la siguiente pasada sigue donde se quedó (y no cuenta para el aviso de lecturas fallidas).
        assertTrue(cortada.ok)
        assertEquals(3, e.servidor.requestCount - peticiones)
        e.recibida()
        assertEquals("2026-09-11", e.recibida().url.queryParameter("date_from"))
        e.vaciar()
        // No cuenta como leída: la última lectura no avanza, aunque el saldo y lo que llegó sí se guardan.
        with(dao.cuenta(id)!!) {
            assertEquals(ultima, lastSync)
            assertEquals("activa", status)
        }
        with(dao.ultimaEjecucion()!!) {
            assertTrue(ok)
            assertTrue(note!!.contains("quedaron páginas sin leer"))
        }
        assertTrue(dao.movimientosDeCuenta(id).none { it.id == "er:ER-0002" })

        // Al día siguiente se vuelve a pedir la ventana entera (ya son 22 días), desde la primera página.
        e.t = ultima + 21 * dia
        encolarLectura(Respuestas.MOVIMIENTOS_P1, Respuestas.MOVIMIENTOS_P2, Respuestas.MOVIMIENTOS_P3_CON_RECIBO)
        val entera = e.lector.leerTodas(null)!!
        assertEquals(1, entera.leidas)
        assertTrue(entera.ok)
        assertEquals(1, entera.cambiados)
        e.recibida()
        val primera = e.recibida()
        assertEquals("2026-09-10", primera.url.queryParameter("date_from"))
        assertNull(primera.url.queryParameter("continuation_key"))
        assertTrue(dao.movimientosDeCuenta(id).any { it.id == "er:ER-0002" })
        assertTrue(dao.cuenta(id)!!.lastSync!! > ultima)
    }

    @Test
    fun unErrorAMediaLecturaNoGuardaNadaNiAvanzaLaUltimaLectura() = runTest {
        conectada()
        val ultima = dao.cuenta(id)!!.lastSync!!
        val antes = dao.movimientosDeCuenta(id)
        // El saldo y la primera página llegan; la segunda falla.
        e.responder(Respuestas.SALDOS)
        e.responder(Respuestas.movimientosConFerreteria("2026-09-29"))
        e.responder(Respuestas.ERROR_LIMITE, 429)
        val r = e.lector.leerTodas(null)!!
        assertFalse(r.ok)
        assertEquals(0, r.leidas)
        assertEquals(ultima, dao.cuenta(id)!!.lastSync)
        assertEquals(antes, dao.movimientosDeCuenta(id))

        // La siguiente pasada lo pide todo otra vez y entonces sí entra.
        e.t += dia
        encolarConFerreteria("2026-09-29")
        assertTrue(e.lector.leerTodas(null)!!.ok)
        assertEquals(1, ferreterias().size)
        assertTrue(dao.cuenta(id)!!.lastSync!! > ultima)
    }

    @Test
    fun sesionCaducadaMarcaLaCuentaYNoSeVuelveALeer() = runTest {
        conectada()
        e.responder(Respuestas.ERROR_CADUCADA, 401)
        val r = e.lector.leerTodas(null)!!
        assertFalse(r.ok)
        assertEquals("caducada", dao.cuenta(id)!!.status)
        assertTrue(dao.ultimaEjecucion()!!.note!!.contains("volver a conectar"))

        val peticiones = e.servidor.requestCount
        assertNull(e.lector.leerTodas(null))
        assertEquals(peticiones, e.servidor.requestCount)
    }

    @Test
    fun permisoVencidoPorFechaSeMarcaSinPreguntarAlBanco() = runTest {
        conectada()
        val s = e.sesiones.leer(id)!!
        val vencido = Instant.parse("2026-10-01T00:00:00Z")
        e.sesiones.guardar(id, SesionCuenta(s.sessionId, vencido, s.conectadaPor, s.uid, s.banco, s.pais))
        // La fila dice el permiso de esa misma sesión: no se renovó en ningún otro sitio.
        dao.guardarCuenta(dao.cuenta(id)!!.copy(consentUntil = vencido.toEpochMilli()))
        val peticiones = e.servidor.requestCount
        e.lector.leerTodas(null)
        assertEquals(peticiones, e.servidor.requestCount)
        assertEquals("caducada", dao.cuenta(id)!!.status)
    }

    @Test
    fun limiteDelBancoSeDejaParaLaSiguientePasada() = runTest {
        conectada()
        e.responder(Respuestas.ERROR_LIMITE, 429)
        val r = e.lector.leerTodas(null)!!
        assertFalse(r.ok)
        assertEquals("activa", dao.cuenta(id)!!.status)
        assertTrue(dao.ultimaEjecucion()!!.note!!.contains("no permite más lecturas"))

        // La siguiente pasada la vuelve a leer.
        encolarLectura()
        assertTrue(e.lector.leerTodas(null)!!.ok)
    }

    @Test
    fun claveRechazadaMarcaErrorYUnaLecturaBuenaLoQuita() = runTest {
        conectada()
        e.responder(Respuestas.ERROR_CLAVE, 401)
        e.lector.leerTodas(null)
        assertEquals("error", dao.cuenta(id)!!.status)
        encolarLectura()
        e.lector.leerTodas(null)
        assertEquals("activa", dao.cuenta(id)!!.status)
    }

    @Test
    fun laCuentaSinSesionAquiSeAvisaEnLosDosMoviles() = runTest {
        conectada()
        e.sesiones.borrar(id)

        // En el móvil de quien la conectó es un fallo: le falta su propia sesión.
        val delQueConecto = LectorBancos(e.repo, e.sesiones, e.clientes, e.ahora, e.reloj, yo = { Persona.P1 })
        assertFalse(delQueConecto.leerTodas(null)!!.ok)
        assertTrue(dao.ultimaEjecucion()!!.note!!.contains("no hay sesión en este móvil"))

        // En el de la otra persona se dice (sus movimientos no llegan hasta que los móviles se junten o coincidan en casa),
        // pero no es un fallo de este móvil: la lee el suyo.
        val delOtro = LectorBancos(e.repo, e.sesiones, e.clientes, e.ahora, e.reloj, yo = { Persona.P2 })
        assertTrue(delOtro.leerTodas(null)!!.ok)
        assertTrue(dao.ultimaEjecucion()!!.note!!.contains("no hay sesión en este móvil; la lee el otro móvil"))
    }

    @Test
    fun elMovilQueNoConectoLaCuentaNoLaDaPorCaducada() = runTest {
        conectada()
        val delOtro = LectorBancos(e.repo, e.sesiones, e.clientes, e.ahora, e.reloj, yo = { Persona.P2 })

        // El banco rechaza la sesión que tiene este móvil: puede ser una copia antigua de la que ya renovó el otro.
        e.responder(Respuestas.ERROR_CADUCADA, 401)
        val r = delOtro.leerTodas(null)!!
        assertTrue(r.ok)
        assertEquals("activa", dao.cuenta(id)!!.status)
        assertTrue(dao.ultimaEjecucion()!!.note!!.contains("la lee el otro móvil"))

        // Y lo mismo si la copia de este móvil está vencida por fecha: ni pregunta al banco ni toca la cuenta.
        val s = e.sesiones.leer(id)!!
        e.sesiones.guardar(id, SesionCuenta(s.sessionId, Instant.parse("2026-10-01T00:00:00Z"), s.conectadaPor, s.uid, s.banco, s.pais))
        val peticiones = e.servidor.requestCount
        assertTrue(delOtro.leerTodas(null)!!.ok)
        assertEquals(peticiones, e.servidor.requestCount)
        assertEquals("activa", dao.cuenta(id)!!.status)
    }

    @Test
    fun sinClaveDeQuienConectoNoSeLee() = runTest {
        conectada()
        e.secretos.borrarClaveBanco(Persona.P1)
        val peticiones = e.servidor.requestCount
        val r = e.lector.leerTodas(null)!!
        assertFalse(r.ok)
        assertEquals(peticiones, e.servidor.requestCount)
        assertTrue(dao.ultimaEjecucion()!!.note!!.contains("falta en Ajustes"))
    }

    @Test
    fun noPasaDelMaximoDePeticionesYLoQueFaltaQuedaParaDespues() = runTest {
        e.conClave(Persona.P1)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA)
        e.responder(Respuestas.SESION_DOS_CUENTAS)
        repeat(2) { encolarLectura(Respuestas.MOVIMIENTOS_P3) }
        e.conexion.completar("carteraconjunta://vuelta?code=c&state=${e.sesiones.pendiente()!!.state}", null)
        assertEquals(2, dao.leerCuentas().size)
        e.t += dia
        e.vaciar()
        val antes = e.servidor.requestCount
        // La primera cuenta: saldo y una página sin continuación. Con 3 peticiones como mucho, la segunda no cabe.
        encolarLectura(Respuestas.MOVIMIENTOS_P3)
        val r = e.lector.leerTodas(null, maxPeticiones = 3)!!
        assertEquals(1, r.leidas)
        assertEquals(2, r.total)
        // El tope no es un fallo: lo que falta queda para la siguiente.
        assertTrue(r.ok)
        assertEquals(2, e.servidor.requestCount - antes)
        assertTrue(dao.ultimaEjecucion()!!.note!!.contains("quedan para la siguiente pasada"))

        // La siguiente pasada empieza por la que se quedó sin leer.
        e.vaciar()
        encolarLectura(Respuestas.MOVIMIENTOS_P3)
        e.lector.leerTodas(null, maxPeticiones = 3)
        assertEquals("/accounts/uid-dos/balances", e.recibida().url.encodedPath)
    }

    @Test
    fun conElUsuarioDelanteMandaLasCabecerasSiElBancoNoPideLaIp() = runTest {
        e.conClave(Persona.P2)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.ASPSPS_DE)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P2, BancoConocido.TRADE_REPUBLIC)
        e.responder(Respuestas.SESION_TR)
        encolarLectura(Respuestas.MOVIMIENTOS_P3)
        e.conexion.completar("carteraconjunta://vuelta?code=c&state=${e.sesiones.pendiente()!!.state}", null)
        assertEquals("p2", dao.cuenta(RepositorioBancos.idDeHash(Respuestas.HASH_TR))!!.owner)
        e.vaciar()

        e.t += dia
        encolarLectura(Respuestas.MOVIMIENTOS_P3)
        e.lector.leerTodas(CabecerasPsu(userAgent = "Agente inventado", acceptLanguage = "es-ES"))
        repeat(2) { assertEquals("Agente inventado", e.recibida().headers["Psu-User-Agent"]) }
    }

    @Test
    fun ibercajaPideLaIpQueNoTenemosYSeLeeComoDeFondo() = runTest {
        conectada()
        encolarLectura()
        e.lector.leerTodas(CabecerasPsu(userAgent = "Agente inventado", acceptLanguage = "es-ES"))
        repeat(2) { assertNull(e.recibida().headers["Psu-User-Agent"]) }
    }

    @Test
    fun recuperaLosDiasPerdidos() = runTest {
        conectada()
        val ultima = dao.cuenta(id)!!.lastSync!!
        e.t = ultima + 20 * dia
        assertEquals(21, e.lector.diasALeer(ultima))
        assertEquals(LectorBancos.DIAS_LECTURA, e.lector.diasALeer(e.t - dia))
        // Nunca leída entera (el historial de la conexión falló o se cortó): todo lo que da el banco.
        assertEquals(LectorBancos.DIAS_MAXIMOS, e.lector.diasALeer(null))
        assertEquals(LectorBancos.DIAS_MAXIMOS, e.lector.diasALeer(ultima - 400 * dia))
    }

    /** La sesión de este móvil, con otro permiso: [hasta] y quién la conectó. */
    private fun sesionHasta(hasta: String, quien: Persona = Persona.P1) {
        val s = e.sesiones.leer(id)!!
        e.sesiones.guardar(id, SesionCuenta(s.sessionId, Instant.parse(hasta), quien, s.uid, s.banco, s.pais))
    }

    @Test
    fun conElPermisoRenovadoEnElOtroMovilNoSeDaPorCaducadaConLaSesionVieja() = runTest {
        conectada()
        // La fila (que viaja) ya dice el permiso renovado en el otro móvil; aquí sigue la sesión vieja, vencida.
        sesionHasta("2026-10-01T00:00:00Z")
        e.repo.marcarEstado(id, es.carteraconjunta.core.modelo.EstadoCuenta.ACTIVA)
        val renovado = Instant.parse("2027-06-30T00:00:00Z").toEpochMilli()
        dao.guardarCuenta(dao.cuenta(id)!!.copy(consentUntil = renovado))
        val peticiones = e.servidor.requestCount
        val r = e.lector.leerTodas(null)!!
        assertTrue(r.ok)
        assertEquals(peticiones, e.servidor.requestCount)
        assertEquals("activa", dao.cuenta(id)!!.status)
        assertTrue(dao.ultimaEjecucion()!!.note!!.contains("se renovó en el otro móvil"))

        // Y lo mismo si el banco rechaza la sesión vieja antes de que venza por fecha.
        sesionHasta("2027-01-15T00:00:00Z")
        e.responder(Respuestas.ERROR_CADUCADA, 401)
        assertTrue(e.lector.leerTodas(null)!!.ok)
        assertEquals("activa", dao.cuenta(id)!!.status)
    }

    /**
     * El caso entero del arreglo: la cuenta, conectada por P1, se marcó caducada en este móvil con su sesión vieja y la
     * marca ganó al sincronizar; ninguno volvía a leerla. Cuando llega del otro móvil una sesión vigente más nueva que
     * el permiso marcado (P2 la renovó), se vuelve a leer, queda activa y la fila dice el permiso y quién la conectó.
     */
    @Test
    fun unaCuentaCaducadaSeVuelveALeerCuandoLlegaUnaSesionRenovada() = runTest {
        conectada()
        e.conClave(Persona.P2)
        // El banco ya no acepta la sesión de este móvil: se marca caducada con el permiso que tenía.
        e.responder(Respuestas.ERROR_CADUCADA, 401)
        e.lector.leerTodas(null)
        with(dao.cuenta(id)!!) {
            assertEquals("caducada", status)
            assertEquals(Instant.parse("2027-03-31T10:00:00Z").toEpochMilli(), consentUntil)
        }
        // Sin sesión nueva no se pide nada, tampoco con «Leer ahora».
        val peticiones = e.servidor.requestCount
        assertNull(e.lector.leerTodas(null))
        assertFalse(e.lector.leerCuenta(id, null)!!.ok)
        assertEquals(peticiones, e.servidor.requestCount)

        // La sesión que tiene sigue vigente por fecha, pero no es más nueva que el permiso marcado (el banco la revocó):
        // tampoco se vuelve a pedir.
        assertEquals(Instant.parse("2027-03-31T10:00:00Z"), e.sesiones.leer(id)!!.validaHasta)

        // Llega del otro móvil la sesión renovada por P2: se lee y la cuenta vuelve a estar activa, con su permiso.
        sesionHasta("2027-07-01T00:00:00Z", Persona.P2)
        val delQueNoRenovo = LectorBancos(e.repo, e.sesiones, e.clientes, e.ahora, e.reloj, yo = { Persona.P1 })
        encolarLectura()
        val r = delQueNoRenovo.leerTodas(null)!!
        assertEquals(1, r.leidas)
        assertTrue(r.ok)
        with(dao.cuenta(id)!!) {
            assertEquals("activa", status)
            assertEquals(Instant.parse("2027-07-01T00:00:00Z").toEpochMilli(), consentUntil)
            assertEquals("p2", connectedBy)
        }
    }

    @Test
    fun alAbrirSoloSeLeenLasCuentasQueNadieHaLeidoEnSeisHoras() = runTest {
        conectada()
        val leida = dao.cuenta(id)!!.lastSync!!
        // El otro móvil la leyó hace una hora (`last_sync` viaja): al abrir no se pide nada al banco.
        e.t = leida + Duration.ofHours(1).toMillis()
        val peticiones = e.servidor.requestCount
        assertNull(e.lector.leerTodas(null, antiguedad = TrabajoBancos.ANTIGUEDAD_AL_ABRIR))
        assertEquals(peticiones, e.servidor.requestCount)
        assertFalse(TrabajoBancos.hayQueLeer(dao.leerCuentas(), null, e.t))
        // Pasadas las seis horas, sí.
        e.t = leida + Duration.ofHours(7).toMillis()
        assertTrue(TrabajoBancos.hayQueLeer(dao.leerCuentas(), null, e.t))
        // Salvo si este móvil lo intentó hace menos de una hora (el banco no le dejaba, por ejemplo).
        assertFalse(TrabajoBancos.hayQueLeer(dao.leerCuentas(), e.t - Duration.ofMinutes(30).toMillis(), e.t))
        encolarLectura()
        assertEquals(1, e.lector.leerTodas(null, antiguedad = TrabajoBancos.ANTIGUEDAD_AL_ABRIR)!!.leidas)
        // El botón *Actualizar* lee todas aunque sean recientes.
        encolarLectura()
        assertEquals(1, e.lector.leerTodas(null)!!.leidas)
    }

    /**
     * Una cuenta caducada no avanza su `last_sync`: si contara, cada vez que se abre la app se encolaría una lectura que
     * la salta sin pedir nada. Solo cuenta cuando ya ha llegado su sesión renovada.
     */
    @Test
    fun alAbrirUnaCuentaCaducadaSinSesionRenovadaNoEncolaNada() = runTest {
        conectada()
        e.t = dao.cuenta(id)!!.lastSync!! + Duration.ofHours(7).toMillis()
        e.repo.marcarEstado(id, es.carteraconjunta.core.modelo.EstadoCuenta.CADUCADA)
        val cuentas = dao.leerCuentas()
        val ahora = Instant.ofEpochMilli(e.t)
        // La sesión de este móvil es la misma con la que se marcó caducada: no está renovada.
        assertFalse(TrabajoBancos.hayQueLeer(cuentas, null, e.t) { LectorBancos.sesionRenovada(it, e.sesiones.leer(it.id), ahora) })
        assertFalse(TrabajoBancos.hayQueLeer(cuentas, null, e.t))
        // Con la renovada (llegó del otro móvil), sí.
        assertTrue(TrabajoBancos.hayQueLeer(cuentas, null, e.t) { true })
    }

    @Test
    fun unaPasadaCortadaPorAndroidQuedaApuntada() = runBlocking {
        conectada()
        val antes = dao.ultimaEjecucion()?.id
        // El banco tarda: Android para la tarea mientras espera la respuesta.
        e.servidor.enqueue(mockwebserver3.MockResponse.Builder().body(Respuestas.SALDOS).headersDelay(2, java.util.concurrent.TimeUnit.SECONDS).build())
        listOf(Respuestas.MOVIMIENTOS_P1, Respuestas.MOVIMIENTOS_P2, Respuestas.MOVIMIENTOS_P3).forEach { e.responder(it) }
        val pasada = launch(kotlinx.coroutines.Dispatchers.Default) { e.lector.leerTodas(null) }
        e.recibida()
        pasada.cancelAndJoin()
        val ejecucion = dao.ultimaEjecucion()!!
        assertTrue(ejecucion.id != antes)
        assertTrue(ejecucion.note!!.contains("La pasada se cortó porque Android paró la tarea"))
        // No es un fallo del banco: la siguiente pasada sigue donde se quedó.
        assertTrue(ejecucion.ok)
        // Y se recalcula: el corte pudo llegar con una cuenta ya guardada y sin contar.
        assertEquals(1, e.avisosDeCambio)
    }

    @Test
    fun laLecturaDiariaVaALaHoraDeCadaMovil() {
        val madrid = es.carteraconjunta.app.AppConjunta.MADRID
        val antes = ZonedDateTime.of(2026, 10, 2, 7, 30, 0, 0, madrid)
        assertEquals(Duration.ofMinutes(30), TrabajoBancos.esperaHasta(LocalTime.of(8, 0), antes))
        val despues = ZonedDateTime.of(2026, 10, 2, 9, 0, 0, 0, madrid)
        assertEquals(Duration.ofHours(23), TrabajoBancos.esperaHasta(LocalTime.of(8, 0), despues))
        assertEquals(Duration.ofHours(10), TrabajoBancos.esperaHasta(TrabajoBancos.HORA_P2, despues))
        // La hora fija de la siguiente, para `setNextScheduleTimeOverride`: siempre a las 8:00 de Madrid, también al
        // cambiar la hora (el 25 de octubre de 2026 acaba el horario de verano).
        assertEquals(ZonedDateTime.of(2026, 10, 3, 8, 0, 0, 0, madrid), TrabajoBancos.proximaVez(LocalTime.of(8, 0), despues))
        val sabado = ZonedDateTime.of(2026, 10, 24, 9, 0, 0, 0, madrid)
        assertEquals(ZonedDateTime.of(2026, 10, 25, 8, 0, 0, 0, madrid), TrabajoBancos.proximaVez(LocalTime.of(8, 0), sabado))
        assertEquals(Duration.ofHours(24), TrabajoBancos.esperaHasta(LocalTime.of(8, 0), sabado))
    }

    /**
     * Con las claves que este móvil no puede abrir, la lectura no se apunta como buena: lo apunta, una vez y como fallo,
     * quien la ha pedido. Si no, el aviso de lecturas fallidas no salía nunca.
     */
    @Test
    fun conLasClavesIlegiblesLaPasadaNoSeApuntaComoBuena() = runTest {
        conectada()
        val antes = dao.ultimaEjecucion()?.id
        val roto = LectorBancos(e.repo, SesionesBanco(e.secretosDeOtroMovil()), { null }, e.ahora, e.reloj) { e.avisosDeCambio++ }
        assertThrows(SecretosIlegibles::class.java) { runBlocking { roto.leerTodas(null) } }
        assertEquals(antes, dao.ultimaEjecucion()?.id)
    }

    /** Una clave guardada que no se entiende corta la pasada, y queda apuntada como fallo. */
    @Test
    fun conUnaClaveQueNoSeEntiendeLaPasadaQuedaComoFallo() = runTest {
        conectada()
        val roto = LectorBancos(e.repo, e.sesiones, { throw ClaveNoValida("no se entiende") }, e.ahora, e.reloj) { e.avisosDeCambio++ }
        assertThrows(ClaveNoValida::class.java) { runBlocking { roto.leerTodas(null) } }
        assertFalse(dao.ultimaEjecucion()!!.ok)
    }
}
