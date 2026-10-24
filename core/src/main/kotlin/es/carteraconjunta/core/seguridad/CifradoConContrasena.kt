package es.carteraconjunta.core.seguridad

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** La contraseña no abre el archivo: no es la suya, o el archivo está dañado (AES-GCM no distingue una cosa de otra). */
class ContrasenaIncorrecta : Exception("Contraseña incorrecta o archivo dañado")

/**
 * Cifra un archivo con una contraseña, para las copias de los datos que se guardan fuera del móvil. Solo lo que traen
 * Java y Android: la clave sale de la contraseña con PBKDF2 (HMAC-SHA256, sal aleatoria de 16 bytes y [ITERACIONES]
 * vueltas) y cifra con AES-256-GCM (IV aleatorio de 12 bytes, etiqueta de 128 bits), que además detecta cualquier cambio.
 *
 * Formato: [CABECERA] (8 bytes), las vueltas (4 bytes), la sal, el IV y el texto cifrado con su etiqueta. La cabecera, las
 * vueltas y la sal van autenticadas: cambiarlas hace que no se abra. La contraseña nunca se guarda en ningún sitio.
 */
object CifradoConContrasena {

    /** Lo primero del archivo: dice que es una copia de Cartera conjunta con contraseña, versión 1. */
    val CABECERA: ByteArray = "CCCIFR01".toByteArray(Charsets.US_ASCII)

    /** Las vueltas de PBKDF2: lo que recomienda OWASP para HMAC-SHA256. En un móvil tarda alrededor de un segundo. */
    const val ITERACIONES = 600_000

    /** Lo que se acepta al leer: menos sería débil y más, un archivo hecho para colgar la app. */
    private val VUELTAS_VALIDAS = 100_000..5_000_000

    private const val SAL_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val CLAVE_BITS = 256
    private const val DERIVACION = "PBKDF2WithHmacSHA256"
    private const val TRANSFORMACION = "AES/GCM/NoPadding"

    private val aleatorio = SecureRandom()

    /** Si [inicio] (los primeros bytes de un archivo) es el de un archivo cifrado con [cifrar]. */
    fun esCifrado(inicio: ByteArray): Boolean =
        inicio.size >= CABECERA.size && CABECERA.indices.all { inicio[it] == CABECERA[it] }

    /** [datos] cifrados con [contrasena]. No cambia [contrasena]: quien llama la borra cuando ya no le hace falta. */
    fun cifrar(datos: ByteArray, contrasena: CharArray, iteraciones: Int = ITERACIONES): ByteArray {
        require(iteraciones in VUELTAS_VALIDAS) { "Vueltas fuera de rango" }
        val sal = ByteArray(SAL_BYTES).also(aleatorio::nextBytes)
        val iv = ByteArray(IV_BYTES).also(aleatorio::nextBytes)
        val cabecera = ByteBuffer.allocate(CABECERA.size + 4 + SAL_BYTES).put(CABECERA).putInt(iteraciones).put(sal).array()
        val cipher = Cipher.getInstance(TRANSFORMACION)
        cipher.init(Cipher.ENCRYPT_MODE, clave(contrasena, sal, iteraciones), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(cabecera)
        return cabecera + iv + cipher.doFinal(datos)
    }

    /**
     * Los datos de [cifrado] con [contrasena]. Lanza [ContrasenaIncorrecta] si la contraseña no lo abre o el archivo está
     * dañado, e [IllegalArgumentException] si no es un archivo de [cifrar].
     */
    fun descifrar(cifrado: ByteArray, contrasena: CharArray): ByteArray {
        val largoCabecera = CABECERA.size + 4 + SAL_BYTES
        require(esCifrado(cifrado) && cifrado.size > largoCabecera + IV_BYTES) { "No es una copia cifrada" }
        val buffer = ByteBuffer.wrap(cifrado, CABECERA.size, 4 + SAL_BYTES)
        val iteraciones = buffer.int
        require(iteraciones in VUELTAS_VALIDAS) { "Vueltas fuera de rango" }
        val sal = ByteArray(SAL_BYTES).also { buffer.get(it) }
        val cipher = Cipher.getInstance(TRANSFORMACION)
        cipher.init(Cipher.DECRYPT_MODE, clave(contrasena, sal, iteraciones), GCMParameterSpec(TAG_BITS, cifrado, largoCabecera, IV_BYTES))
        cipher.updateAAD(cifrado, 0, largoCabecera)
        return try {
            cipher.doFinal(cifrado, largoCabecera + IV_BYTES, cifrado.size - largoCabecera - IV_BYTES)
        } catch (e: GeneralSecurityException) {
            throw ContrasenaIncorrecta()
        }
    }

    private fun clave(contrasena: CharArray, sal: ByteArray, iteraciones: Int): SecretKeySpec {
        val spec = PBEKeySpec(contrasena, sal, iteraciones, CLAVE_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance(DERIVACION).generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES").also { bytes.fill(0) }
        } finally {
            spec.clearPassword()
        }
    }
}
