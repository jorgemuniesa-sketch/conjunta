package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.Desglose
import es.carteraconjunta.core.analisis.DesgloseDelMes
import es.carteraconjunta.core.analisis.ParteDeCifra
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate
import java.time.YearMonth

/*
 * Lo que pinta la pantalla de una cifra del mes (ver PantallaCifra): se calcula fuera del hilo de la pantalla. Sin
 * Android ni Compose, para probarlo con JUnit.
 */

/** Una cifra del mes en una vista, con los movimientos que la componen y sus partes. */
internal class CifraEnVista(
    val cifra: CifraDelMes,
    val vista: Vista,
    val desglose: DesgloseDelMes,
    val cuentasPorId: Map<String, Cuenta>,
    /** Los movimientos que componen la cifra, por día, del más reciente al más antiguo. */
    val porDia: List<Pair<LocalDate, List<Movimiento>>>,
    /** Lo invertido por cuenta (solo en [CifraDelMes.INVERTIDO]). */
    val porCuenta: List<ParteDeCifra<String>>,
    /** Lo invertido por ETF, con las inversiones sin ETF al final con clave null (solo en [CifraDelMes.INVERTIDO]). */
    val porEtf: List<ParteDeCifra<String?>>,
    /** El nombre de cada ETF de [porEtf], por ISIN. */
    val nombresEtf: Map<String, String>,
    /** Lo que vuelve de la cartera, por día (solo en [CifraDelMes.INVERTIDO]): no resta de lo invertido. */
    val vueltaPorDia: List<Pair<LocalDate, List<Movimiento>>>,
    val anotaciones: Anotaciones = Anotaciones.NINGUNA,
) {
    val mes: YearMonth get() = desglose.mes

    /** Cuántos movimientos componen la cifra. */
    val cantidad: Int get() = porDia.sumOf { it.second.size }
}

/**
 * La [cifra] de [mes] en [vista], con las reglas de *Totales*. [etfs] es el ISIN de cada compra deducida, por persona e
 * id del movimiento ([RepositorioMovimientos.etfsDelMes]); [nombresEtf], el nombre de cada ETF por ISIN.
 */
internal fun calcularCifra(
    cifra: CifraDelMes,
    movimientos: List<Movimiento>,
    cuentas: List<Cuenta>,
    vista: Vista,
    mes: YearMonth,
    etfs: Map<Pair<String, String>, String> = emptyMap(),
    nombresEtf: Map<String, String> = emptyMap(),
    anotaciones: Anotaciones = Anotaciones.NINGUNA,
): CifraEnVista {
    val desglose = Desglose.delMes(movimientos, cuentas, vista, mes)
    val cuentasPorId = cuentas.associateBy { it.id }
    val conInversion = cifra == CifraDelMes.INVERTIDO
    // Solo Trade Republic tiene compras deducidas: de una cuenta de una persona, por su id de movimiento.
    val etfDe = { m: Movimiento ->
        cuentasPorId[m.cuentaId]?.titular?.takeIf { it != Titular.CONJUNTA }?.let { etfs[it.id to m.id] }
    }
    return CifraEnVista(
        cifra = cifra,
        vista = vista,
        desglose = desglose,
        cuentasPorId = cuentasPorId,
        porDia = porDia(desglose.movimientos(cifra)),
        porCuenta = if (conInversion) desglose.invertidoPorCuenta() else emptyList(),
        porEtf = if (conInversion) desglose.invertidoPorEtf(etfDe) else emptyList(),
        nombresEtf = nombresEtf,
        vueltaPorDia = if (conInversion) porDia(desglose.vuelveDeLaCartera) else emptyList(),
        anotaciones = anotaciones,
    )
}

/** Agrupa por día, del más reciente al más antiguo, conservando el orden de cada día. */
private fun porDia(lista: List<Movimiento>): List<Pair<LocalDate, List<Movimiento>>> =
    lista.groupBy { it.fecha }.toSortedMap(compareByDescending { it }).toList()
