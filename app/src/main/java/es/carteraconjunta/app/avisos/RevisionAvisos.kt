package es.carteraconjunta.app.avisos

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.content.edit
import androidx.sqlite.db.SimpleSQLiteQuery
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.aModelo
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

/**
 * Lo que ya se avisó, en preferencias propias del módulo (sin secretos ni importes: solo claves de situación como
 * `permiso14:<cuenta>:<fecha>`). Se guardan solo las claves de situaciones que siguen vigentes, así que no crece.
 */
class MemoriaAvisos(context: Context) {
    private val prefs = context.getSharedPreferences("avisos", Context.MODE_PRIVATE)

    fun avisadas(): Set<String> = prefs.getStringSet(AVISADAS, null)?.toSet() ?: emptySet()

    fun guardarAvisadas(claves: Set<String>) = prefs.edit(commit = true) { putStringSet(AVISADAS, claves) }

    /** Primera vez que la revisión vio los móviles emparejados sin ninguna sincronización; 0 si no hay. */
    fun emparejadoDesde(): Long = prefs.getLong(EMPAREJADO_DESDE, 0L)

    fun guardarEmparejadoDesde(cuando: Long) = prefs.edit(commit = true) {
        if (cuando > 0) putLong(EMPAREJADO_DESDE, cuando) else remove(EMPAREJADO_DESDE)
    }

    private companion object {
        const val AVISADAS = "avisadas"
        const val EMPAREJADO_DESDE = "emparejado_desde"
    }
}

/**
 * Revisión diaria: lee Room y el estado de la sincronización, aplica [ReglasAvisos] y solo avisa de lo nuevo. Se puede
 * repetir las veces que haga falta sin avisar dos veces de lo mismo, y no hace peticiones externas. Cada revisión queda
 * en `sync_runs` con kind [TIPO_EJECUCION] (sin contenido: solo cuántos avisos).
 */
class RevisionAvisos(
    private val db: BaseDatos,
    private val memoria: MemoriaAvisos,
    private val emparejado: () -> Boolean,
    /** Hora de la última sincronización que fue bien según el módulo de sincronización; 0 si nunca. */
    private val ultimaSincronizacion: () -> Long,
    private val ahora: () -> Long,
    /** De quién es este móvil: el permiso de una cuenta se renueva en el móvil de quien la conectó. */
    private val yo: () -> Persona? = { null },
    /** El nombre de cada persona, para decir quién tiene que renovar un permiso. */
    private val nombreDe: (Persona) -> String = { it.id },
) {

    /**
     * Revisa y avisa. Si [puedeAvisar] es false (avisos desactivados en Android), no se publica nada ni se da nada
     * por avisado: se avisará cuando se activen, si la situación sigue. Devuelve los avisos nuevos, los que se dan por
     * avisados en esta revisión.
     *
     * [retirar] recibe los tipos de los que ya no hay nada que avisar, para quitar su notificación si seguía a la
     * vista. [publicar] recibe, de cada tipo con algún aviso nuevo, todo lo que sigue vigente de ese tipo: su
     * notificación sustituye a la anterior, y así el aviso de una cuenta no borra el de otra que sigue pendiente.
     */
    suspend fun revisar(
        puedeAvisar: Boolean,
        retirar: (List<TipoAviso>) -> Unit = {},
        publicar: (List<Aviso>) -> Unit,
    ): List<Aviso> = withContext(Dispatchers.IO) {
        val inicio = ahora()
        val vigentes = candidatos(inicio)
        val claves = vigentes.map { it.clave }.toSet()
        val avisadas = memoria.avisadas()
        val nuevos = if (puedeAvisar) vigentes.filter { it.clave !in avisadas } else emptyList()
        val resueltos = TipoAviso.entries.filter { tipo -> tipo.seRetira && vigentes.none { it.tipo == tipo } }
        if (resueltos.isNotEmpty()) retirar(resueltos)
        if (nuevos.isNotEmpty()) {
            val tipos = nuevos.map { it.tipo }.toSet()
            publicar(vigentes.filter { it.tipo in tipos })
        }
        memoria.guardarAvisadas((avisadas intersect claves) + nuevos.map { it.clave })
        registrar(inicio, nuevos.size, puedeAvisar)
        nuevos
    }

    /** Todos los avisos cuya situación se da ahora, ya avisados o no. */
    internal suspend fun candidatos(ahora: Long): List<Aviso> {
        val cuentas = db.bancos().leerCuentas()
        val avisos = ArrayList<Aviso>()
        avisos += ReglasAvisos.cuentas(cuentas, ahora, yo(), nombreDe)
        ReglasAvisos.lecturas(rachaDeFallos())?.let(avisos::add)
        val emparejados = emparejado()
        ReglasAvisos.sincronizacion(emparejados, desdeSincronizacion(emparejados, ahora), ahora)?.let(avisos::add)
        val semana = ReglasAvisos.semanaDelResumen(Instant.ofEpochMilli(ahora).atZone(AppConjunta.MADRID).toLocalDateTime())
        if (semana != null && cuentas.isNotEmpty()) avisos += resumen(semana)
        return avisos
    }

    private fun rachaDeFallos(): RachaFallos? {
        val desde = "(SELECT COALESCE(MAX(started_at), -1) FROM sync_runs WHERE kind = 'bancos' AND ok = 1)"
        val sql = "SELECT MIN(id), COUNT(*), " +
            "(SELECT note FROM sync_runs WHERE kind = 'bancos' AND ok = 0 ORDER BY started_at DESC, id DESC LIMIT 1) " +
            "FROM sync_runs WHERE kind = 'bancos' AND ok = 0 AND started_at > $desde"
        return db.query(SimpleSQLiteQuery(sql)).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) RachaFallos(c.getLong(0), c.getInt(1), c.getString(2)) else null
        }
    }

    /** Desde cuándo cuenta el plazo de 7 días sin sincronizar. */
    private fun desdeSincronizacion(emparejados: Boolean, ahora: Long): Long {
        if (!emparejados) {
            memoria.guardarEmparejadoDesde(0)
            return 0
        }
        val ultima = maxOf(ultimaSincronizacion(), ultimaSincronizacionRegistrada())
        if (ultima > 0) return ultima
        return memoria.emparejadoDesde().takeIf { it > 0 } ?: ahora.also(memoria::guardarEmparejadoDesde)
    }

    private fun ultimaSincronizacionRegistrada(): Long =
        db.query(SimpleSQLiteQuery("SELECT COALESCE(MAX(started_at), 0) FROM sync_runs WHERE kind = 'sincronizar' AND ok = 1"))
            .use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    /** Ingresos y gastos de la semana en la vista Total, con las mismas reglas que el resumen mensual. */
    private suspend fun resumen(semana: ClosedRange<LocalDate>): Aviso {
        val cuentas = db.movimientos().cuentas().mapNotNull { it.aModelo() }
        val desde = semana.start.toString()
        val hasta = semana.endInclusive.toString()
        val movimientos = db.movimientos().movimientos().filter { it.date in desde..hasta }.mapNotNull { it.aModelo() }
        val meses = Totales.porMes(movimientos, cuentas, Vista.TOTAL)
        return ReglasAvisos.resumen(semana, meses.map { it.ingresos }.suma(), meses.map { it.gastos }.suma())
    }

    private fun registrar(inicio: Long, avisos: Int, puedeAvisar: Boolean) {
        val v = ContentValues()
        v.put("kind", TIPO_EJECUCION)
        v.put("started_at", inicio)
        v.put("ok", 1)
        v.put("note", if (puedeAvisar) "$avisos avisos" else "avisos desactivados")
        db.openHelper.writableDatabase.insert("sync_runs", SQLiteDatabase.CONFLICT_ABORT, v)
    }

    companion object {
        /** `sync_runs.kind` de la revisión de avisos. */
        const val TIPO_EJECUCION = "avisos"
    }
}

/** Revisión de avisos de la app, una por proceso. */
val AppConjunta.revisionAvisos: RevisionAvisos
    get() = servicio("avisos.revision") {
        val emparejados = Emparejados(secretos)
        val estado = EstadoSincronizacion(this)
        // Si el almacén de secretos no se puede leer, se trata como no emparejado: el aviso de sincronizar no sale.
        val emparejado = { runCatching { emparejados.emparejado }.getOrDefault(false) }
        RevisionAvisos(db, MemoriaAvisos(this), emparejado, estado::ultimaBien, ::ahora, { preferencias.yo }, preferencias::nombre)
    }
