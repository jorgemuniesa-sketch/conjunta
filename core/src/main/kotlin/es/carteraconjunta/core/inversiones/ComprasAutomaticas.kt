package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.precios.CalendarioXetra
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Compras de ETF deducidas de las salidas de inversión de Trade Republic
 * (ver *Compras automáticas de ETF* en docs/PLAN.md). Sin efectos secundarios: con las mismas
 * entradas devuelve siempre las mismas compras, así que repetir la tarea no duplica nada y una
 * compra sin precio se recalcula sola cuando llega el cierre.
 */
object ComprasAutomaticas {

    /** Participaciones con 6 decimales, redondeando las mitades hacia arriba (HALF_UP), como [es.carteraconjunta.core.Dinero]. */
    const val DECIMALES_PARTICIPACIONES = 6
    val REDONDEO_PARTICIPACIONES: RoundingMode = RoundingMode.HALF_UP

    /**
     * Días anteriores a la fecha del movimiento en los que puede caer la ejecución del plan (festivos, contabilización).
     * Con festivos de Xetra de por medio la ventana se alarga ([ultimoApunte]).
     */
    const val DIAS_DESPLAZAMIENTO = 3L

    /**
     * Lo que cobra Trade Republic por una compra suelta (la «Fremdkostenpauschale»): sale de la cuenta con la compra,
     * pero no compra participaciones. Las ejecuciones de los planes no llevan comisión.
     */
    val COMISION_COMPRA_SUELTA: Dinero = Dinero(100)

    /** Cuentas de efectivo de Trade Republic de la persona. */
    fun cuentasTradeRepublic(persona: Persona, cuentas: Iterable<Cuenta>): List<Cuenta> =
        cuentas.filter { it.esTradeRepublic && it.titular == Titular.de(persona) }

    /**
     * Desde cuándo cuentan las compras de la persona en el ETF [isin] (`as_of`): la fecha de su partida en ese ETF.
     * Si no tiene partida en él, o la compra aún no tiene ETF, la más antigua de sus partidas, que es el día en que
     * apuntó todo lo que tenía: así dar de alta más tarde la partida de un ETF nuevo no se lleva por delante las
     * compras de los demás. null si la persona no tiene ninguna partida: se parte de cero y cuentan todas.
     */
    fun puntoDePartida(persona: Persona, isin: String?, partida: Iterable<Participaciones>): LocalDate? {
        val suyas = partida.filter { it.persona == persona }
        return suyas.filter { it.isin == isin }.maxOfOrNull { it.aFecha } ?: suyas.minOfOrNull { it.aFecha }
    }

    /** Salidas de inversión de la cuenta de Trade Republic de la persona, por fecha e id. */
    fun salidasDeInversion(persona: Persona, cuentas: Iterable<Cuenta>, movimientos: Iterable<Movimiento>): List<Movimiento> {
        val ids = cuentasTradeRepublic(persona, cuentas).map { it.id }.toSet()
        return movimientos
            .filter { it.cuentaId in ids && it.categoria == Categoria.INVERSION && it.importe.esNegativo }
            .sortedWith(compareBy({ it.fecha }, { it.id }))
    }

    /**
     * Compras de la persona: sus salidas de inversión posteriores al punto de partida del ETF que les toca
     * ([puntoDePartida]). El reparto entre planes se hace con todas las salidas, también las anteriores, igual que en
     * las categorías: así la ejecución de una semana no cambia de plan según dónde caiga el punto de partida.
     *
     * El ETF de cada compra: el que se eligió a mano; si no, el que dice su concepto ([ConceptoInversion]:
     * un ISIN válido, o el ticker o el nombre de uno de [fondos]); si no, el del plan que le toca; si no, sin asignar.
     * Si el concepto dice las participaciones o el precio y cuadran con lo que salió de la cuenta, se usan esos, que son
     * los de verdad, en vez del cierre de Xetra.
     *
     * @param existentes compras guardadas: las asignadas a mano (`MANUAL`) ganan a los planes y al concepto.
     * @param fondos los ETF dados de alta, para reconocer su ticker o su nombre en el concepto.
     */
    fun deducir(
        persona: Persona,
        cuentas: Iterable<Cuenta>,
        movimientos: Iterable<Movimiento>,
        partida: Iterable<Participaciones>,
        planes: Iterable<Plan>,
        precios: HistoricoPrecios,
        existentes: Iterable<Compra> = emptyList(),
        fondos: Collection<Fondo> = emptyList(),
    ): List<Compra> {
        val manuales = existentes
            .filter { it.persona == persona && it.asignadaPor == AsignacionCompra.MANUAL }
            .associateBy { it.movimientoId }
        val salidas = salidasDeInversion(persona, cuentas, movimientos)
        val suyos = planes.filter { it.persona == persona }
        val reparto = repartir(salidas.filter { it.id !in manuales }, suyos) { it.id }
        // Qué salidas son la ejecución de un plan, contando también las asignadas a mano: esas no llevan comisión.
        val ejecuciones = if (manuales.isEmpty()) reparto else repartir(salidas, suyos) { it.id }
        val desde = HashMap<String?, LocalDate?>()
        // Los ETF de la persona, para reconocer el nombre que pone Trade Republic dentro del de uno suyo.
        val isinsSuyos = EtfDeLosPlanes.etfsDe(persona, partida.toList(), emptyList(), existentes.toList(), suyos)
        val fondosSuyos = fondos.filter { it.isin in isinsSuyos }

        val compras = salidas.mapNotNull { mov ->
            val manual = manuales[mov.id]
            val plan = reparto[mov.id]
            val leido = ConceptoInversion.leer(mov)
            val delConcepto = if (leido.isins.isEmpty() && mov.descripcion.isBlank() && mov.contraparte.isNullOrBlank()) {
                null
            } else {
                ConceptoInversion.etf(leido, mov, fondos, fondosSuyos)
            }
            val isin = when {
                manual != null -> manual.isin
                delConcepto != null -> delConcepto.isin
                else -> plan?.isin
            }
            val dia = diaDeCompra(ejecuciones[mov.id], mov.fecha)
            val asOf = desde.getOrPut(isin) { puntoDePartida(persona, isin, partida) }
            // La ejecución de un plan no lleva comisión, tampoco la de uno que la app no conoce y que dice su concepto.
            val comision = if (mov.id in ejecuciones || leido.tipo == ConceptoInversion.Tipo.PLAN) Dinero.CERO else COMISION_COMPRA_SUELTA
            // Las cifras del concepto son las de su ETF: no valen si se eligió a mano otro.
            val cifras = leido.takeIf { delConcepto != null && isin == delConcepto.isin }
            when {
                // Lo ejecutado hasta el día de la partida ya va en ella, aunque el banco lo apunte después.
                asOf != null && !dia.isAfter(asOf) -> null
                manual != null -> compra(mov, dia, persona, isin, null, AsignacionCompra.MANUAL, precios, comision, cifras)
                else -> compra(mov, dia, persona, isin, plan?.id, AsignacionCompra.PLAN, precios, comision, cifras)
            }
        }
        val ventas = ventasDeValores(persona, cuentas, movimientos, fondos, fondosSuyos, precios).filter { v ->
            val asOf = desde.getOrPut(v.isin) { puntoDePartida(persona, v.isin, partida) }
            asOf == null || v.fecha.isAfter(asOf)
        }
        return compras + ventas
    }

    /**
     * Las ventas que dice el concepto de una entrada de la cuenta de Trade Republic de la persona («Venta de valores ·
     * IE00B4L5Y983 …, 1,5 participaciones a 100 €», de su notificación), como compras en negativo: restan esas
     * participaciones y lo que entró de lo invertido, el día del apunte. Hace falta que el concepto diga que es una venta,
     * de qué ETF (como en las compras: [ConceptoInversion.etf]) y cuántas participaciones, y que esas participaciones por
     * su precio sean lo que entró con o sin el euro de comisión ([ConceptoInversion.cifrasDeLaCompra]). Una entrada que
     * alguien puso a mano en otra categoría que no es inversión, o un traspaso, no es una venta.
     */
    private fun ventasDeValores(
        persona: Persona,
        cuentas: Iterable<Cuenta>,
        movimientos: Iterable<Movimiento>,
        fondos: Collection<Fondo>,
        suyos: Collection<Fondo>,
        precios: HistoricoPrecios,
    ): List<Compra> {
        val ids = cuentasTradeRepublic(persona, cuentas).map { it.id }.toSet()
        return movimientos
            .filter { it.cuentaId in ids && it.importe.centimos > 0 && it.parId == null && it.categoria != Categoria.TRASPASO }
            .filter { it.categoria == Categoria.INVERSION || it.origenCategoria != OrigenCategoria.MANUAL }
            .sortedWith(compareBy({ it.fecha }, { it.id }))
            .mapNotNull { mov ->
                val leido = ConceptoInversion.leer(mov)
                if (leido.tipo != ConceptoInversion.Tipo.VENTA || leido.participaciones == null) return@mapNotNull null
                val isin = ConceptoInversion.etf(leido, mov, fondos, suyos)?.isin ?: return@mapNotNull null
                val recibido = mov.importe
                val cierre = precios.cierreEnOAntes(isin, mov.fecha)?.precio?.takeIf { it.signum() > 0 }
                // Lo vendido es lo que entró más el euro de comisión que se quedó Trade Republic.
                val (partes, precio) = ConceptoInversion.cifrasDeLaCompra(leido, recibido + COMISION_COMPRA_SUELTA, recibido, cierre)
                    ?: return@mapNotNull null
                Compra(
                    movimientoId = mov.id,
                    persona = persona,
                    isin = isin,
                    planId = null,
                    fecha = mov.fecha,
                    importe = -recibido,
                    precio = precio,
                    fechaPrecio = mov.fecha,
                    participaciones = partes.negate(),
                    asignadaPor = AsignacionCompra.PLAN,
                )
            }
    }

    /**
     * Reparte unas salidas de una persona entre las ejecuciones de sus planes. Cada ejecución (un plan en una fecha
     * de [fechaEjecucion]) se lleva una sola salida de su importe: van por fecha e id, y a cada una le toca el primer
     * plan libre por fecha de inicio e id. A un plan de cualquier día le toca así una salida por semana.
     *
     * Lo usan las compras y las categorías ([es.carteraconjunta.core.categorias.Categorizador]), para que una salida
     * que cuenta como inversión por un plan tenga siempre la compra de ese plan.
     *
     * @return el plan de cada salida a la que le toca uno, por la clave que da [clave].
     */
    fun <K> repartir(salidas: Iterable<Movimiento>, planes: Iterable<Plan>, clave: (Movimiento) -> K): Map<K, Plan> {
        val ordenados = planes.sortedWith(compareBy({ it.inicio }, { it.id }))
        val usados = mutableSetOf<Pair<String, LocalDate>>()
        val reparto = LinkedHashMap<K, Plan>()
        for (mov in salidas.sortedWith(compareBy({ it.fecha }, { it.id }, { it.cuentaId }))) {
            val importe = -mov.importe
            for (plan in ordenados) {
                if (plan.importe != importe) continue
                val ejecucion = fechaEjecucion(plan, mov.fecha) ?: continue
                if (usados.add(plan.id to ejecucion)) {
                    reparto[clave(mov)] = plan
                    break
                }
            }
        }
        return reparto
    }

    /**
     * Día en que tocaba ejecutar el plan si el movimiento es una ejecución suya: el último de su día de la semana hasta
     * la fecha del movimiento, si el movimiento cae en su [ventana], y siempre que el plan estuviera activo ese día.
     * Para un plan sin día fijo, el lunes de la semana ISO del movimiento si el plan estaba activo en su fecha.
     */
    fun fechaEjecucion(plan: Plan, fechaMovimiento: LocalDate): LocalDate? {
        if (!plan.diaFijo) return lunesDe(fechaMovimiento).takeIf { plan.activoEn(fechaMovimiento) }
        val atras = Math.floorMod(fechaMovimiento.dayOfWeek.value - plan.diaSemana, 7).toLong()
        val dia = fechaMovimiento.minusDays(atras)
        return dia.takeIf { !fechaMovimiento.isAfter(ultimoApunte(it)) && plan.activoEn(it) }
    }

    /**
     * El último día en que el banco puede apuntar la ejecución de un plan de día fijo que tocaba el [dia]: hasta 3 días
     * naturales después o, si hay festivos de Xetra de por medio, hasta el día de negociación siguiente al de la compra
     * (el primero en que Xetra abre desde ese día). Así el Viernes Santo de 2027 (26 de marzo) y el lunes de Pascua
     * llevan la compra al martes 30, y el banco puede apuntarla ese martes o el miércoles 31.
     */
    fun ultimoApunte(dia: LocalDate): LocalDate {
        val porDias = dia.plusDays(DIAS_DESPLAZAMIENTO)
        val porNegociacion = CalendarioXetra.siguiente(CalendarioXetra.siguienteOIgual(dia))
        return if (porNegociacion.isAfter(porDias)) porNegociacion else porDias
    }

    /**
     * Día en que Trade Republic compró: el de la ejecución del [plan] ([fechaEjecucion]) o, si Xetra no abre ese día,
     * el siguiente en que abre, sin pasar de [fechaMovimiento]. El banco puede apuntar el cargo un día o dos después de
     * la compra. Sin plan de día fijo (compra suelta o plan de cualquier día) no se sabe más que la fecha del apunte.
     */
    fun diaDeCompra(plan: Plan?, fechaMovimiento: LocalDate): LocalDate {
        if (plan == null || !plan.diaFijo) return fechaMovimiento
        var dia = fechaEjecucion(plan, fechaMovimiento) ?: return fechaMovimiento
        while (dia.isBefore(fechaMovimiento) && !CalendarioXetra.esDiaDeNegociacion(dia)) dia = dia.plusDays(1)
        return dia
    }

    /** Lunes de la semana ISO (lunes a domingo) de la fecha. */
    fun lunesDe(fecha: LocalDate): LocalDate = fecha.minusDays(fecha.dayOfWeek.value - 1L)

    /** Importe entre precio con 6 decimales (HALF_UP). */
    fun participaciones(importe: BigDecimal, precio: BigDecimal): BigDecimal =
        importe.divide(precio, DECIMALES_PARTICIPACIONES, REDONDEO_PARTICIPACIONES)

    /**
     * La compra de la salida [mov], hecha el día [dia]. El precio es el que dice el [concepto], si lo dice y cuadra
     * ([ConceptoInversion.cifrasDeLaCompra]); si no, el cierre de Xetra de ese día o, si no hay, el último anterior. Las
     * participaciones, las del concepto o lo que se pagó sin la [comision] entre ese precio.
     */
    private fun compra(
        mov: Movimiento,
        dia: LocalDate,
        persona: Persona,
        isin: String?,
        planId: String?,
        asignadaPor: AsignacionCompra,
        precios: HistoricoPrecios,
        comision: Dinero,
        concepto: ConceptoInversion.Leido?,
    ): Compra {
        val importe = -mov.importe
        val cierre = isin?.let { precios.cierreEnOAntes(it, dia) }?.takeIf { it.precio.signum() > 0 }
        val comprado = if (importe > comision) importe - comision else importe
        val reales = concepto?.let { ConceptoInversion.cifrasDeLaCompra(it, importe, comprado, cierre?.precio) }
        return Compra(
            movimientoId = mov.id,
            persona = persona,
            isin = isin,
            planId = planId,
            fecha = dia,
            importe = importe,
            precio = reales?.second ?: cierre?.precio,
            fechaPrecio = if (reales != null) dia else cierre?.fecha,
            participaciones = reales?.first ?: cierre?.let { participaciones(comprado.aEuros(), it.precio) },
            asignadaPor = asignadaPor,
        )
    }
}
