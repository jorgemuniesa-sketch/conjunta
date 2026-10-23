package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.modelo.Foto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** Un split inventado: el ETF pasa de 100 € a 10 € de un día para otro (una participación se hace diez). */
class SplitTest {

    private val historico = HistoricoPrecios(
        listOf(
            precio(WORLD, "2026-03-02", "100"),
            precio(WORLD, "2026-03-03", "101"),
            precio(WORLD, "2026-03-04", "10.2"),
            precio(WORLD, "2026-03-05", "10.3"),
        ),
    )

    @Test
    fun unSaltoDeMasDelTreintaPorCientoEsUnPosibleSplit() {
        val salto = historico.saltos(WORLD).single()
        assertEquals(d("2026-03-04"), salto.fecha)
        assertEquals(BigDecimal("-89.9"), salto.porcentaje)
        assertTrue(historico.esSalto(WORLD, d("2026-03-04")))
        assertFalse(historico.esSalto(WORLD, d("2026-03-05")))
        // Un 29 % no lo es.
        assertTrue(HistoricoPrecios(listOf(precio(WORLD, "2026-03-02", "100"), precio(WORLD, "2026-03-03", "71"))).saltos(WORLD).isEmpty())
    }

    @Test
    fun elSplitNoCuentaEnComoVaLaBolsa() {
        val partida = listOf(partida(WORLD, "10", "90", "2026-03-01"))
        val todo = Mercado.calcular(PeriodoMercado.TODO, setOf(Persona.P1), partida, emptyList(), emptyList(), historico, d("2026-03-05"))!!
        // Sin cuadrar, las participaciones siguen siendo 10: del 2 al 3 gana 10 €, el 4 no se mueve y el 5 gana 1 €.
        assertEquals(Dinero.deEuros("11.00"), todo.ganancia)
        // El precio del ETF, sin el split: de 100 a 101,99 (10,3 × 101 / 10,2), no un −89,7 %.
        assertEquals(BigDecimal("1.99"), todo.etfs.single().variacion)
    }

    @Test
    fun laFotoDeUnDiaPasadoSeRehaceConSuCierre() {
        // La foto del 5 se hizo con el cierre del 4 (EODHD publicó tarde el del 5); el efectivo se queda.
        val partida = listOf(partida(WORLD, "100", "9", "2026-03-04"))
        val vieja = Foto(d("2026-03-05"), Dinero.deEuros("1020.00"), Dinero.deEuros("900.00"), Dinero.deEuros("1020.00"), Dinero.CERO, Dinero.deEuros("500.00"), false)
        val nueva = FotoDiaria.rehacer(vieja, partida, emptyList(), historico)
        assertEquals(Dinero.deEuros("1030.00"), nueva.valorCartera)
        assertEquals(Dinero.deEuros("1030.00"), nueva.valorP1)
        assertEquals(Dinero.deEuros("500.00"), nueva.efectivo)
        assertEquals(d("2026-03-05"), nueva.fecha)
    }
}
