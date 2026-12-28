package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress

class PiezasSincronizacionTest {

    @Test
    fun permisosSegunLaVersionDeAndroid() {
        val ubicacion = listOf("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION")
        assertEquals(ubicacion, permisosNearby(30))
        assertTrue("android.permission.BLUETOOTH_SCAN" in permisosNearby(31))
        assertFalse("android.permission.NEARBY_WIFI_DEVICES" in permisosNearby(32))
        assertTrue("android.permission.NEARBY_WIFI_DEVICES" in permisosNearby(33))
        assertFalse(SincronizacionWifi.PERMISO_RED_LOCAL in permisosNearby(36))
        // La ubicación se pide en todas las versiones: sin ella Nearby no empieza (8034) ni en Android 13 o posterior.
        // La red local de Android 17 se pide aparte: emparejar por Bluetooth no depende de ella.
        for (sdk in 30..37) assertTrue(sdk.toString(), permisosNearby(sdk).containsAll(ubicacion))
        assertEquals(
            ubicacion + listOf(
                "android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_ADVERTISE", "android.permission.BLUETOOTH_CONNECT",
                "android.permission.NEARBY_WIFI_DEVICES",
            ),
            permisosNearby(37),
        )
        assertEquals(listOf(SincronizacionWifi.PERMISO_RED_LOCAL), permisosOpcionales(37))
        assertEquals(emptyList<String>(), permisosOpcionales(36))
    }

    @Test
    fun conLaUbicacionAproximadaNoSeExigeLaPrecisa() {
        val fina = "android.permission.ACCESS_FINE_LOCATION"
        val aproximada = "android.permission.ACCESS_COARSE_LOCATION"
        val scan = "android.permission.BLUETOOTH_SCAN"
        // Eligió «aproximada»: Android no vuelve a ofrecer la precisa, así que no cuenta como que falta.
        assertEquals(listOf(scan), sinPrecisaSiHayAproximada(listOf(fina, scan)))
        // Sin ninguna de las dos, se piden las dos.
        assertEquals(listOf(fina, aproximada, scan), sinPrecisaSiHayAproximada(listOf(fina, aproximada, scan)))
        assertEquals(emptyList<String>(), sinPrecisaSiHayAproximada(emptyList()))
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
        // La app que se publica sigue con el nombre de siempre; la de pruebas (otro paquete) tiene otro y no la encuentra.
        assertEquals(nombre, SincronizacionWifi.nombreServicio("movil-a", clave, 100, ConexionNearby.PAQUETE_PUBLICADO))
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(ByteArray(32) { it.toByte() }, "HmacSHA256"))
        val deSiempre = "cc-" + mac.doFinal("cartera-conjunta nsd v2|movil-a|100".toByteArray()).take(8).joinToString("") { "%02x".format(it) }
        assertEquals(deSiempre, nombre)
        assertNotEquals(nombre, SincronizacionWifi.nombreServicio("movil-a", clave, 100, "${ConexionNearby.PAQUETE_PUBLICADO}.prueba"))
        assertNotEquals(
            SincronizacionWifi.nombrePresencia("movil-a", clave, 100),
            SincronizacionWifi.nombrePresencia("movil-a", clave, 100, "${ConexionNearby.PAQUETE_PUBLICADO}.prueba"),
        )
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
    fun enCadaTurnoSeBuscanHastaLaMismaHoraYQuienLlegaTardeNoBusca() {
        val periodo = TrabajoWifi.PERIODO_MS
        val ventana = SincronizacionWifi.VENTANA_MS
        val turno = 10 * periodo
        // Empiece cada móvil cuando empiece, los dos buscan hasta la misma hora.
        assertEquals(turno + ventana, TrabajoWifi.finDelTurno(turno))
        assertEquals(turno + ventana, TrabajoWifi.finDelTurno(turno + 45_000))
        assertEquals(turno + ventana, TrabajoWifi.finDelTurno(turno + ventana - TrabajoWifi.MINIMO_UTIL_MS))
        // Si Android la retrasa (móvil en reposo), ya no merece la pena: el otro no estaría.
        assertNull(TrabajoWifi.finDelTurno(turno + ventana - TrabajoWifi.MINIMO_UTIL_MS + 1))
        assertNull(TrabajoWifi.finDelTurno(turno + ventana + 1))
        assertNull(TrabajoWifi.finDelTurno(turno + periodo / 2))
        assertNull(TrabajoWifi.finDelTurno(turno + periodo - 1))
        // Y el turno siguiente vuelve a empezar.
        assertEquals(turno + periodo + ventana, TrabajoWifi.finDelTurno(TrabajoWifi.proximoTurno(turno + 5)))
    }

    @Test
    fun laPresenciaEsOtroNombreQueSoloSabeCalcularElOtroMovil() {
        val clave = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
        val otra = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 7 })
        val presencia = SincronizacionWifi.nombrePresencia("movil-a", clave, 100)
        assertEquals(presencia, SincronizacionWifi.nombrePresencia("movil-a", clave, 100))
        // No es el nombre con el que el mismo móvil anunciaría su puerto, ni el de otro móvil, turno o clave.
        assertNotEquals(presencia, SincronizacionWifi.nombreServicio("movil-a", clave, 100))
        assertNotEquals(presencia, SincronizacionWifi.nombrePresencia("movil-b", clave, 100))
        assertNotEquals(presencia, SincronizacionWifi.nombrePresencia("movil-a", clave, 101))
        assertNotEquals(presencia, SincronizacionWifi.nombrePresencia("movil-a", otra, 100))
        assertFalse(presencia.contains("movil"))
        assertTrue(presencia.length <= 63)
        // Si Android lo anuncia con un número detrás por haber otro igual en la red, se reconoce igual.
        assertEquals(presencia, SincronizacionWifi.sinSufijo("$presencia (2)"))
        assertEquals(presencia, SincronizacionWifi.sinSufijo(presencia))
        assertNotEquals(presencia, SincronizacionWifi.sinSufijo("$presencia (dos)"))
    }

    @Test
    fun alConectarSePrefiereLaIpv4DeLaRedLocal() {
        fun ip(texto: String) = InetAddress.getByName(texto)
        val v4 = ip("192.168.1.20")
        val v6 = ip("fe80::1")
        val pista = "192.168.1.33".toByteArray()
        // Una IPv4 privada de las que da la red, antes que nada.
        assertEquals(v4, SincronizacionWifi.elegirDireccion(listOf(v6, v4), pista))
        // Si la red solo da la IPv6 del móvil, la IPv4 que él escribió en su anuncio (ahí escucha el puerto).
        assertEquals(ip("192.168.1.33"), SincronizacionWifi.elegirDireccion(listOf(v6), pista))
        // Sin pista, lo que haya, si es de la red local.
        assertEquals(v6, SincronizacionWifi.elegirDireccion(listOf(v6), null))
        assertNull(SincronizacionWifi.elegirDireccion(listOf(ip("8.8.8.8")), null))
        assertNull(SincronizacionWifi.elegirDireccion(emptyList(), null))

        // La pista solo vale si es una IPv4 privada escrita con números: nunca un nombre ni una dirección de internet.
        for (mala in listOf("8.8.8.8", "ejemplo.invalid", "192.168.1", "192.168.1.256", "192.168.1.20.5", "192.168..20", "192.168.1.2x", "", "0192.168.001.020")) {
            assertNull(mala, SincronizacionWifi.direccionEscrita(mala.toByteArray()))
        }
        assertNull(SincronizacionWifi.direccionEscrita(null))
        assertEquals(ip("10.0.0.5"), SincronizacionWifi.direccionEscrita("10.0.0.5".toByteArray()))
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

    /** Lo último que se dice (que el código no coincide) llega aunque se haya cruzado con algo del otro. */
    @Test
    fun esperarCierreNoSeConformaConOtroMensaje() {
        val (a, b) = CanalEnCola.par(maximo = 8)
        b.enviar(byteArrayOf(1))
        val hilo = kotlin.concurrent.thread {
            Thread.sleep(300)
            a.cerrar()
        }
        val desde = System.nanoTime()
        a.esperarCierre(5_000)
        val ms = (System.nanoTime() - desde) / 1_000_000
        assertTrue("ha esperado $ms ms", ms in 200..4_000)
        hilo.join()
        assertThrows(IOException::class.java) { a.recibir() }
    }

    @Test
    fun loDesmesuradoQueLlegaCortaLaConexionEnVezDeLlenarLaMemoria() {
        val grande = CanalEnCola({ }, maximo = 8, esperaMs = 200)
        grande.entregar(ByteArray(8))
        grande.entregar(ByteArray(9))
        assertEquals(8, grande.recibir().size)
        assertThrows(IOException::class.java) { grande.recibir() }

        val muchos = CanalEnCola({ }, maximo = 8, esperaMs = 200)
        repeat(CanalEnCola.MAXIMO_EN_COLA + 50) { muchos.entregar(byteArrayOf(1)) }
        repeat(CanalEnCola.MAXIMO_EN_COLA) { muchos.recibir() }
        assertThrows(IOException::class.java) { muchos.recibir() }
    }

    @Test
    fun cadaFalloTieneSuTexto() {
        assertEquals(MotivoFallo.NO_COINCIDE, ControladorNearby.motivo(ErrorSincronizacion.Cancelado(), dijoQueNo = true))
        assertEquals(MotivoFallo.CANCELADO_OTRO, ControladorNearby.motivo(ErrorSincronizacion.Cancelado(), dijoQueNo = false))
        assertEquals(MotivoFallo.NO_EMPAREJADO, ControladorNearby.motivo(ErrorSincronizacion.AutenticacionFallida(), false))
        assertEquals(MotivoFallo.VERSION, ControladorNearby.motivo(EsquemaDistinto(), false))
        assertEquals(MotivoFallo.VERSION, ControladorNearby.motivo(ErrorSincronizacion.VersionDistinta(10, 11, "1.0.130"), false))
        assertEquals(MotivoFallo.RELOJ, ControladorNearby.motivo(ErrorSincronizacion.RelojMalPuesto(), false))
        assertEquals(MotivoFallo.CONEXION, ControladorNearby.motivo(IOException("x"), false))
        assertEquals("red", Sincronizador.tipoDeFallo(IOException("192.168.1.20")))
    }

    @Test
    fun siNearbyNoEmpiezaSeDicePorQue() {
        // Los códigos de ConnectionsStatusCodes: la ubicación apagada, el Bluetooth y los permisos que faltan.
        assertEquals(MotivoFallo.UBICACION_APAGADA, ControladorNearby.motivoAlEmpezar(8025))
        // El 8007 llega con el Bluetooth encendido (apagado se ve antes de empezar): es que no responde.
        assertEquals(MotivoFallo.BLUETOOTH_ERROR, ControladorNearby.motivoAlEmpezar(8007))
        for (codigo in listOf(8029, 8030, 8031, 8032, 8033, 8034, 8036, 8037, 8038, 8039)) {
            assertEquals(codigo.toString(), MotivoFallo.SIN_PERMISO, ControladorNearby.motivoAlEmpezar(codigo))
        }
        // Otra app con Nearby en marcha, y los servicios de Google Play que faltan o piden actualizarse.
        assertEquals(MotivoFallo.OTRA_APP, ControladorNearby.motivoAlEmpezar(8050))
        for (codigo in listOf(1, 2, 3, 9, 17, 18)) {
            assertEquals(codigo.toString(), MotivoFallo.GOOGLE_PLAY, ControladorNearby.motivoAlEmpezar(codigo))
        }
        // Lo que falla dentro de Google, o que no conteste, no es un permiso: no se manda a nadie a los ajustes de la app.
        for (codigo in listOf(7, 8, 13, 14, 15, null)) {
            assertEquals(codigo.toString(), MotivoFallo.FALLO_GOOGLE, ControladorNearby.motivoAlEmpezar(codigo))
        }
        assertEquals(MotivoFallo.NEARBY, ControladorNearby.motivoAlEmpezar(8009))
        // El código llega dentro de la excepción de Play Services, a veces envuelto.
        val api = com.google.android.gms.common.api.ApiException(com.google.android.gms.common.api.Status(8032))
        assertEquals(8032, ConexionNearby.codigoDe(api))
        assertEquals(8032, ConexionNearby.codigoDe(java.util.concurrent.ExecutionException(api)))
        assertEquals(null, ConexionNearby.codigoDe(IOException("x")))
    }
}
