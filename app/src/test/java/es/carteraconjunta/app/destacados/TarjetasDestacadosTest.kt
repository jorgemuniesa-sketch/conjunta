package es.carteraconjunta.app.destacados

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.movimientos.DestinoMovimientos
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.Destacado
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.analisis.SaldoPrevisto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/** Las tarjetas «Destacado» y «Próximos cargos» de Inicio. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class TarjetasDestacadosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    private val octubre = YearMonth.of(2026, 10)
    private val hoy = LocalDate.of(2026, 10, 7)
    private val casa = cuenta("casa", "Cuenta de casa inventada", Titular.CONJUNTA, 16_840)
    private val nomina = cuenta("nomina", "Cuenta inventada de Ana", Titular.P1, 591_740)

    private fun cuenta(id: String, nombre: String, titular: Titular, saldo: Long) = Cuenta(
        id, "Banco Inventado", "ES", nombre, null, "EUR", titular, Persona.P1, null, Dinero(saldo), hoy, null, EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    private fun cargo(dia: Int, nombre: String, centimos: Long, variable: Boolean = false, cadaMeses: Int = 1, cuenta: Cuenta = casa) = Previsto(
        ClasePrevisto.CARGO, cuenta.id, nombre, nombre.lowercase(), Categoria.HOGAR, octubre.atDay(dia), Dinero(centimos), entra = false,
        variable = variable, cadaMeses = cadaMeses, atrasado = octubre.atDay(dia).isBefore(hoy),
    )

    private val cargos = listOf(
        cargo(5, "TELEFONO INVENTADO", 3_600),
        cargo(9, "ELECTRICA INVENTADA RECIBO LUZ", 7_410, variable = true),
        cargo(11, "MUSICA INVENTADA", 1_099, cuenta = nomina),
        cargo(15, "GAS INVENTADO RECIBO", 5_230, variable = true),
        cargo(19, "RECIBO AGUA INVENTADA", 4_710, cadaMeses = 3),
        cargo(21, "CANAL INVENTADO PLUS", 899),
    )

    private val nominaQueFalta = Previsto(
        ClasePrevisto.INGRESO, nomina.id, "NOMINA EMPRESA INVENTADA SL", "nomina empresa", Categoria.NOMINA, octubre.atDay(28),
        Dinero(224_000), entra = true, variable = false, cadaMeses = 1, atrasado = false,
    )

    private fun vista(
        destacados: List<Destacado> = emptyList(),
        cargos: List<Previsto> = this.cargos,
        ingresos: List<Previsto> = listOf(nominaQueFalta),
        saldos: List<SaldoPrevisto> = listOf(
            SaldoPrevisto("casa", Dinero(16_840), Dinero(-5_009), Dinero(-5_009), octubre.atDay(21), octubre.atDay(15)),
            SaldoPrevisto("nomina", Dinero(591_740), Dinero(814_641), Dinero(590_641), octubre.atDay(11), null),
        ),
    ) = InicioDeVista(
        vista = Vista.TOTAL,
        prevision = PrevisionDelMes(Vista.TOTAL, octubre, hoy, cargos, ingresos, emptyList(), saldos, emptyList(), emptyList()),
        destacados = destacados,
        cuentas = listOf(casa, nomina).associateBy { it.id },
    )

    private val holgada = SaldoPrevisto("casa", Dinero(16_840), Dinero(16_840), Dinero(16_840), hoy, null)

    private val cuatro = listOf(
        Destacado.SaldoNegativo("casa", octubre.atDay(15), Dinero(-5_009), Dinero(16_840)),
        Destacado.PresupuestoSuperado(Categoria.RESTAURANTES, Dinero(17_240), Dinero(16_000)),
        Destacado.ReciboMasCaro("ELECTRICA INVENTADA RECIBO LUZ", Categoria.HOGAR, Dinero(9_812), Dinero(7_240)),
        Destacado.Invertido(Dinero(20_000), Dinero(25_000)),
    )

    /** Los importes de las frases llevan un espacio que no se parte entre la cifra y el euro. */
    private fun frase(texto: String) = texto.replace(" €", " €").replace(" %", " %")

    @Test
    fun laTarjetaDeDestacadosEnsenaTresFrasesConSusCifrasYCadaUnaLlevaASusMovimientos() {
        val abiertos = mutableListOf<DestinoMovimientos>()
        pantalla.setContent { TemaConjunta { DestacadosDeVista(vista(cuatro)) { abiertos += it } } }

        hay("Cuenta de casa inventada se quedaría en negativo")
        hay(frase("El día 15, con lo previsto: hasta -50,09\u00A0€"))
        hay("Presupuesto de Restaurantes superado")
        hay(frase("172,40\u00A0€ gastados de 160,00\u00A0€"))
        hay(frase("Electrica Inventada Recibo Luz ha llegado un 36\u00A0% más caro"))
        hay(frase("98,12\u00A0€ frente a 72,40\u00A0€ de costumbre"))
        // El cuarto no cabe: la tarjeta enseña como mucho tres.
        noHay(frase("200,00\u00A0€ invertidos este mes"))

        // El presupuesto de restaurantes lleva a sus movimientos del mes; el saldo en negativo no tiene movimientos
        // que enseñar y no se toca, ni tampoco el título.
        pantalla.onNodeWithText("Presupuesto de Restaurantes superado", useUnmergedTree = true).performClick()
        assertEquals(listOf<DestinoMovimientos>(DestinoMovimientos.DeCategoria(Categoria.RESTAURANTES, octubre)), abiertos)
        pantalla.onNodeWithText("Cuenta de casa inventada se quedaría en negativo", useUnmergedTree = true).performClick()
        pantalla.onNodeWithText("Destacado").performClick()
        assertEquals(1, abiertos.size)
        assertEquals(0, pantalla.onAllNodes(hasText("Cuenta de casa inventada se quedaría en negativo", substring = true) and hasClickAction()).fetchSemanticsNodes().size)
    }

    @Test
    fun cadaDestacadoLlevaASusMovimientos() {
        val gastos = DestinoMovimientos.Cifra(CifraDelMes.GASTOS, octubre)
        assertEquals(gastos, destinoDe(Destacado.RitmoDeGasto(Dinero(45_104), Dinero(17_579), 4, Destacado.CategoriaDesviada(Categoria.OTROS_GASTOS, Dinero(45_104), Dinero(17_579))), octubre))
        assertEquals(gastos, destinoDe(Destacado.PresupuestoSuperado(null, Dinero(3), Dinero(2)), octubre))
        assertEquals(
            DestinoMovimientos.DeCategoria(Categoria.COMPRAS, octubre),
            destinoDe(Destacado.CategoriaDesviada(Categoria.COMPRAS, Dinero(31_250), Dinero(17_230)), octubre),
        )
        assertEquals(
            DestinoMovimientos.DeCategoria(Categoria.OTROS_GASTOS, octubre),
            destinoDe(Destacado.GastoGrande("SOFA INVENTADO", null, Dinero(60_000), octubre.atDay(7)), octubre),
        )
        assertEquals(DestinoMovimientos.Cifra(CifraDelMes.INVERTIDO, octubre), destinoDe(Destacado.Invertido(Dinero(1), Dinero.CERO), octubre))
        // El cierre del mes anterior lleva a cómo salió el ahorro de ese mes.
        assertEquals(
            DestinoMovimientos.Cifra(CifraDelMes.AHORRO, YearMonth.of(2026, 9)),
            destinoDe(Destacado.CierreDelMesAnterior(YearMonth.of(2026, 9), Dinero(3), Dinero(2), null), octubre),
        )
        assertEquals(null, destinoDe(Destacado.SaldoNegativo("casa", hoy, Dinero(-1), Dinero(-1)), octubre))
        assertEquals(null, destinoDe(Destacado.IngresoRetrasado("NOMINA", "nomina", Dinero(1), false, hoy), octubre))
    }

    @Test
    fun cadaTipoDeDestacadoTieneSuFrase() {
        val frases = listOf(
            Destacado.SaldoNegativo("casa", hoy, Dinero(-2_500), Dinero(-2_500)) to
                ("Cuenta de casa inventada está en negativo" to "Saldo de hoy: -25,00\u00A0€"),
            Destacado.SaldoNegativo("casa", hoy, Dinero(-6_100), Dinero(-2_500)) to
                ("Cuenta de casa inventada está en negativo" to "Saldo de hoy: -25,00\u00A0€. Con lo previsto, hasta -61,00\u00A0€"),
            Destacado.PresupuestoSuperado(null, Dinero(270_000), Dinero(260_000)) to
                ("Presupuesto del mes superado" to "2.700,00\u00A0€ gastados de 2.600,00\u00A0€"),
            Destacado.PresupuestoEnRiesgo(Categoria.SUPERMERCADO, Dinero(20_000), Dinero(48_000), Dinero(55_478)) to
                ("El presupuesto de Supermercado se va a superar" to "Previsión a fin de mes: 554,78\u00A0€ de 480,00\u00A0€"),
            Destacado.PresupuestoEnRiesgo(null, Dinero(115_001), Dinero(260_000), Dinero(284_650)) to
                ("El presupuesto del mes se va a superar" to "Previsión a fin de mes: 2.846,50\u00A0€ de 2.600,00\u00A0€"),
            Destacado.IngresoRetrasado("NOMINA EMPRESA INVENTADA SL", "nomina", Dinero(224_000), false, octubre.atDay(1)) to
                ("Nomina Empresa Inventada aún no ha llegado" to "Se esperaba el día 1: 2.240,00\u00A0€"),
            Destacado.RitmoDeGasto(Dinero(115_001), Dinero(97_520), 6) to
                ("Este mes se gasta un 18\u00A0% más de lo habitual" to "1.150,01\u00A0€ hasta hoy, con recibos; suelen ser 975,20\u00A0€"),
            Destacado.RitmoDeGasto(Dinero(81_200), Dinero(97_520), 6) to
                ("Este mes se gasta un 17\u00A0% menos de lo habitual" to "812,00\u00A0€ hasta hoy, con recibos; suelen ser 975,20\u00A0€"),
            // Lo que vio el dueño, dicho una sola vez y con la categoría dentro.
            Destacado.RitmoDeGasto(Dinero(45_104), Dinero(17_579), 4, Destacado.CategoriaDesviada(Categoria.OTROS_GASTOS, Dinero(45_104), Dinero(17_579))) to
                (
                    "Este mes se gasta un 157\u00A0% más de lo habitual" to
                        "451,04\u00A0€ hasta hoy, con recibos; suelen ser 175,79\u00A0€. Sobre todo en Otros gastos"
                    ),
            Destacado.CategoriaDesviada(Categoria.COMPRAS, Dinero(31_250), Dinero(17_230)) to
                ("Compras: 140,20\u00A0€ más de lo habitual" to "312,50\u00A0€ hasta hoy; suelen ser 172,30\u00A0€"),
            Destacado.CategoriaDesviada(Categoria.SUPERMERCADO, Dinero(9_410), Dinero(15_870)) to
                ("Supermercado: 64,60\u00A0€ menos de lo habitual" to "94,10\u00A0€ hasta hoy; suelen ser 158,70\u00A0€"),
            Destacado.RecurrenteNuevo("CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES, Dinero(899)) to
                ("Nuevo cargo de cada mes: Canal Inventado Plus" to "8,99\u00A0€ al mes, 107,88\u00A0€ al año"),
            Destacado.CierreDelMesAnterior(YearMonth.of(2026, 9), Dinero(304_000), Dinero(260_790), java.math.BigDecimal("14.2")) to
                ("Septiembre cerró con 432,10\u00A0€ de ahorro" to "El 14\u00A0% de los ingresos"),
            Destacado.CierreDelMesAnterior(YearMonth.of(2026, 9), Dinero(304_000), Dinero(316_040), java.math.BigDecimal("-4.0")) to
                ("Septiembre cerró con 120,40\u00A0€ más de gastos que de ingresos" to "3.040,00\u00A0€ de ingresos y 3.160,40\u00A0€ de gastos"),
            Destacado.CierreDelMesAnterior(YearMonth.of(2026, 9), Dinero.CERO, Dinero(8_000), null) to
                ("Septiembre cerró con 80,00\u00A0€ más de gastos que de ingresos" to "0,00\u00A0€ de ingresos y 80,00\u00A0€ de gastos"),
            Destacado.GastoGrande("COMPRA TARJ. 1111 MUEBLES INVENTADOS", Categoria.COMPRAS, Dinero(42_900), octubre.atDay(2)) to
                ("Gasto grande: Muebles Inventados" to "429,00\u00A0€ el día 2"),
            Destacado.Invertido(Dinero(20_000), Dinero(25_000)) to
                ("200,00\u00A0€ invertidos este mes" to "El mes pasado, 250,00\u00A0€"),
        )
        var elegido by mutableStateOf(frases.first().first)
        var textos by mutableStateOf<TextoDestacado?>(null)
        pantalla.setContent { TemaConjunta { textos = textoDe(elegido, mapOf("casa" to casa, "nomina" to nomina)) } }
        frases.forEach { (destacado, esperado) ->
            elegido = destacado
            pantalla.waitForIdle()
            assertEquals(TextoDestacado(frase(esperado.first), frase(esperado.second)), textos)
        }
        // Sin nada invertido el mes pasado, lo invertido va sin segunda línea.
        elegido = Destacado.Invertido(Dinero(20_000), Dinero.CERO)
        pantalla.waitForIdle()
        assertEquals(TextoDestacado(frase("200,00\u00A0€ invertidos este mes"), null), textos)
    }

    @Test
    fun sinNadaQueDestacarNiNadaPrevistoLasTarjetasNoPintanNada() {
        pantalla.setContent {
            TemaConjunta {
                Column {
                    DestacadosDeVista(vista(emptyList()))
                    ProximosCargosDeVista(vista(cargos = emptyList(), ingresos = emptyList(), saldos = listOf(holgada)))
                }
            }
        }
        pantalla.waitForIdle()
        noHay("Destacado")
        noHay("Próximos cargos")
    }

    @Test
    fun unaCuentaYaEnNegativoSeDiceAunqueNoQuedeNadaPorLlegar() {
        val roja = SaldoPrevisto("casa", Dinero(-2_500), Dinero(-2_500), Dinero(-2_500), hoy, hoy)
        pantalla.setContent { TemaConjunta { ProximosCargosDeVista(vista(cargos = emptyList(), ingresos = emptyList(), saldos = listOf(roja))) } }
        hay("No quedan cargos este mes")
        hay(frase("Cuenta de casa inventada está en negativo: -25,00\u00A0€"))
        hay("-25,00\u00A0€")
    }

    @Test
    fun conLosImportesOcultosNoSeVeNingunaCifra() {
        pantalla.setContent {
            TemaConjunta {
                CompositionLocalProvider(LocalImportesOcultos provides true) {
                    Column {
                        DestacadosDeVista(vista(cuatro))
                        ProximosCargosDeVista(vista())
                    }
                }
            }
        }
        hay("•••• gastados de ••••")
        hay("El día 15, con lo previsto: hasta ••••")
        hay("Cuenta de casa inventada se quedaría en negativo el día 15: hasta ••••")
        hay("Hoy, ••••")
        assertEquals(0, pantalla.onAllNodesWithText("€", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun losProximosCargosEnsenanLosCuatroPrimerosYElRestoAlPedirlo() {
        pantalla.setContent { TemaConjunta { ProximosCargosDeVista(vista()) } }

        hay("Próximos cargos")
        hay("Hasta el 31\u00A0oct")
        hay("Quedan 6 cargos")
        // 36,00 + 74,10 + 10,99 + 52,30 + 47,10 + 8,99, con dos importes aproximados.
        hay("≈\u00A0-229,48\u00A0€")
        hay("Telefono Inventado")
        hay("Cuenta de casa inventada · con retraso")
        hay("Electrica Inventada Recibo Luz")
        hay("≈\u00A0-74,10\u00A0€")
        hay("Musica Inventada")
        hay("Cuenta inventada de Ana")
        hay("Gas Inventado Recibo")
        noHay("Agua Inventada")
        noHay("Canal Inventado Plus")

        pantalla.onNodeWithText("y 2 más").performClick()
        hay("Agua Inventada")
        pantalla.esperarTexto("Cuenta de casa inventada · cada 3 meses", subcadena = true)
        hay("Canal Inventado Plus")
        pantalla.onNodeWithText("Ver menos").performClick()
        noHay("Canal Inventado Plus")
    }

    @Test
    fun losProximosCargosCierranConLosIngresosElSaldoPrevistoYElAvisoDelNegativo() {
        pantalla.setContent { TemaConjunta { ProximosCargosDeVista(vista()) } }

        hay("Ingresos por llegar")
        hay("Nomina Empresa Inventada, el día 28")
        hay("+2.240,00\u00A0€")
        hay("Saldo previsto a fin de mes")
        // -50,09 € en la cuenta de casa y 8.146,41 € en la de Ana.
        hay("≈\u00A08.096,32\u00A0€")
        hay("Hoy, 6.085,80\u00A0€")
        hay(frase("Cuenta de casa inventada se quedaría en negativo el día 15: hasta -50,09\u00A0€"))
    }

    @Test
    fun unSoloCargoNoSeSumaYSinCargosSeDiceQueNoQuedan() {
        var datos by mutableStateOf(vista(cargos = cargos.take(1)))
        pantalla.setContent { TemaConjunta { ProximosCargosDeVista(datos) } }
        hay("Telefono Inventado")
        noHay("Queda 1 cargo")
        noHay("y 2 más")

        datos = vista(cargos = emptyList())
        hay("No quedan cargos este mes")
        hay("Ingresos por llegar")
    }

    /** Un alquiler del día 3 y una nómina del 5, de los que ya hay cuatro meses, vistos el [hoy] de diciembre. */
    private fun finDeAno(hoy: LocalDate, conAlgoEsteMes: Boolean): InicioDeVista {
        fun mov(fecha: String, centimos: Long, texto: String, categoria: Categoria) = Movimiento(
            "casa", "$texto-$fecha", LocalDate.parse(fecha), Dinero(centimos), texto, null, OrigenMovimiento.BANCO, categoria, null, null,
        )
        val meses = listOf("2026-09", "2026-10", "2026-11", "2026-12")
        val movimientos = meses.flatMap { m ->
            listOf(mov("$m-03", -70_000, "ALQUILER INVENTADO", Categoria.VIVIENDA), mov("$m-05", 224_000, "NOMINA EMPRESA INVENTADA SL", Categoria.NOMINA))
        } + if (conAlgoEsteMes) meses.dropLast(1).map { mov("$it-30", -1_099, "MUSICA INVENTADA", Categoria.SUSCRIPCIONES) } else emptyList()
        val (prevision, calendario) = ProximosCargos.conCalendario(movimientos, listOf(casa.copy(fechaSaldo = hoy)), Vista.TOTAL, hoy)
        return InicioDeVista(Vista.TOTAL, prevision, emptyList(), mapOf("casa" to casa), calendario)
    }

    @Test
    fun aFinalDeMesSeVeLoDePrimerosDelQueViene() {
        var datos by mutableStateOf(finDeAno(LocalDate.of(2026, 12, 30), conAlgoEsteMes = true))
        pantalla.setContent { TemaConjunta { ProximosCargosDeVista(datos) } }
        hay("Hasta el 31\u00A0dic")
        hay("Musica Inventada")
        hay("A primeros de enero")
        hay("Hasta el 10\u00A0ene")
        hay("Alquiler Inventado")
        hay("-700,00\u00A0€")
        hay("Nomina Empresa Inventada")
        hay("+2.240,00\u00A0€")

        // Si de este mes ya no queda nada, lo próximo es eso, y lleva el título de la tarjeta.
        datos = finDeAno(LocalDate.of(2026, 12, 30), conAlgoEsteMes = false)
        noHay("A primeros de enero")
        hay("Próximos cargos")
        hay("Alquiler Inventado")
        noHay("No quedan cargos este mes")

        // A mitad de mes aún no toca.
        datos = finDeAno(LocalDate.of(2026, 12, 15), conAlgoEsteMes = false)
        noHay("Alquiler Inventado")
        noHay("Próximos cargos")
    }

    @Test
    fun lasTarjetasDeInicioPintanLoDeLaAppYNadaEnUnaVistaSinCuentas() {
        // Una cuenta conjunta en negativo y un recibo de cada mes que toca hoy.
        val dia = AppConjunta.hoyMadridFecha()
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, -2500, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
        (1L..4L).forEach { i ->
            sql.execSQL(
                "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                    "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', ?, ?, -3600, " +
                    "'TELEFONO INVENTADO', NULL, 'banco', 'telefono', 'auto', NULL, 1, 'movil-a', 0)",
                arrayOf<Any>("t$i", dia.minusMonths(i).toString()),
            )
        }
        var vista by mutableStateOf(Vista.TOTAL)
        pantalla.setContent {
            TemaConjunta {
                Column {
                    TarjetaDestacados(app, vista)
                    TarjetaProximosCargos(app, vista)
                }
            }
        }
        hay("Telefono Inventado")
        hay(frase("Cuenta inventada está en negativo: -25,00\u00A0€"))
        // Lo dice el pie de «Próximos cargos», que está a la vista: «Destacado» no lo repite.
        noHay("Cuenta inventada está en negativo")

        vista = Vista.P1
        noHay("Destacado")
        noHay("Próximos cargos")
        vista = Vista.CONJUNTA
        hay("Telefono Inventado")
    }

    /** Espera a que haya en pantalla un texto: los datos llegan de Room y se calculan fuera del hilo de la pantalla. */
    private fun hay(texto: String) = pantalla.esperarTexto(texto)

    private fun noHay(texto: String) = pantalla.esperarTexto(texto, falta = true)

    /** A primeros de enero, una nómina que se esperaba el 30 de diciembre se dice con su mes: «el día 30» sería el de enero. */
    @Test
    fun unIngresoQueSeEsperabaElMesPasadoSeDiceConSuFecha() {
        val nominaDeDiciembre = Destacado.IngresoRetrasado("NOMINA EMPRESA INVENTADA SL", "nomina", Dinero(224_000), false, LocalDate.of(2026, 12, 30))
        var enero by mutableStateOf<TextoDestacado?>(null)
        var diciembre by mutableStateOf<TextoDestacado?>(null)
        pantalla.setContent {
            TemaConjunta {
                enero = textoDe(nominaDeDiciembre, mapOf("nomina" to nomina), mes = YearMonth.of(2027, 1))
                diciembre = textoDe(nominaDeDiciembre, mapOf("nomina" to nomina), mes = YearMonth.of(2026, 12))
            }
        }
        pantalla.waitForIdle()
        assertEquals("Se esperaba el 30\u00A0dic 2026: 2.240,00\u00A0€", enero?.detalle)
        // En su mes, como hasta ahora.
        assertEquals("Se esperaba el día 30: 2.240,00\u00A0€", diciembre?.detalle)
    }
}
