package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/*
 * El calendario de cobros y pagos de una vista: lo que se espera cada día de los próximos [Calendario.HORIZONTE_DIAS]
 * (las mismas series de «Próximos cargos», sin cortar a fin de mes), lo que ya ha llegado en lo que va de mes, el saldo
 * previsto de cada cuenta al acabar cada día y cómo se llega a la próxima nómina. Lo arma
 * [ProximosCargos.conCalendario] con la misma pasada que la previsión del mes. Sin textos: solo datos.
 */

/**
 * Cómo va un saldo entre dos días: con qué empieza, con qué acaba, lo más bajo y cuándo. Se mira al acabar cada día,
 * como en «Próximos cargos», y el saldo con el que empieza también cuenta: si ya es el más bajo, lo es el primer día.
 */
data class TramoDeSaldo(
    val desde: LocalDate,
    /** El último día del tramo; antes de [desde] si el tramo no tiene días (la nómina llega hoy). */
    val hasta: LocalDate,
    /** El saldo al empezar [desde]: el leído del banco, si [desde] es hoy. */
    val inicial: Dinero,
    /** El saldo al acabar [hasta]; [inicial] si el tramo no tiene días. */
    val final: Dinero,
    val minimo: Dinero,
    val diaMinimo: LocalDate,
    /** El primer día que acaba en negativo: [desde] si ya empieza así; null si no llega a estarlo. */
    val primerDiaEnNegativo: LocalDate?,
    /** Algo de lo previsto en el tramo es de importe aproximado. */
    val aproximado: Boolean,
) {
    val llegaAEstarEnNegativo: Boolean get() = primerDiaEnNegativo != null
}

/** El saldo previsto de una cuenta con saldo leído, de hoy al último día del calendario. */
data class SaldoEnCalendario(val cuentaId: String, val tramo: TramoDeSaldo)

/** Un día del calendario. */
data class DiaDelCalendario(
    val fecha: LocalDate,
    /** Lo que se espera ese día en las cuentas de la vista, como en «Próximos cargos»; lo atrasado, hoy. */
    val previstos: List<Previsto>,
    /** Lo que ya ha llegado ese día a las cuentas de la vista: solo hoy y antes. */
    val llegados: List<Movimiento>,
    /** El saldo previsto de cada cuenta con saldo al acabar el día, en el orden de las cuentas; vacío antes de hoy. */
    val saldos: Map<String, Dinero>,
) {
    /** La suma de [saldos]; null antes de hoy o si ninguna cuenta de la vista tiene saldo leído. */
    val saldo: Dinero? get() = saldos.values.takeIf { it.isNotEmpty() }?.suma()

    /** Lo que entra y no es un traspaso ni inversión: ingresos previstos y llegados. En positivo. */
    val entra: Dinero
        get() = previstos.filter { it.clase == ClasePrevisto.INGRESO }.map { it.importe }.suma() +
            llegados.filter { !Totales.cambiaDeSitio(it) && it.importe.centimos > 0 }.map { it.importe }.suma()

    /** Lo que sale y no es un traspaso ni inversión: cargos previstos y gastos llegados. En positivo. */
    val sale: Dinero
        get() = previstos.filter { it.clase == ClasePrevisto.CARGO }.map { it.importe }.suma() -
            llegados.filter { !Totales.cambiaDeSitio(it) && it.importe.centimos < 0 }.map { it.importe }.suma()

    /** Hay algún traspaso o inversión, previsto o llegado. */
    val cambiaDeSitio: Boolean
        get() = previstos.any { it.clase == ClasePrevisto.TRASPASO || it.clase == ClasePrevisto.INVERSION } ||
            llegados.any { Totales.cambiaDeSitio(it) }

    /** Lo que cambia el saldo de la vista ese día: un traspaso entre dos cuentas de la vista no lo cambia. */
    val neto: Dinero get() = previstos.map { it.efecto }.suma() + llegados.map { it.importe }.suma()

    /** Algo de lo previsto ese día es de importe aproximado. */
    val aproximado: Boolean get() = previstos.any { it.variable }

    val vacio: Boolean get() = previstos.isEmpty() && llegados.isEmpty()
}

/** Lo previsto en las cuentas de una vista de hoy a [hasta], y lo llegado desde el día 1 del mes. */
data class Calendario(
    val vista: Vista,
    val hoy: LocalDate,
    /** El día 1 del mes de hoy: desde ahí se enseña lo que ya ha llegado. */
    val desde: LocalDate,
    /** El último día previsto: hoy más [HORIZONTE_DIAS]. */
    val hasta: LocalDate,
    /** Un día por fecha, de [desde] a [hasta]. */
    val dias: List<DiaDelCalendario>,
    /** Una entrada por cuenta de la vista con saldo leído, en el orden de las cuentas. */
    val cuentas: List<SaldoEnCalendario>,
    /** El saldo de la vista (la suma de sus cuentas con saldo) de hoy a [hasta]; null si ninguna tiene saldo. */
    val total: TramoDeSaldo?,
    /**
     * La próxima nómina: el primer ingreso con categoría nómina que se espera en la vista (si se espera uno con
     * retraso, el siguiente) o, si la vista no cobra ninguna, en cualquier cuenta. null si no hay ninguna hasta [hasta].
     */
    val nomina: Previsto?,
    /** [nomina] llega a una cuenta de la vista. */
    val nominaEnLaVista: Boolean,
    /** El saldo de la vista de hoy al día antes de [nomina]; null sin nómina o sin saldo. */
    val hastaLaNomina: TramoDeSaldo?,
    /** Hay algo que se repite en la vista (recibos, ingresos, traspasos) o algún plan: sin nada, no hay calendario. */
    val conSeries: Boolean,
) {
    /** El día de [fecha], si está en el calendario. */
    fun dia(fecha: LocalDate): DiaDelCalendario? =
        ChronoUnit.DAYS.between(desde, fecha).takeIf { it >= 0 && it < dias.size }?.let { dias[it.toInt()] }

    /** Los días de hoy a [hasta], los que tienen saldo previsto. */
    val futuros: List<DiaDelCalendario> get() = dias.filter { !it.fecha.isBefore(hoy) }

    /** Los meses que toca el calendario, del de hoy al de [hasta]. */
    val meses: List<YearMonth>
        get() = generateSequence(YearMonth.from(desde)) { it.plusMonths(1) }.takeWhile { !it.isAfter(YearMonth.from(hasta)) }.toList()

    /** Lo previsto de hoy a [hasta], día a día. */
    val previstos: List<Previsto> get() = futuros.flatMap { it.previstos }

    /**
     * Los cargos y los ingresos de los primeros días del mes que viene, hasta el [HASTA_EL_DIA], para decirlos ya en los
     * [DIAS_FINALES] últimos de este: el alquiler o la nómina del día 2 no existían para «Próximos cargos» hasta el 1. Por
     * día; vacío si aún falta para acabar el mes.
     */
    val alEmpezarElMesQueViene: List<Previsto>
        get() {
            val siguiente = YearMonth.from(hoy).plusMonths(1)
            if (hoy.isBefore(siguiente.atDay(1).minusDays(DIAS_FINALES))) return emptyList()
            return futuros.filter { YearMonth.from(it.fecha) == siguiente && it.fecha.dayOfMonth <= HASTA_EL_DIA }
                .flatMap { it.previstos }
                .filter { it.clase == ClasePrevisto.CARGO || it.clase == ClasePrevisto.INGRESO }
        }

    /**
     * Cómo va cada cuenta con saldo de hoy a [fin] (como mucho, [hasta]), con las cifras de «Próximos cargos»: el saldo
     * de hoy, el del último día, lo más bajo y el primer día en negativo. Con [fin] a fin de mes, lo mismo que
     * [PrevisionDelMes.saldos].
     */
    fun saldosHasta(fin: LocalDate): List<SaldoPrevisto> {
        val dias = futuros.filter { !it.fecha.isAfter(fin) }
        return cuentas.map { c ->
            val t = SaldoDiario.tramo(hoy, fin, c.tramo.inicial, dias.map { it.saldos.getValue(c.cuentaId).centimos }, dias.map { it.aproximado })
            SaldoPrevisto(c.cuentaId, t.inicial, t.final, t.minimo, t.diaMinimo, t.primerDiaEnNegativo)
        }
    }

    /** Las cuentas que algún día acabarían en negativo, de la que antes cae a la que más tarde. */
    val enNegativo: List<SaldoEnCalendario>
        get() = cuentas.filter { it.tramo.llegaAEstarEnNegativo }
            .sortedWith(compareBy<SaldoEnCalendario> { it.tramo.primerDiaEnNegativo }.thenBy { it.tramo.minimo })

    companion object {
        /** Días hacia delante que mira el calendario. */
        const val HORIZONTE_DIAS = 60L

        /** Cuántos días antes de acabar el mes se empieza a enseñar el comienzo del siguiente ([alEmpezarElMesQueViene]). */
        const val DIAS_FINALES = 10L

        /** Hasta qué día del mes que viene. */
        const val HASTA_EL_DIA = 10

        /**
         * El calendario de lo previsto en [base] (ver *Calendario* en docs/PLAN.md). [movimientos] y [cuentas] son los
         * de todas las vistas: si la vista no cobra nómina, la próxima se busca en todas las cuentas.
         */
        internal fun de(base: ProximosCargos.Base, movimientos: List<Movimiento>, cuentas: List<Cuenta>): Calendario {
            val hoy = base.hoy
            val desde = YearMonth.from(hoy).atDay(1)
            val porDia = base.previstos.groupBy { ProximosCargos.diaDelSaldo(it, hoy) }
            val llegados = base.movimientos.filter { !it.fecha.isBefore(desde) }.groupBy { it.fecha }
            val diarios = base.cuentas.mapNotNull { c -> SaldoDiario.de(c, base.previstos, hoy, base.fin)?.let { c.id to it } }
            val suma = SaldoDiario.sumar(hoy, base.fin, diarios.map { it.second })
            val dias = generateSequence(desde) { it.plusDays(1) }.takeWhile { !it.isAfter(base.fin) }.map { fecha ->
                DiaDelCalendario(
                    fecha = fecha,
                    previstos = porDia[fecha].orEmpty().sortedWith(ORDEN_DEL_DIA),
                    llegados = llegados[fecha].orEmpty().sortedWith(compareBy<Movimiento> { it.importe.centimos > 0 }.thenBy { it.importe }.thenBy { it.id }),
                    saldos = if (fecha.isBefore(hoy)) emptyMap() else diarios.associate { (id, d) -> id to d.al(fecha) },
                )
            }.toList()

            val propias = base.previstos.filter { esNomina(it) }
            val nomina = proxima(propias) ?: if (base.vista == Vista.TOTAL) null else proxima(ProximosCargos.nominas(movimientos, cuentas, hoy, base.fin))
            return Calendario(
                vista = base.vista,
                hoy = hoy,
                desde = desde,
                hasta = base.fin,
                dias = dias,
                cuentas = diarios.map { (id, d) -> SaldoEnCalendario(id, d.tramo(hoy, base.fin)) },
                total = suma?.tramo(hoy, base.fin),
                nomina = nomina,
                nominaEnLaVista = nomina != null && base.cuentas.any { it.id == nomina.cuentaId },
                hastaLaNomina = nomina?.let { n -> suma?.tramo(hoy, n.fecha.minusDays(1)) },
                conSeries = base.series.isNotEmpty() || base.previstos.isNotEmpty(),
            )
        }

        /** En un día, primero lo que entra, luego lo que sale y al final lo que cambia de sitio; cada grupo, del mayor al menor. */
        private val ORDEN_DEL_DIA: Comparator<Previsto> = compareBy<Previsto> {
            when (it.clase) {
                ClasePrevisto.INGRESO -> 0
                ClasePrevisto.CARGO -> 1
                ClasePrevisto.TRASPASO -> 2
                ClasePrevisto.INVERSION -> 3
            }
        }.then(ProximosCargos.ORDEN_PREVISTOS)

        private fun esNomina(p: Previsto): Boolean = p.clase == ClasePrevisto.INGRESO && p.categoria == Categoria.NOMINA

        /** La primera nómina que no va con retraso; si todas van con retraso, la primera. */
        private fun proxima(nominas: List<Previsto>): Previsto? =
            nominas.filter { !it.atrasado }.minWithOrNull(ProximosCargos.ORDEN_PREVISTOS) ?: nominas.minWithOrNull(ProximosCargos.ORDEN_PREVISTOS)
    }
}

/**
 * El saldo de una cuenta (o de varias sumadas) al acabar cada día de [desde] a [fin], partiendo de [inicial] y con lo
 * previsto. [aproximado] marca los días con algo de importe aproximado.
 */
internal class SaldoDiario(
    val desde: LocalDate,
    val inicial: Dinero,
    private val valores: LongArray,
    private val aproximado: BooleanArray,
) {
    /** El saldo al acabar [fecha]; antes de [desde], [inicial]; después del último día, el del último. */
    fun al(fecha: LocalDate): Dinero {
        val i = ChronoUnit.DAYS.between(desde, fecha)
        return when {
            i < 0 || valores.isEmpty() -> inicial
            i >= valores.size -> Dinero(valores.last())
            else -> Dinero(valores[i.toInt()])
        }
    }

    /** Cómo va el saldo de [desde] (que es el primer día) a [hasta], ambos incluidos; sin días si [hasta] es anterior. */
    fun tramo(desde: LocalDate, hasta: LocalDate): TramoDeSaldo {
        require(desde == this.desde) { "El tramo empieza el primer día: $desde" }
        val n = (minOf(ChronoUnit.DAYS.between(desde, hasta), (valores.size - 1).toLong()) + 1).coerceAtLeast(0).toInt()
        return tramo(desde, hasta, inicial, valores.take(n), aproximado.take(n))
    }

    companion object {
        /** El de [cuenta] con lo previsto para ella; null si no tiene saldo leído. */
        fun de(cuenta: Cuenta, previstos: List<Previsto>, desde: LocalDate, fin: LocalDate): SaldoDiario? {
            val inicial = cuenta.saldo ?: return null
            val n = (ChronoUnit.DAYS.between(desde, fin) + 1).coerceAtLeast(0).toInt()
            val cambios = LongArray(n)
            val aproximado = BooleanArray(n)
            for (p in previstos) {
                if (p.cuentaId != cuenta.id) continue
                val i = ChronoUnit.DAYS.between(desde, ProximosCargos.diaDelSaldo(p, desde))
                if (i >= n) continue
                cambios[i.toInt()] = Math.addExact(cambios[i.toInt()], p.efecto.centimos)
                if (p.variable) aproximado[i.toInt()] = true
            }
            var saldo = inicial.centimos
            val valores = LongArray(n) { i ->
                saldo = Math.addExact(saldo, cambios[i])
                saldo
            }
            return SaldoDiario(desde, inicial, valores, aproximado)
        }

        /**
         * Cómo va un saldo que empieza el día [desde] con [inicial] y acaba cada día con [valores] (el primero, el de
         * [desde]): lo más bajo y su primer día, el primer día en negativo y con qué acaba. [inicial] también cuenta.
         */
        fun tramo(desde: LocalDate, hasta: LocalDate, inicial: Dinero, valores: List<Long>, aproximado: List<Boolean>): TramoDeSaldo {
            var minimo = inicial
            var diaMinimo = desde
            var primerNegativo = if (inicial.esNegativo) desde else null
            valores.forEachIndexed { i, centimos ->
                val saldo = Dinero(centimos)
                val dia = desde.plusDays(i.toLong())
                if (saldo < minimo) {
                    minimo = saldo
                    diaMinimo = dia
                }
                if (primerNegativo == null && saldo.esNegativo) primerNegativo = dia
            }
            val final = valores.lastOrNull()?.let(::Dinero) ?: inicial
            return TramoDeSaldo(desde, hasta, inicial, final, minimo, diaMinimo, primerNegativo, aproximado.any { it })
        }

        /** La suma de varios, día a día; null si no hay ninguno. */
        fun sumar(desde: LocalDate, fin: LocalDate, saldos: List<SaldoDiario>): SaldoDiario? {
            if (saldos.isEmpty()) return null
            val n = (ChronoUnit.DAYS.between(desde, fin) + 1).coerceAtLeast(0).toInt()
            val valores = LongArray(n) { i -> saldos.fold(0L) { acc, s -> Math.addExact(acc, s.valores[i]) } }
            val aproximado = BooleanArray(n) { i -> saldos.any { it.aproximado[i] } }
            return SaldoDiario(desde, saldos.map { it.inicial }.suma(), valores, aproximado)
        }
    }
}
