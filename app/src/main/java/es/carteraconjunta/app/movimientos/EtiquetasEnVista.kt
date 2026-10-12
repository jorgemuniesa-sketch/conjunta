package es.carteraconjunta.app.movimientos

import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.ResumenEtiqueta
import es.carteraconjunta.core.etiquetas.TotalesEtiquetas
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate

/*
 * Lo que las pantallas de las etiquetas calculan fuera del hilo de la pantalla. Sin Android ni Compose, para probarlo
 * con JUnit. Las cifras salen de `TotalesEtiquetas`, en core, con las reglas de *Totales*.
 */

/** Las etiquetas con lo que suma cada una en una [vista], de la usada más recientemente a la que menos. */
internal class EtiquetasEnVista(val vista: Vista, val resumenes: List<ResumenEtiqueta>)

/** Lo que se pinta de una etiqueta en una vista. */
internal class EtiquetaEnVista(
    val clave: String,
    val vista: Vista,
    /** Lo que suma en la vista; null si la etiqueta ya no está en ningún movimiento. */
    val resumen: ResumenEtiqueta?,
    /** En cuántos movimientos está, en todas las vistas: los que cambian al renombrarla o borrarla. */
    val enTodas: Int,
    /** Sus movimientos de la vista por día, del más reciente al más antiguo. */
    val porDia: List<Pair<LocalDate, List<Movimiento>>>,
    val cuentasPorId: Map<String, Cuenta>,
    val anotaciones: Anotaciones,
)

/** Lo que suma cada etiqueta en la [vista]. [movimientos] son al menos los que tienen etiquetas; los demás no cuentan. */
internal fun calcularEtiquetas(movimientos: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista, anotaciones: Anotaciones) =
    EtiquetasEnVista(vista, TotalesEtiquetas.todas(movimientos, cuentas, vista, anotaciones))

/** La etiqueta de [clave] en la [vista]: lo que suma y sus movimientos por día. */
internal fun calcularEtiqueta(
    clave: String,
    movimientos: List<Movimiento>,
    cuentas: List<Cuenta>,
    vista: Vista,
    anotaciones: Anotaciones,
): EtiquetaEnVista {
    val suyos = TotalesEtiquetas.movimientos(clave, movimientos, cuentas, vista, anotaciones)
    return EtiquetaEnVista(
        clave = clave,
        vista = vista,
        resumen = TotalesEtiquetas.de(clave, movimientos, cuentas, vista, anotaciones),
        enTodas = anotaciones.etiqueta(clave)?.movimientos ?: 0,
        porDia = suyos.groupBy { it.fecha }.toList(),
        cuentasPorId = cuentas.associateBy { it.id },
        anotaciones = anotaciones,
    )
}

/**
 * De qué día a qué día van los movimientos de una etiqueta, corto: `3 jul 2026`, `3 jul – 10 jul 2026` o, si son de
 * años distintos, `28 dic 2025 – 4 ene 2026`. Con [anoEnCurso], lo de ese año va sin el año (`3 jul – 10 jul`): en una
 * fila de lista no hace falta y así no se parte en dos líneas.
 */
internal fun periodoDe(desde: LocalDate, hasta: LocalDate, anoEnCurso: Int? = null): String = when {
    desde.year == anoEnCurso && hasta.year == anoEnCurso ->
        if (desde == hasta) Formato.fechaCorta(desde) else Formato.fechaCorta(desde) + " – " + Formato.fechaCorta(hasta)
    desde == hasta -> Formato.fecha(desde)
    desde.year == hasta.year -> Formato.fechaCorta(desde) + " – " + Formato.fecha(hasta)
    else -> Formato.fecha(desde) + " – " + Formato.fecha(hasta)
}
