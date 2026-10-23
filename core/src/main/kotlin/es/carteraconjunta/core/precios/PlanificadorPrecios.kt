package es.carteraconjunta.core.precios

import es.carteraconjunta.core.modelo.Fondo
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Una llamada a EODHD: cierres de [fondo] entre [desde] y [hasta], ambos incluidos. */
data class PeticionPrecios(val fondo: Fondo, val desde: LocalDate, val hasta: LocalDate, val cargaInicial: Boolean)

/**
 * Lo que toca pedir en esta pasada. [aplazados] son los fondos atrasados que no caben en el
 * presupuesto: se recuperan en otra pasada, porque el tramo se calcula siempre desde lo guardado.
 */
data class PlanPrecios(val peticiones: List<PeticionPrecios>, val aplazados: List<Fondo>) {
    val alDia: Boolean get() = peticiones.isEmpty() && aplazados.isEmpty()
}

/**
 * Decide qué pedir a EODHD sin pasar del presupuesto de llamadas. Es una función pura: repetirla con
 * los mismos datos da el mismo plan, y tras guardar lo recibido ya no pide esos días.
 */
object PlanificadorPrecios {

    /** Por móvil y día: los dos móviles juntos quedan dentro de las 20 llamadas gratuitas de EODHD. */
    const val LLAMADAS_MAXIMAS_DIA = 10

    /** Lo que se espera para volver a pedir un fondo que se pidió sin que llegara su último cierre. */
    val ESPERA_SIN_CIERRE: Duration = Duration.ofHours(2)

    /** Un fondo sin ningún cierre de EODHD guardado se carga con el último año. */
    const val ANIOS_CARGA_INICIAL = 1L

    /**
     * @param ultimoCierrePorIsin fecha del último cierre de EODHD guardado de cada fondo. Los precios a mano no
     *   cuentan: si contaran, un precio a mano daría por descargados todos los días anteriores y los cierres que
     *   faltan no se pedirían nunca. Un fondo que solo tiene precios a mano se trata como uno sin precios. El tramo
     *   pedido incluye los días con precio a mano, y el cierre de EODHD de esos días sustituye al precio a mano.
     * @param ahora momento de la pasada; decide si el cierre de hoy ya está publicado.
     * @param presupuesto llamadas que quedan hoy (ver [presupuestoRestante]); nunca se pasa de
     *   [LLAMADAS_MAXIMAS_DIA].
     * @param pedidosSinCierre cuándo se pidió por última vez cada fondo sin que llegara su último cierre (EODHD aún no lo
     *   había publicado). Durante [ESPERA_SIN_CIERRE] no se vuelve a pedir: si no, cada vez que se abre la app pasadas
     *   las 18:00 gastaría una llamada por ETF para nada. La carga inicial no espera.
     */
    fun planificar(
        fondos: List<Fondo>,
        ultimoCierrePorIsin: Map<String, LocalDate>,
        ahora: Instant,
        presupuesto: Int,
        pedidosSinCierre: Map<String, Instant> = emptyMap(),
    ): PlanPrecios {
        val objetivo = CalendarioXetra.ultimoCierreDisponible(ahora)
        val pendientes = fondos
            .filter { it.ticker.isNotBlank() }
            .distinctBy { it.isin }
            .mapNotNull { fondo -> peticion(fondo, ultimoCierrePorIsin[fondo.isin], objetivo) }
            .filter { p -> p.cargaInicial || pedidosSinCierre[p.fondo.isin]?.let { ahora.isBefore(it.plus(ESPERA_SIN_CIERRE)) } != true }
            // Primero los que no tienen precio y luego los más atrasados; el ISIN desempata.
            .sortedWith(compareBy({ it.cargaInicial.not() }, { it.desde }, { it.fondo.isin }))
        val cupo = presupuesto.coerceIn(0, LLAMADAS_MAXIMAS_DIA)
        return PlanPrecios(
            peticiones = pendientes.take(cupo),
            aplazados = pendientes.drop(cupo).map { it.fondo },
        )
    }

    /**
     * Llamadas que quedan hoy a este móvil. Cuenta todas las peticiones hechas, también las que
     * fallaron, porque EODHD también las cobra.
     */
    fun presupuestoRestante(llamadasHechasHoy: Int): Int =
        (LLAMADAS_MAXIMAS_DIA - llamadasHechasHoy).coerceIn(0, LLAMADAS_MAXIMAS_DIA)

    /**
     * Día al que se apunta cada llamada en el contador. EODHD pone su cupo a cero a medianoche GMT,
     * así que se cuenta por día UTC: si se contara por día de Madrid, un móvil podría gastar 10
     * llamadas antes y 10 después de las 00:00 de Madrid dentro del mismo día de EODHD.
     */
    fun diaDelContador(ahora: Instant): LocalDate = ahora.atZone(ZoneOffset.UTC).toLocalDate()

    private fun peticion(fondo: Fondo, ultima: LocalDate?, objetivo: LocalDate): PeticionPrecios? {
        if (ultima == null) {
            return PeticionPrecios(fondo, objetivo.minusYears(ANIOS_CARGA_INICIAL), objetivo, cargaInicial = true)
        }
        if (!ultima.isBefore(objetivo)) return null
        return PeticionPrecios(fondo, CalendarioXetra.siguiente(ultima), objetivo, cargaInicial = false)
    }
}
