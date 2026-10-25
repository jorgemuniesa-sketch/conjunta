package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Compra
import java.time.LocalDate

/**
 * Los días de «Aportado y valor» (pestaña Cartera), con la misma base que «Cómo va la bolsa» ([Mercado]): lo que valía la
 * cartera al empezar (o el primer día con datos) y lo aportado después. Así lo que ha cambiado el valor menos lo aportado
 * es lo que ha hecho la bolsa, y las dos tarjetas dicen lo mismo.
 *
 * Los días de antes de tener cartera (fotos con valor cero: aún no había participaciones ni compras) no son datos: no
 * entran, para que el gráfico no empiece en cero y tome como subida el valor entero de la cartera.
 */
object EvolucionCartera {

    /**
     * Un día del gráfico.
     *
     * @property aportadoDelDia lo que se compró ese día (o desde el punto anterior, si faltan fotos), que se marca en la
     *   línea ([Aportaciones.porPunto]).
     * @property aportado lo aportado desde el primer día hasta este, de vuestro bolsillo: las compras menos lo que ha
     *   vuelto con las ventas, como lo cuenta «Cómo va la bolsa» ([MercadoDePeriodo.aportadoVuestro]). En el primer día,
     *   cero: lo de ese día ya va en su valor. Lo de un tramo es la resta de sus dos extremos.
     */
    data class Punto(val fecha: LocalDate, val valor: Dinero, val aportadoDelDia: Dinero, val aportado: Dinero)

    /** [dias] sin los primeros con [valor] cero, los de antes de tener cartera. */
    fun <T> desdeElPrimerDato(dias: List<T>, valor: (T) -> Dinero): List<T> = dias.dropWhile { valor(it).centimos == 0L }

    /**
     * Los puntos de [dias] (fecha y valor de la cartera, de más antiguo a más reciente, sin repetir) desde el primero con
     * cartera, con lo aportado según [compras] (las de las personas de la vista).
     */
    fun puntos(dias: List<Pair<LocalDate, Dinero>>, compras: Iterable<Compra>): List<Punto> {
        val conDatos = desdeElPrimerDato(dias) { it.second }
        if (conDatos.isEmpty()) return emptyList()
        val fechas = conDatos.map { it.first }
        val delDia = Aportaciones.porPunto(fechas, compras)
        val primero = fechas.first()
        // Lo que ha entrado (o vuelto) entre el primer día y cada uno: las compras de después del primero.
        val despues = compras.filter { it.fecha.isAfter(primero) }.sortedBy { it.fecha }
        var j = 0
        var acumulado = 0L
        return conDatos.mapIndexed { i, (fecha, valor) ->
            while (j < despues.size && !despues[j].fecha.isAfter(fecha)) {
                acumulado = Math.addExact(acumulado, despues[j].importe.centimos)
                j++
            }
            Punto(fecha, valor, delDia[i], Dinero(acumulado))
        }
    }
}
