package es.carteraconjunta.core.seguridad

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/** El cifrado de las copias con contraseña. Contraseñas y datos inventados. */
class CifradoConContrasenaTest {

    private val datos = "PK… movimientos inventados de Ana y Luis".toByteArray()
    private val contrasena = "pino y salvia 2026".toCharArray()

    @Test
    fun idaYVuelta() {
        val cifrado = CifradoConContrasena.cifrar(datos, contrasena)
        assertTrue(CifradoConContrasena.esCifrado(cifrado))
        assertArrayEquals(datos, CifradoConContrasena.descifrar(cifrado, contrasena))
        // No se lee nada de lo de dentro y la contraseña que se pasa no se toca.
        assertFalse(String(cifrado, Charsets.ISO_8859_1).contains("inventados"))
        assertEquals("pino y salvia 2026", String(contrasena))
    }

    @Test
    fun cadaVezConOtraSalYOtroIv() {
        val una = CifradoConContrasena.cifrar(datos, contrasena)
        val otra = CifradoConContrasena.cifrar(datos, contrasena)
        assertFalse(una.contentEquals(otra))
        // Lleva las vueltas de PBKDF2 que se usaron, tras la cabecera.
        assertEquals(CifradoConContrasena.ITERACIONES, ByteBuffer.wrap(una, 8, 4).int)
    }

    @Test
    fun otraContrasenaNoLoAbre() {
        val cifrado = CifradoConContrasena.cifrar(datos, contrasena)
        assertThrows(ContrasenaIncorrecta::class.java) { CifradoConContrasena.descifrar(cifrado, "pino y salvia 2025".toCharArray()) }
    }

    @Test
    fun unCambioEnCualquierParteNoSeAbre() {
        val cifrado = CifradoConContrasena.cifrar(datos, contrasena, iteraciones = 100_000)
        // Un byte de la sal (autenticada), del IV y del texto cifrado.
        for (i in listOf(14, 30, cifrado.size - 1)) {
            val tocado = cifrado.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(ContrasenaIncorrecta::class.java) { CifradoConContrasena.descifrar(tocado, contrasena) }
        }
        // Cambiar las vueltas (a otras válidas) tampoco.
        val vueltas = cifrado.copyOf().also { ByteBuffer.wrap(it, 8, 4).putInt(100_001) }
        assertThrows(ContrasenaIncorrecta::class.java) { CifradoConContrasena.descifrar(vueltas, contrasena) }
    }

    @Test
    fun loQueNoEsUnaCopiaCifradaSeRechaza() {
        assertFalse(CifradoConContrasena.esCifrado("PK\u0003\u0004".toByteArray()))
        assertFalse(CifradoConContrasena.esCifrado(ByteArray(3)))
        assertThrows(IllegalArgumentException::class.java) { CifradoConContrasena.descifrar(datos, contrasena) }
        // Cortado justo tras la cabecera.
        val cortado = CifradoConContrasena.cifrar(datos, contrasena, iteraciones = 100_000).copyOf(30)
        assertThrows(IllegalArgumentException::class.java) { CifradoConContrasena.descifrar(cortado, contrasena) }
        // Unas vueltas desorbitadas no cuelgan la app: se rechazan antes de derivar nada.
        val colgar = CifradoConContrasena.cifrar(datos, contrasena, iteraciones = 100_000)
            .also { ByteBuffer.wrap(it, 8, 4).putInt(Int.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { CifradoConContrasena.descifrar(colgar, contrasena) }
    }
}
