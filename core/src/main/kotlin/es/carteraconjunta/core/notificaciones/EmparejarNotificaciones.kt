package es.carteraconjunta.core.notificaciones

import es.carteraconjunta.core.Fechas
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Qué notificación va a qué movimiento sin texto de la cuenta de Trade Republic (ver *Notificaciones de Trade Republic*
 * en docs/PLAN.md):
 *
 * - El movimiento tiene el mismo importe exacto, con el signo que dice el tipo de la notificación (un pago sale, una
 *   devolución entra), y su fecha va del día de la notificación (en Madrid) a [DIAS_DESPUES] días después: la fecha
 *   contable suele ir uno o dos días tarde. Si el aviso llegó de madrugada (antes de [HASTA_MADRUGADA] en Madrid), vale
 *   también el día anterior: un pago a las 23:59 avisado a las 00:00, o uno de pasada la medianoche que el banco apunta
 *   con su fecha en UTC, lleva la del día anterior. A otra hora no: el aviso de un café el martes por la mañana no se
 *   queda con el café igual del lunes, que también llega sin concepto, y espera al suyo. Solo se emparejan importes en
 *   euros, la moneda de la cuenta.
 * - Una compra o una venta de valores que no encuentra su importe exacto prueba con el euro de comisión de Trade
 *   Republic (una compra saca 1 € más; una venta deja 1 € menos).
 * - Las notificaciones van por orden de hora y cada una se lleva el movimiento libre más cercano en fecha (a igualdad de
 *   distancia, el de después, que es lo habitual, y después el de identificador menor). Así, con dos pagos iguales, el primero se lleva el primer movimiento. Una notificación va a
 *   un solo movimiento y un movimiento recibe una sola notificación.
 *
 * Es una función pura y no depende del orden de las listas.
 */
object EmparejarNotificaciones {

    const val DIAS_DESPUES = 5L

    /** Días antes del de la notificación que puede llevar su movimiento, si llegó de madrugada (ver arriba). */
    const val DIAS_ANTES = 1L

    /** Hasta qué hora de Madrid un aviso es «de madrugada» y su movimiento puede llevar la fecha del día anterior. */
    val HASTA_MADRUGADA: LocalTime = LocalTime.of(2, 0)

    /** La comisión de una orden suelta de Trade Republic, en céntimos. */
    const val COMISION = 100L

    /** Un movimiento sin texto de la cuenta de Trade Republic de quien recibe las notificaciones. */
    data class Libre(val cuentaId: String, val id: String, val fecha: LocalDate, val centimos: Long)

    data class Pareja(val capturada: Capturada, val movimiento: Libre)

    fun emparejar(capturadas: Collection<Capturada>, libres: Collection<Libre>): List<Pareja> {
        val quedan = libres.distinctBy { it.cuentaId to it.id }.toMutableList()
        val parejas = mutableListOf<Pareja>()
        for (c in capturadas.distinctBy { it.id }.sortedWith(compareBy({ it.hora }, { it.id }))) {
            val enMadrid = Instant.ofEpochMilli(c.hora).atZone(Fechas.MADRID)
            val dia = enMadrid.toLocalDate()
            val desde = if (enMadrid.toLocalTime().isBefore(HASTA_MADRUGADA)) dia.minusDays(DIAS_ANTES) else dia
            val elegido = importesBuscados(c).firstNotNullOfOrNull { centimos ->
                quedan.filter {
                    it.centimos == centimos && !it.fecha.isBefore(desde) && !it.fecha.isAfter(dia.plusDays(DIAS_DESPUES))
                }.minWithOrNull(
                    compareBy({ abs(ChronoUnit.DAYS.between(dia, it.fecha)) }, { it.fecha.isBefore(dia) }, { it.id }, { it.cuentaId }),
                )
            } ?: continue
            quedan -= elegido
            parejas += Pareja(c, elegido)
        }
        return parejas
    }

    /** Los importes con signo que puede tener su movimiento, el exacto primero. Ninguno si no se puede emparejar. */
    internal fun importesBuscados(c: Capturada): List<Long> {
        val tipo = TipoNotificacion.deId(c.tipo) ?: return emptyList()
        if (!tipo.mueveDinero || c.moneda != "EUR" || c.centimos <= 0) return emptyList()
        val exacto = tipo.signo * c.centimos
        return when (tipo) {
            TipoNotificacion.COMPRA -> listOf(exacto, exacto - COMISION)
            TipoNotificacion.VENTA -> listOf(exacto, exacto - COMISION).filter { it > 0 }
            else -> listOf(exacto)
        }
    }
}
