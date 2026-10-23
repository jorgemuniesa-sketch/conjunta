package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.PropuestaCsv.Modo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * Importar un CSV de Trade Republic sin perder la partida. Datos inventados: Luis apuntó el 15 de octubre de 2026 que
 * tenía 10 participaciones del World y 2 del S&P 500.
 */
class PropuestaCsvTest {

    private val cabecera = "datetime,date,category,type,symbol,shares,amount,fee,transaction_id"
    private fun archivo(vararg filas: String) = (listOf(cabecera) + filas).joinToString("\n")
    private val partidaLuis = listOf(partida(WORLD, "10", "80", "2026-10-15"), partida(SP500, "2", "400", "2026-10-15"))

    private fun proponer(texto: String, partida: List<es.carteraconjunta.core.modelo.Participaciones> = partidaLuis, compras: List<es.carteraconjunta.core.modelo.Compra> = emptyList()) =
        PropuestaCsv.de(Persona.P1, CsvTradeRepublic.importar(texto, Persona.P1, emptyList()), partida, compras, emptyList())

    private fun num(texto: String) = BigDecimal(texto)

    @Test
    fun unCsvQueEmpiezaDespuesDeLaPartidaEsUnCuadreYNoBorraNada() {
        // Solo las dos últimas semanas: un plan del World el 16 y el 23 (como «SAVINGS_PLAN», que antes no contaba).
        val texto = archivo(
            "2026-10-16T07:30:00Z,2026-10-16,TRADING,SAVINGS_PLAN,IE00B4L5Y983,0.3,-30.00,,t-1",
            "2026-10-23T07:30:00Z,2026-10-23,TRADING,SAVINGS_PLAN,IE00B4L5Y983,0.29,-30.00,,t-2",
        )
        // La app ya contaba la compra del 16 con el cierre de ese día.
        val compras = listOf(compra("m1", "2026-10-16", "30.00", WORLD, "0.31"))
        val p = proponer(texto, compras = compras)
        // Antes del CSV había 10; con sus filas, 10,59. La partida no cambia y el S&P 500, que no sale, tampoco.
        assertTrue(p.partidas.isEmpty())
        val cuadre = p.cuadres.single()
        assertEquals(WORLD, cuadre.isin)
        assertEquals(d("2026-10-23"), cuadre.fecha)
        assertEquals(0, num("10.59").compareTo(cuadre.participaciones))
        val linea = p.lineas.single()
        assertEquals(Modo.CUADRE, linea.modo)
        assertEquals(0, num("10.31").compareTo(linea.antes))
        assertEquals(0, num("10.59").compareTo(linea.despues))
    }

    @Test
    fun unCsvDesdeElPrincipioEsLaNuevaPartida() {
        val texto = archivo(
            "2026-03-02T10:00:00Z,2026-03-02,TRADING,BUY,IE00B4L5Y983,10,-800.00,-1.00,t-1",
            "2026-10-20T07:30:00Z,2026-10-20,TRADING,BUY,IE00B4L5Y983,0.5,-50.00,,t-2",
        )
        val p = proponer(texto)
        assertTrue(p.cuadres.isEmpty())
        val nueva = p.partidas.single()
        assertEquals(WORLD, nueva.isin)
        assertEquals(0, num("10.5").compareTo(nueva.participaciones))
        assertEquals(d("2026-10-20"), nueva.aFecha)
        assertEquals(Modo.PARTIDA, p.lineas.single().modo)
        // El S&P 500, que el CSV no menciona, no sale en la propuesta: no se borra.
        assertFalse(p.lineas.any { it.isin == SP500 })
    }

    @Test
    fun unaPartidaMasRecienteQueElCsvSeQueda() {
        val texto = archivo("2026-09-01T10:00:00Z,2026-09-01,TRADING,BUY,IE00B4L5Y983,9,-720.00,,t-1")
        val p = proponer(texto)
        assertFalse(p.cambia)
        assertEquals(Modo.SE_QUEDA, p.lineas.single().modo)
        assertFalse(p.lineas.single().cambia)
    }

    @Test
    fun sinPartidaElCsvEsLaPartida() {
        val texto = archivo("2026-09-01T10:00:00Z,2026-09-01,TRADING,BUY,IE00B4L5Y983,9,-720.00,,t-1")
        val p = proponer(texto, partida = emptyList())
        assertEquals(1, p.partidas.size)
        assertEquals(0, BigDecimal.ZERO.compareTo(p.lineas.single().antes))
        assertTrue(p.lineas.single().cambia)
    }
}
