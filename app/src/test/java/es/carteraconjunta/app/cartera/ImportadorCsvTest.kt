package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.cartera.BaseDePrueba.Companion.WORLD
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImportadorCsvTest {

    private val base = BaseDePrueba()
    private val importador = ImportadorCsv(base.db, base.origen, base.ahora)
    private val cartera = RepositorioCartera(base.db, base.origen, base.ahora)

    @After
    fun cerrar() = base.close()

    /** Exportación inventada con el formato de Trade Republic. */
    private val csv = """
        datetime,date,account_type,category,type,asset_class,name,symbol,shares,price,amount,fee,tax,currency,original_amount,original_currency,fx_rate,description,transaction_id,value_date,counterparty_name,counterparty_iban,payment_reference
        2026-09-01T09:15:00.000000Z,2026-09-01,DEFAULT,CASH,CUSTOMER_INBOUND,,,,,,1000.00,,,EUR,,,,Ingreso inventado,t-0001,2026-09-01,Persona Inventada,,
        2026-09-08T07:30:00.000000Z,2026-09-08,DEFAULT,TRADING,BUY,FUND,MSCI World inventado,IE00B4L5Y983,0.5,100.000000,-50.00,,,EUR,,,,Savings plan execution,t-0002,2026-09-10,,,
        2026-09-15T07:30:00.000000Z,2026-09-15,DEFAULT,TRADING,BUY,FUND,MSCI World inventado,IE00B4L5Y983,0.4,125.000000,-50.00,,,EUR,,,,Savings plan execution,t-0003,2026-09-17,,,
    """.trimIndent()

    @Test
    fun importarDosVecesNoDuplicaNada() = runTest {
        base.cuenta("tr-p1", "p1")
        base.movimiento("tr-p1", "m1", "2026-09-08", -5000)

        val primera = importador.importar(csv, Persona.P1, "export.csv")
        assertEquals(3, primera.nuevas)
        assertEquals(1, primera.etf)
        assertEquals(LocalDate.parse("2026-09-15"), primera.asOf)
        assertEquals(1, primera.movimientosCompletados)
        val sellos = base.db.cartera().participaciones().map { it.actualizadoEn }

        val segunda = importador.importar(csv, Persona.P1, "export.csv")
        assertEquals(0, segunda.nuevas)
        assertEquals(3, segunda.repetidas)
        assertEquals(0, segunda.movimientosCompletados)
        assertEquals(3, base.contar("tr_trades"))
        assertEquals(1, base.contar("imports"))
        assertEquals(1, base.contar("holdings"))
        assertEquals(sellos, base.db.cartera().participaciones().map { it.actualizadoEn })
    }

    @Test
    fun sustituyeLasParticipacionesDePartidaDeEsaPersona() = runTest {
        val manual = Participaciones(Persona.P1, "IE00B5BMR087", BigDecimal("2"), BigDecimal("400"), LocalDate.parse("2026-01-01"), OrigenParticipaciones.MANUAL)
        val deP2 = manual.copy(persona = Persona.P2)
        cartera.guardarParticipaciones(manual)
        cartera.guardarParticipaciones(deP2)

        importador.importar(csv, Persona.P1, "export.csv")

        val vivas = base.db.cartera().participaciones().mapNotNull { it.aModelo() }
        val world = vivas.single { it.persona == Persona.P1 }
        assertEquals(WORLD.isin, world.isin)
        assertEquals(0, BigDecimal("0.9").compareTo(world.participaciones))
        assertEquals(LocalDate.parse("2026-09-15"), world.aFecha)
        assertEquals(OrigenParticipaciones.CSV, world.origen)
        // Las de la otra persona no se tocan.
        assertTrue(vivas.any { it.persona == Persona.P2 })
    }

    @Test
    fun completaElConceptoDeLosMovimientosDeSuCuentaDeTradeRepublic() = runTest {
        base.cuenta("tr-p1", "p1")
        base.cuenta("tr-p2", "p2")
        base.movimiento("tr-p1", "m1", "2026-09-01", 100000, categoria = null)
        base.movimiento("tr-p2", "x1", "2026-09-01", 100000, categoria = null)
        importador.importar(csv, Persona.P1, "export.csv")
        assertEquals("Ingreso inventado", base.descripcion("tr-p1", "m1"))
        assertEquals("", base.descripcion("tr-p2", "x1"))
    }

    @Test
    fun unArchivoQueNoEsDeTradeRepublicSeRechaza() = runTest {
        val error = runCatching { importador.importar("fecha;importe\n2026-01-01;3", Persona.P1, "otro.csv") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertEquals(0, base.contar("imports"))
    }
}
