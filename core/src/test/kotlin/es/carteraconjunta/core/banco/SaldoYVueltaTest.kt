package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SaldoYVueltaTest {

    private fun saldo(tipo: String, importe: String, moneda: String = "EUR", fecha: String? = null) =
        SaldoJson(balanceAmount = ImporteJson(moneda, importe), balanceType = tipo, referenceDate = fecha)

    @Test
    fun `prefiere el saldo contable`() {
        val elegido = SeleccionSaldo.elegir(listOf(saldo("ITAV", "3500.00"), saldo("XPCD", "10"), saldo("CLBD", "1200.10", fecha = "2026-10-01")))!!
        assertEquals("CLBD", elegido.tipo)
        assertEquals(Dinero(120010), elegido.importe)
        assertEquals(LocalDate.of(2026, 10, 1), elegido.fecha)
    }

    @Test
    fun `del mismo tipo gana el mas reciente y se filtra por moneda`() {
        val saldos = listOf(
            saldo("CLBD", "1", fecha = "2026-09-30"),
            saldo("CLBD", "2", fecha = "2026-10-01"),
            saldo("ITBD", "99", moneda = "USD"),
        )
        assertEquals(Dinero(200), SeleccionSaldo.elegir(saldos, "EUR")!!.importe)
        assertEquals("ITBD", SeleccionSaldo.elegir(saldos)!!.tipo)
        assertNull(SeleccionSaldo.elegir(emptyList()))
        assertEquals("OTHR", SeleccionSaldo.elegir(listOf(saldo("OTHR", "-5.00")))!!.tipo)
    }

    @Test
    fun `vuelta del banco con code y state correctos`() {
        val v = VueltaBanco.leer("https://example.invalid/vuelta?state=abc%2D1&code=c%C3%B3digo-1", "abc-1")
        assertEquals("código-1", (v as VueltaBanco.Autorizada).code)
        val propia = VueltaBanco.leer("carteraconjunta://banco?code=x&state=s", "s")
        assertTrue(propia is VueltaBanco.Autorizada)
    }

    @Test
    fun `vuelta con state equivocado, cancelada o sin datos`() {
        assertSame(VueltaBanco.StateNoValido, VueltaBanco.leer("https://e.invalid/?code=x&state=otro", "s"))
        assertSame(VueltaBanco.StateNoValido, VueltaBanco.leer("https://e.invalid/?code=x", "s"))
        assertSame(VueltaBanco.StateNoValido, VueltaBanco.leer("https://e.invalid/?code=x&state=", ""))
        val cancelada = VueltaBanco.leer("https://e.invalid/?state=s&error=access_denied&error_description=Cancelled+by+user", "s")
        cancelada as VueltaBanco.Cancelada
        assertEquals("access_denied", cancelada.error)
        assertEquals("Cancelled by user", cancelada.descripcion)
        assertSame(VueltaBanco.NoValida, VueltaBanco.leer("https://e.invalid/", "s"))
        assertSame(VueltaBanco.NoValida, VueltaBanco.leer("https://e.invalid/?state=s", "s"))
    }

    @Test
    fun `cabeceras de presencia todas o ninguna`() {
        val psu = CabecerasPsu(ipAddress = "192.0.2.10", userAgent = "CarteraConjunta/1")
        assertEquals(setOf("Psu-Ip-Address", "Psu-User-Agent"), psu.paraBanco(listOf("Psu-Ip-Address")).keys)
        assertEquals(2, psu.paraBanco(emptyList()).size)
        assertTrue(psu.paraBanco(listOf("Psu-Ip-Address", "Psu-Geo-Location")).isEmpty())
        assertTrue(CabecerasPsu().paraBanco(emptyList()).isEmpty())
    }
}
