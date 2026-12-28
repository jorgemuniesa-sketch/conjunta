package es.carteraconjunta.app.capturas

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import java.util.concurrent.TimeUnit
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.inicioEntero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.security.KeyPairGenerator
import java.util.Base64

/**
 * Lo común de las pruebas que pintan pantallas: montar la app o un trozo, moverse por ella y guardar las fotos como PNG
 * en `app/build/capturas/`, en claro y en oscuro. Cada módulo puede tener su clase de capturas heredando de esta.
 *
 * No corre en CI: solo con la variable de entorno `CAPTURAS=1`, y entonces es lenta:
 * `CAPTURAS=1 herramientas/gradle-local.sh :app:testDebugUnitTest --tests 'es.carteraconjunta.app.capturas.*' --rerun`.
 *
 * Las capturas son a tamaño de móvil (411 × 891 dp). Con `CAPTURAS_ALTAS=1` (o la propiedad `capturas.altas`), las
 * pantallas con desplazamiento se guardan además enteras, con `-alto` en el nombre.
 *
 * Algunos pasos pueden fallar sin que la app esté mal (un diálogo con campos de texto no llega a reposar en
 * Robolectric): las capturas hechas hasta ese paso quedan guardadas igual.
 */
abstract class CapturasBase {

    @get:Rule
    val pantalla = createEmptyComposeRule()

    protected val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun preparar() {
        // No es una prueba de CI: pinta decenas de pantallas y depende de cómo dibuja Robolectric. Solo si se pide.
        assumeTrue("Las capturas solo se hacen con CAPTURAS=1", System.getenv("CAPTURAS") == "1")
        KeystoreDePrueba.poner()
        Camara.preparar()
        // Un diálogo con campos de texto no reposa nunca aquí (ver fotoDeDialogoConCampos): que no se esperen 60 s.
        esperaDeReposo(ESPERA_REPOSO_S)
    }

    @After
    fun recoger() {
        KeystoreDePrueba.quitar()
        esperaDeReposo(60)
    }

    // ---- Lo que hace falta para montar la app y hacer las fotos ----

    /**
     * Ana y Luis, y su Inicio con todas las tarjetas a la vista ([inicioEntero]): las capturas de cada módulo buscan la
     * suya. Las de Inicio como viene de fábrica lo vuelven a dejar así ([CapturasInicioTest]).
     */
    protected fun configurar() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.sembrarNombres()
        app.inicioEntero()
    }

    protected fun sembrar() = runBlocking { DatosCapturas.sembrar(app) }

    /** Una clave RSA recién generada: no es de nadie ni abre nada. */
    protected fun claveInventada(): ClavePrivada {
        val par = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        return ClavePrivada.dePkcs8Base64(Base64.getEncoder().encodeToString(par.private.encoded))
    }

    /**
     * Monta [contenido] (la app entera si no se dice otra cosa) y ejecuta [pasos] una vez en claro y otra en oscuro.
     * Con las capturas altas activadas, repite los pasos por cada foto alta con la ventana de la altura que necesita.
     */
    protected fun escena(contenido: @Composable () -> Unit = { PantallaPrincipal(app) }, pasos: Escena.() -> Unit) {
        for (oscuro in listOf(false, true)) {
            reponer()
            val altas = montar(ALTO_MOVIL, oscuro, contenido) { Escena(it, oscuro, null).apply(pasos).altas }
            if (!ALTAS) continue
            altas.forEach { (nombre, alto) ->
                reponer()
                montar(alto, oscuro, contenido) {
                    try {
                        Escena(it, oscuro, nombre).pasos()
                    } catch (hecha: FotoAltaHecha) {
                        // Ya está la foto que se buscaba: el resto de los pasos no hace falta.
                    }
                }
            }
        }
    }

    /**
     * Cada pasada empieza igual: con la vista total y los importes a la vista. Los dos se recuerdan en el móvil, y una
     * pasada que se corta en una foto alta (o que acaba en otra vista) los dejaría cambiados para la siguiente.
     */
    private fun reponer() {
        app.preferencias.elegirVista(Vista.TOTAL)
        app.preferencias.ocultarImportes(false)
    }

    /** Espresso llega con las pruebas de Compose pero no está a la vista al compilar: se le habla por reflexión. */
    protected fun esperaDeReposo(segundos: Long) {
        Class.forName("androidx.test.espresso.IdlingPolicies")
            .getMethod("setMasterPolicyTimeout", Long::class.javaPrimitiveType, TimeUnit::class.java)
            .invoke(null, segundos, TimeUnit.SECONDS)
    }

    protected fun <T> montar(
        altoDp: Int,
        oscuro: Boolean,
        contenido: @Composable () -> Unit,
        anchoDp: Int = ANCHO_MOVIL,
        usar: (ActivityScenario<ComponentActivity>) -> T,
    ): T {
        val postura = if (anchoDp > altoDp) "land" else "port"
        RuntimeEnvironment.setQualifiers("es-rES-w${anchoDp}dp-h${altoDp}dp-$postura-${if (oscuro) "night" else "notnight"}-xhdpi")
        return ActivityScenario.launch(ComponentActivity::class.java).use { escenario ->
            escenario.onActivity { it.setContent { TemaConjunta { contenido() } } }
            usar(escenario)
        }
    }

    protected class FotoAltaHecha : RuntimeException()

    /**
     * Los clics y las fotos de una pantalla ya montada. [soloAlta] es el nombre de la foto alta que se está haciendo
     * (la ventana ya tiene su altura): las demás fotos no se guardan.
     *
     * El reloj de las animaciones lo lleva la prueba a mano ([reposar]): así las fotos salen con los fundidos y los
     * gráficos terminados, y una animación sin fin (un indicador de «cargando») no deja la prueba esperando.
     */
    protected inner class Escena(private val escenario: ActivityScenario<ComponentActivity>, oscuro: Boolean, private val soloAlta: String?) {
        private val modo = if (oscuro) "oscuro" else "claro"

        /** Fotos altas pedidas y la altura en dp que necesita cada una para que quepa todo. */
        val altas = mutableListOf<Pair<String, Int>>()

        init {
            pantalla.mainClock.autoAdvance = false
            reposar()
        }

        /**
         * La foto de un diálogo con campos de texto. En Robolectric ese diálogo no llega a reposar (su ventana y el
         * campo se miden una y otra vez), así que no se puede esperar a un texto: se le da un momento y se fotografía.
         * Después de esta foto la escena se acaba.
         */
        fun fotoDeDialogoConCampos(nombre: String) {
            if (soloAlta != null) return
            pantalla.mainClock.advanceTimeBy(ANIMACIONES_MS)
            runCatching { pantalla.waitForIdle() }
            guardar("$nombre-$modo")
        }

        fun foto(nombre: String, alta: Boolean = false) {
            reposar(ANIMACIONES_MS)
            if (soloAlta == null) {
                guardar("$nombre-$modo")
                if (alta) altas += nombre to altoNecesario()
            } else if (soloAlta == nombre) {
                guardar("$nombre-alto-$modo")
                throw FotoAltaHecha()
            }
        }

        private fun guardar(nombre: String) {
            escenario.onActivity { actividad ->
                val foto = Camara.foto(actividad)
                assertTrue("La captura $nombre está vacía", foto.width > 0 && foto.height > 0)
                Camara.guardar(foto, File(CARPETA, "$nombre.png"))
            }
        }

        /**
         * La altura con la que la pantalla se ve entera: la del móvil más lo que le queda por desplazar. Las listas
         * perezosas no saben lo que miden hasta que se pintan, así que para ellas se usa una altura fija.
         */
        private fun altoNecesario(): Int {
            val principal = pantalla.onAllNodes(DESPLAZABLE).fetchSemanticsNodes().maxByOrNull { it.size.height } ?: return ALTO_MOVIL
            if (principal.config.contains(SemanticsActions.ScrollToIndex)) return ALTO_LISTAS
            val rango = principal.config[SemanticsProperties.VerticalScrollAxisRange]
            return (ALTO_MOVIL + rango.maxValue() / DENSIDAD + 1).toInt().coerceAtMost(ALTO_MAXIMO)
        }

        /** Deja pasar [ms] del reloj de las animaciones y lo que haya pendiente en el hilo principal. */
        private fun reposar(ms: Long = PASO_MS) {
            pantalla.mainClock.advanceTimeBy(ms)
            // Si lo que se acaba de abrir es un diálogo con campos de texto, no reposa (ver fotoDeDialogoConCampos).
            runCatching { pantalla.waitForIdle() }
        }

        /** Avanza fotograma a fotograma hasta que se cumple: los datos llegan de Room por flujos, desde otros hilos. */
        private fun hasta(que: String, condicion: () -> Boolean) {
            val limite = System.nanoTime() + (if (SUELTAS) ESPERA_SUELTAS_MS else ESPERA_MS) * 1_000_000
            while (true) {
                pantalla.mainClock.advanceTimeByFrame()
                pantalla.waitForIdle()
                if (condicion()) return
                if (System.nanoTime() > limite) throw AssertionError("No llega: $que")
                Thread.sleep(5)
            }
        }

        /** Espera a que haya en pantalla un texto o, con [falta], a que deje de haberlo. */
        fun esperar(texto: String, subcadena: Boolean = false, enLista: Boolean = false, falta: Boolean = false) {
            siLlega(texto) {
                if (enLista && !falta) irA(texto, subcadena)
                hasta("«$texto»") { pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() != falta }
            }
        }

        /**
         * Con `CAPTURAS_SUELTAS=1`, lo que no llega no corta la escena: se apunta en `no-llega.txt` y se sigue con el paso
         * siguiente. Tras cambiar textos o pantallas, así salen de una vez todas las fotos y la lista de lo que hay que
         * poner al día.
         */
        private fun siLlega(que: String, paso: () -> Unit) {
            if (!SUELTAS) return paso()
            try {
                paso()
            } catch (e: AssertionError) {
                val linea = Thread.currentThread().stackTrace.firstOrNull { it.fileName?.startsWith("Capturas") == true && it.fileName != "CapturasBase.kt" }
                File(CARPETA, "no-llega.txt").appendText("${linea?.fileName}:${linea?.lineNumber} $modo «$que»\n")
            }
        }

        /** Pulsa lo que lleva ese texto (o esa descripción). Con varios iguales, el de la posición [indice]. */
        fun pulsar(texto: String, indice: Int = 0, enLista: Boolean = false, subcadena: Boolean = false) {
            siLlega("pulsar $texto") {
                if (enLista) irA(texto, subcadena)
                val candidatos = pantalla.onAllNodes((hasText(texto, subcadena) or hasContentDescription(texto, subcadena)) and hasClickAction())
                hasta("algo que pulsar con «$texto»") { candidatos.fetchSemanticsNodes().size > indice }
                traerALaVista(candidatos[indice].fetchSemanticsNode())
                candidatos[indice].performClick()
                reposar()
            }
        }

        /** Cambia de pestaña en la barra de abajo. */
        fun pestana(nombre: String) = siLlega("pestaña $nombre") {
            // Ajustes no está en la barra de abajo: es el botón de la cabecera.
            val papel = if (nombre == "Ajustes") Role.Button else Role.Tab
            pantalla.onNode(hasText(nombre) and SemanticsMatcher.expectValue(SemanticsProperties.Role, papel)).performClick()
            reposar()
        }

        /** Escribe en el campo con esa etiqueta, o en el primer campo de texto si no se dice cuál. */
        fun escribir(etiqueta: String?, texto: String) = siLlega("campo $etiqueta") {
            val campo = if (etiqueta != null) pantalla.onNode(hasText(etiqueta) and hasSetTextAction()) else pantalla.onAllNodes(hasSetTextAction()).onFirst()
            campo.performTextInput(texto)
            reposar()
        }

        /** Deja arriba del todo de la pantalla lo que lleva ese texto, para que la foto enseñe esa sección. */
        fun arriba(texto: String, enLista: Boolean = false) = siLlega("arriba $texto") {
            if (enLista) irA(texto, false)
            hasta("«$texto»") { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }
            val nodo = pantalla.onAllNodesWithText(texto).onFirst().fetchSemanticsNode()
            contenedorDesplazable(nodo)?.let { desplazar(it, nodo.positionInRoot.y - it.positionInRoot.y - MARGEN_ARRIBA_PX) }
        }

        /**
         * Si el nodo no se ve entero, desplaza lo justo para que se pueda pulsar. Se mide con la posición sin recortar:
         * los límites de un nodo que queda fuera de la vista llegan recortados a nada.
         */
        private fun traerALaVista(nodo: SemanticsNode) {
            val contenedor = contenedorDesplazable(nodo) ?: return
            val arriba = nodo.positionInRoot.y - contenedor.positionInRoot.y
            val abajo = arriba + nodo.size.height - contenedor.size.height
            when {
                abajo > 0 -> desplazar(contenedor, abajo + MARGEN_ARRIBA_PX)
                arriba < 0 -> desplazar(contenedor, arriba - MARGEN_ARRIBA_PX)
            }
        }

        private fun desplazar(contenedor: SemanticsNode, distancia: Float) {
            val suNodo = pantalla.onNode(SemanticsMatcher("el contenedor que se desplaza") { it.id == contenedor.id })
            suNodo.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distancia) }
            // El desplazamiento va animado y, cuanto más larga la pantalla, más tarda: un toque dado con la pantalla aún
            // moviéndose solo la detiene y no llega a lo que se quería pulsar. Se espera a que lleve unos fotogramas quieta.
            var anterior = Float.NaN
            var quietos = 0
            hasta("que la pantalla deje de moverse") {
                val posicion = suNodo.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
                quietos = if (posicion == anterior) quietos + 1 else 0
                anterior = posicion
                quietos >= FOTOGRAMAS_QUIETA
            }
            reposar()
        }

        private fun contenedorDesplazable(nodo: SemanticsNode): SemanticsNode? {
            var actual = nodo.parent
            while (actual != null) {
                if (DESPLAZABLE.matches(actual) && actual.config.contains(SemanticsActions.ScrollBy)) return actual
                actual = actual.parent
            }
            return null
        }

        /** En una lista perezosa, lo que aún no se ha pintado no existe: hay que ir hasta ello. */
        private fun irA(texto: String, subcadena: Boolean) {
            hasta("una lista") { pantalla.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
            val lista = pantalla.onAllNodes(hasScrollToNodeAction()).onFirst()
            // El desplazamiento de la prueba necesita que el reloj corra solo: con él parado no llega a moverse.
            pantalla.mainClock.autoAdvance = true
            // Si no llega, el motivo del último intento dice si es que no está en la lista o que la pantalla no reposa.
            var motivo: Throwable? = null
            try {
                hasta("«$texto» en la lista") {
                    runCatching { lista.performScrollToNode(hasText(texto, substring = subcadena)) }.onFailure { motivo = it }.isSuccess
                }
            } catch (noLlega: AssertionError) {
                throw AssertionError("${noLlega.message} (${motivo?.javaClass?.simpleName}: ${motivo?.message?.take(300)})", motivo)
            } finally {
                pantalla.mainClock.autoAdvance = false
            }
            reposar()
        }
    }

    protected companion object {
        const val ANCHO_MOVIL = 411
        const val ALTO_MOVIL = 891
        const val DENSIDAD = 2f

        /** Altura de las capturas altas de las listas perezosas, y la mayor que se usa para cualquier pantalla. */
        const val ALTO_LISTAS = 2600
        const val ALTO_MAXIMO = 6000
        const val MARGEN_ARRIBA_PX = 24f

        /** Fotogramas seguidos sin moverse con los que un desplazamiento se da por terminado. */
        const val FOTOGRAMAS_QUIETA = 5

        /** Lo que se deja pasar tras cada gesto, y antes de cada foto para que acaben los gráficos (el más lento, 900 ms). */
        const val PASO_MS = 400L
        const val ANIMACIONES_MS = 1_000L
        const val ESPERA_MS = 15_000L
        const val ESPERA_SUELTAS_MS = 3_000L
        const val ESPERA_REPOSO_S = 6L
        const val APP_ID = "0a1b2c3d-0000-4000-8000-0123456789ab"

        val CARPETA = File("build/capturas")
        val ALTAS: Boolean = (System.getProperty("capturas.altas") ?: System.getenv("CAPTURAS_ALTAS")).let { it == "1" || it == "true" }
        val SUELTAS: Boolean = System.getenv("CAPTURAS_SUELTAS") == "1"
        val DESPLAZABLE = SemanticsMatcher("se desplaza en vertical") { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
    }
}
