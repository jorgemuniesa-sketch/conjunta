package es.carteraconjunta.app.capturas

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.YearMonth

/**
 * Las capturas de «Vuestro colchón» (la tarjeta de Inicio y su pantalla) y del gasto del día a día (con los
 * presupuestos, su pantalla y el editor). Con los datos inventados de [DatosCapturas] y unos recibos anuales más, también
 * inventados. Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasColchonTest : CapturasBase() {

    private fun datos(conPresupuesto: Boolean = false) {
        configurar()
        sembrar()
        sembrarAnuales()
        if (conPresupuesto) {
            runBlocking {
                app.presupuestos.guardar(Vista.TOTAL, null, Dinero(140_000), YearMonth.from(AppConjunta.hoyMadridFecha()), diaADia = true)
            }
        }
        runBlocking { app.alCambiarMovimientos() }
    }

    /** Recibos de cada año: el seguro del coche (con el del año pasado), la matrícula de idiomas y un seguro de vida. */
    private fun sembrarAnuales() = runBlocking {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        var n = 0
        fun mov(cuenta: String, fecha: java.time.LocalDate, centimos: Long, texto: String) = MovimientoE(
            cuenta, "anual-${n++}", fecha.toString(), centimos, texto, null, "banco", null, null, null, ahora, "movil-capturas",
        )
        val esteAno = YearMonth.from(hoy)
        fun hace(meses: Long, dia: Int) = esteAno.minusMonths(meses).atDay(dia)
        app.db.bancos().guardarMovimientos(
            listOf(
                mov(DatosCapturas.NOMINA, hace(19, 17), -39_800, "MUTUA SEGURO COCHE"),
                mov(DatosCapturas.CASA, hace(13, 12), -18_500, "RECIBO ESCUELA OFICIAL DE IDIOMAS MATRICULA"),
                mov(DatosCapturas.CASA, hace(1, 14), -19_200, "RECIBO ESCUELA OFICIAL DE IDIOMAS MATRICULA"),
                mov(DatosCapturas.CASA, hace(23, 20), -21_600, "RECIBO SEGURO VIDA SANTALUCIA"),
                mov(DatosCapturas.CASA, hace(11, 19), -22_300, "RECIBO SEGURO VIDA SANTALUCIA"),
            ),
        )
    }

    /** Espera a que Inicio esté entero y deja a la vista la tarjeta del colchón. */
    private fun Escena.enInicio() {
        esperar("MSCI World Acc")
        esperar("Gasto total del mes")
        esperar("cubiertos con lo que hay en las cuentas")
        arriba("Vuestro colchón")
    }

    @Test
    fun colchon() {
        datos()
        escena {
            enInicio()
            foto("colchon-inicio")
            pulsar("Vuestro colchón")
            esperar("Lo que cuesta vivir un mes")
            foto("colchon-pantalla", alta = true)
        }
        escena {
            enInicio()
            pulsar("Vuestro colchón")
            esperar("Lo que cuesta vivir un mes")
            pulsar("12 meses")
            esperar("Para 12 meses hacen falta", subcadena = true)
            arriba("Gastos anuales e irregulares")
            foto("colchon-anuales")
        }
        escena {
            enInicio()
            pulsar("Vuestro colchón")
            esperar("Lo que cuesta vivir un mes")
            pulsar("Ana")
            esperar("Lo que hay en las cuentas")
            foto("colchon-ana", alta = true)
        }
    }

    @Test
    fun diaADia() {
        datos(conPresupuesto = true)
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Gasto del día a día")
            arriba("Presupuestos")
            foto("dia-a-dia-presupuestos")
            pulsar("Gasto del día a día")
            esperar("Por categoría")
            foto("dia-a-dia-pantalla", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Gasto del día a día")
            pulsar("Conjunta")
            esperar("Sin recibos · frente a lo habitual en un mes")
            arriba("Presupuestos")
            foto("dia-a-dia-conjunta")
        }
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            esperar("Gasto del día a día")
            pulsar("Editar")
            esperar("Las categorías suman", subcadena = true)
            foto("dia-a-dia-editor")
        }
    }
}
