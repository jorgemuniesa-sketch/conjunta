package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.cartera.BaseDePrueba.Companion.WORLD
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import kotlinx.coroutines.flow.first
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
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FotoDiariaTest {

    private val base = BaseDePrueba()

    /** Jueves 1 de octubre de 2026 a las 23:00 de Madrid; cada prueba mueve el reloj. */
    private var instante: Instant = Instant.parse("2026-10-01T21:00:00Z")
    private val panel = RepositorioPanel(base.db, base.ahora) { instante }
    private val cartera = RepositorioCartera(base.db, base.origen, base.ahora)
    private val precios = RepositorioPrecios(base.db, base.origen, base.ahora)
    private val hoy = LocalDate.parse("2026-10-01")
    private val zonaDelMovil: TimeZone = TimeZone.getDefault()

    @After
    fun cerrar() {
        TimeZone.setDefault(zonaDelMovil)
        base.close()
    }

    private suspend fun conCarteraYCuenta() {
        cartera.guardarFondo(WORLD)
        cartera.guardarParticipaciones(
            Participaciones(Persona.P1, WORLD.isin, BigDecimal("2"), BigDecimal("90"), LocalDate.parse("2026-09-01"), OrigenParticipaciones.MANUAL),
        )
        base.cuenta("ib", "conjunta", banco = "Ibercaja", saldoCentimos = 150000)
        precios.guardar(listOf(Precio(WORLD.isin, LocalDate.parse("2026-09-30"), BigDecimal("100"), FuentePrecio.EODHD)))
    }

    @Test
    fun sinDatosNoHayFoto() = runTest {
        assertNull(panel.hacerFoto())
        assertFalse(panel.hayFoto(hoy))
    }

    @Test
    fun repetirLaFotoDelDiaLaSustituyeSinDuplicar() = runTest {
        conCarteraYCuenta()

        val primera = panel.hacerFoto()!!
        assertEquals(hoy, primera.fecha)
        assertEquals(Dinero(20000), primera.valorCartera)
        assertEquals(Dinero(20000), primera.valorP1)
        assertEquals(Dinero(150000), primera.efectivo)
        assertFalse(primera.estimada)
        panel.hacerFoto()
        assertEquals(1, base.contar("snapshots"))
        assertTrue(panel.hayFoto(hoy))
        // La segunda no cambia nada: ni se escribe ni se apunta otra vez.
        assertEquals(1, base.contar("sync_runs", "kind = 'foto'"))

        // Llega el cierre del día: la foto de hoy se rehace con él y sigue habiendo una sola.
        precios.guardar(listOf(Precio(WORLD.isin, hoy, BigDecimal("110"), FuentePrecio.EODHD)))
        instante = Instant.parse("2026-10-01T21:30:00Z")
        assertEquals(Dinero(22000), panel.hacerFoto()!!.valorCartera)
        assertEquals(1, base.contar("snapshots"))
        assertEquals(2, base.contar("sync_runs", "kind = 'foto'"))

        val datos = panel.datos.first()
        assertEquals(Dinero(22000), datos.fotos.single().valorCartera)
        assertEquals(mapOf(WORLD.isin to WORLD.nombre), datos.nombres)
    }

    @Test
    fun laFotoLlevaLaFechaDeMadridDelMomentoEnQueSeHace() = runTest {
        conCarteraYCuenta()
        // Las 23:59 del jueves 1 en Madrid.
        instante = Instant.parse("2026-10-01T21:59:00Z")
        assertEquals(hoy, panel.hacerFoto()!!.fecha)
        // La tarea de la noche se retrasa y corre a las 00:05 del viernes 2: es la foto del viernes, no otra del jueves.
        instante = Instant.parse("2026-10-01T22:05:00Z")
        assertEquals(LocalDate.parse("2026-10-02"), panel.hacerFoto()!!.fecha)
        assertEquals(2, base.contar("snapshots"))
        assertTrue(panel.hayFoto(hoy))
        assertTrue(panel.hayFoto(LocalDate.parse("2026-10-02")))
        assertFalse(panel.hayFoto(LocalDate.parse("2026-10-03")))
    }

    @Test
    fun laZonaHorariaDelMovilNoCambiaElDiaDeLaFoto() = runTest {
        conCarteraYCuenta()
        // Las 00:30 del viernes 2 en Madrid: en Los Ángeles aún es jueves por la tarde y en Auckland ya es mediodía.
        instante = Instant.parse("2026-10-01T22:30:00Z")
        for (zona in listOf("America/Los_Angeles", "Pacific/Auckland", "UTC")) {
            TimeZone.setDefault(TimeZone.getTimeZone(zona))
            assertEquals(zona, LocalDate.parse("2026-10-02"), panel.hacerFoto()!!.fecha)
        }
        assertEquals(1, base.contar("snapshots"))
        assertEquals("2026-10-02", base.db.cartera().fotos().first().single().date)
    }
}
