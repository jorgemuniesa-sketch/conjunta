package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Un cambio de una fila, independiente de Room: la app convierte cada fila sincronizable en un [Registro] y al revés.
 *
 * - [tabla] y [clave] identifican la fila en los dos móviles (por ejemplo `plans` y su `id`).
 * - [actualizadoEn] es el `updated_at` en milisegundos. Para que la unión sea fiable, la app lo calcula con
 *   [Union.siguienteActualizadoEn]: nunca baja y siempre supera lo último que el móvil ha visto.
 * - [origen] es el [IdMovil] del móvil que hizo el cambio.
 * - [borrado] es la marca de un borrado: viaja y gana igual que cualquier otro cambio. [datos] puede ir vacío.
 */
@Serializable
data class Registro(
    val tabla: String,
    val clave: String,
    val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean,
    val datos: JsonObject,
) {
    internal fun validar() {
        if (tabla.isEmpty() || tabla.length > 64 || clave.isEmpty() || clave.length > 512 || !IdMovil.valido(origen)) {
            throw ErrorSincronizacion.ProtocoloInvalido("registro con tabla, clave u origen no válidos")
        }
    }
}

/**
 * Un secreto opaco (clave de Enable Banking, token de EODHD, sesión de banco) con lo necesario para unirlo.
 * Solo viaja dentro de una [SesionCifrada]. [toString] nunca muestra [valor].
 */
@Serializable
data class Secreto(
    val valor: String,
    val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
) {
    override fun toString() = "Secreto(oculto, actualizadoEn=$actualizadoEn, origen=$origen, borrado=$borrado)"
}

/**
 * Lo último que este móvil ha recibido del otro, por origen: para cada [IdMovil], el mayor `actualizadoEn` recibido.
 *
 * Va por origen y no como un único número porque cada móvil pone la hora con su propio reloj: con un solo número,
 * un móvil con el reloj adelantado haría que el otro dejara de enviar sus cambios con horas anteriores.
 * Con una marca por origen solo se compara cada reloj consigo mismo.
 */
@Serializable
data class MarcaDeAgua(val porOrigen: Map<String, Long> = emptyMap()) {

    /**
     * Si el otro móvil puede no tener [registro]. Con `>=` se reenvía lo que cae justo en la marca: es idempotente y
     * cubre dos cambios del mismo origen con el mismo milisegundo.
     */
    fun necesita(registro: Registro): Boolean = porOrigen[registro.origen]?.let { registro.actualizadoEn >= it } ?: true

    /** Marca tras recibir [recibidos]. Nunca retrocede. */
    fun avanzar(recibidos: Iterable<Registro>): MarcaDeAgua {
        val nueva = porOrigen.toMutableMap()
        for (r in recibidos) nueva[r.origen] = maxOf(nueva[r.origen] ?: Long.MIN_VALUE, r.actualizadoEn)
        return MarcaDeAgua(nueva)
    }

    /**
     * Si esta marca llega al menos hasta donde llega [otra] en cada uno de sus orígenes. Quien preparó unos cambios
     * contando con que el receptor ya tenía todo lo anterior a [otra] solo acierta si la marca del receptor la cubre.
     */
    fun cubre(otra: MarcaDeAgua): Boolean = otra.porOrigen.all { (origen, hasta) ->
        val propia = porOrigen[origen]
        propia != null && propia >= hasta
    }

    /**
     * La misma marca [ms] milisegundos antes en cada origen (sin bajar de cero). Quien prepara un envío con ella manda
     * también lo de ese rato anterior: cubre una fila que se selló antes pero se guardó después de otra ya enviada.
     */
    fun retrasada(ms: Long): MarcaDeAgua =
        if (ms <= 0) this else MarcaDeAgua(porOrigen.mapValues { (_, hasta) -> if (hasta > ms) hasta - ms else 0L })

    /** La misma marca con los orígenes en orden, para que dos marcas iguales se escriban igual. */
    fun ordenada(): MarcaDeAgua = MarcaDeAgua(porOrigen.toSortedMap())

    /** Para guardarla en la app (por ejemplo, en una fila de Room o en preferencias). */
    fun aTexto(): String = Json.encodeToString(serializer(), this)

    companion object {
        fun deTexto(texto: String): MarcaDeAgua = Json.decodeFromString(serializer(), texto)
    }
}

/**
 * Reglas de unión entre los dos móviles: por (tabla, clave) gana el [Registro.actualizadoEn] mayor; si empatan, el
 * [Registro.origen] menor en orden lexicográfico. Es un orden total, así que la unión es idempotente, conmutativa y
 * asociativa: sincronizar en cualquier orden o varias veces deja los dos móviles iguales.
 */
object Union {

    /** Positivo si [a] gana a [b], negativo si pierde y 0 si son el mismo cambio. */
    fun comparar(a: Registro, b: Registro): Int {
        if (a.actualizadoEn != b.actualizadoEn) return a.actualizadoEn.compareTo(b.actualizadoEn)
        if (a.origen != b.origen) return b.origen.compareTo(a.origen)
        // Mismo origen y misma hora: no debería pasar, pero el desempate tiene que ser igual en los dos móviles.
        if (a.borrado != b.borrado) return if (a.borrado) 1 else -1
        return canonico(b.datos).compareTo(canonico(a.datos))
    }

    fun gana(a: Registro, b: Registro): Boolean = comparar(a, b) > 0

    /** Registros de [locales] que hay que enviar al otro móvil según su [marcaDelOtro]. Lo que hizo él no se le devuelve. */
    fun paraEnviar(locales: Sequence<Registro>, marcaDelOtro: MarcaDeAgua, idOtro: String): List<Registro> =
        locales.filter { it.origen != idOtro && marcaDelOtro.necesita(it) }.toList()

    /**
     * Aplica [recibidos] sobre lo local ([local] da la versión local de cada fila o null). Devuelve solo los registros
     * que cambian: los que la app tiene que guardar. Aplicar dos veces lo mismo no cambia nada la segunda vez.
     */
    fun aplicar(recibidos: List<Registro>, local: (tabla: String, clave: String) -> Registro?): List<Registro> {
        val mejores = LinkedHashMap<Pair<String, String>, Registro>()
        for (r in recibidos) {
            val k = r.tabla to r.clave
            val actual = mejores[k]
            if (actual == null || gana(r, actual)) mejores[k] = r
        }
        return mejores.values.filter { r ->
            val actual = local(r.tabla, r.clave)
            actual == null || gana(r, actual)
        }
    }

    /** Positivo si [a] gana a [b]. Misma regla que los registros: el más reciente; si empatan, el origen menor. */
    fun comparar(a: Secreto, b: Secreto): Int {
        if (a.actualizadoEn != b.actualizadoEn) return a.actualizadoEn.compareTo(b.actualizadoEn)
        if (a.origen != b.origen) return b.origen.compareTo(a.origen)
        if (a.borrado != b.borrado) return if (a.borrado) 1 else -1
        return b.valor.compareTo(a.valor)
    }

    /** Secretos de [recibidos] que ganan a los [locales]: los que la app tiene que guardar (o borrar si [Secreto.borrado]). */
    fun unirSecretos(locales: Map<String, Secreto>, recibidos: Map<String, Secreto>): Map<String, Secreto> =
        recibidos.filter { (nombre, secreto) ->
            val actual = locales[nombre]
            actual == null || comparar(secreto, actual) > 0
        }

    /**
     * `actualizadoEn` para un cambio nuevo hecho en este móvil: la hora actual, pero nunca por debajo de lo último que
     * el móvil ha visto (suyo o recibido) más uno. Así un cambio nuevo gana siempre a lo que había, aunque el reloj
     * del otro móvil vaya adelantado, y los cambios de cada móvil no retroceden aunque se atrase su reloj.
     */
    fun siguienteActualizadoEn(ahoraMs: Long, maximoConocido: Long): Long = maxOf(ahoraMs, maximoConocido + 1)

    /** JSON con las claves ordenadas, para que el desempate final no dependa del orden de los campos. */
    internal fun canonico(e: JsonElement): String = when (e) {
        is JsonObject -> e.entries.sortedBy { it.key }.joinToString(",", "{", "}") { JsonPrimitive(it.key).toString() + ":" + canonico(it.value) }
        is JsonArray -> e.joinToString(",", "[", "]") { canonico(it) }
        else -> e.toString()
    }
}
