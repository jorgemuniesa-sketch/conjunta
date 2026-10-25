package es.carteraconjunta.tester.logica

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuardadoTest {

    @Test
    fun idaYVuelta() {
        val r = Resultado(
            fecha = 1_761_400_000_000,
            paquete = Paquetes.PRUEBAS,
            pasos = 12,
            pantallas = listOf("Inicio", "Movimientos"),
            hallazgos = listOf(
                Hallazgo(3, "Inicio", Gravedad.CRITICA, Categoria.ACCESIBILIDAD, "Botón sin etiqueta", "El icono de arriba", "Que diga qué hace", "contentDescription"),
                Hallazgo(5, "Movimientos", Gravedad.BAJA, Categoria.TEXTOS, "Errata «gatos»", "En el filtro"),
            ),
            informe = "Informe\ncon «comillas» y \"dobles\"",
            promptArreglo = "Prompt",
            tokens = Tokens(100, 20, 3, 4),
            motivoFin = "Claude terminó el recorrido",
            deClaude = true,
            informeLocal = "Informe local",
            promptLocal = "Prompt local",
        )
        assertEquals(r, Guardado.desdeJson(Guardado.aJson(r)))
    }

    @Test
    fun unArchivoRotoNoRompeNada() {
        assertNull(Guardado.desdeJson("{roto"))
    }
}
