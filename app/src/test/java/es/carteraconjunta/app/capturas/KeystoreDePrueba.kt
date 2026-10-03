package es.carteraconjunta.app.capturas

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Robolectric no trae el Keystore de Android, y sin él la app no puede guardar ni leer secretos. Este lo sustituye en
 * las capturas por uno en memoria con lo justo que usa `AlmacenAndroid`: generar una clave AES con un alias y volver
 * a pedirla. Solo guarda claves inventadas y desaparece con la prueba.
 */
internal object KeystoreDePrueba {
    private const val NOMBRE = "AndroidKeyStore"
    private val claves = ConcurrentHashMap<String, SecretKey>()

    fun poner() {
        claves.clear()
        if (Security.getProvider(NOMBRE) == null) Security.addProvider(Proveedor())
    }

    fun quitar() {
        Security.removeProvider(NOMBRE)
        claves.clear()
    }

    private class Proveedor : Provider(NOMBRE, 1.0, "Keystore en memoria para las capturas") {
        init {
            put("KeyStore.$NOMBRE", Almacen::class.java.name)
            put("KeyGenerator.AES", Generador::class.java.name)
        }
    }

    class Generador : KeyGeneratorSpi() {
        private var alias: String? = null

        override fun engineInit(random: SecureRandom?) = Unit
        override fun engineInit(keysize: Int, random: SecureRandom?) = Unit

        override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {
            alias = (params as? KeyGenParameterSpec)?.keystoreAlias
        }

        override fun engineGenerateKey(): SecretKey {
            val clave = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")
            alias?.let { claves[it] = clave }
            return clave
        }
    }

    class Almacen : KeyStoreSpi() {
        override fun engineGetKey(alias: String?, password: CharArray?): Key? = alias?.let { claves[it] }
        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
        override fun engineContainsAlias(alias: String?): Boolean = alias != null && claves.containsKey(alias)
        override fun engineIsKeyEntry(alias: String?): Boolean = engineContainsAlias(alias)
        override fun engineAliases(): Enumeration<String> = Collections.enumeration(claves.keys)
        override fun engineSize(): Int = claves.size
        override fun engineDeleteEntry(alias: String?) { alias?.let { claves.remove(it) } }

        // Lo demás no lo usa la app.
        override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null
        override fun engineGetCertificate(alias: String?): Certificate? = null
        override fun engineGetCreationDate(alias: String?): Date? = null
        override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) = Unit
        override fun engineIsCertificateEntry(alias: String?): Boolean = false
        override fun engineGetCertificateAlias(cert: Certificate?): String? = null
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
    }
}
