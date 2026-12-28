package es.carteraconjunta.core.cartera

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Importar los planes de un archivo: sustituyen a los que tenía esa persona. Datos inventados. */
class PlanesDelArchivoTest {

    private val delArchivo = listOf(
        plan("n-sp", SP500, "25.00", 0, inicio = "2027-01-04"),
        plan("n-world", WORLD, "45.00", 0, inicio = "2027-01-04"),
    )

    @Test
    fun losQueNoEstanEnElArchivoTerminanLaVispera() {
        val viernes = plan("v-sp", SP500, "25.00", 5, inicio = "2026-07-03")
        val sinEtf = plan("v-det", null, "60.00", 5, inicio = "2026-07-03")
        val acabado = plan("v-fin", WORLD, "10.00", 1, inicio = "2026-01-05", fin = "2026-06-01")
        val futuro = plan("v-fut", WORLD, "80.00", 0, inicio = "2027-02-01")
        val deLaOtra = plan("p2", WORLD, "80.00", 5, inicio = "2026-07-03", persona = Persona.P2)
        val c = PlanesDelArchivo.cambios(listOf(viernes, sinEtf, acabado, futuro, deLaOtra), delArchivo)
        assertEquals(delArchivo, c.nuevos)
        assertEquals(listOf("v-det", "v-sp"), c.terminados.map { it.id }.sorted())
        assertTrue(c.terminados.all { it.fin == d("2027-01-03") })
        assertEquals(listOf("v-fut"), c.borrados.map { it.id })
    }

    @Test
    fun elQueYaEraIgualSigueYRepetirNoCambiaNada() {
        // El plan del S&P 500 ya era de 25 € de cualquier día: sigue, con su historia, y no se repite.
        val igual = plan("v-sp", SP500, "25.00", 0, inicio = "2026-07-03")
        val c = PlanesDelArchivo.cambios(listOf(igual), delArchivo)
        assertEquals(listOf("n-world"), c.nuevos.map { it.id })
        assertTrue(c.terminados.isEmpty() && c.borrados.isEmpty())
        // Otra vez lo mismo: nada.
        assertTrue(PlanesDelArchivo.cambios(listOf(igual) + c.nuevos, delArchivo).nada)
        assertTrue(PlanesDelArchivo.cambios(delArchivo, delArchivo).nada)
        assertTrue(PlanesDelArchivo.cambios(delArchivo, emptyList()).nada)
    }

    @Test
    fun unoIgualQueYaTerminabaNoEsElQueSigue() {
        val terminaLuego = plan("v-sp", SP500, "25.00", 0, inicio = "2026-07-03", fin = "2027-01-20")
        val c = PlanesDelArchivo.cambios(listOf(terminaLuego), delArchivo)
        assertEquals(2, c.nuevos.size)
        assertEquals(d("2027-01-03"), c.terminados.single().fin)
    }
}
