package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.Comercios
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Los movimientos a los que lleva el análisis al tocar una categoría o un comercio: su total es la misma cifra que
 * enseña el análisis. Sin Android. Datos inventados.
 */
class FiltradosTest {

    private val sep = YearMonth.of(2026, 9)

    private fun cuenta(id: String, titular: Titular) = Cuenta(
        id = id, banco = "Banco Inventado", pais = "ES", nombre = "Cuenta $id", ibanUltimos4 = null, moneda = "EUR",
        titular = titular, conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
        estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "hash-$id",
    )

    private fun movimiento(cuenta: String, id: String, fecha: String, centimos: Long, texto: String, categoria: Categoria?) = Movimiento(
        cuentaId = cuenta, id = id, fecha = LocalDate.parse(fecha), importe = Dinero(centimos), descripcion = texto,
        contraparte = null, origen = OrigenMovimiento.BANCO, categoria = categoria,
        origenCategoria = categoria?.let { OrigenCategoria.AUTO }, parId = null,
    )

    private val cuentas = listOf(cuenta("conjunta", Titular.CONJUNTA), cuenta("de-p1", Titular.P1))

    private val movimientos = listOf(
        movimiento("conjunta", "a", "2026-09-03", -3_000, "SUPER INVENTADO 0001", Categoria.SUPERMERCADO),
        movimiento("conjunta", "b", "2026-09-03", -1_200, "COMPRA TARJ. SUPER INVENTADO 0002", Categoria.SUPERMERCADO),
        movimiento("de-p1", "c", "2026-09-20", -800, "MERCADO INVENTADO", Categoria.SUPERMERCADO),
        // Una devolución: es de la categoría, pero no es un gasto.
        movimiento("conjunta", "d", "2026-09-21", 500, "SUPER INVENTADO DEVOLUCION", Categoria.SUPERMERCADO),
        movimiento("conjunta", "e", "2026-09-22", -2_500, "BAR INVENTADO", Categoria.RESTAURANTES),
        // Sin clasificar todavía: en los totales cuenta como otros gastos.
        movimiento("conjunta", "f", "2026-09-23", -700, "RECIEN LLEGADO", null),
        movimiento("conjunta", "g", "2026-09-24", -900, "QUIOSCO INVENTADO", Categoria.OTROS_GASTOS),
        // De otros meses.
        movimiento("conjunta", "h", "2026-08-31", -9_900, "SUPER INVENTADO", Categoria.SUPERMERCADO),
        movimiento("conjunta", "i", "2026-10-01", -9_900, "SUPER INVENTADO", Categoria.SUPERMERCADO),
    )

    @Test
    fun deUnaCategoriaEnUnMesSalenSusMovimientosYElGastoDelAnalisis() {
        val f = filtrar(movimientos, cuentas, Vista.TOTAL, FiltroLista.deCategoria(Categoria.SUPERMERCADO, sep))

        assertEquals(4, f.cantidad)
        assertEquals(Dinero(5_000), f.gastos)
        assertEquals(Dinero(500), f.entradas)
        assertEquals(Totales.delMes(movimientos, cuentas, Vista.TOTAL, sep).gastosPorCategoria[Categoria.SUPERMERCADO], f.gastos)
        // Por día, del más reciente al más antiguo.
        assertEquals(listOf("2026-09-21", "2026-09-20", "2026-09-03"), f.porDia.map { it.first.toString() })
        assertEquals(listOf("a", "b"), f.porDia.last().second.map { it.id })
        assertEquals(Categoria.SUPERMERCADO, f.categoria)
        assertEquals(sep, f.filtro.mes)
    }

    @Test
    fun respetaLaVista() {
        val filtro = FiltroLista.deCategoria(Categoria.SUPERMERCADO, sep)
        assertEquals(Dinero(4_200), filtrar(movimientos, cuentas, Vista.CONJUNTA, filtro).gastos)
        assertEquals(Dinero(800), filtrar(movimientos, cuentas, Vista.P1, filtro).gastos)
        assertEquals(0, filtrar(movimientos, cuentas, Vista.P2, filtro).cantidad)
        assertEquals(Vista.P1, filtrar(movimientos, cuentas, Vista.P1, filtro).vista)
    }

    @Test
    fun unMovimientoSinCategoriaCuentaComoOtrosGastos() {
        val f = filtrar(movimientos, cuentas, Vista.TOTAL, FiltroLista.deCategoria(Categoria.OTROS_GASTOS, sep))
        assertEquals(setOf("f", "g"), f.porDia.flatMap { it.second }.map { it.id }.toSet())
        assertEquals(Dinero(1_600), f.gastos)
        assertEquals(Totales.delMes(movimientos, cuentas, Vista.TOTAL, sep).gastosPorCategoria[Categoria.OTROS_GASTOS], f.gastos)
    }

    @Test
    fun deUnComercioSalenSusGastosConLaMismaClaveQueEnElAnalisis() {
        val gastos = Analisis.gastos(movimientos, cuentas, Vista.TOTAL).filter { YearMonth.from(it.fecha) == sep }
        val comercio = Comercios.top(gastos).first { it.clave == "super inventado" }
        val f = filtrar(movimientos, cuentas, Vista.TOTAL, FiltroLista.deComercio(comercio.clave, comercio.nombre, sep))

        // Los dos pagos del mes, aunque el banco los escriba distinto; la devolución no es un gasto y no entra.
        assertEquals(listOf("a", "b"), f.porDia.flatMap { it.second }.map { it.id })
        assertEquals(comercio.total, f.gastos)
        assertEquals(comercio.veces, f.cantidad)
        assertEquals(Dinero.CERO, f.entradas)
        assertEquals(Categoria.SUPERMERCADO, f.categoria)
    }

    @Test
    fun deUnaCategoriaEnUnAnoEntranTodosSusMeses() {
        val filtro = FiltroLista.deCategoria(Categoria.SUPERMERCADO, 2026)
        val f = filtrar(movimientos, cuentas, Vista.TOTAL, filtro)
        assertEquals(6, f.cantidad)
        assertEquals(Dinero(24_800), f.gastos)
        assertNull(filtro.mes)
        assertEquals(0, filtrar(movimientos, cuentas, Vista.TOTAL, FiltroLista.deCategoria(Categoria.SUPERMERCADO, 2025)).cantidad)
    }
}
