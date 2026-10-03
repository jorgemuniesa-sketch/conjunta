package es.carteraconjunta.app.ui.inicio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Los primeros pasos: cuáles están hechos según cómo está el móvil, cuál toca y cuándo no queda ninguno. Sin Android. */
class PrimerosPasosTest {

    private fun pasos(
        conClave: Boolean = false,
        conBanco: Boolean = false,
        conCartera: Boolean = false,
        emparejado: Boolean = false,
        conAvisos: Boolean = false,
    ) = PrimerosPasos.de(conClave, conBanco, conCartera, emparejado, conAvisos)

    @Test
    fun recienInstaladaNoHayNingunoHechoYTocaLaClave() {
        val recien = pasos()
        assertEquals(emptySet<Paso>(), recien.hechos)
        assertEquals(5, recien.total)
        assertFalse(recien.completos)
        assertEquals(Paso.CLAVE, recien.siguiente)
    }

    @Test
    fun cadaCosaDelMovilMarcaSuPaso() {
        assertEquals(setOf(Paso.CLAVE), pasos(conClave = true).hechos)
        assertEquals(setOf(Paso.BANCO), pasos(conBanco = true).hechos)
        assertEquals(setOf(Paso.CARTERA), pasos(conCartera = true).hechos)
        assertEquals(setOf(Paso.EMPAREJAR), pasos(emparejado = true).hechos)
        assertEquals(setOf(Paso.AVISOS), pasos(conAvisos = true).hechos)
    }

    @Test
    fun elSiguienteEsElPrimeroQueFaltaAunqueHayaOtrosHechosDespues() {
        // El móvil que recibe las claves y las cuentas al emparejar: le quedan sus ETF y los avisos.
        val segundoMovil = pasos(conClave = true, conBanco = true, emparejado = true)
        assertTrue(segundoMovil.hecho(Paso.EMPAREJAR))
        assertFalse(segundoMovil.hecho(Paso.CARTERA))
        assertEquals(Paso.CARTERA, segundoMovil.siguiente)
        assertFalse(segundoMovil.completos)
    }

    @Test
    fun conTodoHechoEstanCompletosYNoQuedaSiguiente() {
        val todo = pasos(conClave = true, conBanco = true, conCartera = true, emparejado = true, conAvisos = true)
        assertTrue(todo.completos)
        assertNull(todo.siguiente)
        assertEquals(Paso.entries.toSet(), todo.hechos)
    }
}
