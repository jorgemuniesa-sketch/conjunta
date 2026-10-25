package es.carteraconjunta.tester.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * La clave de la API de Anthropic, cifrada con AES-GCM y una llave del Android Keystore que nunca sale del móvil.
 * En las preferencias solo queda el texto cifrado. Nunca se muestra entera ni se escribe en logs.
 */
class AlmacenClave(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("secretos", Context.MODE_PRIVATE)

    fun hay(): Boolean = prefs.contains(CAMPO)

    fun guardar(clave: String) {
        val cifrador = Cipher.getInstance(TRANSFORMACION).apply { init(Cipher.ENCRYPT_MODE, llave()) }
        val cifrado = cifrador.doFinal(clave.trim().toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        prefs.edit { putString(CAMPO, b64.encodeToString(cifrador.iv) + ":" + b64.encodeToString(cifrado)) }
    }

    /** La clave en claro, solo para ponerla en la cabecera de la petición. Null si no hay o no se puede descifrar. */
    fun leer(): String? {
        val guardado = prefs.getString(CAMPO, null) ?: return null
        return try {
            val (iv, datos) = guardado.split(":").let { it[0] to it[1] }
            val b64 = Base64.getDecoder()
            val cifrador = Cipher.getInstance(TRANSFORMACION)
            cifrador.init(Cipher.DECRYPT_MODE, llave(), GCMParameterSpec(128, b64.decode(iv)))
            String(cifrador.doFinal(b64.decode(datos)), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    /** Lo único que se enseña: el principio y los cuatro últimos caracteres. */
    fun mascara(): String? = leer()?.let { mascara(it) }

    fun borrar() {
        prefs.edit { remove(CAMPO) }
        try {
            KeyStore.getInstance(ALMACEN).apply { load(null) }.deleteEntry(ALIAS)
        } catch (_: Exception) {
        }
    }

    private fun llave(): SecretKey {
        val ks = KeyStore.getInstance(ALMACEN).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ALMACEN)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    companion object {
        private const val ALMACEN = "AndroidKeyStore"
        private const val ALIAS = "tester_clave_anthropic"
        private const val TRANSFORMACION = "AES/GCM/NoPadding"
        private const val CAMPO = "clave_anthropic"

        fun mascara(clave: String): String {
            val c = clave.trim()
            if (c.length <= 12) return "••••"
            val inicio = if (c.startsWith("sk-ant-")) "sk-ant-" else ""
            return "$inicio…${c.takeLast(4)}"
        }
    }
}
