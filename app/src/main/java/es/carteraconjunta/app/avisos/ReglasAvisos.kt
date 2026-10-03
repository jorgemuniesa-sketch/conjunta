package es.carteraconjunta.app.avisos

import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.EstadoCuenta
import java.time.DayOfWeek
import java.time.LocalDate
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

    data class PermisoCaduca(override val clave: String, val cuenta: String, val dias: Int) : Aviso() {
        override val tipo get() = TipoAviso.PERMISO
    }

    data class CuentaCaducada(override val clave: String, val cuenta: String) : Aviso() {
        override val tipo get() = TipoAviso.CUENTA
    }

    data class CuentaConError(override val clave: String, val cuenta: String) : Aviso() {
        override val tipo get() = TipoAviso.CUENTA
    }

    data class LecturasFallidas(override val clave: String, val veces: Int) : Aviso() {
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

/** Fallos seguidos de la lectura de bancos desde la última que fue bien. */
data class RachaFallos(val primeraId: Long, val veces: Int)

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

    /** Permisos que caducan en 14 y en 3 días, cuentas caducadas y cuentas con error. Solo cuentas vivas. */
    fun cuentas(cuentas: List<CuentaE>, ahora: Long): List<Aviso> = cuentas.filter { !it.borrado }.mapNotNull { c ->
        val nombre = nombreCuenta(c)
        val hasta = c.consentUntil
        when {
            c.status == EstadoCuenta.CADUCADA.id || (hasta != null && hasta <= ahora) ->
                Aviso.CuentaCaducada("caducada:${c.id}", nombre)
            c.status == EstadoCuenta.ERROR.id -> Aviso.CuentaConError("error:${c.id}", nombre)
            hasta == null -> null
            else -> {
                val dias = diasRestantes(hasta, ahora)
                when {
                    dias <= AVISO_CERCANO -> Aviso.PermisoCaduca("permiso$AVISO_CERCANO:${c.id}:$hasta", nombre, dias)
                    dias <= AVISO_LEJANO -> Aviso.PermisoCaduca("permiso$AVISO_LEJANO:${c.id}:$hasta", nombre, dias)
                    else -> null
                }
            }
        }
    }

    /** Aviso si la lectura de bancos ha fallado al menos dos veces seguidas; uno por racha. */
    fun lecturas(racha: RachaFallos?): Aviso? =
        racha?.takeIf { it.veces >= FALLOS_SEGUIDOS }?.let { Aviso.LecturasFallidas("lecturas:${it.primeraId}", it.veces) }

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
     * Semana del resumen: de lunes a domingo, la del último domingo. Toca el domingo y, si ese día no se pudo (móvil
     * apagado), el lunes; después ya no, para no mandar un resumen viejo. null si hoy no toca.
     */
    fun semanaDelResumen(hoy: LocalDate): ClosedRange<LocalDate>? {
        val domingo = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        if (ChronoUnit.DAYS.between(domingo, hoy) > 1) return null
        return domingo.minusDays(6)..domingo
    }

    fun resumen(semana: ClosedRange<LocalDate>, ingresos: Dinero, gastos: Dinero): Aviso =
        Aviso.ResumenSemanal("resumen:${semana.endInclusive}", semana.start, semana.endInclusive, ingresos, gastos)

    /** Alias si lo tiene; si no, banco y nombre de la cuenta. Nunca el saldo ni el IBAN. */
    fun nombreCuenta(c: CuentaE): String =
        c.alias?.takeIf { it.isNotBlank() }?.trim() ?: "${c.bank} (${c.name})"
}
