package es.carteraconjunta.app.cartera

import android.content.Context
import androidx.core.content.edit
import androidx.room.withTransaction
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.precios.ErrorEodhd
import es.carteraconjunta.core.precios.PlanificadorPrecios
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate

/** Guarda precios por ISIN y fecha sin duplicar. */
class RepositorioPrecios(private val db: BaseDatos, private val origen: () -> String, private val ahora: () -> Long) {

    private val dao get() = db.cartera()

    suspend fun fondos(): List<Fondo> = dao.fondos().map { it.aModelo() }

    /**
     * Fecha del último cierre de EODHD guardado de cada ETF: hasta ahí está descargado. Un precio a mano no cuenta
     * como descargado, así que los cierres que falten antes de él (y el de su mismo día, que lo sustituye) se
     * siguen pidiendo. Un ETF que solo tiene precios a mano no sale: se trata como uno sin precios.
     */
    suspend fun ultimasFechas(): Map<String, LocalDate> =
        dao.ultimasFechas().mapNotNull { f -> runCatching { f.isin to LocalDate.parse(f.fecha) }.getOrNull() }.toMap()

    /**
     * Upsert por ISIN y fecha. Solo escribe lo que cambia, para no reenviar al otro móvil precios iguales. Un cierre
     * de EODHD sustituye al precio a mano del mismo día; un precio a mano sustituye a lo que hubiera ese día.
     *
     * @return número de precios nuevos o cambiados.
     */
    suspend fun guardar(precios: List<Precio>): Int = guardarCambiados(precios).size

    /** Como [guardar], y devuelve los precios nuevos o cambiados. */
    suspend fun guardarCambiados(precios: List<Precio>): List<Precio> = db.withTransaction {
        val cambiados = mutableListOf<Precio>()
        precios.groupBy { it.isin }.forEach { (isin, lista) ->
            val previos = lista.map { it.fecha.toString() }.chunked(LOTE).flatMap { dao.preciosDe(isin, it) }
                .associateBy { it.date }
            val nuevos = lista.filter { p ->
                val previo = previos[p.fecha.toString()]
                previo == null || previo.borrado || previo.source != p.fuente.id ||
                    // Un precio guardado que no se entiende cuenta como distinto: el nuevo lo sustituye.
                    runCatching { previo.price.toBigDecimal().compareTo(p.precio) != 0 }.getOrDefault(true)
            }
            if (nuevos.isNotEmpty()) {
                val t = ahora()
                val o = origen()
                dao.guardarPrecios(nuevos.map { it.aFila(t, o) })
                cambiados += nuevos
            }
        }
        cambiados
    }

    private companion object {
        /** SQLite admite como mucho 999 parámetros por consulta en las versiones antiguas. */
        const val LOTE = 500
    }
}

/** Llamadas a EODHD hechas por este móvil cada día UTC. No viaja al otro móvil: cada uno tiene su cupo. */
interface ContadorLlamadas {
    fun hechas(dia: LocalDate): Int
    fun sumar(dia: LocalDate)
}

/** Contador en las preferencias privadas del módulo. Guarda solo el día en curso. */
class ContadorPreferencias(context: Context) : ContadorLlamadas {
    private val prefs = context.getSharedPreferences("cartera_precios", Context.MODE_PRIVATE)

    override fun hechas(dia: LocalDate): Int =
        if (prefs.getString("dia", null) == dia.toString()) prefs.getInt("llamadas", 0) else 0

    override fun sumar(dia: LocalDate) {
        val nuevas = hechas(dia) + 1
        prefs.edit(commit = true) {
            putString("dia", dia.toString())
            putInt("llamadas", nuevas)
        }
    }
}

/**
 * Los fondos que se pidieron a EODHD sin que llegara su último cierre, y cuándo: no se vuelven a pedir hasta pasadas
 * [PlanificadorPrecios.ESPERA_SIN_CIERRE]. No viaja al otro móvil: cada uno gasta su cupo.
 */
interface MemoriaSinCierre {
    fun pedidos(): Map<String, Instant>
    fun anotar(isin: String, cuando: Instant)
    fun quitar(isin: String)

    companion object {
        /** No recuerda nada: cada pasada pide todo lo que falta. */
        val NINGUNA = object : MemoriaSinCierre {
            override fun pedidos(): Map<String, Instant> = emptyMap()
            override fun anotar(isin: String, cuando: Instant) = Unit
            override fun quitar(isin: String) = Unit
        }
    }
}

/** [MemoriaSinCierre] en las preferencias privadas del módulo, junto al contador de llamadas. */
class MemoriaSinCierrePreferencias(context: Context) : MemoriaSinCierre {
    private val prefs = context.getSharedPreferences("cartera_precios", Context.MODE_PRIVATE)

    override fun pedidos(): Map<String, Instant> = prefs.all.mapNotNull { (clave, valor) ->
        if (!clave.startsWith(PREFIJO) || valor !is Long) null else clave.removePrefix(PREFIJO) to Instant.ofEpochMilli(valor)
    }.toMap()

    override fun anotar(isin: String, cuando: Instant) = prefs.edit(commit = true) { putLong(PREFIJO + isin, cuando.toEpochMilli()) }

    override fun quitar(isin: String) {
        if (prefs.contains(PREFIJO + isin)) prefs.edit(commit = true) { remove(PREFIJO + isin) }
    }

    private companion object {
        const val PREFIJO = "sin_cierre."
    }
}

/** Lo que pasó en una pasada de precios. [error] es un mensaje de [ErrorEodhd], que nunca lleva la clave. */
data class ResultadoPasada(
    val llamadas: Int,
    val guardados: Int,
    val aplazados: Int,
    val error: String? = null,
    val sinClave: Boolean = false,
    /** El error es de red o de límite: tiene sentido reintentar más tarde. */
    val reintentar: Boolean = false,
    /** Los días de los cierres nuevos o cambiados: la foto de un día pasado se rehace con ellos. */
    val dias: Set<LocalDate> = emptySet(),
)

/**
 * Una pasada de precios: pide a EODHD lo que falta según [PlanificadorPrecios], sin pasar del cupo diario, y lo
 * guarda. Se puede repetir sin duplicar nada y recupera los días perdidos, porque el tramo sale de lo guardado.
 * Nunca registra la clave ni los precios en logs.
 */
class PasadaPrecios(
    private val db: BaseDatos,
    private val repo: RepositorioPrecios,
    private val contador: ContadorLlamadas,
    private val token: () -> String?,
    private val memoria: MemoriaSinCierre = MemoriaSinCierre.NINGUNA,
    private val cierres: (token: String, fondo: Fondo, desde: LocalDate, hasta: LocalDate) -> List<Precio>,
) {
    /** Una sola pasada a la vez en el proceso, para que el contador no se quede corto. */
    private val enCurso = Mutex()

    suspend fun ejecutar(ahora: Instant): ResultadoPasada = enCurso.withLock {
        val clave = token()
        if (clave.isNullOrBlank()) {
            return@withLock ResultadoPasada(0, 0, 0, sinClave = true).also { registrar(ahora, it) }
        }
        val dia = PlanificadorPrecios.diaDelContador(ahora)
        val plan = PlanificadorPrecios.planificar(
            repo.fondos(), repo.ultimasFechas(), ahora,
            PlanificadorPrecios.presupuestoRestante(contador.hechas(dia)),
            memoria.pedidos(),
        )
        var llamadas = 0
        var guardados = 0
        val dias = sortedSetOf<LocalDate>()
        var error: ErrorEodhd? = null
        for (peticion in plan.peticiones) {
            // Se cuenta antes de llamar: EODHD cobra también las peticiones que fallan.
            contador.sumar(dia)
            llamadas++
            try {
                val precios = cierres(clave, peticion.fondo, peticion.desde, peticion.hasta).filter { it.fuente == FuentePrecio.EODHD }
                val cambiados = repo.guardarCambiados(precios)
                guardados += cambiados.size
                cambiados.mapTo(dias) { it.fecha }
                // Sin el cierre que se buscaba (EODHD aún no lo ha publicado), no se vuelve a pedir en un rato.
                if (precios.none { it.fecha == peticion.hasta }) memoria.anotar(peticion.fondo.isin, ahora) else memoria.quitar(peticion.fondo.isin)
            } catch (e: ErrorEodhd) {
                error = e
                if (e.detieneLaPasada) break
            }
        }
        val reintentar = error is ErrorEodhd.ErrorRed
        ResultadoPasada(llamadas, guardados, plan.aplazados.size, error?.message, reintentar = reintentar, dias = dias)
            .also { registrar(ahora, it) }
    }

    private suspend fun registrar(ahora: Instant, r: ResultadoPasada) {
        val nota = when {
            r.sinClave -> "Falta la clave de EODHD"
            else -> buildString {
                append(when (r.guardados) { 0 -> "sin precios nuevos"; 1 -> "1 precio nuevo"; else -> "${r.guardados} precios nuevos" })
                if (r.aplazados > 0) append(", ${r.aplazados} ETF para otro día")
                r.error?.let { append(". ").append(it) }
            }
        }
        db.cartera().registrar(EjecucionE(kind = TIPO, startedAt = ahora.toEpochMilli(), ok = !r.sinClave && r.error == null, note = nota))
    }

    companion object {
        const val TIPO = "precios"
    }
}
