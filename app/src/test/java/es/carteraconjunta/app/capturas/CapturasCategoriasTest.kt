package es.carteraconjunta.app.capturas

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.MovimientoE
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de todas las categorías (versión 3, cuarta tanda): un mes con gastos de casi todas, cada uno en la suya
 * sin tocar nada; el análisis con el donut y «Resto»; el selector de la categoría de un movimiento, por grupos; los
 * presupuestos; y los filtros del buscador. Con los datos inventados de [DatosCapturas] y un extracto inventado más.
 * Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasCategoriasTest : CapturasBase() {

    private fun datos() {
        configurar()
        sembrar()
        sembrarMesVariado()
        runBlocking { app.alCambiarMovimientos() }
    }

    /** Gastos de hoy y de los días de antes en la cuenta de casa, con los formatos de Ibercaja, de casi todas las categorías. */
    private fun sembrarMesVariado() = runBlocking {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        var n = 0
        fun mov(dias: Long, centimos: Long, texto: String) = MovimientoE(
            DatosCapturas.CASA, "variado-${n++}", hoy.minusDays(dias.coerceAtMost(hoy.dayOfMonth - 1L)).toString(), centimos,
            texto, null, "banco", null, null, null, ahora, "movil-capturas",
        )
        app.db.bancos().guardarMovimientos(
            listOf(
                mov(0, -6_480, "COMPRA TARJ. 5402XXXX ZARA PUERTO VENECIA"),
                mov(0, -2_400, "COMPRA TARJ. 5402XXXX CINES PALAFOX"),
                mov(0, -4_990, "COMPRA TARJ. 5402XXXX KIWOKO ZARAGOZA"),
                mov(1, -18_450, "COMPRA INTERNET EN RYANAIR"),
                mov(1, -21_000, "COMPRA INTERNET EN BOOKING.COM"),
                mov(1, -3_490, "RECIBO BASIC-FIT SPAIN"),
                mov(1, -5_200, "RECIBO ENDESA ENERGIA"),
                mov(2, -1_850, "PELUQUERIA ANA"),
                mov(2, -6_000, "COMPRA TARJ. 5402XXXX VETERINARIO SAN ANTON"),
                mov(2, -14_000, "RECIBO GUARDERIA LOS PEQUES"),
                mov(2, -1_000, "RECIBO CRUZ ROJA ESPANOLA"),
                mov(3, -12_990, "COMPRA TARJ. 5402XXXX IKEA ZARAGOZA"),
                mov(3, -450, "COMISION MANTENIMIENTO"),
                mov(3, -2_200, "PAGO MOVIL EN PARKING PILAR"),
                mov(3, -2_995, "COMPRA TARJ. 5402XXXX DRUNI ZARAGOZA"),
                mov(4, -1_300, "COMPRA INTERNET EN UDEMY"),
                mov(4, -3_400, "COMPRA TARJ. 5402XXXX DECATHLON UTEBO"),
                mov(4, -2_000, "COMPRA TARJ. 5402XXXX FLORISTERIA LAS ROSAS"),
            ),
        )
    }

    @Test
    fun cadaGastoEnSuCategoria() {
        datos()
        escena {
            pestana("Movimientos")
            esperar("COMPRA TARJ. 5402XXXX ZARA PUERTO VENECIA", enLista = true)
            foto("categorias-movimientos", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            // Lo de arriba (los presupuestos, los gráficos) llega poco a poco y mueve lo de abajo.
            esperar("Suscripciones y recibos")
            esperar("Resto")
            arriba("Gastos por categoría")
            foto("categorias-analisis")
            foto("categorias-analisis-entero", alta = true)
        }
    }

    @Test
    fun elegirLaCategoria() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("COMPRA TARJ. 5402XXXX ZARA PUERTO VENECIA", enLista = true)
            pulsar("Cambiar la categoría")
            esperar("Ropa y calzado")
            foto("categorias-selector")
            foto("categorias-selector-entero", alta = true)
        }
    }

    @Test
    fun presupuestosYFiltros() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            pulsar("Editar")
            esperar("Las categorías suman", subcadena = true)
            foto("categorias-presupuestos", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Buscar")
            esperar("Buscar movimientos")
            pulsar("Más filtros")
            esperar("Ordenar por", enLista = true)
            arriba("Categorías")
            foto("categorias-buscador-filtros")
        }
    }
}
