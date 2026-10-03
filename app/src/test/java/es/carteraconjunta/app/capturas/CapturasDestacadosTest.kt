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
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.destacados.CARGOS_A_LA_VISTA
import es.carteraconjunta.app.destacados.DestacadosDeVista
import es.carteraconjunta.app.destacados.InicioDeVista
import es.carteraconjunta.app.destacados.ProximosCargosDeVista
import es.carteraconjunta.app.destacados.destacados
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
            esperar("La cuenta conjunta no tiene ETF.")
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
            pulsar("y ${cargos - CARGOS_A_LA_VISTA} más")
            arriba("Próximos cargos")
            foto("destacados-cuenta-justa-proximos-entera")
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
