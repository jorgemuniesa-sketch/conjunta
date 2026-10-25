package es.carteraconjunta.core.avisos

import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Tenencia
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Participaciones
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * Lo que dice cómo está este móvil y los avisos que salen de ello (ver *Estado de este móvil* en docs/PLAN.md): los
 * móviles que no se pasan cambios, una cuenta que nadie lee, las notificaciones de Trade Republic que dejan de llegar,
 * las tareas de fondo que Android retrasa y la cartera por cuadrar. Sin Android: la app lee el sistema y Room y lo
 * pasa aquí.
 */

/** El nombre de la versión de la app ("1.0.42", "1.0.42-prueba"), para saber cuál de los dos móviles va por detrás. */
object VersionApp {
    private val NUMEROS = Regex("""(\d+)\.(\d+)\.(\d+)""")

    /** Menor que 0 si [a] es anterior a [b], mayor si es posterior y 0 si son la misma; null si alguna no se entiende. */
    fun comparar(a: String?, b: String?): Int? {
        val x = numeros(a) ?: return null
        val y = numeros(b) ?: return null
        return x.zip(y).map { (i, j) -> i.compareTo(j) }.firstOrNull { it != 0 } ?: 0
    }

    private fun numeros(v: String?): List<Long>? =
        v?.let { NUMEROS.find(it) }?.groupValues?.drop(1)?.map { it.toLongOrNull() ?: return null }
}

/** Por qué los dos móviles no se pasan cambios, cuando no se arregla solo: otra versión de la app o la hora de uno. */
enum class Atasco { VERSION, RELOJ }

/**
 * Cómo deja Android trabajar a la app en segundo plano según lo que se usa (el «App Standby» del sistema). Cuanto
 * menos se abre, más retrasa sus tareas: [OCASIONAL] y [RESTRINGIDA] las retrasan horas.
 */
enum class NivelUso {
    ACTIVA, DIARIA, FRECUENTE, OCASIONAL, RESTRINGIDA;

    /** Con este nivel, Android retrasa las tareas de fondo (las lecturas de la mañana, los turnos de la wifi) horas. */
    val retrasa: Boolean get() = this == OCASIONAL || this == RESTRINGIDA

    companion object {
        /** El nivel de un valor de `UsageStatsManager.STANDBY_BUCKET_*`; null si no es ninguno. */
        fun deAndroid(cubo: Int): NivelUso? = when {
            cubo <= 0 -> null
            cubo <= 10 -> ACTIVA
            cubo <= 20 -> DIARIA
            cubo <= 30 -> FRECUENTE
            cubo <= 40 -> OCASIONAL
            else -> RESTRINGIDA
        }

        /**
         * El nivel con la app sin usar: el último al que la pasó Android que no sea [ACTIVA] ([cambios], hora y valor
         * de Android). Mientras se mira, la app está abierta y Android la tiene siempre como activa: eso no dice nada.
         * null si no se sabe (Android no ha dicho ninguno en el tiempo que se mira).
         */
        fun sinUsar(cambios: List<Pair<Long, Int>>): NivelUso? =
            cambios.sortedBy { it.first }.mapNotNull { deAndroid(it.second) }.lastOrNull { it != ACTIVA }
    }
}

/** Las notificaciones de Trade Republic dejan de leerse: desde [desde], hace [dias] días, con [sinConcepto] movimientos sin él. */
data class LectorCallado(val desde: Long, val dias: Int, val sinConcepto: Int)

/** La cartera de una persona por cuadrar: su último dato real es de [desde] y desde entonces hay [compras] calculadas. */
data class PorCuadrar(val desde: LocalDate, val dias: Int, val compras: Int)

object ReglasEstado {
    private const val DIA_MS = 24L * 60 * 60 * 1000

    /** Días sin que nadie lea una cuenta (su `last_sync`, común a los dos móviles) para avisar: hay dos lecturas al día. */
    const val DIAS_CUENTA_SIN_LEER = 2

    /** Días sin leer ninguna notificación de Trade Republic o Google Wallet para sospechar que el servicio no las recibe. */
    const val DIAS_LECTOR_CALLADO = 3

    /** Movimientos sin concepto en la Trade Republic de este móvil, en ese tiempo, para avisar: uno suelto puede no tener notificación. */
    const val MINIMO_SIN_CONCEPTO = 2

    /** Lo que puede llegar tarde una tarea diaria sin que se diga: Android la adelanta o retrasa un poco siempre. */
    val RETRASO_NORMAL: Duration = Duration.ofHours(2)

    /** Una tarea diaria que lleva más de esto sin correr se ha quedado parada (Android no la deja). */
    val DIARIA_PARADA: Duration = Duration.ofHours(36)

    /**
     * Cuándo pasó algo de las tareas de fondo, con su hora, que es lo que importa de ellas: «hoy a las 8:04», «ayer a
     * las 13:40», «el lunes a las 8:00» y, de hace más de una semana, «el 3 oct».
     */
    fun cuando(momento: Long, ahora: Long, zona: ZoneId): String {
        val entonces = Instant.ofEpochMilli(momento).atZone(zona)
        val dias = ChronoUnit.DAYS.between(entonces.toLocalDate(), Instant.ofEpochMilli(ahora).atZone(zona).toLocalDate())
        val hora = (if (entonces.hour == 1) "a la " else "a las ") + entonces.hour + ":" + entonces.minute.toString().padStart(2, '0')
        return when (dias) {
            0L -> "hoy $hora"
            1L -> "ayer $hora"
            in 2L..6L -> "el ${Fechas.DIAS[entonces.dayOfWeek.value - 1]} $hora"
            else -> "el " + Fechas.corta(entonces.toLocalDate(), Instant.ofEpochMilli(ahora).atZone(zona).toLocalDate())
        }
    }

    /** Un retraso dicho en horas: «40 min», «5 h», «5 h y media»… redondeado a la media hora a partir de una hora. */
    fun retrasoDicho(retraso: Duration): String {
        val minutos = retraso.toMinutes()
        // Con un espacio que no se parte: «17 h» no se separa en dos líneas.
        if (minutos < 60) return "$minutos\u00A0min"
        val medias = (minutos + 15) / 30
        val horas = medias / 2
        return if (medias % 2 == 0L) "$horas\u00A0h" else "$horas\u00A0h y media"
    }

    /** Días enteros desde [desde] hasta [ahora]. */
    fun dias(desde: Long, ahora: Long): Int = ((ahora - desde) / DIA_MS).toInt().coerceAtLeast(0)

    /**
     * Días que lleva una cuenta sin leerse, si son [DIAS_CUENTA_SIN_LEER] o más; null si se ha leído hace menos o
     * nunca (recién conectada: se lee al conectarla).
     */
    fun diasSinLeer(ultimaLectura: Long?, ahora: Long): Int? =
        ultimaLectura?.let { dias(it, ahora) }?.takeIf { it >= DIAS_CUENTA_SIN_LEER }

    /**
     * Si las notificaciones de Trade Republic han dejado de llegar a la app: el permiso está dado, no se ha leído
     * ninguna desde hace [DIAS_LECTOR_CALLADO] días o más y en ese tiempo han llegado [MINIMO_SIN_CONCEPTO] movimientos
     * o más sin concepto a la Trade Republic de quien usa este móvil ([sinConcepto], sus fechas). Se cuenta desde la
     * última leída o, si es más tarde, desde que se vio el permiso dado ([activoDesde]): justo tras darlo no hay
     * ninguna leída y lo de antes no cuenta. Solo los movimientos de días posteriores al de esa hora: los del mismo día
     * pudieron llegar antes que ella.
     */
    fun lectorCallado(
        permiso: Boolean,
        ultimaLeida: Long?,
        activoDesde: Long?,
        sinConcepto: List<LocalDate>,
        ahora: Long,
        zona: ZoneId,
    ): LectorCallado? {
        if (!permiso) return null
        val desde = listOfNotNull(ultimaLeida, activoDesde).maxOrNull() ?: return null
        val dias = dias(desde, ahora)
        if (dias < DIAS_LECTOR_CALLADO) return null
        val dia = Instant.ofEpochMilli(desde).atZone(zona).toLocalDate()
        val cuantos = sinConcepto.count { it.isAfter(dia) }
        return if (cuantos >= MINIMO_SIN_CONCEPTO) LectorCallado(desde, dias, cuantos) else null
    }

    /**
     * Lo tarde que corrió una tarea diaria programada a la [hora] de [zona], si corrió en [corrio]: el tiempo desde la
     * última vez que tocaba. Media hora antes de la hora cuenta como a su hora (Android la adelanta un poco a veces).
     */
    fun retraso(corrio: Long, hora: LocalTime, zona: ZoneId): Duration {
        val cuando = Instant.ofEpochMilli(corrio).atZone(zona)
        val hoy = cuando.with(hora)
        val tocaba = when {
            !hoy.isAfter(cuando) -> hoy
            Duration.between(cuando, hoy) <= ADELANTO -> return Duration.ZERO
            else -> hoy.minusDays(1)
        }
        return Duration.between(tocaba, cuando)
    }

    private val ADELANTO: Duration = Duration.ofMinutes(30)

    /** Si una tarea diaria que corrió por última vez en [ultima] lleva parada: más de [DIARIA_PARADA] sin correr. */
    fun diariaParada(ultima: Long, ahora: Long): Boolean = ahora - ultima > DIARIA_PARADA.toMillis()

    /**
     * La cartera de [persona] por cuadrar con Trade Republic, con la misma regla que la pestaña Cartera: hay compras
     * calculadas por la app desde el último dato real (la partida o el último cuadre) y el más antiguo de esos datos, de
     * los ETF que tiene hoy, es de hace [diasParaCuadrar] días o más. null si no toca.
     */
    fun porCuadrar(
        persona: Persona,
        partida: List<Participaciones>,
        compras: List<Compra>,
        cuadres: List<Cuadre>,
        hoy: LocalDate,
        diasParaCuadrar: Long,
    ): PorCuadrar? {
        val suyas = Tenencia.todas(partida, compras, cuadres).filter { it.persona == persona }
        var desde: LocalDate? = null
        var calculadas = 0
        for (t in suyas) {
            val estado = t.estado(hoy)
            if (estado.participaciones.signum() <= 0) continue
            val real = estado.cuadre ?: t.desde ?: continue
            if (desde == null || real.isBefore(desde)) desde = real
            calculadas += compras.count {
                it.persona == persona && it.isin == t.isin && !it.fecha.isAfter(hoy) && (estado.cuadre == null || it.fecha.isAfter(estado.cuadre))
            }
        }
        val real = desde ?: return null
        if (calculadas == 0 || real.plusDays(diasParaCuadrar).isAfter(hoy)) return null
        return PorCuadrar(real, ChronoUnit.DAYS.between(real, hoy).toInt(), calculadas)
    }
}
