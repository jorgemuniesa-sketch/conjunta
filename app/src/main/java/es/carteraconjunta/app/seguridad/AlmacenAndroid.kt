package es.carteraconjunta.app.seguridad

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.util.AtomicFile
import es.carteraconjunta.core.seguridad.AlmacenSecretos
import es.carteraconjunta.core.seguridad.CifradorAesGcm
import es.carteraconjunta.core.seguridad.Soporte
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Almacén de secretos del móvil: un archivo en `noBackupFilesDir`, cifrado con una clave AES del Keystore
 * que no se puede extraer. La clave no exige huella en cada uso para que las tareas en segundo plano
 * puedan leer las sesiones de banco; el bloqueo de la app protege la interfaz.
 */
object AlmacenAndroid {

    private const val ALIAS = "conjunta_secretos"

    fun crear(context: Context, origen: () -> String, ahora: () -> Long): AlmacenSecretos {
        val archivo = File(context.noBackupFilesDir, "secretos.bin")
        return AlmacenSecretos(CifradorAesGcm(::claveKeystore, ivPropio = false), SoporteArchivo(archivo, ::borrarClaveKeystore), origen, ahora)
    }

    @Synchronized
    private fun claveKeystore(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generador.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generador.generateKey()
    }

    /**
     * Quita la clave del Keystore al descartar los secretos: si la estropeada es ella, sin esto el siguiente guardado
     * volvería a fallar para siempre. Se crea otra al guardar. Si no se deja borrar, no pasa nada: ya no cifra nada.
     */
    @Synchronized
    private fun borrarClaveKeystore() {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }
}

private class SoporteArchivo(archivo: File, private val alBorrar: () -> Unit) : Soporte {
    private val atomico = AtomicFile(archivo)

    override fun leer(): ByteArray? = try {
        atomico.readFully()
    } catch (e: FileNotFoundException) {
        null
    }

    override fun escribir(datos: ByteArray) {
        val salida = atomico.startWrite()
        try {
            salida.write(datos)
            atomico.finishWrite(salida)
        } catch (e: Exception) {
            atomico.failWrite(salida)
            throw e
        }
    }

    override fun borrar() {
        atomico.delete()
        alBorrar()
    }
}
