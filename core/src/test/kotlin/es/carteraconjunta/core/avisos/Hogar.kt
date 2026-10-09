package es.carteraconjunta.core.avisos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate
import java.time.YearMonth

/** Cuentas, comercios e importes inventados para las pruebas de los avisos inteligentes. */
internal object Hogar {

    /** Miércoles 14 de octubre de 2026. */
    val HOY: LocalDate = LocalDate.parse("2026-10-14")

    val CASA = cuenta("casa", Titular.CONJUNTA, 300_000)
    val ANA = cuenta("ana", Titular.P1, 200_000)
    val BROKER = cuenta("broker", Titular.P2, 50_000, banco = "Trade Republic")
    val CUENTAS = listOf(CASA, ANA, BROKER)
    val TODAS: Set<String> = CUENTAS.map { it.id }.toSet()

    /** Los seis meses antes del de [HOY]: lo que dice lo que es normal. */
    val ANTERIORES: List<YearMonth> = (6L downTo 1L).map { YearMonth.from(HOY).minusMonths(it) }

    fun cuenta(id: String, titular: Titular, saldo: Long?, banco: String = "Banco Inventado", fechaSaldo: LocalDate? = HOY) = Cuenta(
        id, banco, "ES", "Cuenta $id", null, "EUR", titular, Persona.P1, null, saldo?.let(::Dinero),
        fechaSaldo, null, EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    private var n = 0

    /** Un movimiento con su categoría ya puesta; sin decirla, la de lo que no tiene regla. */
    fun mov(
        cuenta: Cuenta,
        fecha: LocalDate,
        centimos: Long,
        texto: String,
        categoria: Categoria? = if (centimos < 0) Categoria.OTROS_GASTOS else Categoria.OTROS_INGRESOS,
        par: String? = null,
    ) = Movimiento(cuenta.id, "m${n++}", fecha, Dinero(centimos), texto, null, OrigenMovimiento.BANCO, categoria, null, par)

    /** Hace [dias] días. */
    fun hace(dias: Long): LocalDate = HOY.minusDays(dias)

    /** Un movimiento igual el día [dia] de cada mes de [meses]. */
    fun cadaMes(cuenta: Cuenta, meses: List<YearMonth>, dia: Int, centimos: Long, texto: String, categoria: Categoria): List<Movimiento> =
        meses.map { mov(cuenta, it.atDay(dia), centimos, texto, categoria) }

    /**
     * La compra de cada semana en el supermercado, los días 3, 10, 17 y 24 de cada mes de [meses], entre 40 y 49 €: lo
     * normal ahí es unos 44 €.
     */
    fun compraDeLaSemana(meses: List<YearMonth> = ANTERIORES, cuenta: Cuenta = CASA): List<Movimiento> =
        meses.flatMapIndexed { i, mes ->
            listOf(3, 10, 17, 24).mapIndexed { j, dia ->
                mov(cuenta, mes.atDay(dia), -(4_000L + ((i * 7 + j * 3) % 10) * 100), "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA", Categoria.SUPERMERCADO)
            }
        }

    /** Lo que mira una revisión de [HOY] con todo encendido y todas las cuentas. */
    fun datos(
        nuevos: List<Movimiento>,
        antes: List<Movimiento> = emptyList(),
        activos: Set<TipoInteligente> = TipoInteligente.entries.toSet(),
        cuentasDeInteres: Set<String> = TODAS,
        vistasDeInteres: Set<Vista> = Vista.entries.toSet(),
        cuentas: List<Cuenta> = CUENTAS,
        hoy: LocalDate = HOY,
        saldosAvisados: Map<String, SaldoAvisado> = emptyMap(),
        presupuestos: List<es.carteraconjunta.core.presupuestos.Presupuesto> = emptyList(),
    ) = DatosRevision(
        hoy = hoy,
        nuevos = nuevos,
        movimientos = antes + nuevos,
        cuentas = cuentas,
        presupuestos = presupuestos,
        cuentasDeInteres = cuentasDeInteres,
        vistasDeInteres = vistasDeInteres,
        activos = activos,
        saldosAvisados = saldosAvisados,
    )
}
