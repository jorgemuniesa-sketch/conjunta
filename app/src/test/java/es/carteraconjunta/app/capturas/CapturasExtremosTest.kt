package es.carteraconjunta.app.capturas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import es.carteraconjunta.app.ui.PantallaBloqueo
import es.carteraconjunta.app.ui.PantallaPrimerArranque
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.componentes.Ventana
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La app donde menos sitio hay o donde más sobra: la letra del móvil al 200 %, un móvil pequeño, tumbado y una tableta. No tiene
 * que ser bonito, tiene que servir: nada cortado, nada encima de nada y todo lo que se toca, a mano. Fotos `extremos-*`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasExtremosTest : CapturasBase() {

    private fun unaVez(ancho: Int, alto: Int, oscuro: Boolean = false, contenido: @Composable () -> Unit = { PantallaPrincipal(app) }, pasos: Escena.() -> Unit) =
        montar(alto, oscuro, { Ventana(contenido = contenido) }, ancho) { Escena(it, oscuro, null).pasos() }

    @Test
    fun arranqueConLaLetraAl200() {
        unaVez(411, 891, contenido = { LetraAl(2f) { PantallaPrimerArranque { _, _, _ -> } } }) {
            foto("extremos-200-bienvenida")
            pulsar("Empezar de cero")
            escribir("Primera persona", "Ana")
            escribir("Segunda persona", "Ana")
            foto("extremos-200-nombres")
        }
        unaVez(411, 891, contenido = { LetraAl(2f) { PantallaBloqueo(sinBloqueoEnElMovil = true, alDesbloquear = {}, alAbrirSeguridad = {}) } }) {
            foto("extremos-200-bloqueo")
        }
    }

    @Test
    fun pestanasConLaLetraAl200() {
        configurar()
        sembrar()
        unaVez(411, 2600, contenido = { LetraAl(2f) { PantallaPrincipal(app) } }) {
            esperar("Todo lo demás")
            foto("extremos-200-inicio")
            pestana("Movimientos")
            esperar("Buscar")
            foto("extremos-200-movimientos")
            pestana("Cartera")
            esperar("MSCI World Acc")
            foto("extremos-200-cartera")
        }
    }

    @Test
    fun ajustesConLaLetraAl200() {
        configurar()
        sembrar()
        unaVez(411, 2600, contenido = { LetraAl(2f) { PantallaPrincipal(app) } }) {
            pestana("Ajustes")
            esperar("Vosotros")
            foto("extremos-200-ajustes")
            for ((fila, nombre) in listOf("Claves" to "claves", "Avisos" to "avisos", "Apariencia" to "apariencia", "Estado de este móvil" to "estado", "Notificaciones de Trade Republic" to "notificaciones")) {
                pulsar(fila)
                foto("extremos-200-$nombre")
                pulsar("Ajustes")
            }
        }
    }

    /** Tumbado y en una tableta la app es una hoja centrada: ni se estira ni se descuadra con su cabecera. */
    @Test
    fun tumbadoYEnTableta() {
        configurar()
        sembrar()
        for ((nombre, medidas) in listOf("tumbado" to (891 to 411), "tableta" to (1280 to 800), "pequeno" to (320 to 568))) {
            unaVez(medidas.first, medidas.second) {
                esperar("Todo lo demás")
                foto("extremos-$nombre-inicio")
                pestana("Ajustes")
                esperar("Vosotros")
                foto("extremos-$nombre-ajustes")
            }
            unaVez(medidas.first, medidas.second, contenido = { PantallaPrimerArranque { _, _, _ -> } }) {
                foto("extremos-$nombre-bienvenida")
            }
        }
    }
}

@Composable
private fun LetraAl(veces: Float, contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, veces)) { contenido() }
}
