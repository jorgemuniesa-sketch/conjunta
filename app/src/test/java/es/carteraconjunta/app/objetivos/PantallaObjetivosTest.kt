package es.carteraconjunta.app.objetivos

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.inicioEntero
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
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

/**
 * La tarjeta de objetivos de Inicio y su pantalla: invitar a crear el primero, crear con validación, editar, borrar con
 * confirmación y lo que se enseña de cada objetivo. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaObjetivosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()

    /** Ana y Benito, con 3.000 € en la cuenta conjunta y 5.000 € en la de Ana. */
    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        // Los objetivos vienen ocultos en Inicio: se enseñan, como haría quien los quiere ver.
        app.inicioEntero()
        cuenta("casa", "Cuenta de casa", "conjunta", 300_000)
        cuenta("nomina", "Cuenta de Ana", "p1", 500_000)
    }

    private fun cuenta(id: String, nombre: String, titular: String, saldo: Long) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, 'Banco Inventado', 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, ?, " +
                "NULL, NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(id, nombre, titular, saldo, "hash-$id"),
        )
    }

    private fun guardar(
        id: String,
        nombre: String,
        importe: Long,
        vista: Vista = Vista.TOTAL,
        queCuenta: QueCuenta = QueCuenta.CUENTAS,
        fecha: LocalDate? = null,
        creadoEn: Long = 1,
    ) = runBlocking {
        app.objetivos.guardar(Objetivo(id, nombre, Dinero(importe), fecha, vista, queCuenta, null, IconoObjetivo.META, creadoEn))
    }

    private fun fila(id: String) = runBlocking { app.db.objetivos().buscar(id) }

    private fun filas() = runBlocking { app.db.objetivos().leer() }

    /** Espera a que haya en pantalla un texto: los datos llegan de Room y los cálculos se hacen fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.esperarTexto(texto, subcadena)

    /** Espera a que deje de haberlo: al cambiar de vista, lo de la anterior se va con un fundido. */
    private fun esperarQueNoHaya(texto: String) = pantalla.waitUntil(timeoutMillis = 10_000) { hay(texto) == 0 }

    private fun hay(texto: String, subcadena: Boolean = false) =
        pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().size

    private fun pulsar(texto: String) {
        val nodo = pantalla.onNodeWithText(texto)
        // La cabecera, con la vuelta, no se desplaza. Y lo que ya se ve, tampoco: «Editar» sobresale de su título por arriba, y
        // performScrollTo no acaba nunca si lo que busca asoma por encima del principio de la lista.
        if (!nodo.isDisplayed()) nodo.performScrollTo()
        nodo.performClick()
    }

    private fun escribir(campo: String, texto: String) {
        val nodo = pantalla.onNode(hasSetTextAction() and hasText(campo))
        nodo.performTextClearance()
        nodo.performTextInput(texto)
    }

    @Test
    fun sinObjetivosInicioNoLosEnsenaYElPrimeroSeCreaDesdeElMenu() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Todo lo demás")
        assertEquals(0, hay("Objetivos"))
        pulsar("Objetivos de ahorro")
        esperar("Aún no hay objetivos")
        pulsar("Crear objetivo")
        esperar("Nuevo objetivo")
        // Atrás desde el formulario deja en la lista, vacía, y desde ahí se vuelve a Inicio.
        pulsar("Objetivos")
        esperar("Aún no hay objetivos")
        pulsar("Inicio")
        esperar("Personalizar Inicio")
    }

    @Test
    fun crearUnObjetivoDiceLoQueFaltaEnCadaCampoYLuegoSaleEnLaLista() {
        var vueltas = 0
        pantalla.setContent { TemaConjunta { PantallaObjetivos(app, alVolver = { vueltas++ }) } }
        esperar("Aún no hay objetivos")
        pulsar("Crear objetivo")
        esperar("Nuevo objetivo")
        // Nace en la vista de la app (el total) y cuenta todo el patrimonio: 8.000 € hoy.
        esperar("Hoy hay 8.000,00\u00A0€.")

        // Los errores salen al intentar guardar, cada uno en su campo.
        assertEquals(0, hay("Ponedle un nombre"))
        pulsar("Guardar")
        esperar("Ponedle un nombre")
        esperar("Escribid el importe del objetivo")
        esperar("Revisad lo marcado en rojo.")
        assertTrue(filas().isEmpty())

        // Y se van al corregirlos.
        escribir("Nombre", "Colchón de seis meses")
        esperarQueNoHaya("Ponedle un nombre")
        escribir("Importe (€)", "ocho mil")
        esperar("Importe no válido, por ejemplo 15000 o 15.000,50")
        escribir("Importe (€)", "8.000")
        pantalla.waitUntil(5_000) { hay("Importe no válido", subcadena = true) == 0 && hay("Revisad lo marcado en rojo.") == 0 }

        // De la conjunta: no tiene cartera, así que cuentan sus cuentas, o una de ellas.
        pulsar("Conjunta")
        esperar("Hoy hay 3.000,00\u00A0€.")
        assertEquals(0, hay("Todo el patrimonio"))
        assertEquals(0, hay("Solo la cartera"))
        assertEquals(0, hay("Cuenta de Ana"))
        pulsar("Cuenta de casa")
        pantalla.onNodeWithContentDescription("Colchón").performScrollTo().performClick()
        pulsar("Guardar")

        // De vuelta en la lista, con sus cifras: 3.000 € de 8.000 €, el 37 %.
        esperar("Colchón de seis meses")
        esperar("Conjunta · Cuenta de casa")
        esperar("3.000\u00A0€ de 8.000\u00A0€, el 37\u00A0%.")
        esperar("5.000,00\u00A0€")
        assertEquals(0, hay("Fecha límite"))
        val guardado = filas().single()
        assertEquals("Colchón de seis meses", guardado.name)
        assertEquals(800_000L, guardado.targetCents)
        assertEquals("conjunta", guardado.scope)
        assertEquals("cuenta", guardado.counts)
        assertEquals("casa", guardado.accountId)
        assertEquals("colchon", guardado.icon)
        assertNull(guardado.deadline)
        assertEquals(app.preferencias.origen, guardado.origen)
        assertTrue(guardado.id.length >= 32)

        pulsar("Inicio")
        assertEquals(1, vueltas)
    }

    @Test
    fun editarCambiaElObjetivoYQuitarLaFechaLaDejaSinFecha() {
        val fecha = hoy.plusMonths(6)
        guardar("obj-1", "Viaje a Lisboa", 1_000_000, fecha = fecha)
        pantalla.setContent { TemaConjunta { PantallaObjetivos(app, alVolver = {}) } }
        esperar("Viaje a Lisboa")
        esperar("Total · Solo las cuentas")
        // 8.000 € de 10.000 €: faltan 2.000 € en 6 meses, 333,34 € al mes.
        esperar("8.000\u00A0€ de 10.000\u00A0€, el 80\u00A0%.")
        // La fecha y, debajo, cuánto queda.
        esperar(Fechas.corta(fecha))
        esperar("Quedan 6 meses")
        esperar("Para llegar a tiempo")
        esperar("333,34\u00A0€ al mes")

        pulsar("Editar")
        esperar("Editar objetivo")
        esperar(Fechas.corta(fecha))
        // El calendario se abre y se puede dejar sin tocar nada.
        pulsar("Fecha límite")
        esperar("Aceptar")
        pantalla.onNodeWithText("Cancelar").performClick()
        pulsar("Quitar la fecha")
        esperar("Sin fecha")
        escribir("Nombre", "Viaje a Oporto")
        escribir("Importe (€)", "9000,50")
        pulsar("Guardar")

        esperar("Viaje a Oporto")
        esperar("8.000\u00A0€ de 9.001\u00A0€, el 88\u00A0%.")
        esperarQueNoHaya("Para llegar a tiempo")
        val fila = fila("obj-1")!!
        assertEquals("Viaje a Oporto", fila.name)
        assertEquals(900_050L, fila.targetCents)
        assertNull(fila.deadline)
        assertEquals(1L, fila.createdAt)
        assertEquals(1, filas().size)
    }

    @Test
    fun borrarPideConfirmacionYMarcaLaFila() {
        guardar("obj-1", "Viaje a Lisboa", 1_000_000)
        pantalla.setContent { TemaConjunta { PantallaObjetivos(app, alVolver = {}) } }
        esperar("Viaje a Lisboa")
        pulsar("Editar")
        esperar("Editar objetivo")

        pulsar("Borrar objetivo")
        esperar("¿Borrar «Viaje a Lisboa»?")
        esperar("Se borra en los dos móviles. El dinero no se toca.")
        pantalla.onNodeWithText("Cancelar").performClick()
        esperarQueNoHaya("¿Borrar «Viaje a Lisboa»?")
        assertEquals(false, fila("obj-1")!!.borrado)

        pulsar("Borrar objetivo")
        esperar("¿Borrar «Viaje a Lisboa»?")
        pantalla.onNodeWithText("Borrar").performClick()
        esperar("Aún no hay objetivos")
        // Borrar es marcar: la fila sigue, con su marca, para que el borrado llegue al otro móvil.
        val fila = fila("obj-1")!!
        assertTrue(fila.borrado)
        assertEquals(app.preferencias.origen, fila.origen)
    }

    @Test
    fun unObjetivoConseguidoLlevaSuMarcaYNoPideNada() {
        guardar("obj-1", "Colchón", 250_000, Vista.CONJUNTA, fecha = hoy.plusMonths(3))
        pantalla.setContent { TemaConjunta { PantallaObjetivos(app, alVolver = {}) } }
        esperar("Colchón")
        esperar("Conseguido: hay 3.000,00\u00A0€.")
        esperar("De más")
        esperar("500,00\u00A0€")
        assertEquals(0, hay("Falta"))
        assertEquals(0, hay("Para llegar a tiempo"))
        assertEquals(0, hay("%", subcadena = true))
        // La fecha se sigue viendo, sin la cuenta de los meses.
        esperar(Fechas.corta(hoy.plusMonths(3)))
    }

    @Test
    fun laTarjetaDeInicioEnsenaDosObjetivosDeLaVistaYDiceCuantosMasHay() {
        guardar("conseguido", "Colchón", 250_000, Vista.CONJUNTA, creadoEn = 1)
        guardar("con-fecha", "Entrada del piso", 6_000_000, fecha = hoy.plusYears(2), creadoEn = 2)
        guardar("sin-fecha", "Coche", 2_000_000, creadoEn = 3)
        guardar("de-ana", "Curso de Ana", 400_000, Vista.P1, creadoEn = 4)
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }

        // En el total, todos: primero los pendientes (el que tiene fecha delante); los demás se cuentan.
        esperar("Entrada del piso")
        esperar("Faltan 52.000,00\u00A0€ de 60.000,00\u00A0€")
        esperar("13\u00A0%")
        esperar("Coche")
        esperar("y 2 más")
        assertEquals(0, hay("Colchón"))
        assertEquals(1, hay("Ver todos"))

        // En cada vista, los suyos.
        pulsar("Conjunta")
        esperar("Colchón")
        esperar("Conseguido")
        esperarQueNoHaya("Entrada del piso")
        esperarQueNoHaya("y 2 más")
        pulsar("Ana")
        esperar("Curso de Ana")
        pulsar("Benito")
        esperarQueNoHaya("Objetivos")

        // Desde la tarjeta se abre la pantalla, con todos, y se vuelve a Inicio.
        pulsar("Total")
        esperar("Entrada del piso")
        pulsar("Entrada del piso")
        esperar("Añadir")
        for (nombre in listOf("Entrada del piso", "Coche", "Colchón", "Curso de Ana")) esperar(nombre)
        esperar("Ana · Solo las cuentas")
        pulsar("Inicio")
        esperar("Personalizar Inicio")
    }

    private fun movimiento(cuenta: String, id: String, fecha: LocalDate, centimos: Long) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, 'MOVIMIENTO INVENTADO', NULL, " +
                "'banco', NULL, NULL, NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(cuenta, id, fecha.toString(), centimos),
        )
    }

    @Test
    fun elRitmoSeDiceSoloCuandoHayHistorialParaCalcularlo() {
        // La cuenta de Ana tiene historial de hace más de tres meses y este mes le han entrado 600 €: 200 € al mes.
        movimiento("nomina", "viejo", hoy.minusDays(200), 100)
        movimiento("nomina", "reciente", hoy.minusDays(30), 60_000)
        guardar("de-ana", "Curso de Ana", 800_000, Vista.P1, creadoEn = 1)
        guardar("de-los-dos", "Viaje a Lisboa", 1_100_000, creadoEn = 2)
        pantalla.setContent { TemaConjunta { PantallaObjetivos(app, alVolver = {}) } }
        esperar("Curso de Ana")

        // Faltan 3.000 € a 600 € cada tres meses: cinco veces los días de estos tres meses.
        val dias = ChronoUnit.DAYS.between(hoy.minusMonths(3), hoy)
        val llegada = Formato.mesLargo(YearMonth.from(hoy.plusDays(5 * dias)))
        esperar("Al ritmo de los últimos tres meses (200,00\u00A0€ al mes) se llegaría en $llegada.")
        esperar("Los ritmos son una cuenta con lo que ha pasado en los últimos tres meses: no son una previsión ni un consejo.")
        // De la cuenta conjunta no hay historial: de lo que la cuenta no se dice nada, ni un ritmo ni un «no ha crecido».
        assertEquals(1, hay("Al ritmo de", subcadena = true))
        assertEquals(0, hay("no ha crecido", subcadena = true))
    }

    @Test
    fun aLosDosSeLesHablaDeVosotrosYConFechaSeDiceSiNoLlega() {
        movimiento("nomina", "viejo", hoy.minusDays(200), 100)
        movimiento("nomina", "reciente", hoy.minusDays(30), 60_000)
        movimiento("casa", "viejo", hoy.minusDays(200), 100)
        guardar("sin-fecha", "Viaje a Lisboa", 1_100_000, creadoEn = 1)
        guardar("con-fecha", "Reforma", 1_100_000, fecha = hoy.plusDays(92), creadoEn = 2)
        pantalla.setContent { TemaConjunta { PantallaObjetivos(app, alVolver = {}) } }
        esperar("Viaje a Lisboa")

        val dias = ChronoUnit.DAYS.between(hoy.minusMonths(3), hoy)
        val llegada = Formato.mesLargo(YearMonth.from(hoy.plusDays(5 * dias)))
        esperar("Al ritmo de los últimos tres meses (200,00\u00A0€ al mes) llegaríais en $llegada.")
        // En 92 días, a 600 € cada [dias] días, entran 600 € como mucho: de los 3.000 € que faltan, faltarían unos 2.400 €.
        val faltarian = Dinero(300_000 - 60_000 * 92 / dias).formatear()
        esperar("Al ritmo de los últimos tres meses (200,00\u00A0€ al mes) no llega a tiempo: faltarían $faltarian.")
    }

    @Test
    fun siLaCuentaDelObjetivoYaNoEstaSeDiceYNoSePintanCifras() {
        runBlocking {
            app.objetivos.guardar(Objetivo("obj-1", "Reforma", Dinero(500_000), null, Vista.P1, QueCuenta.CUENTA, "cuenta-borrada", IconoObjetivo.CASA, 1))
        }
        pantalla.setContent { TemaConjunta { PantallaObjetivos(app, alVolver = {}) } }
        esperar("Reforma")
        esperar("La cuenta de este objetivo ya no está. Editadlo para elegir otra.")
        assertEquals(0, hay("Falta"))
        // Al editarlo, guardar sin elegir otra cuenta no vale.
        pulsar("Editar")
        esperar("Editar objetivo")
        pulsar("Guardar")
        esperar("Elegid una cuenta")
        pulsar("Cuenta de Ana")
        pulsar("Guardar")
        esperar("Ana · Cuenta de Ana")
        assertEquals("nomina", fila("obj-1")!!.accountId)
    }
}
