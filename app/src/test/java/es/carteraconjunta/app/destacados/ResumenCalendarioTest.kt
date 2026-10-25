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
        // Ese saldo se alcanza el 21 y se queda así hasta el 27: la frase dice desde cuándo no baja.
        assertTrue(r.minimoDesdeAntes)
        // Si lo más bajo es el mismo día antes de la nómina, no hay «desde».
        val justo = tramo(d("2026-10-27"), 50_000, 20_000, 20_000, d("2026-10-27"))
        val alFinal = ResumenCalendario.de(calendario(tramo(hasta, 50_000, 90_000, 20_000, d("2026-10-27")), nomina, justo))
        assertTrue((alFinal as ResumenCalendario.Llega).minimoAlLlegar)
        assertFalse(alFinal.minimoDesdeAntes)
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

    /**
     * Bajo la cifra grande (decidido por el dueño el 25 de octubre de 2026): el saldo de hoy siempre, y lo más bajo con su
     * día si cae un día distinto del de la cifra grande, aunque sea la misma cifra (el saldo se queda ahí hasta el final).
     */
    @Test
    fun bajoLaCifraGrandeVanElSaldoDeHoyYLoMasBajoSiEsOtroDia() {
        // Con nómina: el tramo acaba el día antes de ella. Lo más bajo, el 20.
        val antes = tramo(d("2026-10-27"), 50_000, 34_000, 12_000, d("2026-10-20"))
        assertEquals(
            FilasDelSaldo(Dinero(50_000), Dinero(12_000), d("2026-10-20")),
            FilasDelSaldo.de(calendario(tramo(hasta, 50_000, 90_000, 5_000, d("2026-11-20")), nomina, antes)),
        )
        // Lo más bajo es el último día del tramo: ya lo dice la cifra grande.
        val alFinal = tramo(d("2026-10-27"), 50_000, 20_000, 20_000, d("2026-10-27"))
        assertEquals(FilasDelSaldo(Dinero(50_000), null, null), FilasDelSaldo.de(calendario(tramo(hasta, 50_000, 90_000, 20_000, d("2026-10-27")), nomina, alFinal)))
        // Sin nómina, los 60 días: lo más bajo llega el 5 de noviembre y se queda así hasta el final (la misma cifra que
        // la grande, otro día): se dice, con su día.
        assertEquals(
            FilasDelSaldo(Dinero(50_000), Dinero(40_000), d("2026-11-05")),
            FilasDelSaldo.de(calendario(tramo(hasta, 50_000, 40_000, 40_000, d("2026-11-05")), null, null)),
        )
        // Lo más bajo es hoy (lo que se espera hoy lo baja): las dos filas.
        assertEquals(
            FilasDelSaldo(Dinero(50_000), Dinero(45_000), hoy),
            FilasDelSaldo.de(calendario(tramo(hasta, 50_000, 90_000, 45_000, hoy), null, null)),
        )
        // Lo más bajo es hoy y es el saldo de hoy (no baja nunca): la fila «Hoy» ya lo dice.
        assertEquals(
            FilasDelSaldo(Dinero(50_000), null, null),
            FilasDelSaldo.de(calendario(tramo(hasta, 50_000, 50_000, 50_000, hoy), null, null)),
        )
        // La nómina llega hoy: el tramo no tiene días y solo queda el saldo de hoy.
        val vacio = TramoDeSaldo(hoy, hoy.minusDays(1), Dinero(50_000), Dinero(50_000), Dinero(50_000), hoy, null, false)
        assertEquals(FilasDelSaldo(Dinero(50_000), null, null), FilasDelSaldo.de(calendario(tramo(hasta, 50_000, 90_000, 50_000, hoy), nomina, vacio)))
        // Sin saldo, nada.
        assertNull(FilasDelSaldo.de(calendario(null, nomina, null)))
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
