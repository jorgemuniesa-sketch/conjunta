package es.carteraconjunta.core.seguridad

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.sincronizacion.IdMovil
import es.carteraconjunta.core.sincronizacion.Secreto
import es.carteraconjunta.core.sincronizacion.Union
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.util.Base64
import javax.crypto.KeyGenerator

class AlmacenSecretosTest {

    private class Memoria : Soporte {
        var datos: ByteArray? = null
        override fun leer() = datos
        override fun escribir(datos: ByteArray) { this.datos = datos }
        override fun borrar() { datos = null }
    }

    private val claveAes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val soporte = Memoria()
    private fun almacen(clave: javax.crypto.SecretKey = claveAes) = AlmacenSecretos(CifradorAesGcm({ clave }), soporte)

    private val pem: String by lazy {
        val par = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        "-----BEGIN PRIVATE KEY-----\n" +
            Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(par.private.encoded) +
            "\n-----END PRIVATE KEY-----\n"
    }

    @Test
    fun guardaYLeeEntreInstancias() {
        almacen().guardar("a", "uno")
        assertEquals("uno", almacen().leer("a"))
    }

    @Test
    fun loGuardadoNoSeVeEnClaro() {
        val secreto = "token-muy-secreto-123"
        almacen().guardar("eodhd.token", secreto)
        val bruto = soporte.datos!!
        assertFalse(String(bruto, Charsets.ISO_8859_1).contains(secreto))
        assertFalse(String(bruto, Charsets.ISO_8859_1).contains("eodhd"))
    }

    @Test
    fun conOtraClaveNoSePuedeLeerYNoFiltraDetalles() {
        almacen().guardar("a", "uno")
        val otra = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val error = assertThrows(SecretosIlegibles::class.java) { almacen(otra).leer("a") }
        assertNull(error.cause)
    }

    /** El Keystore falla a veces un instante: eso no es haber perdido las claves. */
    @Test
    fun unFalloPasajeroAlAbrirNoDaLasClavesPorPerdidas() {
        almacen().guardar("a", "uno")
        val bueno = CifradorAesGcm({ claveAes })
        var fallosQueQuedan = 1
        val inestable = object : Cifrador {
            override fun cifrar(datos: ByteArray) = bueno.cifrar(datos)
            override fun descifrar(cifrado: ByteArray): ByteArray {
                if (fallosQueQuedan-- > 0) throw java.security.ProviderException("ocupado")
                return bueno.descifrar(cifrado)
            }
        }
        assertEquals("uno", AlmacenSecretos(inestable, soporte, esperaMs = 0).leer("a"))
    }

    @Test
    fun trasDescartarloTodoSePuedeVolverAGuardar() {
        almacen().guardar("a", "uno")
        val otra = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val roto = almacen(otra)
        assertThrows(SecretosIlegibles::class.java) { roto.leer("a") }
        roto.borrarTodo()
        roto.guardar("a", "dos")
        assertEquals("dos", almacen(otra).leer("a"))
    }

    /** Un móvil recién estrenado no se lleva por delante las claves del otro, pero conserva lo que el otro no tenga. */
    @Test
    fun cederDejaLoCompartidoComoLoMasAntiguoYOlvidaLosBorrados() {
        val a = almacen()
        a.guardar(mapOf("eb.p1.pkcs8" to "probada", "eodhd.token" to "x", AlmacenSecretos.LOCAL + "sinc.clave" to "emparejamiento"))
        a.guardar("eodhd.token", null)
        val local = a.leer(AlmacenSecretos.LOCAL + "sinc.clave")
        a.ceder()
        assertEquals(setOf("eb.p1.pkcs8"), a.compartidos().keys)
        assertEquals(0L, a.compartidos().getValue("eb.p1.pkcs8").actualizadoEn)
        assertEquals("probada", almacen().leer("eb.p1.pkcs8"))
        assertEquals(local, almacen().leer(AlmacenSecretos.LOCAL + "sinc.clave"))
    }

    /**
     * Las claves importadas con las primeras versiones de la app no tienen hora (0). Lo cedido pierde también ante ellas, en
     * los dos móviles, y las partes de una misma clave no se mezclan.
     */
    @Test
    fun loCedidoPierdeTambienAnteUnaClaveSinHora() {
        val nuevo = AlmacenSecretos(CifradorAesGcm({ claveAes }), soporte, { "0-movil-nuevo" }, { 9_000L })
        nuevo.guardar(mapOf("eb.p1.app_id" to "app-probada", "eb.p1.pkcs8" to "clave-probada", "eb.p2.pkcs8" to "solo-aqui"))
        nuevo.ceder()
        nuevo.ceder()
        fun EntradaSecreto.aSecreto() = Secreto(valor, actualizadoEn, origen, borrado)
        val suyos = nuevo.compartidos().mapValues { it.value.aSecreto() }
        assertTrue(suyos.values.all { IdMovil.valido(it.origen) })
        val delOtro = mapOf("eb.p1.app_id" to Secreto("app-buena", 0, "f-movil-de-siempre"), "eb.p1.pkcs8" to Secreto("clave-buena", 0, "f-movil-de-siempre"))
        assertEquals(delOtro, Union.unirSecretos(suyos, delOtro))
        // El otro solo se queda con lo que no tenía.
        assertEquals(setOf("eb.p2.pkcs8"), Union.unirSecretos(delOtro, suyos).keys)
    }

    /**
     * El otro móvil borró esa clave hace tiempo y en el nuevo se acaba de importar: ceder ante las claves del otro no es
     * ceder ante un hueco. Se queda aquí y, en la siguiente, también en el otro.
     */
    @Test
    fun loCedidoNoSePierdePorUnBorradoDelOtro() {
        val nuevo = AlmacenSecretos(CifradorAesGcm({ claveAes }), soporte, { "movil-nuevo" }, { 9_000L })
        nuevo.guardar(mapOf("eb.p1.app_id" to "app-nueva", "eb.p1.pkcs8" to "clave-nueva"))
        nuevo.ceder()
        val suyos = nuevo.compartidos().mapValues { (_, e) -> Secreto(e.valor, e.actualizadoEn, e.origen, e.borrado) }
        val borrados = listOf("eb.p1.app_id", "eb.p1.pkcs8").associateWith { Secreto("", 5_000, "movil-de-siempre", borrado = true) }

        val quedan = Union.unirSecretos(suyos, borrados)
        assertEquals(Secreto("app-nueva", 5_001, "movil-nuevo"), quedan["eb.p1.app_id"])
        assertEquals(Secreto("clave-nueva", 5_001, "movil-nuevo"), quedan["eb.p1.pkcs8"])
        // En el otro móvil ganan a su borrado, y repetirlo no cambia nada.
        assertEquals(quedan, Union.unirSecretos(borrados, quedan))
        assertTrue(Union.unirSecretos(quedan, borrados).isEmpty())
        // Lo que no cede sigue como siempre: un borrado más reciente borra.
        val normal = mapOf("eodhd.token" to Secreto("x", 4_000, "movil-nuevo"))
        val borrado = mapOf("eodhd.token" to Secreto("", 5_000, "movil-de-siempre", borrado = true))
        assertEquals(borrado, Union.unirSecretos(normal, borrado))
    }

    @Test
    fun borrarDejaUnaMarcaQueViajaAlOtroMovil() {
        val a = AlmacenSecretos(CifradorAesGcm({ claveAes }), soporte, { "movil-a" }, { 42L })
        a.guardar("a", "uno")
        a.guardar("a", null)
        assertNull(a.leer("a"))
        assertTrue(a.claves().isEmpty())
        val marca = a.compartidos().getValue("a")
        assertTrue(marca.borrado)
        assertEquals("movil-a", marca.origen)
        assertEquals(42L, marca.actualizadoEn)
    }

    @Test
    fun losSecretosLocalesNoSeComparten() {
        val a = almacen()
        a.guardar(mapOf("eodhd.token" to "x", AlmacenSecretos.LOCAL + "emparejamiento" to "y"))
        assertEquals(setOf("eodhd.token"), a.compartidos().keys)
        a.aplicarCompartidos(mapOf(AlmacenSecretos.LOCAL + "emparejamiento" to EntradaSecreto("otra", 9, "b", false)))
        assertEquals("y", a.leer(AlmacenSecretos.LOCAL + "emparejamiento"))
    }

    @Test
    fun aplicaLoQueLlegaDelOtroMovil() {
        val a = almacen()
        a.aplicarCompartidos(mapOf("eodhd.token" to EntradaSecreto("del-otro", 7, "movil-b", false)))
        assertEquals("del-otro", almacen().leer("eodhd.token"))
    }

    @Test
    fun leeElFormatoDeLaFase2() {
        val viejo = """{"eodhd.token":"antiguo"}""".encodeToByteArray()
        soporte.datos = CifradorAesGcm({ claveAes }).cifrar(viejo)
        assertEquals("antiguo", almacen().leer("eodhd.token"))
        assertEquals(0L, almacen().compartidos().getValue("eodhd.token").actualizadoEn)
    }

    @Test
    fun cadaCifradoUsaUnIvDistinto() {
        val c = CifradorAesGcm({ claveAes })
        val x = c.cifrar(byteArrayOf(1, 2, 3))
        val y = c.cifrar(byteArrayOf(1, 2, 3))
        assertFalse(x.contentEquals(y))
        assertArrayEquals(byteArrayOf(1, 2, 3), c.descifrar(x))
    }

    @Test
    fun secretosConNombreYEstadoSinContenido() {
        val s = Secretos(almacen()) { "2026-10-02" }
        val appId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        s.guardarClaveBanco(Persona.P1, appId, ClavePrivada.dePem(pem))

        val estado = s.estadoClaveBanco(Persona.P1)
        assertTrue(estado.presente)
        assertEquals("2026-10-02", estado.desde)
        assertFalse(estado.toString().contains("BEGIN"))
        assertFalse(s.estadoClaveBanco(Persona.P2).presente)
        assertEquals(appId, s.claveBanco(Persona.P1)!!.first)

        s.borrarClaveBanco(Persona.P1)
        assertFalse(s.estadoClaveBanco(Persona.P1).presente)
        assertNull(s.claveBanco(Persona.P1))
    }

    @Test
    fun tokenEodhd() {
        val s = Secretos(almacen()) { "2026-10-02" }
        assertThrows(IllegalArgumentException::class.java) { s.guardarTokenEodhd("con espacios dentro") }
        s.guardarTokenEodhd("  abc123.456  ")
        assertEquals("abc123.456", s.tokenEodhd())
        assertEquals("Secretos(oculto)", s.toString())
        s.borrarTokenEodhd()
        assertFalse(s.estadoEodhd().presente)
    }
}
