package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** La línea del detalle que dice cómo cuenta un movimiento, con las reglas de *Totales*. Datos inventados. */
class ComoCuentaTest {

    private fun mov(centimos: Long, categoria: Categoria?, par: String? = null, origen: OrigenCategoria? = OrigenCategoria.AUTO) = Movimiento(
        "casa", "m", LocalDate.of(2026, 10, 1), Dinero(centimos), "TEXTO INVENTADO", null, OrigenMovimiento.BANCO, categoria, origen, par,
    )

    @Test
    fun cadaMovimientoCuentaComoDicenLasCifrasDelMes() {
        assertEquals(ComoCuenta.GASTO, ComoCuenta.de(mov(-4_925, Categoria.RESTAURANTES)))
        assertEquals(ComoCuenta.GASTO, ComoCuenta.de(mov(-1_000, null)))
        assertEquals(ComoCuenta.INGRESO, ComoCuenta.de(mov(224_000, Categoria.NOMINA)))
        assertEquals(ComoCuenta.TRASPASO, ComoCuenta.de(mov(-85_000, Categoria.TRASPASO, par = "traspaso-1")))
        assertEquals(ComoCuenta.INVERSION, ComoCuenta.de(mov(-5_000, Categoria.INVERSION)))
        assertEquals(ComoCuenta.INVERSION_VUELVE, ComoCuenta.de(mov(5_000, Categoria.INVERSION)))
        // Una devolución y todo Bizum que entra restan de los gastos: no son ingresos.
        assertEquals(ComoCuenta.DEVOLUCION, ComoCuenta.de(mov(1_200, Categoria.COMPRAS, par = Devoluciones.parId(null))))
        assertEquals(ComoCuenta.DEVOLUCION, ComoCuenta.de(mov(1_500, Categoria.BIZUM)))
        assertEquals(ComoCuenta.NADA, ComoCuenta.de(mov(0, Categoria.COMPRAS)))
    }

    @Test
    fun cuentaEnLaVistaTotalYEnLaDeSuTitular() {
        assertEquals(listOf(Vista.TOTAL, Vista.CONJUNTA), ComoCuenta.vistas(Titular.CONJUNTA))
        assertEquals(listOf(Vista.TOTAL, Vista.P1), ComoCuenta.vistas(Titular.P1))
        assertEquals(listOf(Vista.TOTAL, Vista.P2), ComoCuenta.vistas(Titular.P2))
    }
}
