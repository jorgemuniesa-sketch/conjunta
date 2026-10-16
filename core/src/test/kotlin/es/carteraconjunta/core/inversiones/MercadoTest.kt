package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.cuadre
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.precio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * Cómo va la bolsa para una cartera. Cifras inventadas y hechas a mano.
 *
 * Persona 1, MSCI World: 10 participaciones desde el 2 de enero y una compra de 50,50 € el día 6 (0,5 a 101 €).
 * Persona 2, S&P 500: 2 participaciones desde el día 5.
 *
 *   día      World   S&P   World: participaciones × cambio     S&P
 *   2 ene     100     50
 *   5 ene     102     50   10 × +2 = +20,00
 *   6 ene     101     55   10 × −1 = −10,00                    2 × +5 = +10,00
 *   7 ene     104     55   10,5 × +3 = +31,50                  0
 *   8 ene     104     44   0                                   2 × −11 = −22,00
 *   9 ene     106     55   10,5 × +2 = +21,00                  2 × +11 = +22,00
 *                          World: +62,50 €                     S&P: +10,00 €
 *
 * Comprobación del World: 10,5 × 106 − 10 × 100 − 50,50 aportados = 62,50 €.
 */
class MercadoTest {

    private val partidas = listOf(partida(WORLD, "10", "90", "2026-01-02"), partida(SP500, "2", "48", "2026-01-05", Persona.P2))
    private val compras = listOf(compra("c1", "2026-01-06", "50.50", WORLD, "0.500000"))
    private val historico = HistoricoPrecios(
        listOf("02" to "100", "05" to "102", "06" to "101", "07" to "104", "08" to "104", "09" to "106").map { (dia, p) -> precio(WORLD, "2026-01-$dia", p) } +
            listOf("02" to "50", "05" to "50", "06" to "55", "07" to "55", "08" to "44", "09" to "55").map { (dia, p) -> precio(SP500, "2026-01-$dia", p) },
    )
    private val hasta = d("2026-01-09")
    private val p1 = setOf(Persona.P1)
    private val p2 = setOf(Persona.P2)
    private val losDos = setOf(Persona.P1, Persona.P2)

    private fun periodo(periodo: PeriodoMercado, personas: Set<Persona>, cuadres: List<es.carteraconjunta.core.modelo.Cuadre> = emptyList()) =
        Mercado.calcular(periodo, personas, partidas, compras, cuadres, historico, hasta)

    @Test
    fun elUltimoDiaVaDelCierreAnteriorAlUltimo() {
        val dia = periodo(PeriodoMercado.DIA, p1)!!
        assertEquals(d("2026-01-08"), dia.desde)
        assertEquals(hasta, dia.hasta)
        assertEquals(euros("21.00"), dia.ganancia)
        // 10,5 × 104 = 1.092,00 € valían al cierre anterior; 21 / 1.092 = 1,92 %.
        assertEquals(euros("1092.00"), dia.valorInicial)
        assertEquals(BigDecimal("1.92"), dia.rentabilidad)
        assertEquals(Dinero.CERO, dia.aportado)
        assertFalse(dia.recortado)
        assertEquals(listOf(EtfEnMercado(WORLD, BigDecimal("1.92"), euros("21.00"))), dia.etfs)
        assertEquals(listOf(PuntoMercado(d("2026-01-08"), BigDecimal("100.00")), PuntoMercado(hasta, BigDecimal("101.92"))), dia.serie)
    }

    @Test
    fun loAportadoNoCuentaComoGanancia() {
        val todo = periodo(PeriodoMercado.TODO, p1)!!
        assertEquals(d("2026-01-02"), todo.desde)
        assertEquals(euros("62.50"), todo.ganancia)
        assertEquals(euros("50.50"), todo.aportado)
        assertEquals(euros("1000.00"), todo.valorInicial)
        // Con un solo ETF, la cartera rinde lo que sube su precio: de 100 a 106.
        assertEquals(BigDecimal("6.00"), todo.rentabilidad)
        assertEquals(BigDecimal("6.00"), todo.etfs.single().variacion)
        assertEquals(listOf("100.00", "102.00", "101.00", "104.00", "104.00", "106.00"), todo.serie.map { it.indice.toPlainString() })
        // El valor de hoy es el del principio más lo aportado más lo que ha hecho el mercado.
        assertEquals(Dinero.deEuros(BigDecimal("10.5") * BigDecimal("106")), todo.valorInicial + todo.aportado + todo.ganancia)
    }

    @Test
    fun conVariosEtfLaCarteraRindeLoDeCadaUnoPorLoQuePesaCadaDia() {
        val todo = periodo(PeriodoMercado.TODO, losDos)!!
        assertEquals(euros("72.50"), todo.ganancia)
        assertEquals(
            listOf(EtfEnMercado(WORLD, BigDecimal("6.00"), euros("62.50")), EtfEnMercado(SP500, BigDecimal("10.00"), euros("10.00"))),
            todo.etfs,
        )
        // Día a día: +2 %, 0 %, +31,5/1.170,5, −22/1.202 y +43/1.180.
        assertEquals(BigDecimal("6.57"), todo.rentabilidad)
        assertEquals(listOf("100.00", "102.00", "102.00", "104.74", "102.83", "106.57"), todo.serie.map { it.indice.toPlainString() })
        assertEquals(todo.etfs.map { it.ganancia.centimos }.sum(), todo.ganancia.centimos)
    }

    @Test
    fun siLaPosicionEmpiezaDespuesLaCuentaEsMasCortaYLoDice() {
        // Persona 2 tiene su S&P 500 desde el día 5: en «todo» los precios empiezan el 2, pero su cuenta, el 5.
        val todo = periodo(PeriodoMercado.TODO, p2)!!
        assertEquals(d("2026-01-05"), todo.desde)
        assertTrue(todo.recortado)
        assertEquals(euros("10.00"), todo.ganancia)
        assertEquals(euros("100.00"), todo.valorInicial)
        assertEquals(BigDecimal("10.00"), todo.rentabilidad)
        // El precio del ETF, que es el mercado, se mide en el periodo entero.
        assertEquals(BigDecimal("10.00"), todo.etfs.single().variacion)
        assertFalse(periodo(PeriodoMercado.TODO, p1)!!.recortado)
    }

    @Test
    fun unCuadreNoEsGananciaDelMercado() {
        // El día 7 persona 1 copia de Trade Republic que tiene 11 participaciones, no las 10,5 que salían.
        val cuadres = listOf(cuadre(WORLD, "2026-01-07", "11"))
        val todo = periodo(PeriodoMercado.TODO, p1, cuadres)!!
        // 20 − 10 + 31,50 con las 10,5 de antes, y desde el día 7 con las 11: 11 × 2 = 22.
        assertEquals(euros("63.50"), todo.ganancia)
        assertEquals(BigDecimal("6.00"), todo.rentabilidad)
    }

    @Test
    fun cadaPeriodoParteDeSuCierre() {
        // Una semana antes del viernes 9 es el viernes 2: toda la serie.
        val semana = periodo(PeriodoMercado.SEMANA, p1)!!
        assertEquals(d("2026-01-02"), semana.desde)
        assertEquals(euros("62.50"), semana.ganancia)
        // El año empieza en el último cierre del año anterior; aquí no hay, y vale el primero de enero por caer cerca.
        val ano = periodo(PeriodoMercado.ANO_EN_CURSO, p1)!!
        assertEquals(d("2026-01-02"), ano.desde)
        assertEquals(BigDecimal("6.00"), ano.rentabilidad)
        // Un mes, tres meses y doce meses atrás no hay precios: de esos periodos no se dice nada.
        assertNull(periodo(PeriodoMercado.MES, p1))
        assertNull(periodo(PeriodoMercado.TRES_MESES, p1))
        assertNull(periodo(PeriodoMercado.DOCE_MESES, p1))
        assertEquals(
            listOf(PeriodoMercado.DIA, PeriodoMercado.SEMANA, PeriodoMercado.ANO_EN_CURSO, PeriodoMercado.TODO),
            Mercado.calcular(p1, partidas, compras, emptyList(), historico, hasta).keys.toList(),
        )
    }

    @Test
    fun elPrincipioDeCadaPeriodo() {
        val viernes = d("2026-10-02")
        assertEquals(d("2026-10-01"), Mercado.principio(PeriodoMercado.DIA, viernes))
        assertEquals(d("2026-09-25"), Mercado.principio(PeriodoMercado.SEMANA, viernes))
        assertEquals(d("2026-09-02"), Mercado.principio(PeriodoMercado.MES, viernes))
        assertEquals(d("2026-07-02"), Mercado.principio(PeriodoMercado.TRES_MESES, viernes))
        assertEquals(d("2025-12-31"), Mercado.principio(PeriodoMercado.ANO_EN_CURSO, viernes))
        assertEquals(d("2025-10-02"), Mercado.principio(PeriodoMercado.DOCE_MESES, viernes))
        assertNull(Mercado.principio(PeriodoMercado.TODO, viernes))
    }

    @Test
    fun elFinDeSemanaElUltimoDiaEsElViernesFrenteAlJueves() {
        // Valorando un lunes sin cierre todavía, el último cierre es el del viernes 9: se pasa como «hasta».
        val dia = Mercado.calcular(PeriodoMercado.DIA, p1, partidas, compras, emptyList(), historico, d("2026-01-09"))!!
        assertEquals(d("2026-01-08"), dia.desde)
        // Y si se pide con una fecha sin cierre (el domingo 11), el último día es el sábado frente al viernes: nada.
        assertNull(Mercado.calcular(PeriodoMercado.DIA, p1, partidas, compras, emptyList(), historico, d("2026-01-11")))
    }

    @Test
    fun sinPosicionOSinPreciosNoHayNadaQueContar() {
        assertTrue(Mercado.calcular(losDos, emptyList(), emptyList(), emptyList(), historico, hasta).isEmpty())
        assertTrue(Mercado.calcular(losDos, partidas, compras, emptyList(), HistoricoPrecios.VACIO, hasta).isEmpty())
        // Una compra sin ETF o sin precio no tiene participaciones: no se mueve con el mercado.
        val soloACoste = listOf(compra("x", "2026-01-05", "50.00", null, null), compra("y", "2026-01-05", "50.00", WORLD, null))
        assertTrue(Mercado.calcular(p1, emptyList(), soloACoste, emptyList(), historico, hasta).isEmpty())
    }

    /**
     * Una compra de un día sin Xetra (el 24 de diciembre) va al cierre del día 23 y se mueve desde él: lo que sube el 28
     * también es suyo. Así lo de hoy es lo del principio más lo aportado más la ganancia, como dice la valoración.
     */
    @Test
    fun unaCompraDeUnDiaSinXetraSeMueveDesdeElCierreConElQueSeCompro() {
        val navidad = HistoricoPrecios(listOf(precio(WORLD, "2026-12-22", "100"), precio(WORLD, "2026-12-23", "100"), precio(WORLD, "2026-12-28", "110")))
        val partida = listOf(partida(WORLD, "10", "90", "2026-12-22"))
        val compra = ComprasAutomaticas.participaciones(BigDecimal("100.00"), BigDecimal("100"))
        val navidena = listOf(compra("c-24", "2026-12-24", "100.00", WORLD, compra.toPlainString()))
        val todo = Mercado.calcular(PeriodoMercado.TODO, p1, partida, navidena, emptyList(), navidad, d("2026-12-28"))!!
        assertEquals(euros("1000.00"), todo.valorInicial)
        assertEquals(euros("100.00"), todo.aportado)
        // 10 × +10 y la participación comprada el 24, también × +10.
        assertEquals(euros("110.00"), todo.ganancia)
        val valor = Valoracion.valorar(d("2026-12-28"), partida, navidena, navidad).valor
        assertEquals(valor, todo.valorInicial + todo.aportado + todo.ganancia)
        assertEquals(BigDecimal("10.00"), todo.rentabilidad)
    }

    @Test
    fun unEtfQueUnDiaNoTieneCierreSigueConElUltimo() {
        // El día 7 el S&P 500 no tiene cierre (festivo en su bolsa): ese día no se mueve y al siguiente recupera.
        val conHueco = HistoricoPrecios(
            listOf("02" to "100", "05" to "102", "06" to "101", "07" to "104", "08" to "104", "09" to "106").map { (dia, p) -> precio(WORLD, "2026-01-$dia", p) } +
                listOf("05" to "50", "06" to "55", "08" to "44", "09" to "55").map { (dia, p) -> precio(SP500, "2026-01-$dia", p) },
        )
        val todo = Mercado.calcular(PeriodoMercado.TODO, p2, partidas, compras, emptyList(), conHueco, hasta)!!
        assertEquals(euros("10.00"), todo.ganancia)
        assertEquals(BigDecimal("10.00"), todo.rentabilidad)
    }
}
