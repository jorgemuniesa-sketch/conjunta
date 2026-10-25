package es.carteraconjunta.core.avisos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import java.time.LocalDate
import java.time.YearMonth

/*
 * Avisos inteligentes: lo que la app cuenta sola, en el momento, de lo que pasa en vuestras cuentas (ver *Avisos
 * inteligentes* en docs/PLAN.md). Aquí solo están las reglas: qué situaciones merecen un aviso, cuándo se callan y
 * cuántos salen al día. Sin Android, sin textos y sin efectos secundarios: la app pone las frases y publica.
 */

/** Los avisos inteligentes, cada uno con su interruptor en la pantalla de Avisos. [deFabrica]: si viene encendido. */
enum class TipoInteligente(val id: String, val deFabrica: Boolean) {
    FUERA_DE_LO_NORMAL("fuera_de_lo_normal", true),
    CARGO_REPETIDO("cargo_repetido", true),
    RECIBO_MAS_CARO("recibo_mas_caro", true),
    SALDO_EN_NEGATIVO("saldo_en_negativo", true),
    PRESUPUESTO("presupuesto", true),
    NOMINA("nomina", false),
    ;

    companion object {
        /** Los que vienen encendidos en un móvil recién instalado. */
        fun deFabrica(): Set<TipoInteligente> = entries.filter { it.deFabrica }.toSet()

        /** Los que salen de lo que acaba de llegar; los demás miran cómo están las cuentas y los presupuestos. */
        val DE_MOVIMIENTOS: Set<TipoInteligente> = setOf(FUERA_DE_LO_NORMAL, CARGO_REPETIDO, RECIBO_MAS_CARO, NOMINA)
    }
}

/**
 * Un aviso inteligente. [clave] identifica la situación: el mismo aviso no se da dos veces. [tambien] son las claves de
 * otros avisos que este deja dichos (al pasar del 100 % de un presupuesto ya no hace falta avisar del 80 %). Los
 * importes van en positivo salvo los saldos, que llevan su signo.
 */
sealed interface AvisoInteligente {
    val tipo: TipoInteligente
    val clave: String
    val tambien: Set<String> get() = emptySet()

    /** Cuanto más bajo, antes sale en el reparto del día. */
    val importancia: Int

    /** El día del que habla: a igual importancia, sale antes el más reciente. */
    val fecha: LocalDate

    /** Un gasto mucho mayor de lo que se suele gastar en su comercio o en su categoría, en esa cuenta. */
    data class GastoFueraDeLoNormal(
        val cuentaId: String,
        override val fecha: LocalDate,
        /** Texto del banco tal cual (la contraparte o, si no hay, la descripción); vacío si no trae. */
        val comercio: String,
        val categoria: Categoria?,
        val importe: Dinero,
        /** Lo que se suele gastar: la mediana de los meses anteriores. */
        val habitual: Dinero,
        /** true si [habitual] es de ese comercio; false si es de su categoría. */
        val porComercio: Boolean,
    ) : AvisoInteligente {
        override val tipo get() = TipoInteligente.FUERA_DE_LO_NORMAL
        override val clave get() = "fuera:$cuentaId:$fecha:${importe.centimos}"
        override val importancia get() = 3
    }

    /** El mismo comercio ha cobrado el mismo importe varias veces en la misma cuenta en 48 horas. */
    data class CargoRepetido(
        val cuentaId: String,
        /** Texto del banco del primer cargo, tal cual. */
        val comercio: String,
        val importe: Dinero,
        /** El día de cada cargo, del primero al último. */
        val fechas: List<LocalDate>,
        /** Lo que identifica al comercio: su clave o, si no tiene, su texto sin mayúsculas ni tildes. */
        val texto: String,
    ) : AvisoInteligente {
        override val tipo get() = TipoInteligente.CARGO_REPETIDO
        override val clave get() = "repetido:$cuentaId:$texto:${importe.centimos}:${fechas.first()}"
        override val importancia get() = 2
        override val fecha: LocalDate get() = fechas.last()
        val veces: Int get() = fechas.size
    }

    /** Un recibo o una suscripción que se repite ha llegado más caro que antes. */
    data class ReciboMasCaro(
        val cuentaId: String,
        override val fecha: LocalDate,
        val comercio: String,
        val categoria: Categoria?,
        val importe: Dinero,
        /** Lo que costaba: el importe fijo de antes o, si varía cada vez, la mediana de los tres anteriores. */
        val antes: Dinero,
        /** El recibo cambia cada mes (la luz): [antes] es una mediana. */
        val variable: Boolean,
        val claveComercio: String,
    ) : AvisoInteligente {
        override val tipo get() = TipoInteligente.RECIBO_MAS_CARO
        override val clave get() = "recibo:$cuentaId:$claveComercio:${importe.centimos}"
        override val importancia get() = 4
        val subida: Dinero get() = importe - antes
    }

    /**
     * Una cuenta que, con lo que falta por llegar este mes (o hasta la próxima nómina, si llega el mes que viene),
     * acabaría algún día en negativo (o ya lo está). Con [antes], es el segundo aviso del mes: ha empeorado mucho desde
     * el primero, que decía ese saldo más bajo. [mes] es el del primer día en negativo ([dia]).
     */
    data class SaldoEnNegativo(
        val cuentaId: String,
        val mes: YearMonth,
        /** El primer día que acaba en negativo: hoy si ya lo está. */
        val dia: LocalDate,
        /** El saldo más bajo al que llegaría hasta fin de mes o hasta la nómina. */
        val minimo: Dinero,
        val saldoHoy: Dinero,
        val antes: Dinero? = null,
        /** La próxima nómina, si se ha mirado hasta ella porque llega pasado este mes; null si se mira hasta fin de mes. */
        val nomina: LocalDate? = null,
    ) : AvisoInteligente {
        override val tipo get() = TipoInteligente.SALDO_EN_NEGATIVO
        override val clave get() = claveDe(cuentaId, mes) + if (antes != null) PEOR else ""
        override val importancia get() = 0
        override val fecha: LocalDate get() = dia
        val yaEnNegativo: Boolean get() = saldoHoy.esNegativo
        val empeora: Boolean get() = antes != null

        companion object {
            const val PEOR = ":peor"

            /** La clave del primer aviso del mes de una cuenta. La del segundo lleva además [PEOR]. */
            fun claveDe(cuentaId: String, mes: YearMonth) = "saldo:$cuentaId:$mes"
        }
    }

    /** Lo gastado este mes llega al 80 % de un presupuesto ([umbral] 80) o pasa del límite ([umbral] 100). */
    data class PresupuestoAlcanzado(
        val vista: Vista,
        /** null es el presupuesto del gasto total del mes. */
        val categoria: Categoria?,
        val mes: YearMonth,
        val umbral: Int,
        val gastado: Dinero,
        val limite: Dinero,
        /** Tanto por ciento gastado, redondeado hacia abajo. */
        val porcentaje: Int,
        override val fecha: LocalDate,
    ) : AvisoInteligente {
        override val tipo get() = TipoInteligente.PRESUPUESTO
        override val clave get() = claveDe(vista, categoria, mes, umbral)
        override val tambien: Set<String>
            get() = if (umbral == SUPERADO) setOf(claveDe(vista, categoria, mes, AL_LIMITE)) else emptySet()
        override val importancia get() = if (umbral == SUPERADO) 1 else 5
        val exceso: Dinero get() = gastado - limite

        companion object {
            const val AL_LIMITE = 80
            const val SUPERADO = 100

            fun claveDe(vista: Vista, categoria: Categoria?, mes: YearMonth, umbral: Int) =
                "presupuesto:${vista.name.lowercase()}:${categoria?.id ?: Presupuestos.TODOS}:$mes:$umbral"
        }
    }

    /** Ha entrado un ingreso con la categoría nómina. */
    data class NominaRecibida(
        val cuentaId: String,
        override val fecha: LocalDate,
        val comercio: String,
        val importe: Dinero,
    ) : AvisoInteligente {
        override val tipo get() = TipoInteligente.NOMINA
        override val clave get() = "nomina:$cuentaId:$fecha:${importe.centimos}"
        override val importancia get() = 6
    }
}

/** Lo que se avisó este mes del saldo de una cuenta: el saldo más bajo que se dijo y si ya se dijo que empeoraba. */
data class SaldoAvisado(val minimo: Dinero, val peorAvisado: Boolean)

/** Todo lo que mira una revisión. Los movimientos son los vivos de las cuentas vivas. */
data class DatosRevision(
    val hoy: LocalDate,
    /** Los movimientos que han llegado a este móvil desde la revisión anterior, sin el primer historial de una cuenta. */
    val nuevos: List<Movimiento>,
    /** Los movimientos de al menos los 13 meses hasta hoy, los nuevos incluidos: lo habitual sale de ellos. */
    val movimientos: List<Movimiento>,
    val cuentas: List<Cuenta>,
    val presupuestos: List<Presupuesto> = emptyList(),
    /** Las cuentas de las que avisa este móvil. */
    val cuentasDeInteres: Set<String>,
    /** Las vistas cuyos presupuestos avisan en este móvil. */
    val vistasDeInteres: Set<Vista>,
    val activos: Set<TipoInteligente> = TipoInteligente.deFabrica(),
    /** De cada cuenta, lo que se avisó de su saldo en el mes de [hoy]. */
    val saldosAvisados: Map<String, SaldoAvisado> = emptyMap(),
    /** De cada cuenta, lo que ya se avisó de su saldo en el mes siguiente al de [hoy] (al mirar hasta la nómina). */
    val saldosAvisadosSiguiente: Map<String, SaldoAvisado> = emptyMap(),
    /** Los recibos marcados como «No es un recibo» en los dos móviles: no se esperan, como en Inicio. */
    val recibosOcultos: Set<String> = emptySet(),
    /**
     * La fecha del primer movimiento guardado de cada cuenta: de ella sale el primer mes completo de cada vista
     * (`Analisis.primerMes`), como en el análisis y los presupuestos. null: el primero de [movimientos].
     */
    val primeras: Map<String, LocalDate>? = null,
)

/** Qué se hace con los avisos de una revisión: los que se publican y los que se dan por dichos sin publicarlos. */
data class Decision(val avisar: List<AvisoInteligente>, val callar: List<AvisoInteligente>)

/**
 * Las reglas de cuándo avisar. [revisar] da todas las situaciones que merecen aviso ahora; [decidir], cuáles se
 * publican; y [TopeDiario.repartir], cuántas salen sueltas hoy y sin repetir ninguna.
 */
object AvisosInteligentes {

    /** Un movimiento de hace más de estos días nunca avisa: restaurar una copia o emparejar no suelta avisos viejos. */
    const val DIAS_ATRAS = 3L

    /**
     * Los movimientos nuevos de los que se puede avisar: de una cuenta de [cuentasDeInteres], de los últimos
     * [DIAS_ATRAS] días (hoy incluido) y ya categorizados (sin categoría aún no se sabe si son un gasto, un traspaso o
     * la ejecución de un plan).
     */
    fun elegibles(nuevos: List<Movimiento>, hoy: LocalDate, cuentasDeInteres: Set<String>): List<Movimiento> {
        val desde = hoy.minusDays(DIAS_ATRAS)
        return nuevos.filter { it.cuentaId in cuentasDeInteres && !it.fecha.isBefore(desde) && it.categoria != null }
    }

    /** Las situaciones que merecen aviso ahora, de los tipos activos, ya avisadas o no, de la más importante a la menos. */
    fun revisar(d: DatosRevision): List<AvisoInteligente> {
        val elegibles = elegibles(d.nuevos, d.hoy, d.cuentasDeInteres)
        val activos = d.activos
        val mesActual = YearMonth.from(d.hoy)
        // Lo que se repite y los recibos que han llegado salen de «Próximos cargos» en la vista total, donde cada cuenta
        // tiene los suyos: una previsión por cada mes de lo que ha llegado. Sin planes: sus ejecuciones no cuentan para
        // el saldo (ver ReglasInteligentes.saldos) y lo demás no depende de ellos.
        val porMes = if (elegibles.isEmpty() || activos.none { it in TipoInteligente.DE_MOVIMIENTOS }) {
            emptyMap()
        } else {
            mesesDe(elegibles, d.hoy).associate { (mes, dia) -> mes to prever(d, dia) }
        }
        val lista = mutableListOf<AvisoInteligente>()
        if (TipoInteligente.FUERA_DE_LO_NORMAL in activos) {
            lista += ReglasInteligentes.fueraDeLoNormal(elegibles, d.movimientos, porMes.values.flatMap { it.series })
        }
        if (TipoInteligente.CARGO_REPETIDO in activos) lista += ReglasInteligentes.cargosRepetidos(elegibles, d.movimientos)
        if (TipoInteligente.RECIBO_MAS_CARO in activos) {
            lista += ReglasInteligentes.recibosMasCaros(elegibles, d.movimientos, porMes.values.flatMap { it.llegados })
        }
        if (TipoInteligente.NOMINA in activos) lista += ReglasInteligentes.nominas(elegibles)
        if (TipoInteligente.SALDO_EN_NEGATIVO in activos) {
            // Hasta fin de mes o, si la próxima nómina llega el mes que viene, hasta el día antes: con el calendario.
            val (_, calendario) = ProximosCargos.conCalendario(d.movimientos, d.cuentas, Vista.TOTAL, d.hoy, emptyList(), d.recibosOcultos)
            val avisados = mapOf(mesActual to d.saldosAvisados, mesActual.plusMonths(1) to d.saldosAvisadosSiguiente)
            lista += ReglasInteligentes.saldosHastaLaNomina(calendario, d.cuentasDeInteres, avisados)
        }
        if (TipoInteligente.PRESUPUESTO in activos && d.presupuestos.isNotEmpty()) {
            for (vista in Vista.entries.filter { it in d.vistasDeInteres }) {
                // Con los recibos que faltan, como la pantalla de presupuestos: la previsión no baja de lo gastado más ellos.
                lista += ReglasInteligentes.presupuestos(progresos(d, vista), vista, mesActual, d.hoy)
            }
        }
        return lista.distinctBy { it.clave }.sortedWith(ORDEN)
    }

    /**
     * Cómo van los presupuestos de [vista] este mes, igual que en su pantalla: con los recibos que faltan (la previsión no
     * baja de lo gastado más ellos) y el primer mes completo del primer movimiento guardado de cada cuenta.
     */
    internal fun progresos(d: DatosRevision, vista: Vista): List<ProgresoPresupuesto> {
        val recibos = ProximosCargos.recibosQueFaltan(ProximosCargos.calcular(d.movimientos, d.cuentas, vista, d.hoy, emptyList(), d.recibosOcultos))
        val resumen = Analisis.resumen(d.movimientos, d.cuentas, vista, YearMonth.from(d.hoy), d.primeras, recibos)
        return Presupuestos.progreso(d.presupuestos, resumen, vista, d.hoy)
    }

    private fun prever(d: DatosRevision, dia: LocalDate): PrevisionDelMes =
        ProximosCargos.calcular(d.movimientos, d.cuentas, Vista.TOTAL, dia, emptyList(), d.recibosOcultos)

    /**
     * Qué se publica. La primera revisión de un móvil (recién instalada la app o restaurada una copia) no publica
     * nada: lo que hay ya estaba. Si con lo nuevo llega el primer historial de alguna cuenta (al conectar un banco o
     * al emparejar los móviles), los avisos del saldo y de los presupuestos se dan por dichos: cambian por lo que ya
     * había, no por algo que acabe de pasar. Los de los movimientos nuevos sí salen.
     */
    fun decidir(avisos: List<AvisoInteligente>, primeraVez: Boolean, llegaHistorial: Boolean): Decision = when {
        primeraVez -> Decision(emptyList(), avisos)
        llegaHistorial -> avisos.partition { it.tipo in TipoInteligente.DE_MOVIMIENTOS }.let { (avisar, callar) -> Decision(avisar, callar) }
        else -> Decision(avisos, emptyList())
    }

    /** De la más importante a la menos; a igualdad, la del día más reciente y, después, por clave. */
    val ORDEN: Comparator<AvisoInteligente> =
        compareBy<AvisoInteligente> { it.importancia }.thenByDescending { it.fecha }.thenBy { it.clave }

    /**
     * Los meses de los movimientos de los que se avisa, con el día con el que se miran: hoy en el mes en curso y el
     * último día en uno anterior (un recibo del día 30 que llega el 1 es del mes que acabó).
     */
    private fun mesesDe(movimientos: List<Movimiento>, hoy: LocalDate): List<Pair<YearMonth, LocalDate>> {
        val actual = YearMonth.from(hoy)
        return movimientos.map { YearMonth.from(it.fecha) }.filter { it <= actual }.distinct().sorted()
            .map { mes -> mes to if (mes == actual) hoy else mes.atEndOfMonth() }
    }

    /** Si un movimiento es un gasto de *Totales*: sale dinero y no es un traspaso ni una inversión. */
    internal fun esGasto(m: Movimiento): Boolean = Analisis.esGasto(m) && m.parId == null
}
