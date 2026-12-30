package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Lo que pone una fila del CSV en el movimiento de Trade Republic que le toca: el concepto, quién es la otra parte y su
 * cuenta (en una transferencia) y el tipo de comercio (en un pago con tarjeta).
 */
data class FilaEfectivo(
    val fecha: LocalDate,
    val importe: Dinero,
    val descripcion: String,
    val contraparte: String?,
    val cuentaOtraParte: String? = null,
    val mcc: String? = null,
)

/**
 * Qué fila del CSV va a cada movimiento de Trade Republic, que llega del banco sin ningún texto (ver *CSV de Trade
 * Republic* en docs/PLAN.md):
 *
 * - El importe es el mismo, al céntimo y con su signo. La fecha puede no serlo: el banco apunta un pago el día que se
 *   liquida, así que vale desde [DIAS_ANTES] días antes hasta [DIAS_DESPUES] días después del de la fila. Antes se pedía
 *   la fecha exacta y casi todos los pagos con tarjeta se quedaban sin concepto.
 * - Una fila va a un solo movimiento y un movimiento recibe una sola fila. De los pagos del mismo importe se emparejan los
 *   más posibles y, entre las formas de hacerlo, la que menos días separa; van en orden, sin cruzarse (el primer café, con
 *   el primer apunte). Un movimiento anterior a su fila es raro y cuenta como más lejos que uno posterior.
 * - Un movimiento que ya tiene texto (de una notificación, del banco o del propio CSV) se lleva también su fila, para que
 *   no acabe en otro del mismo importe, pero su texto no se cambia nunca.
 *
 * Es una función pura, no depende del orden de las listas, y repetirla no cambia nada.
 */
object CompletarConCsv {

    const val DIAS_DESPUES = 5L
    const val DIAS_ANTES = 2L

    /**
     * Los [movimientos], en el mismo orden, con lo que les falta. Hay que pasar solo los de la cuenta de Trade Republic de
     * la persona del CSV.
     */
    fun completar(movimientos: List<Movimiento>, filas: Iterable<FilaEfectivo>): List<Movimiento> {
        val porImporte = filas.groupBy { it.importe.centimos }
        val nuevos = HashMap<Pair<String, String>, Movimiento>()
        movimientos.groupBy { it.importe.centimos }.forEach { (centimos, iguales) ->
            val suyas = porImporte[centimos] ?: return@forEach
            // Si a ninguno le falta nada, no hay nada que buscar.
            if (iguales.none { it.descripcion.isBlank() || it.mcc == null || it.cuentaOtraParte == null }) return@forEach
            parejas(iguales, suyas).forEach { (m, fila) -> completado(m, fila)?.let { nuevos[m.cuentaId to m.id] = it } }
        }
        return if (nuevos.isEmpty()) movimientos else movimientos.map { nuevos[it.cuentaId to it.id] ?: it }
    }

    /** Las parejas de unos movimientos y unas filas del mismo importe. */
    private fun parejas(movimientos: List<Movimiento>, filas: List<FilaEfectivo>): List<Pair<Movimiento, FilaEfectivo>> {
        val resultado = mutableListOf<Pair<Movimiento, FilaEfectivo>>()
        val quedanM = movimientos.sortedWith(compareBy({ it.fecha }, { it.id }, { it.cuentaId })).toMutableList()
        val quedanF = filas.sortedWith(compareBy({ it.fecha }, { it.descripcion }, { it.contraparte.orEmpty() })).toMutableList()
        // Primero, cada movimiento que ya lleva el concepto de una fila (el que le puso una pasada anterior), con ella.
        for (texto in quedanM.mapTo(LinkedHashSet()) { it.descripcion }) {
            if (texto.isBlank()) continue
            val hechas = enOrden(quedanM.filter { it.descripcion == texto }, quedanF.filter { it.descripcion == texto })
            resultado += hechas
            hechas.forEach { (m, f) ->
                quedanM.remove(m)
                quedanF.removeAt(quedanF.indexOfFirst { it === f })
            }
        }
        return resultado + enOrden(quedanM, quedanF)
    }

    /**
     * El mayor número de parejas sin cruzarse y, a igualdad, las menos separadas: lo de siempre para alinear dos listas
     * ordenadas, mirando para cada par de finales si conviene emparejarlos o dejar fuera uno de los dos.
     */
    private fun enOrden(ms: List<Movimiento>, fs: List<FilaEfectivo>): List<Pair<Movimiento, FilaEfectivo>> {
        if (ms.isEmpty() || fs.isEmpty()) return emptyList()
        // Lo mejor con los movimientos desde el i y las filas desde la j: cuántas parejas y cuánto las separa.
        val cuantas = Array(ms.size + 1) { IntArray(fs.size + 1) }
        val lejos = Array(ms.size + 1) { LongArray(fs.size + 1) }
        fun mejor(n: Int, d: Long, otraN: Int, otraD: Long) = n > otraN || (n == otraN && d < otraD)
        for (i in ms.indices.reversed()) for (j in fs.indices.reversed()) {
            var n = cuantas[i + 1][j]
            var d = lejos[i + 1][j]
            if (mejor(cuantas[i][j + 1], lejos[i][j + 1], n, d)) {
                n = cuantas[i][j + 1]
                d = lejos[i][j + 1]
            }
            val separa = separacion(ms[i], fs[j])
            if (separa != null) {
                val conN = cuantas[i + 1][j + 1] + 1
                val conD = lejos[i + 1][j + 1] + separa
                // A igualdad, se emparejan estos dos: el primero con el primero.
                if (!mejor(n, d, conN, conD)) {
                    n = conN
                    d = conD
                }
            }
            cuantas[i][j] = n
            lejos[i][j] = d
        }
        val parejas = mutableListOf<Pair<Movimiento, FilaEfectivo>>()
        var i = 0
        var j = 0
        while (i < ms.size && j < fs.size && cuantas[i][j] > 0) {
            val separa = separacion(ms[i], fs[j])
            when {
                separa != null && cuantas[i][j] == cuantas[i + 1][j + 1] + 1 && lejos[i][j] == lejos[i + 1][j + 1] + separa -> {
                    parejas += ms[i] to fs[j]
                    i++
                    j++
                }
                cuantas[i][j] == cuantas[i + 1][j] && lejos[i][j] == lejos[i + 1][j] -> i++
                else -> j++
            }
        }
        return parejas
    }

    /** Lo que separa el movimiento de la fila, o null si no puede ser el suyo. Antes de la fila cuenta como más lejos. */
    private fun separacion(m: Movimiento, f: FilaEfectivo): Long? {
        val dias = ChronoUnit.DAYS.between(f.fecha, m.fecha)
        return when {
            dias in 0..DIAS_DESPUES -> 2 * dias
            dias in -DIAS_ANTES..-1 -> -2 * dias + 3
            else -> null
        }
    }

    /**
     * [m] con lo que le falta de [fila], o null si no le falta nada. A uno que ya tenía texto solo se le añaden el comercio
     * y la cuenta si es el mismo que dice la fila: el importe y el día no bastan para cambiarle la categoría.
     */
    private fun completado(m: Movimiento, fila: FilaEfectivo): Movimiento? {
        val sinTexto = m.descripcion.isBlank()
        if (!sinTexto && !m.descripcion.contains(fila.descripcion, ignoreCase = true) && !fila.descripcion.contains(m.descripcion, ignoreCase = true)) return null
        val nuevo = m.copy(
            descripcion = if (sinTexto) fila.descripcion else m.descripcion,
            contraparte = m.contraparte?.takeIf { it.isNotBlank() } ?: fila.contraparte ?: m.contraparte,
            cuentaOtraParte = m.cuentaOtraParte ?: fila.cuentaOtraParte,
            mcc = m.mcc ?: fila.mcc,
        )
        return nuevo.takeIf { it != m }
    }
}
