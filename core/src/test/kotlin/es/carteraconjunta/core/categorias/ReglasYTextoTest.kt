package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Categoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglasYTextoTest {

    @Test
    fun normalizaSinTildesNiMayusculasNiEspaciosDeMas() {
        assertEquals("nomina sept. ano", Texto.normalizar("  NÓMINA   Sept.\tAño "))
        assertEquals("farmacia lopez", Texto.normalizar("Farmácia LÓPEZ"))
        assertEquals("cafeteria", Texto.normalizar("CAFETERÍA"))
    }

    @Test
    fun palabraCompletaNoSePegaALetrasNiCifras() {
        assertTrue(Texto.contiene("supermercados dia, s.a.", "dia", completa = true))
        assertTrue(Texto.contiene("dia", "dia", completa = true))
        assertTrue(Texto.contiene("diario dia", "dia", completa = true))
        assertFalse(Texto.contiene("diario", "dia", completa = true))
        assertFalse(Texto.contiene("mediados", "dia", completa = true))
        assertFalse(Texto.contiene("dia2", "dia", completa = true))
        assertTrue(Texto.contiene("mediados", "dia", completa = false))
        assertFalse(Texto.contiene("algo", "", completa = false))
    }

    @Test
    fun reglasInicialesEnElOrdenDelPlan() {
        val categorias = ReglasIniciales.reglas.map { it.categoria }.distinct()
        assertEquals(
            listOf(
                Categoria.NOMINA, Categoria.AYUDAS, Categoria.INTERESES, Categoria.VENTAS, Categoria.VIAJES, Categoria.COCHE,
                Categoria.SUPERMERCADO, Categoria.RESTAURANTES, Categoria.TRANSPORTE, Categoria.SUMINISTROS,
                Categoria.VIVIENDA, Categoria.TELEFONO, Categoria.SUSCRIPCIONES, Categoria.SEGUROS, Categoria.MASCOTAS,
                Categoria.SALUD, Categoria.EDUCACION, Categoria.DEPORTE, Categoria.CUIDADO_PERSONAL, Categoria.OCIO,
                Categoria.ROPA, Categoria.HOGAR, Categoria.REGALOS, Categoria.COMPRAS, Categoria.IMPUESTOS,
                Categoria.COMISIONES, Categoria.EFECTIVO, Categoria.BIZUM,
            ),
            categorias,
        )
        val prioridades = ReglasIniciales.reglas.map { it.prioridad }
        assertEquals(prioridades.sortedDescending(), prioridades)
        val porPalabra = ReglasIniciales.reglas.associateBy { it.palabra }
        assertTrue(porPalabra.getValue("uber eats").prioridad > porPalabra.getValue("uber").prioridad)
        assertTrue(porPalabra.getValue("amazon prime").prioridad > porPalabra.getValue("amazon").prioridad)
        assertTrue(ReglasIniciales.reglas.size > 1_500)
    }

    @Test
    fun idsEstablesYUnicos() {
        val ids = ReglasIniciales.reglas.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val porPalabra = ReglasIniciales.reglas.associateBy { it.palabra }
        assertEquals("inicial-supermercado-dia", porPalabra.getValue("dia").id)
        assertEquals("inicial-restaurantes-uber-eats", porPalabra.getValue("uber eats").id)
        assertEquals("inicial-suscripciones-apple-com", porPalabra.getValue("apple.com").id)
    }

    @Test
    fun lasPalabrasCompletasSonLasDelPlan() {
        assertTrue(Categorizador.PALABRAS_COMPLETAS.containsAll(setOf("dia", "bar", "bp", "gas", "zara", "consum", "alsa", "hospital", "spar")))
    }
}
