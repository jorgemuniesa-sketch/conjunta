package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.YearMonth

/*
 * De qué movimientos sale cada cifra del mes («Este mes» de Inicio y el resumen del análisis): los que suman a los
 * ingresos, los que suman a los gastos, lo devuelto que los resta, lo invertido y lo que no cuenta. Con las reglas de
 * *Totales*: las cifras son las de [Totales.delMes] y cada lista suma exactamente su cifra.
 */

/** Las cifras del mes que se pueden abrir para ver de dónde salen. [TRASPASOS] es lo que no cuenta en el ahorro. */
enum class CifraDelMes(val id: String) {
    INGRESOS("ingresos"),
    GASTOS("gastos"),
    AHORRO("ahorro"),
    INVERTIDO("invertido"),
    TRASPASOS("traspasos"),
    ;

    companion object {
        fun deId(id: String): CifraDelMes? = entries.firstOrNull { it.id == id }
    }
}

/** Cómo cuenta un movimiento en las cifras de su mes, según *Totales*. */
enum class Papel {
    /** Suma a los ingresos. */
    INGRESO,

    /** Suma a los gastos. */
    GASTO,

    /**
     * Devuelve un gasto: lo resta de su categoría y, si sobra, lo que sobra es ingreso. Lo que sobra de un Bizum que entra
     * resta de los gastos del mes en total.
     */
    DEVOLUCION,

    /** Pasa del efectivo a la cartera: va aparte, en lo invertido. */
    INVERSION,

    /** Vuelve de la cartera al efectivo: no es ingreso ni resta de lo invertido. */
    VUELVE_DE_LA_CARTERA,

    /** Cambia de una cuenta vuestra a otra: no cuenta. */
    TRASPASO,

    /** Un importe de cero: no suma a nada. */
    NINGUNO,
}

/** Una parte de una cifra: una categoría, una cuenta o un ETF, con lo que suma y cuántos movimientos son. */
data class ParteDeCifra<T>(val clave: T, val importe: Dinero, val movimientos: Int)

/**
 * Los movimientos de un mes en una vista, repartidos según cómo cuentan. Las listas van del más reciente al más
 * antiguo. Todos los importes, en positivo.
 */
data class DesgloseDelMes(
    val mes: YearMonth,
    val vista: Vista,
    /** Las cifras de [Totales.delMes]: las mismas de Inicio, Movimientos y el análisis. */
    val totales: TotalesMes,
    val ingresos: List<Movimiento>,
    val gastos: List<Movimiento>,
    val devoluciones: List<Movimiento>,
    val invertido: List<Movimiento>,
    val vuelveDeLaCartera: List<Movimiento>,
    val traspasos: List<Movimiento>,
    /** Lo devuelto que resta de los gastos del mes: de su categoría y, lo que sobra de Bizum, del total. */
    val devueltoDeGastos: Dinero,
    /**
     * Lo devuelto que sobra porque el gasto era de otro mes: cuenta como ingreso de su categoría. Lo que sobra de Bizum
     * no, salvo que pase de todo lo gastado en el mes.
     */
    val devueltoComoIngreso: Dinero,
) {
    /** Lo que suman las salidas que son gasto, antes de restar lo devuelto. */
    val gastosSinDevoluciones: Dinero get() = gastos.map { -it.importe }.suma()

    /** Lo que suman las entradas que son ingreso, sin lo devuelto que sobra. */
    val ingresosDeEntradas: Dinero get() = ingresos.map { it.importe }.suma()

    /** Lo que suman las devoluciones. */
    val devuelto: Dinero get() = devoluciones.map { it.importe }.suma()

    /** Lo que vuelve de la cartera. */
    val vuelto: Dinero get() = vuelveDeLaCartera.map { it.importe }.suma()

    /** Lo que entra y lo que sale por traspasos entre vuestras cuentas. */
    val traspasosEntran: Dinero get() = traspasos.filter { it.importe.centimos > 0 }.map { it.importe }.suma()
    val traspasosSalen: Dinero get() = traspasos.filter { it.importe.esNegativo }.map { -it.importe }.suma()

    /**
     * Los movimientos que componen [cifra]. Los ingresos son sus entradas (lo devuelto que sobra, [devueltoComoIngreso],
     * se dice aparte); los gastos, sus salidas y las devoluciones que los restan; el ahorro, los de los dos.
     */
    fun movimientos(cifra: CifraDelMes): List<Movimiento> = when (cifra) {
        CifraDelMes.INGRESOS -> ingresos
        CifraDelMes.GASTOS -> enOrden(gastos + devoluciones)
        CifraDelMes.AHORRO -> enOrden(ingresos + gastos + devoluciones)
        CifraDelMes.INVERTIDO -> invertido
        CifraDelMes.TRASPASOS -> traspasos
    }

    /** Lo invertido por cuenta, de más a menos (a igualdad, por id de cuenta). */
    fun invertidoPorCuenta(): List<ParteDeCifra<String>> = partes(invertido) { it.cuentaId }

    /**
     * Lo invertido por ETF, de más a menos: [etfDe] dice el ETF de cada movimiento (su ISIN), o null si aún no lo tiene
     * (esas van juntas, con clave null, al final).
     */
    fun invertidoPorEtf(etfDe: (Movimiento) -> String?): List<ParteDeCifra<String?>> {
        val conEtf = partes(invertido.filter { etfDe(it) != null }) { etfDe(it) }
        val sinEtf = invertido.filter { etfDe(it) == null }
        return if (sinEtf.isEmpty()) conEtf else conEtf + ParteDeCifra(null, sinEtf.map { -it.importe }.suma(), sinEtf.size)
    }

    private fun <T> partes(lista: List<Movimiento>, clave: (Movimiento) -> T): List<ParteDeCifra<T>> =
        lista.groupBy(clave)
            .map { (k, movs) -> ParteDeCifra(k, movs.map { -it.importe }.suma(), movs.size) }
            .sortedWith(compareByDescending<ParteDeCifra<T>> { it.importe }.thenBy { it.clave.toString() })

    companion object {
        /** El mismo orden que la lista de Movimientos: del día más reciente al más antiguo y, en un día, por cuenta e id. */
        internal fun enOrden(lista: List<Movimiento>): List<Movimiento> =
            lista.sortedWith(compareByDescending<Movimiento> { it.fecha }.thenBy { it.cuentaId }.thenBy { it.id })
    }
}

/** Reparte los movimientos de un mes según *Totales*. Sin efectos secundarios. */
object Desglose {

    /** Cómo cuenta [m] en las cifras de su mes: las mismas ramas, en el mismo orden, que [Totales]. */
    fun papel(m: Movimiento): Papel = when {
        m.categoria == Categoria.TRASPASO -> Papel.TRASPASO
        m.categoria == Categoria.INVERSION -> when {
            m.importe.centimos < 0 -> Papel.INVERSION
            m.importe.centimos > 0 -> Papel.VUELVE_DE_LA_CARTERA
            else -> Papel.NINGUNO
        }
        Devoluciones.esDevolucion(m) -> Papel.DEVOLUCION
        m.importe.centimos > 0 -> Papel.INGRESO
        m.importe.centimos < 0 -> Papel.GASTO
        else -> Papel.NINGUNO
    }

    /** Los movimientos de [mes] en [vista], repartidos, con las cifras de [Totales.delMes]. */
    fun delMes(movimientos: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista, mes: YearMonth): DesgloseDelMes {
        val delMes = DesgloseDelMes.enOrden(Totales.deLaVista(movimientos, cuentas, vista).filter { YearMonth.from(it.fecha) == mes })
        val totales = Totales.delMes(delMes, cuentas, vista, mes)
        val porPapel = delMes.groupBy(::papel)
        fun de(p: Papel) = porPapel[p].orEmpty()
        val gastos = de(Papel.GASTO)
        val devoluciones = de(Papel.DEVOLUCION)
        // Lo devuelto resta del gasto de su categoría hasta dejarlo en cero y lo que sobra de Bizum, de los gastos del mes
        // en total; el resto que sobra es ingreso (ver Totales). Sale de las cifras de Totales para que cuadre siempre:
        // los ingresos son las entradas que lo son más lo devuelto que sobra.
        val ingresos = de(Papel.INGRESO)
        val comoIngreso = totales.ingresos - ingresos.map { it.importe }.suma()
        val deGastos = devoluciones.map { it.importe }.suma() - comoIngreso
        return DesgloseDelMes(
            mes = mes,
            vista = vista,
            totales = totales,
            ingresos = ingresos,
            gastos = gastos,
            devoluciones = devoluciones,
            invertido = de(Papel.INVERSION),
            vuelveDeLaCartera = de(Papel.VUELVE_DE_LA_CARTERA),
            traspasos = de(Papel.TRASPASO),
            devueltoDeGastos = deGastos,
            devueltoComoIngreso = comoIngreso,
        )
    }
}
