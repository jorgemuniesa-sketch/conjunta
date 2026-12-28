package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/*
 * Lo destacado del mes en curso de una vista: hechos con sus cifras, ordenados por importancia. Aquí no hay textos ni
 * consejos: cada destacado lleva los datos con los que la app redacta su frase.
 */

/** Cómo de serio es un destacado: decide su color y, en parte, su puesto. */
enum class Gravedad { ALERTA, AVISO, NEUTRO, BUENO }

/** Un hecho del mes que merece decirse. Los importes van en positivo salvo los saldos, que llevan su signo. */
sealed interface Destacado {
    val gravedad: Gravedad

    /** Una cuenta acabaría algún día de lo que queda de mes en negativo, o ya lo está. */
    data class SaldoNegativo(
        val cuentaId: String,
        /** El primer día que acaba en negativo: hoy si ya lo está. */
        val dia: LocalDate,
        /** El saldo más bajo al que llegaría hasta fin de mes. */
        val minimo: Dinero,
        val saldoHoy: Dinero,
    ) : Destacado {
        override val gravedad: Gravedad get() = Gravedad.ALERTA
        val yaEnNegativo: Boolean get() = saldoHoy.esNegativo
    }

    /** Lo gastado ya pasa del límite. [categoria] null es el presupuesto del gasto total. */
    data class PresupuestoSuperado(val categoria: Categoria?, val gastado: Dinero, val limite: Dinero) : Destacado {
        override val gravedad: Gravedad get() = Gravedad.ALERTA
        val exceso: Dinero get() = gastado - limite
    }

    /** Aún no se ha pasado, pero la previsión de fin de mes (la de *Totales*) pasa del límite. */
    data class PresupuestoEnRiesgo(val categoria: Categoria?, val gastado: Dinero, val limite: Dinero, val prevision: Dinero) : Destacado {
        override val gravedad: Gravedad get() = Gravedad.AVISO
    }

    /** Un ingreso que se repite, o un traspaso que entra desde fuera de la vista, lleva días de retraso. */
    data class IngresoRetrasado(val nombre: String, val cuentaId: String, val importe: Dinero, val variable: Boolean, val dia: LocalDate) : Destacado {
        override val gravedad: Gravedad get() = Gravedad.AVISO
    }

    /**
     * Lo gastado en el mes frente a lo habitual a estas alturas: la mediana de lo gastado hasta el mismo día del mes en
     * los [meses] meses previos ([Analisis.habitual]), la misma cifra que el día a día del análisis. [sobreTodo] es la
     * categoría que explica casi toda la diferencia, si la hay, con sus cifras: entonces no se destaca además, que diría
     * lo mismo con otras cifras (ver [Destacados.CASI_TODO_POR_CIENTO]).
     */
    data class RitmoDeGasto(val gastado: Dinero, val habitual: Dinero, val meses: Int, val sobreTodo: CategoriaDesviada? = null) : Destacado {
        override val gravedad: Gravedad get() = if (gastado > habitual) Gravedad.AVISO else Gravedad.BUENO
        val diferencia: Dinero get() = gastado - habitual

        /** La diferencia sobre lo habitual, en tanto por ciento con un decimal y con su signo. */
        val porcentaje: BigDecimal get() = Analisis.porcentaje(diferencia, habitual) ?: BigDecimal.ZERO
    }

    /** La categoría que más se aparta de lo habitual en ella (la mediana, como [RitmoDeGasto]) hasta el mismo día del mes. */
    data class CategoriaDesviada(val categoria: Categoria, val gastado: Dinero, val habitual: Dinero) : Destacado {
        override val gravedad: Gravedad get() = if (gastado > habitual) Gravedad.AVISO else Gravedad.BUENO
        val diferencia: Dinero get() = gastado - habitual
    }

    /** Un recibo que se repite ha llegado bastante más caro que de costumbre. */
    data class ReciboMasCaro(val nombre: String, val categoria: Categoria?, val importe: Dinero, val habitual: Dinero) : Destacado {
        override val gravedad: Gravedad get() = Gravedad.AVISO

        /** Cuánto más caro, en tanto por ciento con un decimal. */
        val porcentaje: BigDecimal get() = Analisis.porcentaje(importe - habitual, habitual) ?: BigDecimal.ZERO
    }

    /**
     * Un recibo ha cambiado de precio y cuesta más: este mes se ha dado por bueno su precio nuevo (ver [Recibos.cambio]).
     * [desde] es el primer cargo con el precio nuevo.
     */
    data class ReciboSube(
        val nombre: String,
        val categoria: Categoria?,
        val antes: Dinero,
        val ahora: Dinero,
        val cadaMeses: Int,
        val desde: LocalDate,
    ) : Destacado {
        override val gravedad: Gravedad get() = Gravedad.AVISO
        val diferencia: Dinero get() = ahora - antes

        /** Lo que sube en un año: la diferencia por los cargos de un año. */
        val alAno: Dinero get() = Dinero(Math.multiplyExact(diferencia.centimos, Recibos.cargosAlAno(cadaMeses).toLong()))
    }

    /** Un cargo que la app acaba de reconocer como de cada mes: este mes ha llegado su tercer cobro. */
    data class RecurrenteNuevo(val nombre: String, val categoria: Categoria?, val importe: Dinero) : Destacado {
        override val gravedad: Gravedad get() = Gravedad.NEUTRO
        val alAno: Dinero get() = Dinero(Math.multiplyExact(importe.centimos, 12L))
    }

    /**
     * A principio de mes, cómo cerró el anterior. [tasaAhorro] es el ahorro sobre los ingresos; null sin ingresos. No
     * se da en la vista conjunta.
     */
    data class CierreDelMesAnterior(val mes: YearMonth, val ingresos: Dinero, val gastos: Dinero, val tasaAhorro: BigDecimal?) : Destacado {
        val ahorro: Dinero get() = ingresos - gastos
        override val gravedad: Gravedad
            get() = when {
                ahorro.centimos > 0 -> Gravedad.BUENO
                ahorro.centimos < 0 -> Gravedad.AVISO
                else -> Gravedad.NEUTRO
            }
    }

    /** El mayor gasto suelto del mes, si es grande para lo que se suele gastar. */
    data class GastoGrande(val nombre: String, val categoria: Categoria?, val importe: Dinero, val fecha: LocalDate) : Destacado {
        override val gravedad: Gravedad get() = Gravedad.NEUTRO
    }

    /** Lo invertido en el mes y lo que se invirtió el anterior. */
    data class Invertido(val importe: Dinero, val mesAnterior: Dinero) : Destacado {
        override val gravedad: Gravedad get() = Gravedad.NEUTRO
    }
}

/**
 * Qué se destaca y en qué orden (ver *Destacados* en docs/PLAN.md). Las cifras del mes salen del [AnalisisMes], del
 * progreso de los presupuestos y de la [PrevisionDelMes]: las mismas que pintan Movimientos y «Próximos cargos».
 */
object Destacados {

    /** Cuántos enseña la tarjeta de Inicio. */
    const val MAXIMO = 3

    /** Hasta este día del mes se cuenta cómo cerró el anterior. */
    const val DIAS_DE_CIERRE = 7

    /** Antes de este día, lo gastado no se compara con lo habitual a estas alturas: aún no hay mes que comparar. */
    const val DIA_MINIMO_RITMO = 5

    /** Meses previos que hacen falta para hablar de lo habitual. */
    const val MESES_MINIMOS = 2

    /**
     * Días de margen al comparar con lo habitual a estas alturas: para ir por encima hay que superar también lo que se
     * llevaba gastado tres días después, y para ir por debajo, lo de tres días antes. Así un recibo que llega un par
     * de días antes o después que otros meses no cuenta como desviación.
     */
    const val MARGEN_DIAS = 3

    const val RITMO_POR_CIENTO = 15L
    val RITMO_MINIMO = Dinero(5_000)
    const val CATEGORIA_POR_CIENTO = 25L
    val CATEGORIA_MINIMO = Dinero(3_000)
    const val RECIBO_POR_CIENTO = 25L
    val RECIBO_MINIMO = Dinero(500)

    /** Días de retraso desde los que se dice que un ingreso no ha llegado. */
    const val RETRASO_DIAS = 3L

    /**
     * Una categoría que se aparta en el mismo sentido que el gasto total y explica al menos este tanto por ciento de su
     * diferencia dice lo mismo que el gasto total: va dentro de él, como [Destacado.RitmoDeGasto.sobreTodo]. Y un gasto
     * grande que explica al menos este tanto por ciento de lo que se aparta su categoría ya lo dice él.
     */
    const val CASI_TODO_POR_CIENTO = 80L

    /** Un gasto suelto es grande desde este importe y este tanto por ciento del gasto medio de un mes. */
    val GASTO_GRANDE_MINIMO = Dinero(15_000)
    const val GASTO_GRANDE_POR_CIENTO = 10L

    /**
     * Los destacados del mes de [analisis], que tiene que ser el mes en curso (si no, ninguno), del más importante al
     * menos. [movimientos] son los de la vista ([Totales.deLaVista]) de los meses previos y del mes: lo que no es gasto
     * no suma y lo devuelto resta, como en la cifra de gastos con la que se compara. [presupuestos], su progreso en el
     * mes; [prevision], lo que falta por llegar.
     */
    fun calcular(
        analisis: AnalisisMes,
        movimientos: List<Movimiento>,
        presupuestos: List<ProgresoPresupuesto>,
        prevision: PrevisionDelMes,
        leidaHasta: (String) -> LocalDate? = { null },
    ): List<Destacado> {
        val hoy = analisis.hoy
        val mes = analisis.mes
        if (YearMonth.from(hoy) != mes) return emptyList()
        val resumen = analisis.resumen
        val lista = mutableListOf<Destacado>()

        lista += prevision.enNegativo.map { Destacado.SaldoNegativo(it.cuentaId, it.primerDiaEnNegativo ?: hoy, it.minimo, it.hoy) }

        lista += presupuestos.filter { it.pasado }.sortedByDescending { it.gastado - it.limite }
            .map { Destacado.PresupuestoSuperado(it.categoria, it.gastado, it.limite) }
        lista += presupuestos.filter { it.seVaAPasar }.sortedByDescending { it.proyeccion - it.limite }
            .map { Destacado.PresupuestoEnRiesgo(it.categoria, it.gastado, it.limite, it.proyeccion) }

        lista += retrasados(prevision, hoy, leidaHasta)

        // La cuenta conjunta se llena con traspasos, que no son ingresos: su ahorro no dice cómo le fue el mes.
        if (hoy.dayOfMonth <= DIAS_DE_CIERRE && analisis.vista != Vista.CONJUNTA) {
            val anterior = resumen.anterior
            if (anterior.ingresos.centimos > 0 || anterior.gastos.centimos > 0) {
                lista += Destacado.CierreDelMesAnterior(
                    anterior.mes, anterior.ingresos, anterior.gastos, Analisis.porcentaje(anterior.ahorro, anterior.ingresos),
                )
            }
        }

        if (resumen.mesesMedia >= MESES_MINIMOS && hoy.dayOfMonth >= DIA_MINIMO_RITMO) {
            // El último día del mes se compara con los meses previos enteros, aunque fueran más largos.
            val dia = if (hoy == mes.atEndOfMonth()) ULTIMO_DIA else hoy.dayOfMonth
            // Los totales de los meses previos hasta cada día se cuentan una vez: valen para el total y cada categoría.
            val previos = (1..resumen.mesesMedia).map { mes.minusMonths(it.toLong()) }.toSet()
            val deLosPrevios = movimientos.filter { YearMonth.from(it.fecha) in previos }
            val hastaElDia = HashMap<Int, List<TotalesMes>>()
            fun habitual(categoria: Categoria?, hasta: Int) =
                habitualDe(hastaElDia.getOrPut(hasta) { totalesHastaElDia(deLosPrevios, mes, resumen.mesesMedia, hasta) }, categoria)
            fun desvio(gastado: Dinero, categoria: Categoria?, porCiento: Long, minimo: Dinero): Int = sentido(
                gastado, habitual(categoria, dia), habitual(categoria, dia + MARGEN_DIAS), habitual(categoria, dia - MARGEN_DIAS), porCiento, minimo,
            )

            val gastado = resumen.totales.gastos
            val ritmo = if (desvio(gastado, null, RITMO_POR_CIENTO, RITMO_MINIMO) != 0) {
                Destacado.RitmoDeGasto(gastado, habitual(null, dia), resumen.mesesMedia)
            } else {
                null
            }

            // De una categoría con presupuesto que ya avisa no se dice dos veces lo mismo.
            val conAviso = presupuestos.filter { it.pasado || it.seVaAPasar }.mapNotNull { it.categoria }.toSet()
            val categoria = resumen.categorias
                .filter { it.categoria !in conAviso && desvio(it.gasto, it.categoria, CATEGORIA_POR_CIENTO, CATEGORIA_MINIMO) != 0 }
                .map { Destacado.CategoriaDesviada(it.categoria, it.gasto, habitual(it.categoria, dia)) }
                .maxWithOrNull(compareBy<Destacado.CategoriaDesviada> { Math.abs(it.diferencia.centimos) }.thenByDescending { it.categoria.ordinal })
            // Si casi todo lo que se aparta el gasto es de esa categoría (o todo el gasto es de ella, y las dos frases
            // tendrían las mismas cifras), se dice una vez: el gasto total, con la categoría dentro.
            when {
                ritmo != null && categoria != null && explicaCasiTodo(categoria.diferencia, ritmo.diferencia) ->
                    lista += ritmo.copy(sobreTodo = categoria)
                else -> {
                    ritmo?.let { lista += it }
                    categoria?.let { lista += it }
                }
            }
        }

        // Los recibos que suben de precio este mes. De esos no se dice además que han llegado más caros: es lo mismo.
        val subidas = subidas(prevision, mes)
        val conSubida = subidas.mapTo(HashSet()) { it.first.idBase }
        lista += prevision.llegados
            .filter { Recibos.idBase(it.serie) !in conSubida }
            .mapNotNull { r -> r.habitual?.let { Destacado.ReciboMasCaro(r.serie.nombre, r.serie.categoria, r.importe, it) } }
            .filter { it.importe - it.habitual >= RECIBO_MINIMO && it.importe.centimos * 100 >= it.habitual.centimos * (100 + RECIBO_POR_CIENTO) }
            .sortedWith(compareByDescending<Destacado.ReciboMasCaro> { it.importe - it.habitual }.thenBy { it.nombre })
        lista += subidas.map { (r, c) -> Destacado.ReciboSube(r.nombre, r.categoria, c.antes, c.ahora, r.cadaMeses, c.desde) }
            .sortedWith(compareByDescending<Destacado.ReciboSube> { it.alAno }.thenBy { it.nombre })

        lista += prevision.series
            .filter { it.nueva && YearMonth.from(it.ultimo) == mes }
            .sortedWith(compareByDescending<SerieRecurrente> { it.habitual }.thenBy { it.nombre })
            .map { Destacado.RecurrenteNuevo(it.nombre, it.categoria, it.habitual) }

        val grande = gastoGrande(movimientos.filter(Analisis::esGasto), resumen.mediaGastos, prevision.series, mes, hoy)
        if (grande != null) {
            lista += grande
            // Una categoría que se dispara por ese gasto: el gasto grande ya dice qué ha pasado.
            lista.removeAll { it is Destacado.CategoriaDesviada && it.categoria == (grande.categoria ?: Categoria.OTROS_GASTOS) && explicaCasiTodo(grande.importe, it.diferencia) }
        }

        if (resumen.totales.invertido.centimos > 0) lista += Destacado.Invertido(resumen.totales.invertido, resumen.anterior.invertido)

        return sinRepetir(ordenar(lista))
    }

    /** Si [parte] va en el mismo sentido que [total] y es al menos el [CASI_TODO_POR_CIENTO] por ciento de él. */
    internal fun explicaCasiTodo(parte: Dinero, total: Dinero): Boolean =
        total.centimos != 0L && java.lang.Long.signum(parte.centimos) == java.lang.Long.signum(total.centimos) &&
            Math.abs(parte.centimos) * 100 >= Math.abs(total.centimos) * CASI_TODO_POR_CIENTO

    /**
     * Sin dos destacados que digan el mismo importe frente al mismo importe (el gasto total y el de una categoría que
     * es todo el gasto, un recibo que es toda su categoría, dos presupuestos con el mismo límite y lo mismo gastado): se
     * queda el primero, que es el más importante.
     */
    internal fun sinRepetir(lista: List<Destacado>): List<Destacado> {
        val dichas = HashSet<Pair<Dinero, Dinero>>()
        return lista.filter { d -> cifras(d)?.let { dichas.add(it) } ?: true }
    }

    /** El importe y el importe con el que se compara en la frase de [d], o null si no compara dos importes. */
    internal fun cifras(d: Destacado): Pair<Dinero, Dinero>? = when (d) {
        is Destacado.PresupuestoSuperado -> d.gastado to d.limite
        is Destacado.PresupuestoEnRiesgo -> d.prevision to d.limite
        is Destacado.RitmoDeGasto -> d.gastado to d.habitual
        is Destacado.CategoriaDesviada -> d.gastado to d.habitual
        is Destacado.ReciboMasCaro -> d.importe to d.habitual
        is Destacado.ReciboSube -> d.ahora to d.antes
        is Destacado.CierreDelMesAnterior -> d.ingresos to d.gastos
        is Destacado.Invertido -> if (d.mesAnterior.centimos > 0) d.importe to d.mesAnterior else null
        is Destacado.SaldoNegativo, is Destacado.IngresoRetrasado, is Destacado.RecurrenteNuevo, is Destacado.GastoGrande -> null
    }

    /**
     * Los recibos que se cobran, que no se han ocultado y que suben de precio con un cambio que se ha dado por bueno
     * este mes ([CambioDePrecio.confirmado]), cada uno con su cambio.
     */
    private fun subidas(prevision: PrevisionDelMes, mes: YearMonth): List<Pair<Recibo, CambioDePrecio>> =
        prevision.recibos
            .filter { it.activo && !Recibos.oculto(it, prevision.ocultos) }
            .mapNotNull { r -> r.cambio?.takeIf { it.sube && YearMonth.from(it.confirmado) == mes }?.let { r to it } }

    /**
     * Por importancia. Primero las alertas. Después, de lo demás, lo primero de cada tipo: los avisos y luego las
     * buenas noticias y los datos; y al final lo repetido (el segundo presupuesto que se va a superar no tapa lo
     * único que hay de otra cosa). Entre alertas también va antes lo primero de cada tipo. A igualdad, los tipos van
     * en este orden: saldo en negativo, presupuesto superado, presupuesto que se va a superar, ingreso que no llega,
     * cierre del mes anterior, gasto frente a lo habitual, recibo más caro, recibo que sube de precio, categoría
     * desviada, cargo nuevo, gasto grande e invertido.
     */
    internal fun ordenar(lista: List<Destacado>): List<Destacado> {
        val puesto = HashMap<Destacado, Int>()
        lista.groupBy { it::class }.values.forEach { delTipo -> delTipo.forEachIndexed { i, d -> puesto[d] = i } }
        fun repetido(d: Destacado) = if (puesto[d] == 0) 0 else 1
        return lista.sortedWith(
            compareBy<Destacado> { if (it.gravedad == Gravedad.ALERTA) 0 else 1 }
                .thenBy { repetido(it) }
                .thenBy { rango(it.gravedad) }
                .thenBy { prioridad(it) }
                .thenBy { puesto[it] ?: 0 },
        )
    }

    private fun rango(gravedad: Gravedad): Int = when (gravedad) {
        Gravedad.ALERTA -> 0
        Gravedad.AVISO -> 1
        Gravedad.NEUTRO, Gravedad.BUENO -> 2
    }

    private fun prioridad(d: Destacado): Int = when (d) {
        is Destacado.SaldoNegativo -> 0
        is Destacado.PresupuestoSuperado -> 1
        is Destacado.PresupuestoEnRiesgo -> 2
        is Destacado.IngresoRetrasado -> 3
        is Destacado.CierreDelMesAnterior -> 4
        is Destacado.RitmoDeGasto -> 5
        is Destacado.ReciboMasCaro -> 6
        is Destacado.ReciboSube -> 7
        is Destacado.CategoriaDesviada -> 8
        is Destacado.RecurrenteNuevo -> 9
        is Destacado.GastoGrande -> 10
        is Destacado.Invertido -> 11
    }

    /**
     * Lo habitual a estas alturas: la mediana ([Analisis.habitual]), en los [meses] meses anteriores a [mes], de lo
     * gastado en cada uno hasta su día [dia] incluido (el mes entero si [dia] pasa de su final, nada si es menor que 1),
     * en [categoria] o en todo si es null. Lo gastado es lo de *Totales* con los [movimientos] de cada mes hasta ese
     * día: lo devuelto resta de su categoría y el Bizum recibido que sobra, del total, como en la cifra de gastos del
     * mes con la que se compara. Un mes raro, con un gasto enorme, no lo mueve.
     */
    internal fun habitualHastaElDia(movimientos: List<Movimiento>, mes: YearMonth, meses: Int, dia: Int, categoria: Categoria?): Dinero =
        habitualDe(totalesHastaElDia(movimientos, mes, meses, dia), categoria)

    /** Los totales de *Totales* de cada uno de los [meses] meses anteriores a [mes], con sus movimientos hasta el día [dia]. */
    private fun totalesHastaElDia(movimientos: List<Movimiento>, mes: YearMonth, meses: Int, dia: Int): List<TotalesMes> {
        val porMes = movimientos.filter { it.fecha.dayOfMonth <= dia }.groupBy { YearMonth.from(it.fecha) }
        return (1..meses).map { mes.minusMonths(it.toLong()) }.map { previo -> Totales.sumar(porMes[previo].orEmpty()) }
    }

    /** Lo habitual (la mediana) de lo gastado en [categoria] (o en todo si es null) en los meses de [porMes]. */
    private fun habitualDe(porMes: List<TotalesMes>, categoria: Categoria?): Dinero =
        Analisis.habitual(porMes.map { t -> if (categoria == null) t.gastos else t.gastosPorCategoria[categoria] ?: Dinero.CERO })

    /**
     * 1 si [gastado] va por encima de [habitual], -1 si va por debajo y 0 si no se aparta lo bastante: al menos
     * [minimo] y un [porCiento] por ciento de lo habitual, y además por encima de [alta] (lo habitual unos días después)
     * o por debajo de [baja] (lo de unos días antes).
     */
    internal fun sentido(gastado: Dinero, habitual: Dinero, alta: Dinero, baja: Dinero, porCiento: Long, minimo: Dinero): Int {
        if (habitual.centimos <= 0) return 0
        val diferencia = gastado - habitual
        val absoluta = Math.abs(diferencia.centimos)
        if (absoluta < minimo.centimos || absoluta * 100 < habitual.centimos * porCiento) return 0
        return when {
            diferencia.centimos > 0 && gastado > alta -> 1
            diferencia.centimos < 0 && gastado < baja -> -1
            else -> 0
        }
    }

    /**
     * Ingresos atrasados [RETRASO_DIAS] días o más, y traspasos que entran de una cuenta de fuera de la vista. Solo si la
     * cuenta se ha leído después de ese plazo ([leidaHasta]): si no, puede haber llegado y no saberse.
     */
    private fun retrasados(prevision: PrevisionDelMes, hoy: LocalDate, leidaHasta: (String) -> LocalDate?): List<Destacado.IngresoRetrasado> {
        val salidas = prevision.otros.filter { it.clase == ClasePrevisto.TRASPASO && !it.entra }
        val entradas = prevision.otros.filter { o ->
            o.clase == ClasePrevisto.TRASPASO && o.entra && salidas.none { it.fecha == o.fecha && it.importe == o.importe }
        }
        return (prevision.ingresos + entradas)
            .filter { it.atrasado && ChronoUnit.DAYS.between(it.fecha, hoy) >= RETRASO_DIAS }
            .filter { o -> leidaHasta(o.cuentaId)?.let { it >= o.fecha.plusDays(RETRASO_DIAS) } ?: true }
            .sortedWith(compareByDescending<Previsto> { it.importe }.thenBy { it.nombre })
            .map { Destacado.IngresoRetrasado(it.nombre, it.cuentaId, it.importe, it.variable, it.fecha) }
    }

    /** El mayor gasto del mes que no es de una serie que se repite, si llega a lo que se considera grande. */
    private fun gastoGrande(
        gastos: List<Movimiento>,
        mediaGastos: Dinero?,
        series: List<SerieRecurrente>,
        mes: YearMonth,
        hoy: LocalDate,
    ): Destacado.GastoGrande? {
        if (mediaGastos == null || mediaGastos.centimos <= 0) return null
        val cargos = series.filter { it.clase == ClasePrevisto.CARGO }
        val conConcepto = cargos.filter { it.clave.isNotEmpty() }.map { it.cuentaId to it.clave }.toSet()
        val sinConcepto = cargos.filter { it.clave.isEmpty() }.map { it.cuentaId to it.habitual }.toSet()
        return gastos.asSequence()
            .filter { YearMonth.from(it.fecha) == mes && !it.fecha.isAfter(hoy) }
            .filter { -it.importe >= GASTO_GRANDE_MINIMO && -it.importe.centimos * 100 >= mediaGastos.centimos * GASTO_GRANDE_POR_CIENTO }
            .filter {
                val clave = Comercios.clave(Comercios.texto(it))
                if (clave.isEmpty()) (it.cuentaId to -it.importe) !in sinConcepto else (it.cuentaId to clave) !in conConcepto
            }
            .maxWithOrNull(compareBy<Movimiento> { -it.importe }.thenByDescending { it.fecha }.thenByDescending { it.id })
            ?.let { Destacado.GastoGrande(Comercios.texto(it), it.categoria, -it.importe, it.fecha) }
    }

    private const val ULTIMO_DIA = 31
}
