package es.carteraconjunta.app.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.ModoTema
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.ui.componentes.Cargando
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La apariencia que cada persona elige en su móvil: el tema, ocultar los importes de Inicio y la tarjeta de los primeros
 * pasos cerrada. Se guardan, se leen sin fallar aunque lo guardado sea raro, y el tema se aplica al momento.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AparienciaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Test
    fun sinNadaGuardadoElTemaEsElDelMovilLosImportesSeVenYLosPasosEstanAbiertos() {
        val preferencias = Preferencias(app)
        assertEquals(ModoTema.SISTEMA, preferencias.tema.value)
        assertFalse(preferencias.importesOcultos.value)
        assertFalse(preferencias.primerosPasosCerrados.value)
        assertEquals(0L, preferencias.ultimaExportacion)
    }

    @Test
    fun loElegidoSeVeAlMomentoYSeRecuerdaAlVolverAAbrir() {
        val preferencias = Preferencias(app)
        ModoTema.entries.forEach { modo ->
            preferencias.elegirTema(modo)
            assertEquals(modo, preferencias.tema.value)
            // Otra lectura de las preferencias, como al volver a abrir la app.
            assertEquals(modo, Preferencias(app).tema.value)
        }
        preferencias.ocultarImportes(true)
        preferencias.cerrarPrimerosPasos(true)
        preferencias.ultimaExportacion = 1_234L
        assertTrue(Preferencias(app).importesOcultos.value)
        assertTrue(Preferencias(app).primerosPasosCerrados.value)
        assertEquals(1_234L, Preferencias(app).ultimaExportacion)

        preferencias.ocultarImportes(false)
        preferencias.cerrarPrimerosPasos(false)
        assertFalse(Preferencias(app).importesOcultos.value)
        assertFalse(Preferencias(app).primerosPasosCerrados.value)
    }

    @Test
    fun unTemaQueEstaVersionNoConoceSeLeeComoElDelMovil() {
        app.getSharedPreferences("preferencias", Context.MODE_PRIVATE).edit().putString("tema", "sepia").commit()
        assertEquals(ModoTema.SISTEMA, Preferencias(app).tema.value)
    }

    @Test
    fun elTemaElegidoMandaSobreElDelMovilYCambiaSinVolverAAbrirLaApp() {
        var fondo = Color.Unspecified
        pantalla.setContent { TemaConjunta { fondo = MaterialTheme.colorScheme.background } }

        // El móvil de la prueba va en claro, y sin elegir nada la app también.
        pantalla.runOnIdle { assertEquals(EsquemaClaro.background, fondo) }
        app.preferencias.elegirTema(ModoTema.OSCURO)
        pantalla.runOnIdle { assertEquals(EsquemaOscuro.background, fondo) }
        app.preferencias.elegirTema(ModoTema.CLARO)
        pantalla.runOnIdle { assertEquals(EsquemaClaro.background, fondo) }
    }

    @Test
    @Config(qualifiers = "night")
    fun conElMovilEnOscuroElTemaClaroSigueSiendoClaro() {
        var fondo = Color.Unspecified
        pantalla.setContent { TemaConjunta { fondo = MaterialTheme.colorScheme.background } }

        pantalla.runOnIdle { assertEquals(EsquemaOscuro.background, fondo) }
        app.preferencias.elegirTema(ModoTema.CLARO)
        pantalla.runOnIdle { assertEquals(EsquemaClaro.background, fondo) }
    }

    @Test
    fun elEsqueletoDeLaEsperaSigueDiciendoCargandoALosLectoresDePantalla() {
        pantalla.setContent {
            TemaConjunta {
                Cargando()
                Cargando(compacto = true)
            }
        }
        // Una vez por esqueleto, no una por bloque.
        assertEquals(2, pantalla.onAllNodesWithText("Cargando…").fetchSemanticsNodes().size)
    }
}
