package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Participaciones
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Lo que haría importar un CSV de Trade Republic con las participaciones de una persona, antes de guardarlo (ver *CSV de
 * Trade Republic* en docs/PLAN.md): se enseña «antes → después» por ETF y solo se guarda si la persona lo confirma.
 *
 * - Si el CSV trae toda la historia de ese ETF, lo que dice es todo lo que hay: es la nueva partida. Eso es si empieza en
 *   la partida o antes (o no la hay) y suma al menos lo que ya se conocía ([CASI_TODO_POR_CIENTO]).
 * - Si no, le faltan compras de antes: se pidió desde una fecha cualquiera. Lo que se conocía el día anterior a su primera
 *   fila (o el de la partida o el último cuadre, si caen dentro) más lo que cambian sus filas desde entonces es un **cuadre** del día de su
 *   última fila, y la partida se queda. Nunca se borra lo que el CSV no puede saber.
 * - Si la partida es posterior a la última fila del CSV, es un dato más reciente y se queda como está.
 * - Un ETF que el CSV no menciona no se toca: nunca se borra.
 */
data class PropuestaCsv(
    val persona: Persona,
    val importacion: ImportacionCsv,
    /** Las participaciones de partida que se guardan. */
    val partidas: List<Participaciones>,
    /** Los cuadres que se guardan. */
    val cuadres: List<Cuadre>,
    /** Lo que cambia en cada ETF que menciona el CSV, por ISIN. */
    val lineas: List<Linea>,
) {
    enum class Modo { PARTIDA, CUADRE, SE_QUEDA }

    data class Linea(
        val isin: String,
        /** Lo que calcula la app ese día, el de la última fila del CSV. */
        val antes: BigDecimal,
        val despues: BigDecimal,
        val modo: Modo,
        val fecha: LocalDate,
    ) {
        val cambia: Boolean get() = modo != Modo.SE_QUEDA && antes.compareTo(despues) != 0
    }

    /** Si guardar cambia algo de las participaciones. */
    val cambia: Boolean get() = partidas.isNotEmpty() || cuadres.isNotEmpty()

    companion object {

        /** Decimales de un cuadre, como los que se escriben a mano. */
        private const val DECIMALES = 6

        /**
         * Qué parte de lo que calculaba la app tiene que sumar el CSV para darlo por completo. No se pide todo: las compras
         * deducidas se estiman con el cierre del día y se desvían un poco.
         */
        private val CASI_TODO_POR_CIENTO = BigDecimal("98")
        private val CIEN = BigDecimal("100")

        fun de(
            persona: Persona,
            importacion: ImportacionCsv,
            partida: List<Participaciones>,
            compras: List<Compra>,
            cuadres: List<Cuadre>,
        ): PropuestaCsv {
            val asOf = importacion.asOf
            // Sin filas nuevas, o sin compras ni ventas de ETF, las participaciones se quedan como estaban.
            if (importacion.nuevas.isEmpty() || importacion.participaciones.isEmpty() || asOf == null) {
                return PropuestaCsv(persona, importacion, emptyList(), emptyList(), emptyList())
            }
            val primera = importacion.todas.filter { it.persona == persona }.minOfOrNull { it.fecha } ?: asOf
            val partidas = mutableListOf<Participaciones>()
            val nuevosCuadres = mutableListOf<Cuadre>()
            val lineas = importacion.participaciones.sortedBy { it.isin }.map { nueva ->
                val tenencia = Tenencia(persona, nueva.isin, partida, compras, cuadres)
                val antes = tenencia.estado(asOf).participaciones
                val actual = partida.filter { it.persona == persona && it.isin == nueva.isin }.maxByOrNull { it.aFecha }
                val completo = (actual == null || !primera.isAfter(actual.aFecha)) &&
                    nueva.participaciones * CIEN >= antes * CASI_TODO_POR_CIENTO
                when {
                    actual != null && actual.aFecha.isAfter(asOf) -> Linea(nueva.isin, antes, antes, Modo.SE_QUEDA, actual.aFecha)
                    !completo -> {
                        // Desde lo último que se sabe seguro: la víspera del CSV o, si es posterior, la partida o un cuadre.
                        val seguras = listOfNotNull(actual?.aFecha) + cuadres.filter { it.persona == persona && it.isin == nueva.isin }.map { it.fecha }
                        val base = seguras.filter { !it.isAfter(asOf) }.plus(primera.minusDays(1)).max()
                        val cambio = CsvTradeRepublic.cambioDeParticipaciones(persona, importacion.todas.filter { it.isin == nueva.isin && it.fecha.isAfter(base) })
                        val despues = (tenencia.estado(base).participaciones + (cambio[nueva.isin] ?: BigDecimal.ZERO)).max(BigDecimal.ZERO)
                            .setScale(DECIMALES, RoundingMode.HALF_UP).stripTrailingZeros()
                        nuevosCuadres += Cuadre(persona, nueva.isin, asOf, despues, null)
                        Linea(nueva.isin, antes, despues, Modo.CUADRE, asOf)
                    }
                    else -> {
                        partidas += nueva
                        Linea(nueva.isin, antes, nueva.participaciones, Modo.PARTIDA, asOf)
                    }
                }
            }
            return PropuestaCsv(persona, importacion, partidas, nuevosCuadres, lineas)
        }
    }
}
