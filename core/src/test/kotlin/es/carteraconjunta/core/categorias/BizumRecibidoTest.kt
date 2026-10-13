package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.Desglose
import es.carteraconjunta.core.analisis.ResumenAnual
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
import es.carteraconjunta.core.suma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Todo Bizum va a Bizum, y el que entra es una devolución que resta de lo gastado, nunca un ingreso. Cifras hechas a mano
 * con datos inventados.
 */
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
    fun `todo bizum va a Bizum, entre o salga`() {
        // Los que entran son devoluciones sin gasto conocido: ni la cena del día antes, ni el Bizum que le mandasteis a
        // María, ni la palabra «CENA» del concepto los sacan de Bizum.
        for (id in listOf("ana", "luis", "pedro", "ana-cena", "de-maria")) {
            val m = mes.getValue(id)
            assertEquals(id, Categoria.BIZUM, m.categoria)
            assertEquals(id, OrigenCategoria.AUTO, m.origenCategoria)
            assertEquals(id, Devoluciones.parId(null), m.parId)
            assertNull(id, Devoluciones.gastoDe(m))
            assertTrue(id, Devoluciones.esDevolucion(m))
        }
        // Los que salen son gastos de Bizum.
        for (id in listOf("a-maria", "a-luis")) {
            assertEquals(id, Categoria.BIZUM, mes.getValue(id).categoria)
            assertNull(id, mes.getValue(id).parId)
            assertFalse(id, Devoluciones.esDevolucion(mes.getValue(id)))
        }
        // Los demás, como siempre.
        assertEquals(Categoria.RESTAURANTES, mes.getValue("cena").categoria)
        assertEquals(Categoria.SUPERMERCADO, mes.getValue("compra").categoria)
        assertEquals(Categoria.OTROS_INGRESOS, mes.getValue("transferencia").categoria)
    }

    @Test
    fun `los totales del mes, hechos a mano`() {
        val t = Totales.delMes(mes.values.toList(), CUENTAS, Vista.CONJUNTA, octubre)
        // Bizum: entran 20 + 20 + 25 + 8 + 15 = 88 y salen 15 + 12 = 27. Los 27 de Bizum quedan a cero y los 61 que
        // sobran restan del total (60 de la cena + 80 de la compra = 140), sin salir de ninguna categoría.
        assertEquals(mapOf(Categoria.SUPERMERCADO to Dinero(8_000), Categoria.RESTAURANTES to Dinero(6_000)), t.gastosPorCategoria)
        assertEquals(Dinero(6_100), t.bizumSinGasto)
        assertEquals(Dinero(7_900), t.gastos)
        assertEquals(t.gastosPorCategoria.values.suma() - t.bizumSinGasto, t.gastos)
        assertEquals(t.gastosPorCategoria.values.suma(), t.gastosDeCategorias)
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
    fun `con mas bizum recibido que enviado, bizum no sale en los ingresos y el desglose cuadra`() {
        val d = Desglose.delMes(mes.values.toList(), CUENTAS, Vista.TOTAL, octubre)
        assertFalse(Categoria.BIZUM in d.totales.ingresosPorCategoria)
        assertEquals(Dinero.CERO, d.devueltoComoIngreso)
        // Todo lo recibido por Bizum resta de los gastos: 27 de Bizum y 61 del total.
        assertEquals(Dinero(8_800), d.devuelto)
        assertEquals(Dinero(8_800), d.devueltoDeGastos)
        assertEquals(d.totales.gastos, d.gastosSinDevoluciones - d.devueltoDeGastos)
        assertEquals(d.totales.ingresos, d.ingresosDeEntradas + d.devueltoComoIngreso)
    }

    @Test
    fun `el peso de cada categoria es sobre lo que suman las categorias`() {
        val t = Totales.delMes(mes.values.toList(), CUENTAS, Vista.TOTAL, octubre)
        val resumen = Analisis.resumen(mapOf(octubre to t), octubre, octubre)
        // 80 de 140 y 60 de 140, aunque los gastos del mes sean 79: los 61 de Bizum no salen de ninguna categoría.
        assertEquals(listOf(BigDecimal("57.1"), BigDecimal("42.9")), resumen.categorias.map { it.peso })
        val ano = ResumenAnual.calcular(mes.values.toList(), CUENTAS, Vista.TOTAL, 2026, LocalDate.parse("2026-10-13"))
        assertEquals(Dinero(7_900), ano.gastos)
        assertEquals(listOf(BigDecimal("57.1"), BigDecimal("42.9")), ano.categorias.map { it.peso })
    }

    @Test
    fun `si lo recibido por bizum pasa de todo lo gastado en el mes, solo ese resto es ingreso`() {
        val r = categorizar(
            mov("compra", IBERCAJA, "2026-10-01", -5_000, "COMPRA TARJ. MERCADONA ZARAGOZA"),
            mov("ana", IBERCAJA, "2026-10-02", 3_000, "BIZUM DE ANA GIL"),
            mov("luis", IBERCAJA, "2026-10-03", 4_000, "BIZUM DE LUIS PEREZ"),
        )
        val t = Totales.delMes(r, CUENTAS, Vista.TOTAL, octubre)
        // 70 recibidos y 50 gastados: los gastos quedan a cero y los 20 que sobran son ingreso de Bizum.
        assertEquals(Dinero.CERO, t.gastos)
        assertEquals(Dinero(5_000), t.bizumSinGasto)
        assertEquals(mapOf(Categoria.SUPERMERCADO to Dinero(5_000)), t.gastosPorCategoria)
        assertEquals(mapOf(Categoria.BIZUM to Dinero(2_000)), t.ingresosPorCategoria)
        val d = Desglose.delMes(r, CUENTAS, Vista.TOTAL, octubre)
        assertEquals(Dinero(5_000), d.devueltoDeGastos)
        assertEquals(Dinero(2_000), d.devueltoComoIngreso)
        // Solo con un Bizum que entra y nada gastado, todo es ese resto.
        val solo = Totales.delMes(listOf(r[1]), CUENTAS, Vista.TOTAL, octubre)
        assertEquals(Dinero.CERO, solo.gastos)
        assertEquals(Dinero.CERO, solo.bizumSinGasto)
        assertEquals(mapOf(Categoria.BIZUM to Dinero(3_000)), solo.ingresosPorCategoria)
    }

    @Test
    fun `lo que sobra de otras devoluciones sigue siendo ingreso de su categoria`() {
        val r = categorizar(
            mov("zapatos", IBERCAJA, "2026-09-30", -6_000, "COMPRA TARJ. ZARA ZARAGOZA"),
            mov("devolucion", IBERCAJA, "2026-10-01", 6_000, "DEVOLUCION COMPRA TARJ. ZARA ZARAGOZA"),
            mov("compra", IBERCAJA, "2026-10-02", -5_000, "COMPRA TARJ. MERCADONA ZARAGOZA"),
        )
        val t = Totales.delMes(r, CUENTAS, Vista.TOTAL, octubre)
        assertEquals(Dinero(5_000), t.gastos)
        assertEquals(Dinero.CERO, t.bizumSinGasto)
        assertEquals(mapOf(Categoria.ROPA to Dinero(6_000)), t.ingresosPorCategoria)
    }

    @Test
    fun `un bizum con una palabra clave de gasto o de ingresos va a Bizum`() {
        val r = categorizar(
            mov("a-maria", IBERCAJA, "2026-10-01", -3_000, "BIZUM A MARIA GIL CENA VIERNES"),
            mov("ana", IBERCAJA, "2026-10-02", 1_000, "BIZUM DE ANA GIL CENA"),
            mov("nomina", IBERCAJA, "2026-10-03", 30_000, "BIZUM DE TALLERES PEPE NOMINA"),
        ).associateBy { it.id }
        assertEquals(Categoria.BIZUM, r.getValue("a-maria").categoria)
        assertFalse(Devoluciones.esDevolucion(r.getValue("a-maria")))
        assertEquals(Categoria.BIZUM, r.getValue("ana").categoria)
        assertTrue(Devoluciones.esDevolucion(r.getValue("ana")))
        assertEquals(Categoria.BIZUM, r.getValue("nomina").categoria)
        assertTrue(Devoluciones.esDevolucion(r.getValue("nomina")))
        for (m in r.values) {
            assertEquals(Motivo.PorBizum, Motivos.de(m, r.values.toList(), CUENTAS, emptyList(), ReglasIniciales.reglas))
        }
    }

    @Test
    fun `un bizum que devuelve un gasto del mismo comercio va a Bizum y deja el gasto para su devolucion`() {
        val r = categorizar(
            mov("cena", IBERCAJA, "2026-10-01", -6_000, "PAGO MOVIL EN CASA PASCUAL"),
            mov("bizum", IBERCAJA, "2026-10-02", 6_000, "BIZUM DE CASA PASCUAL"),
            mov("devolucion", IBERCAJA, "2026-10-03", 6_000, "DEVOLUCION PAGO MOVIL EN CASA PASCUAL"),
        ).associateBy { it.id }
        assertEquals(Categoria.BIZUM, r.getValue("bizum").categoria)
        assertNull(Devoluciones.gastoDe(r.getValue("bizum")))
        // La cena sigue libre para la devolución de verdad.
        assertEquals(r.getValue("cena").categoria, r.getValue("devolucion").categoria)
        assertEquals(IBERCAJA.id to "cena", Devoluciones.gastoDe(r.getValue("devolucion")))
    }

    @Test
    fun `un bizum entre vuestras cuentas sigue siendo un traspaso`() {
        val r = categorizar(
            mov("sale", IBERCAJA, "2026-10-02", -3_000, "BIZUM A JORGE CENA"),
            mov("entra", TR_P1, "2026-10-02", 3_000, "BIZUM DE CUENTA CONJUNTA"),
        ).associateBy { it.id }
        assertEquals(Categoria.TRASPASO, r.getValue("sale").categoria)
        assertEquals(Categoria.TRASPASO, r.getValue("entra").categoria)
        assertEquals(r.getValue("sale").parId, r.getValue("entra").parId)
        assertFalse(Devoluciones.esDevolucion(r.getValue("entra")))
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
        val r = categorizar(m).single()
        assertEquals(Categoria.BIZUM, r.categoria)
        assertTrue(Devoluciones.esDevolucion(r))
    }

    @Test
    fun `lo puesto a mano manda`() {
        // A mano en restaurantes: también es una devolución y resta de restaurantes.
        val aMano = mov("m", IBERCAJA, "2026-10-03", 1_000, "BIZUM DE ANA GIL", categoria = Categoria.RESTAURANTES, origen = OrigenCategoria.MANUAL)
        val cena = mov("cena", IBERCAJA, "2026-10-01", -6_000, "RESTAURANTE CASA PASCUAL")
        val r = categorizar(cena, aMano)
        assertEquals(aMano, r[1])
        assertEquals(Motivo.AMano, Motivos.de(r[1], r, CUENTAS, emptyList(), ReglasIniciales.reglas))
        val t = Totales.delMes(r, CUENTAS, Vista.TOTAL, octubre)
        assertEquals(Dinero(5_000), t.gastos)
        assertEquals(mapOf(Categoria.RESTAURANTES to Dinero(5_000)), t.gastosPorCategoria)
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
