package es.carteraconjunta.app.escritorio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.ZonedDateTime

/** Cuándo se ven cifras en los widgets: como el bloqueo de la app, con su mismo margen. */
class VentanaCifrasTest {

    private val minuto = 60_000L

    @Test
    fun alArrancarVanTapadas() {
        val v = VentanaCifras()
        assertFalse(v.visibles(1_000, desbloqueada = false))
        // Aunque el bloqueo diga otra cosa: sin haber visto la app no se sabe nada.
        assertFalse(v.visibles(1_000, desbloqueada = true))
        assertNull(v.tapanEn(1_000))
    }

    @Test
    fun conLaAppDelanteSiguenAlBloqueo() {
        val v = VentanaCifras()
        v.alVolver()
        assertFalse(v.visibles(0, desbloqueada = false))
        assertTrue(v.visibles(0, desbloqueada = true))
        assertNull(v.tapanEn(0))
    }

    @Test
    fun trasSalirDesbloqueadaSeVenCincoMinutos() {
        val v = VentanaCifras()
        v.alVolver()
        v.alSalir(10 * minuto, desbloqueada = true)
        // El estado del bloqueo en segundo plano no cuenta: la app no lo mira hasta volver.
        assertTrue(v.visibles(10 * minuto, desbloqueada = false))
        assertTrue(v.visibles(15 * minuto, desbloqueada = true))
        assertFalse(v.visibles(15 * minuto + 1, desbloqueada = true))
        assertEquals(5 * minuto + 1, v.tapanEn(10 * minuto))
        assertEquals(0L, v.tapanEn(20 * minuto))
    }

    @Test
    fun trasSalirBloqueadaNadaSeVe() {
        val v = VentanaCifras()
        v.alVolver()
        v.alSalir(0, desbloqueada = false)
        assertFalse(v.visibles(0, desbloqueada = true))
        assertNull(v.tapanEn(0))
    }

    @Test
    fun unRelojQueVaHaciaAtrasNoDestapa() {
        val v = VentanaCifras()
        v.alSalir(10 * minuto, desbloqueada = true)
        assertFalse(v.visibles(9 * minuto, desbloqueada = true))
    }

    @Test
    fun volverYSalirDeNuevoEmpiezaOtroMargen() {
        val v = VentanaCifras()
        v.alSalir(0, desbloqueada = true)
        v.alVolver()
        v.alSalir(4 * minuto, desbloqueada = true)
        assertTrue(v.visibles(8 * minuto, desbloqueada = false))
    }

    @Test
    fun laMedianocheEsLaDeMadrid() {
        // 23:30 en Madrid (21:30 UTC en verano): faltan 30 minutos y el margen.
        val ahora = ZonedDateTime.parse("2026-07-10T21:30:00Z")
        assertEquals(Duration.ofMinutes(31), TareasEscritorio.hastaMedianoche(ahora))
        // Justo a medianoche, la siguiente.
        val medianoche = ZonedDateTime.parse("2026-07-10T22:00:00Z")
        assertEquals(Duration.ofHours(24).plusMinutes(1), TareasEscritorio.hastaMedianoche(medianoche))
    }
}
