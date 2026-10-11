package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.SegunElBanco
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.time.LocalDate

/*
 * Los recibos y suscripciones de una vista: cada serie de cargos que se repite (las de «Próximos cargos»: cada mes,
 * cada dos o tres meses y cada año) con sus cargos, lo que cuesta al mes y al año, si ha cambiado de precio y si es
 * nueva o parece cancelada. Los arma [ProximosCargos.calcular] con lo demás que se repite, para que la pantalla de
 * recibos, la tarjeta de Inicio y los destacados digan lo mismo. Sin textos: solo datos.
 */

/** Las secciones de la pantalla de recibos, en este orden. */
enum class TipoRecibo {
    SUSCRIPCIONES, CASA, TELEFONO, SEGUROS, IMPUESTOS, OTROS;

    companion object {
        /**
         * La sección de un recibo por su categoría: la vivienda, la luz, el agua y el gas y el hogar son la casa; las
         * comisiones del banco van con los impuestos; lo que no es de las cinco, otros.
         */
        fun de(categoria: Categoria?): TipoRecibo = when (categoria) {
            Categoria.SUSCRIPCIONES -> SUSCRIPCIONES
            Categoria.VIVIENDA, Categoria.SUMINISTROS, Categoria.HOGAR -> CASA
            Categoria.TELEFONO -> TELEFONO
            Categoria.SEGUROS -> SEGUROS
            Categoria.IMPUESTOS, Categoria.COMISIONES -> IMPUESTOS
            else -> OTROS
        }
    }
}

enum class EstadoRecibo {
    /** Se sigue cobrando. */
    ACTIVO,

    /** Empezó hace menos de tres meses y antes no había nada de ese comercio en esa cuenta. */
    NUEVO,

    /** No llegó cuando tocaba y ha pasado el margen: ya no se espera. */
    PARECE_CANCELADO,
}

/** Un cargo de un recibo. [importe] en positivo. */
data class CobroRecibo(val fecha: LocalDate, val importe: Dinero, val movimientoId: String)

/** Un recibo que ha cambiado de precio: de [antes] a [ahora], desde [desde]. */
data class CambioDePrecio(
    /** El precio de antes: el del último cargo antes del cambio. */
    val antes: Dinero,
    /** El precio nuevo: el del último cargo. */
    val ahora: Dinero,
    /** El primer cargo con el precio nuevo. */
    val desde: LocalDate,
    /** El cargo con el que el precio nuevo se da por bueno: el primero con él o el segundo (ver [Recibos.cambio]). */
    val confirmado: LocalDate,
    val cadaMeses: Int,
) {
    val diferencia: Dinero get() = ahora - antes
    val sube: Boolean get() = ahora > antes

    /** Lo que cambia, en tanto por ciento sobre [antes] con un decimal y con su signo. */
    val porcentaje: BigDecimal get() = Analisis.porcentaje(diferencia, antes) ?: BigDecimal.ZERO

    /** Lo que cambia en un año: la diferencia por los cargos de un año. */
    val alAno: Dinero get() = Dinero(Math.multiplyExact(diferencia.centimos, Recibos.cargosAlAno(cadaMeses).toLong()))
}

/** Un recibo o una suscripción: una serie de cargos de una cuenta que se repite (ver *Recibos y suscripciones* en docs/PLAN.md). */
data class Recibo(
    /** Único entre los recibos de la vista; estable mientras el recibo siga siendo el mismo. */
    val id: String,
    /** La cuenta, el comercio (sin concepto, el importe exacto) y cada cuánto: no cambia aunque cambie el precio. */
    val idBase: String,
    /** [idBase] y su día del mes: distingue dos recibos del mismo comercio en la misma cuenta. */
    val idConDia: String,
    val cuentaId: String,
    /** Clave de [Comercios.clave]; vacía si los cargos no traen concepto (Trade Republic sin CSV). */
    val clave: String,
    /** Texto del banco más repetido, tal cual; vacío sin concepto. */
    val nombre: String,
    val categoria: Categoria?,
    /**
     * Cómo se cobra según el banco, por el último cargo: «Recibo domiciliado», «Pago con tarjeta»… Sin concepto, también
     * su tipo de comercio («Pago con tarjeta · Servicios de streaming», ver [SegunElBanco.concepto]). null si el banco no
     * dice nada que se entienda.
     */
    val segunElBanco: String?,
    /** 1, 2, 3 o 12. */
    val cadaMeses: Int,
    /** Día del mes en que suele llegar. */
    val dia: Int,
    /** Lo que se espera del siguiente: el mismo importe que en «Próximos cargos». */
    val importe: Dinero,
    /** [importe] es una aproximación: el importe varía, o cambió en la última renovación de uno de cada año. */
    val variable: Boolean,
    /** Los cargos, del más antiguo al más reciente. Nunca está vacía. */
    val cobros: List<CobroRecibo>,
    /** El día en que llega el siguiente o en que tocaba: si ya ha pasado, va con retraso ([retrasado]) o parece cancelado. */
    val siguiente: LocalDate,
    /** Lo que cuesta en un año (ver [Recibos.cargosAlAno]) y, entre doce, al mes. */
    val alMes: Dinero,
    val alAno: Dinero,
    /** El último cambio de precio, si lo ha habido. */
    val cambio: CambioDePrecio?,
    /** [cambio] es de los últimos [Recibos.MESES_MARCA] meses: la lista lo marca. */
    val cambioReciente: Boolean,
    val estado: EstadoRecibo,
    /** Su día ya ha pasado y aún no ha llegado, pero se sigue esperando. */
    val retrasado: Boolean,
) {
    val tipo: TipoRecibo get() = TipoRecibo.de(categoria)
    val ultimo: CobroRecibo get() = cobros.last()
    val primero: CobroRecibo get() = cobros.first()
    val sinConcepto: Boolean get() = clave.isEmpty()

    /** Se sigue cobrando: es activo o nuevo. */
    val activo: Boolean get() = estado != EstadoRecibo.PARECE_CANCELADO

    /** La marca «Sube» de la lista: ha subido de precio hace poco. */
    val subeHacePoco: Boolean get() = cambioReciente && cambio?.sube == true

    /** La marca «Baja» de la lista: ha bajado de precio hace poco. */
    val bajaHacePoco: Boolean get() = cambioReciente && cambio?.sube == false

    /** Lo que se guarda al decir que no es un recibo (ver [Recibos.oculto]). */
    val claveParaOcultar: String get() = if (id == idBase) idBase else idConDia
}

/** Los recibos de una sección, de mayor a menor coste al mes. */
data class SeccionRecibos(val tipo: TipoRecibo, val recibos: List<Recibo>) {
    val alMes: Dinero get() = recibos.map { it.alMes }.suma()
    val alAno: Dinero get() = recibos.map { it.alAno }.suma()
    val aproximado: Boolean get() = recibos.any { it.variable }
}

/** Los recibos de una vista como los pinta su pantalla. */
data class RecibosDeVista(
    /** Los que se cobran (activos y nuevos), por secciones en el orden de [TipoRecibo] y sin secciones vacías. */
    val secciones: List<SeccionRecibos>,
    /** Los que parecen cancelados, del que dejó de llegar más tarde al que antes. */
    val cancelados: List<Recibo>,
    /** Los que alguien ha dicho que no son recibos, por nombre. */
    val ocultos: List<Recibo>,
) {
    val activos: List<Recibo> get() = secciones.flatMap { it.recibos }

    /** Lo que suman al mes y al año los que se cobran. */
    val alMes: Dinero get() = secciones.map { it.alMes }.suma()
    val alAno: Dinero get() = secciones.map { it.alAno }.suma()

    /** Alguno de los que se cobran es de importe aproximado. */
    val aproximado: Boolean get() = secciones.any { it.aproximado }

    val suben: Int get() = activos.count { it.subeHacePoco }
    val nuevos: Int get() = activos.count { it.estado == EstadoRecibo.NUEVO }

    /** Sin nada que enseñar: ni recibos, ni cancelados, ni ocultos. */
    val vacio: Boolean get() = secciones.isEmpty() && cancelados.isEmpty() && ocultos.isEmpty()

    /** El recibo con ese [id], esté donde esté. */
    fun recibo(id: String): Recibo? = (activos + cancelados + ocultos).firstOrNull { it.id == id }
}

/**
 * Reglas de los recibos (ver *Recibos y suscripciones* en docs/PLAN.md):
 *
 * - **Qué es un recibo.** Cada serie de cargos de [ProximosCargos] (cada mes, cada dos o tres meses, cada año) de las
 *   cuentas de la vista. Su historia son sus cargos, el que llegó con otro importe cuando tocaba y los de una serie del
 *   mismo recibo que dejó de llegar justo antes (un cambio de precio grande parte la serie en dos).
 * - **Cambio de precio** ([cambio]), **coste** ([cargosAlAno]) y **estado** ([MESES_NUEVO], [MESES_CANCELADO]).
 * - **No es un recibo.** Lo que alguien oculta se guarda en los ajustes compartidos y deja de esperarse ([oculto]).
 */
object Recibos {

    /** Dos importes son el mismo precio si se apartan menos de esto (céntimos de redondeo)… */
    const val MISMO_PRECIO_CENTIMOS = 50L

    /** …o no más de este tanto por ciento (el cambio de moneda de una suscripción que cobra en dólares). */
    const val MISMO_PRECIO_POR_CIENTO = 1L

    /** Un recibo es nuevo si su primer cargo es de los últimos tres meses. */
    const val MESES_NUEVO = 3L

    /** Un recibo que parece cancelado se enseña hasta seis meses después de cuando tocaba. */
    const val MESES_CANCELADO = 6L

    /** La lista marca un cambio de precio en los tres meses siguientes al primer cargo con el precio nuevo. */
    const val MESES_MARCA = 3L

    /** Los cargos de un año: 12 cada mes, 6 cada dos meses, 4 cada tres y 1 cada año. */
    fun cargosAlAno(cadaMeses: Int): Int = 12 / cadaMeses.coerceIn(1, 12)

    /**
     * La cuenta, el comercio y cada cuánto: lo que no cambia aunque cambie el precio. Sin concepto, el importe exacto
     * hace de comercio: es lo único que dice de qué se trata.
     */
    fun idBase(cuentaId: String, clave: String, importe: Dinero, cadaMeses: Int): String =
        if (clave.isEmpty()) "$cuentaId|=${importe.centimos}|$cadaMeses" else "$cuentaId|$clave|$cadaMeses"

    /** El [idBase] del recibo de una serie. */
    fun idBase(serie: SerieRecurrente): String = idBase(serie.cuentaId, serie.clave, serie.ultimoImporte, serie.cadaMeses)

    /**
     * Si alguien ha dicho que [recibo] no lo es: [ocultos] trae su [Recibo.claveParaOcultar]. Lo ocultado por su
     * [Recibo.idBase] oculta también otro del mismo comercio, cuenta y cadencia que aparezca después.
     */
    fun oculto(recibo: Recibo, ocultos: Set<String>): Boolean = recibo.idBase in ocultos || recibo.idConDia in ocultos

    /** Los recibos de una vista por secciones, con [ocultos] aparte. */
    fun agrupar(recibos: List<Recibo>, ocultos: Set<String>): RecibosDeVista {
        val (escondidos, vistos) = recibos.partition { oculto(it, ocultos) }
        val (cancelados, activos) = vistos.partition { it.estado == EstadoRecibo.PARECE_CANCELADO }
        val orden = compareByDescending<Recibo> { it.alMes }.thenBy { it.nombre }.thenBy { it.id }
        return RecibosDeVista(
            secciones = TipoRecibo.entries.mapNotNull { tipo ->
                activos.filter { it.tipo == tipo }.sortedWith(orden).takeIf { it.isNotEmpty() }?.let { SeccionRecibos(tipo, it) }
            },
            cancelados = cancelados.sortedWith(compareByDescending<Recibo> { it.siguiente }.thenBy { it.nombre }.thenBy { it.id }),
            ocultos = escondidos.sortedWith(compareBy<Recibo> { it.nombre.isEmpty() }.thenBy { it.nombre }.thenBy { it.id }),
        )
    }

    /** Dos importes son el mismo precio: se apartan menos de [MISMO_PRECIO_CENTIMOS] o no más de un [MISMO_PRECIO_POR_CIENTO] %. */
    fun mismoPrecio(a: Dinero, b: Dinero): Boolean {
        val diferencia = Math.abs(a.centimos - b.centimos)
        return diferencia < MISMO_PRECIO_CENTIMOS || diferencia * 100 <= maxOf(a.centimos, b.centimos) * MISMO_PRECIO_POR_CIENTO
    }

    /**
     * El último cambio de precio de unos cargos, del más antiguo al más reciente: los últimos son de un precio y los
     * de justo antes, de otro ([mismoPrecio]), sin que ninguno de unos sea el mismo precio que alguno de los otros
     * (unos importes que bailan unos céntimos, como los de una suscripción que cobra en dólares, no cambian de
     * precio). El de antes tiene que haberse repetido: tres cargos seguidos en uno de cada mes, dos en uno de cada dos
     * o tres meses, uno en uno de cada año. El nuevo se da por bueno con su primer cargo en las suscripciones y en lo
     * de cada año, y con el segundo en lo demás: la luz o el teléfono pueden llegar un mes más caros sin que haya
     * cambiado el precio. null si no ha cambiado.
     */
    fun cambio(cobros: List<CobroRecibo>, cadaMeses: Int, categoria: Categoria?): CambioDePrecio? {
        if (cobros.size < 2) return null
        val ahora = cobros.last().importe
        var i = cobros.lastIndex
        while (i > 0 && mismoPrecio(cobros[i - 1].importe, ahora)) i--
        if (i == 0) return null
        val nuevos = cobros.size - i
        val confirmaCon = if (cadaMeses == 12 || categoria == Categoria.SUSCRIPCIONES) 1 else 2
        if (nuevos < confirmaCon) return null
        val antes = cobros[i - 1].importe
        var j = i - 1
        while (j > 0 && mismoPrecio(cobros[j - 1].importe, antes)) j--
        val repetido = when (cadaMeses) {
            1 -> 3
            12 -> 1
            else -> 2
        }
        if (i - j < repetido) return null
        val viejos = cobros.subList(j, i)
        if (cobros.subList(i, cobros.size).any { n -> viejos.any { mismoPrecio(it.importe, n.importe) } }) return null
        return CambioDePrecio(antes, ahora, cobros[i].fecha, cobros[i + confirmaCon - 1].fecha, cadaMeses)
    }

    // ---- Cómo se arman ----

    /** Los recibos de una vista y, de cada serie viva, el suyo. */
    internal class Calculados(val deSerie: Map<ProximosCargos.Serie, Recibo>, val todos: List<Recibo>)

    /**
     * Los recibos de [vivas] (las series de cargos que se siguen esperando) y de [muertas] (las que no): una muerta que
     * acaba antes de que empiece una viva del mismo [idBase] es su historia (cambió de precio); las demás, si tocaban
     * hace menos de [MESES_CANCELADO] meses, parecen canceladas. [repuestos] es el cargo con otro importe que ocupó el
     * ciclo de una serie fija.
     */
    internal fun calcular(
        vivas: List<ProximosCargos.Serie>,
        repuestos: Map<ProximosCargos.Serie, Movimiento>,
        muertas: List<ProximosCargos.Serie>,
        historia: ProximosCargos.Historia,
        hoy: LocalDate,
    ): Calculados {
        val deVivas = vivas.flatMap { it.miembros }.mapTo(HashSet()) { it.cuentaId to it.id }
        val antecesoras = HashMap<ProximosCargos.Serie, MutableList<ProximosCargos.Serie>>()
        val canceladas = mutableListOf<ProximosCargos.Serie>()
        // Las muertas que comparten cargos con una viva son la misma serie vista de otra forma: no cuentan.
        for (m in muertas.filter { s -> s.miembros.none { (it.cuentaId to it.id) in deVivas } }.sortedBy { it.datos.ultimo }) {
            val base = idBase(m.datos)
            val sucesora = vivas.filter { idBase(it.datos) == base && it.datos.primero.isAfter(m.datos.ultimo) }
                .minWithOrNull(
                    compareBy<ProximosCargos.Serie> { ProximosCargos.diasEntre(it.datos.diaHabitual, m.datos.diaHabitual) }
                        .thenBy { it.datos.primero },
                )
            if (sucesora != null) antecesoras.getOrPut(sucesora) { mutableListOf() } += m else canceladas += m
        }

        val deSerie = LinkedHashMap<ProximosCargos.Serie, Recibo>()
        vivas.forEach { s -> deSerie[s] = deViva(s, antecesoras[s].orEmpty(), repuestos[s], historia, hoy) }
        val sueltos = canceladas.mapNotNull { deCancelada(it, hoy) }
        val unicos = unicos(deSerie.values.toList() + sueltos)
        deSerie.keys.toList().forEachIndexed { i, s -> deSerie[s] = unicos[i] }
        val orden = compareBy<Recibo> { it.tipo }.thenByDescending { it.alMes }.thenBy { it.nombre }.thenBy { it.id }
        return Calculados(deSerie, unicos.sortedWith(orden))
    }

    private fun deViva(
        s: ProximosCargos.Serie,
        antes: List<ProximosCargos.Serie>,
        repuesto: Movimiento?,
        historia: ProximosCargos.Historia,
        hoy: LocalDate,
    ): Recibo {
        val d = s.datos
        val movimientos = (antes.flatMap { it.miembros } + s.miembros + listOfNotNull(repuesto))
            .distinctBy { it.cuentaId to it.id }
            .sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id })
        val cobros = movimientos.map { CobroRecibo(it.fecha, ProximosCargos.enPositivo(it.importe), it.id) }
        val cambio = cambio(cobros, d.cadaMeses, d.categoria)
        // Lo que se espera: el precio nuevo si ha cambiado (uno de cada año ya se espera por el último).
        val (importe, variable) = if (cambio != null && d.cadaMeses != 12) cambio.ahora to false else d.habitual to d.variable
        val siguiente = ProximosCargos.esperado(repuesto?.fecha ?: d.ultimo, d.cadaMeses, d.diaHabitual)
        val primero = cobros.first().fecha
        val nuevo = !primero.isBefore(hoy.minusMonths(MESES_NUEVO)) &&
            historia.nadaAntes(d.cuentaId, d.clave, ClasePrevisto.CARGO, primero, d.cadaMeses, d.ultimoImporte)
        val alAno = alAno(cobros, importe, variable, d.cadaMeses, hoy)
        return Recibo(
            segunElBanco = segunElBanco(movimientos.last()),
            id = "",
            idBase = idBase(d),
            idConDia = idBase(d) + "|d" + d.diaHabitual,
            cuentaId = d.cuentaId,
            clave = d.clave,
            nombre = d.nombre,
            categoria = d.categoria,
            cadaMeses = d.cadaMeses,
            dia = d.diaHabitual,
            importe = importe,
            variable = variable,
            cobros = cobros,
            siguiente = siguiente,
            alMes = Analisis.escalar(alAno, 1, 12),
            alAno = alAno,
            cambio = cambio,
            cambioReciente = cambio != null && !cambio.desde.isBefore(hoy.minusMonths(MESES_MARCA)),
            estado = if (nuevo) EstadoRecibo.NUEVO else EstadoRecibo.ACTIVO,
            retrasado = siguiente.isBefore(hoy),
        )
    }

    /** El recibo de una serie que dejó de llegar; null si tocaba hace más de [MESES_CANCELADO] meses. */
    private fun deCancelada(s: ProximosCargos.Serie, hoy: LocalDate): Recibo? {
        val d = s.datos
        val siguiente = ProximosCargos.esperado(d.ultimo, d.cadaMeses, d.diaHabitual)
        if (siguiente.isBefore(hoy.minusMonths(MESES_CANCELADO))) return null
        val cobros = s.miembros.map { CobroRecibo(it.fecha, ProximosCargos.enPositivo(it.importe), it.id) }
        val alAno = alAno(cobros, d.habitual, d.variable, d.cadaMeses, d.ultimo)
        return Recibo(
            segunElBanco = segunElBanco(s.miembros.last()),
            id = "",
            idBase = idBase(d),
            idConDia = idBase(d) + "|d" + d.diaHabitual,
            cuentaId = d.cuentaId,
            clave = d.clave,
            nombre = d.nombre,
            categoria = d.categoria,
            cadaMeses = d.cadaMeses,
            dia = d.diaHabitual,
            importe = d.habitual,
            variable = d.variable,
            cobros = cobros,
            siguiente = siguiente,
            alMes = Analisis.escalar(alAno, 1, 12),
            alAno = alAno,
            cambio = null,
            cambioReciente = false,
            estado = EstadoRecibo.PARECE_CANCELADO,
            retrasado = false,
        )
    }

    /** Lo que dice el banco de un cargo: sin concepto, la operación y el comercio; con él, solo la operación. */
    private fun segunElBanco(m: Movimiento): String? =
        if (ProximosCargos.clase(m) == ClasePrevisto.CARGO && Comercios.clave(Comercios.texto(m)).isEmpty()) SegunElBanco.concepto(m)
        else SegunElBanco.nombreOperacion(m)

    /**
     * Lo que cuesta en un año: lo que se espera por los cargos de un año; si el importe varía, la media de los cargos
     * de los doce meses hasta [hasta] (al menos el último) por los cargos de un año. Uno de cada año, lo que se espera.
     */
    private fun alAno(cobros: List<CobroRecibo>, importe: Dinero, variable: Boolean, cadaMeses: Int, hasta: LocalDate): Dinero {
        val alAno = cargosAlAno(cadaMeses).toLong()
        if (!variable || cadaMeses == 12) return Dinero(Math.multiplyExact(importe.centimos, alAno))
        val delAno = cobros.filter { it.fecha.isAfter(hasta.minusMonths(12)) }.ifEmpty { listOf(cobros.last()) }
        return Analisis.escalar(delAno.map { it.importe }.suma(), alAno, delAno.size.toLong())
    }

    /**
     * Pone a cada recibo su [Recibo.id]: su [Recibo.idBase] si es el único de su comercio, cuenta y cadencia; si no, el
     * de su día ([Recibo.idConDia]) y, si aún coincide, con su puesto detrás. Conserva el orden.
     */
    private fun unicos(recibos: List<Recibo>): List<Recibo> {
        val porBase = recibos.groupingBy { it.idBase }.eachCount()
        val conId = recibos.map { r -> r.copy(id = if ((porBase[r.idBase] ?: 0) > 1) r.idConDia else r.idBase) }
        val vistos = HashMap<String, Int>()
        return conId.map { r ->
            val n = vistos.merge(r.id, 1, Int::plus) ?: 1
            if (n == 1) r else r.copy(id = r.id + "|" + n)
        }
    }
}
