package es.carteraconjunta.app.cartera

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

/**
 * La pestaña Cartera: lo pendiente arriba, el resumen de la vista, los ETF como filas que abren su pantalla, lo que
 * cuesta al año, la cuenta de «¿Y si seguimos así?» y la gestión plegada debajo, sin perder ninguna acción. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaCarteraTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        app.preferencias.elegirVista(Vista.TOTAL)
        runBlocking {
            app.cartera.guardarFondo(BaseDePrueba.WORLD)
            app.cartera.guardarFondo(BaseDePrueba.SP500)
            app.precios.guardar(
                listOf(
                    Precio(BaseDePrueba.WORLD.isin, hoy.minusDays(40), BigDecimal("100"), FuentePrecio.EODHD),
                    Precio(BaseDePrueba.WORLD.isin, hoy.minusDays(2), BigDecimal("101.25"), FuentePrecio.EODHD),
                    Precio(BaseDePrueba.WORLD.isin, hoy.minusDays(1), BigDecimal("110.5"), FuentePrecio.EODHD),
                ),
            )
        }
    }

    /** Ana tiene 10 participaciones del MSCI World a 80 € y un plan de 50 € los lunes; Benito, 2 a 100 €. */
    private fun conPosiciones() = runBlocking {
        val world = BaseDePrueba.WORLD.isin
        app.cartera.guardarParticipaciones(
            Participaciones(Persona.P1, world, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(40), OrigenParticipaciones.MANUAL),
        )
        app.cartera.guardarParticipaciones(
            Participaciones(Persona.P2, world, BigDecimal("2"), BigDecimal("100"), hoy.minusDays(40), OrigenParticipaciones.MANUAL),
        )
        app.cartera.guardarPlan(Plan("plan-ana", Persona.P1, world, Dinero(5_000), 1, hoy.minusDays(30), null, OrigenPlan.MANUAL))
    }

    private fun abrir() = pantalla.setContent { TemaConjunta { PantallaCartera(app) } }

    @Test
    fun sinPosicionesCadaEtfSaleConSuUltimoPrecioYElQueNoTieneLoDice() {
        abrir()

        esperar("MSCI World inventado")
        // El más reciente de los precios del primer ETF; el segundo ETF no tiene ninguno.
        esperar("EUNL · Último precio: 110,50\u00A0€ del ${fecha(hoy.minusDays(1))}")
        esperar("SXR8 · Aún sin precio")
        assertEquals(1, pantalla.onAllNodesWithText("Último precio", substring = true).fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodesWithText("Aún sin precio", substring = true).fetchSemanticsNodes().size)
        // Sin participaciones no hay resumen con ceros: se dice qué falta.
        pantalla.onNodeWithText("Aún no hay participaciones").assertExists()
        assertEquals(0, pantalla.onAllNodesWithText("Lo que vale vuestra cartera").fetchSemanticsNodes().size)
    }

    @Test
    fun elResumenDaElValorLaGananciaLoInvertidoLoQueRindeYLoQueCuesta() {
        conPosiciones()
        abrir()

        // 12 participaciones a 110,50 € son 1.326 €; costaron 800 € + 200 €.
        esperar("Lo que vale vuestra cartera")
        esperar("1.326,00\u00A0€")
        esperar("Gana 326\u00A0€, un 32,6\u00A0%")
        pantalla.onNodeWithText("Con los precios del ${Fechas.corta(hoy.minusDays(1), hoy)}").assertExists()
        pantalla.onNode(hasText("Invertido") and hasText("1.000,00\u00A0€")).assertExists()
        // El 0,20 % de 1.326 € son 2,652 €.
        pantalla.onNode(hasText("Cuesta al año") and hasText("2,65\u00A0€") and hasText("un 0,20\u00A0%")).assertExists()
        // La partida es de hace 40 días: con menos de un año no se dice lo que rinde, que sería otro tanto por ciento parecido.
        assertEquals(0, pantalla.onAllNodesWithText("Rinde", substring = true).fetchSemanticsNodes().size)
        // Con un solo ETF, lo que pesa no dice nada: su fila lleva solo el ticker.
        pantalla.onNodeWithText("EUNL").assertExists()
        assertEquals(0, pantalla.onAllNodesWithText("de la cartera", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun conMasDeUnAnoDiceLoQueRindeAlAnoYEnQueSeDiferenciaDeLoGanado() {
        val world = BaseDePrueba.WORLD.isin
        val dia = hoy.minusDays(800)
        runBlocking {
            app.precios.guardar(listOf(Precio(world, dia, BigDecimal("80"), FuentePrecio.EODHD)))
            app.cartera.guardarParticipaciones(Participaciones(Persona.P1, world, BigDecimal("10"), BigDecimal("80"), dia, OrigenParticipaciones.MANUAL))
        }
        abrir()

        esperar("Rinde al año")
        // De 80 € a 110,50 € en 800 días: 1,38125 elevado a 365/800 es 1,159.
        pantalla.waitUntil(30_000) {
            pantalla.onAllNodes(hasText("Rinde al año") and hasText("+15,9\u00A0%")).fetchSemanticsNodes().isNotEmpty()
        }
        // En qué se diferencia del tanto por ciento de arriba va plegado, y sale al tocarlo.
        assertEquals(0, pantalla.onAllNodesWithText("(TIR)", substring = true).fetchSemanticsNodes().size)
        pantalla.onNodeWithText("¿Por qué no es el mismo porcentaje de arriba?").performScrollTo().performClick()
        pantalla.onNodeWithText("(TIR)", substring = true).assertExists()
    }

    @Test
    fun siAUnEtfLeFaltaLaComisionLoQueCuestaAlAnoDiceQueVaSinEl() {
        conPosiciones()
        runBlocking {
            val sinComision = BaseDePrueba.SP500
            app.precios.guardar(listOf(Precio(sinComision.isin, hoy.minusDays(1), BigDecimal("500"), FuentePrecio.EODHD)))
            app.cartera.guardarParticipaciones(
                Participaciones(Persona.P1, sinComision.isin, BigDecimal("1"), BigDecimal("400"), hoy.minusDays(40), OrigenParticipaciones.MANUAL),
            )
        }
        abrir()
        esperar("Cuesta al año")
        // Solo lo del MSCI World: la cifra no es la de toda la cartera y se dice.
        pantalla.onNode(hasText("Cuesta al año") and hasText("2,65\u00A0€")).assertExists()
        esperar("Lo que cuesta al año va sin la comisión de ${BaseDePrueba.SP500.nombre}, que aún no está puesta.")
    }

    @Test
    fun unPosibleSplitSeAvisaUnaSolaVez() {
        conPosiciones()
        // Hoy el World cierra a la décima parte que ayer: un posible split después de la partida de los dos.
        runBlocking {
            app.precios.guardar(listOf(Precio(BaseDePrueba.WORLD.isin, hoy, BigDecimal("11.05"), FuentePrecio.EODHD)))
        }
        abrir()
        // Un split cambia mucho la cifra: lo pendiente sale desplegado, sin plegarse, y la línea lo nombra.
        esperar("Posible split · 1 cosa por decidir")
        esperar("Hay que cuadrar: el precio ha dado un salto")
        // Y la portada, que cuenta las participaciones de antes con el precio nuevo, no se da por buena.
        esperar("Puede que no sea la cifra de verdad", subcadena = true)
        esperar("Vuestros ETF")
        val linea = pantalla.onNodeWithText("Posible split · 1 cosa por decidir")
        linea.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        linea.assert(SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit))
        assertEquals(0, pantalla.onAllNodesWithText("Cerrar", substring = true).fetchSemanticsNodes().size)
        // El aviso de lo pendiente ya lleva su botón de cuadrar: no se dice lo mismo debajo.
        assertEquals(0, pantalla.onAllNodesWithText("Participaciones por cuadrar").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("dividido las participaciones. Copia", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun cadaVistaEnsenaSuCarteraYLaConjuntaDiceQueNoTiene() {
        conPosiciones()
        abrir()
        esperar("Vuestros ETF")

        pantalla.onNode(hasText("Benito") and hasClickAction()).performClick()
        esperar("ETF de Benito")
        // 2 participaciones a 110,50 €: en la portada y en la fila del ETF.
        esperar("Lo que vale la cartera de Benito")
        esperar("Gana 21\u00A0€, un 10,5\u00A0%")
        assertEquals(2, pantalla.onAllNodesWithText("221,00\u00A0€").fetchSemanticsNodes().size)
        // Benito no tiene planes ni compras: la calculadora no se inventa lo que pone cada semana.
        pantalla.onNodeWithText("Aún no hay planes ni compras de las que sacarlo", substring = true).assertExists()
        assertEquals(Vista.P2, app.preferencias.vista.value)

        pantalla.onNode(hasText("Conjunta") and hasClickAction()).performClick()
        esperar("La cuenta conjunta no tiene ETF")
        assertEquals(0, pantalla.onAllNodesWithText("¿Y si seguimos así?").fetchSemanticsNodes().size)
        // La gestión sigue ahí en todas las vistas.
        pantalla.onNodeWithText("Planes semanales").assertExists()
    }

    @Test
    fun tocarUnEtfAbreSuPantallaYSeVuelveALaCartera() {
        conPosiciones()
        abrir()
        esperar("Vuestros ETF")

        pantalla.onNode(hasText("MSCI World inventado") and hasClickAction()).performClick()

        esperar("Lo que vale")
        esperar("1.326,00\u00A0€")
        esperar("Gana 326\u00A0€, un 32,6\u00A0%")
        // Cada trozo va con espacios que no se parten («MSCI World», «Comisión anual 0,20 %»): la línea solo se corta entre
        // ellos. El ISIN va abajo del todo.
        pantalla.onNodeWithText("EUNL · MSCI\u00A0World · Comisión\u00A0anual\u00A00,20\u00A0%").assertExists()
        pantalla.onNodeWithText("ISIN IE00B4L5Y983").assertExists()
        // La posición de las dos personas juntas y la de cada una.
        pantalla.onNode(hasText("Participaciones") and hasText("12")).assertExists()
        pantalla.onNodeWithText("De cada uno").assertExists()
        pantalla.onNode(hasText("Ana") and hasText("10\u00A0part. a\u00A080,00\u00A0€")).assertExists()
        pantalla.onNode(hasText("Benito") and hasText("2\u00A0part. a\u00A0100,00\u00A0€")).assertExists()
        // El último cierre con su fecha, los planes que lo compran y lo que cuesta al año.
        pantalla.onNodeWithText("110,50\u00A0€").assertExists()
        pantalla.onNodeWithText("Último cierre", substring = true).assertExists()
        pantalla.onNodeWithText("Ana · activo").assertExists()
        pantalla.onNode(hasText("Comisión del fondo") and hasText("Un 0,20\u00A0% al año, ya descontado del precio") and hasText("2,65\u00A0€")).assertExists()
        // Lo que es siempre lo mismo va plegado: cuándo se paga el TER y de dónde salen las compras.
        listOf(
            "¿Cuándo se paga?" to "La comisión anual del fondo (TER) ya va descontada del precio",
            "¿De dónde salen las compras?" to "De las salidas de Trade Republic, con el día",
        ).forEach { (pregunta, explicacion) ->
            assertEquals(explicacion, 0, pantalla.onAllNodesWithText(explicacion, substring = true).fetchSemanticsNodes().size)
            pantalla.onNodeWithText(pregunta).performScrollTo().performClick()
            pantalla.onNodeWithText(explicacion, substring = true).assertExists()
        }
        assertEquals(0, pantalla.onAllNodesWithText("Vuestros ETF").fetchSemanticsNodes().size)

        pantalla.onNodeWithText("Cartera").performClick()
        esperar("Vuestros ETF")
    }

    @Test
    fun lasAccionesDeUnEtfEstanEnSuPantalla() {
        abrir()
        esperar("Sin participaciones")
        pantalla.onNode(hasText("S&P 500 inventado") and hasClickAction()).performClick()
        esperar("SXR8 · S&P\u00A0500 · Comisión\u00A0anual\u00A0sin\u00A0poner")

        // Sin precio, la tarjeta del precio ofrece ponerlo a mano; y abajo están precio a mano, editar y borrar.
        assertEquals(2, pantalla.onAllNodes(hasText("Precio a mano") and hasClickAction()).fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Editar").performScrollTo().assertIsDisplayed()

        pantalla.onNodeWithText("Borrar").performScrollTo().performClick()
        esperar("¿Borrar S&P 500 inventado?")
        pantalla.onAllNodes(hasText("Borrar") and hasClickAction())[1].performClick()

        // Borrado: se vuelve a la pestaña y el ETF ya no está.
        esperar("Vuestros ETF")
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText("S&P 500 inventado").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun unEtfConPlanesNoSeBorraYSeDicePorQue() {
        conPosiciones()
        abrir()
        esperar("Vuestros ETF")
        pantalla.onNode(hasText("MSCI World inventado") and hasClickAction()).performClick()
        esperar("Lo que vale")

        pantalla.onNodeWithText("Borrar").performScrollTo().performClick()
        esperar("¿Borrar MSCI World inventado?")
        pantalla.onAllNodes(hasText("Borrar") and hasClickAction())[1].performClick()

        esperar("No se puede borrar: hay planes o participaciones con este ETF.")
    }

    @Test
    fun laGestionVaPlegadaYCadaSeccionSeAbreConSusAcciones() {
        conPosiciones()
        abrir()
        esperar("Gestión")

        // Plegada: lo que hay en una línea, sin las filas.
        pantalla.onNodeWithText("1 activo · 50,00\u00A0€ a la semana").assertExists()
        pantalla.onNodeWithText("2 posiciones de partida").assertExists()
        pantalla.onNodeWithText("Ninguna todavía").assertExists()
        pantalla.onNodeWithText("El PDF o el CSV: pone nombre a los pagos").assertExists()
        assertEquals(0, pantalla.onAllNodesWithText("Añadir plan").fetchSemanticsNodes().size)

        pantalla.onNodeWithText("Planes semanales").performScrollTo().performClick()
        esperar("Añadir plan")
        pantalla.onNodeWithText("Ana · MSCI World inventado").assertExists()

        pantalla.onNodeWithText("Participaciones de partida").performScrollTo().performClick()
        esperar("Añadir participaciones")
        pantalla.onNodeWithText("Importar partida y planes").assertExists()
        pantalla.onNodeWithText("Benito · MSCI World inventado").assertExists()

        pantalla.onNodeWithText("Extracto de Trade Republic").performScrollTo().performClick()
        esperar("Importar PDF o CSV")

        pantalla.onNodeWithText("Precios").performScrollTo().performClick()
        esperar("110,50\u00A0€ · cierre del ${fecha(hoy.minusDays(1))}")

        // Y se pliega otra vez.
        pantalla.onNodeWithText("Planes semanales").performScrollTo().performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Añadir plan").fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun anadirUnEtfSigueArribaEnLaLista() {
        abrir()
        esperar("Sin participaciones")
        // El formulario es un diálogo con campos de texto, que en Robolectric no llega a reposar: basta con el botón.
        pantalla.onNode(hasContentDescription("Añadir ETF") and hasClickAction()).assertIsDisplayed()
    }

    @Test
    fun laCuentaDeSiSigoAsiCambiaConElPlazoYLaRentabilidad() {
        conPosiciones()
        abrir()
        esperar("¿Y si seguimos así?")

        pantalla.onNodeWithText("Los 1.326,00\u00A0€ de hoy, más lo que se pone cada semana, más lo que va rindiendo todo junto.").assertExists()
        // Lo de cada semana sale del plan de Ana: 50 € por 52 semanas entre 12 meses.
        pantalla.onNode(hasText("50,00\u00A0€") and hasText("unos 217\u00A0€ al mes")).assertExists()
        pantalla.onNodeWithText("De los planes de Trade Republic: Ana\u00A050,00\u00A0€. Si cambian, cambia solo.").assertExists()
        pantalla.onNodeWithText("Dentro de 10 años, 35.658\u00A0€: 8.332\u00A0€ los pondría la bolsa.").assertExists()
        // Sin rentabilidad solo está lo aportado: 1.326 € + 5 años × 52 semanas × 50 €.
        pantalla.onNodeWithText("0\u00A0%").performScrollTo().performClick()
        pantalla.onNode(hasContentDescription("5 años")).performScrollTo().performClick()
        esperar("Dentro de 5 años, 14.326\u00A0€", subcadena = true)
        // El valor, en la frase; lo aportado, en la leyenda, y los dos en euros redondos.
        pantalla.onNodeWithText("14.326\u00A0€").assertExists()
        // Se prueba con otra cantidad, de 10 en 10 €: 1.326 € + 5 años × 52 semanas × 60 €.
        pantalla.onNode(hasContentDescription("Subir lo de cada semana")).performScrollTo().performClick()
        esperar("Dentro de 5 años, 16.926\u00A0€", subcadena = true)
        pantalla.onNodeWithText("Estáis probando otra cantidad. Lo de verdad son 50,00\u00A0€ a la semana.").assertExists()
        pantalla.onNodeWithText("Volver a 50,00\u00A0€").performScrollTo().performClick()
        esperar("Dentro de 5 años, 14.326\u00A0€", subcadena = true)
        // El aviso está a la vista, con todas las letras.
        pantalla.onNodeWithText("No es una recomendación.", substring = true).assertExists()
    }

    /** Un plan que la app ha detectado en las salidas de Benito y al que aún no se le ha elegido ETF. */
    private fun conPlanDetectado() {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, `end`, source, actualizado_en, origen, borrado) " +
                "VALUES ('plan-detectado', 'p2', NULL, 2500, 4, ?, NULL, 'detectado', 1, 'movil-a', 0)",
            arrayOf<Any>(hoy.minusDays(28).toString()),
        )
    }

    /** Una salida de 20 € de la cuenta de Trade Republic de Benito marcada a mano como inversión: una compra sin ETF. */
    private fun conCompraSinAsignar() {
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('tr-p2', 'Trade Republic', 'DE', 'Cuenta inventada', NULL, 'EUR', " +
                "'p2', 'p2', NULL, 10000, NULL, NULL, 'activa', NULL, 'hash-tr-p2', NULL, 1, 'movil-a', 0)",
        )
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('tr-p2', 'suelta', ?, -2000, '', NULL, " +
                "'banco', 'inversion', 'manual', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(hoy.minusDays(5).toString()),
        )
        runBlocking { Inversiones.recalcular(app) }
    }

    /**
     * Revisión del tester (A26): lo pendiente ocupaba la primera pantalla y el valor no se veía sin desplazar. Ahora el
     * resumen va arriba y lo pendiente, debajo y plegado en una línea, que es un botón con su estado para TalkBack.
     */
    @Test
    fun loPendienteVaPlegadoDebajoDelResumenYSeResuelveDesdeAhi() {
        conPosiciones()
        // Benito tiene dos ETF: la app no puede saber sola cuál compra su plan detectado ni su compra suelta.
        runBlocking {
            app.cartera.guardarParticipaciones(
                Participaciones(Persona.P2, BaseDePrueba.SP500.isin, BigDecimal("1"), BigDecimal("400"), hoy.minusDays(40), OrigenParticipaciones.MANUAL),
            )
        }
        conPlanDetectado()
        conCompraSinAsignar()
        abrir()
        esperar("2 cosas por decidir · Ver")
        esperar("Vuestros ETF")

        // Plegado: el resumen arriba, la línea debajo y sus tarjetas sin pintar.
        fun altura(texto: String) = pantalla.onNodeWithText(texto).fetchSemanticsNode().positionInRoot.y
        assertEquals(0, pantalla.onAllNodesWithText("Planes detectados").fetchSemanticsNodes().size)
        assertTrue(altura("Con los precios del ${Fechas.corta(hoy.minusDays(1), hoy)}") < altura("2 cosas por decidir · Ver"))
        assertTrue(altura("2 cosas por decidir · Ver") < altura("Vuestros ETF"))
        assertTrue(altura("Vuestros ETF") < altura("Gestión"))
        // Para TalkBack, un botón que dice si está plegado o desplegado.
        val plegada = pantalla.onNode(hasText("2 cosas por decidir · Ver") and hasClickAction())
        plegada.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        plegada.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Plegado"))

        // Al tocarla se despliegan ahí mismo las tarjetas de siempre, entre la línea y los ETF.
        plegada.performClick()
        esperar("Planes detectados")
        esperar("Compras sin asignar")
        pantalla.onNode(hasText("2 cosas por decidir · Cerrar") and hasClickAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Desplegado"))
        assertTrue(altura("Con los precios del ${Fechas.corta(hoy.minusDays(1), hoy)}") < altura("2 cosas por decidir · Cerrar"))
        assertTrue(altura("2 cosas por decidir · Cerrar") < altura("Planes detectados"))
        assertTrue(altura("Planes detectados") < altura("Compras sin asignar"))
        assertTrue(altura("Compras sin asignar") < altura("Vuestros ETF"))

        // La compra sin ETF se asigna con un toque desde la tarjeta de lo pendiente: un chip por cada ETF de Benito (el
        // primero es el del plan, que va encima).
        pantalla.onNodeWithText("¿De qué ETF es?").assertExists()
        pantalla.onAllNodes(hasText("MSCI World inventado") and hasClickAction())[1].performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) {
            runBlocking { app.db.cartera().compra("p2", "suelta") }?.isin == BaseDePrueba.WORLD.isin
        }
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Compras sin asignar").fetchSemanticsNodes().isEmpty() }
        // Queda una, en singular, y sigue desplegada.
        esperar("1 cosa por decidir · Cerrar")

        // Y al plan detectado, igual: deja de estar pendiente y pasa a ser un plan más.
        pantalla.onNodeWithText("¿Qué ETF compra?").assertExists()
        pantalla.onAllNodes(hasText("S&P 500 inventado") and hasClickAction())[0].performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Planes detectados").fetchSemanticsNodes().isEmpty() }
        assertEquals(BaseDePrueba.SP500.isin, runBlocking { app.db.planes().buscar("plan-detectado") }?.isin)
        // Sin nada pendiente, la línea no sale.
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("por decidir", substring = true).fetchSemanticsNodes().isEmpty() }
        esperar("2 activos · 75,00\u00A0€ a la semana")
    }

    @Test
    fun elPlanDetectadoDeQuienSoloTieneUnEtfSeDaDeAltaSolo() {
        conPosiciones()
        conPlanDetectado()
        // Benito solo tiene el World y ningún otro plan: su plan detectado es de ese ETF, sin preguntar.
        runBlocking { Inversiones.recalcular(app) }
        abrir()
        esperar("2 activos · 75,00\u00A0€ a la semana")
        assertEquals(0, pantalla.onAllNodesWithText("Planes detectados").fetchSemanticsNodes().size)
        assertEquals(BaseDePrueba.WORLD.isin, runBlocking { app.db.planes().buscar("plan-detectado") }?.isin)
    }

    @Test
    fun unEtfQueDiceElConceptoSeDaDeAltaDesdeLoPendiente() {
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('tr-p1', 'Trade Republic', 'DE', 'Cuenta inventada', NULL, 'EUR', " +
                "'p1', 'p1', NULL, 10000, NULL, NULL, 'activa', NULL, 'hash-tr-p1', NULL, 1, 'movil-a', 0)",
        )
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('tr-p1', 'todo', ?, -2500, " +
                "'Savings plan execution IE00BK5BQT80 FTSE All-World inventado, quantity: 0.2', NULL, " +
                "'banco', 'inversion', 'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(hoy.minusDays(5).toString()),
        )
        runBlocking { Inversiones.recalcular(app) }
        abrir()
        desplegarLoPendiente("1 cosa por decidir · Ver")
        esperar("ETF por dar de alta")
        // Con el nombre que dice el concepto, su ISIN, la compra que ya va a él y de quién es.
        pantalla.onNodeWithText("IE00BK5BQT80").assertExists()
        pantalla.onNodeWithText("Ana · 1 compra · 25,00\u00A0€").assertExists()
        // En vuestros ETF ya cuenta, con el nombre del concepto y diciendo que falta darlo de alta.
        assertEquals(2, pantalla.onAllNodesWithText("FTSE All-World inventado").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("IE00BK5BQT80, sin dar de alta", substring = true).assertExists()
        pantalla.onNodeWithText("Dar de alta").assertExists()
        // (El diálogo del alta tiene campos de texto y en Robolectric no llega a reposar: se guarda como lo guarda él.)
        runBlocking {
            app.cartera.guardarFondo(Fondo("IE00BK5BQT80", "VWCE", "FTSE All-World inventado", Indice.WORLD, BigDecimal("0.22")))
            Inversiones.recalcular(app)
        }
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("ETF por dar de alta").fetchSemanticsNodes().isEmpty() }
        assertEquals("IE00BK5BQT80", runBlocking { app.db.cartera().compra("p1", "todo") }?.isin)
        // Sus participaciones son las del concepto.
        assertEquals("0.200000", runBlocking { app.db.cartera().compra("p1", "todo") }?.shares)
    }

    /**
     * Dos planes iguales de Benito de los que solo sigue uno: la app ya ha elegido cuál, no piden nada. No cuentan como
     * cosa por decidir: una línea en gris que se despliega igual, sin aviso en Inicio.
     */
    @Test
    fun losPlanesIgualesSolosVanEnUnaLineaInformativa() {
        conPosiciones()
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, `end`, source, actualizado_en, origen, borrado) " +
                "VALUES ('gemelo-parado', 'p2', ?, 4000, 3, ?, ?, 'detectado', 1, 'movil-a', 0)",
            arrayOf<Any>(BaseDePrueba.WORLD.isin, hoy.minusDays(120).toString(), hoy.minusDays(10).toString()),
        )
        sql.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, `end`, source, actualizado_en, origen, borrado) " +
                "VALUES ('gemelo-sigue', 'p2', ?, 4000, 3, ?, NULL, 'detectado', 1, 'movil-a', 0)",
            arrayOf<Any>(BaseDePrueba.SP500.isin, hoy.minusDays(120).toString()),
        )
        abrir()
        esperar("1 plan dado por terminado · Ver")
        assertEquals(0, pantalla.onAllNodesWithText("por decidir", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Planes que ya no se ejecutan").fetchSemanticsNodes().size)
        // Se despliega igual, con su tarjeta de siempre.
        desplegarLoPendiente("1 plan dado por terminado · Ver")
        esperar("Planes que ya no se ejecutan")
        pantalla.onNode(hasText("1 plan dado por terminado · Cerrar") and hasClickAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Desplegado"))
    }

    /** Al tocar «Pendiente en Cartera» en Inicio, Cartera se abre con lo pendiente desplegado y a la vista. */
    @Test
    fun desdeInicioLoPendienteSaleDesplegado() {
        conPlanDetectado()
        app.pendientePedido().value = true
        abrir()
        esperar("1 cosa por decidir · Cerrar")
        esperar("Planes detectados")
        pantalla.onNodeWithText("Planes detectados").assertIsDisplayed()
        // Atendido: la próxima vez que se abra Cartera, como siempre.
        pantalla.waitUntil(timeoutMillis = 10_000) { !app.pendientePedido().value }
    }

    @Test
    fun descartarUnPlanDetectadoLoQuitaDeLoPendiente() {
        conPlanDetectado()
        abrir()
        desplegarLoPendiente("1 cosa por decidir · Ver")
        esperar("Planes detectados")
        pantalla.onNodeWithText("Benito · 25,00\u00A0€").assertExists()

        pantalla.onNodeWithText("Descartar").performClick()

        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Planes detectados").fetchSemanticsNodes().isEmpty() }
        assertEquals(true, runBlocking { app.db.planes().buscar("plan-detectado") }?.borrado)
        assertEquals(listOf("plan-detectado"), runBlocking { app.db.cartera().descartes() }.map { it.id })
    }

    @Test
    fun siElEtfEsDeUnaSolaPersonaLaPosicionDiceDeQuienEs() {
        runBlocking {
            app.cartera.guardarParticipaciones(
                Participaciones(Persona.P1, BaseDePrueba.WORLD.isin, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(40), OrigenParticipaciones.MANUAL),
            )
        }
        abrir()
        esperar("Vuestros ETF")
        pantalla.onNode(hasText("MSCI World inventado") and hasClickAction()).performClick()

        esperar("Lo que vale lo de Ana")
        esperar("Gana 305\u00A0€, un 38,1\u00A0%")
        assertEquals(0, pantalla.onAllNodesWithText("De cada uno").fetchSemanticsNodes().size)
        // Sin planes ni compras, lo dice.
        pantalla.onNodeWithText("Ningún plan semanal compra este ETF.").assertExists()
        pantalla.onNodeWithText("Aún no hay compras de este ETF.").assertExists()
    }

    private fun fecha(dia: LocalDate) = es.carteraconjunta.core.Fechas.corta(dia)

    /** Despliega lo pendiente, que sale plegado en una línea ([linea]: «1 cosa por decidir · Ver»). */
    private fun desplegarLoPendiente(linea: String) {
        esperar(linea)
        pantalla.onNode(hasText(linea) and hasClickAction()).performScrollTo().performClick()
    }

    /** Espera a que haya en pantalla un texto que lo contenga: los datos llegan de Room, fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = true) = pantalla.esperarTexto(texto, subcadena)
}
