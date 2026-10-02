package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.util.Base64

/** Versión del protocolo de emparejamiento y sincronización. Si cambia, los dos móviles tienen que actualizarse. */
const val VERSION_PROTOCOLO = 1

/** Motivo de un rechazo en claro, para que el otro lado sepa por qué se corta antes de tener sesión cifrada. */
internal enum class Motivo(val texto: String) {
    DESCONOCIDO("desconocido"),
    AUTENTICACION("autenticacion"),
    VERSION("version"),
    CANCELADO("cancelado"),
}

/**
 * Mensajes en claro del emparejamiento y del saludo: JSON con la versión (`v`), el tipo y campos de texto o
 * bytes en Base64. No llevan nada secreto: claves públicas, nonces, identificadores, compromisos y MAC.
 */
internal object Plano {

    fun codificar(version: Int, tipo: String, vararg campos: Pair<String, Any>): ByteArray {
        val objeto = buildJsonObject {
            put("v", version)
            put("tipo", tipo)
            for ((nombre, valor) in campos) {
                when (valor) {
                    is String -> put(nombre, valor)
                    is ByteArray -> put(nombre, Base64.getEncoder().encodeToString(valor))
                    is Int -> put(nombre, valor)
                    else -> error("Campo de tipo no admitido")
                }
            }
        }
        return objeto.toString().toByteArray(Charsets.UTF_8)
    }

    fun rechazo(version: Int, motivo: Motivo) = codificar(version, "rechazo", "motivo" to motivo.texto)

    /** Envía un rechazo si se puede; si el transporte ya está roto, da igual. */
    fun rechazar(canal: Canal, version: Int, motivo: Motivo) {
        try {
            canal.enviar(rechazo(version, motivo))
        } catch (e: Exception) {
            // El otro lado se enterará al cerrarse el transporte.
        }
    }

    /**
     * Recibe un mensaje en claro del [tipo] esperado. Un rechazo del otro lado se convierte en su error.
     * Si el otro habla otra versión, se le avisa con un rechazo y se lanza [ErrorSincronizacion.VersionDistinta].
     */
    fun recibir(canal: Canal, version: Int, tipo: String): MensajePlano = leer(canal.recibir(), version, tipo, canal)

    fun leer(datos: ByteArray, version: Int, tipo: String, canal: Canal? = null): MensajePlano {
        if (datos.size > Limites.MAXIMO_PLANO) {
            throw ErrorSincronizacion.MensajeDemasiadoGrande(datos.size.toLong(), Limites.MAXIMO_PLANO)
        }
        val objeto = try {
            Json.parseToJsonElement(datos.toString(Charsets.UTF_8)) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: throw ErrorSincronizacion.ProtocoloInvalido("mensaje en claro ilegible")
        val mensaje = MensajePlano(objeto)
        val suVersion = (objeto["v"] as? JsonPrimitive)?.intOrNull
            ?: throw ErrorSincronizacion.ProtocoloInvalido("mensaje sin versión")
        if (mensaje.tipo == "rechazo") {
            throw when (mensaje.texto("motivo")) {
                Motivo.DESCONOCIDO.texto -> ErrorSincronizacion.OtroMovilDesconocido()
                Motivo.AUTENTICACION.texto -> ErrorSincronizacion.AutenticacionFallida()
                Motivo.VERSION.texto -> ErrorSincronizacion.VersionDistinta(version, suVersion)
                Motivo.CANCELADO.texto -> ErrorSincronizacion.Cancelado()
                else -> ErrorSincronizacion.ProtocoloInvalido("rechazo con motivo desconocido")
            }
        }
        if (suVersion != version) {
            if (canal != null) rechazar(canal, version, Motivo.VERSION)
            throw ErrorSincronizacion.VersionDistinta(version, suVersion)
        }
        if (mensaje.tipo != tipo) throw ErrorSincronizacion.ProtocoloInvalido("se esperaba otro tipo de mensaje")
        return mensaje
    }
}

/** Acceso validado a los campos de un mensaje en claro. Los nombres de campo son literales del código, nunca datos. */
internal class MensajePlano(private val objeto: JsonObject) {

    val tipo: String get() = texto("tipo")

    fun texto(campo: String, maximo: Int = 256): String {
        val primitivo = objeto[campo] as? JsonPrimitive
        if (primitivo == null || !primitivo.isString || primitivo.content.length > maximo) {
            throw ErrorSincronizacion.ProtocoloInvalido("campo $campo ausente o no válido")
        }
        return primitivo.content
    }

    fun id(campo: String): String {
        val id = texto(campo, 64)
        if (!IdMovil.valido(id)) throw ErrorSincronizacion.ProtocoloInvalido("identificador de móvil no válido")
        return id
    }

    fun bytes(campo: String, tamanos: IntRange): ByteArray {
        val bytes = try {
            Base64.getDecoder().decode(texto(campo, 1024))
        } catch (e: IllegalArgumentException) {
            throw ErrorSincronizacion.ProtocoloInvalido("campo $campo no está en Base64")
        }
        if (bytes.size !in tamanos) throw ErrorSincronizacion.ProtocoloInvalido("campo $campo de tamaño no válido")
        return bytes
    }
}
