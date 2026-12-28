package es.carteraconjunta.core.cartera

import es.carteraconjunta.core.modelo.Plan
import java.time.LocalDate

/**
 * Lo que cambia al importar los planes de un archivo ([DatosDePartida], líneas `PLAN`). El archivo dice **todos** los
 * planes de una persona desde un día, así que los que tenía y no están en él terminan la víspera del primero:
 *
 * - Un plan suyo igual a uno del archivo (mismo ETF, importe y día) sigue como está y el del archivo no se repite. Así,
 *   volver a importar el mismo archivo no cambia nada.
 * - Los demás que seguían ese día terminan la víspera, y los que iban a empezar ese día o después se borran.
 * - Las personas de las que el archivo no dice planes no cambian.
 */
object PlanesDelArchivo {

    data class Cambios(val nuevos: List<Plan>, val terminados: List<Plan>, val borrados: List<Plan>) {
        val nada: Boolean get() = nuevos.isEmpty() && terminados.isEmpty() && borrados.isEmpty()
    }

    fun cambios(actuales: Collection<Plan>, delArchivo: Collection<Plan>): Cambios {
        val nuevos = ArrayList<Plan>()
        val terminados = ArrayList<Plan>()
        val borrados = ArrayList<Plan>()
        for ((persona, planes) in delArchivo.groupBy { it.persona }) {
            val desde = planes.minOf { it.inicio }
            val vigentes = actuales.filter { it.persona == persona && (it.fin == null || !it.fin.isBefore(desde)) }
                .sortedWith(compareBy({ it.inicio }, { it.id })).toMutableList()
            for (plan in planes) {
                // Sin fin: uno igual que ya tiene fin no es el que sigue.
                val igual = vigentes.firstOrNull {
                    it.fin == null && it.isin == plan.isin && it.importe == plan.importe && it.diaSemana == plan.diaSemana && !it.inicio.isAfter(plan.inicio)
                }
                if (igual != null) vigentes.remove(igual) else nuevos += plan
            }
            val idsNuevos = nuevos.mapTo(HashSet()) { it.id }
            for (viejo in vigentes) {
                when {
                    viejo.id in idsNuevos -> Unit
                    viejo.inicio.isBefore(desde) -> terminados += viejo.copy(fin = desde.minusDays(1))
                    else -> borrados += viejo
                }
            }
        }
        return Cambios(nuevos, terminados, borrados)
    }

    /** El primer día de los planes del archivo, para decir desde cuándo cambian. */
    fun desde(planes: Collection<Plan>): LocalDate? = planes.minOfOrNull { it.inicio }
}
