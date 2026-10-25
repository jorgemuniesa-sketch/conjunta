package es.carteraconjunta.app.movimientos

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.buscador.PantallaBuscador
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.busqueda.Periodo
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.IdMovimiento
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Las notas y las etiquetas en las pantallas: se escriben en el detalle y se ven en la lista, se quitan con un toque, el
 * buscador las encuentra y filtra por ellas, la pantalla Etiquetas da lo que suma cada una, se renombran y se borran,
 * y se ponen a muchos movimientos a la vez con la opción de deshacerlo. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp")
class NotasYEtiquetasTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        cuenta("conjunta", "Cuenta inventada", "conjunta")
        cuenta("de-ana", "Cuenta de Ana", "p1")
        movimiento("conjunta", "m1", -2_000, "FRUTERIA INVENTADA 0001")
        movimiento("conjunta", "m2", -4_250, "HOTEL INVENTADO")
        movimiento("de-ana", "m3", -2_000, "RESTAURANTE INVENTADO")
        movimiento("de-ana", "m4", 1_500, "BIZUM DE PABLO")
        runBlocking { app.alCambiarMovimientos() }
    }

    @Test
    fun enElDetalleSeEscribeLaNotaYSePonenDosEtiquetasQueSeVenEnLaListaYSeQuitanConUnToque() {
        abrirMovimientos()
        pantalla.onNodeWithText("Fruteria Inventada").performClick()
        esperar("Añadir una nota")

        pantalla.onNodeWithText("Añadir una nota").performClick()
        esperar("Listo")
        pantalla.onNode(hasSetTextAction()).performTextInput("Cena del cumpleaños de Marta")
        pantalla.onNodeWithText("Listo").performClick()
        esperar("Cena del cumpleaños de Marta")

        pantalla.onNodeWithText("Añadir etiqueta").performClick()
        esperar("En este movimiento")
        // Cada etiqueta se pone con «Intro», y el campo queda listo para la siguiente.
        pantalla.onNode(hasSetTextAction()).performTextInput("#cumple Marta")
        pantalla.onNode(hasSetTextAction()).performImeAction()
        esperar("#cumple Marta")
        pantalla.onNode(hasSetTextAction()).performTextInput("cenas")
        pantalla.onNode(hasSetTextAction()).performImeAction()
        esperar("#cenas")
        pantalla.onNodeWithText("Listo").performClick()
        esperar("Añadir")
        assertEquals(Anotacion("Cena del cumpleaños de Marta", listOf("cumple Marta", "cenas")), anotacion("conjunta", "m1"))
        // Las dos ya se proponen en otro movimiento, para ponerlas con un toque desde su detalle.
        cerrarLaHoja()
        pantalla.onNodeWithText("Hotel Inventado").performClick()
        esperar("Añadir etiqueta")
        pantalla.onNode(hasText("#cenas") and hasClickAction()).performClick()
        pantalla.waitUntil(10_000) { anotacion("conjunta", "m2")?.etiquetas == listOf("cenas") }
        cerrarLaHoja()
        pantalla.onNodeWithText("Fruteria Inventada").performClick()
        esperar("Cena del cumpleaños de Marta")
        val fila = runBlocking { app.db.notas().buscar("conjunta", "m1") }!!
        assertEquals(app.preferencias.origen, fila.origen)

        // En la lista, la señal: las etiquetas y la nota en una línea pequeña.
        cerrarLaHoja()
        esperar("#cumple Marta  #cenas  Cena del cumpleaños de Marta")

        // La nota se quita dejándola vacía, y las etiquetas con un toque, en el detalle.
        pantalla.onNodeWithText("Fruteria Inventada").performClick()
        esperar("Cena del cumpleaños de Marta")
        pantalla.onNodeWithText("Cena del cumpleaños de Marta").performClick()
        esperar("Listo")
        pantalla.onNode(hasSetTextAction()).performTextReplacement("")
        pantalla.onNodeWithText("Listo").performClick()
        esperar("Añadir una nota")
        pantalla.onNode(hasContentDescription("Quitar #cenas") and hasClickAction()).performClick()
        pantalla.waitUntil(10_000) { anotacion("conjunta", "m1")?.etiquetas == listOf("cumple Marta") }
        pantalla.onNode(hasContentDescription("Quitar #cumple Marta") and hasClickAction()).performClick()
        // Sin nota ni etiquetas, la fila queda marcada como borrada.
        pantalla.waitUntil(10_000) { runBlocking { app.db.notas().buscar("conjunta", "m1") }?.borrado == true }
        assertNull(anotacion("conjunta", "m1"))
    }

    @Test
    fun elBuscadorEncuentraPorEtiquetaYFiltraPorElla() {
        etiquetarViaje()
        pantalla.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("Fruteria Inventada")

        pantalla.onNode(hasSetTextAction()).performTextInput("#lisboa")
        esperarQueNoEste("Fruteria Inventada")
        esperar("Hotel Inventado")
        esperar("3 movimientos")
        pantalla.onNodeWithText("Borrar").performClick()
        esperar("4 movimientos")

        // El filtro de etiquetas, en «Más filtros».
        pantalla.onNodeWithText("Más filtros").performClick()
        pantalla.onNode(hasText("#viaje-lisboa") and esChip).performScrollTo().performClick()
        esperarQueNoEste("Fruteria Inventada")
        // Con todas las categorías los filtros son largos: se cierran para ver lo que queda.
        pantalla.onNodeWithText("Ocultar filtros").performScrollTo().performClick()
        esperar("3 movimientos")
    }

    @Test
    fun abiertoDesdeUnaEtiquetaElBuscadorLaTieneElegidaYSeQuitaConUnToque() {
        etiquetarViaje()
        pantalla.setContent {
            TemaConjunta { PantallaBuscador(app, alCerrar = {}, inicial = Filtro(etiquetas = setOf("viaje-lisboa"), periodo = Periodo.TODO)) }
        }
        esperar("3 movimientos")
        // Con «Más filtros» cerrado, la etiqueta se ve igual, elegida, encima de los resultados.
        pantalla.onNode(hasText("#viaje-lisboa") and esChip).performClick()
        esperar("4 movimientos")
        pantalla.waitUntil(10_000) { pantalla.onAllNodes(hasText("#viaje-lisboa") and esChip).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun laPantallaDeEtiquetasDaLoQueSumaCadaUnaYSeRenombraYSeBorra() {
        etiquetarViaje()
        abrirMovimientos()
        pantalla.onNode(hasText("Etiquetas") and hasClickAction()).performClick()
        esperar("viaje-lisboa")
        // Hotel y restaurante, gastados; el Bizum de Pablo no es un ingreso: va a Bizum y resta de lo gastado.
        esperar("-47,50\u00A0€")
        assertEquals(0, pantalla.onAllNodesWithText("+15,00\u00A0€").fetchSemanticsNodes().size)
        esperar("3 movimientos", subcadena = true)

        pantalla.onNode(hasText("viaje-lisboa", substring = true) and hasClickAction()).performClick()
        esperar("Gastado")
        esperar("-47,50\u00A0€")
        esperar("Restaurante Inventado")

        // Renombrar cambia la etiqueta en todos sus movimientos, y se puede deshacer.
        pantalla.onNodeWithText("Renombrar").performClick()
        esperar("Renombrar #viaje-lisboa")
        pantalla.onNode(hasSetTextAction()).performTextReplacement("Lisboa 2026")
        pantalla.onNode(hasSetTextAction()).performImeAction()
        pantalla.waitUntil(10_000) { anotacion("de-ana", "m3")?.etiquetas == listOf("Lisboa 2026") }
        assertEquals(listOf("Lisboa 2026"), anotacion("conjunta", "m2")?.etiquetas)
        esperar("#viaje-lisboa ahora es #Lisboa 2026")
        pantalla.onNodeWithText("Deshacer").performClick()
        pantalla.waitUntil(10_000) { anotacion("de-ana", "m3")?.etiquetas == listOf("viaje-lisboa") }
        esperar("viaje-lisboa")
        // Tras deshacer, la pantalla vuelve a calcular la etiqueta de antes: las acciones salen cuando ha terminado.
        esperar("Renombrar")

        pantalla.onNodeWithText("Renombrar").performClick()
        esperar("Renombrar #viaje-lisboa")
        pantalla.onNode(hasSetTextAction()).performTextReplacement("Lisboa 2026")
        pantalla.onNode(hasSetTextAction()).performImeAction()
        pantalla.waitUntil(10_000) { anotacion("de-ana", "m3")?.etiquetas == listOf("Lisboa 2026") }
        esperar("Lisboa 2026")
        esperar("Borrar")

        // Borrarla la quita de todos y vuelve a la lista, que ya no tiene ninguna.
        pantalla.onNodeWithText("Borrar").performClick()
        esperar("¿Borrar #Lisboa 2026?")
        pantalla.onNode(hasText("Borrar") and hasAnyAncestor(isDialog())).performClick()
        esperar("Aún no hay etiquetas")
        assertNull(anotacion("de-ana", "m3"))
    }

    @Test
    fun etiquetarEnLoteLosResultadosYDeshacerlo() {
        runBlocking { app.notas.anadirEtiqueta("conjunta", "m1", "obra cocina") }
        pantalla.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("4 movimientos")
        pantalla.onNodeWithText("Etiquetar estos 4 movimientos").performScrollTo().performClick()
        esperar("Etiquetar 4 movimientos")
        // La que ya lleva uno sale entre las de estos movimientos, con en cuántos está.
        esperar("#obra cocina · 1")
        // Escrita de otra forma, se pone como ya estaba escrita.
        // (El campo de la hoja es el último: el primero es el del buscador.)
        pantalla.onAllNodes(hasSetTextAction()).onLast().performTextInput("#Obra Cocina")
        pantalla.waitForIdle()
        // El aviso para deshacer se va solo: el reloj de la pantalla se lleva a mano para que dé tiempo a tocarlo.
        pantalla.mainClock.autoAdvance = false
        pantalla.onAllNodes(hasSetTextAction()).onLast().performImeAction()
        esperarConElRelojParado("#obra cocina puesta en 3 movimientos")
        assertTrue(ids().all { anotacion(it.cuentaId, it.id)?.etiquetas == listOf("obra cocina") })

        pantalla.onNodeWithText("Deshacer").performClick()
        pantalla.mainClock.autoAdvance = true
        // El que ya la llevaba la sigue llevando; a los demás se les quita.
        pantalla.waitUntil(10_000) { ids().drop(1).all { anotacion(it.cuentaId, it.id) == null } }
        assertEquals(listOf("obra cocina"), anotacion("conjunta", "m1")?.etiquetas)
    }

    @Test
    fun quitarEnLoteUnaEtiquetaDeLosResultadosYDeshacerlo() {
        etiquetarViaje()
        pantalla.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("4 movimientos")
        pantalla.onNodeWithText("Etiquetar estos 4 movimientos").performScrollTo().performClick()
        esperar("#viaje-lisboa · 3")
        pantalla.mainClock.autoAdvance = false
        pantalla.onNode(hasText("#viaje-lisboa · 3") and hasClickAction()).performClick()
        esperarConElRelojParado("#viaje-lisboa quitada de 3 movimientos")
        assertTrue(ids().all { anotacion(it.cuentaId, it.id) == null })

        pantalla.onNodeWithText("Deshacer").performClick()
        pantalla.mainClock.autoAdvance = true
        pantalla.waitUntil(10_000) { anotacion("de-ana", "m3")?.etiquetas == listOf("viaje-lisboa") }
        assertEquals(listOf("viaje-lisboa"), anotacion("conjunta", "m2")?.etiquetas)
    }

    @Test
    fun elPeriodoDeUnaEtiquetaSeDiceCorto() {
        val julio = LocalDate.of(2026, 7, 3)
        assertEquals("3\u00A0jul 2026", periodoDe(julio, julio))
        assertEquals("3\u00A0jul – 10\u00A0jul 2026", periodoDe(julio, julio.plusDays(7)))
        assertEquals("28\u00A0dic 2025 – 4\u00A0ene 2026", periodoDe(LocalDate.of(2025, 12, 28), LocalDate.of(2026, 1, 4)))
        // En una fila, lo del año en curso va sin el año.
        assertEquals("3\u00A0jul – 10\u00A0jul", periodoDe(julio, julio.plusDays(7), anoEnCurso = 2026))
        assertEquals("3\u00A0jul", periodoDe(julio, julio, anoEnCurso = 2026))
        assertEquals("28\u00A0dic 2025 – 4\u00A0ene 2026", periodoDe(LocalDate.of(2025, 12, 28), LocalDate.of(2026, 1, 4), anoEnCurso = 2026))
    }

    /** Un chip de elegir (el de un filtro), no un movimiento que lleva ese texto. */
    private val esChip = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)

    private fun ids() = listOf(
        IdMovimiento("conjunta", "m1"), IdMovimiento("conjunta", "m2"), IdMovimiento("de-ana", "m3"), IdMovimiento("de-ana", "m4"),
    )

    private fun etiquetarViaje() = runBlocking {
        app.notas.etiquetarEnLote(listOf(IdMovimiento("conjunta", "m2"), IdMovimiento("de-ana", "m3"), IdMovimiento("de-ana", "m4")), "viaje-lisboa")
    }

    private fun anotacion(cuenta: String, id: String): Anotacion? = runBlocking { app.notas.leer().de(IdMovimiento(cuenta, id)) }

    private fun abrirMovimientos() {
        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Buscar")
    }

    private fun cerrarLaHoja() {
        pantalla.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Categoría").fetchSemanticsNodes().isEmpty() }
    }

    private fun cuenta(id: String, nombre: String, titular: String) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, 'Banco Inventado', 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, NULL, NULL, " +
                "NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(id, nombre, titular, "hash-$id"),
        )
    }

    private fun movimiento(cuenta: String, id: String, centimos: Long, descripcion: String) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', NULL, NULL, " +
                "NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(cuenta, id, hoy.toString(), centimos, descripcion),
        )
    }

    private fun esperar(texto: String, subcadena: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun esperarQueNoEste(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isEmpty() }
    }

    /** Como [esperar], pero moviendo el reloj de la pantalla fotograma a fotograma (está parado). */
    private fun esperarConElRelojParado(texto: String) {
        val limite = System.currentTimeMillis() + 10_000
        while (pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isEmpty()) {
            check(System.currentTimeMillis() < limite) { "No llega «$texto»" }
            pantalla.mainClock.advanceTimeByFrame()
            pantalla.waitForIdle()
            Thread.sleep(10)
        }
    }
}
