package es.carteraconjunta.app.pareja

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.pareja.DatosDePareja.CASA
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.ResumenConjunta
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/** Lo que entra, sale y queda en la cuenta conjunta, leído de Room en bruto. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioParejaTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()

    @Before
    fun datos() {
        DatosDePareja.nombres(app)
        DatosDePareja.mesEnCurso(app, hoy)
    }

    private fun resumen(): ResumenConjunta = runBlocking { app.pareja.calcular() }

    private fun sql(sentencia: String) = app.db.openHelper.writableDatabase.execSQL(sentencia)

    @Test
    fun cuentaTodoLoQueEntraYSaleDeLaConjuntaYNadaDeLasDemas() {
        val r = resumen()
        val mes = r.de(Periodo.ESTE_MES)
        assertTrue(r.hayConjunta)
        assertEquals(YearMonth.from(hoy), r.mes)
        // Todas las entradas, también el traspaso de la cuenta de Ana; la salida de su cuenta no es de la conjunta.
        assertEquals(Dinero(85_000 + 80_000 + 30_000 + 200), mes.entra)
        assertEquals(Dinero(1_250), mes.sale)
        assertEquals(Dinero(193_950), mes.queda)
        assertEquals(setOf("t1-entra", "luis", "nadie", "interes", "super"), mes.movimientos.map { it.id }.toSet())
        assertEquals(
            mapOf(Categoria.TRASPASO to Dinero(85_000), Categoria.OTROS_INGRESOS to Dinero(110_000), Categoria.INTERESES to Dinero(200)),
            mes.entradasPorCategoria,
        )
        assertEquals(mapOf(Categoria.SUPERMERCADO to Dinero(1_250)), mes.salidasPorCategoria)
        // El saldo de hoy es el de la conjunta, no el de la cuenta de Ana.
        assertEquals(Dinero(150_000), r.saldo)
    }

    @Test
    fun losMovimientosYLasCuentasBorradosNoCuentan() {
        sql("UPDATE movements SET borrado = 1 WHERE id = 'luis'")
        assertEquals(Dinero(115_200), resumen().de(Periodo.ESTE_MES).entra)

        // Sin la cuenta de Ana, el traspaso sigue entrando en la conjunta: es un movimiento suyo.
        sql("UPDATE accounts SET borrado = 1 WHERE id = 'de-ana'")
        assertEquals(Dinero(115_200), resumen().de(Periodo.ESTE_MES).entra)

        sql("UPDATE accounts SET borrado = 1 WHERE id = 'casa'")
        val sinConjunta = resumen()
        assertFalse(sinConjunta.hayConjunta)
        assertFalse(sinConjunta.hayMovimiento)
        assertNull(sinConjunta.saldo)
    }

    @Test
    fun lasFilasDeLosAcuerdosDeLaVersionDosNoCambianNada() {
        val antes = resumen()
        // Así llegan filas de los acuerdos que ya no se usan, de un móvil con la versión 2.
        sql("INSERT INTO pair_settings (id, value, actualizado_en, origen, borrado) VALUES ('reparto', '70', 5, 'movil-b', 0)")
        sql("INSERT INTO pair_settings (id, value, actualizado_en, origen, borrado) VALUES ('asignacion:casa/luis', 'no', 5, 'movil-b', 0)")
        assertEquals(antes, resumen())
        assertEquals(2, runBlocking { app.db.pareja().leer() }.size)
    }

    @Test
    fun loDeHaceMasDeUnAnoNoEntra() {
        DatosDePareja.movimiento(app, CASA, "viejo", hoy.minusMonths(13), 99_000, "TRANSFERENCIA")
        DatosDePareja.movimiento(app, CASA, "reciente", hoy.withDayOfMonth(1).minusMonths(11), 10_000, "TRANSFERENCIA")
        assertEquals(Dinero(195_200 + 10_000), resumen().de(Periodo.DOCE_MESES).entra)
    }

    @Test
    fun elResumenVivoSeRecalculaAlCambiarLosMovimientos() = runBlocking {
        val repo = app.pareja
        val primero = withTimeout(10_000) { repo.resumen.first { it != null } }!!
        assertEquals(Dinero(1_250), primero.de(Periodo.ESTE_MES).sale)

        // Un movimiento nuevo llega por Room (aquí con el DAO, que avisa del cambio en la tabla).
        app.db.bancos().guardarMovimientos(
            listOf(
                MovimientoE(CASA, "nuevo", hoy.toString(), -5_000, "RECIBO LUZ", null, "banco", "hogar", "auto", null, 2, "movil-a"),
            ),
        )
        val conNuevo = withTimeout(10_000) { repo.resumen.first { it?.de(Periodo.ESTE_MES)?.sale == Dinero(6_250) } }
        assertEquals(Dinero(5_000), conNuevo?.de(Periodo.ESTE_MES)?.salidasPorCategoria?.get(Categoria.HOGAR))
    }
}
