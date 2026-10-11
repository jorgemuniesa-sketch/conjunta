package es.carteraconjunta.core.avisos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.Comercios
import es.carteraconjunta.core.analisis.Calendario
import es.carteraconjunta.core.analisis.SaldoPrevisto
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.analisis.ReciboLlegado
import es.carteraconjunta.core.analisis.SerieRecurrente
import es.carteraconjunta.core.avisos.AvisoInteligente.CargoRepetido
import es.carteraconjunta.core.avisos.AvisoInteligente.GastoFueraDeLoNormal
import es.carteraconjunta.core.avisos.AvisoInteligente.NominaRecibida
import es.carteraconjunta.core.avisos.AvisoInteligente.PresupuestoAlcanzado
import es.carteraconjunta.core.avisos.AvisoInteligente.ReciboMasCaro
import es.carteraconjunta.core.avisos.AvisoInteligente.SaldoEnNegativo
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Cada regla de los avisos inteligentes por separado (ver *Avisos inteligentes* en docs/PLAN.md). Reciben ya los
 * movimientos elegibles ([AvisosInteligentes.elegibles]) y devuelven las situaciones que se dan, sin mirar si ya se
 * avisaron: eso lo decide [TopeDiario].
 */
object ReglasInteligentes {

    // ---- Gasto fuera de lo normal ----

    /** Meses anteriores al del gasto que dicen lo que es normal. */
    const val MESES_HISTORIAL = 6L

    /** Gastos de ese comercio en esa cuenta que hacen falta para saber lo que se suele gastar en él. */
    const val VECES_COMERCIO = 3

    /** Gastos de su categoría en esa cuenta que hacen falta, si el comercio no tiene bastantes. */
    const val VECES_CATEGORIA = 5

    /** Fuera de lo normal es al menos tantas veces lo habitual… */
    const val VECES_LO_HABITUAL = 3L

    /** …y al menos esto por encima. */
    val MINIMO_FUERA = Dinero(5_000)

    /**
     * Gastos nuevos mucho mayores de lo habitual. Lo habitual es la mediana de los gastos de ese comercio en esa cuenta
     * en los [MESES_HISTORIAL] meses anteriores al del gasto, si hay al menos [VECES_COMERCIO]; si no, la de su
     * categoría en esa cuenta (al menos [VECES_CATEGORIA], y nunca otros gastos, que no es una categoría de verdad),
     * pero nunca menos que el mayor gasto que ya hubiera en ese comercio: lo de siempre en una tienda cara no es raro.
     * Avisa si el gasto es al menos [VECES_LO_HABITUAL] veces lo habitual y lo pasa en [MINIMO_FUERA] o más.
     *
     * No cuentan los recibos que ya se repiten ([series]; si suben, avisa [recibosMasCaros]), ni la inversión ni los
     * traspasos, que no son gastos. Lo devuelto de un gasto ([Devoluciones]) se le resta, en el gasto nuevo y en los de
     * antes: una compra que se ha devuelto entera no es un gasto fuera de lo normal.
     */
    fun fueraDeLoNormal(elegibles: List<Movimiento>, movimientos: List<Movimiento>, series: List<SerieRecurrente>): List<GastoFueraDeLoNormal> {
        val recibos = series.filter { it.clase == ClasePrevisto.CARGO }
        val conTexto = recibos.filter { it.clave.isNotEmpty() }.mapTo(HashSet()) { it.cuentaId to it.clave }
        val sinTexto = recibos.filter { it.clave.isEmpty() }.mapTo(HashSet()) { it.cuentaId to it.habitual }
        val devuelto = devuelto(movimientos)
        fun neto(m: Movimiento): Dinero = -m.importe - (devuelto[m.cuentaId to m.id] ?: Dinero.CERO)
        val gastos = movimientos.filter(AvisosInteligentes::esGasto).filter { neto(it).centimos > 0 }.groupBy { it.cuentaId }
        return elegibles.filter(AvisosInteligentes::esGasto).mapNotNull { m ->
            val clave = claveComercio(m)
            val importe = neto(m)
            if (importe.centimos <= 0) return@mapNotNull null
            val esRecibo = if (clave.isEmpty()) (m.cuentaId to importe) in sinTexto else (m.cuentaId to clave) in conTexto
            if (esRecibo) return@mapNotNull null
            val mes = YearMonth.from(m.fecha)
            val desde = mes.minusMonths(MESES_HISTORIAL).atDay(1)
            val hasta = mes.minusMonths(1).atEndOfMonth()
            val previos = gastos[m.cuentaId].orEmpty().filter { !it.fecha.isBefore(desde) && !it.fecha.isAfter(hasta) }
            val delComercio = if (clave.isEmpty()) emptyList() else previos.filter { claveComercio(it) == clave }.map(::neto)
            val categoria = m.categoria?.takeIf { it != Categoria.OTROS_GASTOS }
            val deCategoria = if (categoria == null) emptyList() else previos.filter { it.categoria == categoria }.map(::neto)
            val (habitual, porComercio) = when {
                delComercio.size >= VECES_COMERCIO -> ProximosCargos.mediana(delComercio) to true
                deCategoria.size >= VECES_CATEGORIA -> {
                    val enCategoria = ProximosCargos.mediana(deCategoria)
                    val mayorEnElComercio = delComercio.maxOrNull()
                    if (mayorEnElComercio != null && mayorEnElComercio > enCategoria) mayorEnElComercio to true else enCategoria to false
                }
                else -> return@mapNotNull null
            }
            if (habitual.centimos <= 0) return@mapNotNull null
            if (importe.centimos < Math.multiplyExact(habitual.centimos, VECES_LO_HABITUAL) || importe - habitual < MINIMO_FUERA) {
                return@mapNotNull null
            }
            GastoFueraDeLoNormal(m.cuentaId, m.fecha, Comercios.texto(m), m.categoria, importe, habitual, porComercio)
        }
    }

    // ---- Cargo repetido ----

    /** Por debajo de esto, dos cargos iguales (dos cafés, dos billetes) no merecen un aviso. */
    val MINIMO_REPETIDO = Dinero(1_000)

    /** Dos cargos el mismo día o en días seguidos están a menos de 48 horas: solo se conoce el día de cada uno. */
    const val DIAS_REPETIDO = 1L

    /**
     * Categorías en las que dos cargos iguales seguidos son lo normal: el cajero, los Bizum (los hace uno mismo), el
     * transporte (dos billetes) y el coche (la ida y la vuelta de un peaje, dos aparcamientos).
     */
    val SIN_REPETIDOS: Set<Categoria> = setOf(Categoria.EFECTIVO, Categoria.BIZUM, Categoria.TRANSPORTE, Categoria.COCHE)

    /**
     * Cargos repetidos: gastos del mismo importe exacto, del mismo comercio (o, si su texto no da para un comercio, del
     * mismo texto) y en la misma cuenta, el mismo día o en días seguidos. Un aviso por tanda, que se identifica por el
     * día del primer cargo: un tercero no vuelve a avisar.
     *
     * No avisa:
     * - De lo que no es un gasto: la ejecución de un plan es una inversión y un traspaso no sale de vuestras cuentas.
     * - De los movimientos sin concepto (Trade Republic sin CSV): sin comercio no se distingue un cargo de más de dos
     *   compras del mismo importe, ni de dos planes del mismo importe el mismo día que aún no se han detectado.
     * - De lo que pasa de [MINIMO_REPETIDO] ni de las categorías de [SIN_REPETIDOS].
     * - Si ese comercio ya había cobrado así otras veces en esa cuenta (dos cuotas iguales del gimnasio, una por
     *   persona): son dos cosas, no un error.
     * - Si ya se ha devuelto alguno ([Devoluciones]) o ha vuelto ese importe a la cuenta: el cargo de más se ha devuelto.
     */
    fun cargosRepetidos(elegibles: List<Movimiento>, movimientos: List<Movimiento>): List<CargoRepetido> {
        fun candidato(m: Movimiento) = AvisosInteligentes.esGasto(m) && -m.importe >= MINIMO_REPETIDO &&
            m.categoria !in SIN_REPETIDOS && m.descripcionOContraparte().isNotBlank()
        val nuevos = elegibles.filter(::candidato).mapTo(HashSet()) { it.cuentaId to it.id }
        if (nuevos.isEmpty()) return emptyList()
        val conDevolucion = devuelto(movimientos).keys
        val lista = mutableListOf<CargoRepetido>()
        val grupos = movimientos.filter(::candidato).groupBy { Triple(it.cuentaId, textoDe(it), it.importe) }
        for ((grupo, cargos) in grupos) {
            if (cargos.none { (it.cuentaId to it.id) in nuevos }) continue
            val (cuentaId, texto, importe) = grupo
            val repetidas = tandas(cargos).filter { it.size >= 2 }
            for (tanda in repetidas) {
                if (tanda.none { (it.cuentaId to it.id) in nuevos }) continue
                val primera = tanda.first()
                if (repetidas.any { it !== tanda && it.last().fecha.isBefore(primera.fecha) }) continue
                val devuelto = tanda.any { (it.cuentaId to it.id) in conDevolucion } ||
                    movimientos.any { it.cuentaId == cuentaId && it.importe == -importe && !it.fecha.isBefore(primera.fecha) }
                if (devuelto) continue
                lista += CargoRepetido(cuentaId, Comercios.texto(primera), -importe, tanda.map { it.fecha }, texto)
            }
        }
        return lista
    }

    /** Los cargos de un grupo en tandas: cada una con los que van seguidos a [DIAS_REPETIDO] días o menos. */
    private fun tandas(cargos: List<Movimiento>): List<List<Movimiento>> {
        val tandas = mutableListOf<MutableList<Movimiento>>()
        for (m in cargos.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id })) {
            val ultima = tandas.lastOrNull()
            if (ultima != null && ChronoUnit.DAYS.between(ultima.last().fecha, m.fecha) <= DIAS_REPETIDO) ultima += m else tandas += mutableListOf(m)
        }
        return tandas
    }

    // ---- Recibo más caro ----

    /** Un recibo de precio fijo (una suscripción, una cuota) avisa en cuanto sube esto y este tanto por ciento. */
    val SUBIDA_FIJA = Dinero(100)
    const val POR_CIENTO_FIJA = 5L

    /** Uno que varía cada vez (la luz) tiene que subir esto y este tanto por ciento sobre la mediana de los anteriores. */
    val SUBIDA_VARIABLE = Dinero(500)
    const val POR_CIENTO_VARIABLE = 25L

    /** Cobros anteriores que se miran para saber si un recibo tiene precio fijo. */
    const val ANTERIORES = 3

    /**
     * Recibos más caros: de los que se repiten y han llegado en su mes ([llegados], de «Próximos cargos»), los que son
     * movimientos elegibles y cuestan más que antes.
     *
     * - **Precio fijo.** Si los cobros anteriores de ese comercio en esa cuenta (hasta [ANTERIORES]) costaron todos lo
     *   mismo, antes es ese precio, y avisa desde [SUBIDA_FIJA] y [POR_CIENTO_FIJA] % más: una suscripción que sube un
     *   euro es noticia. El mes siguiente, con el precio nuevo, ya no es fijo y no vuelve a avisar.
     * - **Precio que varía.** Antes es la mediana de los tres anteriores de su serie, y avisa desde [SUBIDA_VARIABLE] y
     *   [POR_CIENTO_VARIABLE] % más: la luz de cada mes no es noticia.
     *
     * Los recibos sin concepto no avisan: solo hacen serie con el mismo importe exacto. Un recibo devuelto tampoco.
     */
    fun recibosMasCaros(elegibles: List<Movimiento>, movimientos: List<Movimiento>, llegados: List<ReciboLlegado>): List<ReciboMasCaro> {
        val conDevolucion = devuelto(movimientos).keys
        return llegados.filter { it.serie.clase == ClasePrevisto.CARGO && it.serie.clave.isNotEmpty() }.mapNotNull { r ->
            val serie = r.serie
            val m = elegibles.firstOrNull {
                it.cuentaId == serie.cuentaId && it.fecha == r.fecha && -it.importe == r.importe && claveComercio(it) == serie.clave
            } ?: return@mapNotNull null
            if (!AvisosInteligentes.esGasto(m) || (m.cuentaId to m.id) in conDevolucion) return@mapNotNull null
            val anteriores = movimientos.asSequence()
                .filter { it.cuentaId == m.cuentaId && AvisosInteligentes.esGasto(it) && claveComercio(it) == serie.clave }
                .filter { it.fecha < m.fecha || (it.fecha == m.fecha && it.id < m.id) }
                .sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id })
                .toList().takeLast(ANTERIORES).map { -it.importe }
            val fijo = anteriores.size >= 2 && anteriores.distinct().size == 1
            val antes = (if (fijo) anteriores.last() else r.habitual) ?: return@mapNotNull null
            val (minimo, porCiento) = if (fijo) SUBIDA_FIJA to POR_CIENTO_FIJA else SUBIDA_VARIABLE to POR_CIENTO_VARIABLE
            val subida = r.importe - antes
            if (subida < minimo || subida.centimos * 100 < antes.centimos * porCiento) return@mapNotNull null
            ReciboMasCaro(serie.cuentaId, r.fecha, Comercios.texto(m), serie.categoria, r.importe, antes, !fijo, serie.clave)
        }
    }

    // ---- Saldo en negativo ----

    /** Un segundo aviso en el mes solo si el saldo más bajo baja al menos esto más… */
    val EMPEORA_MINIMO = Dinero(10_000)

    /**
     * Cuentas de [cuentasDeInteres] que, con lo que falta por llegar ([calendario], de «Próximos cargos»), acabarían
     * algún día en negativo: hasta fin de mes o, si la próxima nómina ([Calendario.nomina], de cualquier cuenta) llega
     * pasado este mes, hasta el día antes. El aviso es del mes de su primer día en negativo y [avisados] dice lo que ya
     * se avisó en cada mes: uno por cuenta y mes y, si el saldo más bajo empeora mucho ([empeoraMucho]), otro, y ya
     * ninguno más ese mes. Lo avisado a final de mes de un día del mes siguiente no se repite al empezar ese mes.
     *
     * La previsión se hace sin los planes de inversión: sus ejecuciones suelen pagarse con un adeudo desde otra cuenta
     * que llega el mismo día, y avisar cada semana de un negativo que no llega a pasar sería ruido.
     */
    fun saldosHastaLaNomina(
        calendario: Calendario,
        cuentasDeInteres: Set<String>,
        avisados: Map<YearMonth, Map<String, SaldoAvisado>>,
    ): List<SaldoEnNegativo> {
        val hoy = calendario.hoy
        val finDeMes = YearMonth.from(hoy).atEndOfMonth()
        val nomina = calendario.nomina?.fecha?.takeIf { it.isAfter(finDeMes.plusDays(1)) }
        val hasta = nomina?.minusDays(1) ?: finDeMes
        return calendario.saldosHasta(hasta)
            .filter { it.cuentaId in cuentasDeInteres && it.primerDiaEnNegativo != null }
            .sortedWith(compareBy<SaldoPrevisto> { it.primerDiaEnNegativo }.thenBy { it.minimo })
            .mapNotNull { s ->
                val dia = s.primerDiaEnNegativo ?: return@mapNotNull null
                val mes = YearMonth.from(dia)
                val antes = avisados[mes]?.get(s.cuentaId)
                when {
                    antes == null -> SaldoEnNegativo(s.cuentaId, mes, dia, s.minimo, s.hoy, nomina = nomina)
                    !antes.peorAvisado && empeoraMucho(antes.minimo, s.minimo) ->
                        SaldoEnNegativo(s.cuentaId, mes, dia, s.minimo, s.hoy, antes = antes.minimo, nomina = nomina)
                    else -> null
                }
            }
    }

    /** …y queda al menos el doble de negativo que el que se avisó: de -50 € a -150 €, de -500 € a -1.000 €. */
    fun empeoraMucho(antes: Dinero, ahora: Dinero): Boolean {
        val margen = maxOf(EMPEORA_MINIMO, if (antes.esNegativo) -antes else antes)
        return ahora <= antes - margen
    }

    // ---- Presupuestos ----

    /**
     * Presupuestos del mes de [vista] que llegan al [PresupuestoAlcanzado.AL_LIMITE] % o pasan del límite (lo gastado
     * es mayor que el límite, en céntimos exactos). Un aviso por presupuesto, mes y umbral; el de pasar del límite deja
     * dicho el otro.
     */
    fun presupuestos(progresos: List<ProgresoPresupuesto>, vista: Vista, mes: YearMonth, hoy: LocalDate): List<PresupuestoAlcanzado> =
        progresos.mapNotNull { p ->
            val umbral = when {
                p.pasado -> PresupuestoAlcanzado.SUPERADO
                p.porcentaje >= PresupuestoAlcanzado.AL_LIMITE -> PresupuestoAlcanzado.AL_LIMITE
                else -> return@mapNotNull null
            }
            PresupuestoAlcanzado(vista, p.categoria, mes, umbral, p.gastado, p.limite, p.porcentaje, hoy)
        }

    // ---- Nómina ----

    /** Los ingresos elegibles con la categoría nómina. */
    fun nominas(elegibles: List<Movimiento>): List<NominaRecibida> =
        elegibles.filter { it.categoria == Categoria.NOMINA && it.importe.centimos > 0 }
            .map { NominaRecibida(it.cuentaId, it.fecha, Comercios.texto(it), it.importe) }

    // ---- Comercios y devoluciones ----

    /** Lo devuelto de cada gasto (por su cuenta e id), según las devoluciones ya emparejadas ([Devoluciones.gastoDe]). */
    fun devuelto(movimientos: List<Movimiento>): Map<Pair<String, String>, Dinero> {
        val mapa = HashMap<Pair<String, String>, Dinero>()
        for (m in movimientos) {
            if (!Devoluciones.esDevolucion(m)) continue
            val gasto = Devoluciones.gastoDe(m) ?: continue
            mapa[gasto] = (mapa[gasto] ?: Dinero.CERO) + m.importe
        }
        return mapa
    }

    /** La clave del comercio de un movimiento ([Comercios.clave]); vacía si su texto no da para una. */
    fun claveComercio(m: Movimiento): String = Comercios.clave(Comercios.texto(m))

    /** Lo que identifica a quien cobra: la clave de su comercio o, si no da para una, su texto sin mayúsculas ni tildes. */
    fun textoDe(m: Movimiento): String = claveComercio(m).ifEmpty { Texto.normalizar(Comercios.texto(m)) }

    private fun Movimiento.descripcionOContraparte(): String = Comercios.texto(this)
}
