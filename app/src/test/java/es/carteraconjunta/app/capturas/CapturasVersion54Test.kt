package es.carteraconjunta.app.capturas

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.ArchivoElegido
import es.carteraconjunta.app.cartera.PeticionCsv
import es.carteraconjunta.app.cartera.importacionCsv
import es.carteraconjunta.app.datos.db.MovimientoE
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de lo que trajo la versión 5.4: el CSV de Trade Republic que se comparte con la app, el total al que le faltan
 * las cuentas de la otra persona y los cargos de primeros del mes que viene. Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasVersion54Test : CapturasBase() {

    /** Pagos inventados con la tarjeta de Trade Republic, que el banco da sin ningún texto. */
    private fun pagosSinConcepto() = runBlocking {
        val hoy = AppConjunta.hoyMadridFecha()
        app.db.bancos().guardarMovimientos(
            PAGOS.mapIndexed { i, (_, centimos) ->
                MovimientoE(DatosCapturas.BROKER, "cap-sin-$i", hoy.minusDays(i.toLong()).toString(), -centimos, "", null, "banco", null, null, null, System.currentTimeMillis(), "movil-capturas")
            },
        )
        app.alCambiarMovimientos()
    }

    private fun csv(): String {
        val hoy = AppConjunta.hoyMadridFecha()
        val filas = PAGOS.mapIndexed { i, (comercio, centimos) ->
            "${hoy.minusDays(i + 1L)},CASH,CARD_TRANSACTION,$comercio,,,,-${centimos / 100}.${"%02d".format(centimos % 100)},$comercio,p-$i"
        }
        return (listOf("date,category,type,name,symbol,shares,price,amount,description,transaction_id") + filas +
            "${hoy.minusDays(2)},TRADING,BUY,World inventado,IE00B4L5Y983,0.5,100,-50.00,Savings plan execution,p-plan").joinToString("\n")
    }

    @Test
    fun csvDeTradeRepublic() {
        configurar()
        sembrar()
        pagosSinConcepto()
        escena {
            pestana("Movimientos")
            pulsar("sin saber de qué", subcadena = true)
            esperar("Ponedles nombre a todos de una vez")
            foto("v54-por-revisar", alta = true)
        }
        escena {
            esperar("Dinero en las cuentas")
            app.importacionCsv.peticion.value = PeticionCsv.Recibido(listOf(ArchivoElegido("transacciones.csv", csv().toByteArray())))
            esperar("¿De quién es el extracto?")
            foto("v54-csv-de-quien")
            pulsar("Cancelar")
        }
    }

    @Test
    fun csvQueCambiaUnEtf() {
        configurar()
        sembrar()
        pagosSinConcepto()
        escena {
            pestana("Movimientos")
            app.importacionCsv.peticion.value = PeticionCsv.Recibido(listOf(ArchivoElegido("transacciones.csv", csv().toByteArray())))
            esperar("¿De quién es el extracto?")
            // El primero es el de la vista, que está debajo.
            pulsar("Luis", indice = 1)
            esperar("¿Importar el CSV de Luis?")
            foto("v54-csv-confirmar")
            pulsar("Solo los pagos")
            esperar("CSV importado", subcadena = true)
            foto("v54-csv-resultado")
            pulsar("Entendido")
            esperar("Bar Inventado")
            foto("v54-movimientos-con-nombre")
        }
    }

    @Test
    fun faltanLasCuentasDeLuis() {
        configurar()
        sembrar()
        runBlocking {
            app.db.openHelper.writableDatabase.execSQL("UPDATE accounts SET borrado = 1 WHERE owner = 'p2'")
            app.alCambiarMovimientos()
        }
        escena {
            pulsar("Total")
            esperar("Faltan las cuentas de Luis")
            foto("v54-falta-luis", alta = true)
        }
    }

    @Test
    fun cargosDePrimerosDelMesQueViene() {
        configurar()
        sembrar()
        escena {
            pulsar("Total")
            esperar("Próximos cargos")
            arriba("Próximos cargos")
            foto("v54-proximos", alta = true)
        }
    }

    private companion object {
        val PAGOS = listOf("BAR INVENTADO" to 640L, "MERCADONA INVENTADA 1234" to 3_120L, "GASOLINERA INVENTADA" to 4_500L, "FARMACIA INVENTADA" to 1_275L)
    }
}
