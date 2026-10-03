package es.carteraconjunta.app.pareja

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.pareja.DatosDePareja.CASA
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.pareja.AsignacionManual
import es.carteraconjunta.core.pareja.ClaveMovimiento
import es.carteraconjunta.core.pareja.MotivoAparte
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.Pista
import es.carteraconjunta.core.pareja.Reparto
import es.carteraconjunta.core.pareja.ResumenPareja
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/** El resumen de la cuenta conjunta leído de Room con los ajustes de este móvil. Datos inventados. */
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

    private fun resumen(): ResumenPareja = runBlocking { app.pareja.calcular() }

    private fun sql(sentencia: String) = app.db.openHelper.writableDatabase.execSQL(sentencia)

    @Test
    fun leeLosTraspasosEmparejadosLosTextosYLasCategorias() {
        val r = resumen()
        val mes = r.de(Periodo.ESTE_MES)
        assertTrue(r.hayConjunta)
        assertEquals(YearMonth.from(hoy), r.mes)
        assertEquals(Dinero(85_000), mes.de(Persona.P1))
        assertEquals(Dinero(80_000), mes.de(Persona.P2))
        assertEquals(Dinero(30_000), mes.sinIdentificar)
        assertEquals(Dinero(1_250), mes.gastos)
        assertEquals(
            mapOf("t1-entra" to Pista.TRASPASO, "luis" to Pista.TEXTO, "nadie" to Pista.NINGUNA),
            mes.aportaciones.associate { it.movimiento.id to it.pista },
        )
        assertEquals(listOf("interes" to MotivoAparte.INTERESES), mes.aparte.map { it.movimiento.id to it.motivo })
        assertEquals(Persona.P1, mes.equilibrio.delante)
        assertEquals(Dinero(5_000), mes.equilibrio.deMas)
    }

    @Test
    fun laContraparteTambienSeLee() {
        DatosDePareja.movimiento(app, CASA, "contraparte", hoy, 10_000, "TRANSFERENCIA", contraparte = "LUIS INVENTADO")
        assertEquals(Dinero(90_000), resumen().de(Periodo.ESTE_MES).de(Persona.P2))
    }

    @Test
    fun losNombresSonLosDeAjustes() {
        app.preferencias.guardarNombre(Persona.P2, "Recibida")
        val mes = resumen().de(Periodo.ESTE_MES)
        // Con otro nombre, la transferencia de Luis deja de reconocerse y la que dice «recibida» pasa a ser suya.
        assertEquals(Dinero(30_000), mes.de(Persona.P2))
        assertEquals(Dinero(80_000), mes.sinIdentificar)
    }

    @Test
    fun losAjustesDeEsteMovilCambianElResumen() {
        app.pareja.preferencias.apply {
            asignar(ClaveMovimiento(CASA, "nadie"), AsignacionManual.P2)
            asignar(ClaveMovimiento(CASA, "interes"), AsignacionManual.P1)
            asignar(ClaveMovimiento(CASA, "luis"), AsignacionManual.NO_ES)
            cambiarReparto(Reparto(70))
        }
        val r = resumen()
        val mes = r.de(Periodo.ESTE_MES)
        assertEquals(Reparto(70), r.reparto)
        assertEquals(Dinero(85_200), mes.de(Persona.P1))
        assertEquals(Dinero(30_000), mes.de(Persona.P2))
        assertEquals(Dinero.CERO, mes.sinIdentificar)
        assertEquals(listOf("luis" to MotivoAparte.MANUAL), mes.aparte.map { it.movimiento.id to it.motivo })
    }

    @Test
    fun unaPalabraPropiaIdentificaLoQueElNombreNo() {
        assertEquals(ResultadoPalabraPropia.ANADIDA, app.pareja.preferencias.anadirPalabra(Persona.P1, "transferencia recibida"))
        val mes = resumen().de(Periodo.ESTE_MES)
        assertEquals(Dinero(115_000), mes.de(Persona.P1))
        assertEquals(Dinero.CERO, mes.sinIdentificar)
    }

    @Test
    fun losMovimientosYLasCuentasBorradosNoCuentan() {
        sql("UPDATE movements SET borrado = 1 WHERE id = 'luis'")
        assertEquals(Dinero.CERO, resumen().de(Periodo.ESTE_MES).de(Persona.P2))

        // Sin la cuenta de Ana, su traspaso ya no se sabe de quién es: queda por el texto.
        sql("UPDATE accounts SET borrado = 1 WHERE id = 'de-ana'")
        val sinLaDeAna = resumen().de(Periodo.ESTE_MES)
        assertEquals(Dinero.CERO, sinLaDeAna.de(Persona.P1))
        assertEquals(Dinero(115_000), sinLaDeAna.sinIdentificar)

        sql("UPDATE accounts SET borrado = 1 WHERE id = 'casa'")
        val sinConjunta = resumen()
        assertFalse(sinConjunta.hayConjunta)
        assertFalse(sinConjunta.hayAportaciones)
    }

    @Test
    fun loDeHaceMasDeUnAnoNoEntra() {
        DatosDePareja.movimiento(app, CASA, "viejo", hoy.minusMonths(13), 99_000, "TRANSFERENCIA DE LUIS")
        DatosDePareja.movimiento(app, CASA, "reciente", hoy.withDayOfMonth(1).minusMonths(11), 10_000, "TRANSFERENCIA DE LUIS")
        assertEquals(Dinero(90_000), resumen().de(Periodo.DOCE_MESES).de(Persona.P2))
    }

    @Test
    fun elResumenVivoSeRecalculaAlCambiarLosAjustesYLosMovimientos() = runBlocking {
        val repo = app.pareja
        val primero = withTimeout(10_000) { repo.resumen.first { it != null } }!!
        assertEquals(Dinero(30_000), primero.de(Periodo.ESTE_MES).sinIdentificar)

        repo.preferencias.asignar(ClaveMovimiento(CASA, "nadie"), AsignacionManual.P2)
        val asignado = withTimeout(10_000) { repo.resumen.first { it?.de(Periodo.ESTE_MES)?.sinIdentificar == Dinero.CERO } }!!
        assertEquals(Dinero(110_000), asignado.de(Periodo.ESTE_MES).de(Persona.P2))

        // Un movimiento nuevo llega por Room (aquí con el DAO, que avisa del cambio en la tabla).
        app.db.bancos().guardarMovimientos(
            listOf(
                MovimientoE(
                    CASA, "nuevo", hoy.toString(), 5_000, "BIZUM DE ANA", null, "banco", "bizum", "auto", null, 2, "movil-a",
                ),
            ),
        )
        val conNuevo = withTimeout(10_000) { repo.resumen.first { it?.de(Periodo.ESTE_MES)?.de(Persona.P1) == Dinero(90_000) } }
        assertEquals(Dinero(90_000), conNuevo?.de(Periodo.ESTE_MES)?.de(Persona.P1))
    }
}
