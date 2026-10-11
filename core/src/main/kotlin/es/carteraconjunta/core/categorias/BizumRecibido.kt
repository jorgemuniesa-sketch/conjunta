package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import java.time.temporal.ChronoUnit

/**
 * Un Bizum que entra no es un ingreso: es alguien que os devuelve su parte de algo que pagasteis (ver *Categorías*,
 * regla 3 ter, en docs/PLAN.md). Resta del gasto como cualquier devolución ([Devoluciones]) y lleva la categoría del
 * gasto al que más probablemente devuelve:
 *
 * 1. Si es la devolución de un gasto del mismo comercio (regla 3 bis, por ejemplo un Bizum que vuelve con el mismo
 *    importe a quien se lo mandasteis), ese.
 * 2. Si su concepto tiene una palabra clave de una categoría de gasto («BIZUM DE ANA CENA SABADO» es de restaurantes),
 *    esa categoría.
 * 3. Si no, un gasto de la misma cuenta de los [DIAS] días anteriores (o del mismo día) del que aún queda por devolver al
 *    menos lo que entra: primero uno que sea justo lo que se paga a partes iguales (el importe del Bizum, el doble, el
 *    triple…, hasta diez partes); si no hay, el más reciente y, a igualdad de día, el mayor. Así, si pagasteis la cena
 *    de 60 € con tarjeta y al día siguiente llegan dos Bizum de 20 €, los dos restan de restaurantes, y no más de lo que
 *    costó.
 *    No cuentan los gastos de efectivo, de impuestos y tasas ni de comisiones del banco ([SIN_DEVOLVER]): nadie devuelve una parte de ellos.
 * 4. Si no hay ninguno, resta de Bizum (lo que habéis mandado por Bizum ese mes).
 *
 * Un Bizum que sale sigue siendo un gasto, y un Bizum que una regla vuestra pone en una categoría de ingresos sigue
 * siendo un ingreso: lo habéis dicho vosotros. Lo puesto a mano no se toca.
 */
object BizumRecibido {

    /** Días hacia atrás en los que se busca el gasto que devuelve un Bizum (el mismo día también cuenta). */
    const val DIAS = 7L

    /** Gastos de los que nadie devuelve una parte por Bizum. */
    val SIN_DEVOLVER: Set<Categoria> = setOf(Categoria.EFECTIVO, Categoria.IMPUESTOS, Categoria.COMISIONES)

    /** Si [m] es un Bizum, entre o salga: lo dice su texto o el banco. */
    fun esBizum(m: Movimiento): Boolean =
        Texto.contiene(Texto.normalizar(Categorizador.textoDe(m)), PALABRA, completa = true) ||
            SegunElBanco.operacion(m) == TipoOperacion.BIZUM

    /** Si [m] es un Bizum que entra. */
    fun esRecibido(m: Movimiento): Boolean = m.importe.centimos > 0 && esBizum(m)

    /**
     * El gasto que devuelve cada uno de los [bizums] (paso 3), por su clave (cuenta, id). [categorizados] son todos los
     * movimientos ya categorizados: de ellos salen los gastos y lo que ya les han devuelto otras devoluciones. Los Bizum
     * van por fecha, cuenta e id, así que el resultado no depende del orden en que lleguen.
     */
    internal fun repartir(bizums: List<Movimiento>, categorizados: List<Movimiento>): Map<Pair<String, String>, Movimiento> {
        val devuelto = HashMap<Pair<String, String>, Long>()
        for (d in categorizados) {
            if (!Devoluciones.esDevolucion(d)) continue
            val gasto = Devoluciones.gastoDe(d) ?: continue
            devuelto.merge(gasto, d.importe.centimos, Long::plus)
        }
        val gastosPorCuenta = categorizados
            .filter { it.importe.centimos < 0 && it.categoria in Devoluciones.DE_GASTO && it.categoria !in SIN_DEVOLVER }
            .groupBy { it.cuentaId }
        val reparto = LinkedHashMap<Pair<String, String>, Movimiento>()
        for (b in bizums.sortedWith(compareBy({ it.fecha }, { it.cuentaId }, { it.id }))) {
            val gasto = gastosPorCuenta[b.cuentaId].orEmpty()
                .asSequence()
                .filter { g -> !g.fecha.isAfter(b.fecha) && ChronoUnit.DAYS.between(g.fecha, b.fecha) <= DIAS }
                .filter { g -> -g.importe.centimos - (devuelto[Traspasos.clave(g)] ?: 0L) >= b.importe.centimos }
                .sortedWith(
                    compareByDescending<Movimiento> { aPartesIguales(it, b) }
                        .thenByDescending { it.fecha }
                        .thenBy { it.importe.centimos }
                        .thenBy { it.id },
                )
                .firstOrNull() ?: continue
            devuelto.merge(Traspasos.clave(gasto), b.importe.centimos, Long::plus)
            reparto[Traspasos.clave(b)] = gasto
        }
        return reparto
    }

    /**
     * Si [gasto] es justo lo que pagaríais entre [PARTES_MAXIMAS] o menos a partes iguales con quien manda [bizum]: su
     * importe es el del Bizum, el doble, el triple… Es la pista más clara de a qué devuelve.
     */
    private fun aPartesIguales(gasto: Movimiento, bizum: Movimiento): Boolean {
        val total = -gasto.importe.centimos
        val parte = bizum.importe.centimos
        return parte > 0 && total % parte == 0L && total / parte in 1..PARTES_MAXIMAS
    }

    /** Lo más entre cuántos se reparte un gasto. */
    private const val PARTES_MAXIMAS = 10L

    private const val PALABRA = "bizum"
}
