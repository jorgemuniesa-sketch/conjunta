package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Datos.CUENTAS
import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.TR_P1
import es.carteraconjunta.core.categorias.Datos.TR_P2
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.categorias.Datos.plan
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/** Una entrada que devuelve un gasto lleva su categoría y lo resta. Datos inventados. */
class DevolucionesTest {

    private fun categorizar(vararg movimientos: Movimiento, planes: List<Plan> = emptyList()) =
        Categorizador.aplicar(movimientos.toList(), CUENTAS, planes, ReglasIniciales.reglas).associateBy { it.id }

    private val septiembre = YearMonth.parse("2026-09")

    @Test
    fun `una entrada del mismo comercio e importe que un gasto lo devuelve`() {
        val r = categorizar(
            mov("compra", IBERCAJA, "2026-09-05", -4_999, "COMPRA TARJ. 1234 ZARA GRAN VIA"),
            mov("vuelve", IBERCAJA, "2026-09-12", 4_999, "TARJ. 1234 ZARA GRAN VIA"),
        )
        val vuelve = r.getValue("vuelve")
        assertEquals(Categoria.ROPA, vuelve.categoria)
        assertEquals(OrigenCategoria.AUTO, vuelve.origenCategoria)
        assertTrue(Devoluciones.esDevolucion(vuelve))
        assertEquals(IBERCAJA.id to "compra", Devoluciones.gastoDe(vuelve))
        // No es un ingreso, y el gasto del mes queda en nada.
        val t = Totales.delMes(r.values.toList(), CUENTAS, Vista.TOTAL, septiembre)
        assertEquals(Dinero.CERO, t.ingresos)
        assertEquals(Dinero.CERO, t.gastos)
        assertEquals(emptyMap<Categoria, Dinero>(), t.gastosPorCategoria)
    }

    @Test
    fun `una devolucion parcial solo si dice que lo es`() {
        val r = categorizar(
            mov("compra", IBERCAJA, "2026-09-05", -8_000, "COMPRA TARJ. ZARA GRAN VIA"),
            mov("parcial", IBERCAJA, "2026-09-12", 2_500, "DEVOLUCION COMPRA TARJ. ZARA GRAN VIA"),
            mov("otra", IBERCAJA, "2026-09-05", -3_000, "PAGO MERCERIA LA AGUJA"),
            mov("sin-decirlo", IBERCAJA, "2026-09-12", 1_000, "ABONO MERCERIA LA AGUJA"),
        )
        assertEquals(Categoria.ROPA, r.getValue("parcial").categoria)
        assertTrue(Devoluciones.esDevolucion(r.getValue("parcial")))
        assertFalse(Devoluciones.esDevolucion(r.getValue("sin-decirlo")))
        assertEquals(Categoria.OTROS_INGRESOS, r.getValue("sin-decirlo").categoria)
        val t = Totales.delMes(r.values.toList(), CUENTAS, Vista.TOTAL, septiembre)
        assertEquals(Dinero(5_500), t.gastosPorCategoria[Categoria.ROPA])
        assertEquals(Dinero(1_000), t.ingresos)
    }

    @Test
    fun `solo de un gasto anterior de la misma cuenta y de los sesenta dias de antes`() {
        val r = categorizar(
            mov("otra-cuenta", TR_P2, "2026-09-05", -4_999, "ZARA GRAN VIA"),
            mov("despues", IBERCAJA, "2026-09-20", -1_500, "ZARA GRAN VIA"),
            mov("vuelve", IBERCAJA, "2026-09-12", 4_999, "ZARA GRAN VIA"),
            mov("vieja", IBERCAJA, "2026-06-01", -2_000, "LIBRERIA CALAMO"),
            mov("tarde", IBERCAJA, "2026-08-15", 2_000, "LIBRERIA CALAMO"),
            mov("muy-tarde", IBERCAJA, "2026-09-01", 2_000, "LIBRERIA CALAMO"),
        )
        assertFalse(Devoluciones.esDevolucion(r.getValue("vuelve")))
        // Del 1 de junio al 15 de agosto van 75 días: ya no es su devolución.
        assertFalse(Devoluciones.esDevolucion(r.getValue("tarde")))
        assertFalse(Devoluciones.esDevolucion(r.getValue("muy-tarde")))
        val dentro = categorizar(
            mov("vieja", IBERCAJA, "2026-06-01", -2_000, "LIBRERIA CALAMO"),
            mov("a-tiempo", IBERCAJA, "2026-07-31", 2_000, "LIBRERIA CALAMO"),
        )
        assertTrue(Devoluciones.esDevolucion(dentro.getValue("a-tiempo")))
    }

    @Test
    fun `cada gasto se devuelve una vez`() {
        val r = categorizar(
            mov("compra", IBERCAJA, "2026-09-05", -4_999, "ZARA GRAN VIA"),
            mov("primera", IBERCAJA, "2026-09-10", 4_999, "ZARA GRAN VIA"),
            mov("segunda", IBERCAJA, "2026-09-11", 4_999, "ZARA GRAN VIA"),
        )
        assertTrue(Devoluciones.esDevolucion(r.getValue("primera")))
        assertFalse(Devoluciones.esDevolucion(r.getValue("segunda")))
    }

    @Test
    fun `sin texto, el mismo tipo de comercio que da el banco`() {
        val r = categorizar(
            mov("compra", TR_P1, "2026-09-05", -4_210).copy(mcc = "5411"),
            mov("vuelve", TR_P1, "2026-09-07", 4_210).copy(mcc = "5411"),
            mov("sin-datos", TR_P1, "2026-09-08", 1_000),
            mov("gasto-sin-datos", TR_P1, "2026-09-01", -1_000),
        )
        assertEquals(Categoria.SUPERMERCADO, r.getValue("vuelve").categoria)
        assertTrue(Devoluciones.esDevolucion(r.getValue("vuelve")))
        // Sin texto ni tipo de comercio no se puede saber que es del mismo comercio.
        assertFalse(Devoluciones.esDevolucion(r.getValue("sin-datos")))
        assertEquals(Categoria.OTROS_INGRESOS, r.getValue("sin-datos").categoria)
    }

    @Test
    fun `una devolucion no se empareja como traspaso`() {
        // Ese día salen 49,99 € de la cuenta de Trade Republic: sin la devolución, sería un traspaso.
        val r = categorizar(
            mov("compra", IBERCAJA, "2026-09-05", -4_999, "ZARA GRAN VIA"),
            mov("vuelve", IBERCAJA, "2026-09-12", 4_999, "ZARA GRAN VIA"),
            mov("sale", TR_P1, "2026-09-12", -4_999),
        )
        assertTrue(Devoluciones.esDevolucion(r.getValue("vuelve")))
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("sale").categoria)
        assertNull(r.getValue("sale").parId)
    }

    /**
     * Ida y vuelta entre dos cuentas vuestras con el mismo texto: lo que vuelve a la conjunta no «devuelve» lo que salió
     * de ella dos semanas antes, porque aquello era un traspaso y no un gasto. Las cuatro patas son traspasos y no queda
     * ni un ingreso ni un gasto de más.
     */
    @Test
    fun `lo que vuelve de un traspaso no devuelve el traspaso de ida`() {
        val deAna = Datos.cuenta("cta-ibercaja-ana", "Ibercaja Banco", es.carteraconjunta.core.modelo.Titular.P1)
        val cuentas = CUENTAS + deAna
        val r = Categorizador.aplicar(
            listOf(
                // El banco da como contraparte a quien cobra lo que sale y a quien paga lo que entra: en la conjunta, Ana
                // las dos veces.
                mov("ida-sale", IBERCAJA, "2026-09-01", -50_000, "TRANSFERENCIA EMITIDA", "ANA LOPEZ GARCIA"),
                mov("ida-entra", deAna, "2026-09-01", 50_000, "TRANSFERENCIA RECIBIDA", "ANA Y LUIS CUENTA CASA"),
                mov("vuelta-sale", deAna, "2026-09-15", -50_000, "TRANSFERENCIA EMITIDA", "ANA Y LUIS CUENTA CASA"),
                mov("vuelta-entra", IBERCAJA, "2026-09-15", 50_000, "TRANSFERENCIA RECIBIDA", "ANA LOPEZ GARCIA"),
            ),
            cuentas, emptyList(), ReglasIniciales.reglas,
        ).associateBy { it.id }
        assertEquals(setOf(Categoria.TRASPASO), r.values.map { it.categoria }.toSet())
        assertEquals(r.getValue("ida-sale").parId, r.getValue("ida-entra").parId)
        assertEquals(r.getValue("vuelta-sale").parId, r.getValue("vuelta-entra").parId)
        val t = Totales.delMes(r.values.toList(), cuentas, Vista.TOTAL, septiembre)
        assertEquals(Dinero.CERO, t.ingresos)
        assertEquals(Dinero.CERO, t.gastos)
    }

    @Test
    fun `un traspaso o una inversion no se devuelven`() {
        val delPlan = plan("plan-1", Persona.P1, 5_000)
        val r = categorizar(
            // El mismo tipo de comercio (el de los bancos, que no quita la ejecución a su plan) en las dos.
            mov("ejecucion", TR_P1, "2026-09-07", -5_000).copy(mcc = "6012"),
            mov("vuelve", TR_P1, "2026-09-09", 5_000).copy(mcc = "6012"),
            planes = listOf(delPlan),
        )
        assertEquals(Categoria.INVERSION, r.getValue("ejecucion").categoria)
        assertFalse(Devoluciones.esDevolucion(r.getValue("vuelve")))
    }

    @Test
    fun `lo puesto a mano manda`() {
        val r = categorizar(
            mov("compra", IBERCAJA, "2026-09-05", -4_999, "ZARA GRAN VIA", categoria = Categoria.SALUD, origen = OrigenCategoria.MANUAL),
            mov("vuelve", IBERCAJA, "2026-09-12", 4_999, "ZARA GRAN VIA"),
            mov("otra", IBERCAJA, "2026-09-05", -1_000, "LIBRERIA CALAMO"),
            mov("a-mano", IBERCAJA, "2026-09-12", 1_000, "LIBRERIA CALAMO", categoria = Categoria.NOMINA, origen = OrigenCategoria.MANUAL),
        )
        // La devolución de un gasto puesto a mano lleva esa categoría; una entrada puesta a mano no se toca.
        assertEquals(Categoria.SALUD, r.getValue("vuelve").categoria)
        assertEquals(Categoria.NOMINA, r.getValue("a-mano").categoria)
        assertNull(r.getValue("a-mano").parId)
    }

    @Test
    fun `la que dice que es una devolucion sin su gasto resta si su categoria es de gasto`() {
        val r = categorizar(
            mov("amazon", IBERCAJA, "2026-09-12", 3_000, "DEVOLUCION AMAZON EU"),
            mov("nada", IBERCAJA, "2026-09-12", 2_000, "DEVOLUCION VARIOS"),
            mov("recibo", IBERCAJA, "2026-09-12", 6_120, "IBERDROLA CLIENTES").copy(codigoBanco = "RDDT/ESDD"),
        )
        assertEquals(Categoria.COMPRAS, r.getValue("amazon").categoria)
        assertEquals(OrigenCategoria.REGLA, r.getValue("amazon").origenCategoria)
        assertTrue(Devoluciones.esDevolucion(r.getValue("amazon")))
        assertNull(Devoluciones.gastoDe(r.getValue("amazon")))
        // Un recibo devuelto, según el banco.
        assertTrue(Devoluciones.esDevolucion(r.getValue("recibo")))
        assertEquals(Categoria.SUMINISTROS, r.getValue("recibo").categoria)
        // Otros gastos no dice de qué es: sigue siendo un ingreso.
        assertEquals(Categoria.OTROS_INGRESOS, r.getValue("nada").categoria)
        assertFalse(Devoluciones.esDevolucion(r.getValue("nada")))
    }

    @Test
    fun `devuelta en otro mes resta de ese mes sin dejar nada en negativo`() {
        val r = categorizar(
            mov("compra", IBERCAJA, "2026-08-28", -8_000, "ZARA GRAN VIA"),
            mov("vuelve", IBERCAJA, "2026-09-03", 8_000, "ZARA GRAN VIA"),
            mov("otra", IBERCAJA, "2026-09-10", -3_000, "PRIMARK"),
            mov("nomina", IBERCAJA, "2026-09-28", 200_000, "NOMINA"),
        )
        val t = Totales.delMes(r.values.toList(), CUENTAS, Vista.TOTAL, septiembre)
        // 30 € de compras menos 80 devueltos: compras se queda en nada y los 50 que sobran entran como ingreso de compras.
        assertNull(t.gastosPorCategoria[Categoria.ROPA])
        assertEquals(Dinero.CERO, t.gastos)
        assertEquals(Dinero(5_000), t.ingresosPorCategoria[Categoria.ROPA])
        assertEquals(Dinero(205_000), t.ingresos)
        // El ahorro es lo que de verdad ha cambiado el dinero: 2.000 + 80 - 30.
        assertEquals(Dinero(205_000), t.ahorro)
        // Y agosto sigue con su gasto.
        assertEquals(Dinero(8_000), Totales.delMes(r.values.toList(), CUENTAS, Vista.TOTAL, YearMonth.parse("2026-08")).gastos)
    }

    @Test
    fun `el motivo dice que gasto devuelve, y aplicarlo dos veces da lo mismo`() {
        val movimientos = listOf(
            mov("compra", IBERCAJA, "2026-09-05", -4_999, "ZARA GRAN VIA"),
            mov("vuelve", IBERCAJA, "2026-09-12", 4_999, "ZARA GRAN VIA"),
            mov("amazon", IBERCAJA, "2026-09-12", 3_000, "DEVOLUCION AMAZON EU").copy(mcc = "5999"),
        )
        val primera = Categorizador.aplicar(movimientos, CUENTAS, emptyList(), ReglasIniciales.reglas)
        assertEquals(primera, Categorizador.aplicar(primera, CUENTAS, emptyList(), ReglasIniciales.reglas))
        val vuelve = primera.single { it.id == "vuelve" }
        assertEquals(Motivo.PorDevolucion(primera.single { it.id == "compra" }), Motivos.de(vuelve, primera, CUENTAS, emptyList(), ReglasIniciales.reglas))
        assertEquals(Motivo.PorDevolucion(null), Motivos.de(vuelve, listOf(vuelve), CUENTAS, emptyList(), ReglasIniciales.reglas))
    }
}
