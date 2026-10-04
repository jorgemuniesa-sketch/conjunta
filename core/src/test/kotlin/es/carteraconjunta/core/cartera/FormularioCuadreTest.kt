package es.carteraconjunta.core.cartera

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Cuadre
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Lo que se escribe al cuadrar con Trade Republic. Datos inventados. */
class FormularioCuadreTest {

    private val hoy = LocalDate.of(2026, 10, 4)
    private val world = "IE00B4L5Y983"
    private val sp = "IE00B5BMR087"

    private fun validar(vararg lineas: LineaCuadre) = FormularioCuadre.validar(Persona.P1, hoy, lineas.toList())

    private fun errores(vararg lineas: LineaCuadre) = (validar(*lineas) as Resultado.Errores).porCampo

    @Test
    fun cadaLineaRellenaEsUnCuadreDeHoy() {
        val r = validar(LineaCuadre(world, "147,1016"), LineaCuadre(sp, " 20.25 ", "598,10"), LineaCuadre("IE00INVENTADO", ""))
        assertEquals(
            listOf(
                Cuadre(Persona.P1, world, hoy, BigDecimal("147.1016")),
                Cuadre(Persona.P1, sp, hoy, BigDecimal("20.25"), BigDecimal("598.10")),
            ),
            (r as Resultado.Valido).valor,
        )
    }

    @Test
    fun ceroParticipacionesVale() {
        val r = validar(LineaCuadre(world, "0")) as Resultado.Valido
        assertEquals(0, BigDecimal.ZERO.compareTo(r.valor.single().participaciones))
    }

    @Test
    fun hayQueRellenarAlgunaLinea() {
        assertEquals(setOf(FormularioCuadre.CAMPO_LINEAS), errores(LineaCuadre(world, ""), LineaCuadre(sp, "  ")).keys)
        assertEquals(setOf(FormularioCuadre.CAMPO_LINEAS), (FormularioCuadre.validar(Persona.P1, hoy, emptyList()) as Resultado.Errores).porCampo.keys)
    }

    @Test
    fun lasParticipacionesTienenQueSerUnNumeroConSeisDecimalesComoMucho() {
        for (malo in listOf("abc", "-1", "1,2345678", "1.000.000.000", "1,2,3")) {
            assertEquals(malo, setOf(FormularioCuadre.campoParticipaciones(world)), errores(LineaCuadre(world, malo)).keys)
        }
        // Los ceros de la derecha no cuentan como decimales, y los miles con punto valen.
        assertTrue(validar(LineaCuadre(world, "1,23456700")) is Resultado.Valido)
        assertEquals(BigDecimal("1234.5"), (validar(LineaCuadre(world, "1.234,5")) as Resultado.Valido).valor.single().participaciones)
    }

    @Test
    fun elPrecioMedioEsOpcionalYSoloValeConParticipaciones() {
        assertEquals(setOf(FormularioCuadre.campoPrecio(world)), errores(LineaCuadre(world, "10", "cero")).keys)
        assertEquals(setOf(FormularioCuadre.campoPrecio(world)), errores(LineaCuadre(world, "10", "0")).keys)
        // Sin participaciones no hay precio medio que valga.
        assertEquals(setOf(FormularioCuadre.campoPrecio(world)), errores(LineaCuadre(world, "0", "90")).keys)
        assertEquals(setOf(FormularioCuadre.campoParticipaciones(world)), errores(LineaCuadre(world, "", "90")).keys)
    }

    @Test
    fun unErrorEnUnaLineaNoGuardaLasDemas() {
        val e = errores(LineaCuadre(world, "147,1016"), LineaCuadre(sp, "muchas"))
        assertEquals(setOf(FormularioCuadre.campoParticipaciones(sp)), e.keys)
    }

    @Test
    fun laDiferenciaEsGrandeSiPasaDeLoQueExplicaEstimarConElCierre() {
        fun d(calculadas: String, estimadas: String, reales: String) =
            FormularioCuadre.diferencia(BigDecimal(calculadas), BigDecimal(estimadas), BigDecimal(reales))
        // 147,10 calculadas, de las que 1,00 venían de cuatro compras estimadas: el margen es 0,05.
        with(d("147.10", "1.00", "147.13")) {
            assertEquals(BigDecimal("0.03"), participaciones)
            assertFalse(grande)
        }
        with(d("147.10", "1.00", "147.05")) {
            assertEquals(BigDecimal("-0.05"), participaciones)
            assertFalse(grande)
        }
        // Falta una compra entera de 0,25: no lo explica el cierre.
        assertTrue(d("147.10", "1.00", "147.35").grande)
        assertTrue(d("147.10", "1.00", "146.80").grande)
        // Sin compras estimadas, cualquier diferencia de más de una milésima es que ha pasado algo que la app no vio.
        assertFalse(d("10", "0", "10.001").grande)
        assertTrue(d("10", "0", "10.002").grande)
        assertFalse(d("10", "0", "10").grande)
    }
}
