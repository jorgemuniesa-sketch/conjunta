package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import java.time.LocalDate

/**
 * Los planes nuevos que dicen los propios movimientos (ver *Compras automáticas de ETF*, «Planes que cambian», en
 * docs/PLAN.md). Cuando la notificación de Trade Republic ya ha puesto en una salida que es la ejecución de un plan y de
 * qué ETF, no hace falta esperar a las tres semanas de [DeteccionPlanes] ni preguntar nada: el plan se da de alta con su
 * ETF, sin día fijo.
 *
 * - **Al cambiar un plan**, con la primera ejecución: la persona ya tenía un plan sin fin de ese ETF con otro importe, o
 *   de ese importe a otro ETF, que se venía ejecutando y esa semana no se ha ejecutado.
 * - **Al no tener día fijo**, con la primera ejecución fuera de su día: la app lo tenía apuntado de un día de la semana y Trade
 *   Republic lo ejecuta otro. Sigue el nuevo, sin día fijo, y el de antes termina la víspera ([Nuevo.enLugarDe]).
 * - **Un plan nuevo**, con la segunda semana seguida: Trade Republic también tiene planes de cada mes, y la app solo sabe
 *   de los semanales. Mientras, cada compra ya va a su ETF por su concepto.
 *
 * El plan que cambió de importe o de ETF lo termina [PlanesParados]. Función pura con identificadores que salen de los datos: los dos
 * móviles dan de alta el mismo plan.
 */
object PlanesPorConcepto {

    /** Semanas seguidas con la ejecución de un plan que no sustituye a ninguno. */
    const val SEMANAS_DE_UN_PLAN_NUEVO = 2

    /** Prefijo de los identificadores de estos planes. */
    const val PREFIJO = "concepto-"

    /** Un plan que hay que dar de alta y, si es el mismo sin día fijo, el que tiene que terminar la víspera de su inicio. */
    data class Nuevo(val plan: Plan, val enLugarDe: Plan? = null)

    fun proponer(
        persona: Persona,
        cuentas: List<Cuenta>,
        movimientos: List<Movimiento>,
        planes: List<Plan>,
        compras: List<Compra>,
        fondos: Collection<Fondo>,
        suyos: Collection<Fondo>,
    ): List<Nuevo> {
        val susPlanes = planes.filter { it.persona == persona }
        val dadosDeAlta = fondos.mapTo(HashSet()) { it.isin }
        val aMano = EtfDeLosPlanes.asignadasAMano(persona, compras)
        val salidas = ComprasAutomaticas.salidasDeInversion(persona, cuentas, movimientos)
            .filter { it.id !in aMano && ConceptoInversion.diceSerDeUnPlan(it) && !SavebackYRedondeos.vaAlEtfElegido(it) }
        if (salidas.isEmpty()) return emptyList()
        val etfDe = salidas.associate { it.id to ConceptoInversion.etf(it, fondos, suyos)?.isin }
        val ejecuciones = EtfDeLosPlanes.ejecuciones(persona, cuentas, movimientos, susPlanes, compras, fondos, suyos)
        val planDe = ejecuciones.flatMap { (id, movs) -> movs.map { it.id to id } }.toMap()
        val porId = susPlanes.associateBy { it.id }

        return salidas.mapNotNull { m -> etfDe[m.id]?.takeIf { it in dadosDeAlta }?.let { isin -> m to isin } }
            // Las que ya son de un plan de ese ETF, o de uno detectado que aún espera el suyo, no dicen nada nuevo.
            .filter { (m, isin) -> planDe[m.id]?.let(porId::getValue).let { p -> p == null || (p.isin != null && p.isin != isin) } }
            .groupBy({ (m, isin) -> isin to -m.importe }, { it.first.fecha })
            .toSortedMap(compareBy({ it.first }, { it.second }))
            .mapNotNull { (cual, fechas) -> nuevo(persona, cual.first, cual.second, fechas.distinct().sorted(), susPlanes, ejecuciones) }
    }

    private fun nuevo(
        persona: Persona,
        isin: String,
        importe: Dinero,
        fechas: List<LocalDate>,
        planes: List<Plan>,
        ejecuciones: Map<String, List<Movimiento>>,
    ): Nuevo? {
        val semanas = fechas.map(ComprasAutomaticas::lunesDe).toSet()
        val inicio = fechas.firstOrNull { fecha ->
            val semana = ComprasAutomaticas.lunesDe(fecha)
            (0L until SEMANAS_DE_UN_PLAN_NUEVO).all { semana.plusWeeks(it) in semanas } ||
                planes.any { sustituye(it, isin, importe, fecha, ejecuciones[it.id].orEmpty()) }
        } ?: return null
        val deDiaFijo = planes.firstOrNull { esElMismo(it, isin, importe) && sustituye(it, isin, importe, inicio, ejecuciones[it.id].orEmpty()) }
        // Sin pisar uno igual que empieza después: el que se da de alta termina la víspera.
        val fin = planes.filter { it.isin == isin && it.importe == importe && it.inicio.isAfter(inicio) }.minOfOrNull { it.inicio }?.minusDays(1)
        val plan = Plan(
            id = "$PREFIJO${persona.id}-$isin-${importe.centimos}-$inicio",
            persona = persona,
            isin = isin,
            importe = importe,
            diaSemana = Plan.CUALQUIER_DIA,
            inicio = inicio,
            fin = fin,
            origen = OrigenPlan.DETECTADO,
        )
        return Nuevo(plan, deDiaFijo)
    }

    /**
     * Si una ejecución de [importe] al ETF [isin] el día [fecha] dice que el plan [viejo] ha cambiado: es del mismo ETF con
     * otro importe o del mismo importe con otro ETF, sigue sin fin, se ejecutó en las semanas de antes y no en esa. O es
     * ese mismo plan apuntado con un día fijo que no es el de verdad, y esa semana no se ha ejecutado en el suyo.
     */
    private fun sustituye(viejo: Plan, isin: String, importe: Dinero, fecha: LocalDate, suyas: List<Movimiento>): Boolean {
        if (viejo.fin != null || viejo.isin == null || !viejo.activoEn(fecha)) return false
        val semana = ComprasAutomaticas.lunesDe(fecha)
        val cuando = suyas.map { it.fecha }
        if (esElMismo(viejo, isin, importe)) return viejo.diaFijo && cuando.none { !it.isBefore(semana) && it.isBefore(semana.plusWeeks(1)) }
        if (viejo.isin != isin && viejo.importe != importe) return false
        return cuando.any { it.isBefore(semana) && !it.isBefore(semana.minusWeeks(SEMANAS_DE_ANTES)) } && cuando.none { !it.isBefore(semana) }
    }

    private fun esElMismo(plan: Plan, isin: String, importe: Dinero) = plan.isin == isin && plan.importe == importe

    /** Hasta cuántas semanas antes se mira si el plan de antes se ejecutaba. */
    private const val SEMANAS_DE_ANTES = 3L
}
