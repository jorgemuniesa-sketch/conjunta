package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import java.time.LocalDate

/** El saldo de una cuenta al acabar un día. */
data class SaldoDia(val fecha: LocalDate, val saldo: Dinero)

/**
 * El saldo de una cuenta día a día, del más antiguo al más reciente y sin huecos: un día sin movimientos repite el
 * saldo del anterior.
 */
data class SerieSaldo(
    val dias: List<SaldoDia>,
    /**
     * false si la serie empieza más tarde de lo pedido porque no hay movimientos guardados más antiguos: de antes no
     * se sabe nada, y no se pinta como si el saldo no se hubiera movido.
     */
    val completa: Boolean,
) {
    /** El saldo al acabar [fecha], o null si ese día no está en la serie. */
    fun saldoEl(fecha: LocalDate): Dinero? {
        val primero = dias.firstOrNull()?.fecha ?: return null
        val i = fecha.toEpochDay() - primero.toEpochDay()
        return if (i >= 0 && i < dias.size) dias[i.toInt()].saldo else null
    }

    companion object {
        val VACIA = SerieSaldo(emptyList(), completa = false)
    }
}

/**
 * El banco solo da el saldo de ahora, no el de cada día. El de los días anteriores se reconstruye hacia atrás con los
 * movimientos guardados: **el saldo de un día es el saldo de referencia menos todo lo que se movió después de ese día**.
 *
 * - La referencia es el saldo guardado de la cuenta y su fecha. Si el saldo no tiene fecha, o la trae posterior a hoy,
 *   vale como de hoy. El saldo de un día cuenta todos los movimientos de ese día.
 * - Si la fecha del saldo es anterior a hoy, los días posteriores suman lo que se haya movido después de ella.
 * - La serie va de hoy menos [DIAS] días hasta hoy, con un punto por día. Un día sin movimientos repite el saldo del
 *   día anterior.
 * - Si el movimiento más antiguo que hay guardado de la cuenta es posterior al principio del periodo, la serie empieza
 *   ese día: de antes no hay datos.
 * - Sin ningún movimiento guardado solo se conoce el saldo de hoy: la serie es ese único punto.
 * - Sin saldo no hay serie.
 *
 * Es una reconstrucción: los movimientos pendientes no se guardan, así que el saldo de un día puede diferir en lo que
 * el banco tuviera retenido ese día.
 */
object SaldoReconstruido {

    /** Días hacia atrás que se pintan en la pantalla de una cuenta. */
    const val DIAS = 90

    /**
     * [movimientos] son los de la cuenta, sin los borrados: hacen falta los del periodo y, si el saldo es anterior al
     * periodo, los posteriores a su fecha; los demás no molestan. [primerMovimiento] es la fecha del más antiguo que
     * hay guardado de la cuenta, por si [movimientos] no los trae todos.
     */
    fun serie(
        saldo: Dinero?,
        fechaSaldo: LocalDate?,
        movimientos: List<Movimiento>,
        hoy: LocalDate,
        primerMovimiento: LocalDate? = movimientos.minOfOrNull { it.fecha },
        dias: Int = DIAS,
    ): SerieSaldo {
        require(dias >= 0) { "Días negativos: $dias" }
        if (saldo == null) return SerieSaldo.VACIA
        if (primerMovimiento == null || primerMovimiento.isAfter(hoy)) return SerieSaldo(listOf(SaldoDia(hoy, saldo)), completa = false)

        val referencia = fechaSaldo?.takeIf { !it.isAfter(hoy) } ?: hoy
        val pedido = hoy.minusDays(dias.toLong())
        val inicio = maxOf(pedido, primerMovimiento)

        val movidoEl = HashMap<LocalDate, Long>()
        for (m in movimientos) {
            if (m.fecha.isAfter(inicio) && !m.fecha.isAfter(hoy)) movidoEl.merge(m.fecha, m.importe.centimos, Math::addExact)
        }

        val total = (hoy.toEpochDay() - inicio.toEpochDay()).toInt() + 1
        val saldos = LongArray(total)
        fun indice(fecha: LocalDate) = (fecha.toEpochDay() - inicio.toEpochDay()).toInt()

        // De la referencia hacia atrás: al saldo de un día se llega quitando lo que se movió al día siguiente.
        // Si la referencia es anterior al periodo (un saldo muy antiguo), se llega al primer día sumando hacia delante.
        val ancla = maxOf(referencia, inicio)
        var enAncla = saldo.centimos
        if (referencia.isBefore(inicio)) {
            for (m in movimientos) {
                if (m.fecha.isAfter(referencia) && !m.fecha.isAfter(inicio)) enAncla = Math.addExact(enAncla, m.importe.centimos)
            }
        }
        saldos[indice(ancla)] = enAncla
        var dia = ancla
        while (dia.isAfter(inicio)) {
            val anterior = dia.minusDays(1)
            saldos[indice(anterior)] = Math.subtractExact(saldos[indice(dia)], movidoEl[dia] ?: 0L)
            dia = anterior
        }
        // De la referencia hacia delante, si el saldo guardado no es de hoy.
        dia = ancla
        while (dia.isBefore(hoy)) {
            val siguiente = dia.plusDays(1)
            saldos[indice(siguiente)] = Math.addExact(saldos[indice(dia)], movidoEl[siguiente] ?: 0L)
            dia = siguiente
        }

        return SerieSaldo(
            dias = List(total) { i -> SaldoDia(inicio.plusDays(i.toLong()), Dinero(saldos[i])) },
            completa = inicio == pedido,
        )
    }
}
