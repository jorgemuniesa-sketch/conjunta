package es.carteraconjunta.core.pdf

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Un PDF que se abre sin contraseña puede ir cifrado igualmente: es como los bancos impiden que se modifique. La clave sale
 * entonces de una contraseña vacía. Uno que pide contraseña para abrirse no se lee ([de] da null).
 */
internal class CifradoPdf private constructor(private val clave: ByteArray, private val modo: Modo) {

    private enum class Modo { RC4, AES, AES256, NADA }

    fun descifrar(datos: ByteArray, numero: Int, generacion: Int): ByteArray = when (modo) {
        Modo.NADA -> datos
        Modo.RC4 -> rc4(claveDe(numero, generacion), datos)
        Modo.AES -> aes(claveDe(numero, generacion), datos)
        Modo.AES256 -> aes(clave, datos)
    }

    /** La clave de cada objeto, hasta AES de 128 bits. */
    private fun claveDe(numero: Int, generacion: Int): ByteArray {
        val extra = byteArrayOf(numero.toByte(), (numero shr 8).toByte(), (numero shr 16).toByte(), generacion.toByte(), (generacion shr 8).toByte())
        val sal = if (modo == Modo.AES) "sAlT".toByteArray(Charsets.ISO_8859_1) else ByteArray(0)
        return md5(clave + extra + sal).copyOf(minOf(clave.size + 5, 16))
    }

    companion object {

        /** El cifrado que dice [dic] (`/Encrypt`), con el identificador [id] del archivo; null si pide contraseña o no se conoce. */
        fun de(dic: Map<String, Objeto>, id: ByteArray): CifradoPdf? {
            fun entero(clave: String) = (dic[clave] as? Numero)?.valor?.toLong()?.toInt()
            fun bytes(clave: String) = (dic[clave] as? Cadena)?.bytes
            if ((dic["Filter"] as? Nombre)?.valor != "Standard") return null
            val version = entero("V") ?: return null
            val revision = entero("R") ?: return null
            val o = bytes("O") ?: return null
            val u = bytes("U") ?: return null
            val modo = when (version) {
                1, 2 -> Modo.RC4
                4, 5 -> {
                    val cual = (dic["StmF"] as? Nombre)?.valor ?: "Identity"
                    val filtro = ((dic["CF"] as? Diccionario)?.valores?.get(cual) as? Diccionario)?.valores
                    when ((filtro?.get("CFM") as? Nombre)?.valor) {
                        "V2" -> Modo.RC4
                        "AESV2" -> Modo.AES
                        "AESV3" -> Modo.AES256
                        else -> if (cual == "Identity") Modo.NADA else return null
                    }
                }
                else -> return null
            }
            if (version == 5) return deAes256(u, bytes("UE") ?: return null, revision, modo)

            val largo = if (version == 1) 5 else ((entero("Length") ?: if (version == 4) 128 else 40) / 8).coerceIn(5, 16)
            val p = entero("P") ?: return null
            val permisos = byteArrayOf(p.toByte(), (p shr 8).toByte(), (p shr 16).toByte(), (p shr 24).toByte())
            val sinMetadatos = revision >= 4 && (dic["EncryptMetadata"] as? Logico)?.valor == false
            var clave = md5(RELLENO + o.copyOf(32) + permisos + id + if (sinMetadatos) ByteArray(4) { -1 } else ByteArray(0))
            if (revision >= 3) repeat(50) { clave = md5(clave.copyOf(largo)) }
            clave = clave.copyOf(largo)
            val esperado = if (revision == 2) {
                rc4(clave, RELLENO)
            } else {
                var x = md5(RELLENO + id)
                repeat(20) { i -> x = rc4(ByteArray(clave.size) { j -> (clave[j].toInt() xor i).toByte() }, x) }
                x
            }
            val comparar = if (revision == 2) 32 else 16
            return if (u.size >= comparar && esperado.copyOf(comparar).contentEquals(u.copyOf(comparar))) CifradoPdf(clave, modo) else null
        }

        private fun deAes256(u: ByteArray, ue: ByteArray, revision: Int, modo: Modo): CifradoPdf? {
            if (u.size < 48 || ue.size < 32) return null
            fun resumen(sal: ByteArray) = if (revision >= 6) resumenR6(sal) else MessageDigest.getInstance("SHA-256").digest(sal)
            if (!resumen(u.copyOfRange(32, 40)).contentEquals(u.copyOf(32))) return null
            return CifradoPdf(aesSinRelleno(resumen(u.copyOfRange(40, 48)), ByteArray(16), ue.copyOf(32), Cipher.DECRYPT_MODE), modo)
        }

        /** El resumen de la revisión 6 (ISO 32000-2, algoritmo 2.B), con la contraseña vacía. */
        private fun resumenR6(sal: ByteArray): ByteArray {
            var k = MessageDigest.getInstance("SHA-256").digest(sal)
            var i = 0
            while (true) {
                val k1 = ByteArray(k.size * 64) { k[it % k.size] }
                val e = aesSinRelleno(k.copyOf(16), k.copyOfRange(16, 32), k1, Cipher.ENCRYPT_MODE)
                val resto = e.take(16).sumOf { it.toInt() and 0xFF } % 3
                k = MessageDigest.getInstance(when (resto) { 0 -> "SHA-256"; 1 -> "SHA-384"; else -> "SHA-512" }).digest(e)
                i++
                if (i >= 64 && (e.last().toInt() and 0xFF) <= i - 32) return k.copyOf(32)
            }
        }

        /** Los 16 primeros bytes son el vector inicial; el relleno del final se quita. */
        private fun aes(clave: ByteArray, datos: ByteArray): ByteArray {
            val largo = (datos.size - 16) / 16 * 16
            if (largo <= 0) return ByteArray(0)
            val claro = aesSinRelleno(clave, datos.copyOf(16), datos.copyOfRange(16, 16 + largo), Cipher.DECRYPT_MODE)
            val relleno = claro.last().toInt()
            return if (relleno in 1..16) claro.copyOf(claro.size - relleno) else claro
        }

        private fun aesSinRelleno(clave: ByteArray, inicial: ByteArray, datos: ByteArray, sentido: Int): ByteArray =
            Cipher.getInstance("AES/CBC/NoPadding").run {
                init(sentido, SecretKeySpec(clave, "AES"), IvParameterSpec(inicial))
                doFinal(datos)
            }

        private fun rc4(clave: ByteArray, datos: ByteArray): ByteArray {
            val s = IntArray(256) { it }
            var j = 0
            for (i in 0..255) {
                j = (j + s[i] + (clave[i % clave.size].toInt() and 0xFF)) and 0xFF
                s[i] = s[j].also { s[j] = s[i] }
            }
            var a = 0
            var b = 0
            return ByteArray(datos.size) { n ->
                a = (a + 1) and 0xFF
                b = (b + s[a]) and 0xFF
                s[a] = s[b].also { s[b] = s[a] }
                (datos[n].toInt() xor s[(s[a] + s[b]) and 0xFF]).toByte()
            }
        }

        private fun md5(datos: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(datos)

        /** El relleno de las contraseñas cortas: el de la vacía es entero. */
        private val RELLENO = intArrayOf(
            0x28, 0xBF, 0x4E, 0x5E, 0x4E, 0x75, 0x8A, 0x41, 0x64, 0x00, 0x4E, 0x56, 0xFF, 0xFA, 0x01, 0x08,
            0x2E, 0x2E, 0x00, 0xB6, 0xD0, 0x68, 0x3E, 0x80, 0x2F, 0x0C, 0xA9, 0xFE, 0x64, 0x53, 0x69, 0x7A,
        ).map(Int::toByte).toByteArray()
    }
}
