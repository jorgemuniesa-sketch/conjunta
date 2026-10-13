package es.carteraconjunta.app.capturas

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import es.carteraconjunta.app.sincronizacion.AireNearby
import es.carteraconjunta.app.sincronizacion.ControladorNearby
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Base64

/**
 * Ajustes > Sincronizar: sin emparejar, emparejado y lo que se ve estando juntos (buscando por Bluetooth y cada fallo
 * con su arreglo). Cómo se ejecutan está en [CapturasBase]. Todas
 * las fotos empiezan por `sinc-`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasSincronizacionTest : CapturasBase() {

    private val hora = 60 * 60 * 1000L

    private fun emparejar() {
        Emparejados(app.secretos).guardar(
            Emparejado("movil-de-luis", ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))),
        )
    }

    /** Las últimas veces por Bluetooth (hace tres días) y en casa (hace dos horas). */
    private fun ultimasVeces() {
        val ahora = System.currentTimeMillis()
        val estado = EstadoSincronizacion(app)
        estado.guardar(UltimaSincronizacion(ahora - 3 * 24 * hora, Via.NEARBY, ok = true, enviados = 40, recibidos = 12))
        estado.guardar(UltimaSincronizacion(ahora - 2 * hora, Via.WIFI, ok = true, enviados = 12, recibidos = 7))
    }

    private fun preparar(antes: () -> Unit = {}) {
        configurar()
        antes()
        sembrar()
    }

    private fun Escena.abrirSincronizar() {
        pestana("Ajustes")
        pulsar("Sincronizar")
        esperar("Estando juntos")
    }

    @Test
    fun sinEmparejar() {
        preparar()
        escena {
            abrirSincronizar()
            foto("sinc-sin-emparejar", alta = true)
        }
    }

    @Test
    fun emparejado() {
        preparar {
            emparejar()
            ultimasVeces()
        }
        escena {
            abrirSincronizar()
            foto("sinc-emparejado", alta = true)
        }
    }

    @Test
    fun estandoJuntos() {
        val aire = AireNearby()
        val esteMovil = aire.movil("AAAA")
        preparar {
            emparejar()
            ultimasVeces()
        }
        // Un Nearby de mentira sin nadie más: se busca un momento y no se encuentra a nadie.
        app.servicio("sincronizacion.nearby") { ControladorNearby(app, { esteMovil }, busquedaMs = 2_500) }
        val adaptador = (app.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        shadowOf(app.getSystemService(Context.LOCATION_SERVICE) as LocationManager).setLocationEnabled(false)
        escena {
            shadowOf(adaptador).setEnabled(true)
            esteMovil.fallarAlAnunciar = null
            abrirSincronizar()
            pulsar("Sincronizar ahora")
            esperar("Buscando el otro móvil por Bluetooth…")
            arriba("Estando juntos")
            foto("sinc-juntos-buscando")
            esperar("No se ha encontrado el otro móvil", subcadena = true)
            arriba("Estando juntos")
            foto("sinc-juntos-no-encontrado")
            pulsar("Vale")

            shadowOf(adaptador).setEnabled(false)
            pulsar("Sincronizar ahora")
            esperar("El Bluetooth está apagado")
            arriba("Estando juntos")
            foto("sinc-juntos-bluetooth-apagado")
            pulsar("Vale")

            shadowOf(adaptador).setEnabled(true)
            esteMovil.fallarAlAnunciar = ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_COARSE_LOCATION
            pulsar("Sincronizar ahora")
            esperar("Falta un permiso", subcadena = true)
            arriba("Estando juntos")
            foto("sinc-juntos-sin-permiso")
            pulsar("Vale")
        }
    }
}
