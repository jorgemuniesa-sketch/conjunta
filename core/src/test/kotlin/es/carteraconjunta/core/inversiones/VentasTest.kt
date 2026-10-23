package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.cuadre
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Participaciones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * Las ventas de Trade Republic que dice su notificación (ver *Compras automáticas de ETF*, «Límites sin CSV»): solo restan
 * las participaciones que se conocen ese día, nunca dejan nada en negativo, y si el concepto no dice cuántas se estiman
 * con el cierre del día, como en las compras. Ana y sus cifras son inventadas.
 */
class VentasTest {

    private val world = Fondo(WORLD, "EUNL", "iShares Core MSCI World", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo(SP500, "SXR8", "iShares Core S&P 500", Indice.SP500, BigDecimal("0.07"))
    private val historico = precios(precio(WORLD, "2026-01-02", "100"), precio(SP500, "2026-01-02", "500"))

    private fun deducir(movimientos: List<Movimiento>, partida: List<Participaciones>, cuadres: List<Cuadre> = emptyList()) =
        ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, partida, emptyList(), historico, emptyList(), listOf(world, sp500), cuadres)

    /** Ana vende [partes] participaciones del World a 100 € el día [fecha]: entra eso menos el euro de comisión. */
    private fun venta(id: String, fecha: String, partes: String, entra: String) =
        mov(id, fecha, entra, descripcion = "Venta de valores · IE00B4L5Y983 iShares Core MSCI World, $partes participaciones a 100 €")

    private fun estado(partida: List<Participaciones>, compras: List<Compra>, cuadres: List<Cuadre> = emptyList()) =
        Tenencia(Persona.P1, WORLD, partida, compras, cuadres).estado(d("2026-02-01"))

    @Test
    fun unaVentaMayorQueLoQueSeConoceSoloRestaLoConocido() {
        // La app solo sabe de 1 participación (el resto llegó con Saveback, sin que saliera dinero): de la venta de 1,5
        // solo resta 1, con la parte de lo que entró que le toca (149 × 1 / 1,5 = 99,33 €). Lo demás vuelve de la cartera
        // y se recoge al cuadrar. Nada queda en negativo.
        val partida = listOf(partida(WORLD, "1", "80", "2026-01-02"))
        val c = deducir(listOf(venta("v", "2026-01-20", "1,5", "149.00")), partida).single()
        assertEquals(BigDecimal("-1.000000"), c.participaciones)
        assertEquals(euros("-99.33"), c.importe)
        assertEquals(0, estado(partida, listOf(c)).participaciones.signum())
        assertEquals(euros("0"), Valoracion.valorar(d("2026-02-01"), partida, listOf(c), historico).p1.valor)
    }

    @Test
    fun laVentaDeUnValorQueNoSeConoceNoRestaNada() {
        // Un ISIN del que la app no sabe nada (ni partida, ni compras, ni cuadres): no hay nada que restar.
        val apple = mov("v", "2026-01-20", "199.00", descripcion = "Venta de valores · US0378331005 Apple Inc., 1 participaciones a 200 €")
        assertEquals(emptyList<Compra>(), deducir(listOf(apple), listOf(partida(WORLD, "10", "80", "2026-01-02"))))
        assertEquals(emptyList<Compra>(), deducir(listOf(venta("v", "2026-01-20", "1,5", "149.00")), emptyList()))
    }

    @Test
    fun loConocidoEsElUltimoCuadreAntesDelDiaDeLaVenta() {
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"))
        // El 15 Trade Republic decía 2: de la venta de 3 del 20 solo restan 2.
        val antes = listOf(cuadre(WORLD, "2026-01-15", "2"))
        assertEquals(BigDecimal("-2.000000"), deducir(listOf(venta("v", "2026-01-20", "3", "299.00")), partida, antes).single().participaciones)
        // Un cuadre del mismo día puede ser de después de vender (7): no cuenta para saber lo que había, y la venta entera
        // ya va dentro de él.
        val delDia = listOf(cuadre(WORLD, "2026-01-20", "7"))
        val c = deducir(listOf(venta("v", "2026-01-20", "3", "299.00")), partida, delDia).single()
        assertEquals(BigDecimal("-3.000000"), c.participaciones)
        assertEquals(0, BigDecimal("7").compareTo(estado(partida, listOf(c), delDia).participaciones))
    }

    @Test
    fun dosVentasSeguidasNoPasanDeLoQueHay() {
        val partida = listOf(partida(WORLD, "4", "80", "2026-01-02"))
        val compras = deducir(listOf(venta("v1", "2026-01-20", "3", "299.00"), venta("v2", "2026-01-22", "3", "299.00")), partida)
        assertEquals(listOf(BigDecimal("-3.000000"), BigDecimal("-1.000000")), compras.map { it.participaciones })
        assertEquals(0, estado(partida, compras).participaciones.signum())
    }

    @Test
    fun sinParticipacionesEnElConceptoSeEstimanConElCierre() {
        // «Venta de valores · IE00B4L5Y983 iShares Core MSCI World», sin cifras: lo vendido (149 € más el euro de
        // comisión) entre el cierre de Xetra (100 €) son 1,5 participaciones. Así la cartera baja y el patrimonio no
        // cuenta el mismo dinero dos veces.
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"))
        val sinCifras = mov("v", "2026-01-20", "149.00", descripcion = "Venta de valores · IE00B4L5Y983 iShares Core MSCI World")
        val c = deducir(listOf(sinCifras), partida).single()
        assertEquals(BigDecimal("-1.500000"), c.participaciones)
        assertEquals(BigDecimal("100"), c.precio)
        assertEquals(d("2026-01-02"), c.fechaPrecio)
        assertEquals(euros("-149.00"), c.importe)
        // Sin ningún cierre del ETF aún no se sabe cuántas son: no resta nada hasta que llega uno.
        val sinPrecios = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, listOf(sinCifras), partida, emptyList(), precios(), emptyList(), listOf(world))
        assertTrue(sinPrecios.isEmpty())
    }
}
