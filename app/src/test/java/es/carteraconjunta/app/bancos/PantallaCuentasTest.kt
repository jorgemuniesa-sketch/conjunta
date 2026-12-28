package es.carteraconjunta.app.bancos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import es.carteraconjunta.app.movimientos.NombreVisible
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.runBlocking
import org.junit.After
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
 * Las cuentas en pantalla: la lista por titular, la pantalla de una cuenta con su saldo de cada día, sus acciones
 * (alias, titular, reconectar, leer) y el camino desde Inicio. Tres cuentas inventadas, una con el permiso a punto de
 * caducar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaCuentasTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val dao get() = app.db.bancos()
    private val hoy: LocalDate = AppConjunta.hoyMadridFecha()
    private val ahora = System.currentTimeMillis()

    @Before
    fun datos() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        runBlocking {
            listOf(
                cuenta(CASA, "Banco Inventado", "Cuenta de casa", "7740", "conjunta", "p1", 348_215, permisoDias = 160),
                cuenta(NOMINA, "Banco Inventado", "Cuenta nómina", "4821", "p1", "p1", 591_740, permisoDias = 160),
                cuenta(AHORRO, "Banco Inventado", "Cuenta de ahorro", "0033", "p1", "p1", 10_000, permisoDias = 160),
                cuenta(BROKER, "Trade Republic", "Cuenta de efectivo", null, "p2", "p2", 126_408, permisoDias = 6),
            ).forEach { dao.guardarCuenta(it) }
            dao.guardarMovimientos(
                listOf(
                    mov(CASA, hoy, -5_000, "PANADERIA INVENTADA", "otros_gastos"),
                    mov(CASA, hoy.minusDays(1), 100_000, "TRANSFERENCIA INVENTADA", "otros_ingresos"),
                    mov(CASA, hoy.minusDays(40), -20_000, "RECIBO INVENTADO", "hogar"),
                    mov(CASA, hoy.minusDays(200), 500_000, "INGRESO ANTIGUO", "otros_ingresos"),
                ) +
                    // Veinticuatro más, anteriores a los 90 días del gráfico, para que haya más de una página.
                    (1..24).map { mov(CASA, hoy.minusDays(100L + it), -100, "CAFE INVENTADO $it", "restaurantes") } +
                    mov(BROKER, hoy.minusDays(3), 25_000, "", "otros_ingresos"),
            )
            // Una lectura reciente: al abrir la pantalla no se pide otra.
            dao.registrar(EjecucionE(kind = TIPO_EJECUCION, startedAt = ahora - 35 * MINUTO, ok = true, note = "Leídas 4 de 4 cuentas; 2 movimientos nuevos o cambiados."))
        }
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    // ---- La lista ----

    @Test
    fun laListaVaPorTitularConSuSubtotalYSoloAvisaDeLoQueToca() {
        montarCuentas()
        esperar(RESUMEN)
        assertEquals(1, cuantos("10.763,63\u00A0€"))

        // La conjunta primero, luego cada persona; el subtotal de Ana suma sus dos cuentas.
        val conjunta = arribaDe("Conjunta")
        val ana = arribaDe("Ana")
        val benito = arribaDe("Benito")
        assertTrue(conjunta < ana && ana < benito)
        assertEquals(1, cuantos("6.017,40\u00A0€"))
        assertTrue(ana < arribaDe("Cuenta de ahorro") && arribaDe("Cuenta nómina") < benito)
        // El aviso solo sale en la cuenta a la que le quedan seis días de permiso.
        assertEquals(1, cuantos("El permiso caduca en 6 días"))
        esperar("Última lectura: hace 35 minutos · Leídas 4 de 4 cuentas; 2 movimientos nuevos o cambiados.", enLista = true)
        // Los controles de cada cuenta ya no están en la lista: viven en la pantalla de la cuenta.
        assertEquals(0, cuantos("Cambiar alias"))
        assertEquals(0, cuantos("Reconectar"))
        assertEquals(0, cuantos("Titular"))
    }

    @Test
    fun tocarUnaCuentaAbreSuPantallaYDeEllaSeVuelveALaLista() {
        var salidas = 0
        montarCuentas(alVolver = { salidas++ })
        esperar(RESUMEN)

        pantalla.onNode(hasText("Cuenta nómina") and hasClickAction()).performClick()
        esperar("Alias y titular", enLista = true)
        assertEquals(0, cuantos(RESUMEN))
        // La vuelta de una cuenta abierta desde la lista lleva a la lista, no fuera.
        pantalla.onNode(hasText("Cuentas y bancos") and hasClickAction()).performClick()
        esperar(RESUMEN)
        assertEquals(0, salidas)

        pantalla.onNode(hasText("Inicio") and hasClickAction()).performClick()
        assertEquals(1, salidas)
    }

    @Test
    fun conectarBancoYPegarLaDireccionDeVueltaSiguenEnLaLista() {
        app.secretos.guardarClaveBanco(Persona.P1, Entorno.APP_ID, Entorno.CLAVE_RSA)
        montarCuentas()
        esperar(RESUMEN)

        pantalla.onNode(hasText("Conectar banco") and hasClickAction()).performClick()
        esperar("¿Quién conecta?")
        // Solo Ana tiene clave en este móvil: va elegida, y falta elegir el banco.
        esperar("Benito no tiene clave en este móvil")
        pantalla.onNodeWithText("Ir al banco").assertIsNotEnabled()
        pantalla.onNodeWithText("Ibercaja").performClick()
        pantalla.onNodeWithText("Ir al banco").assertIsEnabled()
        pantalla.onNodeWithText("Cancelar").performClick()

        // Pegar la dirección de vuelta sigue estando, al final de la lista y en pequeño. (Su diálogo lleva un campo de
        // texto, y en Robolectric un diálogo con campo de texto no llega a reposar: aquí no se abre.)
        esperar("¿Habéis entrado en el banco y el navegador no ha vuelto a la app?", enLista = true)
        pantalla.onNode(hasText("Pegar la dirección de vuelta") and hasClickAction()).assertIsEnabled()
        assertTrue(arribaDe("Pegar la dirección de vuelta") > arribaDe("Cuenta de efectivo"))
    }

    @Test
    fun unaConexionAMediasOfreceArribaPegarLaDireccionYSePuedeDescartar() {
        app.bancos.sesiones.guardarPendiente(AutorizacionPendiente("estado-inventado", Persona.P1, "Ibercaja", "ES", emptyList(), ahora - 2 * MINUTO))
        montarCuentas()
        esperar("Conexión con Ibercaja a medias")
        // Arriba, antes que el saldo y las cuentas, y con su botón; el enlace pequeño del final sobra mientras tanto.
        assertTrue(arribaDe("Conexión con Ibercaja a medias") < arribaDe(RESUMEN))
        pantalla.onNode(hasText("Pegar la dirección") and hasClickAction()).assertIsEnabled()
        assertEquals(0, cuantos("Pegar la dirección de vuelta"))

        pantalla.onNodeWithText("Descartar").performClick()
        esperar("Conexión con Ibercaja a medias", falta = true)
        assertEquals(null, app.bancos.sesiones.pendiente())
        // Sin conexión a medias, pegar la dirección sigue estando, abajo y en pequeño.
        esperar("Pegar la dirección de vuelta", enLista = true)
    }

    @Test
    fun enLaPantallaDeUnaCuentaTambienSeOfrecePegarLaDireccionDeUnaConexionAMedias() {
        // Al reconectar se sale al navegador desde la pantalla de la cuenta, y a ella se vuelve si no vuelve solo.
        app.bancos.sesiones.guardarPendiente(AutorizacionPendiente("estado-inventado", Persona.P2, "Trade Republic", "DE", emptyList(), ahora - 2 * MINUTO))
        montarCuentas(cuentaInicial = BROKER)
        esperar("Conexión con Trade Republic a medias")
        pantalla.onNode(hasText("Pegar la dirección") and hasClickAction()).assertIsEnabled()

        pantalla.onNodeWithText("Descartar").performClick()
        esperar("Conexión con Trade Republic a medias", falta = true)
        assertEquals(null, app.bancos.sesiones.pendiente())
    }

    @Test
    fun actualizarPideUnaLecturaYMientrasNoSePuedePedirOtra() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        montarCuentas()
        esperar(RESUMEN)

        pantalla.onNode(hasText("Actualizar") and hasClickAction()).assertIsEnabled().performClick()
        // Sin red la lectura queda en cola: se dice, y los dos botones de leer esperan.
        esperar("Se leerán los bancos en cuanto haya conexión.")
        assertEquals(1, WorkManager.getInstance(app).getWorkInfosForUniqueWork(TrabajoBancos.AHORA).get().size)
        pantalla.onNode(hasText("Actualizar") and hasClickAction()).assertIsNotEnabled()

        pantalla.onNode(hasText("Cuenta de casa") and hasClickAction()).performClick()
        esperar("Leer ahora")
        pantalla.onNode(hasText("Leer ahora") and hasClickAction()).assertIsNotEnabled()
        esperar("Se leerán los bancos en cuanto haya conexión.")
    }

    @Test
    fun leerAhoraPideLaLecturaDeEsaCuentaSola() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val trabajos = WorkManager.getInstance(app)
        montarCuentas(cuentaInicial = CASA)
        esperar("Leer ahora")

        pantalla.onNode(hasText("Leer ahora") and hasClickAction()).assertIsEnabled().performClick()
        // Sin red queda en cola: se dice, y no se puede pedir otra mientras tanto.
        esperar("Se leerá esta cuenta en cuanto haya conexión.")
        pantalla.onNode(hasText("Leer ahora") and hasClickAction()).assertIsNotEnabled()
        val pedida = trabajos.getWorkInfosForUniqueWork(TrabajoBancos.deCuenta(CASA)).get().single()
        assertTrue(pedida.tags.any { it.endsWith("TrabajoLecturaBancos") })
        // No es la lectura de todas: esa sigue sin pedir, ni de otra cuenta.
        assertTrue(trabajos.getWorkInfosForUniqueWork(TrabajoBancos.AHORA).get().isEmpty())
        assertTrue(trabajos.getWorkInfosForUniqueWork(TrabajoBancos.deCuenta(NOMINA)).get().isEmpty())
    }

    @Test
    fun siLeerLaCuentaFallaLoDiceEnSuPantallaHastaQueSeLeaBien() {
        val infos = { estado: androidx.work.WorkInfo.State, ok: Boolean, problema: String?, hecha: Long ->
            listOf(
                androidx.work.WorkInfo(
                    java.util.UUID.randomUUID(), estado, emptySet(),
                    androidx.work.workDataOf(TrabajoBancos.OK to ok, TrabajoBancos.PROBLEMA to problema, TrabajoBancos.HECHA to hecha),
                ),
            )
        }
        val fallo = avisoLectura(infos(androidx.work.WorkInfo.State.SUCCEEDED, false, "El banco no permite más lecturas por ahora", 2_000), 1_000)!!
        assertEquals(false, fallo.ok)
        assertEquals("El banco no permite más lecturas por ahora", fallo.texto)
        // Leída bien después, o sin nada que decir, o aún en marcha: nada.
        assertEquals(null, avisoLectura(infos(androidx.work.WorkInfo.State.SUCCEEDED, false, "fallo", 2_000), 3_000))
        assertEquals(null, avisoLectura(infos(androidx.work.WorkInfo.State.SUCCEEDED, true, null, 2_000), 1_000))
        assertEquals(null, avisoLectura(infos(androidx.work.WorkInfo.State.RUNNING, false, "fallo", 2_000), 1_000))

        val casa = runBlocking { dao.cuenta(CASA) }!!
        pantalla.setContent {
            TemaConjunta {
                PantallaCuenta(
                    app, casa, "Cuentas y bancos", {}, enCurso = null, puedeLeer = true, aMedias = null, alPegarVuelta = {},
                    alDescartarAMedias = {}, alLeerAhora = {}, avisoLectura = fallo, alReconectar = {}, alEditarAlias = {},
                    alCambiarTitular = {}, alCambiarSoloInversion = {},
                )
            }
        }
        esperar("No se ha podido leer: el banco no permite más lecturas por ahora.")
    }

    // ---- El historial de lecturas ----

    /**
     * Desde la lista, el historial de lecturas de este móvil: cada cuenta con sus fallos y, día a día, las lecturas que
     * fueron bien juntas y las que fallaron con su motivo en palabras (sin códigos de la API). Lo de hace más de 90 días
     * no sale.
     */
    @Test
    fun elHistorialDiceCuandoSeLeyoYPorQueFallo() {
        runBlocking {
            // Ayer, una que falló por el permiso de la cuenta de casa (aviso en su línea, como los escribe la lectura) y
            // otra que fue bien. Hace 100 días, una que ya no sale.
            dao.registrar(
                EjecucionE(
                    kind = TIPO_EJECUCION, startedAt = ahora - DIA - 2 * MINUTO, ok = false,
                    note = "Leídas 3 de 4 cuentas; 0 movimientos nuevos o cambiados.\nBanco Inventado ···7740: " +
                        "El permiso del banco ha caducado o se ha revocado (EXPIRED_SESSION); hay que volver a conectarlo",
                ),
            )
            dao.registrar(EjecucionE(kind = TIPO_EJECUCION, startedAt = ahora - DIA, ok = true, note = "Leídas 4 de 4 cuentas; 3 movimientos nuevos o cambiados."))
            dao.registrar(EjecucionE(kind = TIPO_EJECUCION, startedAt = ahora - 100 * DIA, ok = false, note = "Leídas 0 de 4 cuentas; 0 movimientos nuevos o cambiados.\nAntigua: no sale"))
        }
        montarCuentas()
        esperar(RESUMEN)
        pantalla.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Historial de lecturas"))
        pantalla.onNode(hasText("Historial de lecturas") and hasClickAction()).performClick()
        esperar("Cada cuenta")

        // La cuenta de casa, con su fallo; las demás, sin ninguno.
        assertEquals(1, cuantos("1 fallo"))
        assertEquals(3, cuantos("Sin fallos"))
        // Lo que falló, con el nombre de la cuenta como en la lista y el motivo en palabras de la app.
        esperar("El permiso del banco ha caducado. Hay que volver a conectar la cuenta.", enLista = true)
        assertTrue(cuantos("Cuenta de casa") >= 2)
        assertEquals(0, pantalla.onAllNodesWithText("EXPIRED_SESSION", substring = true).fetchSemanticsNodes().size)
        // La de ayer que fue bien y la de hace 35 minutos, cada una en su día y sin más. Entre las 00:00 y las 00:35 de
        // Madrid las dos son de ayer y van juntas: la prueba fallaba a esas horas.
        val madrid = java.time.ZoneId.of("Europe/Madrid")
        fun dia(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(madrid).toLocalDate()
        if (dia(ahora - 35 * MINUTO) == dia(ahora - DIA)) {
            assertEquals(1, cuantos("2 lecturas sin problemas"))
        } else {
            assertEquals(2, cuantos("1 lectura sin problemas"))
        }
        assertEquals(0, pantalla.onAllNodesWithText("no sale", substring = true).fetchSemanticsNodes().size)

        // Se vuelve a la lista.
        pantalla.onNode(hasText("Cuentas y bancos") and hasClickAction()).performClick()
        esperar(RESUMEN)
    }

    // ---- La pantalla de una cuenta ----

    @Test
    fun laPantallaDeUnaCuentaEnsenaSuSaldoElMesLaConexionYSusMovimientos() {
        montarCuentas(cuentaInicial = CASA)
        esperar("Cuenta de casa")

        esperar("Banco Inventado ···7740 · Conjunta")
        esperar("Saldo del ${Formato.fecha(hoy, hoy)}")
        esperar("3.482,15\u00A0€")
        // Junto al saldo, cuándo se leyó, dicho como lo diría una persona.
        esperar("Leída hace 35 minutos")
        // Este mes: lo de hoy siempre; lo de ayer, si ayer era ya este mes.
        val ayerEsEsteMes = hoy.minusDays(1).month == hoy.month
        esperar("Ha entrado")
        esperar(if (ayerEsEsteMes) "+1.000,00\u00A0€" else "0,00\u00A0€")
        esperar("-50,00\u00A0€")
        esperar(if (ayerEsEsteMes) "+950,00\u00A0€" else "-50,00\u00A0€")

        esperar(NombreVisible.de("PANADERIA INVENTADA"), enLista = true)
        esperar("Conexión con el banco", enLista = true)
        esperar("Hasta el ", subcadena = true, enLista = true)
        esperar("Hace 35 minutos", enLista = true)
        esperar("Conectada por", enLista = true)
        // Con el permiso lejos de caducar no hay nada que reconectar.
        assertEquals(0, cuantos("Reconectar"))
    }

    @Test
    fun elGraficoDelSaldoCuadraConLosMovimientos() {
        montarCuentas(cuentaInicial = CASA)
        esperar("Saldo del ${Formato.fecha(hoy, hoy)}")

        // Hoy 3.482,15 €. Antes de los 50 € de hoy, 3.532,15 € (el máximo); antes de los 1.000 € de ayer, 2.532,15 € (el
        // mínimo); y antes del recibo de 200 € de hace 40 días, 2.732,15 €, que es el saldo de hace 90 días.
        val primero = hoy.minusDays(90)
        val resumen = "Saldo de Cuenta de casa: de 2.732,15\u00A0€ el ${Formato.fecha(primero)} a 3.482,15\u00A0€ el ${Formato.fecha(hoy)}. " +
            "Máximo 3.532,15\u00A0€ y mínimo 2.532,15\u00A0€. Al tocar el gráfico se ve el saldo de un día."
        // El saldo de cada día se calcula fuera del hilo de la pantalla: el gráfico llega un instante después.
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodes(hasContentDescription(resumen)).fetchSemanticsNodes().isNotEmpty() }
        val grafico = pantalla.onNode(hasContentDescription(resumen))
        grafico.assertExists()
        // Lo que ha cambiado el saldo va en una frase, sin tanto por ciento: la nómina de ayer no es una ganancia
        // (DISENO.md, «Ganancias y cambios»). Antes era un ChipVariacion con su porcentaje.
        esperar("Ha subido 750,00\u00A0€ desde el ${Formato.fecha(primero, hoy)}.")
        assertEquals(0, cuantos("%", subcadena = true))
        assertEquals(0, cuantos("2.732,15\u00A0€"))

        // Tocar el principio del gráfico enseña el saldo de ese día, con su fecha.
        grafico.performTouchInput { click(Offset(1f, centerY)) }
        esperar("Saldo del ${Formato.fecha(primero, hoy)}")
        esperar("2.732,15\u00A0€")
        // El eje dice sus extremos sin año salvo si el periodo cruza de año.
        esperar(Formato.extremos(primero, hoy).first)
        assertEquals(0, cuantos("Saldo del ${Formato.fecha(hoy, hoy)}"))
        // Y tocar su guía otra vez vuelve al último saldo.
        grafico.performTouchInput { click(Offset(1f, centerY)) }
        esperar("Saldo del ${Formato.fecha(hoy, hoy)}")
    }

    @Test
    fun unMovimientoDeLaCuentaSeAbreAlTocarloYAlCerrarloSeVuelveALaCuenta() {
        montarCuentas(cuentaInicial = CASA)
        val panaderia = NombreVisible.de("PANADERIA INVENTADA")
        esperar(panaderia, enLista = true)
        pantalla.onNode(hasText(panaderia) and hasClickAction()).performClick()
        // Su detalle, el mismo que en Movimientos: con su cuenta y lo que se puede hacer con él.
        esperar("Crear una regla", subcadena = true)
    }

    @Test
    fun verMasCargaMasMovimientosHastaQueNoQuedan() {
        montarCuentas(cuentaInicial = CASA)
        esperar("Últimos movimientos", enLista = true)

        // Una veintena al entrar: los tres recientes y los diecisiete cafés más cercanos.
        esperar(NombreVisible.de("CAFE INVENTADO 17"), enLista = true)
        assertEquals(0, cuantos(NombreVisible.de("CAFE INVENTADO 18")))
        esperar("Ver más", enLista = true)
        pantalla.onNode(hasText("Ver más") and hasClickAction()).performClick()

        esperar(NombreVisible.de("CAFE INVENTADO 24"), enLista = true)
        esperar(NombreVisible.de("INGRESO ANTIGUO"), enLista = true)
        // Ya están los veintiocho: no queda nada que cargar.
        esperar("Alias y titular", enLista = true)
        assertEquals(0, cuantos("Ver más"))
    }

    @Test
    fun elTitularSeCambiaConSuChipYLaCuentaCambiaDeGrupo() {
        montarCuentas()
        esperar(RESUMEN)
        pantalla.onNode(hasText("Cuenta de ahorro") and hasClickAction()).performClick()
        esperar("Alias y titular", enLista = true)

        pantalla.onNode(hasText("Benito") and hasClickAction()).performClick()
        pantalla.waitUntil(10_000) { runBlocking { dao.cuenta(AHORRO) }?.owner == "p2" }
        val guardada = runBlocking { dao.cuenta(AHORRO) }!!
        // El titular lo elige una persona: lleva su propio sello, y el de lo que viene del banco no se toca.
        assertTrue(guardada.ajustesEn > 0)
        assertEquals(1L, guardada.actualizadoEn)

        // La pantalla se repinta con el titular nuevo cuando le llega de Room, un momento después de guardarlo.
        pantalla.waitUntil(10_000) {
            runCatching { pantalla.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Banco Inventado ···0033 · Benito")) }.isSuccess
        }
        pantalla.onNode(hasText("Cuentas y bancos") and hasClickAction()).performClick()
        esperar(RESUMEN)
        // En la lista, Ana se queda con su nómina y Benito suma la cuenta de ahorro.
        assertEquals(1, cuantos("5.917,40\u00A0€"))
        assertEquals(1, cuantos("1.364,08\u00A0€"))
    }

    @Test
    fun elAliasSeCambiaEnLaPantallaDeLaCuenta() {
        montarCuentas(cuentaInicial = NOMINA)
        esperar("Alias y titular", enLista = true)
        esperar("Es el nombre que le da el banco. Con un alias la reconoceréis mejor.", enLista = true)
        // Se cambia tocando el nombre. (Su diálogo lleva un campo de texto, y en Robolectric un diálogo
        // con campo de texto no llega a reposar: lo que guarda ese diálogo se hace aquí con el repositorio.)
        pantalla.onNode(hasText("Nombre") and hasText("Cuenta nómina") and hasClickAction()).assertIsEnabled()

        runBlocking { app.bancos.repo.cambiarAlias(NOMINA, "  La de Ana ") }
        esperar("Es el alias que le pusisteis. En el banco: Cuenta nómina", enLista = true)
        pantalla.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Banco Inventado ···4821 · Ana"))
        assertTrue(cuantos("La de Ana") >= 1)
    }

    @Test
    fun conUnaCuentaDeTradeRepublicTambienSePagaHastaQueAlguienDiceQueEsSoloParaInvertir() {
        montarCuentas(cuentaInicial = BROKER)
        esperar("Para qué se usa", enLista = true)
        // Nadie ha elegido nada: de fábrica, también para pagar.
        esperar("Lo que sale sin concepto es un gasto, salvo las ejecuciones de los planes de inversión.", enLista = true)
        assertEquals(null, runBlocking { dao.cuenta(BROKER) }!!.investOnly)

        pantalla.onNode(hasText("Solo para invertir") and hasClickAction()).performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { runBlocking { dao.cuenta(BROKER) }!!.investOnly == true }
        esperar("Lo que sale sin concepto y no es un traspaso cuenta como inversión", subcadena = true, enLista = true)
        // Es un ajuste de la cuenta: lleva su sello y no toca lo que viene del banco.
        val fila = runBlocking { dao.cuenta(BROKER) }!!
        assertTrue(fila.ajustesEn > 0)
        assertEquals(126_408L, fila.balanceCents)

        pantalla.onNode(hasText("También para pagar") and hasClickAction()).performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { runBlocking { dao.cuenta(BROKER) }!!.investOnly == false }
    }

    @Test
    fun unaCuentaDeOtroBancoNoEsSoloParaInvertirSalvoQueSeDiga() {
        montarCuentas(cuentaInicial = AHORRO)
        esperar("Para qué se usa", enLista = true)
        esperar("Lo que sale sin concepto es un gasto, salvo las ejecuciones de los planes de inversión.", enLista = true)
        pantalla.onNode(hasText("Solo para invertir") and hasClickAction()).performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { runBlocking { dao.cuenta(AHORRO) }!!.investOnly == true }
    }

    @Test
    fun reconectarSaleCuandoElPermisoCaducaProntoYTraeElegidoQuienLaConecto() {
        app.secretos.guardarClaveBanco(Persona.P2, Entorno.APP_ID, Entorno.CLAVE_RSA)
        montarCuentas(cuentaInicial = BROKER)
        esperar("Reconectar")
        esperar("El permiso caduca en 6 días")
        esperar("Trade Republic · Benito")

        pantalla.onNode(hasText("Reconectar") and hasClickAction()).performClick()
        esperar("¿Quién conecta?")
        // Benito y Trade Republic ya van elegidos: solo queda ir al banco.
        pantalla.onNodeWithText("Ir al banco").assertIsEnabled()
    }

    @Test
    fun unaCuentaCaducadaOConErrorLoDiceArribaYOfreceReconectar() {
        runBlocking {
            dao.guardarCuenta(dao.cuenta(CASA)!!.copy(status = "caducada"))
            dao.guardarCuenta(dao.cuenta(NOMINA)!!.copy(status = "error"))
        }
        montarCuentas()
        esperar(RESUMEN)
        assertEquals(1, cuantos("Permiso caducado"))
        assertEquals(1, cuantos("La última lectura falló"))

        pantalla.onNode(hasText("Cuenta de casa") and hasClickAction()).performClick()
        esperar("El banco ya no deja leerla. Volved a conectarla para seguir viendo su saldo y sus movimientos.")
        esperar("Reconectar")
        esperar("Caducado o revocado: volved a conectarla.", enLista = true)
    }

    @Test
    fun unaCuentaSinLeerNiMovimientosLoDiceEnVezDePintarCeros() {
        runBlocking {
            dao.guardarCuenta(cuenta("nueva", "Banco Inventado", "Cuenta nueva", "9999", "p1", "p1", null, permisoDias = 180).copy(balanceDate = null, lastSync = null))
        }
        montarCuentas(cuentaInicial = "nueva")
        esperar("Cuenta nueva")

        esperar("Sin saldo todavía")
        assertEquals(2, cuantos("Aún sin leer"))
        esperar("Aún no hay movimientos guardados de esta cuenta.", enLista = true)
    }

    // ---- Desde Inicio ----

    @Test
    fun desdeInicioSeAbreUnaCuentaYSeVuelveAInicio() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Personalizar Inicio")

        pantalla.onNode(hasText("Cuenta de efectivo") and hasClickAction()).performScrollTo().performClick()
        // Se abre la pantalla de esa cuenta, sin pasar por la lista.
        esperar("Trade Republic · Benito")
        esperar("Reconectar")
        assertEquals(0, cuantos(RESUMEN))

        pantalla.onNode(hasText("Inicio") and hasClickAction()).performClick()
        esperar("Personalizar Inicio")
        // El menú del final lleva a la lista.
        pantalla.onNodeWithText("Cuentas y bancos").performScrollTo().performClick()
        esperar(RESUMEN)
    }

    @Test
    fun enInicioElAvisoSaleEnSuCuentaYNingunSaldoConLosImportesOcultos() {
        val cuentas = runBlocking { dao.leerCuentas() }
        var ocultos by mutableStateOf(false)
        pantalla.setContent { TemaConjunta { CompositionLocalProvider(LocalImportesOcultos provides ocultos) { PantallaPanel(app) } } }
        esperar("Cuenta de casa")
        assertEquals(1, cuantos("3.482,15\u00A0€"))
        // En la esquina de su ficha, en dos palabras: el resto está en su pantalla.
        assertEquals(1, cuantos("quedan 6 d"))
        assertEquals(1, cuantos("Conjunta · Banco Inventado"))

        pantalla.runOnIdle { ocultos = true }
        esperar("••••")
        assertEquals(0, cuentas.count { c -> cuantos(Dinero(c.balanceCents!!).formatear()) > 0 })
    }

    @Test
    fun conLosImportesOcultosTampocoSeVenEnLaListaNiEnLaPantallaDeLaCuenta() {
        pantalla.setContent {
            TemaConjunta {
                CompositionLocalProvider(LocalImportesOcultos provides true) { PantallaCuentasInterior(app, "Inicio", {}) }
            }
        }
        esperar(RESUMEN)
        esperar("••••")
        esperar("Cuenta de casa")
        assertEquals(0, cuantos("10.763,63\u00A0€"))
        assertEquals(0, cuantos("3.482,15\u00A0€"))
        assertEquals(0, cuantos("6.017,40\u00A0€"))

        pantalla.onNode(hasText("Cuenta de casa") and hasClickAction()).performClick()
        esperar("Saldo del ${Formato.fecha(hoy, hoy)}")
        esperar(NombreVisible.de("PANADERIA INVENTADA"), enLista = true)
        assertEquals(0, cuantos("3.482,15\u00A0€"))
        assertEquals(0, cuantos("-50,00\u00A0€"))
        // El gráfico enseñaría los importes en su eje: con los importes ocultos no se pinta.
        assertEquals(0, pantalla.onAllNodes(hasContentDescription("Saldo de Cuenta de casa", substring = true)).fetchSemanticsNodes().size)
        assertEquals(0, cuantos("Saldo más alto"))
    }

    // ---- Ayudas ----

    private fun montarCuentas(cuentaInicial: String? = null, alVolver: () -> Unit = {}) {
        pantalla.setContent { TemaConjunta { PantallaCuentasInterior(app, "Inicio", alVolver, cuentaInicial = cuentaInicial) } }
    }

    private fun cuantos(texto: String, subcadena: Boolean = false) =
        pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().size

    private fun arribaDe(texto: String): Float = pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().first().positionInRoot.y

    /**
     * Espera a que haya en pantalla un texto (o, con [falta], a que deje de haberlo): los datos llegan de Room y los
     * cálculos se hacen fuera del hilo principal. Con [enLista] va antes hasta él: lo que aún no se ha pintado de una
     * lista no existe.
     */
    private fun esperar(texto: String, subcadena: Boolean = false, enLista: Boolean = false, falta: Boolean = false) {
        if (enLista) {
            runCatching {
                pantalla.waitUntil(10_000) { runCatching { pantalla.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(texto, substring = subcadena)) }.isSuccess }
            }
        }
        pantalla.esperarTexto(texto, subcadena, falta)
    }

    private fun cuenta(
        id: String, banco: String, nombre: String, iban: String?, titular: String, por: String, saldo: Long?, permisoDias: Long,
    ) = CuentaE(
        id, banco, "ES", nombre, iban, "EUR", titular, por, null, saldo, hoy.toString(), ahora + permisoDias * DIA,
        "activa", ahora - 35 * MINUTO, "hash-$id", null, 1, "movil-a",
    )

    private var n = 0

    private fun mov(cuenta: String, fecha: LocalDate, centimos: Long, texto: String, categoria: String) =
        MovimientoE(cuenta, "m${n++}", fecha.toString(), centimos, texto, null, "banco", categoria, "auto", null, 1, "movil-a")

    private companion object {
        /** La frase que abre la lista. */
        const val RESUMEN = "En 4 cuentas"
        const val CASA = "casa"
        const val NOMINA = "nomina"
        const val AHORRO = "ahorro"
        const val BROKER = "broker"
        const val MINUTO = 60_000L
        const val DIA = 24 * 60 * MINUTO
    }
}
