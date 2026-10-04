package es.carteraconjunta.app.capturas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.PrecioE
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlin.random.Random

/**
 * Las capturas de «Cómo va la bolsa»: la tarjeta de la pestaña Cartera en varios periodos y la de Inicio. Los datos
 * inventados de [DatosCapturas] llegan ocho meses atrás; aquí se les añaden cierres más antiguos, también inventados,
 * para que se puedan contar el año y los doce meses. Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasMercadoTest : CapturasBase() {

    /**
     * Cierres de los catorce meses de antes de hoy, siguiendo hacia atrás desde el primero que hay. Con [partidaAntigua]
     * las participaciones de partida pasan a ser de entonces, como en una pareja que lleva más de un año con la app;
     * sin ella la cartera empieza a mitad del año y de los doce meses, y la tarjeta lo tiene que decir.
     */
    private fun masHistoria(partidaAntigua: Boolean, hoy: LocalDate = AppConjunta.hoyMadridFecha()) = runBlocking {
        val ahora = System.currentTimeMillis()
        val principio = hoy.minusDays(DIAS_DE_HISTORIA)
        val nuevos = app.db.cartera().leerPrecios().groupBy { it.isin }.flatMap { (isin, suyos) ->
            val primero = suyos.minBy { it.date }
            val azar = Random(isin.hashCode() + 7)
            var precio = BigDecimal(primero.price)
            generateSequence(LocalDate.parse(primero.date).minusDays(1)) { it.minusDays(1) }
                .takeWhile { !it.isBefore(principio) }
                .filter { it.dayOfWeek.value <= 5 }
                .map { dia ->
                    // Hacia atrás: el cierre de un día es el del siguiente entre uno más lo que subió.
                    precio = precio.multiply(DIEZ_MIL).divide(BigDecimal(10_000 + azar.nextInt(-80, 95)), 4, RoundingMode.HALF_UP)
                    PrecioE(isin, dia.toString(), precio.toPlainString(), "eodhd", ahora, ORIGEN)
                }
                .toList()
        }
        app.db.cartera().guardarPrecios(nuevos)
        if (partidaAntigua) {
            app.db.cartera().participaciones().forEach { app.db.participaciones().guardar(it.copy(asOf = principio.toString())) }
        }
    }

    /** Las últimas semanas, cuesta abajo: los mismos días con cierres que van perdiendo un poco cada uno. */
    private fun bolsaEnRojo() = runBlocking {
        val cambiados = app.db.cartera().leerPrecios().groupBy { it.isin }.flatMap { (isin, suyos) ->
            val porDia = suyos.sortedBy { it.date }
            val base = BigDecimal(porDia[porDia.size - DIAS_DE_CAIDA - 1].price)
            val azar = Random(isin.hashCode() + 3)
            porDia.takeLast(DIAS_DE_CAIDA).mapIndexed { i, cierre ->
                val tanto = 10_000 - 22 * (i + 1) + azar.nextInt(-45, 46)
                cierre.copy(price = base.multiply(BigDecimal(tanto)).divide(DIEZ_MIL, 4, RoundingMode.HALF_UP).toPlainString())
            }
        }
        app.db.cartera().guardarPrecios(cambiados)
    }

    /** Deja la tarjeta arriba de la pantalla, con la pestaña ya quieta. */
    private fun Escena.enLaTarjeta() {
        pestana("Cartera")
        esperar("Cómo va la bolsa")
        arriba("Cómo va la bolsa")
    }

    /**
     * Elige un periodo: los últimos quedan fuera de la fila, así que primero se trae el suyo a la vista. Ese
     * desplazamiento necesita que el reloj corra solo: con él parado no llega a moverse y la prueba no acaba nunca.
     */
    private fun Escena.periodo(nombre: String) {
        pantalla.mainClock.autoAdvance = true
        try {
            pantalla.onAllNodes(hasText(nombre) and hasClickAction()).onFirst().performScrollTo()
            pantalla.waitForIdle()
        } finally {
            pantalla.mainClock.autoAdvance = false
        }
        pulsar(nombre)
        arriba("Cómo va la bolsa")
    }

    @Test
    fun enCartera() {
        configurar()
        sembrar()
        masHistoria(partidaAntigua = true)
        escena {
            pestana("Cartera")
            esperar("Cómo va la bolsa")
            foto("mercado-cartera", alta = true)
            arriba("Cómo va la bolsa")
            foto("mercado-cartera-mes")
            // Un toque en la línea elige el día más cercano y dice cómo iba.
            pantalla.onNode(hasContentDescription("Línea de la cartera", substring = true))
                .performTouchInput { click(Offset(width * 0.45f, height / 2f)) }
            // El día elegido se escribe al recomponer: hacen falta un par de fotogramas con su reposo entre medias.
            repeat(FOTOGRAMAS_QUIETA) {
                pantalla.mainClock.advanceTimeByFrame()
                pantalla.waitForIdle()
            }
            foto("mercado-cartera-mes-un-dia")
            periodo("Día")
            foto("mercado-cartera-dia")
            periodo("Semana")
            foto("mercado-cartera-semana")
            periodo("3 meses")
            foto("mercado-cartera-tres-meses")
            periodo("Este año")
            foto("mercado-cartera-ano")
            periodo("12 meses")
            foto("mercado-cartera-doce-meses")
            periodo("Todo")
            foto("mercado-cartera-todo")
        }
    }

    @Test
    fun enCarteraDeCadaUno() {
        configurar()
        sembrar()
        masHistoria(partidaAntigua = true)
        escena {
            pestana("Cartera")
            esperar("Cómo va la bolsa")
            // Luis tiene un plan: sus compras son estimadas y lo que aporta se dice aparte.
            pulsar("Luis")
            esperar("ETF de Luis")
            arriba("Cómo va la bolsa")
            foto("mercado-cartera-luis")
            periodo("3 meses")
            foto("mercado-cartera-luis-tres-meses")
            pulsar("Ana")
            esperar("ETF de Ana")
            arriba("Cómo va la bolsa")
            foto("mercado-cartera-ana")
            pulsar("Total")
            esperar("Vuestros ETF")
        }
    }

    @Test
    fun enCarteraQueEmpiezaDespues() {
        configurar()
        sembrar()
        masHistoria(partidaAntigua = false)
        escena {
            enLaTarjeta()
            periodo("Este año")
            foto("mercado-cartera-empieza-despues")
        }
    }

    @Test
    fun enCarteraConPocaHistoria() {
        configurar()
        sembrar()
        escena {
            enLaTarjeta()
            foto("mercado-cartera-poca-historia")
        }
    }

    @Test
    fun enRojo() {
        configurar()
        sembrar()
        masHistoria(partidaAntigua = true)
        bolsaEnRojo()
        escena {
            esperar("Cómo va la bolsa")
            esperar("Gasto total del mes")
            arriba("Cómo va la bolsa")
            foto("mercado-inicio-en-rojo")
            enLaTarjeta()
            foto("mercado-cartera-en-rojo")
            periodo("Este año")
            foto("mercado-cartera-en-rojo-ano")
        }
    }

    @Test
    fun enInicio() {
        configurar()
        sembrar()
        masHistoria(partidaAntigua = true)
        escena {
            app.preferencias.ocultarImportes(false)
            esperar("Cómo va la bolsa")
            esperar("Gasto total del mes")
            foto("mercado-inicio", alta = true)
            arriba("Cómo va la bolsa")
            foto("mercado-inicio-tarjeta")
            pulsar("Ocultar importes")
            esperar("••••")
            arriba("Cómo va la bolsa")
            foto("mercado-inicio-oculto")
            pulsar("Mostrar importes")
            esperar("••••", falta = true)
        }
    }

    @Test
    fun enInicioConPocaHistoria() {
        configurar()
        sembrar()
        escena {
            // Con ocho meses de precios aún no se puede contar el año: la tarjeta sale con dos celdas.
            esperar("Cómo va la bolsa")
            esperar("Gasto total del mes")
            arriba("Cómo va la bolsa")
            foto("mercado-inicio-dos-celdas")
        }
    }

    private companion object {
        const val ORIGEN = "movil-capturas"
        const val DIAS_DE_HISTORIA = 430L
        const val DIAS_DE_CAIDA = 30
        val DIEZ_MIL = BigDecimal(10_000)
    }
}
