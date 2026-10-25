package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.Comercios
import es.carteraconjunta.core.analisis.ResumenAnual
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Las mismas cifras en las pantallas de la app: la de una categoría o un comercio ([filtrar]), la lista del mes de
 * Movimientos ([calcularMes]), el análisis del mes y el resumen del año. Con devoluciones del mismo mes y de un mes
 * anterior, un Bizum que entra y textos de Ibercaja y Trade Republic categorizados como lo hace la app. Al estilo de
 * `CoherenciaCifrasTest` de `core`. Ana y Luis y sus cuentas son inventados.
 */
class CoherenciaPantallasTest {

    private fun cuenta(id: String, titular: Titular, iban: String, banco: String) = Cuenta(
        id = id, banco = banco, pais = "ES", nombre = "Cuenta $id", ibanUltimos4 = iban, moneda = "EUR", titular = titular,
        conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
        estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "hash-$id",
    )

    private val conjunta = cuenta("conjunta", Titular.CONJUNTA, "1111", "Ibercaja Banco")
    private val trAna = cuenta("tr-ana", Titular.P1, "2222", "Trade Republic")
    private val trLuis = cuenta("tr-luis", Titular.P2, "3333", "Trade Republic")
    private val cuentas = listOf(conjunta, trAna, trLuis)
    private val septiembre = YearMonth.of(2026, 9)
    private val octubre = YearMonth.of(2026, 10)

    private var n = 0
    private fun mov(cuenta: Cuenta, fecha: String, centimos: Long, texto: String) = Movimiento(
        cuenta.id, "m${n++}", LocalDate.parse(fecha), Dinero(centimos), texto, null, OrigenMovimiento.BANCO, null, null, null,
    )

    private val movimientos: List<Movimiento> = Categorizador.aplicar(
        listOf(
            mov(conjunta, "2026-09-01", 180_000, "NOMINA SEPTIEMBRE EMPRESA INVENTADA SL"),
            mov(conjunta, "2026-09-03", -6_000, "COMPRA TARJ. 5402XXXX ZARA ZARAGOZA"),
            mov(conjunta, "2026-09-12", -4_500, "COMPRA TARJ. 5402XXXX MERCADONA ZARAGOZA"),
            mov(trAna, "2026-09-02", -2_000, "Pago con tarjeta · AMAZON"),
            // Octubre: 120 € en Zara y se devuelven 30 €; y 20 € de lo de septiembre (sin gasto en el mes: entra aparte).
            mov(conjunta, "2026-10-01", 180_000, "NOMINA OCTUBRE EMPRESA INVENTADA SL"),
            mov(conjunta, "2026-10-02", -8_000, "COMPRA TARJ. 5402XXXX ZARA ZARAGOZA"),
            mov(conjunta, "2026-10-04", -4_000, "COMPRA TARJ. 5402XXXX ZARA ZARAGOZA"),
            mov(conjunta, "2026-10-08", 3_000, "DEVOLUCION COMPRA TARJ. 5402XXXX ZARA ZARAGOZA"),
            mov(conjunta, "2026-10-05", -6_543, "COMPRA TARJ. 5402XXXX MERCADONA ZARAGOZA"),
            mov(conjunta, "2026-10-06", -3_000, "BIZUM A LUIS CENA"),
            mov(conjunta, "2026-10-07", 4_500, "BIZUM DE PEDRO CENA"),
            mov(trAna, "2026-10-03", -2_500, "Pago con tarjeta · BAR LA ESQUINA"),
            mov(trAna, "2026-10-09", 2_000, "Devolución de un pago con tarjeta"),
            mov(trAna, "2026-10-10", 50_000, "Venta de valores · IE00B4L5Y983 iShares Core MSCI World"),
            mov(conjunta, "2026-10-11", -100_000, "Transferencia Interna").copy(cuentaOtraParte = "ES00 1234 1234 1234 1234 3333"),
        ),
        cuentas, emptyList(), ReglasIniciales.reglas,
    )

    @Test
    fun laPantallaDeUnaCategoriaDiceLoMismoQueElAnalisisYLaListaDelMes() {
        for (vista in Vista.entries) {
            for (mes in listOf(septiembre, octubre)) {
                val analisis = Analisis.calcular(movimientos, cuentas, vista, mes, LocalDate.parse("2026-10-23"))
                val delMes = calcularMes(movimientos.filter { YearMonth.from(it.fecha) == mes }, cuentas, vista, mes)
                assertEquals(analisis.resumen.totales, delMes.totales)
                for (categoria in Categoria.entries.filter { it.esGasto }) {
                    val f = filtrar(movimientos, cuentas, vista, FiltroLista.deCategoria(categoria, mes))
                    val enElAnalisis = analisis.resumen.categorias.firstOrNull { it.categoria == categoria }?.gasto ?: Dinero.CERO
                    assertEquals("$vista $mes $categoria", enElAnalisis, f.gastos)
                    assertEquals("$vista $mes $categoria", delMes.totales.gastosPorCategoria[categoria] ?: Dinero.CERO, f.gastos)
                    // Lo gastado menos lo devuelto es la cifra grande.
                    assertEquals(f.gastos, f.gastado - f.devuelto)
                }
                for (comercio in analisis.comercios) {
                    val f = filtrar(movimientos, cuentas, vista, FiltroLista.deComercio(comercio.clave, comercio.nombre, mes))
                    assertEquals("$vista $mes ${comercio.clave}", comercio.total, f.gastos)
                    assertEquals(comercio.veces, f.cantidad)
                }
            }
            val ano = ResumenAnual.calcular(movimientos, cuentas, vista, 2026, LocalDate.parse("2026-10-23"))
            for (categoria in Categoria.entries.filter { it.esGasto }) {
                val f = filtrar(movimientos, cuentas, vista, FiltroLista.deCategoria(categoria, 2026))
                assertEquals("$vista 2026 $categoria", ano.categorias.firstOrNull { it.categoria == categoria }?.gasto ?: Dinero.CERO, f.gastos)
            }
        }
    }

    @Test
    fun ropaEnOctubreSon90EurosComoEnElAnalisis() {
        val f = filtrar(movimientos, cuentas, Vista.CONJUNTA, FiltroLista.deCategoria(Categoria.ROPA, octubre))
        assertEquals(Dinero(9_000), f.gastos)
        assertEquals(Dinero(12_000), f.gastado)
        assertEquals(Dinero(3_000), f.devuelto)
        assertEquals(Dinero.CERO, f.entradas)
        assertEquals(3, f.cantidad)
        // Bizum: 30 € que salen y 45 € que entran. A cero, con 30 € devueltos; los 15 € que sobran restan del mes en total.
        val bizum = filtrar(movimientos, cuentas, Vista.CONJUNTA, FiltroLista.deCategoria(Categoria.BIZUM, octubre))
        assertEquals(Dinero.CERO, bizum.gastos)
        assertEquals(Dinero(3_000), bizum.devuelto)
        // Lo que sobra no es una entrada: es el Bizum recibido que resta del mes, el mismo que da Totales.
        assertEquals(Dinero.CERO, bizum.entradas)
        assertEquals(Dinero(1_500), bizum.bizumQueResta)
        assertEquals(
            calcularMes(movimientos.filter { YearMonth.from(it.fecha) == octubre }, cuentas, Vista.CONJUNTA, octubre).totales.bizumSinGasto,
            bizum.bizumQueResta,
        )
        // La devolución de un pago con tarjeta sin comercio devuelve los 20 € de Amazon de septiembre: en octubre no hay
        // gasto de compras con el que restarse, y entra aparte.
        val compras = filtrar(movimientos, cuentas, Vista.P1, FiltroLista.deCategoria(Categoria.COMPRAS, octubre))
        assertEquals(Dinero.CERO, compras.gastos)
        assertEquals(Dinero(2_000), compras.entradas)
        // La venta de valores no es un ingreso y el traspaso a Luis, aunque su otra pata no esté, no es un gasto.
        val total = calcularMes(movimientos.filter { YearMonth.from(it.fecha) == octubre }, cuentas, Vista.TOTAL, octubre).totales
        assertEquals(Dinero(180_000 + 2_000), total.ingresos)
        assertTrue(movimientos.single { it.descripcion.startsWith("Venta") }.categoria == Categoria.INVERSION)
        assertTrue(movimientos.single { it.descripcion == "Transferencia Interna" }.categoria == Categoria.TRASPASO)
    }
}
