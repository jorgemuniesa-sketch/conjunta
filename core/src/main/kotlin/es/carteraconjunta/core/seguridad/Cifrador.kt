package es.carteraconjunta.core.seguridad

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Cifra y descifra bloques. En el móvil la clave vive en el Keystore; en las pruebas, en memoria. */
interface Cifrador {
    fun cifrar(datos: ByteArray): ByteArray
    fun descifrar(cifrado: ByteArray): ByteArray
}

/**
 * AES-GCM con un IV aleatorio de 12 bytes delante del texto cifrado.
 * Con una clave del Keystore, Android genera el IV y no deja elegirlo; por eso [ivPropio] se puede desactivar.
 */
class CifradorAesGcm(
    private val clave: () -> SecretKey,
    private val ivPropio: Boolean = true,
) : Cifrador {

    override fun cifrar(datos: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMACION)
        if (ivPropio) {
            val iv = ByteArray(IV_BYTES).also { aleatorio.nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, clave(), GCMParameterSpec(TAG_BITS, iv))
        } else {
            cipher.init(Cipher.ENCRYPT_MODE, clave())
        }
        val iv = cipher.iv
        check(iv.size == IV_BYTES) { "IV inesperado" }
        return iv + cipher.doFinal(datos)
    }

    override fun descifrar(cifrado: ByteArray): ByteArray {
        require(cifrado.size > IV_BYTES) { "Datos cifrados incompletos" }
        val cipher = Cipher.getInstance(TRANSFORMACION)
        cipher.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(TAG_BITS, cifrado, 0, IV_BYTES))
        return cipher.doFinal(cifrado, IV_BYTES, cifrado.size - IV_BYTES)
    }

    companion object {
        const val TRANSFORMACION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        private val aleatorio = SecureRandom()
    }
}
