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
import androidx.compose.ui.test.junit4.createEmptyComposeRule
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
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.app.ui.PantallaBloqueo
import es.carteraconjunta.app.ui.PantallaPrimerArranque
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.KeyPairGenerator
import java.util.Base64

/**
 * Pinta cada pantalla de la app, en claro y en oscuro, con datos inventados ([DatosCapturas]) y la guarda como PNG en
 * `app/build/capturas/`. Sirve para revisar el diseño sin móvil ni emulador y, de paso, comprueba que todas las
 * pantallas se pintan en los dos modos sin fallar.
 *
 * No corre en CI: solo con la variable de entorno `CAPTURAS=1`, y entonces es lenta (unos dos minutos):
 * `CAPTURAS=1 herramientas/gradle-local.sh :app:testDebugUnitTest --tests '*CapturasTest' --rerun`.
 *
 * Las capturas son a tamaño de móvil (411 × 891 dp). Con `CAPTURAS_ALTAS=1` (o la propiedad `capturas.altas`), las
 * pantallas con desplazamiento se guardan además enteras, con `-alto` en el nombre.
 *
 * Algunos pasos pueden fallar sin que la app esté mal (un diálogo con campos de texto no llega a reposar en
 * Robolectric): las capturas hechas hasta ese paso quedan guardadas igual.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasTest {

    @get:Rule
    val pantalla = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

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

    @Test
    fun primerArranqueYBloqueo() {
        escena(contenido = { PantallaPrimerArranque { _, _, _ -> } }) {
            esperar("Bienvenidos")
            foto("primer-arranque")
            escribir("Nombre de la persona 1", "Ana")
            escribir("Nombre de la persona 2", "Luis")
            pulsar("Ana")
            foto("primer-arranque-relleno")
        }
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = false, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Desbloquear")
            foto("bloqueo")
        }
        escena(contenido = { PantallaBloqueo(sinBloqueoEnElMovil = true, alDesbloquear = {}, alAbrirSeguridad = {}) }) {
            esperar("Abrir ajustes de seguridad")
            foto("bloqueo-sin-bloqueo-en-el-movil")
        }
    }

    @Test
    fun recienInstalada() {
        configurar()
        escena {
            esperar("Personalizar Inicio")
            foto("inicio-vacio", alta = true)
            pestana("Movimientos")
            esperar("Aún no hay movimientos")
            foto("movimientos-vacio")
            pestana("Cartera")
            esperar("Planes semanales")
            foto("cartera-vacia", alta = true)
            pestana("Inicio")
            pulsar("Gestionar")
            esperar("Conecta vuestros bancos")
            foto("cuentas-vacio")
        }
    }

    @Test
    fun inicio() {
        configurar()
        sembrar()
        escena {
            esperar("MSCI World Acc")
            foto("inicio", alta = true)
            arriba("Gestionar")
            foto("inicio-cuentas")
            arriba("Reparto de la cartera")
            foto("inicio-reparto")
            pulsar("Personalizar Inicio")
            esperar("Restablecer")
            foto("inicio-personalizar")
        }
        escena {
            esperar("MSCI World Acc")
            pulsar("Conjunta")
            esperar("La cuenta conjunta no tiene ETF.")
            foto("inicio-conjunta", alta = true)
            pulsar("Luis")
            esperar("Patrimonio · Luis")
            foto("inicio-luis", alta = true)
        }
    }

    @Test
    fun movimientos() {
        configurar()
        sembrar()
        escena {
            pestana("Movimientos")
            esperar("TRANSFERENCIA DE LUIS GASTOS DE CASA", enLista = true)
            foto("movimientos", alta = true)
            pulsar("TRANSFERENCIA DE LUIS GASTOS DE CASA", enLista = true)
            esperar("Volver a automática", falta = true)
            esperar("Categoría")
            foto("movimientos-cambiar-categoria")
        }
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            esperar("NETFLIX.COM", enLista = true)
            foto("movimientos-mes-anterior", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            foto("movimientos-analisis", alta = true)
            arriba("Gastos por categoría")
            foto("movimientos-analisis-categorias")
            arriba("Ritmo de gasto")
            foto("movimientos-analisis-ritmo")
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            pulsar("Editar")
            esperar("Las categorías suman", subcadena = true)
            foto("movimientos-presupuestos", alta = true)
            pulsar("Supermercado")
            fotoDeDialogoConCampos("movimientos-presupuesto-limite")
        }
        escena {
            pestana("Movimientos")
            pulsar("Buscar")
            esperar("Buscar movimientos")
            pulsar("3 meses")
            escribir(null, "mercadona")
            esperar("MERCADONA AVDA. GOYA", enLista = true)
            foto("movimientos-buscador", alta = true)
            pulsar("Más filtros (1)")
            esperar("Ordenar por")
            foto("movimientos-buscador-filtros", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Palabras clave")
            esperar("mercadona", enLista = true)
            foto("movimientos-palabras-clave", alta = true)
            pulsar("Añadir")
            fotoDeDialogoConCampos("movimientos-palabra-nueva")
        }
    }

    @Test
    fun cartera() {
        configurar()
        sembrar()
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            foto("cartera", alta = true)
            arriba("Compras deducidas")
            foto("cartera-compras")
            pulsar("Añadir")
            fotoDeDialogoConCampos("cartera-anadir-etf")
        }
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            pulsar("Añadir", indice = 2)
            fotoDeDialogoConCampos("cartera-participaciones-de-partida")
        }
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            pulsar("Importar los datos de partida")
            fotoDeDialogoConCampos("cartera-importar-datos-de-partida")
        }
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            pulsar("Importar CSV")
            esperar("¿De quién es el CSV?")
            foto("cartera-importar-csv")
        }
        escena {
            pestana("Cartera")
            esperar("Luis · MSCI World Acc")
            pulsar("Añadir", indice = 1)
            fotoDeDialogoConCampos("cartera-plan-nuevo")
        }
    }

    @Test
    fun carteraConPendientes() {
        configurar()
        sembrar()
        runBlocking {
            DatosCapturas.conPlanDetectado(app)
            DatosCapturas.conCompraSinAsignar(app)
        }
        escena {
            pestana("Cartera")
            esperar("Planes detectados")
            foto("cartera-con-pendientes", alta = true)
            arriba("Planes detectados")
            foto("cartera-plan-detectado")
            pulsar("Elegir ETF")
            esperar("¿Qué ETF compra este plan?")
            foto("cartera-plan-detectado-elegir-etf")
        }
        escena {
            pestana("Cartera")
            esperar("Asignar ETF")
            arriba("Compras deducidas")
            foto("cartera-compra-sin-asignar")
            pulsar("Asignar ETF")
            esperar("ETF de la compra", subcadena = true)
            foto("cartera-compra-sin-asignar-elegir-etf")
        }
        escena {
            esperar("Compras sin ETF asignado (a coste)")
            foto("inicio-con-compra-sin-asignar", alta = true)
        }
    }

    @Test
    fun cuentas() {
        configurar()
        sembrar()
        runBlocking { DatosCapturas.conPermisoPorCaducar(app) }
        app.secretos.guardarClaveBanco(Persona.P1, APP_ID, claveInventada())
        escena {
            esperar("Hay que renovar su permiso")
            arriba("Gestionar")
            foto("inicio-cuentas-permiso-por-caducar")
            pulsar("Gestionar")
            esperar("Saldo en cuentas")
            foto("cuentas", alta = true)
            esperar("Reconectar", enLista = true)
            arriba("Trade Republic · conectada por Luis")
            foto("cuentas-permiso-por-caducar")
        }
        escena {
            pulsar("Gestionar")
            esperar("Saldo en cuentas")
            pulsar("Conectar banco")
            esperar("¿Quién conecta?")
            foto("cuentas-conectar-banco")
        }
        escena {
            pulsar("Gestionar")
            esperar("Saldo en cuentas")
            pulsar("Cambiar alias")
            esperar("Alias")
            foto("cuentas-cambiar-alias")
        }
    }

    @Test
    fun ajustes() {
        configurar()
        sembrar()
        escena {
            pestana("Ajustes")
            esperar("Personas")
            foto("ajustes", alta = true)
            arriba("Sincronizar")
            foto("ajustes-sincronizacion-sin-emparejar")
            arriba("Avisos")
            foto("ajustes-avisos")
            arriba("Copias de los datos")
            foto("ajustes-copias")
            arriba("Bancos (Enable Banking)")
            foto("ajustes-bancos-sin-claves")
            pulsar("Pegar")
            esperar("Pegar la clave")
            foto("ajustes-pegar-clave")
        }
        escena {
            pestana("Ajustes")
            pulsar("Editar presupuestos")
            esperar("Sin límite", enLista = true)
            foto("ajustes-presupuestos", alta = true)
        }
    }

    @Test
    fun ajustesConTodoConfigurado() {
        configurar()
        sembrar()
        val ahora = System.currentTimeMillis()
        Persona.entries.forEach { app.secretos.guardarClaveBanco(it, APP_ID, claveInventada()) }
        app.secretos.guardarTokenEodhd("tokenInventadoCapturas123")
        Emparejados(app.secretos).guardar(Emparejado("movil-de-luis", ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))))
        EstadoSincronizacion(app).guardar(UltimaSincronizacion(ahora - 2 * 60 * 60 * 1000, Via.WIFI, ok = true, enviados = 12, recibidos = 7))
        escena {
            pestana("Ajustes")
            esperar("Personas")
            foto("ajustes-configurado", alta = true)
            arriba("Sincronizar")
            foto("ajustes-sincronizacion-emparejado")
            arriba("Bancos (Enable Banking)")
            foto("ajustes-bancos")
        }
    }

    // ---- Lo que hace falta para montar la app y hacer las fotos ----

    private fun configurar() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.sembrarNombres()
    }

    private fun sembrar() = runBlocking { DatosCapturas.sembrar(app) }

    /** Una clave RSA recién generada: no es de nadie ni abre nada. */
    private fun claveInventada(): ClavePrivada {
        val par = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        return ClavePrivada.dePkcs8Base64(Base64.getEncoder().encodeToString(par.private.encoded))
    }

    /**
     * Monta [contenido] (la app entera si no se dice otra cosa) y ejecuta [pasos] una vez en claro y otra en oscuro.
     * Con las capturas altas activadas, repite los pasos por cada foto alta con la ventana de la altura que necesita.
     */
    private fun escena(contenido: @Composable () -> Unit = { PantallaPrincipal(app) }, pasos: Escena.() -> Unit) {
        for (oscuro in listOf(false, true)) {
            val altas = montar(ALTO_MOVIL, oscuro, contenido) { Escena(it, oscuro, null).apply(pasos).altas }
            if (!ALTAS) continue
            altas.forEach { (nombre, alto) ->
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

    /** Espresso llega con las pruebas de Compose pero no está a la vista al compilar: se le habla por reflexión. */
    private fun esperaDeReposo(segundos: Long) {
        Class.forName("androidx.test.espresso.IdlingPolicies")
            .getMethod("setMasterPolicyTimeout", Long::class.javaPrimitiveType, TimeUnit::class.java)
            .invoke(null, segundos, TimeUnit.SECONDS)
    }

    private fun <T> montar(altoDp: Int, oscuro: Boolean, contenido: @Composable () -> Unit, usar: (ActivityScenario<ComponentActivity>) -> T): T {
        RuntimeEnvironment.setQualifiers("es-rES-w${ANCHO_MOVIL}dp-h${altoDp}dp-port-${if (oscuro) "night" else "notnight"}-xhdpi")
        return ActivityScenario.launch(ComponentActivity::class.java).use { escenario ->
            escenario.onActivity { it.setContent { TemaConjunta { contenido() } } }
            usar(escenario)
        }
    }

    private class FotoAltaHecha : RuntimeException()

    /**
     * Los clics y las fotos de una pantalla ya montada. [soloAlta] es el nombre de la foto alta que se está haciendo
     * (la ventana ya tiene su altura): las demás fotos no se guardan.
     *
     * El reloj de las animaciones lo lleva la prueba a mano ([reposar]): así las fotos salen con los fundidos y los
     * gráficos terminados, y una animación sin fin (un indicador de «cargando») no deja la prueba esperando.
     */
    private inner class Escena(private val escenario: ActivityScenario<ComponentActivity>, oscuro: Boolean, private val soloAlta: String?) {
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
            val limite = System.nanoTime() + ESPERA_MS * 1_000_000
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
            if (enLista && !falta) irA(texto, subcadena)
            hasta("«$texto»") { pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() != falta }
        }

        /** Pulsa lo que lleva ese texto (o esa descripción). Con varios iguales, el de la posición [indice]. */
        fun pulsar(texto: String, indice: Int = 0, enLista: Boolean = false) {
            if (enLista) irA(texto, false)
            val candidatos = pantalla.onAllNodes((hasText(texto) or hasContentDescription(texto)) and hasClickAction())
            hasta("algo que pulsar con «$texto»") { candidatos.fetchSemanticsNodes().size > indice }
            traerALaVista(candidatos[indice].fetchSemanticsNode())
            candidatos[indice].performClick()
            reposar()
        }

        /** Cambia de pestaña en la barra de abajo. */
        fun pestana(nombre: String) {
            pantalla.onNode(hasText(nombre) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
            reposar()
        }

        /** Escribe en el campo con esa etiqueta, o en el primer campo de texto si no se dice cuál. */
        fun escribir(etiqueta: String?, texto: String) {
            val campo = if (etiqueta != null) pantalla.onNode(hasText(etiqueta) and hasSetTextAction()) else pantalla.onAllNodes(hasSetTextAction()).onFirst()
            campo.performTextInput(texto)
            reposar()
        }

        /** Deja arriba del todo de la pantalla lo que lleva ese texto, para que la foto enseñe esa sección. */
        fun arriba(texto: String, enLista: Boolean = false) {
            if (enLista) irA(texto, false)
            hasta("«$texto»") { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }
            val nodo = pantalla.onAllNodesWithText(texto).onFirst().fetchSemanticsNode()
            val contenedor = contenedorDesplazable(nodo) ?: return
            desplazar(contenedor, nodo.positionInRoot.y - contenedor.positionInRoot.y - MARGEN_ARRIBA_PX)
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
            pantalla.onNode(SemanticsMatcher("el contenedor que se desplaza") { it.id == contenedor.id })
                .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distancia) }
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
            try {
                hasta("«$texto» en la lista") { runCatching { lista.performScrollToNode(hasText(texto, substring = subcadena)) }.isSuccess }
            } finally {
                pantalla.mainClock.autoAdvance = false
            }
            reposar()
        }
    }

    private companion object {
        const val ANCHO_MOVIL = 411
        const val ALTO_MOVIL = 891
        const val DENSIDAD = 2f

        /** Altura de las capturas altas de las listas perezosas, y la mayor que se usa para cualquier pantalla. */
        const val ALTO_LISTAS = 2600
        const val ALTO_MAXIMO = 6000
        const val MARGEN_ARRIBA_PX = 24f

        /** Lo que se deja pasar tras cada gesto, y antes de cada foto para que acaben los gráficos (el más lento, 900 ms). */
        const val PASO_MS = 400L
        const val ANIMACIONES_MS = 1_000L
        const val ESPERA_MS = 15_000L
        const val ESPERA_REPOSO_S = 6L
        const val APP_ID = "0a1b2c3d-0000-4000-8000-0123456789ab"

        val CARPETA = File("build/capturas")
        val ALTAS: Boolean = (System.getProperty("capturas.altas") ?: System.getenv("CAPTURAS_ALTAS")).let { it == "1" || it == "true" }
        val DESPLAZABLE = SemanticsMatcher("se desplaza en vertical") { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
    }
}
