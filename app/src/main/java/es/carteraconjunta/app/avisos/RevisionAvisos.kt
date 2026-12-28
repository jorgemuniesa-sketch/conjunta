package es.carteraconjunta.app.avisos

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.content.edit
import androidx.sqlite.db.SimpleSQLiteQuery
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.DIAS_PARA_CUADRAR
import es.carteraconjunta.app.cartera.aModelo
import es.carteraconjunta.app.notificaciones.Notificaciones
import es.carteraconjunta.app.notificaciones.notificaciones
import es.carteraconjunta.app.sincronizacion.MotivoFallo
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.core.avisos.Atasco
import es.carteraconjunta.core.avisos.PorCuadrar
import es.carteraconjunta.core.avisos.ReglasEstado
import es.carteraconjunta.core.avisos.TopeDiario
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    /** El último atasco de la sincronización que se vio; null si no hay o ya se resolvió. */
    fun atasco(): AtascoVisto? {
        val atasco = Atasco.entries.firstOrNull { it.name == prefs.getString(ATASCO, null) } ?: return null
        return AtascoVisto(atasco, prefs.getLong(ATASCO_CUANDO, 0L), prefs.getString(ATASCO_VERSION, null))
    }

    fun guardarAtasco(visto: AtascoVisto?) = prefs.edit(commit = true) {
        if (visto == null) {
            remove(ATASCO)
            remove(ATASCO_CUANDO)
            remove(ATASCO_VERSION)
        } else {
            putString(ATASCO, visto.atasco.name)
            putLong(ATASCO_CUANDO, visto.cuando)
            if (visto.suVersion != null) putString(ATASCO_VERSION, visto.suVersion) else remove(ATASCO_VERSION)
        }
    }

    /**
     * Desde cuándo se ve dado el permiso de leer las notificaciones (la primera vez que lo vio la revisión o la pantalla
     * del estado del móvil); 0 si no se ha visto. Con [dado] false se olvida: al volver a darlo, se cuenta de nuevo.
     */
    fun lectorDesde(dado: Boolean, ahora: Long): Long {
        if (!dado) {
            if (prefs.contains(LECTOR_DESDE)) prefs.edit(commit = true) { remove(LECTOR_DESDE) }
            return 0L
        }
        return prefs.getLong(LECTOR_DESDE, 0L).takeIf { it > 0 } ?: ahora.also { prefs.edit(commit = true) { putLong(LECTOR_DESDE, it) } }
    }

    private companion object {
        const val AVISADAS = "avisadas"
        const val EMPAREJADO_DESDE = "emparejado_desde"
        const val ATASCO = "atasco"
        const val ATASCO_CUANDO = "atasco_cuando"
        const val ATASCO_VERSION = "atasco_version"
        const val LECTOR_DESDE = "lector_desde"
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
    /** El último intento de sincronizar (bien o mal), para saber si se atascó por la versión o la hora. */
    private val ultimoIntento: () -> UltimaSincronizacion? = { null },
    /** El nombre de la versión de la app de este móvil. */
    private val versionApp: String = "",
    /** Las notificaciones de Trade Republic de este móvil: si hay permiso y la última leída; null si no se sabe. */
    private val lector: () -> EstadoLector? = { null },
    /** El tope de avisos del día, el mismo de los avisos inteligentes. */
    private val tope: TopeDelDia = TopeDelDia.SIN_TOPE,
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
    ): List<Aviso> = turnoDeAvisos.withLock { withContext(Dispatchers.IO) { revisarYa(puedeAvisar, retirar, publicar) } }

    private suspend fun revisarYa(puedeAvisar: Boolean, retirar: (List<TipoAviso>) -> Unit, publicar: (List<Aviso>) -> Unit): List<Aviso> {
        val inicio = ahora()
        val vigentes = candidatos(inicio)
        val claves = vigentes.map { it.clave }.toSet()
        val avisadas = memoria.avisadas()
        val nuevos = caben(if (puedeAvisar) vigentes.filter { it.clave !in avisadas } else emptyList())
        val resueltos = TipoAviso.entries.filter { tipo -> tipo.seRetira && vigentes.none { it.tipo == tipo } }
        if (resueltos.isNotEmpty()) retirar(resueltos)
        if (nuevos.isNotEmpty()) {
            val tipos = nuevos.map { it.tipo }.toSet()
            publicar(vigentes.filter { it.tipo in tipos })
        }
        memoria.guardarAvisadas((avisadas intersect claves) + nuevos.map { it.clave })
        registrar(inicio, nuevos.size, puedeAvisar)
        return nuevos
    }

    /**
     * En el momento en que una sincronización se atasca (otra versión de la app o la hora de un móvil): su aviso, si no
     * se ha dado ya y cabe hoy en el tope. No mira nada más: lo demás espera a la revisión diaria, que después no lo
     * repite (queda dado por avisado). Si no cabe, lo dará la revisión diaria cuando quepa. Devuelve el aviso publicado.
     */
    suspend fun revisarAtasco(puedeAvisar: Boolean, publicar: (List<Aviso>) -> Unit): Aviso? = turnoDeAvisos.withLock {
        withContext(Dispatchers.IO) {
            if (!puedeAvisar) return@withContext null
            val aviso = avisoDeSincronizacion(ahora()) as? Aviso.SincronizacionAtascada ?: return@withContext null
            val avisadas = memoria.avisadas()
            if (aviso.clave in avisadas || caben(listOf(aviso)).isEmpty()) return@withContext null
            publicar(listOf(aviso))
            memoria.guardarAvisadas(avisadas + aviso.clave)
            aviso
        }
    }

    /**
     * De [nuevos], los que salen hoy. Cada tipo es una notificación: la de un tipo con algún aviso sin tope sale siempre
     * (y lleva los demás de su tipo); las que solo traen avisos con tope ([Aviso.conTope]) gastan un aviso del día cada
     * una, de la más importante a la menos ([IMPORTANCIA]: sin pasarse cambios, los dos móviles se desvían en todo), y
     * las que no caben esperan a la revisión siguiente sin darse por avisadas.
     */
    private fun caben(nuevos: List<Aviso>): List<Aviso> {
        val siempre = nuevos.filter { !it.conTope }.map { it.tipo }.toSet()
        val conTope = nuevos.map { it.tipo }.filter { it !in siempre }.distinct().sortedBy { IMPORTANCIA.indexOf(it) }
        if (conTope.isEmpty()) return nuevos
        val salen = conTope.take(tope.libres())
        if (salen.isNotEmpty()) tope.gastar(salen.size)
        return nuevos.filter { it.tipo in siempre || it.tipo in salen }
    }

    /** Todos los avisos cuya situación se da ahora, ya avisados o no. */
    internal suspend fun candidatos(ahora: Long): List<Aviso> {
        val cuentas = db.bancos().leerCuentas()
        val quien = yo()
        val avisos = ArrayList<Aviso>()
        avisos += ReglasAvisos.cuentas(cuentas, ahora, quien, nombreDe)
        val lecturas = ReglasAvisos.lecturas(rachaDeFallos())
        lecturas?.let(avisos::add)
        avisos += ReglasAvisos.cuentasSinLeer(cuentas, ahora, quien, nombreDe, setOfNotNull((lecturas as? Aviso.LecturasFallidas)?.cuenta))
        avisoDeSincronizacion(ahora)?.let(avisos::add)
        val zona = AppConjunta.MADRID
        val estadoLector = lector()
        if (estadoLector != null) {
            val activo = memoria.lectorDesde(estadoLector.permiso, ahora).takeIf { it > 0 }
            val callado = quien?.let {
                ReglasEstado.lectorCallado(estadoLector.permiso, estadoLector.ultimaLeida, activo, sinConceptoDeTradeRepublic(db, it), ahora, zona)
            }
            ReglasAvisos.notificacionesParadas(callado)?.let(avisos::add)
        }
        val momento = Instant.ofEpochMilli(ahora).atZone(zona)
        if (quien != null) ReglasAvisos.cuadrar(quien, porCuadrar(quien, momento.toLocalDate()))?.let(avisos::add)
        val semana = ReglasAvisos.semanaDelResumen(momento.toLocalDateTime())
        // De una semana sin leer los bancos no se sabe nada: «0 € de gastos» sería mentira (y ya se avisa de que no se leen).
        val leida = semana != null && cuentas.any { c -> c.lastSync == null || Fechas.deMadrid(Instant.ofEpochMilli(c.lastSync)) >= semana.start }
        if (semana != null && leida) avisos += resumen(semana)
        return avisos
    }

    /** El aviso de la sincronización: el atasco si lo hay; si no, los días sin sincronizar. */
    private fun avisoDeSincronizacion(ahora: Long): Aviso? {
        val emparejados = emparejado()
        val desde = desdeSincronizacion(emparejados, ahora)
        // Si se sabe por qué no se sincronizan, eso es lo que se dice: el aviso de los días sin sincronizar sobraría.
        val atasco = ReglasAvisos.atasco(emparejados, atascoVisto(), desde, versionApp, yo()?.otra?.let(nombreDe))
        return atasco ?: ReglasAvisos.sincronizacion(emparejados, desde, ahora)
    }

    /**
     * El atasco de la sincronización que sigue sin resolverse: el del último intento si fue por la versión o la hora, o
     * el que se vio antes si después ha fallado por otra cosa (el otro móvil no se encontró). Uno que ya se resolvió (ha
     * ido bien después) se olvida.
     */
    private fun atascoVisto(): AtascoVisto? {
        val u = ultimoIntento()
        val atasco = when (u?.takeIf { !it.ok }?.motivo) {
            MotivoFallo.VERSION -> Atasco.VERSION
            MotivoFallo.RELOJ -> Atasco.RELOJ
            else -> null
        }
        if (u != null && atasco != null) {
            val visto = AtascoVisto(atasco, u.cuando, u.appOtro)
            if (visto != memoria.atasco()) memoria.guardarAtasco(visto)
            return visto
        }
        val anterior = memoria.atasco() ?: return null
        if (u != null && u.ok && u.cuando >= anterior.cuando) {
            memoria.guardarAtasco(null)
            return null
        }
        return anterior
    }

    /** La cartera de [persona] por cuadrar, con la regla y el plazo de la pestaña Cartera. */
    private suspend fun porCuadrar(persona: Persona, hoy: LocalDate): PorCuadrar? {
        val cartera = db.cartera()
        return ReglasEstado.porCuadrar(
            persona,
            cartera.participaciones().mapNotNull { it.aModelo() },
            cartera.leerCompras().mapNotNull { it.aModelo() },
            cartera.leerCuadres().mapNotNull { it.aModelo() },
            hoy,
            DIAS_PARA_CUADRAR,
        )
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
        /** De los tipos con tope, el más importante primero. */
        private val IMPORTANCIA = listOf(TipoAviso.SINCRONIZAR, TipoAviso.CUENTA, TipoAviso.NOTIFICACIONES, TipoAviso.CUADRAR)

        /** `sync_runs.kind` de la revisión de avisos. */
        const val TIPO_EJECUCION = "avisos"
    }
}

/**
 * Las revisiones de avisos van de una en una, las diarias y las inteligentes: las dos leen y gastan el mismo tope del
 * día ([MemoriaInteligente.delDia]), y a la vez podrían ver los dos el mismo hueco libre y dar un aviso de más.
 */
internal val turnoDeAvisos = Mutex()

/**
 * Avisa en el momento en que una sincronización se atasca por la versión o la hora ([RevisionAvisos.revisarAtasco]).
 * Lo llama el sincronizador al apuntar el fallo, fuera de su hilo.
 */
suspend fun AppConjunta.avisarAtascoDeSincronizacion() {
    if (!preferencias.configurada) return
    val notificador = Notificador(this)
    runCatching { revisionAvisos.revisarAtasco(notificador.puedeAvisar(), notificador::publicar) }
}

/** Si este móvil deja leer las notificaciones y cuándo leyó la última. */
data class EstadoLector(val permiso: Boolean, val ultimaLeida: Long?)

/** Cuántos avisos quedan hoy y gastarlos: el tope de [TopeDiario], compartido con los avisos inteligentes. */
interface TopeDelDia {
    fun libres(): Int
    fun gastar(cuantos: Int)

    companion object {
        val SIN_TOPE = object : TopeDelDia {
            override fun libres() = Int.MAX_VALUE
            override fun gastar(cuantos: Int) = Unit
        }

        /** El de los avisos inteligentes ([MemoriaInteligente.delDia]): lo que se gasta aquí ya no cabe allí. */
        fun de(memoria: MemoriaInteligente, hoy: () -> LocalDate): TopeDelDia = object : TopeDelDia {
            override fun libres() = (TopeDiario.MAXIMO - memoria.delDia(hoy()).enviados).coerceAtLeast(0)
            override fun gastar(cuantos: Int) = memoria.sumarEnviados(hoy(), cuantos)
        }
    }
}

/**
 * Las fechas de los movimientos vivos sin ningún texto (ni concepto ni contraparte) de la Trade Republic de [persona]:
 * los que esperan el comercio de una notificación de su móvil.
 */
internal fun sinConceptoDeTradeRepublic(db: BaseDatos, persona: Persona): List<LocalDate> {
    val sql = "SELECT m.date FROM movements m JOIN accounts a ON a.id = m.account_id " +
        "WHERE a.borrado = 0 AND m.borrado = 0 AND a.owner = ? AND a.bank LIKE '%Trade Republic%' " +
        "AND TRIM(m.description) = '' AND (m.counterparty IS NULL OR TRIM(m.counterparty) = '')"
    return db.query(SimpleSQLiteQuery(sql, arrayOf(Titular.de(persona).id))).use { c ->
        buildList { while (c.moveToNext()) runCatching { LocalDate.parse(c.getString(0)) }.getOrNull()?.let(::add) }
    }
}

/** Revisión de avisos de la app, una por proceso. */
val AppConjunta.revisionAvisos: RevisionAvisos
    get() = servicio("avisos.revision") {
        val emparejados = Emparejados(secretos)
        val estado = EstadoSincronizacion(this)
        // Si el almacén de secretos no se puede leer, se trata como no emparejado: el aviso de sincronizar no sale.
        val emparejado = { runCatching { emparejados.emparejado }.getOrDefault(false) }
        val version = runCatching { es.carteraconjunta.app.BuildInfo.versionName(this) }.getOrDefault("")
        val hoy = { Instant.ofEpochMilli(System.currentTimeMillis()).atZone(AppConjunta.MADRID).toLocalDate() }
        RevisionAvisos(
            db, MemoriaAvisos(this), emparejado, estado::ultimaBien, ::ahora, { preferencias.yo }, preferencias::nombre,
            ultimoIntento = estado::ultima,
            versionApp = version,
            lector = { EstadoLector(Notificaciones.activadas(this), notificaciones.capturas.value.ultima) },
            tope = TopeDelDia.de(MemoriaInteligente(this), hoy),
        )
    }
