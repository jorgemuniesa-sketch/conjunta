package es.carteraconjunta.app.sincronizacion

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.core.seguridad.AlmacenSecretos
import es.carteraconjunta.core.seguridad.Secretos
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.MarcaDeAgua

/**
 * Lo que este móvil sabe del otro: su id, la clave de emparejamiento y la marca de agua de lo recibido. Todo va en el
 * almacén de secretos con el prefijo [AlmacenSecretos.LOCAL], así que nunca viaja al otro móvil ni sale en logs.
 */
class Emparejados(private val secretos: Secretos) {

    fun idOtro(): String? = secretos.leer(OTRO)

    val emparejado: Boolean get() = idOtro() != null && secretos.leer(CLAVE) != null

    /** Clave de emparejamiento de [id] si es el móvil emparejado; null con cualquier otro. */
    fun claveDe(id: String): ClaveEmparejamiento? {
        if (id != idOtro()) return null
        val texto = secretos.leer(CLAVE) ?: return null
        return try {
            ClaveEmparejamiento.deBase64(texto)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** Tras confirmar el código en los dos móviles. Sustituye a un emparejamiento anterior. */
    fun guardar(e: Emparejado) {
        secretos.guardar(mapOf(OTRO to e.idOtro, CLAVE to e.clave.aBase64()))
    }

    fun marcaDeAgua(idOtro: String): MarcaDeAgua =
        secretos.leer(MARCA + idOtro)?.let {
            try {
                MarcaDeAgua.deTexto(it)
            } catch (e: Exception) {
                // Una marca ilegible se descarta: el otro reenvía todo y la unión no duplica nada.
                MarcaDeAgua()
            }
        } ?: MarcaDeAgua()

    fun guardarMarca(idOtro: String, marca: MarcaDeAgua) = secretos.guardar(MARCA + idOtro, marca.aTexto())

    /**
     * Desempareja: borra quién es el otro móvil, la clave de emparejamiento, la marca de agua de lo recibido y
     * cualquier otra cosa guardada con [PREFIJO]. De la clave no queda ni el valor: su sitio en el almacén cifrado pasa
     * a estar vacío. Las claves de los bancos, la de EODHD y las sesiones no son del emparejamiento y no se tocan.
     */
    fun olvidar() = secretos.borrarPrefijo(PREFIJO)

    private companion object {
        /** Todo lo del emparejamiento empieza así: es lo que borra [olvidar]. */
        const val PREFIJO = AlmacenSecretos.LOCAL + "sinc."
        const val OTRO = PREFIJO + "otro"
        const val CLAVE = PREFIJO + "clave"
        const val MARCA = PREFIJO + "marca."
    }
}

/** Por dónde fue una sincronización: estando juntos (Nearby) o en la wifi de casa. */
enum class Via { NEARBY, WIFI }

/**
 * Última sincronización, para Ajustes. Sin contenido ni secretos: hora, vía, si fue bien y cuántos cambios. Si falló,
 * [motivo] dice por qué (otra versión de la app, la hora de un móvil, la conexión…) y, si fue por la versión,
 * [appOtro] es la del otro móvil, si la dijo.
 */
data class UltimaSincronizacion(
    val cuando: Long,
    val via: Via,
    val ok: Boolean,
    val enviados: Int,
    val recibidos: Int,
    val motivo: MotivoFallo? = null,
    val appOtro: String? = null,
)

/** Preferencias propias del módulo (archivo aparte de las de la app). */
class EstadoSincronizacion(context: Context) {
    private val prefs = context.getSharedPreferences("sincronizacion", Context.MODE_PRIVATE)

    fun ultima(): UltimaSincronizacion? {
        val cuando = prefs.getLong("cuando", 0L).takeIf { it > 0 } ?: return null
        return UltimaSincronizacion(
            cuando,
            Via.entries.firstOrNull { it.name == prefs.getString("via", null) } ?: Via.WIFI,
            prefs.getBoolean("ok", false),
            prefs.getInt("enviados", 0),
            prefs.getInt("recibidos", 0),
            MotivoFallo.entries.firstOrNull { it.name == prefs.getString("motivo", null) },
            prefs.getString("app_otro", null),
        )
    }

    /** Hora de la última que fue bien, para no repetir de más. */
    fun ultimaBien(): Long = prefs.getLong("ultima_bien", 0L)

    /**
     * Hora de la última sincronización que fue bien por [via]; 0 si ninguna. Las de antes de que se apuntara cada vía
     * por separado salen de la última sincronización, si fue por esa vía.
     */
    fun bienPor(via: Via): Long = prefs.getLong(BIEN_POR + via.name, 0L).takeIf { it > 0 }
        ?: ultima()?.takeIf { it.ok && it.via == via }?.cuando
        ?: 0L

    /** Si este móvil se emparejó recién estrenado y aún no ha recibido lo del otro (ver [MovilNuevo]). */
    var esperandoLoDelOtro: Boolean
        get() = prefs.getBoolean("esperando_lo_del_otro", false)
        set(valor) = prefs.edit { putBoolean("esperando_lo_del_otro", valor) }

    fun guardar(u: UltimaSincronizacion) = prefs.edit {
        putLong("cuando", u.cuando)
        putString("via", u.via.name)
        putBoolean("ok", u.ok)
        putInt("enviados", u.enviados)
        putInt("recibidos", u.recibidos)
        if (u.motivo != null) putString("motivo", u.motivo.name) else remove("motivo")
        if (u.appOtro != null) putString("app_otro", u.appOtro) else remove("app_otro")
        if (u.ok) {
            putLong("ultima_bien", u.cuando)
            putLong(BIEN_POR + u.via.name, u.cuando)
        }
    }

    /** Al desemparejar: sin última sincronización, como antes de emparejar. */
    fun olvidar() = prefs.edit { clear() }

    private companion object {
        const val BIEN_POR = "bien_"
    }
}
