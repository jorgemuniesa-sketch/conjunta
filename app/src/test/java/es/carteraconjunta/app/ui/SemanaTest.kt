package es.carteraconjunta.app.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.avisos.AperturaDesdeAviso
import es.carteraconjunta.app.avisos.Aviso
import es.carteraconjunta.app.avisos.CopiasApp
import es.carteraconjunta.app.avisos.Notificador
import es.carteraconjunta.app.capturas.DatosCapturas
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/**
 * Una semana normal de Ana, de punta a punta y en una sola pasada, con Inicio como viene la app: Inicio por la mañana,
 * de dónde sale el gasto del mes, un movimiento, una salida de Trade Republic sin concepto que es un Bizum (desde «Por
 * revisar»), la cartera, el aviso de cuadrar que abre la pantalla de cuadrar, el estado del móvil y una copia con
 * contraseña que se vuelve a abrir. Con la pareja inventada de las capturas ([DatosCapturas]: Ana y Luis).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class SemanaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.sembrarNombres()
        // Inicio como viene la app: corto.
        app.preferencias.disposicionInicio = null
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        runBlocking {
            DatosCapturas.sembrar(app)
            // Un Bizum enviado desde la Trade Republic de Luis: ni concepto ni notificación.
            app.db.bancos().guardarMovimientos(
                listOf(
                    MovimientoE(
                        DatosCapturas.BROKER, "semana-bizum", AppConjunta.hoyMadridFecha().toString(), -2_500, "", null, "banco",
                        null, null, null, System.currentTimeMillis(), "movil-semana",
                    ),
                ),
            )
            app.alCambiarMovimientos()
        }
    }

    @After
    fun recoger() {
        AperturaDesdeAviso.atendido()
        KeystoreDePrueba.quitar()
    }

    @Test
    fun unaSemanaDeUsoDePuntaAPunta() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }

        // Lunes por la mañana: Inicio corto, con lo de cada día, y lo demás oculto hasta que se pida.
        esperar("Lo que hay")
        esperar("Lleváis gastados", subcadena = true)
        listOf("Próximos cargos", "Cómo va la bolsa").forEach(::esperar)
        assertEquals(0, pantalla.onAllNodes(hasText("Vuestro colchón") and !hasClickAction()).fetchSemanticsNodes().size)

        // Cómo va el mes: del dibujo del gasto a sus categorías, y vuelta.
        pantalla.onNode(hasContentDescription("Gasto del mes", substring = true) and hasClickAction()).performScrollTo().performClick()
        esperar("Gastos por categoría")
        volverA("Inicio")
        esperar("Lo que hay")

        // Un movimiento: su detalle, con su categoría y su cuenta.
        pestana("Movimientos")
        val concepto = "Transferencia de Luis Gastos de Casa"
        irA(concepto)
        pantalla.onNode(hasText(concepto) and hasClickAction()).performClick()
        esperar("Categoría")
        pantalla.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) { pantalla.onAllNodesWithText("Categoría").fetchSemanticsNodes().isEmpty() }

        // Por revisar: la salida sin concepto de Trade Republic era un Bizum, y se pone con un toque.
        irA("sin saber de qué", subcadena = true)
        pantalla.onNode(hasText("sin saber de qué", substring = true) and hasClickAction()).performClick()
        esperar("Sin concepto")
        irA("Es un Bizum")
        pantalla.onNode(hasText("Es un Bizum") and hasClickAction()).performClick()
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            runBlocking { app.db.movimientos().buscarMovimiento(DatosCapturas.BROKER, "semana-bizum") }
                ?.let { it.category == "bizum" && it.categorySource == "manual" } == true
        }
        esperar("puesto en Bizum", subcadena = true)
        volverA("Movimientos")

        // La cartera.
        pestana("Cartera")
        esperar("Vuestros ETF")

        // Un aviso: el de cuadrar la cartera llega a este móvil y, al tocarlo, abre la pantalla de cuadrar de Ana.
        Notificador(app).publicar(listOf(Aviso.CarteraPorCuadrar("semana", Persona.P1, LocalDate.now().minusDays(40), 3)))
        val aviso = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        AperturaDesdeAviso.recoger(shadowOf(aviso.contentIntent).savedIntent)
        esperar("Guardar el cuadre")
        volverA("Cartera")
        esperar("Vuestros ETF")

        // El estado del móvil, desde Ajustes.
        pestana("Inicio")
        pantalla.onNode(hasText("Ajustes") and hasClickAction() and !ES_PESTANA).performClick()
        esperar("Vosotros")
        pantalla.onNode(hasText("Estado de este móvil") and hasClickAction() and !ES_PESTANA).performScrollTo().performClick()
        esperar("Batería")
        esperar("Versión de la app")
        volverA("Ajustes")
        esperar("Vosotros")

        // Una copia con contraseña: se guarda cifrada y solo se abre con ella.
        pantalla.onNode(hasText("Copias de los datos") and hasClickAction() and !ES_PESTANA).performScrollTo().performClick()
        esperar("Guardar una copia")
        val copia = ByteArrayOutputStream()
        runBlocking { CopiasApp.exportarYApuntar(app, copia, "una frase larga".toCharArray()) }
        val abierta = runBlocking { CopiasApp.leer(app, ByteArrayInputStream(copia.toByteArray()), "una frase larga".toCharArray()) }
        assertTrue(abierta.vivas("movements") > 0)
        assertTrue(app.preferencias.ultimaExportacion > 0)
        volverA("Ajustes")
        esperar("Vosotros")
    }

    private fun pestana(nombre: String) {
        pantalla.onNode(hasText(nombre) and ES_PESTANA).performClick()
    }

    private fun volverA(nombre: String) {
        pantalla.onNode(hasText(nombre) and hasClickAction() and !ES_PESTANA).performClick()
    }

    /** Desplaza la lista que lo tenga hasta [texto]: en una lista perezosa no está mientras no se ve. */
    private fun irA(texto: String, subcadena: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            runCatching {
                pantalla.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(texto, substring = subcadena))
            }.isSuccess
        }
    }

    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.esperarTexto(texto, subcadena, limite = ESPERA_MS)

    private companion object {
        const val ESPERA_MS = 15_000L
        val ES_PESTANA = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    }
}
