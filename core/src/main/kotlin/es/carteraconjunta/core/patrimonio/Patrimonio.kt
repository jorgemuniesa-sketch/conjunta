package es.carteraconjunta.core.patrimonio

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.SaldoReconstruido
import es.carteraconjunta.core.banco.SerieSaldo
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.Tenencia
import es.carteraconjunta.core.inversiones.Valoracion
import es.carteraconjunta.core.inversiones.ValoracionTotal
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Lo que hace falta para contar el patrimonio de cada día: las cuentas con su saldo, sus movimientos y lo de la cartera.
 *
 * [movimientos] tienen que traer los de las cuentas desde [Patrimonio.leerDesde] (y, si el saldo de una cuenta es de
 * antes, desde la fecha de su saldo); los anteriores no molestan. [primerApunte] es el día del movimiento más antiguo
 * que hay guardado de cada cuenta: desde él se sabe su saldo (ver *Saldo de cada día de una cuenta*).
 */
data class DatosPatrimonio(
    val cuentas: List<Cuenta>,
    val movimientos: List<Movimiento>,
    val primerApunte: Map<String, LocalDate>,
    val partida: List<Participaciones>,
    val compras: List<Compra>,
    val cuadres: List<Cuadre>,
    val precios: HistoricoPrecios,
)

/** De qué es una parte del patrimonio: el efectivo de una cuenta o la cartera de ETF de una persona. */
enum class TipoParte { EFECTIVO, CARTERA }

/**
 * Una parte del patrimonio de una vista: el saldo de una [cuenta] o la cartera de ETF de una [persona] (la de su Trade
 * Republic). [id] la identifica en los puntos de la evolución.
 */
data class Parte(val id: String, val tipo: TipoParte, val cuenta: Cuenta? = null, val persona: Persona? = null) {
    companion object {
        fun de(cuenta: Cuenta) = Parte("cuenta:${cuenta.id}", TipoParte.EFECTIVO, cuenta = cuenta)
        fun cartera(persona: Persona) = Parte("cartera:${persona.id}", TipoParte.CARTERA, persona = persona)
    }
}

/** El patrimonio de una vista al acabar un día, parte a parte. */
data class PuntoPatrimonio(
    val fecha: LocalDate,
    /** Lo de cada parte de la vista, por su [Parte.id]. */
    val porParte: Map<String, Dinero>,
    /** Lo que suman las cuentas. */
    val efectivo: Dinero,
    /** Lo que vale la cartera, con estimaciones. */
    val cartera: Dinero,
    /** Si la cartera incluye participaciones estimadas (compras deducidas de Trade Republic). */
    val estimado: Boolean,
) {
    val total: Dinero get() = efectivo + cartera

    fun de(parte: Parte): Dinero = porParte[parte.id] ?: Dinero.CERO

    fun de(tipo: TipoParte): Dinero = if (tipo == TipoParte.EFECTIVO) efectivo else cartera
}

/**
 * El patrimonio de una vista: el de hoy, el de Inicio, con sus partes, y cómo ha ido semana a semana en el último año,
 * desde que se sabe.
 */
data class PatrimonioDeVista(
    val vista: Vista,
    /** Las cuentas de la vista y la cartera de cada persona que tiene algo, en el orden en que se enseñan. */
    val partes: List<Parte>,
    /** El de ahora: el saldo guardado de cada cuenta (una sin saldo, cero) y la cartera valorada hoy. */
    val hoy: PuntoPatrimonio,
    /** Del más antiguo al de hoy, que es el último. Solo los días de los que se sabe todo; como poco, el de hoy. */
    val evolucion: List<PuntoPatrimonio>,
) {
    /** El primer día del que se sabe el patrimonio, dentro del año que se mira. */
    val desde: PuntoPatrimonio get() = evolucion.first()

    /** Si hay algún día anterior a hoy con el que comparar. */
    val conHistoria: Boolean get() = evolucion.size > 1

    /** Lo que ha cambiado desde [desde] hasta hoy. */
    val cambio: Dinero get() = hoy.total - desde.total
}

/**
 * Vuestro patrimonio (ver *Patrimonio* en docs/PLAN.md): el efectivo de todas las cuentas de una vista más su cartera,
 * hoy y en cada uno de los últimos [SEMANAS] fines de semana, con datos reales. Sin efectos secundarios y sin `Double`.
 *
 * - **Hoy** es lo de Inicio: el saldo guardado de cada cuenta (sin saldo leído, cero) más la cartera valorada hoy
 *   ([Valoracion.valorar], con estimaciones).
 * - **Un día anterior**, el saldo de cada cuenta al acabar ese día rehecho hacia atrás con sus movimientos
 *   ([SaldoReconstruido]) y la cartera valorada ese día con los cierres que había entonces.
 * - **Desde cuándo se sabe.** El saldo de una cuenta, desde su movimiento más antiguo (sin ninguno, solo hoy). La
 *   cartera, desde la fecha de las participaciones de partida de sus personas y desde que lo que se tiene ese día tiene
 *   cierre. Un día del que no se sabe todo no sale: de antes no se dice nada, no se pintan ceros.
 * - Nada se reparte: la conjunta es entera de la vista conjunta (y de la total), cada Trade Republic de su persona.
 */
object Patrimonio {

    /** Semanas hacia atrás que se miran: un año. */
    const val SEMANAS = 52

    /** Vueltas que se dan como mucho para encontrar un día en que todo lo que se tiene tiene cierre. */
    private const val VUELTAS_CIERRES = 8

    /** El día más antiguo que se pinta con [hoy]: desde él hay que leer los movimientos. */
    fun leerDesde(hoy: LocalDate): LocalDate = hoy.minusWeeks(SEMANAS.toLong())

    /** El patrimonio de cada una de [vistas], con su evolución. */
    fun calcular(datos: DatosPatrimonio, hoy: LocalDate, vistas: Collection<Vista> = Vista.entries): Map<Vista, PatrimonioDeVista> {
        val calculo = Calculo(datos, hoy)
        return vistas.associateWith(calculo::deVista)
    }

    /** Las personas cuya cartera cuenta en [vista]. La conjunta no tiene cartera. */
    fun personas(vista: Vista): List<Persona> = when (vista) {
        Vista.P1 -> listOf(Persona.P1)
        Vista.P2 -> listOf(Persona.P2)
        Vista.CONJUNTA -> emptyList()
        Vista.TOTAL -> listOf(Persona.P1, Persona.P2)
    }

    /** Los días que se pintan: hoy y, hacia atrás, uno cada siete días durante [SEMANAS] semanas; del más antiguo a hoy. */
    fun dias(hoy: LocalDate): List<LocalDate> = (SEMANAS downTo 0).map { hoy.minusWeeks(it.toLong()) }

    /** Lo calculado para un día de hoy, con lo que sirve a varias vistas guardado para no repetirlo. */
    private class Calculo(private val datos: DatosPatrimonio, private val hoy: LocalDate) {
        private val valoraciones = HashMap<LocalDate, ValoracionTotal>()
        private val series = HashMap<String, SerieSaldo>()
        private val movimientosPorCuenta = datos.movimientos.groupBy { it.cuentaId }
        private val tenencias by lazy { Tenencia.todas(datos.partida, datos.compras, datos.cuadres) }
        private val primerDia = leerDesde(hoy)

        fun valoracion(fecha: LocalDate): ValoracionTotal = valoraciones.getOrPut(fecha) {
            Valoracion.valorar(fecha, datos.partida, datos.compras, datos.precios, conEstimadas = true, cuadres = datos.cuadres)
        }

        /** Las cuentas de [vista]: primero las conjuntas, luego las de la persona 1 y las de la 2, cada grupo por nombre. */
        private fun cuentas(vista: Vista): List<Cuenta> = datos.cuentas
            .filter { vista.incluye(it.titular) }
            .sortedWith(compareBy<Cuenta>({ ORDEN_TITULAR.indexOf(it.titular) }, { (it.alias ?: it.nombre).lowercase() }, { it.id }))

        private fun primerApunte(cuenta: Cuenta): LocalDate? =
            datos.primerApunte[cuenta.id] ?: movimientosPorCuenta[cuenta.id]?.minOfOrNull { it.fecha }

        /** El saldo de [cuenta] al acabar [dia], anterior a hoy; null si no se sabe. Una cuenta sin saldo leído, cero. */
        private fun saldo(cuenta: Cuenta, dia: LocalDate): Dinero? {
            val saldo = cuenta.saldo ?: return Dinero.CERO
            val serie = series.getOrPut(cuenta.id) {
                val dias = ChronoUnit.DAYS.between(primerDia, hoy).toInt().coerceAtLeast(0)
                SaldoReconstruido.serie(saldo, cuenta.fechaSaldo, movimientosPorCuenta[cuenta.id].orEmpty(), hoy, primerApunte(cuenta), dias)
            }
            return serie.saldoEl(dia)
        }

        /** El primer día (al acabar) del que se sabe el patrimonio de [vista]. */
        private fun conocidoDesde(vista: Vista): LocalDate {
            var desde = LocalDate.MIN
            for (cuenta in cuentas(vista)) {
                if (cuenta.saldo == null) continue
                // Sin ningún movimiento solo se sabe el saldo de hoy.
                desde = maxOf(desde, primerApunte(cuenta)?.takeIf { !it.isAfter(hoy) } ?: return hoy)
            }
            val personas = personas(vista)
            datos.partida.filter { it.persona in personas }.maxOfOrNull { it.aFecha }?.let { desde = maxOf(desde, it) }
            // Lo que se tiene ese día tiene que tener cierre: si no, contaría a coste y el salto al primer cierre no
            // sería de verdad.
            val suyas = tenencias.filter { it.persona in personas }
            repeat(VUELTAS_CIERRES) {
                val primeros = suyas
                    .filter { t -> (t.participacionesEn(desde)?.signum() ?: 0) > 0 && datos.precios.cierreEnOAntes(t.isin, desde) == null }
                    .mapNotNull { datos.precios.primerDia(listOf(it.isin)) }
                desde = primeros.maxOrNull()?.let { maxOf(desde, it) } ?: return desde
            }
            return desde
        }

        private fun partes(vista: Vista): List<Parte> {
            val conCartera = tenencias.map { it.persona }.toSet() + datos.compras.map { it.persona }
            return cuentas(vista).map(Parte::de) + personas(vista).filter { it in conCartera }.map(Parte::cartera)
        }

        /** Lo de [vista] al acabar [dia]; null si de alguna cuenta no se sabe. Hoy, con los saldos guardados. */
        private fun punto(vista: Vista, partes: List<Parte>, dia: LocalDate): PuntoPatrimonio? {
            val ahora = !dia.isBefore(hoy)
            val valoracion = valoracion(dia)
            val porParte = LinkedHashMap<String, Dinero>()
            for (parte in partes) {
                porParte[parte.id] = when (parte.tipo) {
                    TipoParte.EFECTIVO -> {
                        val cuenta = parte.cuenta!!
                        if (ahora) cuenta.saldo ?: Dinero.CERO else saldo(cuenta, dia) ?: return null
                    }
                    TipoParte.CARTERA -> valoracion.de(parte.persona!!).valor
                }
            }
            val efectivo = partes.filter { it.tipo == TipoParte.EFECTIVO }.map { porParte.getValue(it.id) }.suma()
            val cartera = valoracion.vista(vista)
            return PuntoPatrimonio(dia, porParte, efectivo, cartera.valor, cartera.estimada)
        }

        fun deVista(vista: Vista): PatrimonioDeVista {
            val partes = partes(vista)
            val hoyPunto = checkNotNull(punto(vista, partes, hoy))
            val conocido = conocidoDesde(vista)
            val pasados = dias(hoy).dropLast(1).filter { !it.isBefore(conocido) }.mapNotNull { punto(vista, partes, it) }
            return PatrimonioDeVista(vista, partes, hoyPunto, pasados + hoyPunto)
        }
    }

    private val ORDEN_TITULAR = listOf(Titular.CONJUNTA, Titular.P1, Titular.P2)
}
