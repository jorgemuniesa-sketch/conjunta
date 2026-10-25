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
    val estado: String? = null,
    val pista: String? = null,
    val etiquetaAccion: String? = null,
    val clase: String? = null,
    val visible: Boolean = true,
    val pulsable: Boolean = false,
    val desplazable: Boolean = false,
    val editable: Boolean = false,
    val marcable: Boolean = false,
    val marcado: Boolean = false,
    val contrasena: Boolean = false,
    val seleccionado: Boolean = false,
    val activo: Boolean = true,
    val hijos: List<Nodo> = emptyList(),
    val ref: Int = -1,
) {
    /** El tipo de control, por su clase de Android (Compose pone la del rol). */
    val claseCorta: String get() = clase?.substringAfterLast('.') ?: ""
    val esRadio: Boolean get() = claseCorta == "RadioButton"
    val esCampo: Boolean get() = editable || claseCorta == "EditText"
    val esInterruptor: Boolean get() = marcable || claseCorta in setOf("Switch", "CheckBox", "ToggleButton", "SeekBar")
}

/** Un elemento numerado del resumen: el número es lo que Claude pasa a `pulsar` o `desplazar`. */
data class Elemento(
    val numero: Int,
    val nodo: Nodo,
    val tipo: String,
    val etiqueta: String,
    /** Los textos cortos que lleva dentro (botones y etiquetas de una tarjeta pulsable), para el filtro. */
    val textosDentro: List<String> = emptyList(),
    /** El antecesor pulsable más cercano, que es el que recibe la pulsación si este no es pulsable. */
    val pulsableArriba: Nodo? = null,
    /** Si hay otro botón de radio en la misma fila (un control segmentado), o no (una lista de opciones). */
    val radioEnFila: Boolean = false,
)

data class ResumenArbol(val elementos: List<Elemento>, val texto: String, val recortado: Boolean) {
    fun elemento(numero: Int): Elemento? = elementos.firstOrNull { it.numero == numero }
}

/**
 * Convierte el árbol de accesibilidad en una lista compacta de lo visible: qué es, qué dice, si se puede pulsar o
 * desplazar y dónde está (en píxeles de la captura). Es lo que lee Claude junto a la imagen.
 */
object Resumidor {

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

        fun recorrer(n: Nodo, pulsableArriba: Nodo?, etiquetaPadre: String?, consumido: Boolean) {
            if (salida.size >= maxElementos) {
                recortado = true
                return
            }
            if (!visible(n)) return
            val propia = etiquetaPropia(n)
            val interactivo = n.pulsable || n.desplazable || n.esCampo || n.esInterruptor
            var consumeHijos = consumido
            if (interactivo) {
                val dentro = textosDescendientes(n, ::visible)
                // Una zona desplazable no se nombra por todo lo que lleva dentro: eso ya sale debajo.
                val deDentro = if (n.desplazable && !n.pulsable) "" else dentro.joinToString(" · ")
                val etiqueta = recortar(propia ?: deDentro.ifBlank { n.etiquetaAccion ?: "" }, maxEtiqueta)
                salida += Elemento(
                    numero = salida.size + 1,
                    nodo = n,
                    tipo = tipo(n),
                    etiqueta = etiqueta,
                    textosDentro = dentro,
                    pulsableArriba = pulsableArriba,
                )
                // Los textos de dentro de un botón o una tarjeta pulsable ya van en su etiqueta.
                if (n.pulsable && !n.desplazable) consumeHijos = true
            } else if (propia != null && !consumido && propia != etiquetaPadre) {
                salida += Elemento(
                    numero = salida.size + 1,
                    nodo = n,
                    tipo = "texto",
                    etiqueta = recortar(propia, maxEtiqueta),
                    pulsableArriba = pulsableArriba,
                )
            }
            val arriba = if (n.pulsable) n else pulsableArriba
            n.hijos.forEach { recorrer(it, arriba, propia ?: etiquetaPadre, consumeHijos) }
        }
        recorrer(raiz, null, null, false)

        // Un botón de radio con otro a su misma altura es parte de un control segmentado (elegir vista o periodo);
        // uno solo en su fila es una lista de opciones (categoría, tema…), que cambia datos o ajustes.
        val radios = salida.filter { it.nodo.esRadio }
        val elementos = salida.map { e ->
            if (!e.nodo.esRadio) e
            else e.copy(radioEnFila = radios.any { o ->
                o !== e && kotlin.math.abs(o.nodo.limites.centroY - e.nodo.limites.centroY) <= e.nodo.limites.alto / 2
            })
        }
        salida.clear()
        salida += elementos

        val lineas = salida.map { linea(it, escala) }
        val texto = buildString {
            if (lineas.isEmpty()) append("(no hay elementos visibles)") else lineas.joinTo(this, "\n")
            if (recortado) append("\n(… hay más elementos; se muestran los $maxElementos primeros)")
        }
        return ResumenArbol(salida, texto, recortado)
    }

    /** Lo que dice el propio nodo: texto, descripción y estado. Un campo de contraseña nunca enseña su contenido. */
    fun etiquetaPropia(n: Nodo): String? {
        if (n.contrasena) return n.pista?.trim()?.takeIf { it.isNotEmpty() } ?: "(oculto)"
        val partes = listOfNotNull(n.texto, n.descripcion, n.estado)
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .distinct()
        if (partes.isEmpty()) return if (n.esCampo) n.pista?.trim()?.takeIf { it.isNotEmpty() } else null
        return partes.joinToString(" · ")
    }

    private fun textosDescendientes(n: Nodo, visible: (Nodo) -> Boolean): List<String> {
        val textos = mutableListOf<String>()
        fun ir(h: Nodo) {
            if (!visible(h) || textos.size >= 12) return
            etiquetaPropia(h)?.let { if (it !in textos) textos += it }
            h.hijos.forEach(::ir)
        }
        n.hijos.forEach(::ir)
        return textos
    }

    private fun tipo(n: Nodo): String = when {
        n.contrasena -> "campo de contraseña (no se escribe)"
        n.esCampo -> "campo de texto (no se escribe)"
        n.claseCorta == "Switch" -> "interruptor"
        n.claseCorta == "CheckBox" -> "casilla"
        n.esRadio -> "opción"
        n.esInterruptor -> "interruptor"
        n.desplazable && !n.pulsable -> "zona desplazable"
        n.claseCorta == "Tab" -> "pestaña"
        n.pulsable -> "botón"
        else -> "elemento"
    }

    private fun linea(e: Elemento, escala: Double): String {
        val r = e.nodo.limites.escalado(escala)
        val marcas = buildList {
            if (e.nodo.pulsable) add("pulsable")
            if (e.nodo.desplazable) add("desplazable")
            if (e.nodo.esInterruptor && (e.nodo.marcable)) add(if (e.nodo.marcado) "activado" else "desactivado")
            if (e.nodo.seleccionado) add("elegido")
            if (!e.nodo.activo) add("inactivo")
            if (e.nodo.pulsable && e.etiqueta.isBlank()) add("SIN ETIQUETA")
        }
        val etiqueta = if (e.etiqueta.isBlank()) "" else " «${e.etiqueta}»"
        val extra = if (marcas.isEmpty()) "" else " " + marcas.joinToString(", ", "[", "]")
        return "[${e.numero}] ${e.tipo}$etiqueta (${r.izq},${r.arr})-(${r.der},${r.aba}) ${r.ancho}×${r.alto}$extra"
    }

    private fun recortar(s: String, max: Int): String = if (s.length <= max) s else s.take(max - 1).trimEnd() + "…"
}
