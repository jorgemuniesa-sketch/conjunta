package es.carteraconjunta.tester.android

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.tester.logica.Guardado
import es.carteraconjunta.tester.logica.Limites
import es.carteraconjunta.tester.logica.Paquetes
import es.carteraconjunta.tester.logica.Resultado
import java.io.File

/** Lo que se elige en la pantalla de inicio (nada secreto). */
class Ajustes(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** Por defecto, la app de verdad. */
    var paquete: String
        get() = prefs.getString("paquete", null)?.takeIf { Paquetes.permitido(it) } ?: Paquetes.REAL
        set(v) {
            require(Paquetes.permitido(v))
            prefs.edit { putString("paquete", v) }
        }

    var cargarDemo: Boolean
        get() = prefs.getBoolean("cargar_demo", true)
        set(v) = prefs.edit { putBoolean("cargar_demo", v) }

    var pasosMax: Int
        get() = prefs.getInt("pasos_max", 80)
        set(v) = prefs.edit { putInt("pasos_max", v.coerceIn(1, 300)) }

    var tokensMax: Long
        get() = prefs.getLong("tokens_max", 1_500_000)
        set(v) = prefs.edit { putLong("tokens_max", v.coerceIn(10_000, 20_000_000)) }

    val limites: Limites get() = Limites(pasosMax, tokensMax)
}

/** Las últimas revisiones, en el almacenamiento privado de la app (no se exporta: allowBackup="false"). */
class AlmacenRevisiones(context: Context) {
    private val carpeta = File(context.applicationContext.filesDir, "revisiones")

    fun guardar(r: Resultado) {
        carpeta.mkdirs()
        File(carpeta, "revision-${r.fecha}.json").writeText(Guardado.aJson(r))
        archivos().drop(MAXIMO).forEach { it.delete() }
    }

    fun todas(): List<Resultado> = archivos().mapNotNull { Guardado.desdeJson(it.readText()) }

    fun borrar(r: Resultado) {
        File(carpeta, "revision-${r.fecha}.json").delete()
    }

    private fun archivos(): List<File> =
        carpeta.listFiles { f -> f.name.startsWith("revision-") && f.name.endsWith(".json") }
            ?.sortedByDescending { it.name.removePrefix("revision-").removeSuffix(".json").toLongOrNull() ?: 0 }
            .orEmpty()

    companion object {
        const val MAXIMO = 10
    }
}
