package es.carteraconjunta.app.capturas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.destacados.CARGOS_A_LA_VISTA
import es.carteraconjunta.app.destacados.DestacadosDeVista
import es.carteraconjunta.app.destacados.InicioDeVista
import es.carteraconjunta.app.destacados.FormatoDestacados
import es.carteraconjunta.app.destacados.PantallaCalendario
import es.carteraconjunta.app.destacados.PantallaRecibos
import es.carteraconjunta.app.destacados.ProximosCargosDeVista
import es.carteraconjunta.app.destacados.destacados
import es.carteraconjunta.app.destacados.recibosOcultos
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.Destacado
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.SaldoPrevisto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Las capturas de las tarjetas «Destacado» y «Próximos cargos» de Inicio: en la app con los datos de [DatosCapturas],
 * con la cuenta de casa a punto de quedarse en negativo, y sueltas con un ejemplo de cada frase. Ver [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasDestacadosTest : CapturasBase() {

    @Test
    fun enInicio() {
        configurar()
        sembrar()
        escena {
            esperar("Próximos cargos")
            esperar("Destacado")
            foto("destacados-inicio", alta = true)
            arriba("Destacado")
            foto("destacados-inicio-destacado")
            arriba("Próximos cargos")
            foto("destacados-inicio-proximos")
        }
        escena {
            esperar("Próximos cargos")
            pulsar("Conjunta")
            // La conjunta no tiene cartera: Inicio no pinta nada de ella, ni un aviso.
            esperar("Patrimonio · Conjunta")
            foto("destacados-inicio-conjunta", alta = true)
            pulsar("Ana")
            esperar("Patrimonio · Ana")
            foto("destacados-inicio-ana", alta = true)
            pulsar("Luis")
            esperar("Patrimonio · Luis")
            arriba("Próximos cargos")
            foto("destacados-inicio-luis-proximos")
        }
    }

    @Test
    fun conLaCuentaDeCasaJusta() {
        configurar()
        sembrar()
        runBlocking {
            val hoy = AppConjunta.hoyMadridFecha()
            val ahora = System.currentTimeMillis()
            // La cuenta de casa, con lo justo: los recibos que faltan la dejan en negativo. Y el teléfono ha subido.
            val casa = app.db.bancos().cuenta(DatosCapturas.CASA)!!
            app.db.bancos().guardarCuenta(casa.copy(balanceCents = 11_240))
            app.db.bancos().guardarMovimientos(
                listOf(
                    MovimientoE(DatosCapturas.CASA, "cap-digi-caro", hoy.toString(), -4_500, "DIGI SPAIN TELECOM", null, "banco", "telefono", "auto", null, ahora, "movil-capturas"),
                ),
            )
        }
        val cargos = runBlocking { app.destacados.calcular().getValue(Vista.TOTAL).prevision.cargos.size }
        escena {
            esperar("Próximos cargos")
            arriba("Destacado")
            foto("destacados-cuenta-justa")
            arriba("Próximos cargos")
            foto("destacados-cuenta-justa-proximos")
            // Según el día del mes pueden quedar menos cargos de los que caben: entonces no hay nada que desplegar.
            if (cargos > CARGOS_A_LA_VISTA) {
                pulsar("y ${cargos - CARGOS_A_LA_VISTA} más")
                arriba("Próximos cargos")
                foto("destacados-cuenta-justa-proximos-entera")
            }
        }
    }

    @Test
    fun unaDeCadaFrase() {
        val frases = (ALERTAS_Y_AVISOS + BUENAS_Y_NEUTRAS).chunked(3)
        listOf(frases.take(3), frases.drop(3)).forEachIndexed { i, tarjetas ->
            escena(contenido = { Suelta { tarjetas.forEach { DestacadosDeVista(galeria(it)) {} } } }) {
                esperar("Destacado")
                foto("destacados-frases-${i + 1}", alta = true)
            }
        }
        escena(contenido = { Suelta { ProximosCargosDeVista(galeria(emptyList())) } }) {
            esperar("Próximos cargos")
            foto("destacados-proximos-suelta")
            pulsar("y 2 más")
            foto("destacados-proximos-suelta-entera")
        }
        escena(
            contenido = {
                CompositionLocalProvider(LocalImportesOcultos provides true) {
                    Suelta {
                        DestacadosDeVista(galeria(ALERTAS_Y_AVISOS.take(3))) {}
                        ProximosCargosDeVista(galeria(emptyList()))
                    }
                }
            },
        ) {
            esperar("Próximos cargos")
            foto("destacados-importes-ocultos", alta = true)
        }
    }

    /**
     * La pantalla de recibos con lo de [DatosCapturas] y un poco más: Spotify que sube a 11,99 €, el seguro del coche
     * y el del hogar de cada año (el del hogar toca este mes), una suscripción nueva, otra que dejó de llegar y Google
     * Storage, que alguien ha dicho que no es un recibo.
     */
    private fun conRecibos() {
        configurar()
        sembrar()
        runBlocking {
            val hoy = AppConjunta.hoyMadridFecha()
            val ahora = System.currentTimeMillis()
            fun mov(cuenta: String, id: String, fecha: LocalDate, centimos: Long, texto: String, categoria: String) =
                MovimientoE(cuenta, id, fecha.toString(), centimos, texto, null, "banco", categoria, "auto", null, ahora, "movil-capturas")
            val septiembre = hoy.minusMonths(1).withDayOfMonth(11)
            app.db.openHelper.writableDatabase.execSQL(
                // Desde septiembre: el día 11 o después también ha llegado el de este mes, que tiene que seguir subido.
                "UPDATE movements SET amount_cents = -1199 WHERE description = 'SPOTIFY' AND date >= ?",
                arrayOf<Any>(septiembre.toString()),
            )
            val diaHogar = minOf(hoy.dayOfMonth + 12, hoy.lengthOfMonth())
            val lista = mutableListOf(
                mov(DatosCapturas.NOMINA, "cap-mutua-24", YearMonth.from(hoy).minusMonths(12).let { m -> if (m.monthValue <= 3) m.withMonth(3).minusYears(1) else m.withMonth(3) }.atDay(17), -39_580, "MUTUA SEGURO COCHE", "seguros"),
                mov(DatosCapturas.CASA, "cap-hogar-24", hoy.withDayOfMonth(diaHogar).minusYears(2), -28_640, "LINEA DIRECTA SEGURO HOGAR", "seguros"),
                mov(DatosCapturas.CASA, "cap-hogar-25", hoy.withDayOfMonth(diaHogar).minusYears(1), -29_810, "LINEA DIRECTA SEGURO HOGAR", "seguros"),
            )
            (0L..2L).forEach { lista += mov(DatosCapturas.NOMINA, "cap-filmin-$it", hoy.minusDays(6).minusMonths(it), -799, "FILMIN", "suscripciones") }
            (4L..9L).forEach { lista += mov(DatosCapturas.CASA, "cap-hbo-$it", hoy.minusMonths(it).withDayOfMonth(14), -999, "HBO MAX", "suscripciones") }
            app.db.bancos().guardarMovimientos(lista)
            val google = app.destacados.calcular().getValue(Vista.TOTAL).prevision.recibos.first { it.nombre == "GOOGLE STORAGE" }
            app.recibosOcultos.ocultar(google)
        }
    }

    @Test
    fun recibos() {
        conRecibos()
        escena(contenido = { Fondo { PantallaRecibos(app, alVolver = {}) } }) {
            esperar("Recibos y suscripciones")
            esperar("Suscripciones")
            foto("recibos", alta = true)
            arriba("Parece que ya no se cobran")
            pulsar("Ver")
            foto("recibos-final")
        }
        escena(contenido = { Fondo { PantallaRecibos(app, alVolver = {}) } }) {
            esperar("Spotify")
            pulsar("Spotify")
            esperar("Sube de 10,99\u00A0€ a 11,99\u00A0€")
            foto("recibos-detalle-subida", alta = true)
        }
        escena(contenido = { Fondo { PantallaRecibos(app, alVolver = {}) } }) {
            esperar("Mutua Seguro Coche")
            pulsar("Mutua Seguro Coche")
            esperar("Cada año")
            foto("recibos-detalle-anual", alta = true)
        }
        escena(contenido = { Fondo { PantallaRecibos(app, alVolver = {}) } }) {
            esperar("Hbo Max")
            pulsar("Hbo Max")
            esperar("parece que ya no se cobra", subcadena = true)
            foto("recibos-detalle-cancelado")
        }
    }

    @Test
    fun recibosEnInicio() {
        conRecibos()
        val inicio = runBlocking { app.destacados.calcular().getValue(Vista.TOTAL) }
        val sube = Destacado.ReciboSube("SPOTIFY", Categoria.SUSCRIPCIONES, Dinero(1_099), Dinero(1_199), 1, LocalDate.of(2026, 9, 11))
        val anual = Destacado.ReciboSube("MUTUA SEGURO COCHE", Categoria.SEGUROS, Dinero(39_580), Dinero(41_260), 12, LocalDate.of(2026, 3, 17))
        escena(
            contenido = {
                Suelta {
                    DestacadosDeVista(inicio.copy(destacados = listOf(sube, anual, BUENAS_Y_NEUTRAS[3]))) {}
                    ProximosCargosDeVista(inicio, alVerRecibos = {})
                }
            },
        ) {
            esperar("Próximos cargos")
            if (inicio.prevision.cargos.size > CARGOS_A_LA_VISTA) pulsar("y ${inicio.prevision.cargos.size - CARGOS_A_LA_VISTA} más")
            foto("recibos-inicio", alta = true)
        }
    }

    /**
     * Pulsa la casilla del calendario de [fecha] (su descripción empieza por el día de la semana y la fecha). No usa
     * `performScrollTo`: repite hasta que el nodo se ve, pero el desplazamiento va animado y en las capturas el reloj
     * solo avanza a mano, así que con el día fuera de la pantalla no acababa nunca (y se quedaba sin memoria). Se
     * desplaza lo justo y se deja correr el reloj.
     */
    private fun pulsarDia(fecha: LocalDate) {
        val texto = FormatoDestacados.diaDeLaSemana(fecha) + ", " + fecha.dayOfMonth + " de " + FormatoDestacados.mes(YearMonth.from(fecha)).lowercase()
        val dia = pantalla.onAllNodes(hasContentDescription(texto, substring = true) and hasClickAction()).onFirst()
        val nodo = dia.fetchSemanticsNode()
        val contenedor = generateSequence(nodo.parent) { it.parent }.firstOrNull { it.config.contains(SemanticsActions.ScrollBy) }
        if (contenedor != null) {
            val arriba = nodo.positionInRoot.y - contenedor.positionInRoot.y
            val abajo = arriba + nodo.size.height - contenedor.size.height
            val distancia = when {
                abajo > 0 -> abajo + MARGEN_PX
                arriba < 0 -> arriba - MARGEN_PX
                else -> 0f
            }
            if (distancia != 0f) {
                pantalla.onNode(SemanticsMatcher("el contenedor que se desplaza") { it.id == contenedor.id })
                    .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distancia) }
                pantalla.mainClock.advanceTimeBy(DESPLAZAMIENTO_MS)
                pantalla.waitForIdle()
            }
        }
        dia.performClick()
    }

    /** El día 28 que viene: el de la nómina de Ana en [DatosCapturas]. */
    private fun diaDeNomina(hoy: LocalDate): LocalDate = hoy.withDayOfMonth(28).let { if (it.isBefore(hoy)) it.plusMonths(1) else it }

    @Test
    fun calendario() {
        configurar()
        sembrar()
        val hoy = AppConjunta.hoyMadridFecha()
        val nomina = diaDeNomina(hoy)
        escena(contenido = { Fondo { PantallaCalendario(app, alVolver = {}) } }) {
            esperar("Calendario")
            esperar("Saldo previsto")
            foto("calendario", alta = true)
            pulsarDia(nomina)
            esperar("Previsto")
            arriba("Previsto")
            foto("calendario-dia")
            arriba("Saldo previsto")
            foto("calendario-grafico")
            pulsar("Por cuenta")
            foto("calendario-grafico-por-cuenta")
        }
        escena(contenido = { Fondo { PantallaCalendario(app, alVolver = {}) } }) {
            esperar("Calendario")
            pulsar("Conjunta")
            esperar("La conjunta", subcadena = true)
            foto("calendario-conjunta", alta = true)
            pulsar("Mes siguiente")
            foto("calendario-conjunta-mes-siguiente")
        }
    }

    /**
     * Sin nómina en los 60 días, la cifra grande es el saldo del último de ellos: la etiqueta dice qué día es (antes decía
     * «Dentro de 60 días» y, si ese saldo era también lo más bajo, se leía como lo más bajo).
     */
    @Test
    fun calendarioSinNomina() {
        configurar()
        sembrar()
        app.db.openHelper.writableDatabase.execSQL("UPDATE movements SET borrado = 1 WHERE category = 'nomina'")
        escena(contenido = { Fondo { PantallaCalendario(app, alVolver = {}) } }) {
            esperar("Calendario")
            esperar("Saldo previsto")
            foto("calendario-sin-nomina")
        }
    }

    @Test
    fun calendarioConLaCuentaDeCasaJusta() {
        configurar()
        sembrar()
        runBlocking {
            val casa = app.db.bancos().cuenta(DatosCapturas.CASA)!!
            app.db.bancos().guardarCuenta(casa.copy(balanceCents = 8_240))
        }
        escena(contenido = { Fondo { PantallaCalendario(app, alVolver = {}) } }) {
            esperar("Calendario")
            pulsar("Conjunta")
            esperar("La conjunta", subcadena = true)
            foto("calendario-justa", alta = true)
        }
        // En Inicio, «Próximos cargos» solo sale si al mes le queda algo que contar en la vista: a final de mes la conjunta
        // puede no tener ya ningún recibo (los suyos llegan a primeros), y entonces la foto se hace en la vista total.
        val inicio = runBlocking { app.destacados.calcular() }
        val vista = listOf(Vista.CONJUNTA, Vista.TOTAL).firstOrNull { inicio.getValue(it).prevision.hayQueContar } ?: return
        escena {
            esperar("Patrimonio · Total")
            if (vista == Vista.CONJUNTA) {
                pulsar("Conjunta")
                esperar("Patrimonio · Conjunta")
            }
            arriba("Próximos cargos")
            foto("calendario-inicio-justa")
        }
    }

    @Test
    fun calendarioDesdeInicio() {
        configurar()
        sembrar()
        escena {
            esperar("Próximos cargos")
            arriba("Próximos cargos")
            foto("calendario-inicio-proximos", alta = true)
            pulsar("Ver los próximos 60 días")
            esperar("Calendario")
            foto("calendario-desde-inicio")
        }
    }

    @Test
    fun calendarioVacio() {
        configurar()
        escena(contenido = { Fondo { PantallaCalendario(app, alVolver = {}) } }) {
            esperar("Aún no hay nada previsto")
            foto("calendario-vacio")
        }
    }

    @Composable
    private fun Fondo(contenido: @Composable () -> Unit) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { contenido() }
    }

    @Composable
    private fun Suelta(contenido: @Composable () -> Unit) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l, vertical = Espacio.xl),
                verticalArrangement = Arrangement.spacedBy(Espacio.l),
            ) { contenido() }
        }
    }

    private companion object {
        /** Lo que queda por encima del día pulsado al desplazar, y lo que se deja correr el reloj para que acabe. */
        const val MARGEN_PX = 24f
        const val DESPLAZAMIENTO_MS = 1_000L

        val OCTUBRE: YearMonth = YearMonth.of(2026, 10)
        val HOY: LocalDate = LocalDate.of(2026, 10, 7)

        fun cuenta(id: String, nombre: String, titular: Titular, saldo: Long) = Cuenta(
            id, "Ibercaja", "ES", nombre, null, "EUR", titular, Persona.P1, null, Dinero(saldo), HOY, null, EstadoCuenta.ACTIVA, null, "hash-$id",
        )

        val CASA = cuenta("casa", "Cuenta de casa", Titular.CONJUNTA, 16_840)
        val NOMINA = cuenta("nomina", "Cuenta nómina", Titular.P1, 591_740)

        fun cargo(dia: Int, nombre: String, centimos: Long, categoria: Categoria, variable: Boolean = false, cadaMeses: Int = 1, cuenta: Cuenta = CASA) =
            Previsto(
                ClasePrevisto.CARGO, cuenta.id, nombre, nombre.lowercase(), categoria, OCTUBRE.atDay(dia), Dinero(centimos), entra = false,
                variable = variable, cadaMeses = cadaMeses, atrasado = OCTUBRE.atDay(dia).isBefore(HOY),
            )

        val CARGOS = listOf(
            cargo(5, "DIGI SPAIN TELECOM", 3_600, Categoria.TELEFONO),
            cargo(9, "ENDESA ENERGIA RECIBO LUZ", 7_410, Categoria.HOGAR, variable = true),
            cargo(11, "SPOTIFY", 1_099, Categoria.SUSCRIPCIONES, cuenta = NOMINA),
            cargo(15, "NATURGY GAS RECIBO", 5_230, Categoria.HOGAR, variable = true),
            cargo(19, "RECIBO AGUA Y BASURAS", 4_710, Categoria.HOGAR, cadaMeses = 3),
            cargo(21, "DISNEY PLUS", 899, Categoria.SUSCRIPCIONES),
        )

        val NOMINA_QUE_FALTA = Previsto(
            ClasePrevisto.INGRESO, NOMINA.id, "NOMINA TALLERES DEL EBRO SL", "nomina talleres", Categoria.NOMINA, OCTUBRE.atDay(28),
            Dinero(224_000), entra = true, variable = false, cadaMeses = 1, atrasado = false,
        )

        val ALERTAS_Y_AVISOS = listOf(
            Destacado.SaldoNegativo("casa", OCTUBRE.atDay(15), Dinero(-5_009), Dinero(16_840)),
            Destacado.PresupuestoSuperado(Categoria.RESTAURANTES, Dinero(17_240), Dinero(16_000)),
            Destacado.ReciboMasCaro("ENDESA ENERGIA RECIBO LUZ", Categoria.HOGAR, Dinero(9_812), Dinero(7_240)),
            Destacado.PresupuestoEnRiesgo(null, Dinero(121_400), Dinero(260_000), Dinero(284_650)),
            Destacado.IngresoRetrasado("TRANSFERENCIA DE LUIS GASTOS DE CASA", "casa", Dinero(80_000), false, OCTUBRE.atDay(1)),
            Destacado.RitmoDeGasto(Dinero(115_001), Dinero(97_520), 6),
            // Lo que vio el dueño: el gasto total y su categoría, dichos una sola vez.
            Destacado.RitmoDeGasto(Dinero(45_104), Dinero(17_579), 4, Categoria.OTROS_GASTOS),
            Destacado.CategoriaDesviada(Categoria.COMPRAS, Dinero(31_250), Dinero(17_230)),
            Destacado.CierreDelMesAnterior(YearMonth.of(2026, 9), Dinero(304_000), Dinero(316_040), BigDecimal("-4.0")),
        )

        val BUENAS_Y_NEUTRAS = listOf(
            Destacado.CierreDelMesAnterior(YearMonth.of(2026, 9), Dinero(304_000), Dinero(260_790), BigDecimal("14.2")),
            Destacado.RitmoDeGasto(Dinero(81_200), Dinero(97_520), 6),
            Destacado.CategoriaDesviada(Categoria.SUPERMERCADO, Dinero(9_410), Dinero(15_870)),
            Destacado.RecurrenteNuevo("DISNEY PLUS", Categoria.SUSCRIPCIONES, Dinero(899)),
            Destacado.GastoGrande("COMPRA TARJ. 4821 IKEA ZARAGOZA", Categoria.COMPRAS, Dinero(42_900), OCTUBRE.atDay(2)),
            Destacado.Invertido(Dinero(20_000), Dinero(25_000)),
        )

        /** Una vista inventada con [destacados] y los cargos de arriba: la cuenta de casa se queda en negativo el día 15. */
        fun galeria(destacados: List<Destacado>) = InicioDeVista(
            vista = Vista.TOTAL,
            prevision = PrevisionDelMes(
                vista = Vista.TOTAL,
                mes = OCTUBRE,
                hoy = HOY,
                cargos = CARGOS,
                ingresos = listOf(NOMINA_QUE_FALTA),
                otros = emptyList(),
                saldos = listOf(
                    SaldoPrevisto("casa", Dinero(16_840), Dinero(-5_009), Dinero(-5_009), OCTUBRE.atDay(21), OCTUBRE.atDay(15)),
                    SaldoPrevisto("nomina", Dinero(591_740), Dinero(814_641), Dinero(590_641), OCTUBRE.atDay(11), null),
                ),
                series = emptyList(),
                llegados = emptyList(),
            ),
            destacados = destacados,
            cuentas = listOf(CASA, NOMINA).associateBy { it.id },
        )
    }
}
