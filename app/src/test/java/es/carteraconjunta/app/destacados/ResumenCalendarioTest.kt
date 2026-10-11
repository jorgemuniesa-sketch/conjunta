package es.carteraconjunta.app.destacados

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Calendario
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.analisis.TramoDeSaldo
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Lo que dice la frase del calendario, con calendarios hechos a mano. Hoy es el 3 de octubre de 2026. */
class ResumenCalendarioTest {

    private val hoy = LocalDate.parse("2026-10-03")
    private val hasta = hoy.plusDays(Calendario.HORIZONTE_DIAS)
    private fun d(texto: String) = LocalDate.parse(texto)

    private fun tramo(
        hasta: LocalDate,
        inicial: Long,
        final: Long,
        minimo: Long,
        diaMinimo: LocalDate,
        primerNegativo: LocalDate? = null,
        aproximado: Boolean = false,
    ) = TramoDeSaldo(hoy, hasta, Dinero(inicial), Dinero(final), Dinero(minimo), diaMinimo, primerNegativo, aproximado)

    private val nomina = Previsto(
        ClasePrevisto.INGRESO, "ana", "NOMINA INVENTADA", "nomina inventada", Categoria.NOMINA, d("2026-10-28"), Dinero(224_000),
        entra = true, variable = false, cadaMeses = 1, atrasado = false,
    )

    private fun calendario(total: TramoDeSaldo?, nomina: Previsto?, hastaLaNomina: TramoDeSaldo?) = Calendario(
        vista = Vista.CONJUNTA,
        hoy = hoy,
        desde = d("2026-10-01"),
        hasta = hasta,
        dias = emptyList(),
        cuentas = emptyList(),
        total = total,
        nomina = nomina,
        nominaEnLaVista = false,
        hastaLaNomina = hastaLaNomina,
        conSeries = true,
    )

    @Test
    fun llegaALaNominaConLoQueQuedaYLoMasBajo() {
        val antes = tramo(d("2026-10-27"), 50_000, 34_000, 12_000, d("2026-10-20"), aproximado = true)
        val r = ResumenCalendario.de(calendario(tramo(hasta, 50_000, 90_000, 12_000, d("2026-10-20")), nomina, antes))

        r as ResumenCalendario.Llega
        assertEquals(d("2026-10-28"), r.nomina)
        assertEquals(Dinero(34_000), r.conCuanto)
        assertEquals(Dinero(12_000), r.minimo)
        assertEquals(d("2026-10-20"), r.diaMinimo)
        assertTrue(r.aproximado)
        assertFalse(r.minimoAlLlegar)
        assertFalse(r.enNegativo)
    }

    @Test
    fun siLoMasBajoEsConLoQueLlegaNoSeDiceDosVeces() {
        val antes = tramo(d("2026-10-27"), 50_000, 20_000, 20_000, d("2026-10-21"))
        val r = ResumenCalendario.de(calendario(tramo(hasta, 50_000, 90_000, 20_000, d("2026-10-21")), nomina, antes))

        assertTrue((r as ResumenCalendario.Llega).minimoAlLlegar)
    }

    @Test
    fun noLlegaYDiceCuantosDiasAntesDeLaNomina() {
        val antes = tramo(d("2026-10-27"), 50_000, -8_500, -8_500, d("2026-10-26"), primerNegativo = d("2026-10-26"))
        val r = ResumenCalendario.de(calendario(tramo(hasta, 50_000, 90_000, -8_500, d("2026-10-26"), d("2026-10-26")), nomina, antes))

        r as ResumenCalendario.NoLlega
        assertEquals(2, r.diasAntes)
        assertTrue(r.unSoloDia)
        assertFalse(r.yaEnNegativo)
        assertTrue(r.enNegativo)
        assertEquals(Dinero(-8_500), r.minimo)
    }

    @Test
    fun yaEnNegativoHoy() {
        val antes = tramo(d("2026-10-27"), -2_000, -9_000, -9_000, d("2026-10-15"), primerNegativo = hoy)
        val r = ResumenCalendario.de(calendario(tramo(hasta, -2_000, 90_000, -9_000, d("2026-10-15"), hoy), nomina, antes))

        r as ResumenCalendario.NoLlega
        assertTrue(r.yaEnNegativo)
        assertEquals(Dinero(-2_000), r.saldoHoy)
        assertFalse(r.unSoloDia)
        assertEquals(25, r.diasAntes)
    }

    @Test
    fun sinNominaMiraLosSesentaDias() {
        val bien = ResumenCalendario.de(calendario(tramo(hasta, 50_000, 40_000, 30_000, d("2026-11-05")), null, null))
        bien as ResumenCalendario.SinNomina
        assertEquals(hasta, bien.hasta)
        assertEquals(Dinero(30_000), bien.minimo)

        val mal = ResumenCalendario.de(calendario(tramo(hasta, 50_000, 40_000, -1_000, d("2026-11-05"), d("2026-11-04")), null, null))
        mal as ResumenCalendario.SinNominaEnNegativo
        assertEquals(d("2026-11-04"), mal.primerDia)
        assertFalse(mal.yaEnNegativo)
    }

    @Test
    fun sinSaldoNoHayFrase() {
        assertNull(ResumenCalendario.de(calendario(null, nomina, null)))
    }

    @Test
    fun lasCifrasDeLasCasillasCabenEnPocoSitio() {
        assertEquals("+2.240", CifraDeDia.corta(Dinero(224_000)))
        assertEquals("-890", CifraDeDia.corta(Dinero(-89_000)))
        assertEquals("-9", CifraDeDia.corta(Dinero(-899)))
        assertEquals("+1", CifraDeDia.corta(Dinero(50)))
        assertEquals("0", CifraDeDia.corta(Dinero(-49)))
        assertEquals("+9.999", CifraDeDia.corta(Dinero(999_949)))
        assertEquals("-12 mil", CifraDeDia.corta(Dinero(-1_240_000)))
    }
}
