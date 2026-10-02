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

    private companion object {
        const val OTRO = AlmacenSecretos.LOCAL + "sinc.otro"
        const val CLAVE = AlmacenSecretos.LOCAL + "sinc.clave"
        const val MARCA = AlmacenSecretos.LOCAL + "sinc.marca."
    }
}

/** Por dónde fue una sincronización. */
enum class Via { NEARBY, WIFI }

/** Última sincronización, para Ajustes. Sin contenido ni secretos: hora, vía, si fue bien y cuántos cambios. */
data class UltimaSincronizacion(val cuando: Long, val via: Via, val ok: Boolean, val enviados: Int, val recibidos: Int)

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
        )
    }

    /** Hora de la última que fue bien, para no repetir de más. */
    fun ultimaBien(): Long = prefs.getLong("ultima_bien", 0L)

    fun guardar(u: UltimaSincronizacion) = prefs.edit {
        putLong("cuando", u.cuando)
        putString("via", u.via.name)
        putBoolean("ok", u.ok)
        putInt("enviados", u.enviados)
        putInt("recibidos", u.recibidos)
        if (u.ok) putLong("ultima_bien", u.cuando)
    }
}
