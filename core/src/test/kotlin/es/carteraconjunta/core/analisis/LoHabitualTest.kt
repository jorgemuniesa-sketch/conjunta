package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.DiaADia
import es.carteraconjunta.core.presupuestos.Presupuestos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * «Lo habitual» de un gasto es siempre la mediana de los meses previos (decidido por el dueño el 25 de octubre de 2026):
 * el destacado de Inicio («un 23 % más de lo habitual») y el día a día del análisis cuentan igual, y un mes raro no lo
 * mueve. Datos inventados (ver [Casa]).
 */
class LoHabitualTest {

    private val hoy = LocalDate.parse("2026-10-15")
    private val octubre = YearMonth.of(2026, 10)
    private val previos = listOf("2026-04", "2026-05", "2026-06", "2026-07", "2026-08", "2026-09")

    /** Un comercio distinto cada mes, para que nada parezca un recibo y el día a día cuente lo mismo que el total. */
    private val nombres = listOf("ALAMO", "BREZO", "CEDRO", "ENCINA", "FRESNO", "HAYA", "OLMO")

    /**
     * Cada mes, de abril a septiembre, 50 € de compra el día 2 y otros 50 € el 10 (100 € a día 15) y 200 € el 20. En
     * julio, además, unos muebles de 3.000 € el día 8: el mes raro.
     */
    private val antes: List<Movimiento> = previos.flatMapIndexed { i, mes ->
        listOf(
            Casa.mov(Casa.ANA, "$mes-02", -5_000, "SUPER ${nombres[i]}", Categoria.SUPERMERCADO),
            Casa.mov(Casa.ANA, "$mes-10", -5_000, "SUPER ${nombres[i]}", Categoria.SUPERMERCADO),
            Casa.mov(Casa.ANA, "$mes-20", -20_000, "RESTAURANTE ${nombres[i]}", Categoria.RESTAURANTES),
        )
    } + Casa.mov(Casa.ANA, "2026-07-08", -300_000, "MUEBLES INVENTADOS", Categoria.COMPRAS)

    /** Octubre, a día 15: las dos compras de siempre (100 €) y 300 € más de compras el 12. */
    private val ahora = listOf(
        Casa.mov(Casa.ANA, "2026-10-02", -5_000, "SUPER ${nombres[6]}", Categoria.SUPERMERCADO),
        Casa.mov(Casa.ANA, "2026-10-10", -5_000, "SUPER ${nombres[6]}", Categoria.SUPERMERCADO),
        Casa.mov(Casa.ANA, "2026-10-12", -30_000, "TIENDA INVENTADA", Categoria.COMPRAS),
    )

    private fun destacados(movs: List<Movimiento>): List<Destacado> {
        val analisis = Analisis.calcular(movs, Casa.CUENTAS, Vista.TOTAL, octubre, hoy)
        return Destacados.calcular(
            analisis,
            Totales.deLaVista(movs, Casa.CUENTAS, Vista.TOTAL),
            Presupuestos.progreso(emptyList(), analisis.resumen, Vista.TOTAL, hoy),
            ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.TOTAL, hoy),
        )
    }

    @Test
    fun unMesRaroMueveLaMediaPeroNoLaMediana() {
        val gastos = Analisis.gastos(antes, Casa.CUENTAS, Vista.TOTAL)
        val porMes = previos.map { m -> Totales.delMes(antes.filter { it.fecha.dayOfMonth <= 15 }, Casa.CUENTAS, Vista.TOTAL, YearMonth.parse(m)).gastos }
        // A día 15: cinco meses de 100 € y julio con 3.100 €. La media sube a 600 €; la mediana se queda en 100 €.
        assertEquals(Dinero(60_000), Analisis.media(porMes, porMes.size))
        assertEquals(Dinero(10_000), Analisis.habitual(porMes))
        assertEquals(Dinero(10_000), Destacados.habitualHastaElDia(gastos, octubre, 6, 15, null))

        // Un octubre como los demás (100 €) no va «un 83 % por debajo de lo habitual», como diría la media.
        val comoSiempre = destacados(antes + ahora.take(2))
        assertTrue(comoSiempre.filterIsInstance<Destacado.RitmoDeGasto>().isEmpty())

        // Y con 300 € más, va por encima de lo habitual (con la media, 400 € aún parecían por debajo de 600 €).
        val ritmo = destacados(antes + ahora).filterIsInstance<Destacado.RitmoDeGasto>().single()
        assertEquals(Destacado.RitmoDeGasto(Dinero(40_000), Dinero(10_000), 6), ritmo)
        assertEquals(Gravedad.AVISO, ritmo.gravedad)
    }

    @Test
    fun elDestacadoYElAnalisisDanLoMismoAEstasAlturas() {
        val movs = antes + ahora
        val ritmo = destacados(movs).filterIsInstance<Destacado.RitmoDeGasto>().single()
        val diaADia = DiaADia.calcular(
            movs, Casa.CUENTAS, Vista.TOTAL, octubre, hoy, ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.TOTAL, hoy).recibos,
            emptySet(), emptyList(),
        )
        // Sin recibos, el gasto del día a día es el de Totales, y los dos «lo habitual a estas alturas» son la misma cifra.
        assertEquals(0, diaADia.cargosDeRecibos)
        assertEquals(ritmo.gastado, diaADia.gastado)
        assertEquals(6, diaADia.mesesPrevios)
        assertEquals(ritmo.meses, diaADia.mesesPrevios)
        assertEquals(Dinero(10_000), diaADia.habitualHastaHoy)
        assertEquals(diaADia.habitualHastaHoy, ritmo.habitual)
    }
}
