package es.carteraconjunta.app.notificaciones

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.util.AtomicFile
import es.carteraconjunta.core.notificaciones.Capturas
import es.carteraconjunta.core.seguridad.CifradorAesGcm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Dónde se guardan las notificaciones leídas: un archivo cifrado en el móvil o, en las pruebas, la memoria. */
interface SoporteNotificaciones {
    fun leer(): String?
    fun escribir(texto: String)
}

/**
 * Lo que este móvil guarda de las notificaciones que ha leído ([Capturas]): solo en él, cifrado, fuera de las copias de
 * Android, de las exportaciones y de la sincronización con el otro móvil. Se lee la primera vez que hace falta y cada cambio se escribe entero (son
 * unos pocos cientos de líneas como mucho).
 */
class AlmacenNotificaciones(private val soporte: SoporteNotificaciones) {

    private val estado: MutableStateFlow<Capturas> by lazy { MutableStateFlow(leerGuardado()) }

    /** Lo guardado, y cada cambio. */
    val capturas: StateFlow<Capturas> get() = estado.asStateFlow()

    /** Cambia lo guardado con [cambio] y lo escribe. Devuelve lo que queda guardado. */
    @Synchronized
    fun cambiar(cambio: (Capturas) -> Capturas): Capturas {
        val antes = estado.value
        val despues = cambio(antes)
        if (despues == antes) return antes
        // Si no se puede escribir (el Keystore no responde), lo nuevo no se queda: mejor perderlo que guardarlo sin cifrar.
        val escrito = runCatching { soporte.escribir(despues.aTexto()) }.isSuccess
        if (escrito) estado.value = despues
        return estado.value
    }

    private fun leerGuardado(): Capturas = Capturas.deTexto(runCatching { soporte.leer() }.getOrNull())
}

/**
 * El archivo `notificaciones.bin` de `noBackupFilesDir`, cifrado con AES-GCM con una clave propia del Keystore que no se
 * puede extraer (otra que la de los secretos: si una se pierde, la otra sigue).
 */
class SoporteCifrado(context: Context) : SoporteNotificaciones {
    private val atomico = AtomicFile(File(context.noBackupFilesDir, ARCHIVO))
    private val cifrador = CifradorAesGcm(::clave, ivPropio = false)

    override fun leer(): String? {
        val datos = try {
            atomico.readFully()
        } catch (e: FileNotFoundException) {
            return null
        }
        return cifrador.descifrar(datos).toString(Charsets.UTF_8)
    }

    override fun escribir(texto: String) {
        val cifrado = cifrador.cifrar(texto.toByteArray(Charsets.UTF_8))
        val salida = atomico.startWrite()
        try {
            salida.write(cifrado)
            atomico.finishWrite(salida)
        } catch (e: Exception) {
            atomico.failWrite(salida)
            throw e
        }
    }

    @Synchronized
    private fun clave(): SecretKey {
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

    private companion object {
        const val ARCHIVO = "notificaciones.bin"
        const val ALIAS = "conjunta_notificaciones"
    }
}
