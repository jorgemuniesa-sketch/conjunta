package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.SaldoReconstruido
import es.carteraconjunta.core.banco.SerieSaldo
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Los periodos de «Vuestro patrimonio»: meses naturales, el último el de hoy. */
enum class PeriodoPatrimonio {
    ESTE_MES, ESTE_ANO, DOCE_MESES;

    /** Los meses del periodo, del más antiguo al de [hoy]. */
    fun meses(hoy: LocalDate): List<YearMonth> {
        val mes = YearMonth.from(hoy)
        return when (this) {
            ESTE_MES -> listOf(mes)
            // El año natural, de enero al mes en curso.
            ESTE_ANO -> (1..mes.monthValue).map { YearMonth.of(mes.year, it) }
            // El mes en curso y los once anteriores.
            DOCE_MESES -> (MESES_DOCE - 1 downTo 0L).map { mes.minusMonths(it) }
        }
    }

    /** El día al acabar el cual empieza el periodo, la víspera de su primer día: lo que había entonces es lo de partida. */
    fun principio(hoy: LocalDate): LocalDate = meses(hoy).first().atDay(1).minusDays(1)

    /** Los meses del gráfico: los del periodo; en [ESTE_MES], también los cinco anteriores, para comparar. */
    fun mesesDelGrafico(hoy: LocalDate): List<YearMonth> =
        if (this == ESTE_MES) (MESES_GRAFICO_DEL_MES - 1 downTo 0L).map { YearMonth.from(hoy).minusMonths(it) } else meses(hoy)

    /** El periodo de «Cómo va la bolsa» que más se le parece: es solo la etiqueta de su cuenta de la bolsa. */
    internal val comoMercado: PeriodoMercado
        get() = when (this) {
            ESTE_MES -> PeriodoMercado.MES
            ESTE_ANO -> PeriodoMercado.ANO_EN_CURSO
            DOCE_MESES -> PeriodoMercado.DOCE_MESES
        }

    companion object {
        const val MESES_DOCE = 12L
        const val MESES_GRAFICO_DEL_MES = 6L
    }
}

/**
 * Lo que hace falta para saber por qué ha cambiado el patrimonio: las cuentas con su saldo, los movimientos vivos y lo
 * de la cartera.
 *
 * [movimientos] tienen que traer los de las cuentas desde [OrigenPatrimonio.leerDesde] (y, si el saldo de una cuenta es
 * de antes, desde la fecha de su saldo); los anteriores no molestan. [primerApunte] es el día del movimiento más antiguo
 * que hay guardado de cada cuenta: desde él se sabe su saldo (ver *Saldo de cada día de una cuenta*).
 */
data class DatosPatrimonio(
    val cuentas: List<Cuenta>,
    val movimientos: List<Movimiento>,
    val primerApunte: Map<String, LocalDate>,
    val partida: List<Participaciones>,
    val compras: List<Compra>,
    val cuadres: List<Cuadre>,
    val precios: HistoricoPrecios,
)

/**
 * Lo que ha cambiado el patrimonio de una vista en un tramo y por qué: lo **ahorrado** (ingresos menos gastos, con las
 * reglas de *Totales*), lo que ha hecho **la bolsa** (la ganancia de [Mercado], la de «Cómo va la bolsa») y **lo demás**,
 * la diferencia, para que todo cuadre al céntimo.
 */
data class CambioPatrimonio(
    /** El día al acabar el cual se parte: el patrimonio inicial es el de ese día. */
    val desde: LocalDate,
    /** El último día que cuenta: hoy, o el último de un mes ya cerrado. */
    val hasta: LocalDate,
    val inicial: Dinero,
    /** El de [hasta] al acabar el día; hoy, el mismo que enseña Inicio. */
    val final: Dinero,
    /** Ingresos menos gastos de las cuentas de la vista en el tramo: los traspasos y la inversión no cuentan. */
    val ahorro: Dinero,
    /** Lo que han ganado o perdido las participaciones de la vista por el movimiento de los precios. */
    val bolsa: Dinero,
    /**
     * De [demas], el dinero que ha entrado o salido de las cuentas de la vista sin ser ingreso ni gasto y no ha acabado en
     * su cartera: los traspasos con cuentas de fuera de la vista (otras vuestras o que la app no ve) y la inversión que no
     * es una compra de la cartera de la vista. Lo que pasa del efectivo a la cartera de la vista no cuenta: no cambia nada.
     */
    val entreCuentas: Dinero,
    /** Incluye participaciones estimadas (compras deducidas de Trade Republic) al principio o al final. */
    val estimado: Boolean,
) {
    val cambio: Dinero get() = final - inicial

    /**
     * Lo que no es ahorro ni bolsa: la diferencia. Dinero que entra o sale hacia otras cuentas ([entreCuentas]),
     * participaciones que se ajustaron al cuadrar con Trade Republic, redondeos, saldos que el banco aún no ha puesto al
     * día o cuentas sin saldo leído ([ajustes]).
     */
    val demas: Dinero get() = cambio - ahorro - bolsa

    /** De [demas], lo que no es dinero entre cuentas. */
    val ajustes: Dinero get() = demas - entreCuentas
}

/** Un mes del gráfico, con su cambio; null si de él no se sabe lo que había al empezar ni al acabar. */
data class MesPatrimonio(val mes: YearMonth, val cambio: CambioPatrimonio?)

/** Por qué ha cambiado el patrimonio de una vista en un periodo, y mes a mes. */
data class OrigenDelPeriodo(
    val periodo: PeriodoPatrimonio,
    /** La víspera del primer día del periodo ([PeriodoPatrimonio.principio]). */
    val principio: LocalDate,
    /** El cambio desde que se sabe: desde [principio] o, si de entonces no hay datos, desde el primer día que los hay. */
    val cambio: CambioPatrimonio,
    /** Los meses del gráfico ([PeriodoPatrimonio.mesesDelGrafico]), en orden. */
    val porMes: List<MesPatrimonio>,
) {
    /** El periodo empieza más tarde de lo pedido: antes no se sabe lo que había en todas las cuentas y en la cartera. */
    val recortado: Boolean get() = cambio.desde.isAfter(principio)
}

/** El patrimonio de ahora de una vista, el mismo que enseña Inicio, y por qué ha cambiado en cada periodo. */
data class PatrimonioDeVista(
    val vista: Vista,
    /** Los saldos de las cuentas de la vista más el valor de su cartera: el patrimonio de Inicio. */
    val ahora: Dinero,
    /** El valor de su cartera, con estimaciones. */
    val cartera: Dinero,
    /** Si la cartera de ahora incluye participaciones estimadas. */
    val estimado: Boolean,
    /** El primer día (al acabar) del que se sabe el patrimonio de la vista. */
    val conocidoDesde: LocalDate,
    /** Cada periodo que se puede contar; falta el que no, porque de antes de hoy no hay datos. */
    val periodos: Map<PeriodoPatrimonio, OrigenDelPeriodo>,
) {
    val cuentas: Dinero get() = ahora - cartera

    fun de(periodo: PeriodoPatrimonio): OrigenDelPeriodo? = periodos[periodo]
}

/**
 * De dónde viene el patrimonio (ver *De dónde viene vuestro patrimonio* en docs/PLAN.md). Sin efectos secundarios: con
 * los mismos datos da siempre lo mismo, y sin `Double`.
 *
 * - **El patrimonio** de una vista un día son los saldos de sus cuentas al acabar ese día más el valor de su cartera
 *   ([Valoracion.valorar] a esa fecha, con estimaciones). El de ahora es el de Inicio: el saldo guardado de cada cuenta
 *   (una sin saldo, cero) y la cartera valorada hoy.
 * - **El saldo de un día** se rehace hacia atrás con los movimientos guardados ([SaldoReconstruido]). De una cuenta con
 *   saldo se sabe desde su movimiento más antiguo; sin ningún movimiento, solo hoy.
 * - **La cartera de un día** se sabe desde la fecha de las participaciones de partida (antes no se sabe lo que había; sin
 *   partida se parte de cero) y desde que lo que se tiene ese día tiene cierre.
 * - **Recorte.** Un tramo empieza el último de esos días si es posterior a su principio: como en «Cómo va la bolsa»,
 *   de antes no se dice nada. Sin datos de antes de hoy, no hay periodo.
 * - **Lo ahorrado**: ingresos menos gastos de las cuentas de la vista en el tramo, con *Totales*. **La bolsa**: la
 *   ganancia de [Mercado] desde el cierre del principio del tramo hasta el día de los cierres de su final. **Lo demás**:
 *   el cambio menos las dos, así que todo cuadra al céntimo.
 */
object OrigenPatrimonio {

    /** Vueltas que se dan como mucho para encontrar un día en que todo lo que se tiene tiene cierre. */
    private const val VUELTAS_CIERRES = 8

    /** Desde qué día (excluido) hay que leer los movimientos para contar los periodos y el gráfico de [hoy]. */
    fun leerDesde(hoy: LocalDate): LocalDate = PeriodoPatrimonio.entries.flatMap { it.mesesDelGrafico(hoy) + it.meses(hoy) }
        .min().atDay(1).minusDays(1)

    /** Por qué ha cambiado el patrimonio de cada una de [vistas] en cada periodo, con el gráfico de cada mes. */
    fun calcular(datos: DatosPatrimonio, hoy: LocalDate, vistas: Collection<Vista> = Vista.entries): Map<Vista, PatrimonioDeVista> {
        val calculo = Calculo(datos, hoy)
        return vistas.associateWith { calculo.deVista(it, conGrafico = true) }
    }

    /** Solo el mes en curso de cada vista, sin gráfico: lo de la tarjeta del patrimonio de Inicio. Falta la vista sin datos. */
    fun delMes(datos: DatosPatrimonio, hoy: LocalDate): Map<Vista, OrigenDelPeriodo> {
        val calculo = Calculo(datos, hoy)
        return Vista.entries.mapNotNull { vista ->
            calculo.periodo(vista, PeriodoPatrimonio.ESTE_MES, calculo.conocidoDesde(vista), conGrafico = false)?.let { vista to it }
        }.toMap()
    }

    /** El primer día (al acabar) del que se sabe el patrimonio de [vista]: el de partida de un periodo no puede ser anterior. */
    fun conocidoDesde(vista: Vista, datos: DatosPatrimonio, hoy: LocalDate): LocalDate = Calculo(datos, hoy).conocidoDesde(vista)

    /** Las personas cuya cartera cuenta en [vista]. La conjunta no tiene cartera. */
    fun personas(vista: Vista): Set<Persona> = when (vista) {
        Vista.P1 -> setOf(Persona.P1)
        Vista.P2 -> setOf(Persona.P2)
        Vista.CONJUNTA -> emptySet()
        Vista.TOTAL -> setOf(Persona.P1, Persona.P2)
    }

    /** Las cuentas de lo que se calcula para un día de hoy, con lo ya calculado guardado para no repetirlo entre vistas. */
    private class Calculo(private val datos: DatosPatrimonio, private val hoy: LocalDate) {
        private val valoraciones = HashMap<LocalDate, ValoracionTotal>()
        private val series = HashMap<String, SerieSaldo>()
        private val cambios = HashMap<Triple<Vista, LocalDate, LocalDate>, CambioPatrimonio>()
        private val movimientosPorCuenta = datos.movimientos.groupBy { it.cuentaId }
        private val tenencias by lazy { Tenencia.todas(datos.partida, datos.compras, datos.cuadres) }

        /** El primer día de las series de saldo: el principio del tramo más antiguo que se cuenta. */
        private val primerDia = leerDesde(hoy)

        fun valoracion(fecha: LocalDate): ValoracionTotal = valoraciones.getOrPut(fecha) {
            Valoracion.valorar(fecha, datos.partida, datos.compras, datos.precios, conEstimadas = true, cuadres = datos.cuadres)
        }

        private fun cuentas(vista: Vista): List<Cuenta> = datos.cuentas.filter { vista.incluye(it.titular) }

        private fun primerApunte(cuenta: Cuenta): LocalDate? =
            datos.primerApunte[cuenta.id] ?: movimientosPorCuenta[cuenta.id]?.minOfOrNull { it.fecha }

        /** El saldo de [cuenta] al acabar [dia], anterior a hoy; null si no se sabe. Una cuenta sin saldo leído cuenta como cero. */
        private fun saldo(cuenta: Cuenta, dia: LocalDate): Dinero? {
            val saldo = cuenta.saldo ?: return Dinero.CERO
            val serie = series.getOrPut(cuenta.id) {
                val dias = ChronoUnit.DAYS.between(primerDia, hoy).toInt().coerceAtLeast(0)
                SaldoReconstruido.serie(saldo, cuenta.fechaSaldo, movimientosPorCuenta[cuenta.id].orEmpty(), hoy, primerApunte(cuenta), dias)
            }
            return serie.saldoEl(dia)
        }

        /** El patrimonio de [vista] al acabar [dia], anterior a hoy; null si de alguna cuenta no se sabe. */
        private fun patrimonioEl(vista: Vista, dia: LocalDate): Dinero? {
            var total = valoracion(dia).vista(vista).valor
            for (cuenta in cuentas(vista)) total += saldo(cuenta, dia) ?: return null
            return total
        }

        /** El de ahora, el de Inicio: el saldo guardado de cada cuenta y la cartera de hoy. */
        fun patrimonioAhora(vista: Vista): Dinero = Totales.patrimonio(datos.cuentas, vista, valoracion(hoy).vista(vista).valor)

        fun conocidoDesde(vista: Vista): LocalDate {
            var desde = LocalDate.MIN
            for (cuenta in cuentas(vista)) {
                if (cuenta.saldo == null) continue
                // Sin ningún movimiento solo se sabe el saldo de hoy.
                desde = maxOf(desde, primerApunte(cuenta)?.takeIf { !it.isAfter(hoy) } ?: return hoy)
            }
            val personas = personas(vista)
            datos.partida.filter { it.persona in personas }.maxOfOrNull { it.aFecha }?.let { desde = maxOf(desde, it) }
            // Lo que se tiene ese día tiene que tener cierre: si no, contaría a coste y el salto al primer cierre no sería
            // ni ahorro ni bolsa.
            val suyas = tenencias.filter { it.persona in personas }
            repeat(VUELTAS_CIERRES) {
                val primeros = suyas
                    .filter { t -> (t.participacionesEn(desde)?.signum() ?: 0) > 0 && datos.precios.cierreEnOAntes(t.isin, desde) == null }
                    .mapNotNull { datos.precios.primerDia(listOf(it.isin)) }
                desde = primeros.maxOrNull()?.let { maxOf(desde, it) } ?: return desde
            }
            return desde
        }

        fun deVista(vista: Vista, conGrafico: Boolean): PatrimonioDeVista {
            val conocido = conocidoDesde(vista)
            val cartera = valoracion(hoy).vista(vista)
            return PatrimonioDeVista(
                vista = vista,
                ahora = patrimonioAhora(vista),
                cartera = cartera.valor,
                estimado = cartera.estimada,
                conocidoDesde = conocido,
                periodos = PeriodoPatrimonio.entries.mapNotNull { p -> periodo(vista, p, conocido, conGrafico)?.let { p to it } }.toMap(),
            )
        }

        fun periodo(vista: Vista, periodo: PeriodoPatrimonio, conocido: LocalDate, conGrafico: Boolean): OrigenDelPeriodo? {
            val principio = periodo.principio(hoy)
            val desde = maxOf(principio, conocido)
            if (!desde.isBefore(hoy)) return null
            val meses = if (conGrafico) periodo.mesesDelGrafico(hoy).map { MesPatrimonio(it, delMes(vista, it, conocido)) } else emptyList()
            return OrigenDelPeriodo(periodo, principio, cambio(vista, desde, hoy, periodo.comoMercado), meses)
        }

        /** El cambio de un mes del gráfico: desde la víspera de su primer día (o desde que se sabe) hasta su último o hoy. */
        private fun delMes(vista: Vista, mes: YearMonth, conocido: LocalDate): CambioPatrimonio? {
            val hasta = if (mes == YearMonth.from(hoy)) hoy else mes.atEndOfMonth()
            val desde = maxOf(mes.atDay(1).minusDays(1), conocido)
            if (!desde.isBefore(hasta)) return null
            return cambio(vista, desde, hasta, PeriodoMercado.MES)
        }

        /** Lo que ha cambiado el patrimonio de [vista] del final de [desde] al de [hasta] (hoy, o un día anterior). */
        private fun cambio(vista: Vista, desde: LocalDate, hasta: LocalDate, como: PeriodoMercado): CambioPatrimonio =
            cambios.getOrPut(Triple(vista, desde, hasta)) {
                val ahora = !hasta.isBefore(hoy)
                val fin = if (ahora) hoy else hasta
                val inicial = checkNotNull(patrimonioEl(vista, desde)) { "Sin patrimonio el $desde" }
                val final = if (ahora) patrimonioAhora(vista) else checkNotNull(patrimonioEl(vista, fin)) { "Sin patrimonio el $fin" }
                val delTramo = datos.movimientos.filter { it.fecha.isAfter(desde) && !it.fecha.isAfter(fin) }
                val personas = personas(vista)
                val comprado = datos.compras.filter { it.persona in personas && it.fecha.isAfter(desde) && !it.fecha.isAfter(fin) }
                val cierres = valoracion(fin).fechaPrecios
                val bolsa = if (personas.isEmpty() || cierres == null) {
                    null
                } else {
                    Mercado.desde(desde, como, personas, datos.partida, datos.compras, datos.cuadres, datos.precios, cierres)
                }
                CambioPatrimonio(
                    desde = desde,
                    hasta = fin,
                    inicial = inicial,
                    final = final,
                    ahorro = Totales.porMes(delTramo, datos.cuentas, vista).map { it.ahorro }.suma(),
                    bolsa = bolsa?.ganancia ?: Dinero.CERO,
                    entreCuentas = Totales.deLaVista(delTramo, datos.cuentas, vista).filter(Totales::cambiaDeSitio).map { it.importe }.suma() +
                        comprado.map { it.importe }.suma(),
                    estimado = valoracion(desde).vista(vista).estimada || valoracion(fin).vista(vista).estimada,
                )
            }
    }
}
