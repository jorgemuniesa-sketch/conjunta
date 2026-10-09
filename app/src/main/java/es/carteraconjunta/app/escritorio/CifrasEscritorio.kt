package es.carteraconjunta.app.escritorio

import es.carteraconjunta.app.cartera.CifrasPanel
import es.carteraconjunta.app.cartera.DatosPanel
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.banco.SaldoReconstruido
import es.carteraconjunta.core.banco.SerieSaldo
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.Valoracion
import es.carteraconjunta.core.inversiones.ValoracionTotal
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/*
 * Lo que enseñan los widgets de la pantalla de inicio del móvil, con las mismas reglas que Inicio: los totales del mes
 * de *Totales* (los traspasos no cuentan y la inversión va aparte), el presupuesto del gasto total de *Presupuestos* y
 * el patrimonio de la valoración del panel. Nada de esto se guarda. Sin Android: se prueba con JUnit.
 */

/** Lo que enseña el widget «Este mes» de una vista. Los importes van en positivo, como en [TotalesMes]. */
internal data class CifrasEsteMes(
    val vista: Vista,
    val mes: YearMonth,
    /** Salidas que no son traspasos ni inversión. */
    val gastado: Dinero,
    /** Entradas que no son traspasos ni vuelven de la cartera. */
    val ingresado: Dinero,
    /** Lo que ha pasado del efectivo a la cartera: va aparte, no es un gasto. */
    val invertido: Dinero,
    val barra: BarraDelMes,
) {
    /** Lo ingresado menos lo gastado. Lo invertido no lo baja. */
    val ahorro: Dinero get() = ingresado - gastado
}

/** La barra fina del widget «Este mes»: con qué se compara lo gastado. */
internal sealed interface BarraDelMes {
    /** Lo que se llena de la barra, de 0 a 100. No es dinero: es un ancho. */
    val relleno: Int

    /** Contra el presupuesto del gasto total de la vista, con las cuentas de [Presupuestos]. */
    data class FrenteAlPresupuesto(val progreso: ProgresoPresupuesto) : BarraDelMes {
        override val relleno: Int get() = progreso.porcentaje.coerceIn(0, 100)
    }

    /**
     * Sin presupuesto, contra lo ingresado en el mes. [porcentaje] es lo gastado sobre lo ingresado, redondeado hacia
     * abajo como el de un presupuesto, y puede pasar de 100.
     */
    data class FrenteALoIngresado(val porcentaje: Int, val gastado: Dinero, val ingresado: Dinero) : BarraDelMes {
        override val relleno: Int get() = porcentaje.coerceIn(0, 100)

        /** Lo gastado de más sobre lo ingresado; cero si no se ha pasado. */
        val deMas: Dinero get() = if (gastado > ingresado) gastado - ingresado else Dinero.CERO
    }

    /** Sin presupuesto y sin ingresos aún este mes: no hay con qué comparar y la barra va vacía. */
    data object SinReferencia : BarraDelMes {
        override val relleno: Int get() = 0
    }
}

/** Lo que enseña el widget «Patrimonio» de una vista. */
internal data class CifrasPatrimonio(
    val vista: Vista,
    /** La cartera de la vista más el saldo de sus cuentas: la misma cifra que Inicio. */
    val patrimonio: Dinero,
    val cartera: Dinero,
    /** El saldo de las cuentas de la vista. */
    val cuentas: Dinero,
    /** La conjunta no tiene cartera. */
    val conCartera: Boolean,
    /** La cartera lleva compras deducidas de Trade Republic: la cifra es una estimación. */
    val estimado: Boolean,
    /** El día con el que se compara «este mes»: el último del mes anterior. */
    val cierreAnterior: LocalDate,
    /** Lo que ha cambiado el patrimonio desde [cierreAnterior]; null si con lo que hay guardado no se puede saber. */
    val cambioDelMes: Dinero?,
    /** Ese cambio sobre el patrimonio de entonces, en tanto por ciento con un decimal; null si entonces no era positivo. */
    val porcentajeDelMes: BigDecimal?,
    /** Un punto por día, del más antiguo a hoy; vacía si no se saben al menos dos días seguidos. */
    val evolucion: List<PuntoPatrimonio>,
    /** Cómo se reparte entre cartera y cuentas; null si no hay nada que repartir. */
    val reparto: Reparto?,
) {
    /** El punto de la línea que es el cierre del mes anterior, o -1 si la línea empieza después. */
    val inicioDelMes: Int get() = evolucion.indexOfFirst { it.fecha == cierreAnterior }
}

/** El patrimonio de una vista al acabar un día. */
internal data class PuntoPatrimonio(val fecha: LocalDate, val valor: Dinero)

/** Tantos por ciento enteros de la cartera y de las cuentas, que suman 100. */
internal data class Reparto(val cartera: Int, val cuentas: Int)

/**
 * Lo que hace falta para rehacer el patrimonio de días pasados de cualquier vista con lo que la app sabe hoy:
 *
 * - **La cartera de un día** es la valoración de ese día ([Valoracion.valorar]): las participaciones de partida, las
 *   compras y los cuadres hasta entonces, por los cierres de hasta entonces. Con estimaciones, como Inicio.
 * - **Las cuentas de un día** son el saldo de cada cuenta al acabarlo, reconstruido hacia atrás con sus movimientos
 *   ([SaldoReconstruido]). Una cuenta sin saldo cuenta como cero, como en Inicio. Si el historial de alguna cuenta con
 *   saldo no llega a ese día, el patrimonio de ese día no se sabe: no se inventa.
 *
 * [movimientos] son los vivos desde [desdeMovimientos] hasta hoy; [primerMovimiento], la fecha del más antiguo de cada
 * cuenta.
 */
internal class HistoriaPatrimonio(
    val hoy: LocalDate,
    private val datos: DatosPanel,
    movimientos: List<Movimiento>,
    primerMovimiento: Map<String, LocalDate>,
) {
    /** El primer día de la línea. */
    val desde: LocalDate = desde(hoy)

    /** El día con el que se compara «este mes». */
    val cierreAnterior: LocalDate = cierreAnterior(hoy)

    private val precios = HistoricoPrecios(datos.precios)
    private val valoraciones = HashMap<LocalDate, ValoracionTotal>()

    private val saldos: Map<String, SerieSaldo> = run {
        val porCuenta = movimientos.groupBy { it.cuentaId }
        val dias = ChronoUnit.DAYS.between(desde, hoy).toInt()
        datos.cuentas.filter { it.saldo != null }.associate { c ->
            c.id to SaldoReconstruido.serie(c.saldo, c.fechaSaldo, porCuenta[c.id].orEmpty(), hoy, primerMovimiento[c.id], dias)
        }
    }

    /** Lo que valía la cartera de [vista] al acabar [dia]. */
    fun cartera(dia: LocalDate, vista: Vista): Dinero {
        if (vista == Vista.CONJUNTA) return Dinero.CERO
        val valoracion = valoraciones.getOrPut(dia) {
            Valoracion.valorar(dia, datos.partida, datos.compras, precios, conEstimadas = true, cuadres = datos.cuadres)
        }
        return valoracion.vista(vista).valor
    }

    /** El saldo de las cuentas de [vista] al acabar [dia]; null si el historial de alguna no llega. */
    fun cuentas(dia: LocalDate, vista: Vista): Dinero? {
        var suma = Dinero.CERO
        for (c in datos.cuentas) {
            if (!vista.incluye(c.titular) || c.saldo == null) continue
            suma += saldos[c.id]?.saldoEl(dia) ?: return null
        }
        return suma
    }

    /** El patrimonio de [vista] al acabar [dia]; null si no se sabe. */
    fun patrimonio(dia: LocalDate, vista: Vista): Dinero? = cuentas(dia, vista)?.let { it + cartera(dia, vista) }

    /**
     * Un punto por día desde [desde], acabando hoy con [deHoy] (la cifra de Inicio). Solo los días seguidos que se
     * saben hasta hoy: si un día no se sabe, la línea empieza después. Vacía con menos de dos puntos.
     */
    fun evolucion(vista: Vista, deHoy: Dinero): List<PuntoPatrimonio> {
        val puntos = ArrayList<PuntoPatrimonio>()
        var dia = desde
        while (dia.isBefore(hoy)) {
            val valor = patrimonio(dia, vista)
            if (valor == null) puntos.clear() else puntos += PuntoPatrimonio(dia, valor)
            dia = dia.plusDays(1)
        }
        puntos += PuntoPatrimonio(hoy, deHoy)
        return if (puntos.size >= 2) puntos else emptyList()
    }

    companion object {
        /** Días hacia atrás que pinta la línea como poco: si el mes va empezado de menos, también parte del anterior. */
        const val DIAS_LINEA = 30L

        fun cierreAnterior(hoy: LocalDate): LocalDate = hoy.withDayOfMonth(1).minusDays(1)

        fun desde(hoy: LocalDate): LocalDate = minOf(cierreAnterior(hoy), hoy.minusDays(DIAS_LINEA))

        /**
         * Desde qué día hacen falta los movimientos: el primero de la línea o, si el saldo guardado de alguna cuenta es
         * anterior, el de ese saldo (de él se llega a la línea sumando lo que se movió después).
         */
        fun desdeMovimientos(hoy: LocalDate, cuentas: List<Cuenta>): LocalDate =
            (cuentas.mapNotNull { it.fechaSaldo } + desde(hoy)).min()
    }
}

/** Las cuentas de los widgets, sobre lo que ya calculan `Totales`, `Presupuestos` y la valoración. */
internal object Escritorio {

    /**
     * El mes de [totales] en [vista]. La barra compara lo gastado con el presupuesto del gasto total de la vista si lo
     * hay ([Presupuestos.calcular]) y, si no, con lo ingresado.
     */
    fun esteMes(vista: Vista, totales: TotalesMes, presupuestos: List<Presupuesto>, hoy: LocalDate): CifrasEsteMes {
        val mes = totales.mes
        val delTotal = Presupuestos.vigentes(presupuestos, vista, mes).firstOrNull { it.categoria == null }
        val barra = when {
            delTotal != null -> BarraDelMes.FrenteAlPresupuesto(Presupuestos.calcular(delTotal, totales.gastos, mes, hoy, null))
            totales.ingresos.centimos > 0 -> BarraDelMes.FrenteALoIngresado(
                Presupuestos.porcentaje(totales.gastos, totales.ingresos),
                totales.gastos,
                totales.ingresos,
            )
            else -> BarraDelMes.SinReferencia
        }
        return CifrasEsteMes(vista, mes, totales.gastos, totales.ingresos, totales.invertido, barra)
    }

    /**
     * El patrimonio de [vista]: las cifras de hoy son las de Inicio ([cifras], de `Panel.cifras`); el cambio del mes y la
     * línea salen de [historia], que rehace los días pasados.
     */
    fun patrimonio(vista: Vista, cifras: CifrasPanel, historia: HistoriaPatrimonio): CifrasPatrimonio {
        val antes = historia.patrimonio(historia.cierreAnterior, vista)
        val cambio = antes?.let { cifras.patrimonio - it }
        return CifrasPatrimonio(
            vista = vista,
            patrimonio = cifras.patrimonio,
            cartera = cifras.valor,
            cuentas = cifras.efectivo,
            conCartera = cifras.conCartera,
            estimado = cifras.conCartera && cifras.estimada,
            cierreAnterior = historia.cierreAnterior,
            cambioDelMes = cambio,
            porcentajeDelMes = if (antes != null && cambio != null && antes.centimos > 0) porcentaje(cambio, antes) else null,
            evolucion = historia.evolucion(vista, cifras.patrimonio),
            reparto = reparto(cifras.conCartera, cifras.valor, cifras.efectivo),
        )
    }

    /**
     * Cartera y cuentas en tantos por ciento enteros que suman 100: el de la cartera redondeado (las mitades hacia
     * arriba) y el de las cuentas, lo que falta. null sin cartera en la vista, sin nada en ella, o con las cuentas en
     * negativo, que no se reparten.
     */
    fun reparto(conCartera: Boolean, cartera: Dinero, cuentas: Dinero): Reparto? {
        if (!conCartera || cartera.centimos <= 0 || cuentas.centimos < 0) return null
        val total = BigDecimal.valueOf(cartera.centimos + cuentas.centimos)
        val deCartera = BigDecimal.valueOf(cartera.centimos).multiply(CIEN).divide(total, 0, RoundingMode.HALF_UP).toInt()
        return Reparto(deCartera, 100 - deCartera)
    }

    /** [parte] sobre [base] (positiva), en tanto por ciento con un decimal (HALF_UP). */
    private fun porcentaje(parte: Dinero, base: Dinero): BigDecimal =
        BigDecimal.valueOf(parte.centimos).multiply(CIEN).divide(BigDecimal.valueOf(base.centimos), 1, RoundingMode.HALF_UP)

    /**
     * Un importe en euros enteros, a la española: `1.150 €`, `-97 €`. En un widget no caben los céntimos: se redondean,
     * las mitades alejándose de cero. Lo que se queda en cero no lleva signo.
     */
    fun euros(importe: Dinero): String {
        val enteros = redondeado(importe)
        val signo = if (enteros < 0) "-" else ""
        return signo + miles(Math.absExact(enteros)) + " €"
    }

    /** Con signo si no es cero: `+1.235 €`, `-97 €`, `0 €`. */
    fun conSigno(importe: Dinero): String = (if (redondeado(importe) > 0) "+" else "") + euros(importe)

    /** 1 si [importe] en euros enteros sube, -1 si baja y 0 si se queda en cero. */
    fun signo(importe: Dinero): Int = java.lang.Long.signum(redondeado(importe))

    /** Un tanto por ciento con un decimal y su signo si no es cero: `+3,2 %`, `-0,4 %`, `0,0 %`. */
    fun porcentajeConSigno(valor: BigDecimal): String =
        (if (valor.setScale(1, RoundingMode.HALF_UP).signum() > 0) "+" else "") + Formato.porcentaje(valor)

    /** `Octubre`. */
    fun nombreMes(mes: YearMonth): String = Formato.mesLargo(mes).substringBefore(" de ").replaceFirstChar { it.uppercaseChar() }

    /** Los euros de [importe], redondeados al entero: las mitades alejándose de cero. */
    private fun redondeado(importe: Dinero): Long {
        val abs = Math.absExact(importe.centimos)
        val euros = (abs + 50) / 100
        return if (importe.centimos < 0) -euros else euros
    }

    private fun miles(n: Long): String = n.toString().reversed().chunked(3).joinToString(".").reversed()

    private val CIEN = BigDecimal(100)
}
