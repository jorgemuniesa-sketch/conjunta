package es.carteraconjunta.app.movimientos

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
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
        esperar("Inversión, pasa a la cartera")
        esperar("-30,00\u00A0€")
        assertEquals(0, pantalla.onAllNodesWithText("-42,50\u00A0€").fetchSemanticsNodes().size)
        // Lo gastado es solo lo del súper.
        pantalla.onNode(hasText("Gastos") and hasText("13\u00A0€")).assertExists()
    }

    @Test
    fun elMesSeEligeDeUnaVezTocandoSuNombre() {
        val haceCuatroMeses = YearMonth.from(AppConjunta.hoyMadridFecha()).minusMonths(4)
        movimientoDe("viejo", haceCuatroMeses, "FERRETERIA INVENTADA")
        abrir()
        pantalla.onNode(ELEGIR_MES).performClick()
        // Están todos los meses con movimientos y ninguno de antes ni de después.
        val antes = nombreMes(haceCuatroMeses.minusMonths(1))
        esperarDescripcion(nombreMes(haceCuatroMeses))
        assertEquals(0, pantalla.onAllNodesWithContentDescription(antes).fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithContentDescription(nombreMes(haceCuatroMeses.plusMonths(5))).fetchSemanticsNodes().size)
        pantalla.onNodeWithContentDescription(nombreMes(haceCuatroMeses)).performClick()
        esperar("Ferreteria Inventada")
        assertEquals(0, pantalla.onAllNodesWithText("Super Inventado").fetchSemanticsNodes().size)
    }

    @Test
    fun enElAnalisisSeCambiaDeMesConSusFlechas() {
        val anterior = YearMonth.from(AppConjunta.hoyMadridFecha()).minusMonths(1)
        movimientoDe("anterior", anterior, "FERRETERIA INVENTADA")
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("En qué se va")
        pantalla.onNodeWithContentDescription("Mes anterior").performClick()
        esperar(mesDeCabecera(anterior, anterior.plusMonths(1)))
        esperar("Ferreteria Inventada")
        // Y el mes elegido sigue al volver a la lista.
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Ferreteria Inventada")
        assertEquals(0, pantalla.onAllNodesWithText("Super Inventado").fetchSemanticsNodes().size)
    }

    @Test
    fun unTopeDelAnalisisLlevaALosMovimientosQueSuman() {
        runBlocking {
            app.presupuestos.guardar(Vista.TOTAL, Categoria.SUPERMERCADO, Dinero(50_000), YearMonth.from(AppConjunta.hoyMadridFecha()))
        }
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("de 500\u00A0€")
        pantalla.onNode(hasText("de 500\u00A0€") and hasClickAction()).performScrollTo().performClick()
        esperar("se han gastado 12,50\u00A0€, en 1\u00A0movimiento.", subcadena = true)
        esperar("Super Inventado")
    }

    @Test
    fun enLosMovimientosDeUnaCategoriaSeCambiaDeVista() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("En qué se va")
        pantalla.onNode(hasText("Supermercado") and hasClickAction()).performScrollTo().performClick()
        esperar("Super Inventado")
        // La cuenta es la conjunta: en la vista de Ana no hay nada de esa categoría.
        pantalla.onNodeWithText("Ana").performClick()
        esperar("Nada por aquí")
        pantalla.onNodeWithText("Conjunta").performClick()
        esperar("Super Inventado")
        assertEquals(Vista.CONJUNTA, app.preferencias.vista.value)
    }

    @Test
    fun elBuscadorSeAbreDesdeLaListaYSeCierra() {
        abrir()
        pantalla.onNodeWithContentDescription("Buscar").performClick()
        esperar("Buscar movimientos")
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Palabras clave")
    }

    @Test
    fun elAnalisisSeAbreDesdeLaListaYVuelve() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("En qué se va")
        pantalla.onNodeWithText("Movimientos").performClick()
        esperarDescripcion("Buscar")
    }

    @Test
    fun laListaSaleNadaMasEntrarYLosGraficosEstanEnElAnalisis() {
        abrir()
        esperar("Super Inventado")
        // En la lista ya no están los presupuestos ni los gráficos: están en Análisis.
        assertEquals(0, pantalla.onAllNodesWithText("Presupuestos").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("En qué se va").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Presupuestos")
        esperar("En qué se va")
    }

    @Test
    fun alVolverDelAnalisisLaListaYaTieneSusMovimientos() {
        abrir()
        esperar("Super Inventado")
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("En qué se va")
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
        esperar("Sin movimientos en ", subcadena = true)
        assertEquals(0, pantalla.onAllNodesWithText("Super Inventado").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Conjunta").performClick()
        esperar("Super Inventado")
        assertEquals(0, pantalla.onAllNodesWithText("Sin movimientos en ", substring = true).fetchSemanticsNodes().size)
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
        pantalla.onNodeWithText("Inventada 1").assertIsNotDisplayed()
        // El selector de vista no se va con la lista: se cambia de vista desde cualquier sitio.
        pantalla.onNodeWithText("Conjunta").assertIsDisplayed()

        // Como al girar el móvil o al volver de otra pestaña: los movimientos se vuelven a leer, y la lista no se pinta
        // hasta tenerlos, así que su posición guardada sigue valiendo.
        recreacion.emulateSavedInstanceStateRestore()
        esperar("Inventada 60")
        pantalla.onNodeWithText("Inventada 60").assertIsDisplayed()
        pantalla.onNodeWithText("Inventada 1").assertIsNotDisplayed()
    }

    @Test
    fun losPresupuestosSeEditanDesdeElAnalisisYSeVuelveAEl() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Presupuestos")
        // Sin ninguno, la sección es solo su título y cómo poner el primero.
        // Mientras se calcula sale ya el título, sin el botón: se espera a este.
        esperar("Poner")
        pantalla.onNode(hasText("Poner") and hasClickAction()).performScrollTo().performClick()
        esperar("Gasto total del mes")
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("En qué se va")
        pantalla.onNodeWithText("Movimientos").performClick()
        esperarDescripcion("Buscar")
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
        esperarDescripcion("Buscar")
    }

    @Test
    fun delAnalisisSeVaALosMovimientosDeUnaCategoriaYSeVuelveAEl() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("En qué se va")
        pantalla.onNode(hasText("Supermercado") and hasClickAction()).performScrollTo().performClick()

        esperar(", en 1\u00A0movimiento.", subcadena = true)
        esperar("Super Inventado")
        // El total de la categoría, en la frase, y el importe del movimiento.
        assertEquals(1, pantalla.onAllNodesWithText("se han gastado 12,50\u00A0€", substring = true).fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodesWithText("-12,50\u00A0€", substring = true).fetchSemanticsNodes().size)
        // Desde ahí, el detalle de cada uno.
        pantalla.onNodeWithText("Super Inventado").performClick()
        esperar("Categoría")
        cerrarLaHoja()

        pantalla.onNodeWithText("Análisis").performClick()
        esperar("En qué se va")
        pantalla.onNodeWithText("Movimientos").performClick()
        esperarDescripcion("Buscar")
    }

    @Test
    fun elComercioTambienLlevaASusMovimientos() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Dónde más gastáis")
        pantalla.onNode(hasText("Super Inventado") and hasClickAction()).performScrollTo().performClick()
        esperar(", en 1\u00A0movimiento.", subcadena = true)
        // El comercio arriba y su movimiento debajo.
        assertEquals(2, pantalla.onAllNodesWithText("Super Inventado", substring = true).fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("En qué se va")
    }

    @Test
    fun elResumenDelAnoSeAbreDesdeElAnalisisYLlevaALosMovimientosDeUnaCategoria() {
        val ano = AppConjunta.hoyMadridFecha().year
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("$ano, mes a mes")
        pantalla.onNode(hasText("$ano, mes a mes") and hasClickAction()).performScrollTo().performClick()

        esperar("Mes a mes")
        esperar("En qué se ha ido")
        // Las categorías del año llegan después de su título.
        pantalla.waitUntil(ESPERA_MS) { pantalla.onAllNodes(hasText("Supermercado") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        pantalla.onNode(hasText("Supermercado") and hasClickAction()).performScrollTo().performClick()
        // Los movimientos de la categoría en todo el año, y de ahí se vuelve al resumen.
        esperar("En $ano se han gastado", subcadena = true)
        esperar("Super Inventado")
        pantalla.onNode(hasText("$ano, mes a mes") and hasClickAction()).performClick()
        esperar("En qué se ha ido")

        pantalla.onNodeWithText("Análisis").performClick()
        esperar("En qué se va")
        pantalla.onNodeWithText("Movimientos").performClick()
        esperarDescripcion("Buscar")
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
        val delComercio = ", en 1\u00A0movimiento."
        val limite = System.currentTimeMillis() + 20_000
        while (pantalla.onAllNodesWithText(delComercio, substring = true).fetchSemanticsNodes().isEmpty() && System.currentTimeMillis() < limite) {
            if (pantalla.onAllNodesWithText("Dónde más gastáis").fetchSemanticsNodes().isNotEmpty()) {
                runCatching { pantalla.onNode(comercio).performClick() }
            }
            runCatching { pantalla.waitUntil(timeoutMillis = 4_000) { pantalla.onAllNodesWithText(delComercio, substring = true).fetchSemanticsNodes().isNotEmpty() } }
        }
        esperar(delComercio, subcadena = true)

        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Dónde más gastáis")
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) { altura() == antes }
        assertEquals(antes, altura())
    }

    /** Un gasto de 20 € el día 1 de [mes]. */
    private fun movimientoDe(id: String, mes: YearMonth, texto: String) = app.db.openHelper.writableDatabase.execSQL(
        "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
            "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', ?, ?, -2000, ?, NULL, 'banco', " +
            "'hogar', 'auto', NULL, 1, 'movil-a', 0)",
        arrayOf<Any>(id, mes.atDay(1).toString(), texto),
    )

    private fun esperarDescripcion(texto: String) =
        pantalla.waitUntil(ESPERA_MS) { pantalla.onAllNodesWithContentDescription(texto).fetchSemanticsNodes().isNotEmpty() }

    private fun abrir() {
        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperarDescripcion("Buscar")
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
    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.esperarTexto(texto, subcadena, limite = ESPERA_MS)

    private companion object {
        /** El nombre del mes de la cabecera, que se toca para elegir otro. */
        val ELEGIR_MES = SemanticsMatcher("elige el mes") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Elegir el mes" }

        /**
         * Lo que se espera a que llegue algo a la pantalla. Con margen de sobra: en CI, con la máquina cargada, el análisis
         * ha llegado a tardar más de 10 s en pintar sus categorías.
         */
        const val ESPERA_MS = 30_000L
    }
}
