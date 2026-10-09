package es.carteraconjunta.app.capturas

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.patrimonio.PantallaPatrimonio
import es.carteraconjunta.core.modelo.Vista
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de vuestro patrimonio, con los datos inventados de [DatosCapturas]: por tipo y por cuenta, en la vista
 * total, en la conjunta y en la de una persona. Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasPatrimonioTest : CapturasBase() {

    @Test
    fun pantalla() {
        configurar()
        sembrar()
        app.preferencias.elegirVista(Vista.TOTAL)
        escena(contenido = { Suelta { PantallaPatrimonio(app, alVolver = {}) } }) {
            esperar("Patrimonio · Total")
            esperar("Hoy, por tipo")
            foto("patrimonio", alta = true)
            arriba("Evolución")
            foto("patrimonio-evolucion")
            pulsar("Por cuenta")
            esperar("Hoy, por cuenta")
            foto("patrimonio-por-cuenta", alta = true)
            arriba("Hoy, por cuenta")
            foto("patrimonio-por-cuenta-lista")
            pulsar("Conjunta")
            esperar("Patrimonio · Conjunta")
            foto("patrimonio-conjunta", alta = true)
            pulsar("Ana")
            esperar("Patrimonio · Ana")
            foto("patrimonio-ana", alta = true)
            pulsar("Total")
            esperar("Patrimonio · Total")
        }
    }

    @Test
    fun vacio() {
        configurar()
        escena(contenido = { Suelta { PantallaPatrimonio(app, alVolver = {}) } }) {
            esperar("Aún no hay patrimonio que contar")
            foto("patrimonio-vacio")
        }
    }

    /** La pantalla sola, sin la app alrededor, sobre el fondo del tema. */
    @Composable
    private fun Suelta(contenido: @Composable () -> Unit) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { contenido() }
    }
}
