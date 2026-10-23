package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Si el saldo del banco y los movimientos guardados cuadran. Una cuenta inventada que se lee cada mañana. */
class CuadreSaldoTest {

    private val inicio = LocalDate.parse("2026-09-01")
    private fun dia(n: Long) = inicio.plusDays(n)

    /** Lo que de verdad pasa en la cuenta: día → importe. Antes del día 0 había 1.000 €. */
    private val deVerdad = listOf(0L to -2_000L, 1L to 150_000L, 3L to -4_550L, 5L to -1_200L, 6L to -30_000L, 8L to 2_500L)
    private val alPrincipio = 100_000L

    /**
     * Cada mañana se lee el saldo de ese día, después de guardar lo que trae la lectura. [guardados] dice qué
     * movimientos de [deVerdad] están guardados al leer el día [d] (todos, si no se dice otra cosa).
     */
    private fun lecturas(dias: LongRange, guardados: (d: Long, mov: Pair<Long, Long>) -> Boolean = { _, _ -> true }): List<SaldoLeido> {
        var historial = emptyList<SaldoLeido>()
        for (d in dias) {
            val saldo = Dinero(alPrincipio + deVerdad.filter { it.first <= d }.sumOf { it.second })
            val suma = Dinero(deVerdad.filter { it.first <= d && guardados(d, it) }.sumOf { it.second })
            historial = CuadreSaldo.anotar(historial, SaldoLeido(dia(d), saldo, CuadreSaldo.sinExplicar(saldo, suma)))
        }
        return historial
    }

    @Test
    fun `con todos los movimientos cuadra`() {
        assertEquals(CuadreCuenta.Cuadra(dia(0)), CuadreSaldo.comprobar(lecturas(0L..9L)))
    }

    @Test
    fun `si falta un movimiento lo dice con su importe y entre que dias`() {
        // El gasto de 300 € del día 6 no llega nunca.
        val r = CuadreSaldo.comprobar(lecturas(0L..9L) { _, m -> m.first != 6L })
        assertEquals(CuadreCuenta.Descuadre(Dinero(-30_000), dia(5), dia(6)), r)
    }

    @Test
    fun `si sobra uno, al reves`() {
        var historial = lecturas(0L..4L)
        // Desde el día 5 hay guardado un ingreso de 20 € que el banco no tiene (un duplicado, por ejemplo).
        for (d in 5L..7L) {
            val saldo = Dinero(alPrincipio + deVerdad.filter { it.first <= d }.sumOf { it.second })
            val suma = Dinero(deVerdad.filter { it.first <= d }.sumOf { it.second } + 2_000)
            historial = CuadreSaldo.anotar(historial, SaldoLeido(dia(d), saldo, CuadreSaldo.sinExplicar(saldo, suma)))
        }
        assertEquals(CuadreCuenta.Descuadre(Dinero(-2_000), dia(4), dia(5)), CuadreSaldo.comprobar(historial))
    }

    @Test
    fun `un movimiento que llega tarde no da aviso`() {
        // El ingreso del día 1 lo da el banco en el saldo de ese día, pero la lista no lo trae hasta el día siguiente.
        val r = CuadreSaldo.comprobar(lecturas(0L..9L) { d, m -> m.first != 1L || d >= 2L })
        assertEquals(CuadreCuenta.Cuadra(dia(0)), r)
        // Y uno que falta y llega días después deja de dar aviso.
        assertEquals(CuadreCuenta.Cuadra(dia(0)), CuadreSaldo.comprobar(lecturas(0L..9L) { d, m -> m.first != 3L || d >= 7L }))
    }

    @Test
    fun `con un solo dia de un valor no se dice nada`() {
        assertEquals(CuadreCuenta.SinDatos, CuadreSaldo.comprobar(emptyList()))
        assertEquals(CuadreCuenta.SinDatos, CuadreSaldo.comprobar(lecturas(0L..0L)))
        // Y el último día, si cambia, aún no cuenta: hace falta que se repita.
        assertEquals(CuadreCuenta.Cuadra(dia(0)), CuadreSaldo.comprobar(lecturas(0L..6L) { _, m -> m.first != 6L }))
    }

    @Test
    fun `se guarda una lectura por dia de los ultimos noventa`() {
        val una = SaldoLeido(dia(0), Dinero(100), Dinero(100))
        val otraDelMismoDia = SaldoLeido(dia(0), Dinero(200), Dinero(100))
        assertEquals(listOf(otraDelMismoDia), CuadreSaldo.anotar(listOf(una), otraDelMismoDia))
        val lejos = SaldoLeido(dia(91), Dinero(5), Dinero(100))
        assertEquals(listOf(lejos), CuadreSaldo.anotar(listOf(una), lejos))
        assertEquals(2, CuadreSaldo.anotar(listOf(una), SaldoLeido(dia(90), Dinero(5), Dinero(100))).size)
    }

    @Test
    fun `se guarda como texto y se vuelve a leer`() {
        val historial = lecturas(0L..5L)
        assertEquals(historial, CuadreSaldo.deTexto(CuadreSaldo.aTexto(historial)))
        assertEquals(listOf(SaldoLeido(dia(0), Dinero(-5), Dinero(7))), CuadreSaldo.deTexto("2026-09-01;-5;7\nbasura\n2026-13-01;1;1\n;;"))
        assertEquals(emptyList<SaldoLeido>(), CuadreSaldo.deTexto(null))
        // Con la hora de la lectura (desde la versión 10 de la base de datos), también.
        val conHora = listOf(SaldoLeido(dia(0), Dinero(-5), Dinero(7), hora = 1_700_000_000_000))
        assertEquals("2026-09-01;-5;7;1700000000000", CuadreSaldo.aTexto(conHora))
        assertEquals(conHora, CuadreSaldo.deTexto(CuadreSaldo.aTexto(conHora)))
    }

    @Test
    fun `si los dos moviles leen antes de sincronizarse se cuentan las lecturas de los dos`() {
        // Caso del arreglo: el móvil de Ana lee los días 0, 2 y 4; el de Luis, los días 1, 3 y 4 (más tarde). Antes una
        // lista pisaba a la otra al juntarse y se perdían lecturas; ahora cada móvil tiene la suya y se cuenta la unión.
        val todas = lecturas(0L..4L)
        val deAna = todas.filter { it.fecha in setOf(dia(0), dia(2), dia(4)) }.map { it.copy(hora = 1) }
        val deLuis = todas.filter { it.fecha in setOf(dia(1), dia(3), dia(4)) }.map { it.copy(hora = 2) }
        val unidas = CuadreSaldo.unir(listOf(deAna, deLuis))
        assertEquals((0L..4L).map(::dia), unidas.map { it.fecha })
        // Del mismo día, la última que se hizo; y no depende del orden de las listas.
        assertEquals(2L, unidas.last().hora)
        assertEquals(unidas, CuadreSaldo.unir(listOf(deLuis, deAna)))
        assertEquals(CuadreSaldo.comprobar(todas), CuadreSaldo.comprobar(unidas))
        // Solo las de los 90 días anteriores a la más reciente.
        val vieja = SaldoLeido(dia(-100), Dinero(1), Dinero(1))
        assertEquals(unidas, CuadreSaldo.unir(listOf(deAna + vieja, deLuis)))
        assertEquals(emptyList<SaldoLeido>(), CuadreSaldo.unir(listOf(emptyList(), emptyList())))
    }
}
