package es.carteraconjunta.app.cartera

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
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
import es.carteraconjunta.app.bancos.LectorBancos
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.movimientos.mesEnFrase
import es.carteraconjunta.app.objetivos.objetivos
import es.carteraconjunta.app.pareja.RepositorioPareja
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.ui.SeccionAjustes
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.app.ui.inicioEntero
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.inicio.ActualizadorInicio
import es.carteraconjunta.app.ui.inicio.CLAVE_ACTUALIZADOR
import es.carteraconjunta.app.ui.inicio.FinPaso
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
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
import java.time.Instant
import java.time.YearMonth

/**
 * La pestaña Inicio: el mes lleva a Movimientos, y cada persona elige qué sale y en qué orden.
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
    fun elMesDiceLoGastadoYSusCifrasLlevanAMovimientos() {
        var abiertos = 0
        pantalla.setContent { TemaConjunta { PantallaPanel(app, alAbrirMovimientos = { abiertos++ }) } }
        esperar(MES)
        pantalla.onNode(hasText("Gastado") and hasText("13\u00A0€")).assertExists()
        pantalla.onNode(hasText("Ingresos") and hasClickAction()).performScrollTo().performClick()
        assertEquals(1, abiertos)
    }

    @Test
    fun unMesSinLeerDiceQueFaltanLosDatosYPorQue() {
        val leida = System.currentTimeMillis() - 38 * DIA_MS
        val dia = Fechas.corta(Fechas.deMadrid(Instant.ofEpochMilli(leida)), AppConjunta.hoyMadridFecha())
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL("DELETE FROM movements")
        sql.execSQL("UPDATE accounts SET last_sync = ?, connected_by = 'p2'", arrayOf<Any>(leida))
        sql.execSQL(
            "INSERT INTO sync_runs (kind, started_at, ok, note) VALUES ('bancos', ?, 1, ?)",
            arrayOf<Any>(System.currentTimeMillis() - DIA_MS, "Leídas 0 de 1 cuentas; 0 movimientos nuevos o cambiados.\nBanco Inventado: " + LectorBancos.SIN_SESION_AJENA),
        )
        var abiertos = 0
        pantalla.setContent { TemaConjunta { PantallaPanel(app, alAbrirMovimientos = { abiertos++ }) } }
        esperar("sin leer desde el $dia", subcadena = true)
        esperar("La lectura la hace el móvil de Benito", subcadena = true)
        esperar("Aún no hay datos de", subcadena = true)
        // Ni un cero que parezca un mes sin gastos, y la frescura no lo repite.
        pantalla.onAllNodesWithText("Gastado").assertCountEquals(0)
        pantalla.onAllNodesWithText("Ingresos").assertCountEquals(0)
        pantalla.onAllNodesWithText("Actualizado hace", substring = true).assertCountEquals(0)
        // Se puede ver el último mes del que sí se sabe.
        pantalla.onNode(hasText("Ver ", substring = true) and hasText(mesEnFrase(YearMonth.from(Fechas.deMadrid(Instant.ofEpochMilli(leida)))), substring = true)).performClick()
        assertEquals(1, abiertos)
        // Y el aviso lleva a la cuenta, donde está «Reconectar».
        pantalla.onNodeWithText("Ver la cuenta").performClick()
        esperar("Reconectar")
    }

    @Test
    fun unMesLeidoSinGastosSiDiceCero() {
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL("DELETE FROM movements")
        sql.execSQL("UPDATE accounts SET last_sync = ?", arrayOf<Any>(System.currentTimeMillis() - 60_000))
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar(MES)
        pantalla.onNode(hasText("Gastado") and hasText("0\u00A0€")).assertExists()
        pantalla.onAllNodesWithText("sin leer desde", substring = true).assertCountEquals(0)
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
        esperar(DINERO)
        assertEquals(0, pantalla.onAllNodesWithText("Pendiente en Cartera").fetchSemanticsNodes().size)
    }

    @Test
    fun loQueSeOcultaDejaDeSalirYSeRecuerdaEnElMovil() {
        assertNull(app.preferencias.disposicionInicio)
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar(MES)

        pantalla.onNodeWithText("Personalizar Inicio").performScrollTo().performClick()
        esperar("Volver a lo de fábrica")
        pantalla.onNode(hasText("Este mes") and isToggleable()).performClick()
        pantalla.onNodeWithText("Hecho").performClick()

        pantalla.esperarTexto(MES, falta = true)
        // Lo demás sigue como viene de fábrica: lo que no se mira a diario, en su sitio y oculto.
        assertEquals("-este_mes,destacados,proximos,mercado,objetivos,-conjunta,-colchon", app.preferencias.disposicionInicio)
    }

    @Test
    fun elOrdenElegidoSeGuardaYRestablecerVuelveAlDeFabrica() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Personalizar Inicio")
        pantalla.onNodeWithText("Personalizar Inicio").performScrollTo().performClick()
        esperar("Volver a lo de fábrica")

        pantalla.onNode(hasContentDescription("Bajar Este mes")).performClick()
        assertEquals("destacados,este_mes,proximos,mercado,objetivos,-conjunta,-colchon", app.preferencias.disposicionInicio)
        // Una de las que vienen ocultas también se mueve en el editor, y sigue oculta.
        pantalla.onNode(hasContentDescription("Bajar Cuenta conjunta")).performClick()
        assertEquals("destacados,este_mes,proximos,mercado,objetivos,-colchon,-conjunta", app.preferencias.disposicionInicio)

        pantalla.onNodeWithText("Volver a lo de fábrica").performClick()
        assertEquals("este_mes,destacados,proximos,mercado,objetivos,-conjunta,-colchon", app.preferencias.disposicionInicio)
    }

    @Test
    fun lasCuentasSalenEnInicioYDesdeAhiSeAbreSuPantalla() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        // La cuenta inventada es conjunta: sale en Total y no en la vista de una persona.
        esperar("Conjunta · Banco Inventado")
        pantalla.onNodeWithText("Ana").performClick()
        esperar("Sin cuentas todavía")

        pantalla.onNodeWithText("Cuentas y bancos").performScrollTo().performClick()
        esperar("Conectar banco")
        volverAInicio()
        esperar("Personalizar Inicio")
    }

    @Test
    fun alCambiarDeVistaTodoLoSuyoYaEstaCalculado() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar(MES)
        esperar("Conjunta · Banco Inventado")

        pantalla.onNodeWithText("Conjunta").performClick()
        // Las cifras de las cuatro vistas se calculan a la vez, fuera del hilo de la pantalla: al llegar a otra vista no
        // hay nada cargando ni cifras a cero, y sus secciones ya tienen lo suyo.
        esperar("Dinero en la conjunta")
        assertEquals(1, cuantos("13\u00A0€"))
        assertEquals(0, cuantos("Cargando…"))
        // Debajo del mes, lo que entra y sale de la cuenta, en bruto, en lugar de lo ganado y lo ahorrado: una vez.
        assertEquals(1, pantalla.onAllNodes(hasText("Cuenta conjunta") and !hasClickAction()).fetchSemanticsNodes().size)
        assertEquals(0, cuantos("Ahorro"))
        // La vista conjunta no puede tener cartera: Inicio no pinta nada de ella, ni un aviso de que no la tiene.
        listOf("La cuenta conjunta no tiene ETF", "Aún no hay ETF", "Ver la cartera", "Cómo va la bolsa").forEach { assertEquals(it, 0, cuantos(it)) }
        // Con una sola cuenta no hay nada que sumar. Tocarla abre su pantalla, y de ella se vuelve a Inicio.
        assertEquals(0, cuantos("Patrimonio"))
        pantalla.onNode(hasText("Banco Inventado", substring = true) and hasClickAction()).performScrollTo().performClick()
        esperar("Leer ahora")
        volverAInicio()
        esperar("Dinero en la conjunta")
    }

    @Test
    fun inicioSaleEnteroDeUnaVezConElPresupuestoDelMesYLasTarjetasDeLosOtrosModulos() {
        // Con todo a la vista, también lo que viene oculto.
        app.inicioEntero()
        runBlocking {
            app.presupuestos.guardar(Vista.TOTAL, null, Dinero(100_000), YearMonth.from(AppConjunta.hoyMadridFecha()))
            app.objetivos.guardar(Objetivo("obj-1", "Viaje inventado", Dinero(500_000), null, Vista.TOTAL, QueCuenta.CUENTAS, null, IconoObjetivo.META, 1))
        }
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
        while (cuantos(DINERO) == 0) {
            assertTrue("Inicio no llega", System.nanoTime() < limite)
            Thread.sleep(50)
            pantalla.mainClock.advanceTimeByFrame()
        }

        // En el mismo fotograma que el patrimonio están ya el presupuesto del mes, las cuentas, la cuenta conjunta y los
        // objetivos: nada llega después empujando lo de debajo, y nada sale cargando.
        listOf(MES, "Gasto total del mes", "Conjunta · Banco Inventado", "Cuenta conjunta", "Viaje inventado").forEach {
            assertTrue(it, pantalla.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty())
        }
        assertEquals(0, pantalla.onAllNodesWithText("Cargando…").fetchSemanticsNodes().size)
    }

    @Test
    fun sinCuentasNiCarteraLoPrimeroSonLosPrimerosPasosYNoHayTarjetasACero() {
        app.db.openHelper.writableDatabase.execSQL("DELETE FROM accounts")
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }

        esperar("Primeros pasos")
        esperar("Lleváis 0 de 5")
        // Nada de patrimonio a cero ni de «aún no hay…» sueltos: solo por dónde se empieza.
        listOf(DINERO, MES, "Personalizar Inicio", "Sin cuentas todavía").forEach {
            assertEquals(it, 0, pantalla.onAllNodesWithText(it).fetchSemanticsNodes().size)
        }

        // «Ahora no» cierra la tarjeta, se recuerda en este móvil y deja dicho cómo volver a ella.
        pantalla.onNodeWithText("Ahora no").performClick()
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
        // Hay una cuenta: ese paso ya está hecho y los demás van delante de lo demás.
        esperar("Lleváis 1 de 5")
        esperar(DINERO)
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
        volverAInicio()
        esperar("Primeros pasos")
    }

    @Test
    fun conLosImportesOcultosInicioNoEnsenaNingunaCifraPeroSiLosPorcentajes() {
        conCartera(haceDias = 365)
        app.preferencias.disposicionInicio = "mercado,este_mes"
        var ocultos by mutableStateOf(false)
        pantalla.setContent {
            TemaConjunta { CompositionLocalProvider(LocalImportesOcultos provides ocultos) { PantallaPanel(app) } }
        }

        // A la vista: 1.500 € en la cuenta y 1.100 € en cartera, lo que suman y el gasto del mes.
        esperar("1.500,00\u00A0€")
        esperar("2.600\u00A0€ con la cartera")
        esperar(MES)
        esperar("Gana 300\u00A0€, un 37,5\u00A0%")
        assertEquals(0, cuantos("••••"))

        pantalla.runOnIdle { ocultos = true }
        esperar("••••", subcadena = true)
        listOf("2.600", "1.500", "1.100", "12,50", "13\u00A0€", "800,00", "300").forEach { cifra -> assertEquals(cifra, 0, cuantos(cifra)) }
        // Los porcentajes no delatan ninguna cifra: se quedan.
        assertTrue(cuantos("un 37,5\u00A0%") > 0)
    }

    /** Lo que gana la cartera se dice con palabras, en su ficha: no parece una subida del patrimonio (revisión A13). */
    @Test
    fun loQueGanaLaCarteraSeLeeEnSuFichaYLlevaAElla() {
        conCartera(haceDias = 30)
        var abiertas = 0
        pantalla.setContent { TemaConjunta { PantallaPanel(app, alAbrirCartera = { abiertas++ }) } }
        esperar(DINERO)
        val fila = hasText("Cartera") and hasText("Gana 300\u00A0€, un 37,5\u00A0%") and hasText("1.100,00\u00A0€") and hasClickAction()
        pantalla.onNode(fila).performScrollTo().performClick()
        assertEquals(1, abiertas)
    }

    @Test
    fun debajoDelSelectorDiceLoFrescosQueEstanLosDatosDeLaVista() {
        val hace35Minutos = System.currentTimeMillis() - 35 * 60_000L
        app.db.openHelper.writableDatabase.execSQL("UPDATE accounts SET last_sync = ?", arrayOf<Any>(hace35Minutos))
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }

        esperar("Actualizado hace 35 min")
        // En la vista de Ana no hay cuentas: no hay frescura de la que hablar.
        pantalla.onNode(hasText("Ana") and isSelectable()).performClick()
        esperar("Sin cuentas todavía")
        assertEquals(0, pantalla.onAllNodesWithText("Actualizado", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun tirarDeInicioActualizaUnaSolaVezYDiceElResultadoEnUnaLineaQueSeVaSola() {
        var lecturas = 0
        app.servicio(CLAVE_ACTUALIZADOR) {
            ActualizadorInicio(hayRed = { true }, bancos = { lecturas++; FinPaso.HECHO }, precios = { FinPaso.NADA })
        }
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar(DINERO)

        pantalla.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performTouchInput { swipeDown() }
        esperar("Todo al día")
        assertEquals(1, lecturas)

        // El resultado no se queda: a los pocos segundos la línea deja de decirlo.
        pantalla.mainClock.advanceTimeBy(5_000)
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Todo al día").fetchSemanticsNodes().isEmpty() }
    }

    /** p1: 10 participaciones a 80 € que valían 100 € hace [haceDias] días y hoy valen 110 €: gana 300 € sobre 800 €. */
    private fun conCartera(haceDias: Long) = runBlocking {
        val hoy = AppConjunta.hoyMadridFecha()
        val isin = BaseDePrueba.WORLD.isin
        app.cartera.guardarFondo(BaseDePrueba.WORLD)
        app.cartera.guardarParticipaciones(Participaciones(Persona.P1, isin, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(haceDias), OrigenParticipaciones.MANUAL))
        app.precios.guardar(
            listOf(
                Precio(isin, hoy.minusDays(haceDias), BigDecimal("100"), FuentePrecio.EODHD),
                Precio(isin, hoy, BigDecimal("110"), FuentePrecio.EODHD),
            ),
        )
    }

    private fun volverAInicio() = pantalla.onNode(hasText("Inicio") and hasClickAction()).performClick()

    private fun cuantos(texto: String): Int = pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().size

    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.esperarTexto(texto, subcadena)

    private companion object {
        const val DIA_MS = 24L * 60 * 60 * 1000

        /** Lo que se lee encima de lo gastado en «Este mes», y encima del dinero que hay, en la portada. */
        const val MES = "Gastado"
        const val DINERO = "Dinero en las cuentas"
    }
}
