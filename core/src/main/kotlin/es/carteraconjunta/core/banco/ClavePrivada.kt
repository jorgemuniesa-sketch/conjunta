package es.carteraconjunta.core.banco

import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * Clave privada RSA de una aplicación de Enable Banking, en PKCS#8.
 * Se valida al importarla para que un archivo equivocado falle en Ajustes y no al conectar el banco.
 */
class ClavePrivada private constructor(private val pkcs8: ByteArray) {

    init {
        val clave = try {
            KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
        } catch (e: Exception) {
            throw ClaveNoValida("Ahí no hay ninguna clave que sirva. Es el archivo acabado en «.pem» que descarga Enable Banking")
        }
        val bits = (clave as? RSAPrivateCrtKey)?.modulus?.bitLength() ?: 0
        if (bits < 2048) throw ClaveNoValida("La clave es demasiado corta ($bits bits). Generad otra en Enable Banking, de 2048 o más")
    }

    val pkcs8Base64: String get() = Base64.getEncoder().encodeToString(pkcs8)

    fun aJava(): java.security.PrivateKey =
        KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8))

    override fun toString() = "ClavePrivada(oculta)"

    companion object {
        private val BLOQUE = Regex("-----BEGIN ([A-Z ]+)-----([\\s\\S]*?)-----END \\1-----")

        /** Acepta `BEGIN PRIVATE KEY` (PKCS#8, lo que descarga Enable Banking) y `BEGIN RSA PRIVATE KEY` (PKCS#1). */
        fun dePem(texto: String): ClavePrivada {
            val bloque = BLOQUE.find(texto) ?: throw ClaveNoValida(
                if (texto.isBlank()) "Está vacío" else "Eso no es una clave. Es el archivo acabado en «.pem» que descarga Enable Banking",
            )
            val tipo = bloque.groupValues[1]
            val der = try {
                Base64.getMimeDecoder().decode(bloque.groupValues[2].trim())
            } catch (e: IllegalArgumentException) {
                throw ClaveNoValida("La clave está cortada o dañada. Volved a copiarla entera")
            }
            return when (tipo) {
                "PRIVATE KEY" -> ClavePrivada(der)
                "RSA PRIVATE KEY" -> ClavePrivada(pkcs1APkcs8(der))
                "ENCRYPTED PRIVATE KEY" -> throw ClaveNoValida("La clave tiene contraseña. Usad el archivo tal como lo descarga Enable Banking")
                "CERTIFICATE", "PUBLIC KEY" -> throw ClaveNoValida("Esa es la parte pública de la clave. Hace falta la privada, la que descarga Enable Banking")
                else -> throw ClaveNoValida("Esa clave no es de Enable Banking ($tipo)")
            }
        }

        fun dePkcs8Base64(base64: String) = ClavePrivada(Base64.getDecoder().decode(base64))

        /** PKCS#8 = SEQUENCE { INTEGER 0, SEQUENCE { OID rsaEncryption, NULL }, OCTET STRING { PKCS#1 } }. */
        internal fun pkcs1APkcs8(pkcs1: ByteArray): ByteArray {
            val version = byteArrayOf(0x02, 0x01, 0x00)
            val algoritmo = byteArrayOf(
                0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00,
            )
            return der(0x30, version + algoritmo + der(0x04, pkcs1))
        }

        private fun der(etiqueta: Int, contenido: ByteArray): ByteArray {
            val salida = ByteArrayOutputStream()
            salida.write(etiqueta)
            val n = contenido.size
            when {
                n < 0x80 -> salida.write(n)
                n <= 0xff -> { salida.write(0x81); salida.write(n) }
                n <= 0xffff -> { salida.write(0x82); salida.write(n shr 8); salida.write(n and 0xff) }
                else -> { salida.write(0x83); salida.write(n shr 16); salida.write((n shr 8) and 0xff); salida.write(n and 0xff) }
            }
            salida.write(contenido)
            return salida.toByteArray()
        }

        private val UUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

        /** Enable Banking nombra el .pem con el ID de la aplicación: `aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.pem`. */
        fun appIdDeNombreArchivo(nombre: String?): String? =
            nombre?.substringAfterLast('/')?.removeSuffix(".pem")?.takeIf { UUID.matches(it) }?.lowercase()

        fun esAppIdValido(appId: String) = UUID.matches(appId.trim())
    }
}

class ClaveNoValida(mensaje: String) : Exception(mensaje)
