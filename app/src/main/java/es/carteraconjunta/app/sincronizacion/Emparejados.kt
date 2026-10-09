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
     * Desempareja: borra quién es el otro móvil, la clave de emparejamiento, la marca de agua de lo recibido y lo
     * recordado del buzón. De la clave no queda ni el valor: su sitio en el almacén cifrado pasa a estar vacío. Las
     * claves de los bancos, la de EODHD y las sesiones no son del emparejamiento y no se tocan.
     */
    fun olvidar() = secretos.borrarPrefijo(PREFIJO)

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
        /** Todo lo del emparejamiento empieza así: es lo que borra [olvidar]. */
        const val PREFIJO = AlmacenSecretos.LOCAL + "sinc."
        const val OTRO = PREFIJO + "otro"
        const val CLAVE = PREFIJO + "clave"
        const val MARCA = PREFIJO + "marca."
        const val BUZON = PREFIJO + "buzon"
    }
}

/** Por dónde fue una sincronización: estando juntos, en la wifi de casa o por el buzón cifrado de internet. */
enum class Via { NEARBY, WIFI, BUZON }

/**
 * Cómo va el buzón cifrado, para Ajustes: si hay una pasada en marcha, cuándo terminó bien la última (aunque no
 * hubiera nada nuevo; 0 si ninguna) y, si la última falló, el tipo de fallo (nunca su mensaje).
 *
 * De la última pasada que fue bien queda también lo que se vio del otro móvil: si su bloque estaba en el buzón
 * ([otroEnElBuzon], null si aún no se sabe) y cuántos cambios de este lado le faltaban según él ([alOtroLeFaltan]).
 * [ultimoIntento] es la hora de la última pasada, fuera bien o mal (0 si ninguna).
 */
data class EstadoPasadaBuzon(
    val enCurso: Boolean,
    val ultimaBien: Long,
    val fallo: String?,
    val otroEnElBuzon: Boolean? = null,
    val alOtroLeFaltan: Int = 0,
    val ultimoIntento: Long = 0L,
)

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

    /**
     * Hora de la última sincronización que fue bien por [via]; 0 si ninguna. Las de antes de que se apuntara cada vía
     * por separado salen de la última sincronización, si fue por esa vía.
     */
    fun bienPor(via: Via): Long = prefs.getLong(BIEN_POR + via.name, 0L).takeIf { it > 0 }
        ?: ultima()?.takeIf { it.ok && it.via == via }?.cuando
        ?: 0L

    /** Lo que se sabe de la última pasada por el buzón (ver [EstadoPasadaBuzon]), sin nada en marcha. */
    fun buzon(): EstadoPasadaBuzon = EstadoPasadaBuzon(
        enCurso = false,
        ultimaBien = prefs.getLong("buzon_bien", 0L),
        fallo = prefs.getString("buzon_fallo", null),
        otroEnElBuzon = when (prefs.getInt("buzon_otro", -1)) {
            0 -> false
            1 -> true
            else -> null
        },
        alOtroLeFaltan = prefs.getInt("buzon_faltan", 0),
        ultimoIntento = prefs.getLong("buzon_intento", 0L),
    )

    /** Última pasada por el buzón que terminó bien, aunque no hubiera nada nuevo; 0 si ninguna. */
    fun buzonBien(): Long = prefs.getLong("buzon_bien", 0L)

    /** Tipo de fallo de la última pasada por el buzón, o null si fue bien. */
    fun buzonFallo(): String? = prefs.getString("buzon_fallo", null)

    /**
     * Una pasada por el buzón que terminó en [cuando]: bien (sin [fallo]), con lo que se vio del otro móvil, o mal. Si
     * falla, lo visto del otro en la última que fue bien se queda.
     */
    fun guardarBuzon(cuando: Long, fallo: String?, otroEnElBuzon: Boolean? = null, alOtroLeFaltan: Int = 0) = prefs.edit {
        putLong("buzon_intento", cuando)
        if (fallo == null) {
            putLong("buzon_bien", cuando)
            remove("buzon_fallo")
            putInt("buzon_otro", if (otroEnElBuzon == null) -1 else if (otroEnElBuzon) 1 else 0)
            putInt("buzon_faltan", alOtroLeFaltan)
        } else {
            putString("buzon_fallo", fallo)
        }
    }

    /** Al cambiar de dirección del buzón: lo que se sabía era del servicio anterior. */
    fun olvidarBuzon() = prefs.edit {
        for (clave in listOf("buzon_bien", "buzon_fallo", "buzon_otro", "buzon_faltan", "buzon_intento")) remove(clave)
    }

    fun guardar(u: UltimaSincronizacion) = prefs.edit {
        putLong("cuando", u.cuando)
        putString("via", u.via.name)
        putBoolean("ok", u.ok)
        putInt("enviados", u.enviados)
        putInt("recibidos", u.recibidos)
        if (u.ok) {
            putLong("ultima_bien", u.cuando)
            putLong(BIEN_POR + u.via.name, u.cuando)
        }
    }

    /** Al desemparejar: ni última sincronización ni estado del buzón, como antes de emparejar. */
    fun olvidar() = prefs.edit { clear() }

    private companion object {
        const val BIEN_POR = "bien_"
    }
}
