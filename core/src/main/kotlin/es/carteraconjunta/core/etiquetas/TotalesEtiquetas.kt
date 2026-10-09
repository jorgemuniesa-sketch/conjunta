package es.carteraconjunta.core.etiquetas

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate

/**
 * Lo que suman los movimientos de una etiqueta en una vista, con las reglas de *Totales* de docs/PLAN.md: los
 * traspasos entre vuestras cuentas no cuentan, lo invertido va aparte (no es un gasto) y lo que vuelve de la cartera no
 * es un ingreso. Todos los importes van en positivo salvo [neto].
 */
data class ResumenEtiqueta(
    val etiqueta: String,
    val clave: String,
    /** Cuántos movimientos de la vista la llevan, también los traspasos y la inversión. */
    val cantidad: Int,
    val gastos: Dinero,
    val ingresos: Dinero,
    val invertido: Dinero,
    /** El día del primer movimiento de la vista que la lleva; null si no la lleva ninguno. */
    val desde: LocalDate?,
    /** El día del último; null si no la lleva ninguno. */
    val hasta: LocalDate?,
) {
    /** Lo que entró menos lo gastado. Lo invertido no resta: sigue siendo vuestro. */
    val neto: Dinero get() = ingresos - gastos
}

/** Los movimientos y las cifras de cada etiqueta en una vista. Sin efectos secundarios. */
object TotalesEtiquetas {

    /**
     * Los movimientos de la [vista] que llevan la etiqueta de [clave], del más reciente al más antiguo (y, el mismo día,
     * por cuenta e identificador). Los de cuentas que ya no están no cuentan.
     */
    fun movimientos(
        clave: String,
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        anotaciones: Anotaciones,
    ): List<Movimiento> = Totales.deLaVista(movimientos, cuentas, vista)
        .filter { anotaciones.tiene(it, clave) }
        .sortedWith(ORDEN)

    /** Lo que suma la etiqueta de [clave] en la [vista]; null si esa etiqueta no existe. */
    fun de(
        clave: String,
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        anotaciones: Anotaciones,
    ): ResumenEtiqueta? {
        val etiqueta = anotaciones.etiqueta(clave) ?: return null
        return resumen(etiqueta, movimientos(clave, movimientos, cuentas, vista, anotaciones), cuentas, vista)
    }

    /**
     * Lo que suma cada etiqueta en la [vista]. Primero las que llevan algún movimiento de la vista, de la que tiene el
     * último más reciente a la que lo tiene más antiguo; detrás, las que no llevan ninguno, por orden alfabético.
     */
    fun todas(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        anotaciones: Anotaciones,
    ): List<ResumenEtiqueta> {
        if (anotaciones.etiquetas.isEmpty()) return emptyList()
        val porClave = HashMap<String, MutableList<Movimiento>>()
        for (m in Totales.deLaVista(movimientos, cuentas, vista)) {
            anotaciones.de(m)?.etiquetas?.forEach { porClave.getOrPut(Etiquetas.clave(it)) { mutableListOf() } += m }
        }
        return anotaciones.etiquetas
            .map { resumen(it, porClave[it.clave].orEmpty().sortedWith(ORDEN), cuentas, vista) }
            .sortedWith(
                compareBy<ResumenEtiqueta> { it.hasta == null }
                    .thenByDescending { it.hasta }
                    .thenBy { it.clave },
            )
    }

    /** Las cifras de [deLaEtiqueta], que ya son los movimientos de la vista que la llevan, con [Totales]. */
    private fun resumen(etiqueta: EtiquetaUsada, deLaEtiqueta: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista): ResumenEtiqueta {
        val porMes = Totales.porMes(deLaEtiqueta, cuentas, vista)
        return ResumenEtiqueta(
            etiqueta = etiqueta.etiqueta,
            clave = etiqueta.clave,
            cantidad = deLaEtiqueta.size,
            gastos = porMes.fold(Dinero.CERO) { suma, mes -> suma + mes.gastos },
            ingresos = porMes.fold(Dinero.CERO) { suma, mes -> suma + mes.ingresos },
            invertido = porMes.fold(Dinero.CERO) { suma, mes -> suma + mes.invertido },
            desde = deLaEtiqueta.minOfOrNull { it.fecha },
            hasta = deLaEtiqueta.maxOfOrNull { it.fecha },
        )
    }

    private val ORDEN = compareByDescending<Movimiento> { it.fecha }.thenBy { it.cuentaId }.thenBy { it.id }
}
