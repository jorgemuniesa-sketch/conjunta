package es.carteraconjunta.app.ui.componentes

import org.junit.Assert.assertEquals
import org.junit.Test

/** Cuánto hace de algo, como lo diría una persona: `ahora mismo`, minutos, horas, `ayer` y días. Sin Android. */
class TiempoRelativoTest {

    private val ahora = 1_800_000_000_000L
    private val minuto = 60_000L
    private val hora = 60 * minuto
    private val dia = 24 * hora

    private fun hace(pasado: Long) = Hace.entre(ahora - pasado, ahora)

    @Test
    fun menosDeUnMinutoEsAhoraMismo() {
        assertEquals(Hace.Ahora, hace(0))
        assertEquals(Hace.Ahora, hace(minuto - 1))
    }

    @Test
    fun unMomentoQueElRelojDeEsteMovilAunNoHaAlcanzadoTambienEsAhoraMismo() {
        // La hora de una lectura la pone el reloj de los cambios, que puede ir algo adelantado.
        assertEquals(Hace.Ahora, hace(-5 * minuto))
    }

    @Test
    fun hastaLaHoraSeCuentaEnMinutosHaciaAbajo() {
        assertEquals(Hace.Minutos(1), hace(minuto))
        assertEquals(Hace.Minutos(35), hace(35 * minuto + 59_000))
        assertEquals(Hace.Minutos(59), hace(hora - 1))
    }

    @Test
    fun hastaElDiaSeCuentaEnHorasHaciaAbajo() {
        assertEquals(Hace.Horas(1), hace(hora))
        assertEquals(Hace.Horas(3), hace(3 * hora + 59 * minuto))
        assertEquals(Hace.Horas(23), hace(dia - 1))
    }

    @Test
    fun entreUnDiaYDosEsAyerYDespuesSeCuentaEnDias() {
        assertEquals(Hace.Ayer, hace(dia))
        assertEquals(Hace.Ayer, hace(2 * dia - 1))
        assertEquals(Hace.Dias(2), hace(2 * dia))
        assertEquals(Hace.Dias(12), hace(12 * dia + 5 * hora))
    }
}
