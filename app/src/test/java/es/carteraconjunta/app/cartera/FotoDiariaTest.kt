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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FotoDiariaTest {

    private val base = BaseDePrueba()
    private val panel = RepositorioPanel(base.db, base.ahora)
    private val cartera = RepositorioCartera(base.db, base.origen, base.ahora)
    private val hoy = LocalDate.parse("2026-10-01")

    @After
    fun cerrar() = base.close()

    @Test
    fun sinDatosNoHayFoto() = runTest {
        assertNull(panel.hacerFoto(hoy))
        assertFalse(panel.hayFoto(hoy))
    }

    @Test
    fun repetirLaFotoDelDiaLaSustituyeSinDuplicar() = runTest {
        cartera.guardarFondo(WORLD)
        cartera.guardarParticipaciones(
            Participaciones(Persona.P1, WORLD.isin, BigDecimal("2"), BigDecimal("90"), LocalDate.parse("2026-09-01"), OrigenParticipaciones.MANUAL),
        )
        base.cuenta("ib", "conjunta", banco = "Ibercaja", saldoCentimos = 150000)
        RepositorioPrecios(base.db, base.origen, base.ahora)
            .guardar(listOf(Precio(WORLD.isin, LocalDate.parse("2026-09-30"), BigDecimal("100"), FuentePrecio.EODHD)))

        val primera = panel.hacerFoto(hoy)!!
        assertEquals(Dinero(20000), primera.valorCartera)
        assertEquals(Dinero(20000), primera.valorP1)
        assertEquals(Dinero(150000), primera.efectivo)
        assertFalse(primera.estimada)
        panel.hacerFoto(hoy)
        assertEquals(1, base.contar("snapshots"))
        assertTrue(panel.hayFoto(hoy))

        val datos = panel.datos.first()
        assertEquals(1, datos.fotos.size)
        assertEquals(mapOf(WORLD.isin to WORLD.nombre), datos.nombres)
    }
}
