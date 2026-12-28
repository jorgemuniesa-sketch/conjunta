package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Campos de una fila que se unen aparte del resto. Los elige una persona y llevan su propia hora y su propio origen,
 * porque otra parte de la app reescribe la misma fila sin tocarlos. En `accounts` son el alias y el titular: la lectura
 * del banco guarda el saldo en esa fila y, con una sola hora para toda ella, una lectura posterior en el otro móvil
 * devolvía el alias anterior. En `movements`, la categoría puesta a mano (ver [Union.APARTE]).
 *
 * [hora] y [origen] son las columnas con la hora y el móvil del último cambio de [campos]. Con la hora a 0 nadie los ha
 * cambiado aparte y siguen al resto de la fila.
 */
class CamposAparte(val campos: Set<String>, val hora: String, val origen: String) {
    /** Los campos y sus dos columnas de sello: lo que se toma junto de una versión de la fila o de la otra. */
    val columnas: Set<String> = campos + hora + origen
}

/** Cuándo y en qué móvil se hizo un cambio. */
internal data class Sello(val origen: String, val hora: Long)

/**
 * Un cambio de una fila, independiente de Room: la app convierte cada fila sincronizable en un [Registro] y al revés.
 *
 * - [tabla] y [clave] identifican la fila en los dos móviles (por ejemplo `plans` y su `id`).
 * - [actualizadoEn] es el `updated_at` en milisegundos. Para que la unión sea fiable, la app lo calcula con
 *   [Union.siguienteActualizadoEn]: nunca baja y siempre supera lo último que el móvil ha visto.
 * - [origen] es el [IdMovil] del móvil que hizo el cambio.
 * - [borrado] es la marca de un borrado: viaja y gana igual que cualquier otro cambio. [datos] puede ir vacío.
 *
 * En las tablas con [CamposAparte], esos campos llevan además su propio sello dentro de [datos].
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

    /**
     * Hora y origen del último cambio de los [CamposAparte] de su tabla. null si la tabla no los tiene o si nadie los
     * ha cambiado aparte (hora a 0, o un sello que no es de esta app): entonces siguen al resto de la fila.
     */
    internal fun selloAparte(): Sello? {
        val grupo = Union.APARTE[tabla] ?: return null
        val hora = (datos[grupo.hora] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull ?: return null
        if (hora <= 0) return null
        val origen = (datos[grupo.origen] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return if (IdMovil.valido(origen)) Sello(origen, hora) else null
    }

    /** Los cambios que lleva la fila: el suyo y, si lo hay, el de sus campos aparte. */
    internal fun sellos(): List<Sello> = listOfNotNull(Sello(origen, actualizadoEn), selloAparte())

    /** La hora más alta que lleva: la de la fila o la de sus campos aparte. */
    val horaMasAlta: Long get() = maxOf(actualizadoEn, selloAparte()?.hora ?: 0L)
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
     * Si el otro móvil puede no tener [registro]: alguno de sus cambios (el de la fila o el de sus campos aparte) cae
     * en la marca o después. Con `>=` se reenvía lo que cae justo en la marca: es idempotente y cubre dos cambios del
     * mismo origen con el mismo milisegundo.
     */
    fun necesita(registro: Registro): Boolean = registro.sellos().any(::necesita)

    internal fun necesita(sello: Sello): Boolean = porOrigen[sello.origen]?.let { sello.hora >= it } ?: true

    /**
     * Marca tras recibir [recibidos]: avanza con cada cambio que traen, el de la fila y el de sus campos aparte. Nunca
     * retrocede. Los cambios de [origenTope] (quien los envía) la avanzan como mucho hasta [tope], su corte
     * ([DatosSincronizacion.corteDeEnvio]): lo suyo de después del corte vuelve a llegar la siguiente vez.
     */
    fun avanzar(recibidos: Iterable<Registro>, origenTope: String? = null, tope: Long? = null): MarcaDeAgua {
        val nueva = porOrigen.toMutableMap()
        for (r in recibidos) {
            for (s in r.sellos()) {
                val hora = if (tope != null && s.origen == origenTope) minOf(s.hora, tope) else s.hora
                nueva[s.origen] = maxOf(nueva[s.origen] ?: Long.MIN_VALUE, hora)
            }
        }
        return MarcaDeAgua(nueva)
    }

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
 *
 * En las tablas con [CamposAparte] la misma regla se aplica dos veces dentro de la fila, cada una con su hora y su
 * origen: una para esos campos y otra para el resto ([unir]). Sigue siendo idempotente, conmutativa y asociativa.
 */
object Union {

    /**
     * Tablas con campos que se unen aparte: en `accounts`, lo que elige una persona (el alias, el titular y si la
     * cuenta es solo para invertir); en `movements` (desde la versión 10 de la base de datos), la categoría, su origen y
     * el par de un traspaso. El sello de la categoría solo lo pone una persona (ponerla o quitarla a mano): la lectura
     * del banco, el concepto de una notificación y el recálculo automático reescriben la fila sin tocarlo, así que lo
     * puesto a mano gana siempre a lo automático del otro móvil, aunque sea más viejo.
     */
    val APARTE: Map<String, CamposAparte> = mapOf(
        "accounts" to CamposAparte(setOf("alias", "owner", "invest_only"), hora = "ajustes_en", origen = "ajustes_origen"),
        "movements" to CamposAparte(setOf("category", "category_source", "pair_id"), hora = "categoria_en", origen = "categoria_origen"),
    )

    /** Positivo si [a] gana a [b], negativo si pierde y 0 si son el mismo cambio. */
    fun comparar(a: Registro, b: Registro): Int {
        if (a.actualizadoEn != b.actualizadoEn) return a.actualizadoEn.compareTo(b.actualizadoEn)
        if (a.origen != b.origen) return b.origen.compareTo(a.origen)
        // Mismo origen y misma hora: no debería pasar, pero el desempate tiene que ser igual en los dos móviles.
        if (a.borrado != b.borrado) return if (a.borrado) 1 else -1
        return canonico(b.datos).compareTo(canonico(a.datos))
    }

    fun gana(a: Registro, b: Registro): Boolean = comparar(a, b) > 0

    /**
     * La unión de dos versiones de la misma fila: lo que queda guardado en los dos móviles. En casi todas las tablas
     * es la que gana entera ([comparar]). En las que tienen [CamposAparte]:
     *
     * - El resto de la fila (lo que viene del banco) sale de la versión que gana por `actualizadoEn` y `origen`, y la
     *   fila unida conserva esa hora y ese origen.
     * - Los campos aparte, con su hora y su origen, salen de la versión que los cambió más tarde; si empatan en la
     *   hora, de la de origen menor. Si ninguna de las dos lleva ese sello, siguen al resto de la fila.
     *
     * A igualdad devuelve [local], para que la app no reescriba una fila que no cambia.
     */
    fun unir(local: Registro, recibido: Registro): Registro {
        val grupo = APARTE[local.tabla] ?: return if (comparar(recibido, local) > 0) recibido else local
        val resto = compararResto(recibido, local, grupo)
        var aparte = compararAparte(recibido, local, grupo)
        if (aparte == 0) aparte = if (resto != 0) resto else comparar(recibido, local)
        val delResto = if (resto > 0) recibido else local
        val deAparte = if (aparte > 0) recibido else local
        if (delResto === deAparte) return delResto
        val datos = delResto.datos.filterKeys { it !in grupo.columnas } + deAparte.datos.filterKeys { it in grupo.columnas }
        return delResto.copy(datos = JsonObject(datos))
    }

    /** Como [comparar], sin contar los campos aparte: qué versión manda en el resto de la fila. */
    private fun compararResto(a: Registro, b: Registro, grupo: CamposAparte): Int {
        if (a.actualizadoEn != b.actualizadoEn) return a.actualizadoEn.compareTo(b.actualizadoEn)
        if (a.origen != b.origen) return b.origen.compareTo(a.origen)
        if (a.borrado != b.borrado) return if (a.borrado) 1 else -1
        return canonico(parte(b, grupo.columnas, dentro = false)).compareTo(canonico(parte(a, grupo.columnas, dentro = false)))
    }

    /**
     * Qué versión manda en los campos aparte: la del sello más reciente y, si empatan, la de origen menor. 0 si
     * ninguna lleva sello o si es el mismo cambio.
     */
    private fun compararAparte(a: Registro, b: Registro, grupo: CamposAparte): Int {
        val sa = a.selloAparte()
        val sb = b.selloAparte()
        if (sa == null || sb == null) return if (sa != null) 1 else if (sb != null) -1 else 0
        if (sa.hora != sb.hora) return sa.hora.compareTo(sb.hora)
        if (sa.origen != sb.origen) return sb.origen.compareTo(sa.origen)
        // Mismo origen y misma hora: no debería pasar, pero el desempate tiene que ser igual en los dos móviles.
        return canonico(parte(b, grupo.campos, dentro = true)).compareTo(canonico(parte(a, grupo.campos, dentro = true)))
    }

    /** Los datos de [r] que están ([dentro]) o no están en [columnas]. */
    private fun parte(r: Registro, columnas: Set<String>, dentro: Boolean) =
        JsonObject(r.datos.filterKeys { (it in columnas) == dentro })

    /**
     * Registros de [locales] que hay que enviar al otro móvil según su [marcaDelOtro]. Lo que hizo él no se le
     * devuelve: una fila viaja si alguno de sus cambios (el suyo o el de sus campos aparte) no es del otro y puede
     * faltarle. Así un alias cambiado aquí llega aunque el resto de la fila sea ya la que el otro leyó del banco.
     */
    fun paraEnviar(locales: Sequence<Registro>, marcaDelOtro: MarcaDeAgua, idOtro: String): List<Registro> =
        locales.filter { r -> r.sellos().any { it.origen != idOtro && marcaDelOtro.necesita(it) } }.toList()

    /**
     * Aplica [recibidos] sobre lo local ([local] da la versión local de cada fila o null). Devuelve solo los registros
     * que cambian, ya unidos con lo local ([unir]): los que la app tiene que guardar. Aplicar dos veces lo mismo no
     * cambia nada la segunda vez.
     */
    fun aplicar(recibidos: List<Registro>, local: (tabla: String, clave: String) -> Registro?): List<Registro> {
        val mejores = LinkedHashMap<Pair<String, String>, Registro>()
        for (r in recibidos) {
            val k = r.tabla to r.clave
            val actual = mejores[k]
            mejores[k] = if (actual == null) r else unir(actual, r)
        }
        return mejores.values.mapNotNull { r ->
            val actual = local(r.tabla, r.clave) ?: return@mapNotNull r
            unir(actual, r).takeIf { it != actual }
        }
    }

    /** Positivo si [a] gana a [b]. Misma regla que los registros: el más reciente; si empatan, el origen menor. */
    fun comparar(a: Secreto, b: Secreto): Int {
        if (a.actualizadoEn != b.actualizadoEn) return a.actualizadoEn.compareTo(b.actualizadoEn)
        if (a.origen != b.origen) return b.origen.compareTo(a.origen)
        if (a.borrado != b.borrado) return if (a.borrado) 1 else -1
        return b.valor.compareTo(a.valor)
    }

    /**
     * Lo que cambia en los secretos [locales] con los [recibidos]: lo que la app tiene que guardar (o borrar si
     * [Secreto.borrado]). Es lo recibido que gana.
     *
     * Con una excepción: una clave de un móvil recién estrenado, que cede ante las del otro ([IdMovil.CEDIDO]), no se pierde
     * porque el otro la tenga borrada. Se queda, sellada justo después del borrado para que también gane en el otro móvil.
     */
    fun unirSecretos(locales: Map<String, Secreto>, recibidos: Map<String, Secreto>): Map<String, Secreto> {
        val cambios = LinkedHashMap<String, Secreto>()
        for ((nombre, secreto) in recibidos) {
            val actual = locales[nombre]
            if (actual != null && comparar(secreto, actual) <= 0) continue
            val seQueda = actual != null && secreto.borrado && !actual.borrado && actual.origen.startsWith(IdMovil.CEDIDO)
            cambios[nombre] = if (seQueda) sinCeder(actual, tras = secreto) else secreto
        }
        return cambios
    }

    private fun sinCeder(secreto: Secreto, tras: Secreto): Secreto {
        val origen = secreto.origen.removePrefix(IdMovil.CEDIDO).takeIf(IdMovil::valido) ?: tras.origen
        return secreto.copy(actualizadoEn = tras.actualizadoEn + 1, origen = origen)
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
