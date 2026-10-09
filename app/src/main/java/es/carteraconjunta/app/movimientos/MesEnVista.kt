package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate
import java.time.YearMonth

/*
 * Lo que la lista de Movimientos y la tarjeta «Este mes» de Inicio calculan fuera del hilo de la pantalla. Sin Android
 * ni Compose, para probarlo con JUnit.
 */

/**
 * Lo que se pinta de un mes en una vista: se calcula fuera del hilo de la pantalla (ver `recordarMes` en `ListaMovimientos.kt`) y lleva el mes
 * y la vista para los que se hizo.
 */
internal data class MesEnVista(
    val mes: YearMonth,
    val vista: Vista,
    val cuentasPorId: Map<String, Cuenta>,
    val totales: TotalesMes,
    /** Cuántos movimientos tiene el mes en la vista. */
    val cantidad: Int,
    /** Los movimientos de la vista por día, del más reciente al más antiguo. */
    val porDia: List<Pair<LocalDate, List<Movimiento>>>,
    /** Las notas y las etiquetas de los movimientos, para la señal de cada fila. */
    val anotaciones: Anotaciones = Anotaciones.NINGUNA,
)

/**
 * Los totales de [mes] en [vista] y sus movimientos agrupados por día, con las reglas de *Totales*. [anotaciones] son
 * las notas y las etiquetas, que las filas enseñan.
 */
internal fun calcularMes(
    delMes: List<Movimiento>,
    cuentas: List<Cuenta>,
    vista: Vista,
    mes: YearMonth,
    anotaciones: Anotaciones = Anotaciones.NINGUNA,
): MesEnVista {
    val deLaVista = Totales.deLaVista(delMes, cuentas, vista)
    return MesEnVista(
        mes = mes,
        vista = vista,
        cuentasPorId = cuentas.associateBy { it.id },
        totales = Totales.delMes(delMes, cuentas, vista, mes),
        cantidad = deLaVista.size,
        porDia = deLaVista.groupBy { it.fecha }.toSortedMap(compareByDescending { it }).toList(),
        anotaciones = anotaciones,
    )
}

/** Las cifras de [mes] en cada una de las cuatro vistas, con las reglas de *Totales*. */
internal fun totalesPorVista(delMes: List<Movimiento>, cuentas: List<Cuenta>, mes: YearMonth): Map<Vista, TotalesMes> =
    Vista.entries.associateWith { Totales.delMes(delMes, cuentas, it, mes) }
