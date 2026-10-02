package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress

class PiezasSincronizacionTest {

    @Test
    fun permisosSegunLaVersionDeAndroid() {
        assertEquals(listOf("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION"), permisosNearby(30))
        assertTrue("android.permission.BLUETOOTH_SCAN" in permisosNearby(31))
        assertTrue("android.permission.ACCESS_FINE_LOCATION" in permisosNearby(31))
        assertFalse("android.permission.ACCESS_FINE_LOCATION" in permisosNearby(32))
        assertFalse("android.permission.NEARBY_WIFI_DEVICES" in permisosNearby(32))
        assertTrue("android.permission.NEARBY_WIFI_DEVICES" in permisosNearby(33))
        assertFalse(SincronizacionWifi.PERMISO_RED_LOCAL in permisosNearby(36))
        assertEquals(
            listOf(
                "android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_ADVERTISE", "android.permission.BLUETOOTH_CONNECT",
                "android.permission.NEARBY_WIFI_DEVICES", "android.permission.ACCESS_LOCAL_NETWORK",
            ),
            permisosNearby(37),
        )
    }

    @Test
    fun losTurnosCaenALaVezEnLosDosMoviles() {
        val periodo = TrabajoWifi.PERIODO_MS
        assertEquals(periodo, TrabajoWifi.proximoTurno(0))
        assertEquals(periodo, TrabajoWifi.proximoTurno(periodo - 1))
        assertEquals(2 * periodo, TrabajoWifi.proximoTurno(periodo))
        // Dos móviles que programan en momentos distintos del mismo tramo eligen el mismo turno.
        assertEquals(TrabajoWifi.proximoTurno(10 * periodo + 5), TrabajoWifi.proximoTurno(11 * periodo - 5))
    }

    @Test
    fun elNombreAnunciadoNoEsElIdYCambiaConElTurnoYLaClave() {
        val clave = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
        val otra = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 7 })
        val nombre = SincronizacionWifi.nombreServicio("movil-a", clave, 100)
        assertEquals(nombre, SincronizacionWifi.nombreServicio("movil-a", clave, 100))
        assertNotEquals(nombre, SincronizacionWifi.nombreServicio("movil-b", clave, 100))
        assertNotEquals(nombre, SincronizacionWifi.nombreServicio("movil-a", clave, 101))
        assertNotEquals(nombre, SincronizacionWifi.nombreServicio("movil-a", otra, 100))
        assertFalse(nombre.contains("movil"))
        assertTrue(nombre.length <= 63)
    }

    @Test
    fun soloDireccionesDeLaRedLocal() {
        assertTrue(SincronizacionWifi.esLocal(InetAddress.getByName("192.168.1.20")))
        assertTrue(SincronizacionWifi.esLocal(InetAddress.getByName("10.0.0.5")))
        assertTrue(SincronizacionWifi.esLocal(InetAddress.getByName("fe80::1")))
        assertFalse(SincronizacionWifi.esLocal(InetAddress.getByName("8.8.8.8")))
        assertFalse(SincronizacionWifi.esLocal(null))
    }

    @Test
    fun elCanalEnColaEntregaEnOrdenYSeCorta() {
        val (a, b) = CanalEnCola.par(maximo = 8, esperaMs = 200)
        a.enviar(byteArrayOf(1))
        a.enviar(byteArrayOf(2, 3))
        assertArrayEquals(byteArrayOf(1), b.recibir())
        assertArrayEquals(byteArrayOf(2, 3), b.recibir())
        assertThrows(ErrorSincronizacion.MensajeDemasiadoGrande::class.java) { a.enviar(ByteArray(9)) }
        assertThrows(IOException::class.java) { b.recibir() }
        // Lo que llegó antes del corte se entrega; después, recibir avisa del cierre (y enviar ya no hace nada).
        a.enviar(byteArrayOf(4))
        b.cerrar()
        b.enviar(byteArrayOf(1))
        assertArrayEquals(byteArrayOf(4), b.recibir())
        assertThrows(IOException::class.java) { b.recibir() }
        assertThrows(IOException::class.java) { b.recibir() }
    }

    @Test
    fun cadaFalloTieneSuTexto() {
        assertEquals(MotivoFallo.NO_COINCIDE, ControladorNearby.motivo(ErrorSincronizacion.Cancelado(), dijoQueNo = true))
        assertEquals(MotivoFallo.CANCELADO_OTRO, ControladorNearby.motivo(ErrorSincronizacion.Cancelado(), dijoQueNo = false))
        assertEquals(MotivoFallo.NO_EMPAREJADO, ControladorNearby.motivo(ErrorSincronizacion.AutenticacionFallida(), false))
        assertEquals(MotivoFallo.VERSION, ControladorNearby.motivo(EsquemaDistinto(), false))
        assertEquals(MotivoFallo.CONEXION, ControladorNearby.motivo(IOException("x"), false))
        assertEquals("red", Sincronizador.tipoDeFallo(IOException("192.168.1.20")))
    }
}
