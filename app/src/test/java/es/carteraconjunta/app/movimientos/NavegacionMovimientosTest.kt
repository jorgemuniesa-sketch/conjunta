package es.carteraconjunta.app.movimientos

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 * La pestaña Movimientos enseña la lista nada más entrar y lleva al buscador y al análisis del mes, donde están los
 * presupuestos y los gráficos. Desde el análisis se llega a los movimientos de una categoría o de un comercio y al
 * resumen del año. De cada pantalla se vuelve a la anterior. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp")
class NavegacionMovimientosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        // Las reparaciones del arranque escriben en Room en segundo plano: que acaben antes de poner los datos, para que
        // nada cambie la base (ni repinte el análisis) a mitad de una prueba.
        runBlocking { app.reparaciones?.join() }
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, NULL, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', 'm1', ?, -1250, " +
                "'SUPER INVENTADO', NULL, 'banco', 'supermercado', 'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(AppConjunta.hoyMadrid()),
        )
    }

    @Test
    fun unaInversionNoEsUnGastoPasaDelEfectivoALaCartera() {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', 'm2', ?, -3000, " +
                "'', NULL, 'banco', 'inversion', 'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(AppConjunta.hoyMadrid()),
        )
        abrir()
        // En la lista dice adónde va el dinero, y no cuenta en los gastos ni baja el ahorro del mes.
        esperar("Inversión, pasa a la cartera · Cuenta inventada")
        esperar("-30,00\u00A0€")
        assertEquals(0, pantalla.onAllNodesWithText("-42,50\u00A0€").fetchSemanticsNodes().size)
        // Los 12,50 € del súper salen tres veces: en su fila, en los gastos y en el ahorro.
        assertEquals(3, pantalla.onAllNodesWithText("-12,50\u00A0€").fetchSemanticsNodes().size)
    }

    @Test
    fun elBuscadorSeAbreDesdeLaListaYSeCierra() {
        abrir()
        pantalla.onNodeWithText("Buscar").performClick()
        esperar("Buscar movimientos")
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Análisis")
    }

    @Test
    fun elAnalisisSeAbreDesdeLaListaYVuelve() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Buscar")
    }

    @Test
    fun laListaSaleNadaMasEntrarYLosGraficosEstanEnElAnalisis() {
        abrir()
        esperar("Super Inventado")
        // En la lista ya no están los presupuestos ni los gráficos: están en Análisis.
        assertEquals(0, pantalla.onAllNodesWithText("Presupuestos").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Gastos por categoría").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Presupuestos")
        esperar("Gastos por categoría")
    }

    @Test
    fun alVolverDelAnalisisLaListaYaTieneSusMovimientos() {
        abrir()
        esperar("Super Inventado")
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        pantalla.onNodeWithText("Movimientos").performClick()
        // Lo del mes se recuerda por encima de las pantallas interiores: al volver no hay que esperar a que se lea y se
        // calcule otra vez, así que la lista no pasa por «Cargando…» ni pierde su sitio.
        assertEquals(1, pantalla.onAllNodesWithText("Super Inventado").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Cargando…").fetchSemanticsNodes().size)
    }

    @Test
    fun enUnaVistaSinMovimientosSeDiceQueNoHayYEnOtraSalen() {
        abrir()
        esperar("Super Inventado")
        // La cuenta inventada es conjunta: en la vista de Ana no hay movimientos este mes.
        pantalla.onNodeWithText("Ana").performClick()
        esperar("No hay movimientos este mes en esta vista.")
        assertEquals(0, pantalla.onAllNodesWithText("Super Inventado").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Conjunta").performClick()
        esperar("Super Inventado")
        assertEquals(0, pantalla.onAllNodesWithText("No hay movimientos este mes en esta vista.").fetchSemanticsNodes().size)
    }

    @Test
    fun laListaSigueDondeEstabaCuandoAndroidVuelveACrearLaPantalla() {
        // Un día con muchos movimientos, para que la lista no quepa en la pantalla.
        val sql = app.db.openHelper.writableDatabase
        for (i in 1..60) {
            sql.execSQL(
                "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                    "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', ?, ?, -100, ?, NULL, 'banco', " +
                    "'compras', 'auto', NULL, 1, 'movil-a', 0)",
                arrayOf<Any>("n$i", AppConjunta.hoyMadrid(), "COMPRA INVENTADA $i"),
            )
        }
        val recreacion = StateRestorationTester(pantalla)
        recreacion.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Inventada 1")
        pantalla.onNodeWithText("Inventada 60").performScrollTo()
        pantalla.onNodeWithText("Inventada 60").assertIsDisplayed()
        pantalla.onNodeWithText("Buscar").assertIsNotDisplayed()

        // Como al girar el móvil o al volver de otra pestaña: los movimientos se vuelven a leer, y la lista no se pinta
        // hasta tenerlos, así que su posición guardada sigue valiendo.
        recreacion.emulateSavedInstanceStateRestore()
        esperar("Inventada 60")
        pantalla.onNodeWithText("Inventada 60").assertIsDisplayed()
        pantalla.onNodeWithText("Buscar").assertIsNotDisplayed()
    }

    @Test
    fun losPresupuestosSeEditanDesdeElAnalisisYSeVuelveAEl() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("No hay presupuestos en esta vista.")
        pantalla.onNodeWithText("Editar").performClick()
        esperar("Gasto total del mes")
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Buscar")
    }

    @Test
    fun elPresupuestoDeLaVistaYDelMesSeVeEnElAnalisis() {
        runBlocking {
            app.presupuestos.guardar(Vista.TOTAL, null, Dinero(50_000), YearMonth.from(AppConjunta.hoyMadridFecha()))
        }
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Gasto total del mes")
    }

    @Test
    fun tocarUnMovimientoDeLaListaAbreSuDetalle() {
        abrir()
        esperar("Super Inventado")
        pantalla.onNodeWithText("Super Inventado").performClick()
        esperar("Categoría")
        esperar("Crear una regla con este comercio")
        esperar("Cuenta inventada")
        cerrarLaHoja()
        esperar("Buscar")
    }

    @Test
    fun delAnalisisSeVaALosMovimientosDeUnaCategoriaYSeVuelveAEl() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperarCategorias()
        // La categoría sale en el reparto de gastos y en la lista frente a la media: las dos llevan a lo mismo.
        val supermercado = pantalla.onAllNodes(hasText("Supermercado") and hasClickAction())
        pantalla.waitUntil(ESPERA_MS) { supermercado.fetchSemanticsNodes().size >= 2 }
        assertEquals(2, supermercado.fetchSemanticsNodes().size)
        supermercado.onFirst().performScrollTo().performClick()

        esperar("1 movimiento")
        esperar("Super Inventado")
        // El total de la categoría y el importe del movimiento.
        assertEquals(2, pantalla.onAllNodesWithText("-12,50\u00A0€", substring = true).fetchSemanticsNodes().size)
        // Desde ahí, el detalle de cada uno.
        pantalla.onNodeWithText("Super Inventado").performClick()
        esperar("Categoría")
        cerrarLaHoja()

        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Buscar")
    }

    @Test
    fun laOtraEntradaDeLaCategoriaYElComercioTambienLlevanASusMovimientos() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperarCategorias()
        // Las dos entradas llegan por separado: se espera a la segunda (sin esto la prueba fallaba a veces).
        pantalla.waitUntil(ESPERA_MS) { pantalla.onAllNodes(hasText("Supermercado") and hasClickAction()).fetchSemanticsNodes().size >= 2 }
        pantalla.onAllNodes(hasText("Supermercado") and hasClickAction())[1].performScrollTo().performClick()
        esperar("1 movimiento")
        pantalla.onNodeWithText("Análisis").performClick()

        esperar("Dónde más gastáis")
        pantalla.onNode(hasText("Super Inventado") and hasClickAction()).performScrollTo().performClick()
        esperar("1 movimiento")
        // El comercio arriba y su movimiento debajo.
        assertEquals(2, pantalla.onAllNodesWithText("Super Inventado", substring = true).fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
    }

    @Test
    fun elResumenDelAnoSeAbreDesdeElAnalisisYLlevaALosMovimientosDeUnaCategoria() {
        val ano = AppConjunta.hoyMadridFecha().year
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Resumen de $ano")
        pantalla.onNodeWithText("Resumen de $ano").performClick()

        esperar("Ahorro en lo que va de $ano")
        esperar("Mes a mes")
        esperar("Categorías del año")
        // Las categorías del año llegan después de su título.
        pantalla.waitUntil(ESPERA_MS) { pantalla.onAllNodes(hasText("Supermercado") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        pantalla.onNode(hasText("Supermercado") and hasClickAction()).performScrollTo().performClick()
        // Los movimientos de la categoría en todo el año, y de ahí se vuelve al resumen.
        esperar("Año $ano · Total")
        esperar("Super Inventado")
        pantalla.onNodeWithText("Resumen de $ano").performClick()
        esperar("Categorías del año")

        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Buscar")
    }

    @Test
    fun alVolverDeLosMovimientosDeUnaCategoriaElAnalisisSigueDondeEstaba() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Dónde más gastáis")
        val comercio = hasText("Super Inventado") and hasClickAction()
        fun altura() = pantalla.onAllNodes(comercio).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
        pantalla.onNode(comercio).performScrollTo()
        // El análisis se pinta por partes: se mide cuando lo de arriba ya no se mueve.
        var antes = altura()
        var seguidas = 0
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            val ahora = altura()
            seguidas = if (ahora != null && ahora == antes) seguidas + 1 else 0
            antes = ahora
            seguidas >= 5
        }
        // En CI, con la máquina cargada, el análisis aún puede repintarse y el toque caer en una fila que ya no está:
        // mientras se siga en el análisis sin abrir nada, se vuelve a tocar.
        val limite = System.currentTimeMillis() + 20_000
        while (pantalla.onAllNodesWithText("1 movimiento").fetchSemanticsNodes().isEmpty() && System.currentTimeMillis() < limite) {
            if (pantalla.onAllNodesWithText("Dónde más gastáis").fetchSemanticsNodes().isNotEmpty()) {
                runCatching { pantalla.onNode(comercio).performClick() }
            }
            runCatching { pantalla.waitUntil(timeoutMillis = 4_000) { pantalla.onAllNodesWithText("1 movimiento").fetchSemanticsNodes().isNotEmpty() } }
        }
        esperar("1 movimiento")

        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Dónde más gastáis")
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) { altura() == antes }
        assertEquals(antes, altura())
    }

    private fun abrir() {
        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Buscar")
    }

    /** Cierra la hoja del detalle como al deslizarla hacia abajo. */
    private fun cerrarLaHoja() {
        pantalla.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) { pantalla.onAllNodesWithText("Categoría").fetchSemanticsNodes().isEmpty() }
    }

    /**
     * Espera a que haya en pantalla un texto: los datos llegan de Room por flujos, fuera del hilo principal. Con margen
     * de sobra: en CI, con la máquina cargada, el resumen del año llegó a tardar más de 10 s.
     */
    private fun esperar(texto: String, subcadena: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        /**
         * Lo que se espera a que llegue algo a la pantalla. Con margen de sobra: en CI, con la máquina cargada, el análisis
         * ha llegado a tardar más de 10 s en pintar sus categorías.
         */
        const val ESPERA_MS = 30_000L
    }

    /** La tarjeta de las categorías: con el mes a medias no se comparan con su media, y su título lo dice. */
    private fun esperarCategorias() = pantalla.waitUntil(ESPERA_MS) {
        listOf("Lo gastado en cada categoría", "Cada categoría frente a su media").any { pantalla.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
    }
}
