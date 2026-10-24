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

    /** Con las vueltas mínimas, para que las pruebas vayan rápidas. */
    private fun cifrado() = CifradoConContrasena.cifrar(datos, contrasena, iteraciones = 100_000)

    @Test
    fun idaYVuelta() {
        val cifrado = CifradoConContrasena.cifrar(datos, contrasena)
        assertTrue(CifradoConContrasena.esCifrado(cifrado))
        assertArrayEquals(datos, CifradoConContrasena.descifrar(cifrado, contrasena))
        // No se lee nada de lo de dentro y la contraseña que se pasa no se toca.
        assertFalse(String(cifrado, Charsets.ISO_8859_1).contains("inventados"))
        assertEquals("pino y salvia 2026", String(contrasena))
        // Contraseña con letras españolas: se abre con la misma, escrita otra vez.
        val conEnes = CifradoConContrasena.cifrar(datos, "año de la cigüeña".toCharArray(), iteraciones = 100_000)
        assertArrayEquals(datos, CifradoConContrasena.descifrar(conEnes, "año de la cigüeña".toCharArray()))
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
        assertThrows(ContrasenaIncorrecta::class.java) { CifradoConContrasena.descifrar(cifrado(), "pino y salvia 2025".toCharArray()) }
    }

    @Test
    fun cortadoConLaContrasenaBuenaEsUnArchivoDanadoNoOtraContrasena() {
        // Caso: la copia se subió a medias a la nube. Con su contraseña, se dice que el archivo está cortado: si se dijera
        // que la contraseña no es, se seguiría probando otras.
        val cifrado = cifrado()
        for (largo in listOf(cifrado.size - 1, cifrado.size - 20, 56, 60)) {
            assertThrows(ArchivoDanado::class.java) { CifradoConContrasena.descifrar(cifrado.copyOf(largo), contrasena) }
        }
        // Con otra contraseña, aunque esté cortado, lo que se sabe es que la contraseña no es.
        assertThrows(ContrasenaIncorrecta::class.java) { CifradoConContrasena.descifrar(cifrado.copyOf(60), "otra cualquiera".toCharArray()) }
        // Y con algo de más al final, tampoco se abre.
        assertThrows(ArchivoDanado::class.java) { CifradoConContrasena.descifrar(cifrado + byteArrayOf(0), contrasena) }
    }

    @Test
    fun unCambioEnCualquierParteNoSeAbre() {
        val cifrado = cifrado()
        // Un byte de la sal o del comprobante (autenticados: con ellos cambia lo que sale de la contraseña) se toma por
        // otra contraseña; uno del IV o del texto cifrado, por un archivo dañado.
        for (i in listOf(14, 30)) {
            val tocado = cifrado.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(ContrasenaIncorrecta::class.java) { CifradoConContrasena.descifrar(tocado, contrasena) }
        }
        for (i in listOf(46, 60, cifrado.size - 1)) {
            val tocado = cifrado.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(ArchivoDanado::class.java) { CifradoConContrasena.descifrar(tocado, contrasena) }
        }
        // Cambiar las vueltas (a otras válidas) tampoco lo abre.
        val vueltas = cifrado.copyOf().also { ByteBuffer.wrap(it, 8, 4).putInt(100_001) }
        assertThrows(ContrasenaIncorrecta::class.java) { CifradoConContrasena.descifrar(vueltas, contrasena) }
    }

    @Test
    fun loQueNoEsUnaCopiaCifradaSeRechaza() {
        assertFalse(CifradoConContrasena.esCifrado("PK\u0003\u0004".toByteArray()))
        assertFalse(CifradoConContrasena.esCifrado(ByteArray(3)))
        assertThrows(IllegalArgumentException::class.java) { CifradoConContrasena.descifrar(datos, contrasena) }
        // Cortado antes de acabar lo que va delante del texto cifrado.
        val cortado = cifrado().copyOf(30)
        assertThrows(IllegalArgumentException::class.java) { CifradoConContrasena.descifrar(cortado, contrasena) }
        // Unas vueltas desorbitadas no cuelgan la app: se rechazan antes de derivar nada.
        val colgar = cifrado().also { ByteBuffer.wrap(it, 8, 4).putInt(Int.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { CifradoConContrasena.descifrar(colgar, contrasena) }
    }
}
