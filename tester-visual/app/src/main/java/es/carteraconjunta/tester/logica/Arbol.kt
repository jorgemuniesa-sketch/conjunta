package es.carteraconjunta.tester.logica

import kotlin.math.roundToInt

/** Un rectángulo en píxeles de la pantalla. */
data class Rect(val izq: Int, val arr: Int, val der: Int, val aba: Int) {
    val ancho: Int get() = der - izq
    val alto: Int get() = aba - arr
    val centroX: Int get() = (izq + der) / 2
    val centroY: Int get() = (arr + aba) / 2
    val vacio: Boolean get() = ancho <= 0 || alto <= 0
    val area: Long get() = if (vacio) 0 else ancho.toLong() * alto

    fun dentroDe(ancho: Int, alto: Int): Boolean = !vacio && der > 0 && aba > 0 && izq < ancho && arr < alto

    fun escalado(f: Double): Rect = Rect((izq * f).roundToInt(), (arr * f).roundToInt(), (der * f).roundToInt(), (aba * f).roundToInt())
}

/**
 * Un nodo del árbol de accesibilidad, ya copiado a Kotlin puro (sin Android) para poder resumirlo y probarlo.
 * [ref] es el índice con el que el servicio encuentra el nodo de Android de verdad.
 */
data class Nodo(
    val limites: Rect,
    val texto: String? = null,
    val descripcion: String? = null,
    /** `stateDescription` («Activado», «Seleccionado»…). */
    val estado: String? = null,
    val pista: String? = null,
    val etiquetaAccion: String? = null,
    val clase: String? = null,
    /** La descripción del rol que pone Compose en los extras («Pestaña», «Interruptor»…). */
    val rolDescripcion: String? = null,
    val visible: Boolean = true,
    val pulsable: Boolean = false,
    val desplazable: Boolean = false,
    val editable: Boolean = false,
    val marcable: Boolean = false,
    val marcado: Boolean = false,
    val contrasena: Boolean = false,
    val seleccionado: Boolean = false,
    val activo: Boolean = true,
    /** `isScreenReaderFocusable` o `isFocusable`: el lector lo enfoca aunque no se pueda pulsar. */
    val enfocableLector: Boolean = false,
    /** La posición en su grupo (1, 2…), de `collectionItemInfo`. */
    val posicion: Int? = null,
    val hijos: List<Nodo> = emptyList(),
    val ref: Int = -1,
) {
    /** El tipo de control, por su clase de Android (Compose pone la del rol). */
    val claseCorta: String get() = clase?.substringAfterLast('.') ?: ""
    val esRadio: Boolean get() = Rol.de(Resumidor.rolDe(this)) == Rol.OPCION
    val esCampo: Boolean get() = editable || contrasena || Rol.de(Resumidor.rolDe(this)) == Rol.CAMPO
    val esInterruptor: Boolean get() = marcable || Rol.de(Resumidor.rolDe(this)).let { it == Rol.INTERRUPTOR || it == Rol.CASILLA }
}

/** El rol de un elemento, sacado de la clase o de la descripción del rol (en inglés o en español). */
enum class Rol {
    CAMPO, INTERRUPTOR, CASILLA, OPCION, PESTANA, BOTON;

    companion object {
        fun de(rol: String?): Rol? {
            val r = FiltroAcciones.normalizar(rol ?: return null).replace(" ", "")
            return when {
                "edittext" in r || "campodetexto" in r -> CAMPO
                "switch" in r || "interruptor" in r || "togglebutton" in r || "seekbar" in r || "deslizante" in r -> INTERRUPTOR
                "checkbox" in r || "casilla" in r -> CASILLA
                "radiobutton" in r || "botondeopcion" in r || r == "opcion" || r == "radio" -> OPCION
                r == "tab" || "pestana" in r -> PESTANA
                "button" in r || "boton" in r -> BOTON
                else -> null
            }
        }
    }
}

/**
 * Un elemento numerado del resumen, juntado como lo lee TalkBack: el nodo que enfoca el lector con el nombre, el rol,
 * el estado y la posición de sus hijos que no se enfocan aparte. El número es lo que Claude pasa a `pulsar` o
 * `desplazar`.
 */
data class Elemento(
    val numero: Int,
    val nodo: Nodo,
    val tipo: String,
    val etiqueta: String,
    /** Los textos de los hijos que se leen con él, para el filtro. */
    val textosDentro: List<String> = emptyList(),
    /** El antecesor pulsable más cercano, que es el que recibe la pulsación si este no es pulsable. */
    val pulsableArriba: Nodo? = null,
    /** Si hay otro botón de radio en la misma fila (un control segmentado), o no (una lista de opciones). */
    val radioEnFila: Boolean = false,
    /** El rol, suyo o de un hijo que no se enfoca aparte. */
    val rol: String? = Resumidor.rolDe(nodo),
    val estado: String? = nodo.estado,
    val marcable: Boolean = nodo.marcable,
    val marcado: Boolean = nodo.marcado,
    /** Pestaña u opción elegida (Compose le quita la acción de pulsar: no es un fallo). */
    val elegido: Boolean = nodo.seleccionado,
    val posicion: Int? = nodo.posicion,
) {
    val tipoDeRol: Rol? get() = Rol.de(rol)
    val esCampo: Boolean get() = nodo.esCampo || tipoDeRol == Rol.CAMPO
    val esInterruptor: Boolean get() = marcable || tipoDeRol == Rol.INTERRUPTOR || tipoDeRol == Rol.CASILLA
    val esRadio: Boolean get() = tipoDeRol == Rol.OPCION
}

data class ResumenArbol(val elementos: List<Elemento>, val texto: String, val recortado: Boolean) {
    fun elemento(numero: Int): Elemento? = elementos.firstOrNull { it.numero == numero }
}

/**
 * Convierte el árbol de accesibilidad en una lista compacta de lo visible, con el mismo criterio que TalkBack (y que
 * `LectorDePantalla` en las pruebas de Cartera conjunta): cada nodo que el lector enfoca (pulsable, marcable o
 * enfocable) se lee junto con sus descendientes que no se enfocan aparte. Compose deja a menudo el rol en un hijo sin
 * texto y el texto en otro: aquí salen juntos, como los oye quien usa el lector.
 */
object Resumidor {

    /**
     * Lo que el lector enfoca por sí mismo. También una pestaña u opción elegida con rol: Compose le quita la acción
     * de pulsar, pero sigue siendo un elemento que se lee.
     */
    fun enfocable(n: Nodo): Boolean =
        n.pulsable || n.marcable || n.enfocableLector || n.editable || n.contrasena || (n.seleccionado && rolDe(n) != null)

    /** El rol: la descripción del rol o la clase, si dice algo (no «View» ni «TextView»). */
    fun rolDe(n: Nodo): String? =
        n.rolDescripcion?.takeIf { it.isNotBlank() }
            ?: n.claseCorta.takeIf { it.isNotEmpty() && it !in CLASES_SIN_ROL }

    private val CLASES_SIN_ROL = setOf("View", "TextView", "ViewGroup", "FrameLayout", "LinearLayout", "ComposeView", "AndroidComposeView")

    fun resumir(
        raiz: Nodo?,
        anchoPantalla: Int,
        altoPantalla: Int,
        escala: Double = 1.0,
        maxElementos: Int = 160,
        maxEtiqueta: Int = 90,
    ): ResumenArbol {
        if (raiz == null) return ResumenArbol(emptyList(), "(no se pudo leer el árbol de accesibilidad)", false)
        val salida = mutableListOf<Elemento>()
        var recortado = false

        fun visible(n: Nodo) = n.visible && n.limites.dentroDe(anchoPantalla, altoPantalla)

        /** Los descendientes que el lector lee con [n]: los que no se enfocan aparte, y los suyos. */
        fun sueltos(n: Nodo): List<Nodo> = n.hijos.filter { !enfocable(it) && !it.desplazable }.flatMap { listOf(it) + sueltos(it) }

        fun recorrer(n: Nodo, pulsableArriba: Nodo?, leidoConOtro: Boolean) {
            if (salida.size >= maxElementos) {
                recortado = true
                return
            }
            val vis = visible(n)
            var hijosLeidos = leidoConOtro
            when {
                vis && n.desplazable -> {
                    // Una zona desplazable no se nombra por lo que lleva: eso sale debajo, elemento a elemento.
                    salida += Elemento(salida.size + 1, n, tipo(n, rolDe(n)), recortar(etiquetaPropia(n).orEmpty(), maxEtiqueta), pulsableArriba = pulsableArriba)
                    hijosLeidos = false
                }
                vis && enfocable(n) -> {
                    val s = sueltos(n).filter(::visible)
                    val textos = s.mapNotNull(::etiquetaPropia).distinct()
                    val rol = rolDe(n) ?: s.firstNotNullOfOrNull(::rolDe)
                    val conMarca = if (n.marcable) n else s.firstOrNull { it.marcable }
                    val nombre = etiquetaPropia(n) ?: textos.joinToString(", ").ifBlank { n.etiquetaAccion.orEmpty() }
                    salida += Elemento(
                        numero = salida.size + 1,
                        nodo = n,
                        tipo = tipo(n, rol),
                        etiqueta = recortar(nombre, maxEtiqueta),
                        textosDentro = textos,
                        pulsableArriba = pulsableArriba,
                        rol = rol,
                        estado = n.estado ?: s.firstNotNullOfOrNull { it.estado },
                        marcable = conMarca != null,
                        marcado = conMarca?.marcado ?: false,
                        elegido = n.seleccionado || s.any { it.seleccionado },
                        posicion = n.posicion ?: s.firstNotNullOfOrNull { it.posicion },
                    )
                    hijosLeidos = true
                }
                vis && !leidoConOtro && !enfocable(n) -> etiquetaPropia(n)?.let { propia ->
                    salida += Elemento(salida.size + 1, n, "texto", recortar(propia, maxEtiqueta), pulsableArriba = pulsableArriba)
                }
            }
            val arriba = if (n.pulsable) n else pulsableArriba
            // Los enfocables de dentro salen aparte; los que no, ya se han leído con el nodo que los enfoca.
            n.hijos.forEach { recorrer(it, arriba, hijosLeidos && !enfocable(it)) }
        }
        recorrer(raiz, null, false)

        // Un botón de radio con otro a su misma altura es parte de un control segmentado (elegir vista o periodo);
        // uno solo en su fila es una lista de opciones (categoría, tema…), que cambia datos o ajustes.
        val radios = salida.filter { it.esRadio }
        val elementos = salida.map { e ->
            if (!e.esRadio) e
            else e.copy(radioEnFila = radios.any { o ->
                o !== e && kotlin.math.abs(o.nodo.limites.centroY - e.nodo.limites.centroY) <= e.nodo.limites.alto / 2
            })
        }

        val lineas = elementos.map { linea(it, escala) }
        val texto = buildString {
            if (lineas.isEmpty()) append("(no hay elementos visibles)") else lineas.joinTo(this, "\n")
            if (recortado) append("\n(… hay más elementos; se muestran los $maxElementos primeros)")
        }
        return ResumenArbol(elementos, texto, recortado)
    }

    /**
     * Lo que dice el propio nodo: su descripción o, si no tiene, su texto (como el lector). Un campo de contraseña
     * nunca enseña su contenido.
     */
    fun etiquetaPropia(n: Nodo): String? {
        if (n.contrasena) return n.pista?.trim()?.takeIf { it.isNotEmpty() } ?: "(oculto)"
        val propia = (n.descripcion?.takeIf { it.isNotBlank() } ?: n.texto)?.trim()?.replace(Regex("\\s+"), " ")
        if (!propia.isNullOrEmpty()) return propia
        return if (n.editable) n.pista?.trim()?.takeIf { it.isNotEmpty() } else null
    }

    private fun tipo(n: Nodo, rol: String?): String = when {
        n.contrasena -> "campo de contraseña (no se escribe)"
        n.editable || Rol.de(rol) == Rol.CAMPO -> "campo de texto (no se escribe)"
        Rol.de(rol) == Rol.INTERRUPTOR -> "interruptor"
        Rol.de(rol) == Rol.CASILLA -> "casilla"
        Rol.de(rol) == Rol.OPCION -> "opción"
        Rol.de(rol) == Rol.PESTANA -> "pestaña"
        n.marcable -> "interruptor"
        n.desplazable && !n.pulsable -> "zona desplazable"
        Rol.de(rol) == Rol.BOTON || n.pulsable -> "botón"
        else -> "elemento"
    }

    private fun linea(e: Elemento, escala: Double): String {
        val r = e.nodo.limites.escalado(escala)
        val marcas = buildList {
            if (e.elegido) add("elegida") else if (e.nodo.pulsable) add("pulsable")
            if (e.nodo.desplazable) add("desplazable")
            if (e.marcable) add(if (e.marcado) "activado" else "desactivado")
            e.posicion?.let { add("posición $it") }
            if (!e.nodo.activo) add("inactivo")
            if ((e.nodo.pulsable || e.marcable || e.elegido) && e.etiqueta.isBlank()) add("SIN ETIQUETA")
        }
        val etiqueta = if (e.etiqueta.isBlank()) "" else " «${e.etiqueta}»"
        val estado = e.estado?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        val extra = if (marcas.isEmpty()) "" else " " + marcas.joinToString(", ", "[", "]")
        return "[${e.numero}] ${e.tipo}$etiqueta$estado (${r.izq},${r.arr})-(${r.der},${r.aba}) ${r.ancho}×${r.alto}$extra"
    }

    private fun recortar(s: String, max: Int): String = if (s.length <= max) s else s.take(max - 1).trimEnd() + "…"
}
