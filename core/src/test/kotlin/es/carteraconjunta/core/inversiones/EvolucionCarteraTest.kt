package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.precio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * «Aportado y valor» con la misma base que «Cómo va la bolsa». Cifras inventadas.
 *
 * El caso de la revisión: la primera foto (13 oct) es de antes de tener cartera y vale 0 €; desde el 14 oct la cartera
 * vale 4.533,17 € y acaba en 4.517,41 € con 30 € aportados. El gráfico empezaba en 0 € y decía «Ha subido 4.517,41 €».
 */
class EvolucionCarteraTest {

    private fun dia(fecha: String, euros: String) = d(fecha) to euros(euros)

    @Test
    fun losDiasSinCarteraNoSonDatosYLoAportadoEsElDelPeriodo() {
        val dias = listOf(
            dia("2026-10-13", "0"),
            dia("2026-10-14", "4533.17"),
            dia("2026-10-20", "4540.00"),
            dia("2026-10-24", "4517.41"),
        )
        // La compra del día 14 ya va en el valor del primer día; la de antes del primero, también.
        val compras = listOf(
            compra("c0", "2026-10-10", "30.00", WORLD, "0.3"),
            compra("c1", "2026-10-14", "30.00", WORLD, "0.3"),
            compra("c2", "2026-10-20", "30.00", WORLD, "0.3"),
        )

        val puntos = EvolucionCartera.puntos(dias, compras)

        assertEquals(listOf(d("2026-10-14"), d("2026-10-20"), d("2026-10-24")), puntos.map { it.fecha })
        assertEquals(listOf(Dinero.CERO, euros("30.00"), euros("30.00")), puntos.map { it.aportado })
        // Las marcas de la línea siguen siendo las compras de cada día.
        assertEquals(listOf(euros("30.00"), euros("30.00"), Dinero.CERO), puntos.map { it.aportadoDelDia })
        // Ha bajado 15,76 € con 30 € aportados: la bolsa se ha llevado 45,76 €.
        val cambio = puntos.last().valor - puntos.first().valor
        assertEquals(euros("-15.76"), cambio)
        assertEquals(euros("-45.76"), cambio - (puntos.last().aportado - puntos.first().aportado))
    }

    @Test
    fun sinNingunDiaConCarteraNoHayPuntos() {
        assertEquals(emptyList<EvolucionCartera.Punto>(), EvolucionCartera.puntos(listOf(dia("2026-10-13", "0")), emptyList()))
        // Un día a cero después de tener cartera (se vendió todo) sí es un dato.
        val vendido = EvolucionCartera.puntos(listOf(dia("2026-10-13", "100"), dia("2026-10-14", "0")), emptyList())
        assertEquals(2, vendido.size)
    }

    @Test
    fun loQueVuelveConUnaVentaRestaDeLoAportado() {
        val dias = listOf(dia("2026-10-14", "1000"), dia("2026-10-15", "900"), dia("2026-10-16", "950"))
        val compras = listOf(compra("v1", "2026-10-15", "-100.00", WORLD, "-1"), compra("c1", "2026-10-16", "50.00", WORLD, "0.5"))
        assertEquals(listOf(Dinero.CERO, euros("-100.00"), euros("-50.00")), EvolucionCartera.puntos(dias, compras).map { it.aportado })
    }

    /**
     * Las dos tarjetas con los mismos datos: las fotos diarias que hace la app y «Cómo va la bolsa» a 3 meses. La
     * cartera empieza el 14 oct (la foto del 13 es de antes de darla de alta y vale 0) y hay precios desde julio. Valor al empezar, lo aportado y lo que
     * ha hecho la bolsa tienen que ser los mismos.
     *
     *   día     World (Ana, 20 + 0,3 el 20)   S&P (Luis, 10)    valor
     *   14 oct  100                            50               2.500,00
     *   15 oct  101                            49               2.510,00
     *   16 oct   99                            51               2.490,00
     *   19 oct  100                            50               2.500,00
     *   20 oct  100 (compra de 30 €)           48               2.510,00
     *   21 oct   98                            48               2.469,40
     *   22 oct   97                            49               2.459,10
     *   23 oct   99                            49               2.499,70
     */
    @Test
    fun cuentaLoMismoQueComoVaLaBolsa() {
        val partidas = listOf(
            partida(WORLD, "20", "90", "2026-10-14"),
            partida(SP500, "10", "40", "2026-10-14", Persona.P2),
        )
        val compras = listOf(compra("c1", "2026-10-20", "30.00", WORLD, "0.300000"))
        val cierres = listOf(
            "2026-07-22" to ("95" to "45"),
            "2026-10-14" to ("100" to "50"),
            "2026-10-15" to ("101" to "49"),
            "2026-10-16" to ("99" to "51"),
            "2026-10-19" to ("100" to "50"),
            "2026-10-20" to ("100" to "48"),
            "2026-10-21" to ("98" to "48"),
            "2026-10-22" to ("97" to "49"),
            "2026-10-23" to ("99" to "49"),
        )
        val precios = HistoricoPrecios(cierres.flatMap { (f, p) -> listOf(precio(WORLD, f, p.first), precio(SP500, f, p.second)) })
        val madrid = ZoneId.of("Europe/Madrid")
        // Una foto cada día, también los fines de semana, a mediodía en Madrid. La del 13 se hizo antes de dar de alta las
        // participaciones de partida: vale 0 €.
        val fotos = generateSequence(d("2026-10-13")) { it.plusDays(1) }.takeWhile { !it.isAfter(d("2026-10-23")) }.map { f ->
            val antes = f == d("2026-10-13")
            FotoDiaria.hacer(f.atTime(12, 0).atZone(madrid).toInstant(), if (antes) emptyList() else partidas, compras, precios, emptyList())
        }.toList()
        assertEquals(Dinero.CERO, fotos.first().valorCartera)

        val puntos = EvolucionCartera.puntos(fotos.map { it.fecha to it.valorCartera }, compras)
        val bolsa = Mercado.calcular(PeriodoMercado.TRES_MESES, setOf(Persona.P1, Persona.P2), partidas, compras, emptyList(), precios, d("2026-10-23"))!!

        assertEquals(d("2026-10-14"), puntos.first().fecha)
        assertEquals(bolsa.desde, puntos.first().fecha)
        assertTrue(bolsa.recortado)
        assertEquals(euros("2500.00"), puntos.first().valor)
        assertEquals(bolsa.valorInicial, puntos.first().valor)
        assertEquals(euros("2499.70"), puntos.last().valor)
        assertEquals(bolsa.aportadoVuestro, puntos.last().aportado)
        assertEquals(euros("-30.30"), bolsa.ganancia)
        assertEquals(bolsa.ganancia, puntos.last().valor - puntos.first().valor - puntos.last().aportado)
    }
}
