package es.carteraconjunta.app.bancos

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.seguridad.Secretos
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * Sesión de banco de una cuenta. El `session_id` es un secreto: vive solo en el almacén cifrado, nunca en Room ni en
 * logs. El `uid` de la cuenta cambia en cada sesión, así que va con ella.
 */
class SesionCuenta(
    val sessionId: String,
    val validaHasta: Instant,
    val conectadaPor: Persona,
    val uid: String,
    val banco: String,
    val pais: String,
) {
    override fun toString() = "SesionCuenta(oculta, banco=$banco, validaHasta=$validaHasta)"
}

/** Autorización empezada en el navegador y aún sin volver. Solo de este móvil: no viaja al otro. */
class AutorizacionPendiente(
    val state: String,
    val persona: Persona,
    val banco: String,
    val pais: String,
    /** `required_psu_headers` del banco, para guardarlas en `accounts.psu_headers`. */
    val cabecerasRequeridas: List<String>,
    val creadaEn: Long,
) {
    override fun toString() = "AutorizacionPendiente(oculta, banco=$banco)"
}

/**
 * Sesiones y autorización pendiente en el almacén cifrado. Las sesiones van con el prefijo `sesion.` (viajan cifradas
 * al otro móvil al sincronizar); la autorización pendiente, con `local.` (nunca sale de este móvil).
 */
class SesionesBanco(private val secretos: Secretos) {

    fun guardar(cuentaId: String, s: SesionCuenta) {
        val json = JSONObject()
            .put("session_id", s.sessionId)
            .put("valid_until", s.validaHasta.toString())
            .put("connected_by", s.conectadaPor.id)
            .put("uid", s.uid)
            .put("bank", s.banco)
            .put("country", s.pais)
        secretos.guardar(clave(cuentaId), json.toString())
    }

    /** null si no hay sesión para esa cuenta en este móvil o si la entrada no se entiende. */
    fun leer(cuentaId: String): SesionCuenta? {
        val texto = secretos.leer(clave(cuentaId)) ?: return null
        return try {
            val o = JSONObject(texto)
            SesionCuenta(
                sessionId = o.getString("session_id"),
                validaHasta = Instant.parse(o.getString("valid_until")),
                conectadaPor = Persona.deId(o.getString("connected_by")),
                uid = o.getString("uid"),
                banco = o.optString("bank"),
                pais = o.optString("country"),
            )
        } catch (e: JSONException) {
            null
        } catch (e: DateTimeParseException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    fun borrar(cuentaId: String) = secretos.guardar(clave(cuentaId), null)

    fun guardarPendiente(p: AutorizacionPendiente) {
        val json = JSONObject()
            .put("state", p.state)
            .put("person", p.persona.id)
            .put("bank", p.banco)
            .put("country", p.pais)
            .put("psu_headers", JSONArray(p.cabecerasRequeridas))
            .put("created", p.creadaEn)
        secretos.guardar(PENDIENTE, json.toString())
    }

    /**
     * La autorización en curso. Con [ahora], caduca a la hora (un `state` viejo no se acepta) y entonces se borra;
     * sin él solo se consulta.
     */
    fun pendiente(ahora: Long? = null): AutorizacionPendiente? {
        val texto = secretos.leer(PENDIENTE) ?: return null
        val leida = try {
            val o = JSONObject(texto)
            AutorizacionPendiente(
                state = o.getString("state"),
                persona = Persona.deId(o.getString("person")),
                banco = o.getString("bank"),
                pais = o.getString("country"),
                cabecerasRequeridas = listaDeJson(o.optJSONArray("psu_headers")),
                creadaEn = o.optLong("created"),
            )
        } catch (e: JSONException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
        if (leida == null || (ahora != null && ahora - leida.creadaEn !in 0..VALIDEZ_PENDIENTE_MS)) {
            borrarPendiente()
            return null
        }
        return leida
    }

    fun borrarPendiente() = secretos.guardar(PENDIENTE, null)

    override fun toString() = "SesionesBanco(oculto)"

    companion object {
        const val PREFIJO = "sesion."
        /** Lo que dura una autorización a medias: de sobra para entrar en el banco y volver. */
        const val VALIDEZ_PENDIENTE_MS = 60 * 60_000L

        const val PENDIENTE = "local.bancos.pendiente"

        fun clave(cuentaId: String) = PREFIJO + cuentaId

        fun listaDeJson(a: JSONArray?): List<String> =
            if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }
    }
}
