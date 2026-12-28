package es.carteraconjunta.app.movimientos

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

/**
 * El mes de la pestaña Movimientos: mientras nadie elige otro, el de hoy, también cuando la app se recupera al día
 * siguiente con lo que Android guardó. Uno elegido a mano se conserva.
 */
class MesALaVistaTest {

    private val diciembre = YearMonth.of(2026, 12)
    private val enero = YearMonth.of(2027, 1)

    @Test
    fun sinElegirNadaSigueAlMesEnCursoAunqueCambieElAno() {
        val guardado = textoDelMes(diciembre, actual = diciembre)
        assertEquals(diciembre, mesALaVista(guardado, actual = diciembre))
        assertEquals(enero, mesALaVista(guardado, actual = enero))
    }

    @Test
    fun unMesElegidoAManoSeConserva() {
        val guardado = textoDelMes(YearMonth.of(2026, 11), actual = diciembre)
        assertEquals(YearMonth.of(2026, 11), mesALaVista(guardado, actual = enero))
    }

    @Test
    fun loQueNoSeEntiendeOUnMesFuturoEsElDeAhora() {
        assertEquals(enero, mesALaVista("no es un mes", actual = enero))
        assertEquals(enero, mesALaVista("2027-02", actual = enero))
    }
}
