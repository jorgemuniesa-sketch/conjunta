package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.inversiones.PuntoMercado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Cómo se escribe y se dibuja «Cómo va la bolsa», sin Android. Cifras inventadas. */
class MercadoTextosTest {

    private fun d(texto: String) = LocalDate.parse(texto)

    private fun periodo(periodo: PeriodoMercado) = MercadoDePeriodo(
        periodo, d("2026-09-02"), d("2026-10-02"), Dinero(100), BigDecimal("1.00"), Dinero(10_000), Dinero.CERO, false, emptyList(), emptyList(),
    )

    private fun mapa(vararg periodos: PeriodoMercado) = periodos.associateWith { periodo(it) }

    private fun serie(vararg indices: String) = indices.mapIndexed { i, indice -> PuntoMercado(d("2026-09-01").plusDays(i.toLong()), BigDecimal(indice)) }

    @Test
    fun seAbreConElMesSiSePuedeContar() {
        assertEquals(PeriodoMercado.MES, TextosMercado.periodoDeFabrica(mapa(*PeriodoMercado.entries.toTypedArray())))
        assertEquals(PeriodoMercado.MES, TextosMercado.periodoDeFabrica(mapa(PeriodoMercado.DIA, PeriodoMercado.MES, PeriodoMercado.TODO)))
    }

    @Test
    fun sinElMesSeAbreConElMasLargoQueNoSeaTodo() {
        assertEquals(PeriodoMercado.SEMANA, TextosMercado.periodoDeFabrica(mapa(PeriodoMercado.DIA, PeriodoMercado.SEMANA, PeriodoMercado.TODO)))
        // En enero, con precios desde el último cierre del año pasado: aún no hay un mes, pero sí el año.
        assertEquals(
            PeriodoMercado.ANO_EN_CURSO,
            TextosMercado.periodoDeFabrica(mapa(PeriodoMercado.DIA, PeriodoMercado.SEMANA, PeriodoMercado.ANO_EN_CURSO, PeriodoMercado.TODO)),
        )
    }

    @Test
    fun siSoloHayUnoEsEseYSinNingunoNoHayNada() {
        assertEquals(PeriodoMercado.TODO, TextosMercado.periodoDeFabrica(mapa(PeriodoMercado.TODO)))
        assertEquals(PeriodoMercado.DIA, TextosMercado.periodoDeFabrica(mapa(PeriodoMercado.DIA)))
        assertNull(TextosMercado.periodoDeFabrica(emptyMap()))
    }

    @Test
    fun lasFechasSeEscribenALaEspanola() {
        assertEquals("2\u00A0oct", TextosMercado.dia(d("2026-10-02")))
        assertEquals("2\u00A0oct 2026", TextosMercado.dia(d("2026-10-02"), conAno = true))
        assertEquals("2 de octubre", TextosMercado.diaDicho(d("2026-10-02")))
        assertEquals("2 de octubre de 2026", TextosMercado.diaDicho(d("2026-10-02"), conAno = true))
        assertEquals("vie 2\u00A0oct", TextosMercado.diaCorto(d("2026-10-02")))
        assertEquals("mié 30\u00A0sept", TextosMercado.diaCorto(d("2026-09-30")))
        assertEquals("sáb 3\u00A0ene", TextosMercado.diaCorto(d("2026-01-03")))
    }

    @Test
    fun losExtremosLlevanElAnoSoloSiCambia() {
        assertEquals("2\u00A0sept" to "2\u00A0oct", TextosMercado.extremos(d("2026-09-02"), d("2026-10-02")))
        assertEquals("31\u00A0dic 2025" to "2\u00A0oct 2026", TextosMercado.extremos(d("2025-12-31"), d("2026-10-02")))
        assertEquals("2 de septiembre" to "2 de octubre", TextosMercado.extremos(d("2026-09-02"), d("2026-10-02"), dicho = true))
    }

    @Test
    fun lasCifrasDichasConPalabrasVanSinSigno() {
        assertEquals("1,46\u00A0%", TextosMercado.porcentajeSinSigno(BigDecimal("1.46")))
        assertEquals("0,30\u00A0%", TextosMercado.porcentajeSinSigno(BigDecimal("-0.3")))
        assertEquals("412,30\u00A0€", TextosMercado.importeSinSigno(Dinero(41_230)))
        assertEquals("1.200,05\u00A0€", TextosMercado.importeSinSigno(Dinero(-120_005)))
    }

    @Test
    fun conMenosDeTresPuntosNoHayLinea() {
        assertNull(TrazoMercado.de(emptyList()))
        assertNull(TrazoMercado.de(serie("100.00", "101.92")))
    }

    @Test
    fun laLineaQueSoloSubeTieneElPuntoDePartidaAbajo() {
        val trazo = TrazoMercado.de(serie("100.00", "101.00", "104.00"))!!
        assertEquals(listOf(0f to 0f, 0.5f to 0.25f, 1f to 1f), trazo.puntos)
        assertEquals(0f, trazo.base)
        assertEquals(BigDecimal("4.00"), trazo.maximo)
        assertEquals(d("2026-09-03"), trazo.diaMaximo)
        // Lo más bajo es el propio principio.
        assertEquals(0, trazo.minimo.signum())
        assertEquals(d("2026-09-01"), trazo.diaMinimo)
        assertEquals(BigDecimal("4.00"), trazo.final)
    }

    @Test
    fun laLineaQueCruzaDejaElPuntoDePartidaEnSuSitio() {
        // De 100 baja a 98, sube a 106 y acaba en 99: el eje va de 98 a 106 y el 100 queda a un cuarto de altura.
        val trazo = TrazoMercado.de(serie("100.00", "98.00", "106.00", "99.00"))!!
        assertEquals(0.25f, trazo.base)
        assertEquals(listOf(0.25f, 0f, 1f, 0.125f), trazo.puntos.map { it.second })
        assertEquals(BigDecimal("6.00"), trazo.maximo)
        assertEquals(BigDecimal("-2.00"), trazo.minimo)
        assertEquals(d("2026-09-02"), trazo.diaMinimo)
        assertEquals(BigDecimal("-1.00"), trazo.final)
    }

    @Test
    fun laLineaQueSoloBajaTieneElPuntoDePartidaArriba() {
        val trazo = TrazoMercado.de(serie("100.00", "97.00", "96.00"))!!
        assertEquals(1f, trazo.base)
        assertEquals(0f, trazo.puntos.last().second)
        assertEquals(0, trazo.maximo.signum())
    }

    @Test
    fun laLineaPlanaVaPorElCentro() {
        val trazo = TrazoMercado.de(serie("100.00", "100.00", "100.00"))!!
        assertEquals(0.5f, trazo.base)
        assertEquals(listOf(0.5f, 0.5f, 0.5f), trazo.puntos.map { it.second })
        assertEquals(0, trazo.final.signum())
    }

    @Test
    fun losDiasSinCierreDejanSuHuecoEnLaLinea() {
        // Viernes, lunes y martes: el fin de semana ocupa su sitio en el tiempo.
        val trazo = TrazoMercado.de(
            listOf(
                PuntoMercado(d("2026-09-25"), BigDecimal("100.00")),
                PuntoMercado(d("2026-09-28"), BigDecimal("101.00")),
                PuntoMercado(d("2026-09-29"), BigDecimal("102.00")),
            ),
        )!!
        assertEquals(listOf(0f, 0.75f, 1f), trazo.puntos.map { it.first })
    }
}
