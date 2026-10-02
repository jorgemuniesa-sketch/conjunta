package es.carteraconjunta.app.sincronizacion

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.core.seguridad.AlmacenSecretos
import es.carteraconjunta.core.seguridad.Secretos
import es.carteraconjunta.core.sincronizacion.AlmacenEstadoBuzon
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.EstadoBuzon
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
     * Lo que este móvil recuerda del buzón cifrado entre una pasada y la siguiente. Vale para un emparejamiento: tras
     * volver a emparejar el buzón es otro y la pasada lo descarta sola.
     */
    val estadoBuzon: AlmacenEstadoBuzon = object : AlmacenEstadoBuzon {
        override fun leer(): EstadoBuzon? = secretos.leer(BUZON)?.let { EstadoBuzon.deTexto(it) }

        override fun guardar(estado: EstadoBuzon) {
            secretos.guardar(BUZON, estado.aTexto())
        }
    }

    private companion object {
        const val OTRO = AlmacenSecretos.LOCAL + "sinc.otro"
        const val CLAVE = AlmacenSecretos.LOCAL + "sinc.clave"
        const val MARCA = AlmacenSecretos.LOCAL + "sinc.marca."
        const val BUZON = AlmacenSecretos.LOCAL + "sinc.buzon"
    }
}

/** Por dónde fue una sincronización: estando juntos, en la wifi de casa o por el buzón cifrado de internet. */
enum class Via { NEARBY, WIFI, BUZON }

/**
 * Cómo va el buzón cifrado, para Ajustes: si hay una pasada en marcha, cuándo terminó bien la última (aunque no
 * hubiera nada nuevo; 0 si ninguna) y, si la última falló, el tipo de fallo (nunca su mensaje).
 */
data class EstadoPasadaBuzon(val enCurso: Boolean, val ultimaBien: Long, val fallo: String?)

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

    /** Última pasada por el buzón que terminó bien, aunque no hubiera nada nuevo; 0 si ninguna. */
    fun buzonBien(): Long = prefs.getLong("buzon_bien", 0L)

    /** Tipo de fallo de la última pasada por el buzón, o null si fue bien. */
    fun buzonFallo(): String? = prefs.getString("buzon_fallo", null)

    fun guardarBuzon(cuando: Long, fallo: String?) = prefs.edit {
        if (fallo == null) {
            putLong("buzon_bien", cuando)
            remove("buzon_fallo")
        } else {
            putString("buzon_fallo", fallo)
        }
    }

    fun guardar(u: UltimaSincronizacion) = prefs.edit {
        putLong("cuando", u.cuando)
        putString("via", u.via.name)
        putBoolean("ok", u.ok)
        putInt("enviados", u.enviados)
        putInt("recibidos", u.recibidos)
        if (u.ok) putLong("ultima_bien", u.cuando)
    }
}
