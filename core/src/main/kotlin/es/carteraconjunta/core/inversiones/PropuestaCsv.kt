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
 * - Si el CSV empieza en la partida de ese ETF o antes (o no la hay), lo que dice es todo lo que hay: es la nueva partida.
 * - Si empieza después, no trae las compras de antes: lo que había el día anterior a su primera fila más lo que cambian
 *   sus filas es un **cuadre** del día de su última fila, y la partida se queda.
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
            val cambios = CsvTradeRepublic.cambioDeParticipaciones(persona, importacion.todas)
            val partidas = mutableListOf<Participaciones>()
            val nuevosCuadres = mutableListOf<Cuadre>()
            val lineas = importacion.participaciones.sortedBy { it.isin }.map { nueva ->
                val tenencia = Tenencia(persona, nueva.isin, partida, compras, cuadres)
                val antes = tenencia.estado(asOf).participaciones
                val actual = partida.filter { it.persona == persona && it.isin == nueva.isin }.maxByOrNull { it.aFecha }
                when {
                    actual != null && actual.aFecha.isAfter(asOf) -> Linea(nueva.isin, antes, antes, Modo.SE_QUEDA, actual.aFecha)
                    actual != null && primera.isAfter(actual.aFecha) -> {
                        val antesDelCsv = tenencia.estado(primera.minusDays(1)).participaciones
                        val despues = (antesDelCsv + (cambios[nueva.isin] ?: BigDecimal.ZERO)).max(BigDecimal.ZERO)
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
