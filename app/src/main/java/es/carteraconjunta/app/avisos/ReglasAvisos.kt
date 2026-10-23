package es.carteraconjunta.app.avisos

import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.HistorialLecturas
import es.carteraconjunta.core.banco.MotivoLectura
import es.carteraconjunta.core.banco.PasadaLectura
import es.carteraconjunta.core.banco.noEsFallo
import es.carteraconjunta.core.modelo.EstadoCuenta
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Tipo de aviso: cada uno tiene su notificación, que el siguiente aviso del mismo tipo sustituye. Con [seRetira], la
 * notificación se quita sola cuando ya no queda ninguna situación de ese tipo (el permiso se renovó, los móviles se
 * sincronizaron…); el resumen y el aviso de prueba no avisan de nada que arreglar y se quedan hasta que se descartan.
 */
enum class TipoAviso(val idNotificacion: Int, val seRetira: Boolean = true) {
    PERMISO(101), CUENTA(102), LECTURAS(103), SINCRONIZAR(104),
    RESUMEN(105, seRetira = false), PRUEBA(106, seRetira = false),
}

/**
 * Un aviso. [clave] identifica la situación que lo provoca: mientras siga igual, el aviso no se repite; si la
 * situación desaparece y vuelve (un permiso renovado que vuelve a caducar), la clave es otra o se olvidó, y se avisa.
 * Ningún aviso lleva importes de una cuenta: como mucho el nombre del banco o el alias.
 */
sealed class Aviso {
    abstract val clave: String
    abstract val tipo: TipoAviso

    /**
     * [renueva]: el nombre de quien conectó la cuenta si no es la persona de este móvil. El permiso solo se renueva en el
     * móvil de quien lo dio (con su clave de Enable Banking); en el otro se dice quién tiene que hacerlo.
     */
    data class PermisoCaduca(override val clave: String, val cuenta: String, val dias: Int, val renueva: String? = null) : Aviso() {
        override val tipo get() = TipoAviso.PERMISO
    }

    data class CuentaCaducada(override val clave: String, val cuenta: String, val renueva: String? = null) : Aviso() {
        override val tipo get() = TipoAviso.CUENTA
    }

    data class CuentaConError(override val clave: String, val cuenta: String) : Aviso() {
        override val tipo get() = TipoAviso.CUENTA
    }

    /**
     * [motivo]: por qué falló la última, si se sabe ([HistorialLecturas.motivo]); [cuenta], de qué cuenta, como la llaman
     * las notas.
     */
    data class LecturasFallidas(
        override val clave: String,
        val veces: Int,
        val motivo: MotivoLectura? = null,
        val cuenta: String? = null,
    ) : Aviso() {
        override val tipo get() = TipoAviso.LECTURAS
    }

    data class SinSincronizar(override val clave: String, val dias: Int) : Aviso() {
        override val tipo get() = TipoAviso.SINCRONIZAR
    }

    /** Ingresos y gastos de la semana en la vista Total (todas las cuentas juntas), nunca de una cuenta. */
    data class ResumenSemanal(
        override val clave: String,
        val desde: LocalDate,
        val hasta: LocalDate,
        val ingresos: Dinero,
        val gastos: Dinero,
    ) : Aviso() {
        override val tipo get() = TipoAviso.RESUMEN
        val ahorro: Dinero get() = ingresos - gastos
    }
}

/**
 * Fallos seguidos de la lectura de bancos desde la última que fue bien, y la nota de la última que falló (para decir
 * por qué).
 */
data class RachaFallos(val primeraId: Long, val veces: Int, val ultimaNota: String? = null)

/** Reglas de los avisos, sin Android ni base de datos: reciben lo leído y devuelven los avisos que tocan hoy. */
object ReglasAvisos {
    const val DIA_MS = 24L * 60 * 60 * 1000
    const val AVISO_LEJANO = 14
    const val AVISO_CERCANO = 3
    const val FALLOS_SEGUIDOS = 2
    const val DIAS_SIN_SINCRONIZAR = 7

    /** Días que faltan hasta [hasta], redondeando hacia arriba (lo mismo que muestra la pantalla de las cuentas). */
    fun diasRestantes(hasta: Long, ahora: Long): Int =
        if (hasta <= ahora) 0 else ((hasta - ahora + DIA_MS - 1) / DIA_MS).toInt()

    /**
     * Permisos que caducan en 14 y en 3 días, cuentas caducadas y cuentas con error. Solo cuentas vivas.
     *
     * El permiso lo renueva quien conectó la cuenta, en su móvil: en el de la otra persona ([yo] distinto de
     * `connected_by`) el aviso dice quién tiene que hacerlo ([nombreDe]) en vez de pedir que se reconecte aquí, que
     * cambiaría quién la conectó y dejaría caducada la sesión del otro.
     */
    fun cuentas(
        cuentas: List<CuentaE>,
        ahora: Long,
        yo: Persona? = null,
        nombreDe: (Persona) -> String = { it.id },
    ): List<Aviso> = cuentas.filter { !it.borrado }.mapNotNull { c ->
        val nombre = nombreCuenta(c)
        val hasta = c.consentUntil
        val renueva = Persona.entries.firstOrNull { it.id == c.connectedBy }?.takeIf { yo != null && it != yo }?.let(nombreDe)
        when {
            c.status == EstadoCuenta.CADUCADA.id || (hasta != null && hasta <= ahora) ->
                Aviso.CuentaCaducada("caducada:${c.id}", nombre, renueva)
            c.status == EstadoCuenta.ERROR.id -> Aviso.CuentaConError("error:${c.id}", nombre)
            hasta == null -> null
            else -> {
                val dias = diasRestantes(hasta, ahora)
                when {
                    dias <= AVISO_CERCANO -> Aviso.PermisoCaduca("permiso$AVISO_CERCANO:${c.id}:$hasta", nombre, dias, renueva)
                    dias <= AVISO_LEJANO -> Aviso.PermisoCaduca("permiso$AVISO_LEJANO:${c.id}:$hasta", nombre, dias, renueva)
                    else -> null
                }
            }
        }
    }

    /**
     * Aviso si la lectura de bancos ha fallado al menos dos veces seguidas; uno por racha. Con el motivo de la última
     * que falló, el primero que es un fallo de verdad: lo que no lo es (páginas pendientes, tope de peticiones, la
     * cuenta de la otra persona) no cuenta como fallo de la pasada (ver `LectorBancos`), pero puede ir en su nota.
     */
    fun lecturas(racha: RachaFallos?): Aviso? {
        val r = racha?.takeIf { it.veces >= FALLOS_SEGUIDOS } ?: return null
        val problema = r.ultimaNota?.let { HistorialLecturas.leer(PasadaLectura(Instant.EPOCH, false, it, false)) }
            ?.problemas?.firstOrNull { !it.motivo.noEsFallo }
        return Aviso.LecturasFallidas("lecturas:${r.primeraId}", r.veces, problema?.motivo, problema?.cuenta)
    }

    /**
     * Aviso si los móviles están emparejados y llevan 7 días o más sin sincronizar. [desde] es la última
     * sincronización que fue bien (o cuándo se vio emparejado por primera vez si nunca la hubo).
     */
    fun sincronizacion(emparejado: Boolean, desde: Long, ahora: Long): Aviso? {
        if (!emparejado) return null
        val dias = ((ahora - desde) / DIA_MS).toInt()
        return if (dias >= DIAS_SIN_SINCRONIZAR) Aviso.SinSincronizar("sinc:$desde", dias) else null
    }

    /**
     * Semana del resumen: de lunes a domingo, la que acabó el último domingo. Toca el lunes desde [HORA_RESUMEN], con la
     * semana entera ya leída (la lectura de la mañana de la persona 1 es a las 8:00) y, si ese día no se pudo (móvil
     * apagado), el martes; después ya no, para no mandar un resumen viejo. Nunca el domingo, con el día a medias. null si
     * ahora no toca.
     */
    fun semanaDelResumen(ahora: LocalDateTime): ClosedRange<LocalDate>? {
        val hoy = ahora.toLocalDate()
        val lunes = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val dias = ChronoUnit.DAYS.between(lunes, hoy)
        if (dias > 1 || (dias == 0L && ahora.toLocalTime().isBefore(HORA_RESUMEN))) return null
        val domingo = lunes.minusDays(1)
        return domingo.minusDays(6)..domingo
    }

    /** Desde qué hora del lunes sale el resumen: la de la revisión diaria (`TrabajoAvisos`), tras la lectura de la mañana. */
    val HORA_RESUMEN: LocalTime = LocalTime.of(9, 0)

    fun resumen(semana: ClosedRange<LocalDate>, ingresos: Dinero, gastos: Dinero): Aviso =
        Aviso.ResumenSemanal("resumen:${semana.endInclusive}", semana.start, semana.endInclusive, ingresos, gastos)

    /** Alias si lo tiene; si no, banco y nombre de la cuenta. Nunca el saldo ni el IBAN. */
    fun nombreCuenta(c: CuentaE): String =
        c.alias?.takeIf { it.isNotBlank() }?.trim() ?: "${c.bank} (${c.name})"
}
