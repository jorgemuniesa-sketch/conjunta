package es.carteraconjunta.core.etiquetas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cómo se escribe una etiqueta, cuándo dos son la misma y cómo van en la columna `tags`. Datos inventados. */
class EtiquetasTest {

    @Test
    fun seRecortaSeJuntanLosEspaciosYSeQuitaLaAlmohadilla() {
        assertEquals("Viaje a Lisboa", Etiquetas.limpiar("  #Viaje   a Lisboa "))
        assertEquals("viaje-lisboa", Etiquetas.limpiar("#viaje-lisboa"))
        assertEquals("cena", Etiquetas.limpiar("## cena"))
        // Los saltos de línea separan las etiquetas en la tabla: dentro de una etiqueta son un espacio más.
        assertEquals("cumple de Marta", Etiquetas.limpiar("cumple\nde\tMarta"))
        // También los espacios que no parten y los caracteres de control, que no se ven.
        assertEquals("obra cocina", Etiquetas.limpiar("obra  cocina\u0007"))
        assertNull(Etiquetas.limpiar("   "))
        assertNull(Etiquetas.limpiar("#"))
        assertNull(Etiquetas.limpiar(""))
    }

    @Test
    fun comoMuchoTreintaCaracteresSinPartirUnEmoji() {
        val larga = "Reforma de la cocina y del baño de casa"
        assertEquals("Reforma de la cocina y del bañ", Etiquetas.limpiar(larga))
        assertEquals(30, Etiquetas.largo(Etiquetas.limpiar(larga)!!))
        // Si el corte deja un espacio al final, se quita.
        assertEquals("x".repeat(29), Etiquetas.limpiar("x".repeat(29) + "    y"))
        // Un emoji ocupa dos Char en Java, pero es un carácter: no se cuenta doble ni se parte.
        val conEmoji = "✈️ " + "x".repeat(40)
        val cortada = Etiquetas.limpiar(conEmoji)!!
        assertEquals(30, Etiquetas.largo(cortada))
        assertTrue(cortada.startsWith("✈️ "))
        val soloEmojis = "🏖".repeat(31)
        assertEquals("🏖".repeat(30), Etiquetas.limpiar(soloEmojis))
    }

    @Test
    fun dosEtiquetasSonLaMismaSinContarMayusculasNiTildes() {
        assertEquals(Etiquetas.clave("Viaje a Lisboa"), Etiquetas.clave("viaje a lisbóa"))
        assertEquals(Etiquetas.clave("#Cumpleaños"), Etiquetas.clave("cumpleanos"))
        assertEquals("viaje a lisboa", Etiquetas.clave(" #VIAJE   a   Lisboa"))
        // Un guion no es un espacio: son dos etiquetas distintas.
        assertTrue(Etiquetas.clave("viaje-lisboa") != Etiquetas.clave("viaje lisboa"))
        assertEquals("", Etiquetas.clave("  # "))
    }

    @Test
    fun laColumnaLlevaUnaPorLineaComoSeEscribieronYSinRepetir() {
        assertEquals("Viaje a Lisboa\ncena", Etiquetas.escribir(listOf(" #Viaje a Lisboa", "cena", "viaje a lisboa", "  ")))
        assertEquals(listOf("Viaje a Lisboa", "cena"), Etiquetas.leer("Viaje a Lisboa\ncena\nCENA\n\n"))
        assertEquals(emptyList<String>(), Etiquetas.leer(""))
        assertEquals("", Etiquetas.escribir(emptyList()))
        // Lo escrito se lee igual.
        val etiquetas = listOf("Reforma cocina", "Cumpleaños de Marta", "🏖 Playa")
        assertEquals(etiquetas, Etiquetas.leer(Etiquetas.escribir(etiquetas)))
        // Una fila escrita con otros finales de línea también se entiende.
        assertEquals(listOf("uno", "dos"), Etiquetas.leer("uno\r\ndos\r\n"))
    }

    @Test
    fun anadirQuitarYSaberSiLaTiene() {
        val puestas = listOf("Viaje a Lisboa", "cena")
        assertTrue(Etiquetas.contiene(puestas, "#viaje a lisbóa"))
        assertFalse(Etiquetas.contiene(puestas, "viaje"))
        assertFalse(Etiquetas.contiene(puestas, "   "))
        // Añadir una que ya está, aunque se escriba distinto, no la repite.
        assertEquals(puestas, Etiquetas.anadir(puestas, "VIAJE A LISBOA"))
        assertEquals(puestas + "regalo", Etiquetas.anadir(puestas, " #regalo "))
        assertEquals(puestas, Etiquetas.anadir(puestas, "#"))
        assertEquals(listOf("cena"), Etiquetas.quitar(puestas, Etiquetas.clave("viaje a lisboa")))
        assertEquals(puestas, Etiquetas.quitar(puestas, Etiquetas.clave("otra")))
    }

    @Test
    fun renombrarCambiaLaEtiquetaEnSuSitioYJuntaLasQueQuedanIguales() {
        val clave = Etiquetas.clave("viaje")
        assertEquals(listOf("cena", "Viaje a Lisboa"), Etiquetas.renombrar(listOf("cena", "viaje"), clave, "Viaje a Lisboa"))
        // Cambiar solo cómo se escribe.
        assertEquals(listOf("Viaje"), Etiquetas.renombrar(listOf("viaje"), clave, "Viaje"))
        // Si el nombre nuevo es otra etiqueta que ya llevaba, se quedan en una, escrita como el nombre nuevo.
        assertEquals(listOf("lisboa", "cena"), Etiquetas.renombrar(listOf("viaje", "cena", "Lisboa"), clave, "lisboa"))
        // Y en un movimiento que solo llevaba la otra, también pasa a escribirse así.
        assertEquals(listOf("lisboa"), Etiquetas.renombrar(listOf("Lisboa"), clave, "lisboa"))
        // Sin ninguna de las dos, o con un nombre que no vale, no cambia nada.
        assertEquals(listOf("cena"), Etiquetas.renombrar(listOf("cena"), clave, "Lisboa"))
        assertEquals(listOf("viaje"), Etiquetas.renombrar(listOf("viaje"), clave, " # "))
    }

    @Test
    fun laNotaConservaSusLineasHastaQuinientosCaracteres() {
        assertEquals("Cena del cumpleaños de Marta\ncon Pablo", Etiquetas.limpiarNota("  Cena del cumpleaños de Marta\r\ncon Pablo \n"))
        assertEquals("", Etiquetas.limpiarNota(" \n "))
        val larga = "a".repeat(600)
        assertEquals(500, Etiquetas.limpiarNota(larga).length)
        assertEquals("🎂".repeat(500), Etiquetas.limpiarNota("🎂".repeat(501)))
    }

    @Test
    fun deshacerVuelveALoDeAntesSinPisarLoQueSeCambioDespues() {
        // Nadie lo ha tocado: vuelve tal cual, en su orden y como se escribía.
        assertEquals(listOf("cena", "Lisboa"), Etiquetas.revertir(listOf("cena", "Lisboa", "obra"), listOf("cena", "Lisboa"), listOf("cena", "Lisboa", "obra")))
        // Se puso «obra» y después, en el otro móvil, «regalo»: deshacer quita «obra» y deja «regalo».
        assertEquals(listOf("cena", "regalo"), Etiquetas.revertir(listOf("cena", "obra", "regalo"), listOf("cena"), listOf("cena", "obra")))
        // Se borró «viaje» y después se puso «cena»: deshacer devuelve «viaje» al final.
        assertEquals(listOf("cena", "viaje"), Etiquetas.revertir(listOf("cena"), listOf("viaje"), emptyList()))
        // Renombrar «lisboa» a «Lisboa 2026», y después se añadió «hotel»: vuelve «lisboa» y se queda «hotel».
        assertEquals(
            listOf("hotel", "lisboa"),
            Etiquetas.revertir(listOf("Lisboa 2026", "hotel"), listOf("lisboa"), listOf("Lisboa 2026")),
        )
        // Juntar dos en una: deshacer las separa otra vez.
        assertEquals(listOf("Lisboa", "viaje-lisboa"), Etiquetas.revertir(listOf("Lisboa"), listOf("Lisboa", "viaje-lisboa"), listOf("Lisboa")))
        // Si después ya se quitó a mano la que se puso, no hay nada que quitar.
        assertEquals(listOf("cena"), Etiquetas.revertir(listOf("cena"), listOf("cena"), listOf("cena", "obra")))
    }
}
