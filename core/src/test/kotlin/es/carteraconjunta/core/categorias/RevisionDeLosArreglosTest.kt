package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Datos.TR_P1
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.categorias.Datos.plan
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

/**
 * Lo que encontró la revisión de los arreglos de octubre de 2026 en las categorías. Cuentas, importes y nombres (Ana)
 * inventados.
 */
class RevisionDeLosArreglosTest {

    private val trAna = TR_P1
    private val cuentas = listOf(Datos.IBERCAJA, trAna, Datos.TR_P2)

    /** El plan de Ana de 30 € de los viernes. */
    private val planes = listOf(plan("plan-viernes", Persona.P1, 3_000, inicio = "2026-06-05").copy(diaSemana = 5))

    private fun categorizar(vararg movimientos: Movimiento): Map<String, Movimiento> =
        Categorizador.aplicar(movimientos.toList(), cuentas, planes, ReglasIniciales.reglas).associateBy { it.id }

    @Test
    fun laDevolucionDeUnPagoConTarjetaNoSeLlevaLaEjecucionDeUnPlan() {
        // «Devolución de un pago con tarjeta» (la notificación no dice el comercio) devuelve un gasto de su cuenta del mismo
        // importe. La ejecución del plan del viernes está más cerca que el pago del miércoles, pero no es un gasto: lo
        // devuelto es el pago, y el mes no tiene ni gasto ni ingreso.
        val r = categorizar(
            mov("pago", trAna, "2026-09-30", -3_000),
            mov("plan", trAna, "2026-10-02", -3_000),
            mov("devuelve", trAna, "2026-10-05", 3_000, "Devolución de un pago con tarjeta"),
        )
        assertEquals(Categoria.INVERSION, r.getValue("plan").categoria)
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("pago").categoria)
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("devuelve").categoria)
        assertEquals(Devoluciones.parId(r.getValue("pago")), r.getValue("devuelve").parId)
        val t = Totales.sumar(r.values.toList())
        assertEquals(listOf(Dinero.CERO, Dinero.CERO, Dinero(3_000)), listOf(t.ingresos, t.gastos, t.invertido))
    }

    @Test
    fun sinOtroGastoLaDevolucionDeUnPagoConTarjetaEsDeCompras() {
        // Solo está la ejecución del plan: no es lo devuelto, así que la devolución no encuentra su gasto y es de compras;
        // sin compras en el mes de las que restar, lo devuelto cuenta en compras, no en otros ingresos.
        val r = categorizar(
            mov("plan", trAna, "2026-10-02", -3_000),
            mov("devuelve", trAna, "2026-10-05", 3_000, "Devolución de un pago con tarjeta"),
        )
        assertEquals(Categoria.INVERSION, r.getValue("plan").categoria)
        assertEquals(Categoria.COMPRAS, r.getValue("devuelve").categoria)
        assertEquals(Devoluciones.parId(null), r.getValue("devuelve").parId)
        val t = Totales.delMes(r.values.toList(), cuentas, Vista.P1, YearMonth.of(2026, 10))
        assertEquals(mapOf(Categoria.COMPRAS to Dinero(3_000)), t.ingresosPorCategoria)
    }
}
