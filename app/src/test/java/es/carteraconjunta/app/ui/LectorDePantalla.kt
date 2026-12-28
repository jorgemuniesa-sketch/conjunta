package es.carteraconjunta.app.ui

import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider

/**
 * Lo que de verdad le llega al lector de pantalla: el árbol de nodos de accesibilidad de Android que da la vista de
 * Compose, no el árbol de semántica que ven las pruebas de Compose (que ya sale fusionado y sin los nodos que Compose
 * añade para el rol). Cada [Anunciado] es un nodo que el lector enfoca, con lo que dicen sus hijos que no se enfocan
 * aparte, como lo junta TalkBack: el texto y el rol (Compose deja el rol de una fila con hijos en un hijo sin texto).
 */
internal data class Anunciado(
    /** El texto del nodo, o el de sus hijos que no se enfocan aparte, separados por comas. */
    val nombre: String,
    /** El rol: la descripción del rol («Pestaña», «Interruptor») o la clase («RadioButton»), suya o de un hijo. */
    val rol: String?,
    /** El estado que se lee («Seleccionado», «Activado»…). */
    val estado: String?,
    val marcable: Boolean,
    val marcado: Boolean,
    val elegido: Boolean,
    val pulsable: Boolean,
    val activo: Boolean,
    /** La posición en su grupo (1, 2…), si está en uno. */
    val posicion: Int?,
    /** El nombre de la acción de pulsar, si tiene uno («Ver sus movimientos»). */
    val accionPulsar: String?,
) {
    /** Como lo diría el lector, para los mensajes de las pruebas. */
    override fun toString(): String = listOfNotNull(
        nombre.ifBlank { "(sin nombre)" },
        estado,
        rol,
        posicion?.let { "posición $it" },
        if (elegido) "elegido" else null,
        if (marcable) (if (marcado) "marcado" else "sin marcar") else null,
        if (pulsable) "pulsable" + (accionPulsar?.let { " ($it)" } ?: "") else null,
        if (!activo) "DESACTIVADO" else null,
    ).joinToString(" · ")
}

/** Los nodos que enfoca el lector en lo que hay ahora en [vista] (la de Compose, `LocalView`), en orden. */
internal fun anunciados(vista: View): List<Anunciado> {
    val proveedor: AccessibilityNodeProvider = requireNotNull(vista.accessibilityNodeProvider) { "La vista no da nodos de accesibilidad" }
    val raiz = requireNotNull(proveedor.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID))
    val resultado = mutableListOf<Anunciado>()

    // En el lado de Android, los hijos de un nodo se piden por su id, que no es público: lleva el id virtual arriba.
    val idHijo = AccessibilityNodeInfo::class.java.getMethod("getChildId", Int::class.javaPrimitiveType)
    fun hijos(i: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = (0 until i.childCount).mapNotNull { n ->
        val virtual = ((idHijo.invoke(i, n) as Long) shr 32).toInt()
        proveedor.createAccessibilityNodeInfo(virtual)
    }
    fun enfocable(i: AccessibilityNodeInfo) = i.isScreenReaderFocusable || i.isClickable || i.isCheckable || i.isFocusable
    fun texto(i: AccessibilityNodeInfo): String? = (i.contentDescription ?: i.text)?.toString()?.takeIf { it.isNotBlank() }
    fun rol(i: AccessibilityNodeInfo): String? =
        i.extras.getCharSequence("AccessibilityNodeInfo.roleDescription")?.toString()
            ?: i.className?.toString()?.substringAfterLast('.')?.takeIf { it != "View" && it != "TextView" }

    fun recorrer(i: AccessibilityNodeInfo) {
        val propios = hijos(i)
        if (enfocable(i) && i.isVisibleToUser) {
            // Lo que el lector lee como parte de este nodo: los descendientes que no se enfocan aparte.
            val sueltos = mutableListOf<AccessibilityNodeInfo>()
            fun juntar(hs: List<AccessibilityNodeInfo>): Unit = hs.filterNot(::enfocable).forEach { h -> sueltos += h; juntar(hijos(h)) }
            juntar(propios)
            resultado += Anunciado(
                nombre = texto(i) ?: sueltos.mapNotNull(::texto).joinToString(", "),
                rol = rol(i) ?: sueltos.firstNotNullOfOrNull(::rol),
                estado = i.stateDescription?.toString(),
                marcable = i.isCheckable,
                marcado = i.isChecked,
                elegido = i.isSelected,
                pulsable = i.isClickable,
                activo = i.isEnabled,
                posicion = i.collectionItemInfo?.let { maxOf(it.rowIndex, it.columnIndex) + 1 },
                accionPulsar = i.actionList.firstOrNull { it.id == AccessibilityNodeInfo.ACTION_CLICK }?.label?.toString(),
            )
        }
        propios.forEach(::recorrer)
    }
    recorrer(raiz)
    return resultado
}
