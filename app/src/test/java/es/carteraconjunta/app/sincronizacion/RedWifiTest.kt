package es.carteraconjunta.app.sincronizacion

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** En qué wifi está el móvil para hablar con el otro, y que al dejar de buscar no queda ningún puerto abierto. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RedWifiTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    private fun red(id: Int, transporte: Int, direccion: String?): Network {
        val red = ShadowNetwork.newInstance(id)
        val capacidades = ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addTransportType(transporte) }
        shadowOf(cm).setNetworkCapabilities(red, capacidades)
        if (direccion != null) {
            shadowOf(cm).setLinkProperties(red, LinkProperties().apply { setLinkAddresses(listOf(enlace(direccion))) })
        }
        return red
    }

    /** Android no deja crear una dirección de enlace desde fuera; en las pruebas, por reflexión. */
    private fun enlace(direccion: String): LinkAddress = ReflectionHelpers.callConstructor(
        LinkAddress::class.java,
        ClassParameter.from(InetAddress::class.java, InetAddress.getByName(direccion)),
        ClassParameter.from(Int::class.javaPrimitiveType, 24),
    )

    /** Las redes a las que está conectado el móvil; la primera, por la que sale a internet. */
    private fun conectadoA(vararg redes: Network) {
        shadowOf(cm).clearAllNetworks()
        for (r in redes) shadowOf(cm).addNetwork(r, null)
        shadowOf(cm).setDefaultNetworkActive(true)
        activa = redes.firstOrNull()
    }

    private var activa: Network? = null

    @Test
    fun valeLaWifiAunqueSeSalgaPorLosDatosMoviles() {
        val datos = red(1, NetworkCapabilities.TRANSPORT_CELLULAR, "10.20.30.40")
        val casa = red(2, NetworkCapabilities.TRANSPORT_WIFI, "192.168.1.20")
        conectadoA(datos, casa)
        assertEquals("192.168.1.20", RedWifi.actual(context)!!.direccion.hostAddress)
        assertEquals(casa, RedWifi.actual(context)!!.red)

        conectadoA(datos)
        assertNull(RedWifi.actual(context))
        // Una wifi con una dirección de internet no es la de casa.
        conectadoA(red(3, NetworkCapabilities.TRANSPORT_WIFI, "8.8.8.8"))
        assertNull(RedWifi.actual(context))
    }

    /** Lo que espera en un puerto no se entera de que se cancela: se cierra el puerto y deja de esperar en el acto. */
    @Test
    fun alCancelarSeCierraElPuertoYNoSeEsperaMas() {
        val puerto = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val esperando = CountDownLatch(1)
        val trabajo = CoroutineScope(Dispatchers.IO).launch {
            cerrandoAlCancelar(puerto::close) {
                esperando.countDown()
                runCatching { puerto.accept() }
            }
        }
        assertTrue(esperando.await(5, TimeUnit.SECONDS))
        Thread.sleep(200)
        runBlocking { withTimeout(5_000) { trabajo.cancelAndJoin() } }
        assertTrue(puerto.isClosed)
    }
}
