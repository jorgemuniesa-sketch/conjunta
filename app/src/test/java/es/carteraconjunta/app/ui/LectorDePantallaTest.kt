package es.carteraconjunta.app.ui

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.avisos.PantallaAvisos
import es.carteraconjunta.app.destacados.PantallaCalendario
import es.carteraconjunta.app.movimientos.RejillaCategorias
import es.carteraconjunta.app.movimientos.RepartoPorCategoria
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.GrupoCategoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Lo que oye quien usa TalkBack en las piezas de elegir y de encender de la app, mirado en los nodos de accesibilidad de
 * Android (ver [anunciados]): cada opción dice su nombre, su rol (opción de un grupo, pestaña, interruptor o botón), su
 * posición en el grupo y si está elegida; nada que se pueda tocar sale desactivado, y lo que se toca para abrir algo es
 * un botón con su acción, no algo que se marca. Las pruebas de Robolectric leen los textos de Compose en inglés
 * («Selected», «Tab», «Switch»); en el móvil salen en español. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class LectorDePantallaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private lateinit var vista: View

    @Before
    fun preparar() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
    }

    /** A11: Total, Ana, Benito y Conjunta son cuatro opciones de un grupo, con su nombre, su sitio y la elegida. */
    @Test
    fun elSelectorDeVistasSonCuatroOpcionesConSuNombre() {
        poner { SelectorVista(Vista.TOTAL, nombresVista { if (it == Persona.P1) "Ana" else "Benito" }, {}) }
        val opciones = leidos().filter { it.rol == "RadioButton" }
        assertEquals(listOf("Total", "Ana", "Benito", "Conjunta"), opciones.map { it.nombre })
        assertEquals(listOf(1, 2, 3, 4), opciones.map { it.posicion })
        assertEquals(listOf("Selected", "Not selected", "Not selected", "Not selected"), opciones.map { it.estado })
        assertTrue(opciones.joinToString("\n"), opciones.all { it.activo })
        // Las que no están elegidas se pueden tocar; la elegida, como en cualquier grupo de opciones de Android, no.
        assertEquals(listOf(false, true, true, true), opciones.map { it.pulsable })
    }

    /** A2 y A3: los tres temas, cada uno con su nombre, y el interruptor de ocultar los importes con el suyo. */
    @Test
    fun enAparienciaLosTemasYElInterruptorDicenSuNombre() {
        poner { PantallaApariencia(app, "Ajustes", {}) }
        val leido = leidos()
        val temas = leido.filter { it.rol == "RadioButton" }
        assertEquals(listOf("Como el móvil", "Claro", "Oscuro"), temas.map { it.nombre })
        assertEquals(listOf(1, 2, 3), temas.map { it.posicion })
        assertEquals(listOf("Selected", "Not selected", "Not selected"), temas.map { it.estado })
        val interruptor = leido.single { it.rol == "Switch" }
        assertTrue(interruptor.toString(), interruptor.nombre.startsWith("Ocultar los importes de Inicio, "))
        assertEquals("Off", interruptor.estado)
        assertTrue(interruptor.pulsable && interruptor.activo)
    }

    /** A4: cada aviso inteligente es un interruptor con su nombre y su ayuda, y ninguno se llama igual que otro. */
    @Test
    fun cadaAvisoInteligenteDiceQueAvisoEs() {
        poner { Column { PantallaAvisos(app) } }
        val interruptores = leidos().filter { it.rol == "Switch" }
        assertTrue(interruptores.joinToString("\n"), interruptores.size >= 4)
        assertTrue(interruptores.joinToString("\n"), interruptores.all { it.nombre.isNotBlank() && it.estado in setOf("On", "Off") })
        assertEquals(interruptores.joinToString("\n"), interruptores.size, interruptores.map { it.nombre }.toSet().size)
        assertTrue(interruptores.joinToString("\n"), interruptores.any { it.nombre.startsWith("Gasto fuera de lo normal, Un gasto que triplica") })
    }

    /**
     * En el editor de una pantalla, cada sección se dice una vez, con su interruptor; antes el nombre salía dos veces, una en
     * el interruptor y otra suelto al lado. Las flechas dicen qué mueven.
     */
    @Test
    fun enElEditorCadaSeccionSeDiceUnaSolaVez() {
        val disposicion = PantallaPersonalizable.INICIO.deTexto(null)
        val seccion = disposicion.orden.first { it.ocultable && disposicion.puedeSubir(it) && disposicion.puedeBajar(it) }
        lateinit var nombre: String
        poner {
            nombre = nombreSeccion(seccion)
            Column { FilaSeccion(seccion, disposicion) {} }
        }
        val leido = leidos().filter { nombre in it.nombre }
        assertEquals(leido.joinToString("\n"), listOf(nombre, "Subir $nombre", "Bajar $nombre"), leido.map { it.nombre })
        assertEquals(listOf("Switch", "Button", "Button"), leido.map { it.rol })
    }

    /** A17: las tres pestañas de abajo son pestañas, con su sitio, y la elegida se dice elegida. */
    @Test
    fun laBarraDeAbajoSonTresPestanasYLaElegidaSeDice() {
        poner { PantallaPrincipal(app) }
        pestanas().let { p ->
            assertEquals(listOf("Inicio", "Movimientos", "Cartera"), p.map { it.nombre })
            assertEquals(listOf(1, 2, 3), p.map { it.posicion })
            assertEquals(listOf(true, false, false), p.map { it.elegido })
            assertTrue(p.all { it.activo })
        }
        pantalla.onNode(hasText("Cartera") and hasClickAction()).performClick()
        pantalla.waitForIdle()
        assertEquals(listOf(false, false, true), pestanas().map { it.elegido })
    }

    /**
     * A9: en el reparto por categoría, tocar una fila abre sus movimientos. Antes cada fila se anunciaba como algo que
     * se marca («Not selected»); ahora es un botón con su nombre, su importe y la acción «Ver sus movimientos».
     */
    @Test
    fun lasCategoriasDelRepartoSonBotonesQueAbrenSusMovimientos() {
        val porCategoria = mapOf(Categoria.NOMINA to Dinero(361_919), Categoria.OTROS_INGRESOS to Dinero(120_000))
        poner { RepartoPorCategoria("Ingresos", porCategoria, alAbrir = {}) }
        val filas = leidos().filter { it.nombre.startsWith("Nómina") || it.nombre.startsWith("Otros ingresos") }
        assertEquals(filas.joinToString("\n"), 2, filas.size)
        filas.forEach { f ->
            assertEquals(f.toString(), "Button", f.rol)
            assertEquals(f.toString(), "Ver sus movimientos", f.accionPulsar)
            assertTrue(f.toString(), f.pulsable && f.activo && !f.marcable && f.estado == null)
        }
        assertTrue(filas.first().toString(), filas.first().nombre.startsWith("Nómina, 3.619,19 €, "))
    }

    /** A15: en «Regla nueva», cada categoría es una opción con su nombre y su sitio en su grupo; solo una, elegida. */
    @Test
    fun lasCategoriasDeUnaReglaSonOpcionesConSuNombreYSuSitio() {
        val comida = Categoria.entries.filter { it.grupo == GrupoCategoria.COMIDA }
        poner { RejillaCategorias(Categoria.entries, Categoria.RESTAURANTES, alElegir = {}) }
        val opciones = leidos().filter { it.rol == "RadioButton" }
        assertEquals(Categoria.entries.map { it.nombre }.toSet(), opciones.map { it.nombre }.toSet())
        val deComida = opciones.filter { o -> comida.any { it.nombre == o.nombre } }
        assertEquals(deComida.joinToString("\n"), (1..comida.size).toList(), deComida.map { it.posicion })
        assertEquals(listOf("Restaurantes"), opciones.filter { it.estado == "Selected" }.map { it.nombre })
        assertTrue(opciones.joinToString("\n"), opciones.all { it.activo })
    }

    /**
     * A24: cada día del calendario es un botón que dice su fecha y lo previsto. Antes todos se anunciaban «Not selected»,
     * como si se marcaran; ahora solo el día elegido dice que lo está.
     */
    @Test
    fun losDiasDelCalendarioSonBotonesYSoloElElegidoSeDiceElegido() {
        app.preferencias.elegirVista(Vista.CONJUNTA)
        val hoy = AppConjunta.hoyMadridFecha()
        cuentaConAlquiler(hoy.plusDays(3))
        poner { PantallaCalendario(app, alVolver = {}) }
        pantalla.esperarTexto("Lo más bajo", subcadena = true)
        val dias = leidos().filter { DIA.containsMatchIn(it.nombre) }
        assertTrue(dias.joinToString("\n"), dias.size >= 28)
        assertTrue(dias.joinToString("\n"), dias.filter { it.pulsable }.all { it.rol == "Button" && it.activo })
        val elegidos = dias.filter { it.marcable || it.estado != null || it.elegido }
        assertEquals(dias.joinToString("\n"), 1, elegidos.size)
        assertTrue(elegidos.single().toString(), elegidos.single().nombre.startsWith(DIA_SEMANA.getValue(hoy.dayOfWeek.value), ignoreCase = true))
        assertEquals("Selected", elegidos.single().estado)

        // Al tocar otro día, ese pasa a ser el único elegido.
        val otro = hoy.plusDays(1)
        val nodo = pantalla.onAllNodes(hasContentDescription(", ${otro.dayOfMonth} de ", substring = true) and hasClickAction()).onFirst()
        nodo.performScrollTo()
        nodo.performClick()
        pantalla.waitForIdle()
        val ahora = leidos().filter { DIA.containsMatchIn(it.nombre) && it.estado != null }
        assertEquals(ahora.joinToString("\n"), 1, ahora.size)
        assertTrue(ahora.single().toString(), ahora.single().nombre.startsWith(DIA_SEMANA.getValue(otro.dayOfWeek.value), ignoreCase = true))
    }

    private fun poner(contenido: @androidx.compose.runtime.Composable () -> Unit) {
        pantalla.setContent {
            vista = LocalView.current
            TemaConjunta { contenido() }
        }
        pantalla.waitForIdle()
    }

    private fun leidos(): List<Anunciado> {
        pantalla.waitForIdle()
        var leido = emptyList<Anunciado>()
        pantalla.runOnUiThread { leido = anunciados(vista) }
        return leido
    }

    private fun pestanas(): List<Anunciado> {
        pantalla.waitUntil(timeoutMillis = 10_000) { leidos().count { it.rol == "Tab" } == 3 }
        return leidos().filter { it.rol == "Tab" }
    }

    private fun cuentaConAlquiler(alquiler: LocalDate) {
        val db = app.db.openHelper.writableDatabase
        db.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('casa', 'Banco Inventado', 'ES', 'Cuenta de casa inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, 100000, NULL, NULL, 'activa', NULL, 'hash-casa', NULL, 1, 'movil-a', 0)",
        )
        (1L..5L).forEach { meses ->
            db.execSQL(
                "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                    "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('casa', ?, ?, -80000, " +
                    "'RECIBO ALQUILER INVENTADO', NULL, 'banco', 'vivienda', 'auto', NULL, 1, 'movil-a', 0)",
                arrayOf<Any>("m$meses", alquiler.minusMonths(meses).toString()),
            )
        }
    }

    private companion object {
        /** Lo que dice una casilla del calendario: «martes, 13 de octubre. …» (o «… . Hoy, …»). */
        val DIA = Regex("""^\p{L}+, \d{1,2} de \p{L}+( de \d{4})?\.""")
        val DIA_SEMANA = mapOf(1 to "lunes", 2 to "martes", 3 to "miércoles", 4 to "jueves", 5 to "viernes", 6 to "sábado", 7 to "domingo")
    }
}
