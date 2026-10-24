package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.SegunElBanco
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import java.time.LocalDate

/**
 * Propone planes semanales a partir de salidas de Trade Republic que se repiten: 3 o más del mismo importe en
 * semanas seguidas. Si caen siempre el mismo día de la semana, el plan lleva ese día; si Trade Republic las
 * ejecuta cada semana en un día distinto, el plan es de [Plan.CUALQUIER_DIA]. La persona solo tiene que elegir el ETF.
 */
object DeteccionPlanes {

    const val MINIMO_SEMANAS = 3

    /** Tope de planes propuestos por importe: más sería un error de datos, como movimientos duplicados. */
    const val MAXIMO_PLANES = 5

    /**
     * Salidas candidatas de la cuenta de Trade Republic de la persona:
     * - inversiones a las que no les toca ningún plan y que nadie ha asignado a mano (también las que van a su ETF por
     *   lo que dice su concepto), o
     * - salidas sin descripción ni contraparte de cualquier otra categoría (normalmente otros gastos), porque el
     *   categorizador solo marca como inversión las ejecuciones de un plan que ya existe (ver *Categorías* en docs/PLAN.md).
     * Nunca traspasos, movimientos con la categoría puesta a mano en otra cosa, redondeos ni Saveback.
     *
     * Las inversiones se reparten entre los planes igual que en las compras ([ComprasAutomaticas.repartir]), también
     * las anteriores al punto de partida, que no tienen compra: la ejecución de un plan que ya existe nunca propone
     * otro plan.
     *
     * Cuántos planes se proponen sale de la moda (lo más repetido), no del máximo, para que una semana con salidas
     * duplicadas no proponga planes de más. Los identificadores son deterministas, así que los dos móviles proponen
     * el mismo plan.
     */
    fun proponer(
        persona: Persona,
        cuentas: Iterable<Cuenta>,
        movimientos: Iterable<Movimiento>,
        compras: Iterable<Compra>,
        planes: Iterable<Plan>,
    ): List<Plan> {
        val ids = ComprasAutomaticas.cuentasTradeRepublic(persona, cuentas).map { it.id }.toSet()
        val susPlanes = planes.filter { it.persona == persona }
        val comprasPersona = compras.filter { it.persona == persona }
        val compraDe = comprasPersona.associateBy { it.movimientoId }
        val suyos = movimientos.filter { it.cuentaId in ids }
        val aMano = comprasPersona.filter { it.asignadaPor == AsignacionCompra.MANUAL }.map { it.movimientoId }.toSet()
        val reparto = ComprasAutomaticas.repartir(
            suyos.filter { it.categoria == Categoria.INVERSION && it.importe.esNegativo && it.id !in aMano },
            susPlanes,
        ) { it.id }
        val candidatas = suyos.filter { esCandidata(it, compraDe[it.id], it.id in reparto) }
        // Un plan que ya se llevó salidas no se descuenta otra vez: esas salidas han dejado de ser candidatas.
        val conSalidas = comprasPersona.mapNotNull { it.planId }.toSet() + reparto.values.map { it.id }
        val planesLibres = susPlanes.filter { it.id !in conSalidas }

        return candidatas
            .groupBy { -it.importe }
            .toSortedMap()
            .flatMap { (importe, grupo) ->
                proponerImporte(persona, importe, grupo.map { it.fecha }, planesLibres, susPlanes.filter { it.importe == importe })
            }
    }

    private fun esCandidata(mov: Movimiento, compra: Compra?, conPlan: Boolean): Boolean {
        if (!mov.importe.esNegativo || mov.parId != null || mov.categoria == Categoria.TRASPASO) return false
        return if (mov.categoria == Categoria.INVERSION) {
            // También las que van a su ETF por el concepto: si se repiten, son un plan, y así se le da de alta con ese ETF.
            // Un redondeo o un Saveback no lo son nunca, aunque se repita el importe.
            !conPlan && !SavebackYRedondeos.vaAlEtfElegido(mov) &&
                (compra == null || (compra.planId == null && compra.asignadaPor == AsignacionCompra.PLAN))
        } else {
            mov.descripcion.isBlank() && mov.contraparte.isNullOrBlank() && mov.origenCategoria != OrigenCategoria.MANUAL &&
                // Lo que el banco dice que es otra cosa (un pago con tarjeta…) no es la ejecución de un plan.
                !SegunElBanco.noEsInversion(mov)
        }
    }

    /**
     * Las salidas de un importe. Hacen falta [MINIMO_SEMANAS] semanas ISO seguidas con alguna salida. Son de día
     * fijo si al menos 3 de cada 4 caen en días de la semana con su propia racha semanal y esos días no pasan de
     * los planes de cada semana; si no, el día varía y se proponen planes de cualquier día.
     *
     * [libres] son los planes de la persona que no se han llevado ninguna salida y [delImporte], todos sus planes
     * de este importe.
     */
    private fun proponerImporte(
        persona: Persona,
        importe: Dinero,
        fechas: List<LocalDate>,
        libres: List<Plan>,
        delImporte: List<Plan>,
    ): List<Plan> {
        val porSemana = fechas.groupBy { ComprasAutomaticas.lunesDe(it) }
        val semanas = primeraRacha(porSemana.keys.sorted()) ?: return emptyList()
        val planesPorSemana = moda(semanas.map { porSemana.getValue(it).size })
        val porDia = fechas.groupBy { it.dayOfWeek.value }
        val diasFijos = porDia.filterValues { primeraRacha(it.distinct().sorted()) != null }.keys.sorted()
        val explicadas = fechas.count { it.dayOfWeek.value in diasFijos }
        val fijo = diasFijos.isNotEmpty() && diasFijos.size <= planesPorSemana && explicadas * 4 >= fechas.size * 3
        return if (fijo) {
            diasFijos.flatMap { proponerDiaFijo(persona, importe, it, porDia.getValue(it), libres, delImporte) }.take(MAXIMO_PLANES)
        } else {
            proponerDiaVariable(persona, importe, semanas, porSemana, planesPorSemana, libres, delImporte)
        }
    }

    /**
     * Si cada semana hay varias salidas iguales el mismo día (dos planes del mismo importe y día), se propone un
     * plan por cada una: el plan i-ésimo sale de las fechas con al menos i salidas, hasta la moda de salidas por
     * fecha. Los planes libres con ese importe y ese día (o cualquier día) que estaban activos al empezar la racha
     * cuentan como ya propuestos.
     */
    private fun proponerDiaFijo(
        persona: Persona,
        importe: Dinero,
        diaSemana: Int,
        fechas: List<LocalDate>,
        libres: List<Plan>,
        delImporte: List<Plan>,
    ): List<Plan> {
        val porFecha = fechas.groupingBy { it }.eachCount()
        val racha = primeraRacha(porFecha.keys.sorted()) ?: return emptyList()
        val maximo = moda(racha.map { porFecha.getValue(it) })
        val mismoDia = { plan: Plan -> plan.diaSemana == diaSemana || !plan.diaFijo }
        val propuestas = mutableListOf<Plan>()
        for (i in 1..maximo) {
            val rachaI = primeraRacha(porFecha.filterValues { it >= i }.keys.sorted()) ?: continue
            val inicio = rachaI.first()
            val existentes = libres.count { it.importe == importe && mismoDia(it) && it.activoEn(inicio) }
            if (existentes >= i) continue
            val fin = finAntesDelSiguiente(delImporte.filter(mismoDia), inicio)
            if (fin != null && rachaI.count { !it.isAfter(fin) } < MINIMO_SEMANAS) continue
            propuestas += propuesta(persona, importe, diaSemana, inicio, fin, i)
        }
        return propuestas
    }

    /**
     * Planes sin día fijo: tantos como la moda de salidas por semana de la racha. El i-ésimo empieza en la primera
     * salida de la primera semana de la racha con al menos i salidas. Los planes libres de cualquier día con ese
     * importe que estaban activos en la primera semana de la racha cuentan como ya propuestos.
     */
    private fun proponerDiaVariable(
        persona: Persona,
        importe: Dinero,
        semanas: List<LocalDate>,
        porSemana: Map<LocalDate, List<LocalDate>>,
        planesPorSemana: Int,
        libres: List<Plan>,
        delImporte: List<Plan>,
    ): List<Plan> {
        val primera = semanas.first()
        val existentes = libres.count {
            it.importe == importe && !it.diaFijo && !it.inicio.isAfter(primera.plusDays(6)) && (it.fin == null || !it.fin.isBefore(primera))
        }
        return ((existentes + 1)..planesPorSemana).mapNotNull { i ->
            val semana = semanas.first { porSemana.getValue(it).size >= i }
            val inicio = porSemana.getValue(semana).min()
            val fin = finAntesDelSiguiente(delImporte, inicio)
            if (fin != null && semanas.count { !porSemana.getValue(it).min().isAfter(fin) } < MINIMO_SEMANAS) {
                null
            } else {
                propuesta(persona, importe, Plan.CUALQUIER_DIA, inicio, fin, i)
            }
        }
    }

    /**
     * Fin de un plan propuesto que empieza en [inicio]: la víspera del primero de [planes] que empieza después, o
     * null si no hay ninguno. Así el plan propuesto cubre solo las salidas anteriores al plan que ya existe y no se
     * lleva las suyas (un plan dado de alta con una fecha de inicio posterior a sus primeras ejecuciones).
     */
    private fun finAntesDelSiguiente(planes: List<Plan>, inicio: LocalDate): LocalDate? =
        planes.filter { it.inicio.isAfter(inicio) }.minOfOrNull { it.inicio }?.minusDays(1)

    private fun propuesta(persona: Persona, importe: Dinero, diaSemana: Int, inicio: LocalDate, fin: LocalDate?, i: Int) = Plan(
        id = "detectado-${persona.id}-${importe.centimos}-$diaSemana-$inicio-$i",
        persona = persona,
        isin = null,
        importe = importe,
        diaSemana = diaSemana,
        inicio = inicio,
        fin = fin,
        origen = OrigenPlan.DETECTADO,
    )

    /** El valor más repetido (con empate, el menor), como mucho [MAXIMO_PLANES]. 0 si no hay valores. */
    internal fun moda(valores: List<Int>): Int {
        val frecuencias = valores.groupingBy { it }.eachCount()
        val mayor = frecuencias.values.maxOrNull() ?: return 0
        return frecuencias.filterValues { it == mayor }.keys.min().coerceAtMost(MAXIMO_PLANES)
    }

    /** Primera serie de al menos [MINIMO_SEMANAS] fechas separadas exactamente una semana. */
    private fun primeraRacha(fechas: List<LocalDate>): List<LocalDate>? {
        var racha = mutableListOf<LocalDate>()
        for (fecha in fechas) {
            if (racha.isNotEmpty() && racha.last().plusWeeks(1) != fecha) {
                if (racha.size >= MINIMO_SEMANAS) return racha
                racha = mutableListOf()
            }
            racha += fecha
        }
        return racha.takeIf { it.size >= MINIMO_SEMANAS }
    }
}
