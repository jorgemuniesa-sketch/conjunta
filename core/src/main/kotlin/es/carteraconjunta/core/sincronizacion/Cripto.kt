package es.carteraconjunta.core.sincronizacion

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Primitivas criptográficas del emparejamiento y de la sesión.
 *
 * Solo usa algoritmos que Android 11 (minSdk 30) trae de serie: ECDH sobre P-256, SHA-256, HMAC-SHA256 y AES-GCM.
 * HKDF (RFC 5869) va hecho a mano sobre HMAC porque `javax.crypto` no lo trae en Android 11.
 */
internal object Cripto {
    const val NONCE_BYTES = 32
    const val CLAVE_BYTES = 32
    const val MAC_BYTES = 32

    /** Una clave pública P-256 en X.509 ocupa 91 bytes; se deja margen para otras codificaciones válidas. */
    const val MAXIMO_PUBLICA = 200

    private const val HMAC = "HmacSHA256"

    fun aleatorios(n: Int, fuente: SecureRandom): ByteArray = ByteArray(n).also { fuente.nextBytes(it) }

    fun sha256(datos: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(datos)

    fun hmac(clave: ByteArray, datos: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC)
        mac.init(SecretKeySpec(clave, HMAC))
        return mac.doFinal(datos)
    }

    /**
     * HKDF-SHA256 (RFC 5869): extrae una clave pseudoaleatoria de [ikm] con [sal] y la expande a [longitud] bytes
     * separados por [info]. Con un [info] distinto para cada uso, las claves derivadas son independientes entre sí.
     */
    fun hkdf(ikm: ByteArray, sal: ByteArray, info: ByteArray, longitud: Int): ByteArray {
        require(longitud in 1..255 * MAC_BYTES) { "Longitud de HKDF no válida" }
        // Extracción: sin sal, RFC 5869 manda usar ceros de la longitud del hash.
        val prk = hmac(if (sal.isEmpty()) ByteArray(MAC_BYTES) else sal, ikm)
        val salida = ByteArrayOutputStream()
        var bloque = ByteArray(0)
        var contador = 1
        while (salida.size() < longitud) {
            bloque = hmac(prk, bloque + info + byteArrayOf(contador.toByte()))
            salida.write(bloque)
            contador++
        }
        prk.fill(0)
        return salida.toByteArray().copyOf(longitud)
    }

    fun hkdf(ikm: ByteArray, sal: ByteArray, info: String, longitud: Int = CLAVE_BYTES): ByteArray =
        hkdf(ikm, sal, info.toByteArray(Charsets.UTF_8), longitud)

    /** Comparación en tiempo constante, para que el tiempo de respuesta no revele cuántos bytes de un MAC acertó un atacante. */
    fun iguales(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    /**
     * Concatena cada parte precedida de su longitud en 4 bytes. Así lo que se resume o se firma no es ambiguo:
     * ("ab", "c") y ("a", "bc") dan resultados distintos.
     */
    fun enmarcar(vararg partes: ByteArray): ByteArray {
        val salida = ByteArrayOutputStream()
        for (parte in partes) {
            salida.write(ByteBuffer.allocate(4).putInt(parte.size).array())
            salida.write(parte)
        }
        return salida.toByteArray()
    }

    fun texto(s: String): ByteArray = s.toByteArray(Charsets.UTF_8)

    fun entero(n: Int): ByteArray = ByteBuffer.allocate(4).putInt(n).array()

    /** Par de claves efímero P-256 para ECDH. Nunca se guarda: vive lo que dura un emparejamiento o una sesión. */
    fun generarParEc(fuente: SecureRandom): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), fuente) }.generateKeyPair()

    /**
     * Lee la clave pública del otro lado (X.509) y comprueba que es un punto de P-256 que está en la curva.
     * Un punto fuera de la curva permitiría ataques de curva inválida que filtran bits de la clave privada propia.
     */
    fun leerPublica(bytes: ByteArray, referencia: ECPublicKey): ECPublicKey {
        val clave = try {
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
        } catch (e: GeneralSecurityException) {
            throw ErrorSincronizacion.MensajeManipulado("clave pública ilegible")
        } catch (e: IllegalArgumentException) {
            throw ErrorSincronizacion.MensajeManipulado("clave pública ilegible")
        }
        if (clave !is ECPublicKey) throw ErrorSincronizacion.MensajeManipulado("clave pública que no es de curva elíptica")
        val suyos = clave.params
        val nuestros = referencia.params
        if (suyos.curve != nuestros.curve || suyos.generator != nuestros.generator || suyos.order != nuestros.order) {
            throw ErrorSincronizacion.MensajeManipulado("clave pública de otra curva")
        }
        if (!enLaCurva(clave.w, referencia)) throw ErrorSincronizacion.MensajeManipulado("punto fuera de la curva")
        return clave
    }

    /** y² = x³ + ax + b (mod p), con x e y en [0, p). P-256 tiene cofactor 1: estar en la curva basta. */
    private fun enLaCurva(punto: ECPoint, referencia: ECPublicKey): Boolean {
        if (punto == ECPoint.POINT_INFINITY) return false
        val curva = referencia.params.curve
        val p = (curva.field as? ECFieldFp)?.p ?: return false
        val x = punto.affineX
        val y = punto.affineY
        if (x.signum() < 0 || y.signum() < 0 || x >= p || y >= p) return false
        val izquierda = y.multiply(y).mod(p)
        val derecha = x.pow(3).add(curva.a.multiply(x)).add(curva.b).mod(p)
        return izquierda == derecha
    }

    /** Secreto ECDH de 32 bytes. Solo se usa como entrada de [hkdf], nunca directamente como clave. */
    fun secretoCompartido(privada: PrivateKey, publica: ECPublicKey): ByteArray = try {
        KeyAgreement.getInstance("ECDH").run {
            init(privada)
            doPhase(publica, true)
            generateSecret()
        }
    } catch (e: GeneralSecurityException) {
        throw ErrorSincronizacion.MensajeManipulado("acuerdo de claves fallido")
    }

    /** Número de 6 cifras a partir de 8 bytes. Con 64 bits, el sesgo del módulo es despreciable (< 10⁻¹³). */
    fun seisCifras(bytes: ByteArray): String {
        val n = BigInteger(1, bytes.copyOf(8)).mod(BigInteger.valueOf(1_000_000L)).toInt()
        return n.toString().padStart(6, '0')
    }
}
