package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.modelo.Movimiento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.temporal.ChronoUnit
import kotlin.random.Random

class CompletarConCsvTest {

    private fun fila(fecha: String, importe: String, texto: String, mcc: String? = null) = FilaEfectivo(d(fecha), euros(importe), texto, null, null, mcc)

    private fun sin(id: String, fecha: String, importe: String, texto: String = "") = mov(id, fecha, importe, categoria = null, descripcion = texto)

    private fun textos(movimientos: List<Movimiento>, vararg filas: FilaEfectivo) = CompletarConCsv.completar(movimientos, filas.toList()).map { it.descripcion }

    @Test
    fun elBancoApuntaElPagoUnosDiasDespues() {
        val pago = fila("2026-10-02", "-12.50", "Pago con tarjeta · BAR INVENTADO", "5812")
        // Un viernes que se apunta el lunes: con la fecha exacta se quedaba sin concepto.
        val completo = CompletarConCsv.completar(listOf(sin("a", "2026-10-05", "-12.50")), listOf(pago)).single()
        assertEquals("Pago con tarjeta · BAR INVENTADO", completo.descripcion)
        assertEquals("5812", completo.mcc)
        // Ni otro importe, ni otro signo, ni demasiado lejos.
        assertEquals(listOf("", "", "", ""), textos(listOf(sin("a", "2026-10-02", "-12.51"), sin("b", "2026-10-02", "12.50"), sin("c", "2026-10-08", "-12.50"), sin("d", "2026-09-29", "-12.50")), pago))
        // Un día antes también puede ser (el banco escribe la fecha en otra hora).
        assertEquals(listOf("Pago con tarjeta · BAR INVENTADO"), textos(listOf(sin("a", "2026-10-01", "-12.50")), pago))
    }

    @Test
    fun losPagosIgualesVanEnOrden() {
        val movimientos = listOf(sin("c", "2026-10-07", "-1.50"), sin("a", "2026-10-05", "-1.50"), sin("b", "2026-10-06", "-1.50"))
        val filas = arrayOf(fila("2026-10-03", "-1.50", "Martes"), fila("2026-10-02", "-1.50", "Lunes"), fila("2026-10-05", "-1.50", "Viernes"))
        // En el orden de la lista de entrada: el día 7, el 5 y el 6.
        assertEquals(listOf("Viernes", "Lunes", "Martes"), textos(movimientos, *filas))
    }

    @Test
    fun seEmparejanLosMasPosiblesYLosMasCercanos() {
        // El del día 9 podría llevarse la fila del 5, pero entonces el del 5 se quedaría sin nada.
        assertEquals(listOf("A", "B"), textos(listOf(sin("a", "2026-10-05", "-3.00"), sin("b", "2026-10-09", "-3.00")), fila("2026-10-05", "-3.00", "A"), fila("2026-10-06", "-3.00", "B")))
        // Con una sola fila, se la lleva el más cercano.
        assertEquals(listOf("", "A"), textos(listOf(sin("a", "2026-10-04", "-3.00"), sin("b", "2026-10-06", "-3.00")), fila("2026-10-05", "-3.00", "A")))
    }

    @Test
    fun elQueYaTieneTextoSeLlevaSuFilaYNoCambia() {
        val conNotificacion = sin("a", "2026-10-05", "-1.50", "Pago con tarjeta · Café Inventado")
        val completos = CompletarConCsv.completar(
            listOf(conNotificacion, sin("b", "2026-10-06", "-1.50")),
            listOf(fila("2026-10-05", "-1.50", "Pago con tarjeta · CAFE INVENTADO 12", "5812"), fila("2026-10-06", "-1.50", "Pago con tarjeta · OTRO SITIO", "5411")),
        )
        assertEquals(listOf("Pago con tarjeta · Café Inventado", "Pago con tarjeta · OTRO SITIO"), completos.map { it.descripcion })
        // No dicen lo mismo letra a letra: no se arriesga su tipo de comercio.
        assertNull(completos[0].mcc)
        // Si dicen lo mismo, sí se le añade.
        val igual = CompletarConCsv.completar(listOf(sin("a", "2026-10-05", "-1.50", "Pago con tarjeta · Bar")), listOf(fila("2026-10-05", "-1.50", "Pago con tarjeta · BAR INVENTADO", "5812"))).single()
        assertEquals("Pago con tarjeta · Bar", igual.descripcion)
        assertEquals("5812", igual.mcc)
    }

    @Test
    fun unSegundoArchivoMasLargoNoRepiteElConcepto() {
        val a = fila("2026-10-05", "-3.00", "A")
        val primero = CompletarConCsv.completar(listOf(sin("a", "2026-10-05", "-3.00"), sin("b", "2026-10-04", "-3.00")), listOf(a))
        assertEquals(listOf("A", ""), primero.map { it.descripcion })
        assertEquals(listOf("A", "Z"), textos(primero, a, fila("2026-10-03", "-3.00", "Z")))
    }

    /** Con listas al azar: no depende del orden, una fila va a un solo movimiento, en su plazo, y repetirlo no cambia nada. */
    @Test
    fun repetirloNoCambiaNadaYNoDependeDelOrden() {
        val azar = Random(7)
        repeat(300) { vez ->
            val inicio = d("2026-10-01")
            val filas = List(azar.nextInt(1, 9)) { i -> FilaEfectivo(inicio.plusDays(azar.nextLong(12)), euros(if (azar.nextBoolean()) "-1.50" else "-2.00"), "F$i", null) }
            val movimientos = List(azar.nextInt(1, 9)) { i ->
                sin("m$i", inicio.plusDays(azar.nextLong(16)).toString(), if (azar.nextBoolean()) "-1.50" else "-2.00", if (azar.nextInt(4) == 0) "Otro texto" else "")
            }
            val hecho = CompletarConCsv.completar(movimientos, filas)
            assertEquals("vez $vez", hecho, CompletarConCsv.completar(hecho, filas))
            val barajado = CompletarConCsv.completar(movimientos.shuffled(azar), filas.shuffled(azar))
            assertEquals("vez $vez", hecho.sortedBy { it.id }, barajado.sortedBy { it.id })
            val puestos = hecho.filter { it.descripcion.startsWith("F") }
            assertEquals("vez $vez", puestos.size, puestos.map { it.descripcion }.toSet().size)
            puestos.forEach { m ->
                val f = filas.single { it.descripcion == m.descripcion }
                assertEquals(f.importe, m.importe)
                assertTrue(ChronoUnit.DAYS.between(f.fecha, m.fecha) in -CompletarConCsv.DIAS_ANTES..CompletarConCsv.DIAS_DESPUES)
            }
        }
    }
}
