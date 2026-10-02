package es.carteraconjunta.core.sincronizacion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey

class CriptoTest {

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test
    fun hkdfCumpleElVectorDePruebaUnoDeLaRfc5869() {
        val okm = Cripto.hkdf(
            ikm = hex("0b".repeat(22)),
            sal = hex("000102030405060708090a0b0c"),
            info = hex("f0f1f2f3f4f5f6f7f8f9"),
            longitud = 42,
        )
        assertArrayEquals(hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"), okm)
    }

    @Test
    fun hkdfCumpleElVectorDePruebaTresDeLaRfc5869SinSal() {
        val okm = Cripto.hkdf(ikm = hex("0b".repeat(22)), sal = ByteArray(0), info = ByteArray(0), longitud = 42)
        assertArrayEquals(hex("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8"), okm)
    }

    @Test
    fun enmarcarNoEsAmbiguo() {
        val uno = Cripto.enmarcar("ab".toByteArray(), "c".toByteArray())
        val otro = Cripto.enmarcar("a".toByteArray(), "bc".toByteArray())
        assertFalse(uno.contentEquals(otro))
    }

    @Test
    fun ecdhDaElMismoSecretoEnLosDosLados() {
        val aleatorio = SecureRandom()
        val a = Cripto.generarParEc(aleatorio)
        val b = Cripto.generarParEc(aleatorio)
        val pubB = Cripto.leerPublica(b.public.encoded, a.public as ECPublicKey)
        val pubA = Cripto.leerPublica(a.public.encoded, b.public as ECPublicKey)
        assertArrayEquals(Cripto.secretoCompartido(a.private, pubB), Cripto.secretoCompartido(b.private, pubA))
    }

    @Test
    fun rechazaUnPuntoFueraDeLaCurva() {
        val aleatorio = SecureRandom()
        val propia = Cripto.generarParEc(aleatorio).public as ECPublicKey
        val ajena = Cripto.generarParEc(aleatorio).public.encoded
        // En X.509 los últimos 32 bytes son la coordenada y: cambiar uno saca el punto de la curva.
        ajena[ajena.size - 1] = (ajena[ajena.size - 1] + 1).toByte()
        assertThrows(ErrorSincronizacion.MensajeManipulado::class.java) { Cripto.leerPublica(ajena, propia) }
        assertThrows(ErrorSincronizacion.MensajeManipulado::class.java) { Cripto.leerPublica(ByteArray(10), propia) }
    }

    @Test
    fun seisCifrasSiempreTieneSeisCifras() {
        assertEquals("000000", Cripto.seisCifras(ByteArray(8)))
        repeat(200) {
            val codigo = Cripto.seisCifras(Cripto.aleatorios(8, SecureRandom()))
            assertTrue(codigo.length == 6 && codigo.all(Char::isDigit))
        }
    }

    @Test
    fun idMovilNuevoEsValido() {
        val id = IdMovil.nuevo()
        assertTrue(IdMovil.valido(id))
        assertFalse(IdMovil.valido(""))
        assertFalse(IdMovil.valido("con espacio"))
    }

    @Test
    fun claveDeEmparejamientoIlegibleNoMuestraElTexto() {
        val error = assertThrows(IllegalArgumentException::class.java) { ClaveEmparejamiento.deBase64("no-es-base64-%%%") }
        assertFalse(error.message!!.contains("%%%"))
    }
}
