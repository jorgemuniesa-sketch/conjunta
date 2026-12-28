package es.carteraconjunta.core

import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.D
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.analisis.ResumenAnual
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.precios.CalendarioXetra
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import es.carteraconjunta.core.busqueda.Periodo as PeriodoBuscador
import es.carteraconjunta.core.pareja.Periodo as PeriodoConjunta

/**
 * Leyendo el código, todo esto ya es así: la prueba lo deja fijado para el primer cambio de año con la app en uso.
 *
 * El 31 de diciembre de 2026 y los primeros días de 2027. Datos inventados: 3.000 € que entran y 2.400 € que salen cada
 * mes de agosto a diciembre.
 */
class CambioDeAnoTest {

    private fun d(texto: String) = LocalDate.parse(texto)
    private fun mes(ano: Int, m: Int) = YearMonth.of(ano, m)

    private val de2026 = (8..12).flatMap { m ->
        val mes = "2026-" + m.toString().padStart(2, '0')
        listOf(D.mov("$mes-01", 300_000, Categoria.NOMINA), D.mov("$mes-05", -240_000, Categoria.SUPERMERCADO))
    }
    private val cafe = D.mov("2027-01-02", -320, Categoria.RESTAURANTES)

    private fun ano(ano: Int, hoy: String, movs: List<es.carteraconjunta.core.modelo.Movimiento> = de2026) =
        ResumenAnual.calcular(movs, D.CUENTAS, Vista.TOTAL, ano, d(hoy))

    @Test
    fun elAnoQueSeCierraCuentaDiciembreDesdeElUnoDeEnero() {
        assertEquals((8..11).map { mes(2026, it) }, ano(2026, "2026-12-31").mesesContados)
        for (hoy in listOf("2027-01-01", "2027-01-02", "2027-01-04", "2027-01-31", "2027-02-28", "2027-03-01")) {
            val r = ano(2026, hoy)
            assertEquals(hoy, (8..12).map { mes(2026, it) }, r.mesesContados)
            assertEquals(hoy, Dinero(240_000), r.mediaGastos)
            assertEquals(hoy, Dinero(5 * 240_000L), r.gastos)
        }
        assertEquals(listOf(2027, 2026), ResumenAnual.anos(d("2026-08-01"), d("2027-01-01")))
    }

    @Test
    fun elAnoRecienEmpezadoEstaVacioYDespuesCuentaSoloElMesEnCurso() {
        val vacio = ano(2027, "2027-01-01")
        assertFalse(vacio.hayDatos)
        assertNull(vacio.tasaAhorro)
        assertNull(vacio.mesMasGasto)

        val conCafe = de2026 + cafe
        val primero = ano(2027, "2027-01-02", conCafe)
        assertTrue(primero.hayDatos)
        assertEquals(listOf(mes(2027, 1)), primero.mesesContados)
        assertEquals(Dinero(320), primero.mediaGastos)
        // En febrero ya hay un mes cerrado: solo ese.
        assertEquals(listOf(mes(2027, 1)), ano(2027, "2027-02-28", conCafe).mesesContados)
        assertEquals(listOf(mes(2027, 1), mes(2027, 2)), ano(2027, "2027-03-01", conCafe).mesesContados)
    }

    @Test
    fun eneroSeComparaConDiciembreYTomaLaMediaDelAnoPasado() {
        val a = Analisis.calcular(de2026, D.CUENTAS, Vista.TOTAL, mes(2027, 1), d("2027-01-01"))
        assertEquals(mes(2026, 12), a.resumen.anterior.mes)
        assertEquals(5, a.resumen.mesesMedia)
        assertEquals(Dinero(240_000), a.resumen.mediaGastos)
        // Sin gastos el día 1, la previsión son los 30 días que quedan de la media: 2.400 × 30 / 31.
        assertEquals(Dinero(232_258), a.acumulado.proyeccion!!.estimada)
        // Los 12 meses del gráfico cruzan de año.
        assertEquals(mes(2026, 2), a.evolucion.meses.first().mes)
        assertEquals(mes(2027, 1), a.evolucion.meses.last().mes)
    }

    @Test
    fun loQueSeEsperaCruzaDeAnoYAguantaFebrero() {
        assertEquals(d("2027-01-28"), ProximosCargos.esperado(d("2026-12-28"), 1, 28))
        // Lo del día 1 llega el lunes 4 por los festivos: el siguiente sigue siendo el 1.
        assertEquals(d("2027-02-01"), ProximosCargos.esperado(d("2027-01-04"), 1, 1))
        // Lo del 31: en febrero, el 28; y en marzo, otra vez el 31.
        assertEquals(d("2027-02-28"), ProximosCargos.esperado(d("2027-01-31"), 1, 31))
        assertEquals(d("2027-03-31"), ProximosCargos.esperado(d("2027-02-28"), 1, 31))
        // Lo de cada año y lo de cada tres meses.
        assertEquals(d("2027-12-30"), ProximosCargos.esperado(d("2026-12-30"), 12, 30))
        assertEquals(d("2027-02-15"), ProximosCargos.esperado(d("2026-11-15"), 3, 15))
    }

    @Test
    fun elCalendarioDe60DiasDesdeNochevieja() {
        val (_, cal) = ProximosCargos.conCalendario(de2026, D.CUENTAS, Vista.TOTAL, d("2026-12-31"))
        assertEquals(d("2026-12-01"), cal.desde)
        assertEquals(d("2027-03-01"), cal.hasta)
        assertEquals(listOf(mes(2026, 12), mes(2027, 1), mes(2027, 2), mes(2027, 3)), cal.meses)
        // Diciembre entero, enero, febrero y el 1 de marzo.
        assertEquals(31 + 31 + 28 + 1, cal.dias.size)
    }

    @Test
    fun losPeriodosDelBuscadorYDeLaCuentaConjunta() {
        val hoy = d("2027-01-04")
        assertEquals(d("2026-12-01") to d("2026-12-31"), PeriodoBuscador.MES_PASADO.rango(hoy))
        assertEquals(d("2026-11-01") to d("2027-01-31"), PeriodoBuscador.TRES_MESES.rango(hoy))
        assertEquals(d("2027-01-01") to d("2027-12-31"), PeriodoBuscador.ESTE_ANO.rango(hoy))
        assertEquals(listOf(mes(2027, 1)), PeriodoConjunta.ESTE_ANO.meses(mes(2027, 1)))
        assertEquals(mes(2026, 2), PeriodoConjunta.DOCE_MESES.meses(mes(2027, 1)).first())
    }

    @Test
    fun entreElUltimoCierreDe2026YElPrimeroDe2027NoHayPreciosAtrasados() {
        val manana = java.time.Instant.parse("2027-01-04T08:00:00Z")
        assertEquals(d("2026-12-30"), CalendarioXetra.ultimoCierreDisponible(manana))
        assertEquals(d("2027-01-04"), CalendarioXetra.ultimoCierreDisponible(java.time.Instant.parse("2027-01-04T17:00:00Z")))
        assertEquals(d("2027-01-04"), CalendarioXetra.siguiente(d("2026-12-30")))
        // La regla no tiene último año: el calendario sale de la fecha de Pascua.
        assertEquals(8, CalendarioXetra.festivos(2035).size)
    }
}
