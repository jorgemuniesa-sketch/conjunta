package es.carteraconjunta.app.bancos

import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Motivo
import es.carteraconjunta.core.categorias.TipoOperacion
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.EstadoCuenta
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Lo que el banco dice de cada movimiento además del texto (el tipo de comercio y el código de la operación) se guarda
 * al leer y da la categoría; y *Leer ahora* de una cuenta lee solo esa. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatosDelBancoAlLeerTest {

    private val e = Entorno()
    private val dao = e.db.bancos()
    private val tr = RepositorioBancos.idDeHash(Respuestas.HASH_TR)
    private val dia = Duration.ofDays(1).toMillis()
    private val movimientos = RepositorioMovimientos(e.db, { Entorno.ORIGEN }, e.ahora)

    @After
    fun cerrar() = e.close()

    /** Trade Republic sin concepto: un restaurante, un cajero, una compra suelta de valores y unos intereses. */
    private val conDatos = """
        {"transactions": [
          {"entry_reference": "TR-1", "transaction_amount": {"currency": "EUR", "amount": "38.00"},
           "credit_debit_indicator": "DBIT", "status": "BOOK", "booking_date": "2026-09-28",
           "merchant_category_code": "5812", "bank_transaction_code": {"code": "CCRD", "sub_code": "POSD"}},
          {"entry_reference": "TR-2", "transaction_amount": {"currency": "EUR", "amount": "60.00"},
           "credit_debit_indicator": "DBIT", "status": "BOOK", "booking_date": "2026-09-29",
           "merchant_category_code": 6011},
          {"entry_reference": "TR-3", "transaction_amount": {"currency": "EUR", "amount": "150.00"},
           "credit_debit_indicator": "DBIT", "status": "BOOK", "booking_date": "2026-09-30",
           "bank_transaction_code": {"code": "SECU", "description": "Compra de valores"}},
          {"entry_reference": "TR-4", "transaction_amount": {"currency": "EUR", "amount": "3.12"},
           "credit_debit_indicator": "CRDT", "status": "BOOK", "booking_date": "2026-09-30",
           "bank_transaction_code": {"code": "INTR"}},
          {"entry_reference": "TR-5", "transaction_amount": {"currency": "EUR", "amount": "9.99"},
           "credit_debit_indicator": "DBIT", "status": "PDNG", "transaction_date": "2026-10-01",
           "merchant_category_code": "5411"}
        ], "continuation_key": null}
    """.trimIndent()

    /** Los mismos, sin los datos del banco: una lectura que no los trae. */
    private val sinDatos = conDatos.replace(Regex(",\\s*\"merchant_category_code\": [^,}]+"), "")
        .replace(Regex(",\\s*\"bank_transaction_code\": \\{[^}]*\\}"), "")

    private suspend fun conectarTr(historial: String) {
        e.conClave(Persona.P2)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.ASPSPS_DE)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P2, BancoConocido.TRADE_REPUBLIC)
        e.responder(Respuestas.SESION_TR)
        e.responder(Respuestas.SALDOS)
        e.responder(historial)
        e.conexion.completar("${ConexionBancos.ESQUEMA_VUELTA}?code=c&state=${e.sesiones.pendiente()!!.state}", null)
        e.vaciar()
    }

    private suspend fun fila(id: String) = dao.movimientosDeCuenta(tr).single { it.id == "er:$id" }

    @Test
    fun alConectarSeGuardanYDanLaCategoriaConSuMotivo() = runTest {
        conectarTr(conDatos)
        assertEquals(4, dao.movimientosDeCuenta(tr).size)
        assertEquals("5812", fila("TR-1").mcc)
        assertEquals("CCRD/POSD", fila("TR-1").bankCode)
        assertEquals("6011", fila("TR-2").mcc)
        assertNull(fila("TR-2").bankCode)
        assertEquals("SECU: Compra de valores", fila("TR-3").bankCode)

        movimientos.recalcular()
        assertEquals(Categoria.RESTAURANTES.id, fila("TR-1").category)
        assertEquals(Categoria.EFECTIVO.id, fila("TR-2").category)
        assertEquals(Categoria.INVERSION.id, fila("TR-3").category)
        assertEquals(Categoria.INTERESES.id, fila("TR-4").category)
        assertEquals(Motivo.PorTipoDeComercio("5812"), movimientos.leerDetalle(tr, "er:TR-1")!!.motivo)
        assertEquals(Motivo.PorCodigoDelBanco(TipoOperacion.VALORES), movimientos.leerDetalle(tr, "er:TR-3")!!.motivo)
        assertEquals(Motivo.PorCodigoDelBanco(TipoOperacion.INTERESES), movimientos.leerDetalle(tr, "er:TR-4")!!.motivo)
    }

    @Test
    fun otraLecturaNoDuplicaNiTocaLoPuestoAManoNiReescribeLoQueNoCambia() = runTest {
        conectarTr(sinDatos)
        movimientos.recalcular()
        assertEquals(Categoria.OTROS_GASTOS.id, fila("TR-1").category)
        // Alguien pone a mano el cajero en compras.
        dao.guardarMovimientos(listOf(fila("TR-2").copy(category = Categoria.COMPRAS.id, categorySource = "manual")))
        val antes = dao.movimientosDeCuenta(tr).associateBy { it.id }

        // La siguiente lectura ya trae los datos del banco: se guardan sin tocar la categoría.
        e.t += dia
        e.responder(Respuestas.SALDOS)
        e.responder(conDatos)
        assertEquals(4, e.lector.leerTodas(null)!!.cambiados)
        val ahora = dao.movimientosDeCuenta(tr).associateBy { it.id }
        assertEquals(4, ahora.size)
        for ((id, previo) in antes) {
            assertEquals(id, previo.category, ahora.getValue(id).category)
            assertEquals(id, previo.categorySource, ahora.getValue(id).categorySource)
            assertTrue(id, ahora.getValue(id).actualizadoEn > previo.actualizadoEn)
        }
        assertEquals("5812", ahora.getValue("er:TR-1").mcc)
        movimientos.recalcular()
        assertEquals(Categoria.RESTAURANTES.id, fila("TR-1").category)
        assertEquals(Categoria.COMPRAS.id, fila("TR-2").category)
        assertEquals("manual", fila("TR-2").categorySource)

        // Otra igual: nada cambia y no se sella nada. Y una que no los trae no borra los que había.
        val quietos = dao.movimientosDeCuenta(tr)
        e.t += dia
        e.responder(Respuestas.SALDOS)
        e.responder(conDatos)
        assertEquals(0, e.lector.leerTodas(null)!!.cambiados)
        e.t += dia
        e.responder(Respuestas.SALDOS)
        e.responder(sinDatos)
        assertEquals(0, e.lector.leerTodas(null)!!.cambiados)
        assertEquals(quietos, dao.movimientosDeCuenta(tr))
    }

    @Test
    fun unPendienteNoSeGuardaNiCuentaYAlContabilizarseEntraUnaVez() = runTest {
        conectarTr(conDatos)
        // El pago de 9,99 € está pendiente: no se guarda, así que ni cuenta en los totales ni en el saldo de cada día.
        assertTrue(dao.movimientosDeCuenta(tr).none { it.amountCents == -999L })
        // Al día siguiente el banco lo da contabilizado (con otro identificador, sin entry_reference): entra una vez.
        e.t += dia
        e.responder(Respuestas.SALDOS)
        val contabilizado = conDatos.replace("\"status\": \"PDNG\", \"transaction_date\"", "\"status\": \"BOOK\", \"booking_date\"")
        e.responder(contabilizado.replace("\"entry_reference\": \"TR-5\", ", ""))
        assertEquals(1, e.lector.leerTodas(null)!!.cambiados)
        e.t += dia
        e.responder(Respuestas.SALDOS)
        e.responder(contabilizado)
        e.lector.leerTodas(null)
        assertEquals(1, dao.movimientosDeCuenta(tr).count { it.amountCents == -999L && !it.borrado })
    }

    // ---- Leer ahora una sola cuenta ----

    /** Ibercaja con dos cuentas que se leen, «Uno» y «Dos». */
    private suspend fun dosCuentas() {
        e.conClave(Persona.P1)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA)
        e.responder(Respuestas.SESION_DOS_CUENTAS)
        repeat(2) {
            e.responder(Respuestas.SALDOS)
            e.responder(Respuestas.MOVIMIENTOS_P3)
        }
        e.conexion.completar("${ConexionBancos.ESQUEMA_VUELTA}?code=c&state=${e.sesiones.pendiente()!!.state}", null)
        e.vaciar()
        e.t += dia
    }

    @Test
    fun leerUnaCuentaSoloPideEsa() = runTest {
        dosCuentas()
        val uno = RepositorioBancos.idDeHash("hash-inventado-uno")
        val dos = RepositorioBancos.idDeHash("hash-inventado-dos")
        val lecturaDeUno = dao.cuenta(uno)!!.lastSync
        val pasadaDeTodas = dao.ultimaEjecucion()!!.id
        val antes = e.servidor.requestCount
        e.responder(Respuestas.SALDOS)
        e.responder(Respuestas.MOVIMIENTOS_P3)

        val r = e.lector.leerCuenta(dos, null)!!
        assertTrue(r.ok)
        assertEquals(1, r.leidas)
        assertEquals(2, e.servidor.requestCount - antes)
        assertEquals("/accounts/uid-dos/balances", e.recibida().url.encodedPath)
        assertEquals("/accounts/uid-dos/transactions", e.recibida().url.encodedPath)
        // La otra cuenta ni se toca.
        assertEquals(lecturaDeUno, dao.cuenta(uno)!!.lastSync)
        assertTrue(dao.cuenta(dos)!!.lastSync!! > lecturaDeUno!!)
        // Queda con su propio tipo: no cuenta como la lectura de todas (la de al abrir la app la sigue haciendo).
        val registradas = e.db.query("SELECT kind FROM sync_runs ORDER BY id", null).use { c ->
            generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()
        }
        assertEquals(TIPO_EJECUCION_CUENTA, registradas.last())
        assertEquals(pasadaDeTodas, dao.ultimaEjecucion()!!.id)
    }

    @Test
    fun leerUnaCuentaQueFallaLoDiceSinElNombreDeLaCuenta() = runTest {
        dosCuentas()
        val dos = RepositorioBancos.idDeHash("hash-inventado-dos")
        e.responder(Respuestas.ERROR_LIMITE, codigo = 429)
        val r = e.lector.leerCuenta(dos, null)!!
        assertFalse(r.ok)
        assertEquals(listOf("El banco no permite más lecturas por ahora; se reintentará más tarde"), r.problemas)
        assertTrue(r.nota.startsWith("Leídas 0 de 1 cuentas") && r.nota.contains("Ibercaja: El banco no permite"))
    }

    @Test
    fun unaCuentaCaducadaNoSePideAlBanco() = runTest {
        dosCuentas()
        val dos = RepositorioBancos.idDeHash("hash-inventado-dos")
        e.repo.marcarEstado(dos, EstadoCuenta.CADUCADA)
        val antes = e.servidor.requestCount
        val r = e.lector.leerCuenta(dos, null)!!
        assertFalse(r.ok)
        assertEquals(listOf(LectorBancos.PERMISO_CADUCADO), r.problemas)
        assertEquals(antes, e.servidor.requestCount)
        assertNull(e.lector.leerCuenta("no-existe", null))
    }
}
