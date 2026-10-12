package es.carteraconjunta.core.banco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NombreCuentaTest {

    @Test
    fun unCodigoDelTipoDeCuentaNoEsUnNombre() {
        assertEquals("Trade Republic", NombreCuenta.legible("checking_account", "Trade Republic"))
        assertEquals("Trade Republic", NombreCuenta.legible("CHECKING_ACCOUNT", "Trade Republic"))
        assertEquals("Trade Republic", NombreCuenta.legible("CACC", "Trade Republic"))
        assertEquals("Banco Inventado (ahorro)", NombreCuenta.legible("savings_account", "Banco Inventado"))
        assertEquals("Ibercaja", NombreCuenta.legible("  ", "Ibercaja"))
        assertEquals("Ibercaja", NombreCuenta.legible(null, "Ibercaja"))
    }

    @Test
    fun unNombreDeVerdadSeDejaComoEsta() {
        assertEquals("Cuenta Vamos", NombreCuenta.legible("Cuenta Vamos", "Ibercaja"))
        assertEquals("Cuenta Nómina", NombreCuenta.legible(" Cuenta Nómina ", "Ibercaja"))
        assertFalse(NombreCuenta.esCodigo("Cuenta corriente"))
        assertFalse(NombreCuenta.esCodigo("CUENTA_INVENTADA 2"))
        assertTrue(NombreCuenta.esCodigo("investment_cash_account"))
    }

    @Test
    fun alConectarseSeEligeElPrimerNombreDeVerdad() {
        assertEquals("Trade Republic", NombreCuenta.elegir("Trade Republic", null, "checking_account"))
        assertEquals("Cuenta Vamos", NombreCuenta.elegir("Ibercaja", "Cuenta Vamos", "checking_account"))
        assertEquals("Depósito", NombreCuenta.elegir("Ibercaja", "checking_account", "Depósito"))
        assertEquals("Ibercaja", NombreCuenta.elegir("Ibercaja", null, null))
    }
}
