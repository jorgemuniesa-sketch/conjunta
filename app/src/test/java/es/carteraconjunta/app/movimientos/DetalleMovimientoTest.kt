package es.carteraconjunta.app.movimientos

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.PrecioE
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El detalle de un movimiento: se abre al tocarlo, enseña el concepto entero, la cuenta y por qué tiene su categoría, y
 * desde él se cambia la categoría, se vuelve a la automática y se crea una regla con su comercio viendo antes cuántos
 * movimientos cambia. Datos inventados, ya clasificados por la app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp")
class DetalleMovimientoTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        cuenta("conjunta", "Banco Inventado", "Cuenta inventada", "conjunta")
        cuenta("de-ana", "Banco Inventado", "Cuenta de Ana", "p1")
        cuenta("broker", "Trade Republic", "Efectivo inventado", "p2")
        movimiento("conjunta", "m1", -1_250, "COMPRA TARJ. 0001 MERCADONA INVENTADA EN UNA CALLE DE NOMBRE MUY LARGO")
        movimiento("conjunta", "m2", -2_000, "ARTESANIA INVENTADA 0001")
        movimiento("conjunta", "m3", -900, "ARTESANIA INVENTADA 0002")
        movimiento("conjunta", "m4", -50_000, "ENVIO A LA OTRA CUENTA")
        movimiento("de-ana", "m5", 50_000, "ENVIO RECIBIDO")
        // Un plan de 50 € el día de la semana de hoy, su salida de hoy (Trade Republic no da concepto) y un precio.
        runBlocking {
            app.db.fondos().guardar(FondoE("IE00INVENTADO", "INVE", "ETF Inventado", "world", "0.20", 1, "movil-a"))
            app.db.planes().guardar(
                PlanE("plan-inventado", "p2", "IE00INVENTADO", 5_000, hoy.dayOfWeek.value, hoy.minusDays(28).toString(), null, "manual", 1, "movil-a"),
            )
            app.db.cartera().guardarPrecios(listOf(PrecioE("IE00INVENTADO", hoy.toString(), "100.0000", "eodhd", 1, "movil-a")))
        }
        movimiento("broker", "m6", -5_000, "")
        runBlocking { app.alCambiarMovimientos() }
    }

    @Test
    fun tocarUnMovimientoAbreSuDetalleConPorQueTieneSuCategoria() {
        abrir()
        pantalla.onNodeWithText("Mercadona Inventada en una Calle de Nombre Muy Largo").performClick()
        esperar("Por la palabra «mercadona»", subcadena = true)
        // El concepto entero (en la lista se corta), la fecha, la cuenta y las acciones.
        esperar(fechaLarga(hoy))
        esperar("Banco Inventado")
        esperar("Categoría")
        esperar("Crear una regla con este comercio")
        // La fila de la categoría ya se toca para cambiarla: no hay además un botón que diga lo mismo.
        assertEquals(0, pantalla.onAllNodesWithText("Cambiar la categoría").fetchSemanticsNodes().size)
        // Y dice en qué vistas cuenta, y cómo: es de la cuenta conjunta.
        esperar("Cuenta como gasto en Total y Conjunta.", subcadena = true)
        // No se cambió a mano: no hay nada que devolver a la automática.
        assertEquals(0, pantalla.onAllNodesWithText("Volver a automática").fetchSemanticsNodes().size)
    }

    @Test
    fun elDetalleDeUnTraspasoDiceConQueCuentaYElDeUnaCompraElEtfYLasParticipaciones() {
        abrir()
        pantalla.onNodeWithText("Envio a la Otra Cuenta").performClick()
        esperar("Es un traspaso con Cuenta de Ana del ${Fechas.corta(hoy, hoy)}", subcadena = true)
        // La categoría se llama «Traspaso» y la línea de debajo dice por qué no cuenta, sin repetir «no cuenta» dos veces.
        esperar("No cuenta como gasto ni ingreso.", subcadena = true)
        esperar("Traspaso")
        assertEquals(0, pantalla.onAllNodesWithText("Traspaso, no cuenta").fetchSemanticsNodes().size)
        cerrarLaHoja()

        pantalla.onNodeWithText("Sin concepto").performClick()
        esperar("Por el plan de 50\u00A0€ de los ${diasEnPlural(hoy.dayOfWeek.value)}", subcadena = true)
        esperar("ETF Inventado (INVE)")
        esperar("0,5 participaciones a 100\u00A0€ (cierre del ${Fechas.corta(hoy)})")
        esperar("No es un gasto: cuenta como invertido en Total y Benito.", subcadena = true)
        // Sin texto del banco no hay comercio con el que hacer una regla.
        assertEquals(0, pantalla.onAllNodesWithText("Crear una regla con este comercio").fetchSemanticsNodes().size)
    }

    @Test
    fun laCategoriaSeCambiaAManoYSeVuelveALaAutomatica() {
        abrir()
        pantalla.onAllNodesWithText("Artesania Inventada").onFirst().performClick()
        esperar("Automática: ninguna palabra clave la reconoce", subcadena = true)

        pantalla.onNode(hasText("Categoría") and hasClickAction()).performClick()
        esperar("Bizum")
        pantalla.onNodeWithText("Salud").performClick()
        // De vuelta en el detalle, ya con la categoría nueva y su motivo.
        esperar("Puesta a mano", subcadena = true)
        assertEquals("salud" to "manual", categoriaDe("m2"))
        // La app aprende el comercio: el otro movimiento de la misma tienda va solo a Salud, y se puede deshacer.
        esperar("A partir de ahora, Artesania Inventada irá a Salud")
        esperar("También cambia 1 movimiento que ya teníais")
        pantalla.waitUntil(10_000) { categoriaDe("m3") == "salud" to "regla" }
        pantalla.onNodeWithText("Deshacer").performClick()
        pantalla.waitUntil(10_000) { categoriaDe("m3") == "otros_gastos" to "auto" }
        assertEquals(0, pantalla.onAllNodesWithText("A partir de ahora, Artesania Inventada irá a Salud").fetchSemanticsNodes().size)
        // Lo puesto a mano en este se queda.
        assertEquals("salud" to "manual", categoriaDe("m2"))

        pantalla.onNodeWithText("Volver a automática").performClick()
        esperar("Automática: ninguna palabra clave la reconoce", subcadena = true)
        assertEquals("otros_gastos" to "auto", categoriaDe("m2"))
    }

    @Test
    fun laReglaNuevaApartaLaCabeceraDeLaPestana() {
        // Abierta desde la lista del mes es una pantalla interior más: la cabecera «Movimientos» se aparta, como con
        // las palabras clave, y queda solo «‹ Movimientos».
        val interiores = es.carteraconjunta.app.ui.componentes.InterioresAbiertos()
        pantalla.setContent {
            androidx.compose.runtime.CompositionLocalProvider(es.carteraconjunta.app.ui.componentes.LocalInterioresAbiertos provides interiores) {
                TemaConjunta { PantallaMovimientos(app) }
            }
        }
        esperar("Palabras clave")
        assertEquals(0, interiores.cuantos)
        pantalla.onAllNodesWithText("Artesania Inventada").onFirst().performClick()
        esperar("Crear una regla con este comercio")
        pantalla.onNodeWithText("Crear una regla con este comercio").performClick()
        esperar("Regla nueva")
        assertEquals(1, interiores.cuantos)
        // Lo que dio el banco se llama igual que en el detalle, no «Comercio».
        esperar("Texto del banco")
        assertEquals(0, pantalla.onAllNodesWithText("Comercio").fetchSemanticsNodes().size)
        pantalla.onNode(hasText("Movimientos") and hasClickAction()).performClick()
        esperar("Palabras clave")
        assertEquals(0, interiores.cuantos)
    }

    @Test
    fun desdeElDetalleSeCreaUnaReglaViendoAntesCuantosMovimientosCambia() {
        abrir()
        pantalla.onAllNodesWithText("Artesania Inventada").onFirst().performClick()
        esperar("Crear una regla con este comercio")
        pantalla.onNodeWithText("Crear una regla con este comercio").performClick()

        // La palabra que se propone sale del texto, sin el número de operación, y se puede cambiar.
        esperar("Regla nueva")
        pantalla.onNode(hasSetTextAction()).assertTextContains("artesania inventada")
        esperar("Elegid una categoría")
        botonGuardar().assertIsNotEnabled()

        pantalla.onNode(hasText("Supermercado") and hasClickAction()).performClick()
        esperar("Cambiarán 2 movimientos")
        esperar("2 movimientos pasan a Supermercado")
        // Con una palabra más concreta cambia solo uno; con una que ya existe, se dice y no se puede guardar.
        pantalla.onNode(hasSetTextAction()).performTextReplacement("artesania inventada 0002")
        esperar("Cambiará 1 movimiento")
        pantalla.onNode(hasSetTextAction()).performTextReplacement("Mercadona")
        esperar("«mercadona» ya es una palabra clave de Supermercado")
        botonGuardar().assertIsNotEnabled()
        pantalla.onNode(hasSetTextAction()).performTextReplacement("artesania inventada")
        esperar("Cambiarán 2 movimientos")

        botonGuardar().assertIsEnabled()
        botonGuardar().performClick()
        // Se vuelve a la lista y los dos movimientos pasan a estar clasificados por la regla.
        esperar("Palabras clave")
        pantalla.waitUntil(timeoutMillis = 10_000) { categoriaDe("m2") == ("supermercado" to "regla") }
        assertEquals("supermercado" to "regla", categoriaDe("m3"))
        assertTrue(runBlocking { app.db.movimientos().reglas() }.any { it.keyword == "artesania inventada" && it.category == "supermercado" })
    }

    @Test
    fun cambiarUnaPataDeUnTraspasoPreguntaSiCambiarLasDos() {
        abrir()
        pantalla.onNodeWithText("Envio a la Otra Cuenta").performClick()
        esperar("Es un traspaso con Cuenta de Ana del ${Fechas.corta(hoy, hoy)}", subcadena = true)
        pantalla.onNode(hasText("Categoría") and hasClickAction()).performClick()
        esperar("Vivienda")
        pantalla.onNodeWithText("Vivienda").performClick()
        // Lo puesto a mano no se empareja: la otra pata contaría como un ingreso suelto. Se dice antes de cambiar nada.
        esperar("Es parte de un traspaso")
        esperar("Pasaría a Otros ingresos")
        assertEquals("traspaso" to "traspaso", categoriaDe("m4"))
        pantalla.onNodeWithText("Poner los dos en Vivienda").performClick()
        pantalla.waitUntil(10_000) { categoriaDe("m4") == "vivienda" to "manual" && categoriaDe("m5") == "vivienda" to "manual" }
    }

    @Test
    fun laPreguntaDelTraspasoSigueAlGirarElMovil() {
        val recreacion = StateRestorationTester(pantalla)
        recreacion.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Palabras clave")
        pantalla.onNodeWithText("Envio a la Otra Cuenta").performClick()
        esperar("Es un traspaso con Cuenta de Ana del ${Fechas.corta(hoy, hoy)}", subcadena = true)
        pantalla.onNode(hasText("Categoría") and hasClickAction()).performClick()
        esperar("Vivienda")
        pantalla.onNodeWithText("Vivienda").performClick()
        esperar("Es parte de un traspaso")

        // Como al girar el móvil: la pregunta sigue, con la otra pata contada otra vez, y se puede contestar.
        recreacion.emulateSavedInstanceStateRestore()
        esperar("Es parte de un traspaso")
        esperar("Pasaría a Otros ingresos")
        pantalla.onNodeWithText("Solo este").performClick()
        pantalla.waitUntil(10_000) { categoriaDe("m4") == "vivienda" to "manual" && categoriaDe("m5") == "otros_ingresos" to "auto" }
    }

    @Test
    fun unaPalabraQueEncajaConCualquierTransferenciaSeAvisaYSePasaARegla() {
        // IBAN inventados: las cuentas de la app acaban en 1111, 2222 y 3333; la de la hipoteca (···4444) no está en ella.
        val sql = app.db.openHelper.writableDatabase
        listOf("conjunta" to "1111", "de-ana" to "2222", "broker" to "3333").forEach { (id, fin) ->
            sql.execSQL("UPDATE accounts SET iban_last4 = ? WHERE id = ?", arrayOf<Any>(fin, id))
        }
        movimiento("conjunta", "h1", -40_000, "Transferencia Interna")
        sql.execSQL("UPDATE movements SET counterparty_account = 'ES00 0000 0000 0000 0000 4444' WHERE id = 'h1'")
        runBlocking {
            app.movimientos.anadirPalabra(es.carteraconjunta.core.modelo.Categoria.VIVIENDA, "Transferencia Interna")
            app.alCambiarMovimientos()
        }
        abrir()
        // En «Palabras clave», en ámbar y con lo que conviene hacer.
        pantalla.onNodeWithText("Palabras clave").performClick()
        esperar("«transferencia interna» encaja con cualquier transferencia; mejor una regla por la cuenta. Abrid una de esas transferencias y tocad «Pasar a regla por cuenta».")
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Palabras clave")

        pantalla.onNodeWithText("Transferencia Interna").performClick()
        esperar("Por la palabra «transferencia interna»", subcadena = true)
        esperar("Encaja con cualquier transferencia")
        // Que cuenta como gasto se dice una vez, bajo la categoría; la cuenta de destino solo dice que es de fuera.
        assertEquals(1, pantalla.onAllNodesWithText("como gasto", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
        esperar("Fuera de la app")
        // El motivo ya no va en ámbar con una frase larga: la única línea de aviso es la corta.
        assertEquals(0, pantalla.onAllNodesWithText("mejor una regla por la cuenta", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Crear una regla con esta cuenta").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Pasar a regla por cuenta").performClick()
        esperar("A partir de ahora, lo que vaya a la cuenta ···4444 irá a Vivienda")
        esperar("Por la regla de la cuenta ···4444", subcadena = true)
        assertEquals(0, pantalla.onAllNodesWithText("Encaja con cualquier transferencia").fetchSemanticsNodes().size)
        assertTrue(runBlocking { app.db.movimientos().reglas() }.any { it.keyword == "es0000000000000000004444" && it.category == "vivienda" && !it.borrado })
        // La palabra ya no hace nada: se ofrece quitarla ahí mismo, con «Deshacer».
        fun viva() = runBlocking { app.db.movimientos().reglas() }.any { it.keyword == "transferencia interna" }
        esperar("Las reglas por cuenta ya hacen lo que hacía «transferencia interna»: quitarla no cambia ningún movimiento.")
        pantalla.onNodeWithText("Quitar la palabra").performClick()
        esperar("«transferencia interna» quitada.")
        pantalla.waitUntil(10_000) { !viva() }
        pantalla.onAllNodesWithText("Deshacer").onLast().performClick()
        pantalla.waitUntil(10_000) { viva() }
        esperar("Quitar la palabra")
    }

    @Test
    fun cambiarSoloUnaPataDejaLaOtraConSuCategoriaAutomatica() {
        abrir()
        pantalla.onNodeWithText("Envio Recibido").performClick()
        esperar("Es un traspaso con Cuenta inventada del ${Fechas.corta(hoy, hoy)}", subcadena = true)
        pantalla.onNode(hasText("Categoría") and hasClickAction()).performClick()
        esperar("Nómina")
        pantalla.onNodeWithText("Nómina").performClick()
        esperar("Pasaría a Otros gastos")
        // Con una categoría de ingresos no se ofrece ponerlas las dos: la salida sería un gasto llamado «Nómina».
        assertEquals(0, pantalla.onAllNodesWithText("Poner los dos en Nómina").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Solo este").performClick()
        pantalla.waitUntil(10_000) { categoriaDe("m5") == "nomina" to "manual" && categoriaDe("m4") == "otros_gastos" to "auto" }
    }

    @Test
    fun unaPalabraGenericaQueYaSobraSePuedeQuitarYDeshacer() {
        // IBAN inventados, como arriba. La hipoteca ya tiene su regla por cuenta: «transferencia interna» no hace nada.
        val sql = app.db.openHelper.writableDatabase
        listOf("conjunta" to "1111", "de-ana" to "2222", "broker" to "3333").forEach { (id, fin) ->
            sql.execSQL("UPDATE accounts SET iban_last4 = ? WHERE id = ?", arrayOf<Any>(fin, id))
        }
        movimiento("conjunta", "h1", -40_000, "Transferencia Interna")
        sql.execSQL("UPDATE movements SET counterparty_account = 'ES00 0000 0000 0000 0000 4444' WHERE id = 'h1'")
        runBlocking {
            app.movimientos.anadirPalabra(es.carteraconjunta.core.modelo.Categoria.VIVIENDA, "Transferencia Interna")
            app.movimientos.anadirPalabra(es.carteraconjunta.core.modelo.Categoria.VIVIENDA, "ES00 0000 0000 0000 0000 4444")
            app.alCambiarMovimientos()
        }
        fun viva() = runBlocking { app.db.movimientos().reglas() }.any { it.keyword == "transferencia interna" }
        abrir()
        pantalla.onNodeWithText("Palabras clave").performClick()
        esperar("Las reglas por cuenta ya hacen lo que hacía «transferencia interna»: quitarla no cambia ningún movimiento.")
        pantalla.onNodeWithText("Quitar la palabra").performClick()
        esperar("«transferencia interna» quitada.")
        pantalla.waitUntil(10_000) { !viva() }
        // La hipoteca sigue en vivienda, por su cuenta.
        pantalla.waitUntil(10_000) { categoriaDe("h1").first == "vivienda" }
        pantalla.onNodeWithText("Deshacer").performClick()
        pantalla.waitUntil(10_000) { viva() }
        esperar("Las reglas por cuenta ya hacen lo que hacía «transferencia interna»: quitarla no cambia ningún movimiento.")
    }

    @Test
    fun conUnBizumNoSeOfreceUnaReglaConSuComercio() {
        movimiento("de-ana", "b1", 1_500, "BIZUM DE LUIS INVENTADO CENA")
        runBlocking { app.alCambiarMovimientos() }
        abrir()
        esperar("Bizum de Luis Inventado Cena")
        pantalla.onNodeWithText("Bizum de Luis Inventado Cena").performClick()
        esperar("Categoría")
        esperar("Bizum, devolución")
        // La otra parte es una persona, y un Bizum va siempre a Bizum: una regla con su nombre no serviría de nada.
        assertEquals(0, pantalla.onAllNodesWithText("Crear una regla con este comercio").fetchSemanticsNodes().size)
    }

    @Test
    fun deLaReglaSeVuelveALaListaSinGuardarNada() {
        abrir()
        pantalla.onAllNodesWithText("Artesania Inventada").onFirst().performClick()
        esperar("Crear una regla con este comercio")
        pantalla.onNodeWithText("Crear una regla con este comercio").performClick()
        esperar("Regla nueva")
        val antes = runBlocking { app.db.movimientos().reglas() }.size

        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Palabras clave")
        esperar("Artesania Inventada")
        assertEquals(antes, runBlocking { app.db.movimientos().reglas() }.size)
    }

    private fun abrir() {
        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Palabras clave")
    }

    private fun botonGuardar() = pantalla.onNode(hasText("Guardar") and hasClickAction())

    /** Cierra la hoja como al deslizarla hacia abajo. */
    private fun cerrarLaHoja() {
        pantalla.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Categoría").fetchSemanticsNodes().isEmpty() }
    }

    private fun categoriaDe(id: String): Pair<String?, String?> =
        runBlocking { app.db.movimientos().buscarMovimiento(if (id == "m5" || id == "b1") "de-ana" else "conjunta", id) }!!.let { it.category to it.categorySource }

    private fun cuenta(id: String, banco: String, nombre: String, titular: String) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, ?, 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, NULL, NULL, NULL, " +
                "'activa', NULL, ?, NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(id, banco, nombre, titular, "hash-$id"),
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

    /** Espera a que haya en pantalla un texto: los datos llegan de Room por flujos, fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.esperarTexto(texto, subcadena)
}
