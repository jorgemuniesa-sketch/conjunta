package es.carteraconjunta.app.cartera

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.pareja.RepositorioPareja
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.ui.SeccionAjustes
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.inicioEntero
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.inicio.ActualizadorInicio
import es.carteraconjunta.app.ui.inicio.CLAVE_ACTUALIZADOR
import es.carteraconjunta.app.ui.inicio.FinPaso
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.YearMonth

/**
 * La pestaña Inicio: la tarjeta del mes lleva a Movimientos, y cada persona elige qué tarjetas salen y en qué orden.
 * Como contenedor: los primeros pasos mientras falte alguno, los importes ocultos, la frescura de los datos y tirar
 * para actualizar. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class InicioTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, 150000, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', 'm1', ?, -1250, " +
                "'SUPER INVENTADO', NULL, 'banco', 'supermercado', 'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(AppConjunta.hoyMadrid()),
        )
    }

    @Test
    fun laTarjetaDelMesSaleEnInicioYLlevaAMovimientos() {
        var abiertos = 0
        pantalla.setContent { TemaConjunta { PantallaPanel(app, alAbrirMovimientos = { abiertos++ }) } }
        esperar("Este mes")
        esperar("Gastos")
        pantalla.onNodeWithText("Ver movimientos").performScrollTo().performClick()
        assertEquals(1, abiertos)
    }

    @Test
    fun loPendienteDeCarteraSeAvisaEnInicioYLlevaAElla() {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, `end`, source, actualizado_en, origen, borrado) " +
                "VALUES ('plan-detectado', 'p2', NULL, 2500, 4, '2026-09-03', NULL, 'detectado', 1, 'movil-a', 0)",
        )
        var abiertas = 0
        pantalla.setContent { TemaConjunta { PantallaPanel(app, alAbrirCartera = { abiertas++ }) } }
        esperar("Pendiente en Cartera")
        // Con las mismas palabras que la línea de lo pendiente de Cartera.
        esperar("1 cosa por decidir")
        pantalla.onNodeWithText("Pendiente en Cartera").performClick()
        assertEquals(1, abiertas)
        // Y pide que Cartera lo abra desplegado.
        assertEquals(true, app.pendientePedido().value)
    }

    @Test
    fun sinNadaPendienteNoHayAvisoDeCartera() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app, alAbrirCartera = {}) } }
        esperar("Este mes")
        assertEquals(0, pantalla.onAllNodesWithText("Pendiente en Cartera").fetchSemanticsNodes().size)
    }

    @Test
    fun unaTarjetaOcultaDejaDeSalirYSeRecuerdaEnElMovil() {
        assertNull(app.preferencias.disposicionInicio)
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Este mes")

        pantalla.onNodeWithText("Personalizar Inicio").performScrollTo().performClick()
        esperar("Volver a lo de fábrica")
        pantalla.onNode(hasContentDescription("Este mes") and isToggleable()).performClick()
        pantalla.onNodeWithText("Hecho").performClick()

        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText("Este mes").fetchSemanticsNodes().isEmpty()
        }
        // Lo demás sigue como viene de fábrica: lo que no se mira a diario, en su sitio y oculto.
        assertEquals("patrimonio,-este_mes,destacados,proximos,cuentas,conjunta,-mercado,-objetivos,-colchon,-evolucion,-reparto,-ganancia,-detalle", app.preferencias.disposicionInicio)
    }

    @Test
    fun elOrdenElegidoSeGuardaYRestablecerVuelveAlDeFabrica() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Personalizar Inicio")
        pantalla.onNodeWithText("Personalizar Inicio").performScrollTo().performClick()
        esperar("Volver a lo de fábrica")

        pantalla.onNode(hasContentDescription("Subir Este mes")).performClick()
        assertEquals("este_mes,patrimonio,destacados,proximos,cuentas,conjunta,-mercado,-objetivos,-colchon,-evolucion,-reparto,-ganancia,-detalle", app.preferencias.disposicionInicio)
        // Una de las que vienen ocultas también se mueve en el editor, y sigue oculta.
        pantalla.onNode(hasContentDescription("Bajar Evolución")).performClick()
        assertEquals("este_mes,patrimonio,destacados,proximos,cuentas,conjunta,-mercado,-objetivos,-colchon,-reparto,-evolucion,-ganancia,-detalle", app.preferencias.disposicionInicio)

        pantalla.onNodeWithText("Volver a lo de fábrica").performClick()
        assertEquals("patrimonio,este_mes,destacados,proximos,cuentas,conjunta,-mercado,-objetivos,-colchon,-evolucion,-reparto,-ganancia,-detalle", app.preferencias.disposicionInicio)
    }

    @Test
    fun lasCuentasSalenEnInicioYDesdeAhiSeAbreSuPantalla() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        // La cuenta inventada es conjunta: sale en Total y no en la vista de una persona.
        esperar("Banco Inventado")
        pantalla.onNodeWithText("Ana").performClick()
        esperar("No hay cuentas en esta vista.")

        pantalla.onNodeWithText("Gestionar").performScrollTo().performClick()
        esperar("Conectar banco")
        pantalla.onNodeWithText("Inicio").performClick()
        esperar("Personalizar Inicio")
    }

    @Test
    fun alCambiarDeVistaTodoLoSuyoYaEstaCalculado() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Patrimonio · Total")
        esperar("Gastos")
        esperar("Banco Inventado")

        pantalla.onNodeWithText("Conjunta").performClick()
        esperar("Patrimonio · Conjunta")
        // Las cifras de las cuatro vistas se calculan a la vez, fuera del hilo de la pantalla: al llegar a otra vista no
        // hay nada cargando ni cifras a cero, y sus tarjetas ya tienen lo suyo.
        assertEquals(0, pantalla.onAllNodesWithText("Cargando…").fetchSemanticsNodes().size)
        // Con una sola cuenta y sin cartera, el patrimonio ya es su saldo: «Cuentas» solo lo repetiría y no sale.
        assertEquals(0, pantalla.onAllNodesWithText("Banco Inventado").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Gestionar").fetchSemanticsNodes().size)
        // En la conjunta el mes lo cuenta «Cuenta conjunta», en bruto, en lugar de «Este mes»: el mismo mes, una vez.
        assertEquals(1, pantalla.onAllNodesWithText("Cuenta conjunta").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Este mes").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Gastos").fetchSemanticsNodes().size)
        // La vista conjunta no puede tener cartera: Inicio no pinta nada de ella, ni sus tarjetas ni un aviso de que no la tiene.
        assertEquals(0, pantalla.onAllNodesWithText("La cuenta conjunta no tiene ETF").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Aún no hay ETF").fetchSemanticsNodes().size)
        listOf("Reparto de la cartera", "Ganancia o pérdida por ETF", "Por ETF").forEach { tarjeta ->
            assertEquals(tarjeta, 0, pantalla.onAllNodesWithText(tarjeta).fetchSemanticsNodes().size)
        }
        // Sin «Cuentas», la portada lleva a esa cuenta: su pantalla, y de ella se vuelve a Inicio.
        pantalla.onNode(hasText("Patrimonio · Conjunta") and hasClickAction()).performClick()
        esperar("Leer ahora")
        pantalla.onNode(hasText("Inicio") and hasClickAction()).performClick()
        esperar("Patrimonio · Conjunta")
    }

    @Test
    fun inicioSaleEnteroDeUnaVezConElPresupuestoDelMesYLasTarjetasDeLosOtrosModulos() {
        // Con todas las tarjetas a la vista, también las que vienen ocultas (los objetivos).
        app.inicioEntero()
        runBlocking { app.presupuestos.guardar(Vista.TOTAL, null, Dinero(100_000), YearMonth.from(AppConjunta.hoyMadridFecha())) }
        // Una tarjeta de otro módulo que tarda en calcular lo suyo bastante más que el patrimonio: la de la conjunta.
        app.servicio("pareja.repo") {
            RepositorioPareja(app.db, app.ambito) {
                Thread.sleep(400)
                AppConjunta.hoyMadridFecha()
            }
        }
        // El reloj de la pantalla lo lleva la prueba, y despacio: los cálculos van en otros hilos, y con el reloj
        // corriendo solo se agotaría lo que Inicio espera a las tarjetas de los otros módulos (2 s) antes de que lleguen.
        pantalla.mainClock.autoAdvance = false
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        val limite = System.nanoTime() + 20_000_000_000L
        while (pantalla.onAllNodesWithText("Patrimonio · Total").fetchSemanticsNodes().isEmpty()) {
            assertTrue("Inicio no llega", System.nanoTime() < limite)
            Thread.sleep(50)
            pantalla.mainClock.advanceTimeByFrame()
        }

        // En el mismo fotograma que el patrimonio están ya el presupuesto del mes, las cuentas, la cuenta conjunta y los
        // objetivos: nada llega después empujando lo de debajo, y nada sale cargando.
        listOf("Gasto total del mes", "Banco Inventado", "Cuenta conjunta", "Objetivos").forEach {
            assertTrue(it, pantalla.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty())
        }
        assertEquals(0, pantalla.onAllNodesWithText("Cargando…").fetchSemanticsNodes().size)
    }

    @Test
    fun laRentabilidadAnualSaleEnLaTarjetaDelPatrimonioCuandoEstaCalculada() {
        // p1: 10 participaciones que valían 100 € hace un año y hoy valen 110 €.
        val hoy = AppConjunta.hoyMadridFecha()
        val isin = BaseDePrueba.WORLD.isin
        runBlocking {
            app.cartera.guardarFondo(BaseDePrueba.WORLD)
            app.cartera.guardarParticipaciones(
                Participaciones(Persona.P1, isin, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(365), OrigenParticipaciones.MANUAL),
            )
            app.precios.guardar(
                listOf(
                    Precio(isin, hoy.minusDays(365), BigDecimal("100"), FuentePrecio.EODHD),
                    Precio(isin, hoy, BigDecimal("110"), FuentePrecio.EODHD),
                ),
            )
        }
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }

        // La rentabilidad se calcula después de las cifras, fuera del hilo de la pantalla, y llega a su sitio.
        esperar("Patrimonio · Total")
        esperar("Rentabilidad anual (TIR): +", subcadena = true)
        // En la vista conjunta no hay cartera, así que tampoco rentabilidad ni su hueco.
        pantalla.onNodeWithText("Conjunta").performClick()
        esperar("Patrimonio · Conjunta")
        assertEquals(0, pantalla.onAllNodesWithText("Rentabilidad anual", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun sinCuentasNiCarteraLoPrimeroSonLosPrimerosPasosYNoHayTarjetasACero() {
        app.db.openHelper.writableDatabase.execSQL("DELETE FROM accounts")
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }

        esperar("Primeros pasos")
        esperar("Lleváis 0 de 5")
        // Nada de patrimonio a cero ni de «aún no hay…» sueltos: solo por dónde se empieza.
        listOf("Patrimonio · Total", "Este mes", "Personalizar Inicio", "Aún no hay ETF en esta vista.").forEach {
            assertEquals(it, 0, pantalla.onAllNodesWithText(it).fetchSemanticsNodes().size)
        }

        // «Ya lo haré» cierra la tarjeta, se recuerda en este móvil y deja dicho cómo volver a ella.
        pantalla.onNodeWithText("Ya lo haré").performClick()
        esperar("Aún no hay nada que enseñar")
        assertTrue(Preferencias(app).primerosPasosCerrados.value)
        assertEquals(0, pantalla.onAllNodesWithText("Primeros pasos").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Ver los primeros pasos").performClick()
        esperar("Primeros pasos")
        assertFalse(Preferencias(app).primerosPasosCerrados.value)
    }

    @Test
    fun cadaPasoQueFaltaLlevaADondeSeHaceYElHechoYaNoSeToca() {
        var cartera = 0
        val ajustes = mutableListOf<SeccionAjustes>()
        pantalla.setContent { TemaConjunta { PantallaPanel(app, alAbrirCartera = { cartera++ }, alAbrirAjustes = { ajustes += it }) } }
        // Hay una cuenta: ese paso ya está hecho y los demás van delante de las tarjetas.
        esperar("Lleváis 1 de 5")
        esperar("Patrimonio · Total")
        pantalla.onNode(hasText("Conectad un banco") and hasClickAction()).assertDoesNotExist()

        pantalla.onNodeWithText("Importad vuestra clave de Enable Banking").performScrollTo().performClick()
        pantalla.onNodeWithText("Emparejad con el otro móvil").performScrollTo().performClick()
        pantalla.onNodeWithText("Activad los avisos").performScrollTo().performClick()
        assertEquals(listOf(SeccionAjustes.CLAVES, SeccionAjustes.SINCRONIZAR, SeccionAjustes.AVISOS), ajustes)
        pantalla.onNodeWithText("Añadid vuestros ETF").performScrollTo().performClick()
        assertEquals(1, cartera)
    }

    @Test
    fun sinCuentasElPasoDelBancoAbreLaPantallaDeCuentas() {
        app.db.openHelper.writableDatabase.execSQL("DELETE FROM accounts")
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Primeros pasos")

        pantalla.onNodeWithText("Conectad un banco").performClick()
        esperar("Conectar banco")
        pantalla.onNodeWithText("Inicio").performClick()
        esperar("Primeros pasos")
    }

    @Test
    fun conLosImportesOcultosInicioNoEnsenaNingunaCifraSuyaPeroSiLosPorcentajes() {
        // p1: 10 participaciones que valían 100 € hace un año y hoy valen 110 €. La tarjeta de las cuentas es de otro
        // módulo: aquí se quita para mirar solo lo que pinta Inicio.
        val hoy = AppConjunta.hoyMadridFecha()
        val isin = BaseDePrueba.WORLD.isin
        runBlocking {
            app.cartera.guardarFondo(BaseDePrueba.WORLD)
            app.cartera.guardarParticipaciones(
                Participaciones(Persona.P1, isin, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(365), OrigenParticipaciones.MANUAL),
            )
            app.precios.guardar(
                listOf(
                    Precio(isin, hoy.minusDays(365), BigDecimal("100"), FuentePrecio.EODHD),
                    Precio(isin, hoy, BigDecimal("110"), FuentePrecio.EODHD),
                ),
            )
        }
        app.preferencias.disposicionInicio = "patrimonio,mercado,este_mes,-cuentas,evolucion,reparto,ganancia,detalle"
        var ocultos by mutableStateOf(false)
        pantalla.setContent {
            TemaConjunta { CompositionLocalProvider(LocalImportesOcultos provides ocultos) { PantallaPanel(app) } }
        }

        // A la vista: el patrimonio (1.500 € en cuentas y 1.100 € en cartera) y el gasto del mes.
        esperar("2.600,00\u00A0€")
        esperar("-12,50\u00A0€")
        esperar("Rentabilidad anual (TIR): +", subcadena = true)
        assertEquals(0, pantalla.onAllNodesWithText("••••", substring = true).fetchSemanticsNodes().size)

        pantalla.runOnIdle { ocultos = true }
        esperar("••••")
        listOf("2.600,00", "1.500,00", "1.100,00", "12,50", "800,00", "300,00").forEach { cifra ->
            assertEquals(cifra, 0, pantalla.onAllNodesWithText(cifra, substring = true).fetchSemanticsNodes().size)
        }
        // Los porcentajes no delatan ninguna cifra: se quedan.
        assertTrue(pantalla.onAllNodesWithText("Rentabilidad anual (TIR): +", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(pantalla.onAllNodesWithText("+37,5\u00A0%").fetchSemanticsNodes().isNotEmpty())
    }

    /**
     * Revisión A13: la pastilla de la ganancia de la cartera, en la tarjeta del patrimonio, se leía «Sube +300,00 €» y
     * parecía una subida del patrimonio. Ahora se lee junto con lo invertido y diciendo qué es; lo que se ve no cambia.
     */
    @Test
    fun laGananciaDeLaCarteraSeLeeComoGananciaDeLaCarteraYNoComoUnaSubida() {
        // p1: 10 participaciones a 80 € que hoy valen 110 €: gana 300 € sobre 800 € (+37,5 %).
        val hoy = AppConjunta.hoyMadridFecha()
        val isin = BaseDePrueba.WORLD.isin
        runBlocking {
            app.cartera.guardarFondo(BaseDePrueba.WORLD)
            app.cartera.guardarParticipaciones(
                Participaciones(Persona.P1, isin, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(30), OrigenParticipaciones.MANUAL),
            )
            app.precios.guardar(listOf(Precio(isin, hoy, BigDecimal("110"), FuentePrecio.EODHD)))
        }
        var ocultos by mutableStateOf(false)
        pantalla.setContent {
            TemaConjunta { CompositionLocalProvider(LocalImportesOcultos provides ocultos) { PantallaPanel(app) } }
        }
        esperar("Patrimonio · Total")

        val voz = "Ganancia de la cartera: +300,00 € · +37,5 % sobre 800,00 € invertidos"
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodes(hasContentDescription(voz)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, pantalla.onAllNodes(hasContentDescription("Sube +300", substring = true)).fetchSemanticsNodes().size)

        // Con los importes ocultos se queda el porcentaje.
        pantalla.runOnIdle { ocultos = true }
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodes(hasContentDescription("Ganancia de la cartera: +37,5 % sobre •••• invertidos")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun debajoDelSelectorDiceLoFrescosQueEstanLosDatosDeLaVista() {
        val hace35Minutos = System.currentTimeMillis() - 35 * 60_000L
        app.db.openHelper.writableDatabase.execSQL("UPDATE accounts SET last_sync = ?", arrayOf<Any>(hace35Minutos))
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }

        esperar("Actualizado hace 35 min")
        // En la vista de Ana no hay cuentas: no hay frescura de la que hablar.
        pantalla.onNode(hasText("Ana") and isSelectable()).performClick()
        esperar("No hay cuentas en esta vista.")
        assertEquals(0, pantalla.onAllNodesWithText("Actualizado", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun tirarDeInicioActualizaUnaSolaVezYDiceElResultadoEnUnaLineaQueSeVaSola() {
        var lecturas = 0
        app.servicio(CLAVE_ACTUALIZADOR) {
            ActualizadorInicio(hayRed = { true }, bancos = { lecturas++; FinPaso.HECHO }, precios = { FinPaso.NADA })
        }
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Este mes")

        pantalla.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performTouchInput { swipeDown() }
        esperar("Todo al día")
        assertEquals(1, lecturas)

        // El resultado no se queda: a los pocos segundos la línea deja de decirlo.
        pantalla.mainClock.advanceTimeBy(5_000)
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Todo al día").fetchSemanticsNodes().isEmpty() }
    }

    /** Espera a que haya en pantalla un texto: los datos llegan de Room y los cálculos se hacen fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
