package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.analisis.Comercios
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import java.time.temporal.ChronoUnit

/**
 * Devoluciones (ver *Categorías* en docs/PLAN.md): una entrada que devuelve un gasto no es un ingreso. Lleva la
 * categoría de ese gasto y lo resta en [Totales].
 *
 * Una entrada devuelve un gasto de la misma cuenta de los [DIAS] días anteriores (o del mismo día) si es del mismo
 * comercio y:
 * - del mismo importe, o
 * - de menos (una devolución parcial) si dice que es una devolución: su texto ([PALABRAS]) o el banco (la devolución de
 *   un pago con tarjeta, un recibo devuelto).
 *
 * El comercio es el de «Dónde más gastáis» ([Comercios.clave]) sin las palabras de devolución; sin texto (Trade
 * Republic), el mismo tipo de comercio que da el banco. Una entrada que dice que es una devolución pero no nombra el
 * comercio («Devolución de un pago con tarjeta», de las notificaciones de Trade Republic) devuelve un gasto del mismo
 * importe exacto, sea del comercio que sea. Cada gasto se devuelve una vez: las entradas van por fecha e identificador y
 * a cada una le toca el gasto del mismo importe antes que uno mayor y, a igualdad, el más cercano.
 *
 * Una entrada que dice que es una devolución pero no encuentra su gasto (es de antes de lo guardado) también lo es si
 * su categoría es de gasto: «DEVOLUCION AMAZON» resta de compras; y la de un pago con tarjeta que nada reconoce, de
 * compras ([devuelveUnPagoConTarjeta]).
 *
 * Lo marca el `pair_id` de la entrada, que empieza por [PREFIJO] (el de un traspaso empieza por `traspaso-`).
 */
object Devoluciones {

    /** Días que puede tardar una devolución. */
    const val DIAS = 60L

    /** Prefijo del `pair_id` de una devolución; detrás, la cuenta y el id del gasto que devuelve, si se sabe. */
    const val PREFIJO = "devolucion"
    private const val SEPARADOR = '|'

    /** Palabras de devolución, enteras y sin tildes. */
    val PALABRAS = listOf(
        "devolucion", "devoluciones", "devol", "dev", "reembolso", "reembolsos", "anulacion", "anulada", "refund", "refunded",
        "reversal", "chargeback", "erstattung", "ruckerstattung",
    )

    /** Categorías de gasto: las que una devolución puede restar. */
    val DE_GASTO: Set<Categoria> = Categoria.DE_GASTO.toSet()

    /**
     * Si [m] es una devolución ya clasificada: una entrada con una categoría de gasto y la marca en su `pair_id`, o puesta
     * a mano en una categoría de gasto (quien pone a mano en restaurantes un Bizum que le llega dice que devuelve una
     * cena, no que sea un ingreso).
     */
    fun esDevolucion(m: Movimiento): Boolean =
        m.importe.centimos > 0 && m.categoria in DE_GASTO &&
            (m.parId?.startsWith(PREFIJO) == true || m.origenCategoria == OrigenCategoria.MANUAL)

    /** El `pair_id` de una devolución de [gasto], o el de una sin gasto conocido. */
    fun parId(gasto: Movimiento?): String = if (gasto == null) PREFIJO else "$PREFIJO$SEPARADOR${gasto.cuentaId}$SEPARADOR${gasto.id}"

    /** La cuenta y el id del gasto que devuelve [m], si se sabe. */
    fun gastoDe(m: Movimiento): Pair<String, String>? {
        val resto = m.parId?.takeIf { it.startsWith(PREFIJO + SEPARADOR) }?.removePrefix(PREFIJO + SEPARADOR) ?: return null
        val corte = resto.indexOf(SEPARADOR).takeIf { it > 0 } ?: return null
        return resto.substring(0, corte) to resto.substring(corte + 1)
    }

    /** Si [m] dice que es una devolución: por su texto o porque el banco dice que devuelve un pago con tarjeta o un recibo. */
    fun diceQueLoEs(m: Movimiento): Boolean {
        if (m.importe.centimos <= 0) return false
        val texto = Texto.normalizar(listOfNotNull(m.descripcion, m.contraparte).joinToString(" "))
        if (PALABRAS.any { Texto.contiene(texto, it, completa = true) }) return true
        return SegunElBanco.operacion(SegunElBanco.codigo(m)) in setOf(TipoOperacion.PAGO_TARJETA, TipoOperacion.RECIBO) ||
            (m.codigoBanco == null && SegunElBanco.tipoDeComercio(m) != null)
    }

    /**
     * Si [m] dice que devuelve un pago con tarjeta en un comercio que nada reconoce: una entrada que dice que es una
     * devolución ([diceQueLoEs]) y que el banco o su texto dicen que es de una tarjeta. Como en el paso 5 bis
     * ([Categorizador.esPagoConTarjetaSinCategoria]), un tipo de comercio que la tabla conoce y deja sin categoría (un
     * banco, un cambio de divisa) no es una compra.
     */
    fun devuelveUnPagoConTarjeta(m: Movimiento): Boolean {
        if (!diceQueLoEs(m) || SegunElBanco.tipoDeComercio(m) != null) return false
        return esPagoConTarjeta(m)
    }

    private fun esPagoConTarjeta(m: Movimiento): Boolean =
        SegunElBanco.operacion(m) == TipoOperacion.PAGO_TARJETA ||
            Categorizador.TEXTOS_TARJETA.any { Texto.normalizar(Categorizador.textoDe(m)).contains(it) }

    /**
     * El gasto que devuelve cada entrada de [movimientos] que lo devuelve, por la clave (cuenta, id) de la entrada. No
     * mira las categorías: las entradas y los gastos puestos a mano también cuentan (una devolución de un gasto puesto a
     * mano lleva esa categoría), salvo las entradas puestas a mano, que no se tocan.
     */
    fun emparejar(movimientos: List<Movimiento>): Map<Pair<String, String>, Movimiento> {
        val gastosPorCuenta = movimientos.filter { it.importe.centimos < 0 }.groupBy { it.cuentaId }
        val usados = HashSet<Pair<String, String>>()
        val reparto = LinkedHashMap<Pair<String, String>, Movimiento>()
        val entradas = movimientos.filter { it.importe.centimos > 0 && it.origenCategoria != OrigenCategoria.MANUAL }
            .sortedWith(compareBy({ it.fecha }, { it.cuentaId }, { it.id }))
        for (e in entradas) {
            val comercio = comercio(e)
            val dice = diceQueLoEs(e)
            // Dice que es una devolución sin decir de qué comercio: vale cualquier gasto, pero solo del mismo importe.
            val deCualquiera = dice && comercio.isEmpty() && e.mcc.isNullOrBlank()
            val gasto = gastosPorCuenta[e.cuentaId].orEmpty()
                .asSequence()
                .filter { Traspasos.clave(it) !in usados }
                .filter { g -> !g.fecha.isAfter(e.fecha) && ChronoUnit.DAYS.between(g.fecha, e.fecha) <= DIAS }
                .filter { g -> -g.importe.centimos == e.importe.centimos || (dice && !deCualquiera && -g.importe.centimos > e.importe.centimos) }
                .filter { g -> deCualquiera || mismoComercio(comercio, e, g) }
                .minWithOrNull(
                    compareBy<Movimiento> { if (-it.importe.centimos == e.importe.centimos) 0 else 1 }
                        // Sin comercio, antes un pago con tarjeta que otra cosa: es lo que se devuelve así.
                        .thenBy { if (deCualquiera && !esPagoConTarjeta(it)) 1 else 0 }
                        .thenBy { ChronoUnit.DAYS.between(it.fecha, e.fecha) }
                        .thenBy { it.id },
                ) ?: continue
            usados += Traspasos.clave(gasto)
            reparto[Traspasos.clave(e)] = gasto
        }
        return reparto
    }

    private fun mismoComercio(comercioEntrada: String, e: Movimiento, g: Movimiento): Boolean {
        val delGasto = comercio(g)
        return if (comercioEntrada.isNotEmpty() || delGasto.isNotEmpty()) {
            comercioEntrada == delGasto
        } else {
            e.mcc != null && e.mcc == g.mcc
        }
    }

    /** El comercio de [m] sin las palabras de devolución: «DEVOLUCION COMPRA TARJ. ZARA GRAN VIA» es «zara gran». */
    fun comercio(m: Movimiento): String {
        val palabras = Texto.normalizar(Comercios.texto(m)).split(' ').filter { it.trim('.', ',', ':', ';') !in PALABRAS }
        return Comercios.clave(palabras.joinToString(" "))
    }
}
