package es.carteraconjunta.app.capturas

import android.app.NotificationManager
import android.content.ComponentName
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.notificaciones.EscuchaNotificaciones
import es.carteraconjunta.app.notificaciones.notificaciones
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.LectorNotificaciones
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

/**
 * Las capturas de las notificaciones de Trade Republic: Ajustes con ellas desactivadas y activadas (con lo que espera y
 * lo que no se ha entendido), el detalle de un movimiento con el concepto de su notificación y la cuenta de Trade
 * Republic con lo que queda sin concepto. Este móvil es el de Luis, que tiene la Trade Republic de [DatosCapturas].
 * Datos inventados. Cómo se ejecutan, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasNotificacionesTest : CapturasBase() {

    private val hoy = AppConjunta.hoyMadridFecha()

    private fun datos(activadas: Boolean) {
        configurar()
        sembrar()
        // El móvil de Luis: su Trade Republic es la cuenta de efectivo de los datos inventados.
        app.preferencias.guardarPrimerArranque(Persona.P2, "Ana", "Luis")
        if (activadas) {
            val componente = ComponentName(app, EscuchaNotificaciones::class.java)
            shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(componente, true)
        }
        runBlocking {
            val ahora = System.currentTimeMillis()
            fun mov(id: String, dias: Long, centimos: Long) = MovimientoE(
                DatosCapturas.BROKER, id, hoy.minusDays(dias).toString(), centimos, "", null, "banco", null, null, null, ahora, "movil-capturas",
            )
            app.db.bancos().guardarMovimientos(
                listOf(mov("cap-not-super", 0, -4_212), mov("cap-not-cena", 1, -3_850), mov("cap-not-libro", 1, -1_890), mov("cap-not-sin", 2, -600)),
            )
            fun llega(dias: Long, horas: Int, minutos: Int, titulo: String?, texto: String) {
                val cuando = hoy.minusDays(dias).atTime(horas, minutos).atZone(ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()
                app.notificaciones.anotar(FuenteNotificacion.TRADE_REPUBLIC, "k-$texto", cuando, LectorNotificaciones.leer(FuenteNotificacion.TRADE_REPUBLIC, titulo, texto))
            }
            llega(0, 9, 12, "Trade Republic", "Has pagado 42,12\u00A0€ en MERCADONA")
            llega(1, 21, 37, "Pago con tarjeta", "La Tagliatella · -38,50\u00A0€")
            llega(1, 18, 5, "Trade Republic", "Has pagado 18,90\u00A0€ en Casa del Libro")
            // Una que aún espera a su movimiento, y una que no se entiende.
            llega(0, 8, 40, "Trade Republic", "Has pagado 2,40\u00A0€ en Cafetería Plaza")
            llega(1, 12, 3, "Trade Republic", "Movimiento en tu cuenta: 3,00\u00A0€")
            app.alCambiarMovimientos()
        }
    }

    @Test
    fun ajustesDesactivadas() {
        datos(activadas = false)
        escena {
            pestana("Ajustes")
            pulsar("Notificaciones de Trade Republic")
            esperar("Qué lee y qué no")
            foto("notificaciones-ajustes-desactivadas", alta = true)
        }
    }

    @Test
    fun ajustesActivadasYDetalle() {
        datos(activadas = true)
        escena {
            pestana("Ajustes")
            pulsar("Notificaciones de Trade Republic")
            esperar("Qué lee y qué no")
            esperar("Notificaciones que la app no ha entendido")
            foto("notificaciones-ajustes-activadas", alta = true)
        }
        escena {
            pestana("Movimientos")
            esperar("Pago con tarjeta · MERCADONA", enLista = true)
            foto("notificaciones-movimientos")
            pulsar("Pago con tarjeta · MERCADONA", enLista = true)
            esperar("Según la notificación de Trade Republic", subcadena = true)
            foto("notificaciones-detalle")
        }
    }

    @Test
    fun cuentaDeTradeRepublic() {
        datos(activadas = false)
        escena {
            esperar("Gasto total del mes")
            pulsar("Cuenta de efectivo")
            esperar("sin concepto", subcadena = true)
            foto("notificaciones-cuenta-propuesta")
        }
    }
}
