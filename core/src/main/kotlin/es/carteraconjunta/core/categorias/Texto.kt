package es.carteraconjunta.core.categorias

import java.text.Normalizer
import java.util.Locale

/** Comparación de los textos de los bancos sin mayúsculas ni tildes. */
object Texto {
    private val MARCAS = Regex("\\p{M}+")
    private val ESPACIOS = Regex("\\s+")

    /** `"  NÓMINA   Sept. "` → `"nomina sept."`. */
    fun normalizar(texto: String): String =
        Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replace(MARCAS, "")
            .lowercase(Locale.ROOT)
            .replace(ESPACIOS, " ")
            .trim()

    /**
     * Busca [palabra] dentro de [texto], los dos ya normalizados. Con [completa], la palabra no puede ir
     * pegada a otra letra o cifra: `dia` está en `supermercados dia, s.a.` pero no en `diario`. Un borde de la palabra
     * que ya es un signo no pide nada: `e.s.` está en `e.s.carrefour`.
     */
    fun contiene(texto: String, palabra: String, completa: Boolean): Boolean {
        if (palabra.isEmpty()) return false
        if (!completa) return texto.contains(palabra)
        var desde = 0
        while (true) {
            val inicio = texto.indexOf(palabra, desde)
            if (inicio < 0) return false
            val fin = inicio + palabra.length
            val libreAntes = inicio == 0 || !texto[inicio - 1].isLetterOrDigit() || !palabra.first().isLetterOrDigit()
            val libreDespues = fin == texto.length || !texto[fin].isLetterOrDigit() || !palabra.last().isLetterOrDigit()
            if (libreAntes && libreDespues) return true
            desde = inicio + 1
        }
    }
}
