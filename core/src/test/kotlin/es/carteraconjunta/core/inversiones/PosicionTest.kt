package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.partida
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/** Cifras inventadas y hechas a mano. */
class PosicionTest {

    @Test
    fun elPrecioMedioEsLoPagadoEntreLasParticipaciones() {
        // 10 participaciones a 80 € y dos compras de 50 € que dieron 0,5 y 0,4: 900 € entre 10,9 = 82,5688 €.
        val medio = Posicion.precioMedio(
            listOf(partida(WORLD, "10", "80", "2026-01-01")),
            listOf(compra("m1", "2026-09-08", "50", WORLD, "0.5"), compra("m2", "2026-09-15", "50", WORLD, "0.4")),
        )
        assertEquals(BigDecimal("82.5688"), medio)
    }

    @Test
    fun soloConLaPartidaEsSuPrecioMedio() {
        assertEquals(BigDecimal("88.4000"), Posicion.precioMedio(listOf(partida(WORLD, "142.5", "88.40", "2026-01-01")), emptyList()))
    }

    @Test
    fun unaCompraQueAunCuentaACosteNoEntraEnElPrecioMedio() {
        // La de 30 € aún no tiene precio ni participaciones: 50 € entre 0,5.
        val medio = Posicion.precioMedio(
            emptyList(),
            listOf(compra("m1", "2026-09-08", "50", WORLD, "0.5"), compra("m2", "2026-09-15", "30", WORLD, null)),
        )
        assertEquals(BigDecimal("100.0000"), medio)
    }

    @Test
    fun sinParticipacionesNoHayPrecioMedio() {
        assertNull(Posicion.precioMedio(emptyList(), emptyList()))
        assertNull(Posicion.precioMedio(emptyList(), listOf(compra("m1", "2026-09-08", "50", WORLD, null))))
    }

    @Test
    fun loAportadoHastaUnDiaEsLaPartidaMasLasComprasHechasHastaEntonces() {
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-01"), partida(Datos.SP500, "1.5", "33.335", "2026-01-01"))
        val compras = listOf(
            compra("m1", "2026-09-08", "50", WORLD, "0.5"),
            compra("m2", "2026-09-15", "30", null, null),
            compra("m3", "2026-09-22", "50", WORLD, "0.4"),
        )
        // La partida: 800 € y 1,5 × 33,335 = 50,0025 €, que son 50,00 €.
        assertEquals(euros("850.00"), Posicion.aportadoHasta(d("2026-09-07"), partida, compras))
        assertEquals(euros("900.00"), Posicion.aportadoHasta(d("2026-09-08"), partida, compras))
        // La compra sin ETF también es dinero aportado.
        assertEquals(euros("930.00"), Posicion.aportadoHasta(d("2026-09-21"), partida, compras))
        assertEquals(euros("980.00"), Posicion.aportadoHasta(d("2026-10-01"), partida, compras))
        assertEquals(Dinero.CERO, Posicion.aportadoHasta(d("2026-10-01"), emptyList(), emptyList()))
    }

    @Test
    fun loAportadoHastaHoyEsElInvertidoDeLaValoracion() {
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-01"))
        val compras = listOf(compra("m1", "2026-09-08", "50", WORLD, "0.5"), compra("m2", "2026-09-15", "30", null, null))
        val hoy = d("2026-10-01")
        val valoracion = Valoracion.valorar(hoy, partida, compras, Datos.precios(Datos.precio(WORLD, "2026-09-30", "100")))
        assertEquals(valoracion.invertido, Posicion.aportadoHasta(hoy, partida, compras))
    }
}
