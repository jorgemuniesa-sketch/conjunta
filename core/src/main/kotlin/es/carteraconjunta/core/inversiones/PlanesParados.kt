package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import java.time.LocalDate

/**
 * Los planes que han dejado de ejecutarse (ver *Compras automáticas de ETF*, «Planes parados», en docs/PLAN.md). Un plan
 * sin fin está activo para siempre: si la persona lo pausa en Trade Republic, la app seguía esperando sus salidas, la
 * proyección seguía contándolo y, con dos planes iguales, las salidas del que sigue podían ir al ETF del parado.
 *
 * Un plan está parado si, desde su última ejecución con salida, han pasado [EJECUCIONES_SIN_SALIDA] ejecuciones
 * seguidas sin la suya, todas ya leídas del banco: el último apunte posible de cada una
 * ([ComprasAutomaticas.ultimoApunte]) es anterior al día de la última lectura de su cuenta de Trade Republic. Así una
 * conexión caducada, que deja de traer movimientos, no para ningún plan. Su fin es esa última ejecución con salida.
 *
 * Si el plan ha cambiado basta con menos: con otro plan suyo del mismo ETF y otro importe que empezó después y ya se
 * ejecuta, una ejecución sin salida; con uno del mismo importe a otro ETF, dos ([sustituto], ver [PlanesPorConcepto]).
 *
 * Con dos planes iguales (misma persona, importe y día) y salidas solo para uno, las salidas van al primero por inicio e
 * id, como siempre ([ComprasAutomaticas.repartir]): el que queda parado es el otro, y [Parado.sigue] dice cuál sigue.
 * Funciones puras sobre las tablas que viajan: los dos móviles llegan a lo mismo.
 */
object PlanesParados {

    const val EJECUCIONES_SIN_SALIDA = 3

    /** Las que bastan si ya se ejecuta otro plan del mismo ETF con otro importe, o del mismo importe a otro ETF. */
    const val SIN_SALIDA_CON_OTRO_IMPORTE = 1
    const val SIN_SALIDA_CON_OTRO_ETF = 2

    data class Parado(
        val plan: Plan,
        /** Su última ejecución con salida: el fin que le corresponde. */
        val fin: LocalDate,
        /** Las ejecuciones seguidas sin salida que lo dicen, la primera la de la semana siguiente a [fin]. */
        val sinSalida: List<LocalDate>,
        /** Un plan igual de la misma persona que sigue llevándose las salidas, si lo hay. */
        val sigue: Plan?,
        /** El plan al que ha cambiado: otro importe al mismo ETF, u otro ETF con el mismo importe. */
        val sustituto: Plan? = null,
    )

    /**
     * Los planes sin fin de las dos personas que han dejado de ejecutarse. Las salidas son las de inversión de su cuenta
     * de Trade Republic repartidas entre sus planes como en las compras, sin las asignadas a mano ([EtfDeLosPlanes.ejecuciones]),
     * con los [fondos] de Cartera y la [partida] para saber de qué ETF habla cada concepto.
     */
    fun buscar(
        cuentas: List<Cuenta>,
        movimientos: List<Movimiento>,
        planes: List<Plan>,
        compras: List<Compra>,
        fondos: Collection<Fondo> = emptyList(),
        partida: List<Participaciones> = emptyList(),
    ): List<Parado> =
        Persona.entries.flatMap { persona ->
            val leidoHasta = ComprasAutomaticas.cuentasTradeRepublic(persona, cuentas)
                .mapNotNull { it.ultimaLectura }.maxOrNull()?.let(Fechas::deMadrid) ?: return@flatMap emptyList()
            val suyos = planes.filter { it.persona == persona }
            val fondosSuyos = EtfDeLosPlanes.fondosDe(persona, fondos, partida, compras, planes)
            val ejecuciones = EtfDeLosPlanes.ejecuciones(persona, cuentas, movimientos, suyos, compras, fondos, fondosSuyos)
            val parados = suyos.filter { it.fin == null }.sortedWith(compareBy({ it.inicio }, { it.id })).mapNotNull { plan ->
                val conSalida = ejecuciones[plan.id].orEmpty().mapNotNull { ComprasAutomaticas.fechaEjecucion(plan, it.fecha) }
                val ultima = conSalida.maxOrNull() ?: return@mapNotNull null
                val sinSalida = generateSequence(ultima.plusWeeks(1)) { it.plusWeeks(1) }
                    .takeWhile { ultimoApunte(plan, it).isBefore(leidoHasta) }
                    .take(EJECUCIONES_SIN_SALIDA)
                    .toList()
                val sustituto = sustituto(plan, ultima, suyos, ejecuciones)
                val bastan = when {
                    sustituto == null -> EJECUCIONES_SIN_SALIDA
                    sustituto.isin == plan.isin -> SIN_SALIDA_CON_OTRO_IMPORTE
                    else -> SIN_SALIDA_CON_OTRO_ETF
                }
                if (sinSalida.size < bastan) null else Triple(plan, ultima to sinSalida, sustituto)
            }
            val paradosIds = parados.mapTo(HashSet()) { it.first.id }
            parados.map { (plan, datos, sustituto) ->
                val sigue = suyos.filter {
                    it.id !in paradosIds && it.fin == null && it.importe == plan.importe && it.diaSemana == plan.diaSemana &&
                        !it.inicio.isAfter(datos.first)
                }.minWithOrNull(compareBy({ it.inicio }, { it.id }))
                Parado(plan, datos.first, datos.second, sigue, sustituto)
            }
        }

    /**
     * El plan sin fin al que ha cambiado [plan], que se ejecutó por última vez en la semana de [ultima]: del mismo ETF con
     * otro importe o, si no, del mismo importe a otro ETF, que empezó después de esa semana y ya se ha ejecutado.
     */
    private fun sustituto(plan: Plan, ultima: LocalDate, suyos: List<Plan>, ejecuciones: Map<String, List<Movimiento>>): Plan? {
        if (plan.isin == null) return null
        val siguiente = ComprasAutomaticas.lunesDe(ultima).plusWeeks(1)
        return suyos.filter { otro ->
            otro.fin == null && otro.isin != null && (otro.isin == plan.isin) != (otro.importe == plan.importe) &&
                !otro.inicio.isBefore(siguiente) && !ejecuciones[otro.id].isNullOrEmpty()
        }.minWithOrNull(compareBy({ it.isin != plan.isin }, { it.inicio }, { it.id }))
    }

    /** El último día en que el banco puede apuntar la ejecución del [plan] que toca en [ejecucion]. */
    private fun ultimoApunte(plan: Plan, ejecucion: LocalDate): LocalDate =
        if (plan.diaFijo) ComprasAutomaticas.ultimoApunte(ejecucion) else ComprasAutomaticas.lunesDe(ejecucion).plusDays(6)
}
