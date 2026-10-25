package es.carteraconjunta.app.capturas

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.pareja.PantallaConjunta
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de la cuenta conjunta: la tarjeta de Inicio y su pantalla (lo que entra, lo que sale y lo que queda, en
 * bruto, con sus movimientos), con los datos inventados de [DatosCapturas]. Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasParejaTest : CapturasBase() {

    @Test
    fun tarjetaYPantalla() {
        configurar()
        sembrar()
        escena {
            esperar("MSCI World Acc")
            arriba("Cuenta conjunta")
            foto("pareja-inicio-tarjeta")
            pulsar("Cuenta conjunta")
            esperar("De dónde viene")
            foto("pareja", alta = true)
            arriba("De dónde viene")
            foto("pareja-por-categoria")
            arriba("Movimientos")
            foto("pareja-movimientos")
            pulsar("Este año")
            esperar("Diferencia en ", subcadena = true)
            foto("pareja-este-ano", alta = true)
            pulsar("12 meses")
            esperar("Diferencia en los últimos 12 meses")
            foto("pareja-doce-meses", alta = true)
            arriba("Mes a mes")
            foto("pareja-grafico")
        }
        escena {
            // La vista elegida se recuerda de una pasada a otra: se espera algo que está en todas.
            esperar("Personalizar Inicio")
            pulsar("Conjunta")
            esperar("Patrimonio · Conjunta")
            foto("pareja-inicio-conjunta", alta = true)
            arriba("Cuenta conjunta")
            foto("pareja-inicio-tarjeta-conjunta")
            pulsar("Ocultar importes")
            esperar("••••", subcadena = true)
            arriba("Cuenta conjunta")
            foto("pareja-inicio-tarjeta-oculta")
            pulsar("Mostrar importes")
            esperar("••••", subcadena = true, falta = true)
        }
    }

    @Test
    fun estadosVacios() {
        configurar()
        escena(contenido = { Suelta { PantallaConjunta(app, alVolver = {}) } }) {
            esperar("Aún no hay cuenta conjunta")
            foto("pareja-vacio-sin-conjunta")
        }
        runBlocking { app.db.bancos().guardarCuenta(cuentaDeCasa()) }
        escena(contenido = { Suelta { PantallaConjunta(app, alVolver = {}) } }) {
            esperar("Aún no ha entrado ni salido nada")
            foto("pareja-vacio-sin-movimiento")
        }
    }

    /** La pantalla sola, sin la app alrededor, sobre el fondo del tema. */
    @Composable
    private fun Suelta(contenido: @Composable () -> Unit) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { contenido() }
    }

    private fun cuentaDeCasa(): CuentaE {
        val ahora = System.currentTimeMillis()
        return CuentaE(
            DatosCapturas.CASA, "Ibercaja", "ES", "Cuenta de casa", "7740", "EUR", "conjunta", "p1", null, 348_215,
            AppConjunta.hoyMadrid(), null, "activa", ahora, "cap-hash-casa", null, ahora, ORIGEN,
        )
    }

    private companion object {
        const val ORIGEN = "movil-capturas"
    }
}
