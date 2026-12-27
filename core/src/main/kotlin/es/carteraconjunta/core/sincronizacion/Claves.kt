package es.carteraconjunta.core.sincronizacion

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Papel de cada móvil en una conexión: el que la abre y el que la acepta. Lo decide el transporte. */
enum class Rol { INICIADOR, RESPONDEDOR }

/**
 * Identificador de un móvil: aleatorio, se genera una vez por instalación y es el `origen` de sus registros.
 * No es secreto, pero tampoco dice nada de la persona.
 */
object IdMovil {
    private val FORMATO = Regex("[A-Za-z0-9_-]{1,64}")

    /** Lo más que mide un identificador. */
    const val LARGO = 64

    /**
     * Va delante del origen de una clave que cede ante las del otro móvil (`AlmacenSecretos.ceder`). Los identificadores de
     * los móviles son hexadecimales, así que a igual hora pierde ante cualquiera.
     */
    const val CEDIDO = "zz-"

    fun nuevo(aleatorio: SecureRandom = SecureRandom()): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(Cripto.aleatorios(16, aleatorio))

    fun valido(id: String): Boolean = FORMATO.matches(id)
}

/**
 * Clave de emparejamiento de 32 bytes que comparten los dos móviles. Se guarda solo en el almacén de secretos
 * cifrado (con [aBase64]) y nunca sale del móvil. [toString] no la muestra.
 */
class ClaveEmparejamiento private constructor(private val bytes: ByteArray) {

    /** Copia de los bytes para derivar claves; quien la pide la borra al terminar. */
    internal fun bytes(): ByteArray = bytes.copyOf()

    /** Para guardarla en el almacén de secretos. Nunca para mostrarla ni registrarla. */
    fun aBase64(): String = Base64.getEncoder().encodeToString(bytes)

    override fun equals(other: Any?) = other is ClaveEmparejamiento && MessageDigest.isEqual(bytes, other.bytes)

    override fun hashCode() = 0

    override fun toString() = "ClaveEmparejamiento(oculta)"

    companion object {
        fun deBase64(texto: String): ClaveEmparejamiento {
            val bytes = try {
                Base64.getDecoder().decode(texto)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Clave de emparejamiento ilegible")
            }
            return de(bytes)
        }

        internal fun de(bytes: ByteArray): ClaveEmparejamiento {
            require(bytes.size == Cripto.CLAVE_BYTES) { "La clave de emparejamiento debe tener ${Cripto.CLAVE_BYTES} bytes" }
            return ClaveEmparejamiento(bytes.copyOf())
        }
    }
}

/** Resultado de un emparejamiento confirmado en los dos móviles: lo que la app guarda en el almacén de secretos. */
class Emparejado(val idOtro: String, val clave: ClaveEmparejamiento) {
    override fun toString() = "Emparejado(idOtro=$idOtro)"
}

/** Código de 6 cifras que las dos pantallas muestran y las dos personas comparan. No es secreto. */
data class CodigoSas(val digitos: String) {
    init {
        require(digitos.length == 6 && digitos.all { it in '0'..'9' }) { "El código debe tener 6 cifras" }
    }

    /** Para la pantalla: "123 456". */
    fun legible() = digitos.take(3) + " " + digitos.drop(3)

    override fun toString() = digitos
}
