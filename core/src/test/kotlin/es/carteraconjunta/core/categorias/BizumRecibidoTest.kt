package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.busqueda.Buscador
import es.carteraconjunta.core.busqueda.TipoMovimiento
import es.carteraconjunta.core.categorias.Datos.CUENTAS
import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.TR_P1
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/** Un Bizum que entra es una devolución, no un ingreso. Cifras hechas a mano con datos inventados. */
class BizumRecibidoTest {

    private val octubre = YearMonth.parse("2026-10")

    private fun categorizar(vararg movimientos: Movimiento) =
        Categorizador.aplicar(movimientos.toList(), CUENTAS, emptyList(), ReglasIniciales.reglas)

    /** Un mes con una cena a medias, la compra de la semana y Bizum que van y vienen. */
    private val mes = categorizar(
        mov("cena", IBERCAJA, "2026-10-01", -6_000, "PAGO MOVIL EN RESTAURANTE CASA PASCUAL"),
        mov("ana", IBERCAJA, "2026-10-02", 2_000, "BIZUM DE ANA GIL"),
        mov("luis", IBERCAJA, "2026-10-02", 2_000, "BIZUM DE LUIS PEREZ"),
        mov("a-maria", IBERCAJA, "2026-10-04", -1_500, "BIZUM A MARIA GIL"),
        mov("compra", IBERCAJA, "2026-10-05", -8_000, "COMPRA TARJ. 5402XXXX MERCADONA ZARAGOZA 05/10"),
        mov("pedro", IBERCAJA, "2026-10-06", 2_500, "BIZUM DE PEDRO RUIZ"),
        mov("ana-cena", IBERCAJA, "2026-10-07", 800, "BIZUM DE ANA GIL CENA JUEVES"),
        mov("de-maria", IBERCAJA, "2026-10-08", 1_500, "BIZUM DE MARIA GIL"),
        mov("transferencia", IBERCAJA, "2026-10-09", 500, "TRANSFERENCIA DE ANA"),
        mov("a-luis", IBERCAJA, "2026-10-09", -1_200, "BIZUM A LUIS PEREZ"),
    ).associateBy { it.id }

    @Test
    fun `cada bizum que entra resta del gasto al que devuelve`() {
        // Los dos primeros, de la cena del día anterior.
        assertEquals(Categoria.RESTAURANTES, mes.getValue("ana").categoria)
        assertEquals(IBERCAJA.id to "cena", Devoluciones.gastoDe(mes.getValue("ana")))
        assertEquals(IBERCAJA.id to "cena", Devoluciones.gastoDe(mes.getValue("luis")))
        // De la cena ya solo quedan 20 € por devolver: el de Pedro (25 €) va a la compra, que es más reciente y le cabe.
        assertEquals(Categoria.SUPERMERCADO, mes.getValue("pedro").categoria)
        assertEquals(IBERCAJA.id to "compra", Devoluciones.gastoDe(mes.getValue("pedro")))
        // El concepto manda: «CENA» es de restaurantes.
        assertEquals(Categoria.RESTAURANTES, mes.getValue("ana-cena").categoria)
        assertEquals(OrigenCategoria.REGLA, mes.getValue("ana-cena").origenCategoria)
        // María devuelve el Bizum que le mandasteis: la devolución de siempre, del mismo comercio e importe.
        assertEquals(Categoria.BIZUM, mes.getValue("de-maria").categoria)
        assertEquals(IBERCAJA.id to "a-maria", Devoluciones.gastoDe(mes.getValue("de-maria")))
        // Todos son devoluciones; los Bizum que salen siguen siendo gastos.
        for (id in listOf("ana", "luis", "pedro", "ana-cena", "de-maria")) assertTrue(id, Devoluciones.esDevolucion(mes.getValue(id)))
        assertEquals(Categoria.BIZUM, mes.getValue("a-maria").categoria)
        assertEquals(Categoria.BIZUM, mes.getValue("a-luis").categoria)
        assertFalse(Devoluciones.esDevolucion(mes.getValue("a-luis")))
    }

    @Test
    fun `los totales del mes, hechos a mano`() {
        val t = Totales.delMes(mes.values.toList(), CUENTAS, Vista.CONJUNTA, octubre)
        // Restaurantes: 60 − 20 − 20 − 8 = 12. Supermercado: 80 − 25 = 55. Bizum: 15 + 12 − 15 = 12.
        assertEquals(Dinero(1_200), t.gastosPorCategoria[Categoria.RESTAURANTES])
        assertEquals(Dinero(5_500), t.gastosPorCategoria[Categoria.SUPERMERCADO])
        assertEquals(Dinero(1_200), t.gastosPorCategoria[Categoria.BIZUM])
        assertEquals(Dinero(7_900), t.gastos)
        // Solo la transferencia es un ingreso: ningún Bizum.
        assertEquals(Dinero(500), t.ingresos)
        assertEquals(mapOf(Categoria.OTROS_INGRESOS to Dinero(500)), t.ingresosPorCategoria)
        assertEquals(Dinero(-7_400), t.ahorro)
        // La vista total y el buscador cuentan lo mismo.
        assertEquals(t, Totales.delMes(mes.values.toList(), CUENTAS, Vista.TOTAL, octubre))
        val buscador = Buscador.totales(mes.values.toList())
        assertEquals(t.ingresos, buscador.ingresos)
        assertEquals(t.gastos, buscador.gastos)
        assertEquals(t.ahorro, buscador.neto)
        assertEquals(TipoMovimiento.GASTO, TipoMovimiento.de(mes.getValue("ana")))
    }

    @Test
    fun `si se devuelve mas de lo gastado en el mes, lo que sobra es ingreso de esa categoria y nada queda en negativo`() {
        val r = categorizar(
            mov("cena", IBERCAJA, "2026-09-30", -6_000, "PAGO MOVIL EN RESTAURANTE CASA PASCUAL"),
            mov("ana", IBERCAJA, "2026-10-01", 3_000, "BIZUM DE ANA GIL"),
        )
        assertEquals(Categoria.RESTAURANTES, r[1].categoria)
        val oct = Totales.delMes(r, CUENTAS, Vista.TOTAL, octubre)
        assertEquals(Dinero.CERO, oct.gastos)
        assertEquals(mapOf(Categoria.RESTAURANTES to Dinero(3_000)), oct.ingresosPorCategoria)
        // Mirando los dos meses juntos (el buscador), la cena costó 30 €.
        val juntos = Buscador.totales(r)
        assertEquals(Dinero(3_000), juntos.gastos)
        assertEquals(Dinero.CERO, juntos.ingresos)
    }

    @Test
    fun `sin gasto al que devolver resta de Bizum`() {
        val r = categorizar(
            mov("a-luis", IBERCAJA, "2026-10-01", -4_000, "BIZUM A LUIS PEREZ REGALO"),
            mov("efectivo", IBERCAJA, "2026-10-02", -10_000, "REINTEGRO CAJERO IBERCAJA"),
            mov("ana", IBERCAJA, "2026-10-03", 1_000, "BIZUM DE ANA GIL"),
        ).associateBy { it.id }
        // Del regalo (regalos y donaciones) sí podría ser, pero del efectivo no: nadie devuelve su parte de una retirada.
        assertEquals(Categoria.REGALOS, r.getValue("ana").categoria)
        val solo = categorizar(mov("ana", IBERCAJA, "2026-10-03", 1_000, "BIZUM DE ANA GIL")).single()
        assertEquals(Categoria.BIZUM, solo.categoria)
        assertTrue(Devoluciones.esDevolucion(solo))
        assertNull(Devoluciones.gastoDe(solo))
        assertEquals(Motivo.PorBizum(null), Motivos.de(solo, listOf(solo), CUENTAS, emptyList(), ReglasIniciales.reglas))
    }

    @Test
    fun `primero el gasto que se paga a partes iguales, aunque no sea el mas reciente ni el mayor`() {
        val r = categorizar(
            mov("bar", IBERCAJA, "2026-10-09", -4_000, "PAGO MOVIL EN BAR LA ESQUINA"),
            mov("compra", IBERCAJA, "2026-10-10", -7_167, "COMPRA TARJ. MERCADONA ZARAGOZA"),
            mov("marta", IBERCAJA, "2026-10-10", 2_000, "BIZUM DE MARTA GIL"),
        ).associateBy { it.id }
        // 40 € son 20 € cada uno: es la parte de Marta del bar.
        assertEquals(IBERCAJA.id to "bar", Devoluciones.gastoDe(r.getValue("marta")))
        assertEquals(Categoria.RESTAURANTES, r.getValue("marta").categoria)
        assertEquals(Motivo.PorBizum(r.getValue("bar")), Motivos.de(r.getValue("marta"), r.values.toList(), CUENTAS, emptyList(), ReglasIniciales.reglas))
    }

    @Test
    fun `solo gastos de la misma cuenta y de la semana anterior`() {
        val r = categorizar(
            mov("tr", TR_P1, "2026-10-02", -9_000).copy(mcc = "5812"),
            mov("viejo", IBERCAJA, "2026-09-20", -9_000, "PAGO MOVIL EN RESTAURANTE CASA PASCUAL"),
            mov("ana", IBERCAJA, "2026-10-03", 3_000, "BIZUM DE ANA GIL"),
        ).associateBy { it.id }
        assertEquals(Categoria.BIZUM, r.getValue("ana").categoria)
    }

    @Test
    fun `un bizum no es la otra pata de un traspaso que no es un bizum`() {
        val r = categorizar(
            mov("tr", TR_P1, "2026-10-02", -2_000),
            mov("ana", IBERCAJA, "2026-10-02", 2_000, "BIZUM DE ANA GIL"),
        ).associateBy { it.id }
        assertEquals(Categoria.BIZUM, r.getValue("ana").categoria)
        assertTrue(Devoluciones.esDevolucion(r.getValue("ana")))
    }

    @Test
    fun `lo que el banco dice que es un bizum tambien cuenta`() {
        val m = mov("ana", IBERCAJA, "2026-10-03", 1_000, "ANA GIL").copy(codigoBanco = "RCDT: Bizum recibido")
        assertTrue(BizumRecibido.esRecibido(m))
        assertTrue(Devoluciones.esDevolucion(categorizar(m).single()))
    }

    @Test
    fun `una palabra de ingresos lo deja como ingreso y lo puesto a mano manda`() {
        val nomina = categorizar(mov("n", IBERCAJA, "2026-10-03", 30_000, "BIZUM DE TALLERES PEPE NOMINA")).single()
        assertEquals(Categoria.NOMINA, nomina.categoria)
        assertFalse(Devoluciones.esDevolucion(nomina))
        // A mano en restaurantes: también es una devolución y resta.
        val aMano = mov("m", IBERCAJA, "2026-10-03", 1_000, "BIZUM DE ANA GIL", categoria = Categoria.RESTAURANTES, origen = OrigenCategoria.MANUAL)
        val cena = mov("cena", IBERCAJA, "2026-10-01", -6_000, "RESTAURANTE CASA PASCUAL")
        val r = categorizar(cena, aMano)
        assertEquals(aMano, r[1])
        val t = Totales.delMes(r, CUENTAS, Vista.TOTAL, octubre)
        assertEquals(Dinero(5_000), t.gastos)
        assertEquals(Dinero.CERO, t.ingresos)
    }

    @Test
    fun `aplicar dos veces da lo mismo, en cualquier orden`() {
        val todos = mes.values.toList()
        assertEquals(todos, Categorizador.aplicar(todos, CUENTAS, emptyList(), ReglasIniciales.reglas))
        assertEquals(
            todos.sortedBy { it.id },
            Categorizador.aplicar(todos.reversed(), CUENTAS, emptyList(), ReglasIniciales.reglas).sortedBy { it.id },
        )
    }
}
