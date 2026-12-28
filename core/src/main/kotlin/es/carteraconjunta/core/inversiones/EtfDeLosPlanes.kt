package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import java.math.BigDecimal
import java.time.LocalDate

/**
 * El ETF de los planes detectados, cuando se puede saber sin preguntar (ver *Compras automáticas de ETF*, punto 3 bis,
 * en docs/PLAN.md). Un plan detectado aún sin ETF se da de alta solo:
 *
 * 1. **Por el concepto.** Si sus ejecuciones dicen un ETF en el concepto ([ConceptoInversion.etf]) y todas el mismo, y
 *    ese ETF está dado de alta. Si el ETF no está en Cartera, el plan espera a que se dé de alta ([Resultado.esperanAlta]).
 * 2. **El único ETF.** Si la persona solo tiene un ETF ([etfsDe]: con partida, cuadre o compras) y ningún otro plan,
 *    detectado o no, salvo que los cuadres digan que ese ETF no ha crecido con sus ejecuciones.
 * 3. **Por los cuadres.** Si tiene tantos planes como ETF, cada plan con ETF en uno distinto, y de todas las formas de
 *    repartir los planes sin ETF entre los ETF que quedan solo una encaja con lo que dicen la partida y los cuadres, y
 *    en esa cada plan sin ETF tiene un cuadre que lo confirma ([encaja]).
 *
 * Si no, la persona lo elige. Solo depende de las tablas que viajan entre los móviles, así que los dos llegan a lo
 * mismo con los mismos datos.
 */
object EtfDeLosPlanes {

    /** Por qué se da de alta el plan con ese ETF. */
    enum class Por { CONCEPTO, UNICO_ETF, CUADRES }

    data class Decision(val planId: String, val isin: String, val por: Por)

    data class Resultado(
        val decisiones: List<Decision>,
        /** Planes detectados cuyas ejecuciones dicen un ISIN que aún no está en Cartera: el plan irá a él al darlo de alta. */
        val esperanAlta: Map<String, String>,
    )

    /** Margen de un cuadre: el 5 % de las participaciones que vienen de compras deducidas, como en *Cuadrar*. */
    internal val MARGEN = BigDecimal("0.05")
    internal val MINIMO = BigDecimal("0.001")

    /** Tope de planes sin ETF que se reparten a la vez: 5 planes son 120 formas de repartirlos. */
    private const val MAXIMO_REPARTO = 5

    fun decidir(
        cuentas: List<Cuenta>,
        movimientos: List<Movimiento>,
        planes: List<Plan>,
        fondos: Collection<Fondo>,
        partida: List<Participaciones>,
        cuadres: List<Cuadre>,
        compras: List<Compra>,
        precios: HistoricoPrecios,
    ): Resultado {
        val decisiones = mutableListOf<Decision>()
        val esperan = sortedMapOf<String, String>()
        for (persona in Persona.entries) {
            val suyos = planes.filter { it.persona == persona }
            val pendientes = suyos.filter { esPendiente(it) }.sortedWith(compareBy({ it.inicio }, { it.id }))
            if (pendientes.isEmpty()) continue

            // 1. Por el concepto de sus ejecuciones.
            val porConcepto = mutableMapOf<String, String>()
            // Sin los cuadres, como en las compras (ComprasAutomaticas.deducir): las dos llegan al mismo ETF.
            val isinsSuyos = etfsDe(persona, partida, emptyList(), compras, planes)
            val fondosSuyos = fondos.filter { it.isin in isinsSuyos }
            val ejecuciones = ejecuciones(persona, cuentas, movimientos, suyos, compras, fondos, fondosSuyos)
            for (plan in pendientes) {
                val dichos = ejecuciones[plan.id].orEmpty().mapNotNull { ConceptoInversion.etf(it, fondos, fondosSuyos) }.distinctBy { it.isin }
                val etf = dichos.singleOrNull() ?: continue
                if (etf.dadoDeAlta) porConcepto[plan.id] = etf.isin else esperan[plan.id] = etf.isin
            }
            porConcepto.forEach { (id, isin) -> decisiones += Decision(id, isin, Por.CONCEPTO) }

            // 2 y 3. Sin concepto, si los datos no dejan otra.
            val sinDecidir = pendientes.filter { it.id !in porConcepto && it.id !in esperan }
            if (sinDecidir.isEmpty()) continue
            // Los que esperan a un ETF que no está en Cartera ya saben el suyo.
            val esperanAqui = pendientes.mapNotNull { p -> esperan[p.id]?.let { p.id to it } }
            val conEtf = suyos.filter { it.isin != null }.map { it.id to it.isin!! } + porConcepto.toList() + esperanAqui
            val etfs = etfsDe(persona, partida, cuadres, compras, planes) + conEtf.map { it.second }
            val pendientesIds = pendientes.mapTo(HashSet()) { it.id }
            decisiones += sinConcepto(persona, sinDecidir, conEtf, etfs, partida, cuadres, compras, precios, pendientesIds)
        }
        return Resultado(decisiones, esperan)
    }

    private fun sinConcepto(
        persona: Persona,
        sinDecidir: List<Plan>,
        conEtf: List<Pair<String, String>>,
        etfs: Set<String>,
        partida: List<Participaciones>,
        cuadres: List<Cuadre>,
        compras: List<Compra>,
        precios: HistoricoPrecios,
        pendientesIds: Set<String>,
    ): List<Decision> {
        val evaluar = { reparto: Map<String, String> ->
            encaja(persona, reparto, etfs, partida, cuadres, compras, precios, pendientesIds)
        }
        // Un único ETF y un único plan, el sin ETF (ningún otro tiene ETF ni lo espera): es suyo salvo que los cuadres
        // digan otra cosa.
        if (conEtf.isEmpty() && sinDecidir.size == 1 && etfs.size == 1) {
            val reparto = mapOf(sinDecidir.single().id to etfs.single())
            return if (evaluar(reparto).encaja) listOf(Decision(sinDecidir.single().id, etfs.single(), Por.UNICO_ETF)) else emptyList()
        }
        // Tantos planes como ETF, cada plan con ETF en uno distinto: los demás se reparten los ETF que quedan.
        val usados = conEtf.map { it.second }
        if (usados.size != usados.toSet().size || !etfs.containsAll(usados)) return emptyList()
        val libres = (etfs - usados.toSet()).sorted()
        if (libres.size != sinDecidir.size || libres.size > MAXIMO_REPARTO) return emptyList()
        val ids = sinDecidir.map { it.id }
        val validos = permutaciones(libres).map { orden -> ids.zip(orden).toMap() }
            .map { it to evaluar(it) }
            .filter { it.second.encaja }
        // Dos planes iguales (mismo importe y día) se llevan cada semana una salida igual cada uno: los repartos que solo
        // los intercambian dicen lo mismo y encajan igual. Cuentan como uno, y de ellos vale el primero (los ETF por orden
        // de ISIN, en el orden de los planes por inicio e id): así los dos móviles eligen el mismo.
        val porPlan = sinDecidir.associateBy { it.id }
        val distintos = validos.groupBy { (reparto, _) -> forma(reparto, porPlan) }
        val (reparto, evaluacion) = distintos.values.singleOrNull()?.first() ?: return emptyList()
        if (!evaluacion.confirmados.containsAll(ids)) return emptyList()
        return ids.map { Decision(it, reparto.getValue(it), Por.CUADRES) }
    }

    /**
     * Lo que dice un reparto sin mirar cuál de dos planes iguales (mismo importe y día de la semana) lleva cada ETF: para
     * cada grupo de planes iguales, sus ETF, ordenados.
     */
    private fun forma(reparto: Map<String, String>, planes: Map<String, Plan>): Map<Pair<Long, Int>, List<String>> =
        reparto.entries.groupBy({ planes.getValue(it.key).let { p -> p.importe.centimos to p.diaSemana } }, { it.value })
            .mapValues { (_, etfs) -> etfs.sorted() }

    /** Un plan detectado que aún espera su ETF. */
    fun esPendiente(plan: Plan): Boolean = plan.origen == OrigenPlan.DETECTADO && plan.isin == null

    /**
     * Las salidas que le tocan a cada plan de la persona, por su id: el mismo reparto que en las compras
     * ([ComprasAutomaticas.deducir]), sin las que alguien asignó a mano. Con [fondos] y los [suyos] de la persona, cada
     * salida que dice su ETF va al plan de ese ETF.
     */
    fun ejecuciones(
        persona: Persona,
        cuentas: List<Cuenta>,
        movimientos: List<Movimiento>,
        planes: List<Plan>,
        compras: List<Compra>,
        fondos: Collection<Fondo> = emptyList(),
        suyos: Collection<Fondo> = fondos,
    ): Map<String, List<Movimiento>> {
        val aMano = asignadasAMano(persona, compras)
        val salidas = ComprasAutomaticas.salidasDeInversion(persona, cuentas, movimientos).filter { it.id !in aMano }
        val porId = salidas.associateBy { it.id }
        val etfDicho = { m: Movimiento -> ConceptoInversion.etf(m, fondos, suyos)?.isin }
        return ComprasAutomaticas.repartir(salidas, planes.filter { it.persona == persona }, etfDicho) { it.id }
            .entries.groupBy({ it.value.id }, { porId.getValue(it.key) })
    }

    /** Los movimientos cuyo ETF eligió alguien a mano. */
    internal fun asignadasAMano(persona: Persona, compras: List<Compra>): Set<String> =
        compras.filter { it.persona == persona && it.asignadaPor == AsignacionCompra.MANUAL }.mapTo(HashSet()) { it.movimientoId }

    /** Los ETF de [fondos] que se sabe que tiene la persona, para reconocer el nombre que les pone Trade Republic. */
    fun fondosDe(persona: Persona, fondos: Collection<Fondo>, partida: List<Participaciones>, compras: List<Compra>, planes: List<Plan>): List<Fondo> =
        etfsDe(persona, partida, emptyList(), compras, planes).let { suyos -> fondos.filter { it.isin in suyos } }

    /**
     * Los ETF que se sabe que tiene la persona: los de su partida, sus cuadres, sus compras con ETF y sus planes con ETF.
     */
    fun etfsDe(persona: Persona, partida: List<Participaciones>, cuadres: List<Cuadre>, compras: List<Compra>, planes: List<Plan>): Set<String> =
        sortedSetOf<String>().apply {
            partida.filter { it.persona == persona }.forEach { add(it.isin) }
            cuadres.filter { it.persona == persona }.forEach { add(it.isin) }
            compras.filter { it.persona == persona }.forEach { c -> c.isin?.let(::add) }
            planes.filter { it.persona == persona }.forEach { p -> p.isin?.let(::add) }
        }

    /** Cómo encaja un reparto con los cuadres: si no contradice ninguno y qué planes confirma alguno. */
    internal data class Evaluacion(val encaja: Boolean, val confirmados: Set<String>)

    /**
     * Si el [reparto] (plan sin ETF → ETF) encaja con los cuadres de la persona. Para cada cuadre con un dato real anterior
     * en su ETF ([Ventana]), lo que creció de verdad, menos las participaciones de las compras con ETF de entre medias,
     * tiene que ser lo que compraron en ese ETF los planes que el reparto le da (sus ejecuciones al cierre de Xetra de su
     * día), con el margen de [MARGEN]. Un cuadre no dice nada si entre medias hay una compra sin precio, una compra sin
     * ETF que no es de un plan sin ETF o una ejecución sin cierre. Un plan queda confirmado si un cuadre de su ETF que
     * encaja incluye ejecuciones suyas y no se explica por el margen.
     */
    internal fun encaja(
        persona: Persona,
        reparto: Map<String, String>,
        etfs: Set<String>,
        partida: List<Participaciones>,
        cuadres: List<Cuadre>,
        compras: List<Compra>,
        precios: HistoricoPrecios,
        pendientesIds: Set<String>,
    ): Evaluacion {
        val suyas = compras.filter { it.persona == persona }
        val confirmados = mutableSetOf<String>()
        for (isin in etfs) {
            val planesAqui = reparto.filterValues { it == isin }.keys
            for (v in Ventana.de(persona, isin, partida, cuadres)) {
                val dentro = suyas.filter { v.incluye(it.fecha) }
                val conocidas = dentro.filter { it.isin == isin }
                if (conocidas.any { it.participaciones == null }) continue
                if (dentro.any { it.isin == null && it.planId !in pendientesIds }) continue
                val dePlanes = dentro.filter { it.isin == null && it.planId in planesAqui }
                var compradas = BigDecimal.ZERO
                var sinCierre = false
                for (c in dePlanes) {
                    val cierre = precios.cierreEnOAntes(isin, c.fecha)?.precio?.takeIf { it.signum() > 0 }
                    if (cierre == null) {
                        sinCierre = true
                        break
                    }
                    compradas += ComprasAutomaticas.participaciones(c.importe.aEuros(), cierre)
                }
                if (sinCierre) continue
                val conocido = conocidas.fold(BigDecimal.ZERO) { s, c -> s + c.participaciones!! }
                val hueco = v.crecimiento - conocido
                val margen = margen(conocido.abs() + compradas)
                if ((hueco - compradas).abs() > margen) return Evaluacion(false, emptySet())
                if (compradas > margen) confirmados += dePlanes.mapNotNull { it.planId }
            }
        }
        return Evaluacion(true, confirmados)
    }

    internal fun margen(participaciones: BigDecimal): BigDecimal = (participaciones * MARGEN).max(MINIMO)

    private fun <T> permutaciones(lista: List<T>): List<List<T>> =
        if (lista.size <= 1) {
            listOf(lista)
        } else {
            lista.indices.flatMap { i ->
                val resto = lista.filterIndexed { j, _ -> j != i }
                permutaciones(resto).map { listOf(lista[i]) + it }
            }
        }
}

/**
 * Lo que se sabe de una persona en un ETF entre dos datos reales: de la partida (o de un cuadre) al cuadre siguiente.
 * Los cuadres anteriores a la partida no cuentan, como en [Tenencia].
 */
internal data class Ventana(val desde: LocalDate, val hasta: LocalDate, val base: BigDecimal, val real: BigDecimal) {

    /** Lo que crecieron de verdad las participaciones entre los dos datos. */
    val crecimiento: BigDecimal get() = real - base

    /** Si una compra de ese día va entre los dos datos: después del primero y hasta el segundo, incluido. */
    fun incluye(fecha: LocalDate) = fecha.isAfter(desde) && !fecha.isAfter(hasta)

    companion object {
        fun de(persona: Persona, isin: String, partida: List<Participaciones>, cuadres: List<Cuadre>): List<Ventana> {
            val suPartida = partida.filter { it.persona == persona && it.isin == isin }
            val fechaPartida = suPartida.maxOfOrNull { it.aFecha }
            var anterior: Pair<LocalDate, BigDecimal>? = fechaPartida?.let { f -> f to suPartida.fold(BigDecimal.ZERO) { s, p -> s + p.participaciones } }
            val ventanas = mutableListOf<Ventana>()
            cuadres.filter { it.persona == persona && it.isin == isin }
                .filter { fechaPartida == null || !it.fecha.isBefore(fechaPartida) }
                .sortedBy { it.fecha }
                .forEach { c ->
                    val previo = anterior
                    if (previo != null && c.fecha.isAfter(previo.first)) ventanas += Ventana(previo.first, c.fecha, previo.second, c.participaciones)
                    anterior = c.fecha to c.participaciones
                }
            return ventanas
        }
    }
}
