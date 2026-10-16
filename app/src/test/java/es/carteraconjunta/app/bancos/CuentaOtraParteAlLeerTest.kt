package es.carteraconjunta.app.bancos

import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.core.Persona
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
import java.time.LocalDate

/**
 * La cuenta de la otra parte (`counterparty_account`) se guarda al leer, también en lo ya guardado, y una lectura que no
 * la trae no la borra. Tras actualizar, cada cuenta se relee entera una vez para rellenarla. Datos e IBAN inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CuentaOtraParteAlLeerTest {

    private val e = Entorno()
    private val dao = e.db.bancos()
    private val tr = RepositorioBancos.idDeHash(Respuestas.HASH_TR)
    private val dia = Duration.ofDays(1).toMillis()

    @After
    fun cerrar() = e.close()

    /** Una transferencia que sale, con concepto y con la cuenta a la que va, y otra que entra sin cuenta. */
    private val conCuenta = """
        {"transactions": [
          {"entry_reference": "T-1", "transaction_amount": {"currency": "EUR", "amount": "400.00"},
           "credit_debit_indicator": "DBIT", "status": "BOOK", "booking_date": "2026-09-28",
           "remittance_information": ["Transferencia Interna"],
           "creditor_account": {"iban": "ES0000000000000000004444"}},
          {"entry_reference": "T-2", "transaction_amount": {"currency": "EUR", "amount": "12.00"},
           "credit_debit_indicator": "CRDT", "status": "BOOK", "booking_date": "2026-09-29"}
        ], "continuation_key": null}
    """.trimIndent()

    private val sinCuenta = conCuenta.replace(Regex(",\\s*\"creditor_account\": \\{[^}]*\\}"), "")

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

    /** Lo que se le ha pedido al banco en la última lectura de movimientos: desde qué día. */
    private fun desdeDeLaLectura(): LocalDate {
        e.recibida() // el saldo
        val pedida = e.recibida().url
        return LocalDate.parse(pedida.queryParameter("date_from"))
    }

    @Test
    fun seGuardaAunqueHayaConceptoYSeEnsenaEnElDetalle() = runTest {
        conectarTr(conCuenta)
        assertEquals("ES00 0000 0000 0000 0000 4444", fila("T-1").counterpartyAccount)
        assertEquals("Transferencia Interna", fila("T-1").description)
        assertNull(fila("T-2").counterpartyAccount)

        val detalle = RepositorioMovimientos(e.db, { Entorno.ORIGEN }, e.ahora).leerDetalle(tr, "er:T-1")!!
        val otra = detalle.otraParte!!
        assertEquals("ES00 0000 0000 0000 0000 4444", otra.iban)
        assertNull(otra.nuestra)
    }

    @Test
    fun unaLecturaQueLaTraeLaRellenaYUnaQueNoNoLaBorra() = runTest {
        conectarTr(sinCuenta)
        assertNull(fila("T-1").counterpartyAccount)
        val categoria = fila("T-1").category

        e.t += dia
        e.responder(Respuestas.SALDOS)
        e.responder(conCuenta)
        assertEquals(1, e.lector.leerTodas(null)!!.cambiados)
        assertEquals("ES00 0000 0000 0000 0000 4444", fila("T-1").counterpartyAccount)
        assertEquals(categoria, fila("T-1").category)

        e.t += dia
        e.responder(Respuestas.SALDOS)
        e.responder(sinCuenta)
        assertEquals(0, e.lector.leerTodas(null)!!.cambiados)
        assertEquals("ES00 0000 0000 0000 0000 4444", fila("T-1").counterpartyAccount)
    }

    @Test
    fun trasActualizarCadaCuentaSeReleeEnteraUnaVez() = runTest {
        conectarTr(conCuenta)
        val releidas = HashSet<String>()
        val lector = LectorBancos(
            e.repo, e.sesiones, e.clientes, e.ahora, e.reloj,
            releerEntera = object : LectorBancos.ReleerEntera {
                override fun falta(cuentaId: String) = cuentaId !in releidas
                override fun hecha(cuentaId: String) {
                    releidas += cuentaId
                }
            },
        )
        val hoy = LocalDate.parse("2026-10-02")

        // Recién leída, la siguiente lectura pediría solo los últimos días; esta vez, los 90.
        e.t += dia
        e.responder(Respuestas.SALDOS)
        e.responder(conCuenta)
        assertTrue(lector.leerTodas(null)!!.ok)
        val entera = desdeDeLaLectura()
        assertFalse(entera.isAfter(hoy.minusDays(LectorBancos.DIAS_MAXIMOS.toLong() - 2)))
        assertTrue(tr in releidas)

        // Ya releída: vuelve a la ventana de siempre.
        e.t += dia
        e.responder(Respuestas.SALDOS)
        e.responder(conCuenta)
        lector.leerTodas(null)
        assertTrue(desdeDeLaLectura().isAfter(entera.plusDays(60)))
    }
}
