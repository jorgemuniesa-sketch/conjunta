package es.carteraconjunta.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * Las expresiones regulares de core también compilan en Android. En el móvil, `java.util.regex` es ICU, no el motor de
 * la JVM en la que corren estas pruebas: una marca que la JVM entiende y ICU no (como `(?U)`) pasa todas las pruebas y
 * cierra la app en cuanto se usa. Así se cerraba el detalle de un movimiento (las etiquetas llevaban `(?U)\s+`).
 *
 * Se revisan todas las que core guarda en sus objetos y clases, también las de las listas de reglas.
 */
class PatronesEnAndroidTest {

    @Test
    fun ningunPatronLlevaMarcasQueAndroidNoEntiende() {
        val patrones = patronesDeCore()
        // Hay muchas: si no encontrara ninguna, la prueba no estaría mirando nada.
        assertTrue("Solo ${patrones.size} patrones", patrones.size > 50)
        val malos = patrones.filter { (patron, opciones) -> problema(patron, opciones) != null }
            .map { (patron, opciones) -> "${problema(patron, opciones)}: $patron" }
        assertEquals(emptyList<String>(), malos)
    }

    @Test
    fun laRevisionReconoceLoQueAndroidNoEntiende() {
        assertTrue(problema("(?U)\\s+", emptySet()) != null)
        assertTrue(problema("(?iU)abc", emptySet()) != null)
        assertTrue(problema("\\p{javaLowerCase}", emptySet()) != null)
        assertTrue(problema("a", setOf(RegexOption.CANON_EQ)) != null)
        assertEquals(null, problema("^(?i)www\\.", emptySet()))
        assertEquals(null, problema("(?<![\\d.,])(?:a|b)(?=c)(?!d)(?<=e)", emptySet()))
        assertEquals(null, problema("[\\s\\p{Z}\\u0085]+", emptySet()))
    }

    /**
     * Lo que ICU no acepta y la JVM sí, o null. Las marcas dentro del patrón que ICU entiende son `i d m s u w x` (y `-`
     * para quitarlas); `U` (clases de caracteres de Unicode) y `c` no existen. Tampoco las clases `\p{java…}` ni la
     * opción de equivalencia canónica.
     */
    private fun problema(patron: String, opciones: Set<RegexOption>): String? {
        if (RegexOption.CANON_EQ in opciones) return "CANON_EQ"
        MARCAS.findAll(patron).forEach { m ->
            val letras = m.groupValues[1]
            if (letras.any { it !in "idmsuwx-" }) return "marca (?$letras)"
        }
        if (patron.contains("\\p{java") || patron.contains("\\P{java")) return "clase \\p{java…}"
        return null
    }

    /** `(?abc)` o `(?abc:`; no `(?:`, `(?=`, `(?!`, `(?<…` ni `(?>`. */
    private val MARCAS = Regex("\\(\\?([A-Za-z-]+)[):]")

    /** Cada patrón guardado en un campo de core (de un object, de su instancia o de las listas que guarda) y sus opciones. */
    private fun patronesDeCore(): Set<Pair<String, Set<RegexOption>>> {
        val raiz = File(Dinero::class.java.protectionDomain.codeSource.location.toURI())
        val encontrados = LinkedHashSet<Pair<String, Set<RegexOption>>>()
        fun mirar(valor: Any?, nivel: Int) {
            when (valor) {
                null -> Unit
                is Regex -> encontrados += valor.pattern to valor.options
                is Iterable<*> -> if (nivel < 3) valor.forEach { mirar(it, nivel + 1) }
                else -> if (nivel in 1..3 && valor.javaClass.name.startsWith("es.carteraconjunta")) {
                    valor.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) }
                        .forEach { campo -> runCatching { campo.isAccessible = true; mirar(campo.get(valor), nivel + 1) } }
                }
            }
        }
        raiz.walk().filter { it.isFile && it.name.endsWith(".class") }.forEach { archivo ->
            val nombre = archivo.relativeTo(raiz).path.removeSuffix(".class").replace(File.separatorChar, '.')
            val clase = runCatching { Class.forName(nombre) }.getOrNull() ?: return@forEach
            val instancia = runCatching { clase.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null) }.getOrNull()
            clase.declaredFields.forEach { campo ->
                runCatching {
                    campo.isAccessible = true
                    when {
                        Modifier.isStatic(campo.modifiers) -> mirar(campo.get(null), 0)
                        instancia != null -> mirar(campo.get(instancia), 0)
                    }
                }
            }
        }
        return encontrados
    }
}
