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
import es.carteraconjunta.core.inversiones.Datos.precios
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * Cuadrar con Trade Republic: las participaciones de verdad sustituyen a las estimadas desde su día. Cifras inventadas
 * y hechas a mano.
 *
 * Persona 1, MSCI World: partida de 10 a 90 € el 2 de enero (900,00 €) y cuatro compras de 50 €:
 *   5 ene → 0,500000 · 12 ene → 0,625000 · 19 ene → sin precio aún · 26 ene → 0,400000
 * El 20 de enero copia de Trade Republic que tiene 11,6400 participaciones.
 */
class CuadresTest {

    private val partidas = listOf(partida(WORLD, "10", "90", "2026-01-02"))
    private val compras = listOf(
        compra("c1", "2026-01-05", "50.00", WORLD, "0.500000"),
        compra("c2", "2026-01-12", "50.00", WORLD, "0.625000"),
        compra("c3", "2026-01-19", "50.00", WORLD, null),
        compra("c4", "2026-01-26", "50.00", WORLD, "0.400000"),
    )
    private val historico = precios(precio(WORLD, "2026-01-16", "95"), precio(WORLD, "2026-01-30", "100"))
    private val elVeinte = listOf(cuadre(WORLD, "2026-01-20", "11.6400"))

    private fun world(v: ValoracionTotal) = v.p1.etfs.single { it.isin == WORLD }

    private fun igual(esperado: String, real: BigDecimal) =
        assertEquals("esperaba $esperado y es $real", 0, BigDecimal(esperado).compareTo(real))

    @Test
    fun sinCuadreLasParticipacionesSonLaPartidaMasLasEstimadas() {
        val etf = world(Valoracion.valorar(d("2026-01-31"), partidas, compras, historico))
        igual("11.525", etf.participaciones)
        // 11,525 × 100 más la compra que aún cuenta a coste.
        assertEquals(euros("1202.50"), etf.valor)
        assertEquals(euros("1100.00"), etf.invertido)
        assertEquals(euros("50.00"), etf.aCoste)
        assertTrue(etf.estimada)
        assertNull(etf.cuadre)
    }

    @Test
    fun desdeElCuadreCuentanLasDeVerdadMasLasComprasPosteriores() {
        val etf = world(Valoracion.valorar(d("2026-01-31"), partidas, compras, historico, cuadres = elVeinte))
        // Las 11,64 de verdad ya llevan dentro las tres primeras compras, también la que no tenía precio.
        igual("12.04", etf.participaciones)
        assertEquals(euros("1204.00"), etf.valor)
        assertEquals(Dinero.CERO, etf.aCoste)
        // Lo invertido es dinero que salió de la cuenta: no cambia por cuadrar.
        assertEquals(euros("1100.00"), etf.invertido)
        // Hay una compra posterior al cuadre: vuelve a ser una estimación.
        assertTrue(etf.estimada)
        assertEquals(d("2026-01-20"), etf.cuadre)
    }

    @Test
    fun recienCuadradaNoEsUnaEstimacion() {
        val v = Valoracion.valorar(d("2026-01-23"), partidas, compras, historico, cuadres = elVeinte)
        val etf = world(v)
        igual("11.64", etf.participaciones)
        // 11,64 × 95 = 1.105,80 €.
        assertEquals(euros("1105.80"), etf.valor)
        assertEquals(euros("1050.00"), etf.invertido)
        assertFalse(etf.estimada)
        assertFalse(v.p1.estimada)
        assertFalse(v.estimada)
    }

    @Test
    fun antesDelDiaDelCuadreMandaLaEstimacion() {
        val etf = world(Valoracion.valorar(d("2026-01-19"), partidas, compras, historico, cuadres = elVeinte))
        igual("11.125", etf.participaciones)
        assertEquals(euros("50.00"), etf.aCoste)
        assertTrue(etf.estimada)
        assertNull(etf.cuadre)
    }

    @Test
    fun unaCompraDelMismoDiaDelCuadreYaVaDentro() {
        val delDiecinueve = listOf(cuadre(WORLD, "2026-01-19", "11.6400"))
        val etf = world(Valoracion.valorar(d("2026-01-23"), partidas, compras, historico, cuadres = delDiecinueve))
        igual("11.64", etf.participaciones)
        assertEquals(Dinero.CERO, etf.aCoste)
        assertFalse(etf.estimada)
    }

    @Test
    fun mandaElUltimoCuadreHastaEseDia() {
        val dos = elVeinte + cuadre(WORLD, "2026-01-28", "12.0300")
        igual("12.03", world(Valoracion.valorar(d("2026-01-31"), partidas, compras, historico, cuadres = dos)).participaciones)
        assertFalse(world(Valoracion.valorar(d("2026-01-31"), partidas, compras, historico, cuadres = dos)).estimada)
        // El día 27 aún no se había hecho el segundo.
        igual("12.04", world(Valoracion.valorar(d("2026-01-27"), partidas, compras, historico, cuadres = dos)).participaciones)
    }

    @Test
    fun conElPrecioMedioDelBrokerTambienLoInvertidoEsElSuyo() {
        // Trade Republic dice 11,64 participaciones a 90,10 € de media: 1.048,764 → 1.048,76 €.
        val conMedio = listOf(cuadre(WORLD, "2026-01-20", "11.6400", "90.10"))
        val etf = world(Valoracion.valorar(d("2026-01-31"), partidas, compras, historico, cuadres = conMedio))
        igual("12.04", etf.participaciones)
        assertEquals(euros("1098.76"), etf.invertido)
        // (11,64 × 90,10 + 50) / 12,04 = 91,2595…
        assertEquals(BigDecimal("91.2595"), Posicion.precioMedio(partidas, compras, conMedio))
        assertEquals(euros("1048.76"), Posicion.aportadoHasta(d("2026-01-25"), partidas, compras, conMedio))
        // Antes del cuadre, lo aportado sigue saliendo de la partida y las compras.
        assertEquals(euros("1000.00"), Posicion.aportadoHasta(d("2026-01-12"), partidas, compras, conMedio))
    }

    @Test
    fun elPrecioMedioUsaLasParticipacionesDeVerdad() {
        // 1.100 € pagados entre 12,04 participaciones: la compra sin precio ya va dentro del cuadre y cuenta.
        assertEquals(BigDecimal("91.3621"), Posicion.precioMedio(partidas, compras, elVeinte))
        // Sin cuadre, la compra sin precio no entra: 1.050 € entre 11,525.
        assertEquals(BigDecimal("91.1063"), Posicion.precioMedio(partidas, compras))
    }

    @Test
    fun sinEstimacionesCuentaElUltimoDatoReal() {
        val etf = world(Valoracion.valorar(d("2026-01-31"), partidas, compras, historico, conEstimadas = false, cuadres = elVeinte))
        igual("11.64", etf.participaciones)
        assertEquals(euros("1164.00"), etf.valor)
        // La partida y las tres compras que el cuadre ya recoge.
        assertEquals(euros("1050.00"), etf.invertido)
        assertFalse(etf.estimada)
        // Sin cuadre, como siempre: solo la partida.
        val sin = world(Valoracion.valorar(d("2026-01-31"), partidas, compras, historico, conEstimadas = false))
        igual("10", sin.participaciones)
        assertEquals(euros("900.00"), sin.invertido)
    }

    @Test
    fun unCuadreAnteriorALaPartidaNoCuenta() {
        // La partida se volvió a apuntar el día 22 (un CSV, por ejemplo): es un dato más reciente que el cuadre.
        val nueva = listOf(partida(WORLD, "11.70", "90.50", "2026-01-22"))
        val posteriores = compras.filter { it.fecha.isAfter(d("2026-01-22")) }
        val etf = world(Valoracion.valorar(d("2026-01-31"), nueva, posteriores, historico, cuadres = elVeinte))
        igual("12.10", etf.participaciones)
        assertNull(etf.cuadre)
    }

    @Test
    fun cadaPersonaYCadaEtfTienenSuCuadre() {
        val todas = partidas + partida(WORLD, "2", "85", "2026-01-02", Persona.P2) + partida(SP500, "3", "40", "2026-01-02")
        val v = Valoracion.valorar(d("2026-01-23"), todas, compras, precios(precio(WORLD, "2026-01-16", "95"), precio(WORLD, "2026-01-30", "100"), precio(SP500, "2026-01-16", "50")), cuadres = elVeinte)
        igual("11.64", world(v).participaciones)
        igual("2", v.p2.etfs.single().participaciones)
        igual("3", v.p1.etfs.single { it.isin == SP500 }.participaciones)
        // Juntando a los dos, el World no está cuadrado del todo: a la persona 2 le falta.
        val juntos = v.etfs.single { it.isin == WORLD }
        igual("13.64", juntos.participaciones)
        assertNull(juntos.cuadre)
        assertEquals(d("2026-01-20"), world(v).cuadre)
    }

    @Test
    fun unCuadreSinPartidaNiComprasTambienEsUnaPosicion() {
        // Participaciones que la app no vio llegar (un regalo, una compra de antes de conectar el banco).
        val v = Valoracion.valorar(d("2026-01-23"), emptyList(), emptyList(), historico, cuadres = elVeinte)
        val etf = world(v)
        igual("11.64", etf.participaciones)
        assertEquals(euros("1105.80"), etf.valor)
        assertEquals(Dinero.CERO, etf.invertido)
        assertFalse(etf.estimada)
    }

    @Test
    fun lasParticipacionesDeCadaDiaSiguenLaMismaRegla() {
        val tenencia = Tenencia(Persona.P1, WORLD, partidas, compras, elVeinte)
        assertEquals(d("2026-01-02"), tenencia.desde)
        assertNull(tenencia.participacionesEn(d("2026-01-01")))
        igual("10", tenencia.participacionesEn(d("2026-01-02"))!!)
        igual("10.5", tenencia.participacionesEn(d("2026-01-05"))!!)
        igual("11.125", tenencia.participacionesEn(d("2026-01-19"))!!)
        igual("11.64", tenencia.participacionesEn(d("2026-01-20"))!!)
        igual("12.04", tenencia.participacionesEn(d("2026-01-26"))!!)
        // Sin partida, la posición empieza con la primera compra.
        val sinPartida = Tenencia(Persona.P1, WORLD, emptyList(), compras, emptyList())
        assertEquals(d("2026-01-05"), sinPartida.desde)
        assertNull(sinPartida.participacionesEn(d("2026-01-04")))
        igual("0.5", sinPartida.participacionesEn(d("2026-01-05"))!!)
    }

    @Test
    fun laFotoDelDiaUsaLosCuadres() {
        val foto = FotoDiaria.hacer(
            java.time.Instant.parse("2026-01-23T10:00:00Z"), partidas, compras, historico, emptyList(), elVeinte,
        )
        assertEquals(euros("1105.80"), foto.valorCartera)
        assertFalse(foto.estimada)
    }
}
