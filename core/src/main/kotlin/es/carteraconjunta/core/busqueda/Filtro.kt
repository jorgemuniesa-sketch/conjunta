package es.carteraconjunta.core.busqueda

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.LocalDate
import java.time.YearMonth

/** Cómo cuenta un movimiento en los totales, con las mismas reglas que *Totales* de docs/PLAN.md. */
enum class TipoMovimiento {
    INGRESO, GASTO, TRASPASO, INVERSION;

    companion object {
        /** Una devolución (también un Bizum que entra) no es un ingreso: es un gasto que vuelve, y resta. */
        fun de(m: Movimiento): TipoMovimiento = when {
            m.categoria == Categoria.TRASPASO -> TRASPASO
            m.categoria == Categoria.INVERSION -> INVERSION
            Devoluciones.esDevolucion(m) -> GASTO
            m.importe.centimos > 0 -> INGRESO
            else -> GASTO
        }
    }
}

/** Orden de los resultados. Por importe se compara el valor absoluto: lo que más dinero movió primero. */
enum class Orden { FECHA_RECIENTE, FECHA_ANTIGUA, IMPORTE_MAYOR, IMPORTE_MENOR;

    val porFecha: Boolean get() = this == FECHA_RECIENTE || this == FECHA_ANTIGUA
}

/** Rangos de fechas rápidos. [PERSONALIZADO] usa las fechas que se elijan a mano. */
enum class Periodo {
    ESTE_MES, MES_PASADO, TRES_MESES, ESTE_ANO, TODO, PERSONALIZADO;

    /** Desde y hasta, ambos incluidos; null en [TODO] y [PERSONALIZADO]. */
    fun rango(hoy: LocalDate): Pair<LocalDate, LocalDate>? {
        val mes = YearMonth.from(hoy)
        return when (this) {
            ESTE_MES -> mes.atDay(1) to mes.atEndOfMonth()
            MES_PASADO -> mes.minusMonths(1).let { it.atDay(1) to it.atEndOfMonth() }
            TRES_MESES -> mes.minusMonths(2).atDay(1) to mes.atEndOfMonth()
            ESTE_ANO -> hoy.withDayOfYear(1) to hoy.withDayOfYear(hoy.lengthOfYear())
            TODO, PERSONALIZADO -> null
        }
    }
}

/**
 * Lo que se busca. Un conjunto vacío no filtra (todas las cuentas, todas las categorías, todos los tipos, con o sin
 * etiquetas). [minimo] y [maximo] se comparan con el importe sin signo.
 */
data class Filtro(
    val texto: String = "",
    val vista: Vista = Vista.TOTAL,
    val cuentas: Set<String> = emptySet(),
    val categorias: Set<Categoria> = emptySet(),
    /** Las claves de las etiquetas ([es.carteraconjunta.core.etiquetas.Etiquetas.clave]): vale cualquiera de ellas. */
    val etiquetas: Set<String> = emptySet(),
    val tipos: Set<TipoMovimiento> = emptySet(),
    val periodo: Periodo = Periodo.ESTE_MES,
    /** Solo con [Periodo.PERSONALIZADO]. */
    val desde: LocalDate? = null,
    val hasta: LocalDate? = null,
    val minimo: Dinero? = null,
    val maximo: Dinero? = null,
    val orden: Orden = Orden.FECHA_RECIENTE,
) {
    /** Desde y hasta efectivos: los del periodo o, en el personalizado, los elegidos (cualquiera puede faltar). */
    fun fechas(hoy: LocalDate): Pair<LocalDate?, LocalDate?> =
        periodo.rango(hoy) ?: if (periodo == Periodo.PERSONALIZADO) desde to hasta else null to null

    /** Cuántos filtros, además de la vista y el periodo, están puestos (para el aviso de «Quitar filtros»). */
    val filtrosExtra: Int
        get() = listOf(texto.isNotBlank(), cuentas.isNotEmpty(), categorias.isNotEmpty(), etiquetas.isNotEmpty(),
            tipos.isNotEmpty(), minimo != null, maximo != null).count { it }
}

/**
 * Cifras de lo filtrado, en positivo salvo [neto]. Los traspasos no cuentan, y la inversión va aparte: es dinero que
 * pasa del efectivo a la cartera, no un gasto.
 */
data class TotalesFiltro(
    val ingresos: Dinero,
    val gastos: Dinero,
    val invertido: Dinero,
    val cantidad: Int,
) {
    /** Lo que entró menos lo que se gastó. Lo invertido no resta: sigue siendo vuestro. */
    val neto: Dinero get() = ingresos - gastos
}

/** Un día de la lista, o todo el resultado en un solo grupo sin [fecha] cuando se ordena por importe. */
data class Grupo(val fecha: LocalDate?, val movimientos: List<Movimiento>) {
    /** Suma con signo del grupo, sin traspasos ni inversión: lo que entró menos lo que se gastó. */
    val neto: Dinero
        get() = movimientos.filterNot(Totales::cambiaDeSitio).map { it.importe }.suma()
}
