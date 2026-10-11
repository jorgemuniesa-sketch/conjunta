package es.carteraconjunta.app.capturas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.MovimientoE
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de lo que la pestaña Movimientos tiene además de la lista, el buscador y el análisis: el detalle de un
 * movimiento, crear una regla con su comercio, la bandeja «Por revisar», los movimientos de una categoría o de un
 * comercio y el resumen del año. Con los datos inventados de [DatosCapturas], ya clasificados como los clasifica la app.
 * Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasMovimientosTest : CapturasBase() {

    /** Los datos de siempre, pasados por el categorizador: así cada movimiento tiene su motivo de verdad. */
    private fun datos() {
        configurar()
        sembrar()
        runBlocking { app.alCambiarMovimientos() }
    }

    @Test
    fun detalleDeUnMovimiento() {
        datos()
        escena {
            pestana("Movimientos")
            esperar("por revisar", subcadena = true)
            foto("movimientos-con-por-revisar")
            pulsar("RESTAURANTE CASA PASCUAL", enLista = true)
            esperar("Cambiar la categoría")
            foto("movimientos-detalle")
            pulsar("Cambiar la categoría")
            esperar("Bizum")
            foto("movimientos-detalle-categorias")
        }
        escena {
            pestana("Movimientos")
            pulsar("TRASPASO A CUENTA DE CASA", enLista = true)
            esperar("Es un traspaso con", subcadena = true)
            foto("movimientos-detalle-traspaso")
        }
        escena {
            // Las compras del plan de Luis son de los lunes de septiembre: la primera «Sin concepto» es la más reciente.
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            // Hasta que llegan los movimientos de septiembre se siguen viendo los de octubre.
            esperar("NOMINA TALLERES DEL EBRO SL", enLista = true)
            pulsar("Sin concepto", enLista = true)
            esperar("ETF comprado")
            foto("movimientos-detalle-compra")
        }
    }

    @Test
    fun reglaConUnComercio() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("GIMNASIO DELICIAS CUOTA", enLista = true)
            pulsar("Crear una regla con este comercio")
            esperar("Regla nueva")
            foto("movimientos-regla")
            pulsar("Salud")
            esperar("pasan a Salud", subcadena = true)
            foto("movimientos-regla-con-categoria", alta = true)
        }
    }

    @Test
    fun porRevisar() {
        datos()
        escena {
            pestana("Movimientos")
            pulsarLoQueContiene("por revisar")
            esperar("Por revisar")
            esperar("FRUTERIA EL HUERTO")
            foto("movimientos-por-revisar", alta = true)
            pulsar("FRUTERIA EL HUERTO")
            esperar("Es otros gastos, dejarlo así")
            pulsar("Supermercado")
            esperar("pasan a Supermercado", subcadena = true)
            foto("movimientos-por-revisar-regla", alta = true)
        }
    }

    /**
     * Cada cifra de «Este mes» de Inicio abre sus movimientos: la tarjeta, los gastos (con lo que suma cada categoría),
     * los ingresos, cómo sale el ahorro (y, desde él, lo que no cuenta) y lo invertido por cuenta y por ETF.
     */
    @Test
    fun lasCifrasDeEsteMes() {
        datos()
        // Este mes aún no ha pasado ningún lunes del plan de Luis: se le añade una compra del plan de hoy y otra suelta,
        // aún sin ETF, para que haya algo invertido que abrir.
        runBlocking {
            DatosCapturas.conCompraSinAsignar(app)
            val hoy = AppConjunta.hoyMadridFecha()
            val ahora = System.currentTimeMillis()
            app.db.bancos().guardarMovimientos(
                listOf(MovimientoE(DatosCapturas.BROKER, "cap-este-mes-plan", hoy.toString(), -5_000, "", null, "banco", "inversion", "auto", null, ahora, "movil-capturas")),
            )
            app.db.cartera().guardarCompras(
                listOf(CompraE("cap-este-mes-plan", "p2", "IE00B4L5Y983", null, hoy.toString(), 5_000, null, null, null, "plan", ahora, "movil-capturas")),
            )
        }
        escena {
            esperar("Este mes")
            arriba("Este mes")
            foto("inicio-este-mes")
            pulsar("Gastos")
            esperar("Gastos por categoría")
            foto("este-mes-gastos", alta = true)
        }
        escena {
            esperar("Este mes")
            pulsar("Ingresos")
            esperar("Ingresos por categoría")
            foto("este-mes-ingresos", alta = true)
        }
        escena {
            esperar("Este mes")
            pulsar("Ahorro")
            esperar("Cómo sale")
            foto("este-mes-ahorro", alta = true)
            pulsar("Traspasos entre cuentas")
            esperar("Dinero que pasa de una cuenta a otra", subcadena = true)
            foto("este-mes-traspasos")
        }
        escena {
            esperar("Este mes")
            pulsar("Invertido")
            esperar("Por cuenta")
            foto("este-mes-invertido", alta = true)
        }
        escena {
            // El mismo resumen en el análisis del mes, con sus cifras que se tocan.
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Análisis")
            esperar("Gastos del mes", enLista = false)
            arriba("Gastos del mes")
            foto("movimientos-analisis-resumen")
        }
    }

    @Test
    fun delAnalisisALosMovimientos() {
        datos()
        escena {
            // En septiembre, que está entero.
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            foto("movimientos-analisis-con-ano")
            // Compras no tiene presupuesto: su primera fila que se puede tocar es la del reparto de gastos.
            pulsar("Compras")
            esperar("Septiembre de 2026 · Total")
            esperar("IKEA", enLista = true)
            foto("movimientos-categoria-del-mes", alta = true)
        }
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            // Lo de arriba (los presupuestos, los gráficos) llega poco a poco y mueve lo de abajo: la foto le da tiempo.
            esperar("Suscripciones y recibos")
            arriba("Dónde más gastáis")
            foto("movimientos-analisis-comercios")
            pulsar("RECIBO ALQUILER VIVIENDA")
            esperar("Septiembre de 2026 · Total")
            esperar("1 movimiento")
            foto("movimientos-comercio-del-mes")
        }
    }

    @Test
    fun resumenDelAno() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            pulsar("Resumen de 2026")
            esperar("Categorías del año")
            foto("movimientos-resumen-anual", alta = true)
            // Un toque en las barras de julio (el séptimo de doce meses) enseña sus cifras.
            pantalla.onNode(hasContentDescription("Ingresos y gastos de cada mes", substring = true))
                .performTouchInput { click(Offset(width * 6.5f / 12f * 0.9f, height / 2f)) }
            esperar("Ver el mes")
            arriba("Mes a mes")
            foto("movimientos-resumen-anual-mes")
            arriba("Media mensual")
            foto("movimientos-resumen-anual-categorias")
            pulsar("2025")
            esperar("Ahorro de 2025")
            foto("movimientos-resumen-anual-2025")
        }
    }

    /** Pulsa lo que se puede pulsar y lleva ese trozo de texto (la fila de «por revisar» lleva delante cuántos son). */
    private fun pulsarLoQueContiene(texto: String) {
        val candidatos = pantalla.onAllNodes(hasText(texto, substring = true) and hasClickAction())
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            pantalla.mainClock.advanceTimeByFrame()
            candidatos.fetchSemanticsNodes().isNotEmpty()
        }
        candidatos.onFirst().performClick()
    }
}
