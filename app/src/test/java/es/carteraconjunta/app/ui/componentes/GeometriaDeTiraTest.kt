package es.carteraconjunta.app.ui.componentes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La tira de un total pinta cada trozo de lo que es, por pequeño que sea, y no deja ningún nombre pisado ni fuera. */
class GeometriaDeTiraTest {

    @Test
    fun `cada trozo mide lo que es del total`() {
        val trozos = GeometriaDeTira.trozos(listOf(0.6f, 0.4f), ancho = 402f, separacion = 2f, minimo = 3f)
        assertEquals(240f, trozos[0].second, 0.01f)
        assertEquals(242f, trozos[1].first, 0.01f)
        assertEquals(160f, trozos[1].second, 0.01f)
    }

    @Test
    fun `uno muy pequeno se ve pero no parece grande, y la tira sigue acabando en el borde`() {
        val trozos = GeometriaDeTira.trozos(listOf(0.56f, 0.438f, 0.002f), ancho = 404f, separacion = 2f, minimo = 3f)
        assertEquals(3f, trozos[2].second, 0.01f)
        assertEquals(404f, trozos[2].first + trozos[2].second, 0.01f)
        assertTrue(trozos[0].second > trozos[1].second)
    }

    @Test
    fun `sin nada que repartir no se rompe`() {
        val trozos = GeometriaDeTira.trozos(listOf(0f, 0f), ancho = 102f, separacion = 2f, minimo = 3f)
        assertEquals(50f, trozos[0].second, 0.01f)
    }
}
