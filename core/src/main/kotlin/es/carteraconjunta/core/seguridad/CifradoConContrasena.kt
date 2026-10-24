package es.carteraconjunta.core.seguridad

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** La contraseña no es la del archivo: su comprobante no coincide. */
class ContrasenaIncorrecta : Exception("Contraseña incorrecta")

/** La contraseña es la buena, pero el archivo está cortado o dañado: AES-GCM no lo abre. */
class ArchivoDanado : Exception("Archivo cortado o dañado")

/**
 * Cifra un archivo con una contraseña, para las copias de los datos que se guardan fuera del móvil. Solo lo que traen
 * Java y Android: de la contraseña sale una clave maestra con PBKDF2 (HMAC-SHA256, sal aleatoria de 16 bytes y
 * [ITERACIONES] vueltas) y de ella, con HMAC-SHA256 y una etiqueta distinta para cada una, la clave de AES-256-GCM (IV
 * aleatorio de 12 bytes, etiqueta de 128 bits, que además detecta cualquier cambio) y un comprobante de la contraseña.
 *
 * El comprobante deja distinguir «esa contraseña no es» de «el archivo está cortado», que AES-GCM solo no distingue: una
 * copia a medio subir a la nube no hace creer que la contraseña está mal. No se lo pone más fácil a quien pruebe
 * contraseñas: cada intento le cuesta las mismas vueltas de PBKDF2 que con la etiqueta de AES-GCM.
 *
 * Formato: [CABECERA] (8 bytes), las vueltas (4), la sal (16), el comprobante (16), el IV (12) y el texto cifrado con su
 * etiqueta. Todo lo que va antes del IV va autenticado: cambiarlo hace que no se abra. La contraseña no se guarda en
 * ningún sitio.
 */
object CifradoConContrasena {

    /** Lo primero del archivo: dice que es una copia de Cartera conjunta con contraseña, versión 1. */
    val CABECERA: ByteArray = "CCCIFR01".toByteArray(Charsets.US_ASCII)

    /** Las vueltas de PBKDF2: lo que recomienda OWASP para HMAC-SHA256. En un móvil tarda alrededor de un segundo. */
    const val ITERACIONES = 600_000

    /** Lo que se acepta al leer: menos sería débil y más, un archivo hecho para colgar la app. */
    private val VUELTAS_VALIDAS = 100_000..5_000_000

    private const val SAL_BYTES = 16
    private const val COMPROBANTE_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BYTES = 16
    private const val CLAVE_BITS = 256
    private const val DERIVACION = "PBKDF2WithHmacSHA256"
    private const val HMAC = "HmacSHA256"
    private const val TRANSFORMACION = "AES/GCM/NoPadding"

    /** Lo que va autenticado delante del IV: cabecera, vueltas, sal y comprobante. */
    private val AUTENTICADO = CABECERA.size + 4 + SAL_BYTES + COMPROBANTE_BYTES

    private val ETIQUETA_CIFRAR = "cartera-conjunta copia: cifrar".toByteArray(Charsets.US_ASCII)
    private val ETIQUETA_COMPROBAR = "cartera-conjunta copia: comprobar".toByteArray(Charsets.US_ASCII)

    private val aleatorio = SecureRandom()

    /** Si [inicio] (los primeros bytes de un archivo) es el de un archivo cifrado con [cifrar]. */
    fun esCifrado(inicio: ByteArray): Boolean =
        inicio.size >= CABECERA.size && CABECERA.indices.all { inicio[it] == CABECERA[it] }

    /** [datos] cifrados con [contrasena]. No cambia [contrasena]: quien llama la borra cuando ya no le hace falta. */
    fun cifrar(datos: ByteArray, contrasena: CharArray, iteraciones: Int = ITERACIONES): ByteArray {
        require(iteraciones in VUELTAS_VALIDAS) { "Vueltas fuera de rango" }
        val sal = ByteArray(SAL_BYTES).also(aleatorio::nextBytes)
        val iv = ByteArray(IV_BYTES).also(aleatorio::nextBytes)
        val claves = Claves.de(contrasena, sal, iteraciones)
        try {
            val cabecera = ByteBuffer.allocate(AUTENTICADO).put(CABECERA).putInt(iteraciones).put(sal).put(claves.comprobante).array()
            val cipher = Cipher.getInstance(TRANSFORMACION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(claves.aes, "AES"), GCMParameterSpec(TAG_BYTES * 8, iv))
            cipher.updateAAD(cabecera)
            return cabecera + iv + cipher.doFinal(datos)
        } finally {
            claves.borrar()
        }
    }

    /**
     * Los datos de [cifrado] con [contrasena]. Lanza [ContrasenaIncorrecta] si la contraseña no es la suya,
     * [ArchivoDanado] si lo es pero el archivo está cortado o cambiado, e [IllegalArgumentException] si no es un archivo
     * de [cifrar] (o se cortó dentro de lo que va antes del texto cifrado).
     */
    fun descifrar(cifrado: ByteArray, contrasena: CharArray): ByteArray {
        require(esCifrado(cifrado) && cifrado.size >= AUTENTICADO + IV_BYTES) { "No es una copia cifrada" }
        val buffer = ByteBuffer.wrap(cifrado, CABECERA.size, AUTENTICADO - CABECERA.size)
        val iteraciones = buffer.int
        require(iteraciones in VUELTAS_VALIDAS) { "Vueltas fuera de rango" }
        val sal = ByteArray(SAL_BYTES).also { buffer.get(it) }
        val comprobante = ByteArray(COMPROBANTE_BYTES).also { buffer.get(it) }
        val claves = Claves.de(contrasena, sal, iteraciones)
        try {
            if (!MessageDigest.isEqual(comprobante, claves.comprobante)) throw ContrasenaIncorrecta()
            // La contraseña es la buena: lo que falte o sobre ya es cosa del archivo.
            if (cifrado.size < AUTENTICADO + IV_BYTES + TAG_BYTES) throw ArchivoDanado()
            val cipher = Cipher.getInstance(TRANSFORMACION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(claves.aes, "AES"), GCMParameterSpec(TAG_BYTES * 8, cifrado, AUTENTICADO, IV_BYTES))
            cipher.updateAAD(cifrado, 0, AUTENTICADO)
            return try {
                cipher.doFinal(cifrado, AUTENTICADO + IV_BYTES, cifrado.size - AUTENTICADO - IV_BYTES)
            } catch (e: GeneralSecurityException) {
                throw ArchivoDanado()
            }
        } finally {
            claves.borrar()
        }
    }

    /** La clave de AES y el comprobante que salen de una contraseña; se borran en cuanto se han usado. */
    private class Claves(val aes: ByteArray, val comprobante: ByteArray) {
        fun borrar() {
            aes.fill(0)
            comprobante.fill(0)
        }

        companion object {
            fun de(contrasena: CharArray, sal: ByteArray, iteraciones: Int): Claves {
                val spec = PBEKeySpec(contrasena, sal, iteraciones, CLAVE_BITS)
                val maestra = try {
                    SecretKeyFactory.getInstance(DERIVACION).generateSecret(spec).encoded
                } finally {
                    spec.clearPassword()
                }
                try {
                    val mac = Mac.getInstance(HMAC)
                    mac.init(SecretKeySpec(maestra, HMAC))
                    val aes = mac.doFinal(ETIQUETA_CIFRAR)
                    val entero = mac.doFinal(ETIQUETA_COMPROBAR)
                    val comprobante = entero.copyOf(COMPROBANTE_BYTES).also { entero.fill(0) }
                    return Claves(aes, comprobante)
                } finally {
                    maestra.fill(0)
                }
            }
        }
    }
}
