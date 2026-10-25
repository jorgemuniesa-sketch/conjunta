package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.Comercios
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.LocalDate
import java.time.YearMonth

/*
 * Los movimientos a los que lleva el análisis al tocar una categoría o un comercio: qué se pide y lo que se calcula,
 * fuera del hilo de la pantalla. Sin Android ni Compose, para probarlo con JUnit.
 */

/** Lo que se pide: los movimientos de una categoría o de un comercio entre dos fechas, las dos incluidas. */
internal data class FiltroLista(
    val desde: LocalDate,
    val hasta: LocalDate,
    /** La categoría, o null si se pide un comercio. */
    val categoria: Categoria?,
    /** La clave del comercio ([Comercios.claveDeGrupo]), o null si se pide una categoría. */
    val comercio: String?,
    /** El nombre del comercio como se enseña; vacío si se pide una categoría. */
    val nombre: String,
) {
    /** El mes entero si el periodo es un mes natural; null si es otra cosa (un año). */
    val mes: YearMonth? get() = YearMonth.from(desde).takeIf { desde == it.atDay(1) && hasta == it.atEndOfMonth() }

    companion object {
        fun deCategoria(categoria: Categoria, mes: YearMonth) = FiltroLista(mes.atDay(1), mes.atEndOfMonth(), categoria, null, "")

        fun deCategoria(categoria: Categoria, ano: Int) = FiltroLista(LocalDate.of(ano, 1, 1), LocalDate.of(ano, 12, 31), categoria, null, "")

        fun deComercio(clave: String, nombre: String, mes: YearMonth) = FiltroLista(mes.atDay(1), mes.atEndOfMonth(), null, clave, nombre)
    }
}

/** Lo que se pinta de un [FiltroLista] en una vista. */
internal class Filtrados(
    val filtro: FiltroLista,
    val vista: Vista,
    val cuentasPorId: Map<String, Cuenta>,
    val cantidad: Int,
    /**
     * Lo gastado, en positivo: la misma cifra que da el análisis para esa categoría o ese comercio. De una categoría, la
     * de *Totales* ([es.carteraconjunta.core.categorias.TotalesMes.gastosPorCategoria], mes a mes): lo que salió menos
     * lo que se devolvió ([devuelto]). De un comercio, lo que salió.
     */
    val gastos: Dinero,
    /** Lo que entró y no resta de lo gastado (un ingreso, o lo devuelto que sobra); cero si no hay. */
    val entradas: Dinero,
    /** Lo que salió, sin restar nada: [gastos] más [devuelto]. */
    val gastado: Dinero = gastos,
    /** Lo devuelto que resta de lo gastado en el periodo; cero si no hay. */
    val devuelto: Dinero = Dinero.CERO,
    /**
     * De la categoría Bizum, lo recibido que sobra tras dejar Bizum a cero: no es una entrada ni un ingreso, resta de los
     * gastos de su mes en total (`TotalesMes.bizumSinGasto`). Cero en las demás.
     */
    val bizumQueResta: Dinero = Dinero.CERO,
    /** Los movimientos por día, del más reciente al más antiguo. */
    val porDia: List<Pair<LocalDate, List<Movimiento>>>,
    /** La categoría más repetida, para el icono de un comercio. */
    val categoria: Categoria?,
    /** Las notas y las etiquetas, para la señal de cada fila. */
    val anotaciones: Anotaciones = Anotaciones.NINGUNA,
)

/**
 * Los movimientos de la [vista] que cumplen el [filtro], con las reglas de *Totales*. De una categoría entran sus
 * movimientos de los dos signos (un movimiento sin categoría cuenta como otros gastos u otros ingresos, igual que en
 * los totales) y lo gastado es lo de *Totales* mes a mes, con lo devuelto ya restado, como en el análisis; de un
 * comercio, sus gastos, que es lo que cuenta «Dónde más gastáis». [movimientos] son al menos los del periodo; lo que
 * sobre se ignora. [anotaciones] solo se llevan para pintarlas.
 */
internal fun filtrar(
    movimientos: List<Movimiento>,
    cuentas: List<Cuenta>,
    vista: Vista,
    filtro: FiltroLista,
    anotaciones: Anotaciones = Anotaciones.NINGUNA,
): Filtrados {
    val delPeriodo = Totales.deLaVista(movimientos, cuentas, vista)
        .filter { !it.fecha.isBefore(filtro.desde) && !it.fecha.isAfter(filtro.hasta) }
    val elegidos = when {
        filtro.categoria != null -> delPeriodo.filter { categoriaEnTotales(it) == filtro.categoria }
        else -> delPeriodo.filter { Analisis.esGasto(it) && Comercios.claveDeGrupo(it) == filtro.comercio }
    }
    val salio = elegidos.filter { it.importe.esNegativo }.map { -it.importe }.suma()
    val entro = elegidos.filter { it.importe.centimos > 0 }.map { it.importe }.suma()
    // De una categoría, lo de *Totales* mes a mes: lo devuelto resta de lo gastado en su mes hasta dejarlo en cero. Un
    // traspaso o una inversión no son gasto en *Totales*: de ellos se enseña lo que salió.
    val neto = filtro.categoria?.takeIf { it.esGasto || it.esIngreso }?.let { categoria ->
        Totales.porMes(elegidos, cuentas, vista).map { it.gastosPorCategoria[categoria] ?: Dinero.CERO }.suma()
    } ?: salio
    val devuelto = salio - neto
    // Lo que sobra del Bizum recibido no entra: resta de los gastos del mes (ver Totales, Bizum recibido).
    val sobra = entro - devuelto
    val esBizum = filtro.categoria == Categoria.BIZUM
    return Filtrados(
        filtro = filtro,
        vista = vista,
        cuentasPorId = cuentas.associateBy { it.id },
        cantidad = elegidos.size,
        gastos = neto,
        entradas = if (esBizum) Dinero.CERO else sobra,
        gastado = salio,
        devuelto = devuelto,
        bizumQueResta = if (esBizum) sobra else Dinero.CERO,
        porDia = elegidos.groupBy { it.fecha }.toSortedMap(compareByDescending { it })
            .map { (fecha, delDia) -> fecha to delDia.sortedWith(compareBy({ it.cuentaId }, { it.id })) },
        categoria = filtro.categoria ?: elegidos.mapNotNull { it.categoria }.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<Categoria, Int>> { it.value }.thenBy { it.key.ordinal })
            .firstOrNull()?.key,
        anotaciones = anotaciones,
    )
}

/** La categoría con la que un movimiento cuenta en los totales: sin categoría, otros gastos u otros ingresos según el signo. */
private fun categoriaEnTotales(m: Movimiento): Categoria =
    m.categoria ?: if (m.importe.esNegativo) Categoria.OTROS_GASTOS else Categoria.OTROS_INGRESOS
