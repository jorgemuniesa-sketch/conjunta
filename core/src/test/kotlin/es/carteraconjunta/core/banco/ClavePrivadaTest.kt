package es.carteraconjunta.core.banco

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.util.Base64

class ClavePrivadaTest {

    private fun pem(tipo: String, der: ByteArray) =
        "-----BEGIN $tipo-----\r\n" +
            Base64.getMimeEncoder(64, "\r\n".toByteArray()).encodeToString(der) +
            "\r\n-----END $tipo-----\r\n"

    private val par by lazy { KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair() }

    /** El PKCS#1 es el OCTET STRING final del PKCS#8 que genera Java. */
    private fun pkcs1(pkcs8: ByteArray): ByteArray {
        var i = 0
        fun longitud(): Int {
            val b = pkcs8[i++].toInt() and 0xff
            if (b < 0x80) return b
            var n = 0
            repeat(b and 0x7f) { n = (n shl 8) or (pkcs8[i++].toInt() and 0xff) }
            return n
        }
        i++; longitud() // SEQUENCE exterior
        fun saltar() { i++; val n = longitud(); i += n }
        saltar() // INTEGER versión
        saltar() // SEQUENCE algoritmo
        check(pkcs8[i++].toInt() == 0x04)
        val n = longitud()
        return pkcs8.copyOfRange(i, i + n)
    }

    @Test
    fun aceptaPkcs8ComoElQueDescargaEnableBanking() {
        val clave = ClavePrivada.dePem("texto antes\n" + pem("PRIVATE KEY", par.private.encoded) + "después")
        assertArrayEquals(par.private.encoded, clave.aJava().encoded)
    }

    @Test
    fun convierteBeginRsaPrivateKey() {
        val clave = ClavePrivada.dePem(pem("RSA PRIVATE KEY", pkcs1(par.private.encoded)))
        assertArrayEquals(par.private.encoded, clave.aJava().encoded)
    }

    @Test
    fun mensajesClarosConArchivosEquivocados() {
        fun mensaje(texto: String) = assertThrows(ClaveNoValida::class.java) { ClavePrivada.dePem(texto) }.message!!
        assertTrue(mensaje("").contains("vacío"))
        assertTrue(mensaje("hola").contains("Eso no es una clave"))
        assertTrue(mensaje(pem("PUBLIC KEY", par.public.encoded)).contains("parte pública"))
        assertTrue(mensaje(pem("ENCRYPTED PRIVATE KEY", byteArrayOf(1, 2))).contains("contraseña"))
        assertTrue(mensaje(pem("PRIVATE KEY", byteArrayOf(1, 2, 3))).contains("no hay ninguna clave que sirva"))
    }

    @Test
    fun rechazaClavesCortas() {
        val corta = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
        val e = assertThrows(ClaveNoValida::class.java) { ClavePrivada.dePem(pem("PRIVATE KEY", corta.private.encoded)) }
        assertTrue(e.message!!.contains("1024"))
    }

    @Test
    fun noMuestraLaClave() {
        val clave = ClavePrivada.dePem(pem("PRIVATE KEY", par.private.encoded))
        assertEquals("ClavePrivada(oculta)", clave.toString())
        assertFalse("$clave".contains(clave.pkcs8Base64.take(20)))
    }

    @Test
    fun appIdDelNombreDelArchivo() {
        assertEquals(
            "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
            ClavePrivada.appIdDeNombreArchivo("Download/AAAAAAAA-bbbb-cccc-dddd-eeeeeeeeeeee.pem"),
        )
        assertNull(ClavePrivada.appIdDeNombreArchivo("clave.pem"))
        assertNull(ClavePrivada.appIdDeNombreArchivo(null))
        assertTrue(ClavePrivada.esAppIdValido(" aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee "))
        assertFalse(ClavePrivada.esAppIdValido("123"))
    }
}
