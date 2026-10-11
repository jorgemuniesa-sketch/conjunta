package es.carteraconjunta.core.etiquetas

import es.carteraconjunta.core.categorias.Texto

/**
 * Las etiquetas que alguien pone a los movimientos para juntarlos por algo que el banco no sabe: un viaje, una reforma,
 * un cumpleaños (ver *Notas y etiquetas* en docs/PLAN.md). Aquí están las reglas de cómo se escribe una etiqueta,
 * cuándo dos son la misma y cómo van en la columna `tags` de `movement_notes`: una por línea, tal como se escribieron.
 * Sin efectos secundarios.
 */
object Etiquetas {

    /** Lo más larga que puede ser una etiqueta, en caracteres. */
    const val LARGO_MAXIMO = 30

    /** Lo más larga que puede ser una nota, en caracteres. */
    const val NOTA_MAXIMA = 500

    /** Lo que separa las etiquetas en la columna `tags`. */
    private const val SEPARADOR = "\n"

    /**
     * Cualquier espacio, también los de Unicode (el que no parte, el de línea…). Sin la marca `(?U)`: Android no la
     * entiende (sus expresiones regulares son las de ICU) y la app se cerraba al tocar cualquier etiqueta o nota.
     */
    private val ESPACIOS = Regex("[\\s\\p{Z}\\u0085]+")

    /** Caracteres de control que no son espacios: no se ven y no deben guardarse. */
    private val CONTROL = Regex("\\p{Cc}")

    /**
     * La etiqueta como se guarda: sin la almohadilla ni los espacios de delante y detrás, con los espacios de dentro
     * juntados en uno y como mucho [LARGO_MAXIMO] caracteres. Null si no queda nada.
     * `"  #Viaje   a Lisboa "` → `"Viaje a Lisboa"`.
     */
    fun limpiar(texto: String): String? {
        val junto = texto.replace(ESPACIOS, " ").replace(CONTROL, "").trim().trimStart('#').trim()
        return cortar(junto, LARGO_MAXIMO).trim().ifEmpty { null }
    }

    /**
     * Con lo que se compara una etiqueta: sin mayúsculas ni tildes. `Viaje a Lisboa` y `viaje a lisbóa` son la misma
     * etiqueta; `viaje-lisboa` es otra. Vacía si la etiqueta no vale.
     */
    fun clave(etiqueta: String): String = limpiar(etiqueta)?.let(Texto::normalizar).orEmpty()

    /** Las etiquetas de la columna `tags`, en su orden, limpias y sin repetir (de dos iguales queda la primera). */
    fun leer(columna: String): List<String> = limpias(columna.split(SEPARADOR))

    /** La columna `tags` con estas etiquetas: limpias, sin repetir y una por línea. Vacía si no hay ninguna. */
    fun escribir(etiquetas: List<String>): String = limpias(etiquetas).joinToString(SEPARADOR)

    /** [etiquetas] limpias, en su orden y sin repetir: de dos que son la misma queda la primera. */
    fun limpias(etiquetas: List<String>): List<String> = sinRepetir(etiquetas.mapNotNull(::limpiar))

    /** Si entre [etiquetas] está [etiqueta] (o la misma escrita de otra forma). */
    fun contiene(etiquetas: List<String>, etiqueta: String): Boolean {
        val buscada = clave(etiqueta)
        return buscada.isNotEmpty() && etiquetas.any { clave(it) == buscada }
    }

    /** [etiquetas] con [nueva] al final, si no estaba ya. Una etiqueta que no vale no cambia nada. */
    fun anadir(etiquetas: List<String>, nueva: String): List<String> {
        val limpia = limpiar(nueva) ?: return etiquetas
        return if (contiene(etiquetas, limpia)) etiquetas else etiquetas + limpia
    }

    /** [etiquetas] sin la de clave [deClave]. */
    fun quitar(etiquetas: List<String>, deClave: String): List<String> = etiquetas.filter { clave(it) != deClave }

    /**
     * Cambia el nombre de la etiqueta de clave [deClave] por [nueva]. Si [nueva] es otra etiqueta que ya había, las
     * dos se juntan en una, escrita como [nueva]; así también se cambia solo cómo se escribe (`lisboa` → `Lisboa`). Se
     * queda en el sitio de la primera de las dos. Si [nueva] no vale, o no está ninguna de las dos, no cambia nada.
     */
    fun renombrar(etiquetas: List<String>, deClave: String, nueva: String): List<String> {
        val limpia = limpiar(nueva) ?: return etiquetas
        val claves = setOf(deClave, clave(limpia))
        if (etiquetas.none { clave(it) in claves }) return etiquetas
        return sinRepetir(etiquetas.map { if (clave(it) in claves) limpia else it })
    }

    /**
     * Deshace un cambio de etiquetas de un movimiento, que pasó de [antes] a [despues], sobre las que tiene ahora
     * ([actuales]). Si nadie las ha tocado desde entonces, vuelven a ser [antes] tal cual. Si se cambiaron después (en
     * este móvil o en el otro), solo se deshace lo de aquel cambio: se quitan las que puso y vuelven las que quitó, y lo
     * demás se queda. Sirve para poner, quitar, renombrar y juntar.
     */
    fun revertir(actuales: List<String>, antes: List<String>, despues: List<String>): List<String> {
        if (actuales == despues) return antes
        val clavesAntes = antes.mapTo(HashSet(), ::clave)
        val clavesDespues = despues.mapTo(HashSet(), ::clave)
        val puestas = clavesDespues - clavesAntes
        val quitadas = antes.filter { clave(it) !in clavesDespues }
        return quitadas.fold(actuales.filter { clave(it) !in puestas }, ::anadir)
    }

    /**
     * La nota como se guarda: con sus saltos de línea, sin espacios de sobra delante ni detrás, sin caracteres de
     * control y como mucho [NOTA_MAXIMA] caracteres.
     */
    fun limpiarNota(texto: String): String = cortar(texto.replace(CONTROL_EN_NOTA, "").trim(), NOTA_MAXIMA).trim()

    /** En una nota valen los saltos de línea y los tabuladores; los demás caracteres de control, no. */
    private val CONTROL_EN_NOTA = Regex("[\\p{Cc}&&[^\\n\\t]]")

    /**
     * Los primeros [maximo] caracteres de [texto], contados como los ve una persona: un emoji que en Java ocupa dos
     * `Char` cuenta como uno y nunca se parte por la mitad.
     */
    fun cortar(texto: String, maximo: Int): String =
        if (texto.codePointCount(0, texto.length) <= maximo) texto else texto.substring(0, texto.offsetByCodePoints(0, maximo))

    /** Cuántos caracteres tiene [texto], contados como en [cortar]. */
    fun largo(texto: String): Int = texto.codePointCount(0, texto.length)

    private fun sinRepetir(etiquetas: List<String>): List<String> = etiquetas.distinctBy(::clave)
}
