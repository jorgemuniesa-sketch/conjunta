package es.carteraconjunta.app.estabilidad

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.modelo.Vista

/**
 * Un recorrido de humo por la app entera: cada paso empieza con la app recién abierta (en Inicio), va a una pestaña, toca
 * lo que lleva a una pantalla (una tarjeta, una fila, un botón) y, ya dentro, la desplaza de arriba abajo para que se
 * pinte todo, también lo de las listas perezosas. Si algo cierra la app, la prueba falla con el error.
 *
 * Lo que no está en pantalla con unos datos (la app vacía no tiene cuentas que abrir) se apunta y se sigue: la prueba
 * dice al final qué pasos no se pudieron dar, y cada juego de datos exige un mínimo para no pasar sin mirar nada.
 */
internal class RecorridoDeHumo(private val pantalla: ComposeContentTestRule, private val app: AppConjunta) {

    /** Un paso: la [pestana] y lo que se toca después, por orden. Ver [tocar] para cómo se escribe cada cosa. */
    class Paso(val pestana: String, vararg val ruta: String)

    /** Los pasos que se dieron enteros y los que no (con lo que faltó). */
    val dados = mutableListOf<String>()
    val sinDar = mutableListOf<String>()

    private var clave by mutableIntStateOf(0)

    fun montar() {
        pantalla.setContent { TemaConjunta { key(clave) { PantallaPrincipal(app) } } }
        pantalla.waitForIdle()
    }

    fun dar(pasos: List<Paso>) {
        pasos.forEach { paso ->
            // La app como recién abierta: sin pantallas interiores ni pestaña de antes.
            app.preferencias.elegirVista(Vista.TOTAL)
            clave++
            pantalla.waitForIdle()
            val nombre = (listOf(paso.pestana) + paso.ruta).joinToString(" → ")
            if (!tocar("@" + paso.pestana, ESPERA_PESTANA_MS)) {
                sinDar += "$nombre (sin pestaña)"
                return@forEach
            }
            for (etiqueta in paso.ruta) {
                if (!tocar(etiqueta)) {
                    sinDar += "$nombre (sin «$etiqueta»)"
                    return@forEach
                }
            }
            desplazarTodo()
            dados += nombre
        }
    }

    /**
     * Toca lo que dice [etiqueta], esperando a que llegue (los datos vienen de Room) y desplazando hasta ello. Se escribe:
     * `Texto` (exacto), `~trozo` (que lo contenga), `#trozo de la descripción` (la de un icono o un dibujo), `@Pestaña` (la de abajo) y
     * `*detalle` (el primer movimiento de la lista que abra su detalle). false si no aparece.
     */
    fun tocar(etiqueta: String, esperaMs: Long = ESPERA_MS): Boolean {
        if (etiqueta == "*detalle") return abrirUnDetalle()
        if (etiqueta == "@Ajustes" && !tocar("@Inicio", esperaMs)) return false
        val buscado = when {
            // Ajustes no está abajo: es el botón de la cabecera de cada pestaña.
            etiqueta == "@Ajustes" -> hasText("Ajustes") and hasClickAction() and !ES_PESTANA
            etiqueta.startsWith("@") -> hasText(etiqueta.drop(1)) and ES_PESTANA
            etiqueta.startsWith("~") -> hasText(etiqueta.drop(1), substring = true) and hasClickAction() and !ES_PESTANA
            etiqueta.startsWith("#") -> hasContentDescription(etiqueta.drop(1), substring = true) and hasClickAction()
            else -> hasText(etiqueta) and hasClickAction() and !ES_PESTANA
        }
        val limite = System.currentTimeMillis() + esperaMs
        while (System.currentTimeMillis() < limite) {
            pantalla.waitForIdle()
            val nodos = pantalla.onAllNodes(buscado).fetchSemanticsNodes()
            if (nodos.isNotEmpty()) {
                val nodo = pantalla.onAllNodes(buscado)[0]
                // Lo que ya se ve no se desplaza: performScrollTo no acaba si el nodo asoma por encima del principio de la lista.
                runCatching { if (!nodo.isDisplayed()) nodo.performScrollTo() }
                nodo.performClick()
                pantalla.waitForIdle()
                return true
            }
            // Quizá está más abajo, en una lista perezosa que aún no lo ha pintado.
            val listas = pantalla.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().size
            for (i in 0 until listas) {
                if (runCatching { pantalla.onAllNodes(hasScrollToNodeAction())[i].performScrollToNode(buscado) }.isSuccess) break
            }
            Thread.sleep(PAUSA_MS)
        }
        return false
    }

    /**
     * Desplaza cada cosa desplazable de la pantalla hasta el final, a saltos, para que se pinte y se calcule todo lo que
     * hay en ella (las filas de una lista perezosa solo se componen al verse).
     */
    fun desplazarTodo() {
        // Lo que llega de Room y de los cálculos, antes de desplazar.
        Thread.sleep(PAUSA_MS)
        pantalla.waitForIdle()
        repeat(SALTOS) {
            val desplazables = pantalla.onAllNodes(DESPLAZABLE_EN_VERTICAL).fetchSemanticsNodes()
            val pendientes = desplazables.indices.filter { i ->
                val rango = desplazables[i].config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: return@filter false
                rango.value() < rango.maxValue()
            }
            if (pendientes.isEmpty()) return
            pendientes.forEach { i ->
                runCatching {
                    pantalla.onAllNodes(DESPLAZABLE_EN_VERTICAL)[i].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, SALTO_PX) }
                }
            }
            pantalla.waitForIdle()
        }
    }

    /**
     * Abre el detalle de algunos movimientos de la lista y, en cada uno, la página de la categoría, la de la nota y la de
     * las etiquetas. true si se abrió al menos uno.
     */
    private fun abrirUnDetalle(): Boolean {
        val limite = System.currentTimeMillis() + ESPERA_MS
        var abiertos = 0
        while (System.currentTimeMillis() < limite && abiertos < DETALLES) {
            pantalla.waitForIdle()
            // Las filas de los movimientos: se tocan, llevan un importe y no son botones ni pestañas.
            val filas = pantalla.onAllNodes(FILA_CON_IMPORTE).fetchSemanticsNodes()
            if (filas.size <= abiertos) {
                Thread.sleep(PAUSA_MS)
                continue
            }
            pantalla.onAllNodes(FILA_CON_IMPORTE)[abiertos].apply { runCatching { performScrollTo() } }.performClick()
            abiertos++
            if (!esperar("Categoría", ESPERA_MS)) continue
            if (tocar("Categoría")) {
                esperar("Mascotas", ESPERA_MS)
                tocar("#Volver al detalle")
            }
            if (tocar("~Nota")) {
                tocar("Listo")
            }
            if (tocar("~Añadir")) {
                tocar("Listo")
            }
            pantalla.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes().indices.firstOrNull()?.let {
                pantalla.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))[it].performSemanticsAction(SemanticsActions.Dismiss)
            }
            esperarQueNoEste("Categoría")
        }
        return abiertos > 0
    }

    private fun esperar(texto: String, esperaMs: Long): Boolean = runCatching {
        pantalla.waitUntil(esperaMs) { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }
    }.isSuccess

    private fun esperarQueNoEste(texto: String) {
        runCatching { pantalla.waitUntil(ESPERA_MS) { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isEmpty() } }
    }

    companion object {
        const val ESPERA_MS = 4_000L
        const val ESPERA_PESTANA_MS = 15_000L
        private const val PAUSA_MS = 150L
        private const val SALTOS = 40
        private const val SALTO_PX = 1_500f
        private const val DETALLES = 3

        val ES_PESTANA = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        private val DESPLAZABLE_EN_VERTICAL = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        private val IMPORTE = Regex("""\d[\d.,]*[\s\u00A0]*€""")
        // Las filas dicen a TalkBack que son botones (rol Button): se distinguen de un botón suelto porque llevan al menos
        // dos textos, uno de ellos un importe.
        private val FILA_CON_IMPORTE = hasClickAction() and !ES_PESTANA and
            SemanticsMatcher("con un importe") { nodo ->
                nodo.config.getOrNull(SemanticsProperties.Text).orEmpty().any { IMPORTE.containsMatchIn(it.text) } &&
                    nodo.config.getOrNull(SemanticsProperties.Text).orEmpty().size >= 2
            }

        /** Con la app vacía: las pestañas y cada pantalla de Ajustes (lo demás no tiene a dónde llevar). */
        val PASOS_SIN_DATOS: List<Paso> by lazy { PASOS.filter { it.ruta.isEmpty() || it.pestana == "Ajustes" } }

        /** Las pantallas de la app y cómo se llega a ellas. */
        val PASOS = listOf(
            // Inicio y sus pantallas interiores.
            Paso("Inicio"),
            Paso("Inicio", "Vuestro patrimonio"),
            Paso("Inicio", "Cuentas y bancos"),
            Paso("Inicio", "Cuentas y bancos", "Historial de lecturas"),
            Paso("Inicio", "Cuenta nómina"),
            Paso("Inicio", "Cuenta de casa"),
            Paso("Inicio", "Cuenta de efectivo"),
            Paso("Inicio", "Cuenta conjunta"),
            Paso("Inicio", "Vuestro patrimonio", "Por cuenta"),
            Paso("Inicio", "Objetivos de ahorro"),
            Paso("Inicio", "Objetivos de ahorro", "Editar"),
            Paso("Inicio", "Recibos y suscripciones", "~Netflix"),
            Paso("Inicio", "Vuestro colchón"),
            Paso("Inicio", "Recibos y suscripciones"),
            Paso("Inicio", "Calendario de cobros y pagos"),
            Paso("Inicio", "Personalizar Inicio"),
            Paso("Inicio", "Ana"),
            Paso("Inicio", "Luis"),
            Paso("Inicio", "Conjunta"),
            // Movimientos y sus subpantallas.
            Paso("Movimientos"),
            Paso("Movimientos", "#Mes anterior"),
            Paso("Movimientos", "*detalle"),
            Paso("Movimientos", "#Buscar"),
            Paso("Movimientos", "#Buscar", "~Más filtros"),
            Paso("Movimientos", "#Buscar", "*detalle"),
            Paso("Movimientos", "Análisis", "~Supermercado", "*detalle"),
            Paso("Movimientos", "Análisis"),
            Paso("Movimientos", "Análisis", "Editar"),
            Paso("Movimientos", "Análisis", "#Gasto del mes"),
            Paso("Movimientos", "Análisis", "~Ingresos"),
            Paso("Movimientos", "Análisis", "~Ahorro"),
            Paso("Movimientos", "Análisis", "~Supermercado"),
            Paso("Movimientos", "Análisis", "~Gasto del día a día"),
            Paso("Movimientos", "Análisis", "~, mes a mes"),
            Paso("Movimientos", "Análisis", "Personalizar el análisis"),
            Paso("Movimientos", "Etiquetas"),
            Paso("Movimientos", "Etiquetas", "~#"),
            Paso("Movimientos", "Palabras clave"),
            Paso("Movimientos", "~sin saber de qué"),
            Paso("Movimientos", "Personalizar Movimientos"),
            Paso("Movimientos", "Ana"),
            Paso("Movimientos", "Conjunta"),
            // Cartera y la pantalla de un ETF.
            Paso("Cartera"),
            Paso("Cartera", "MSCI World Acc"),
            Paso("Cartera", "S&P 500 Acc"),
            Paso("Cartera", "MSCI World Acc", "~Personalizar"),
            Paso("Cartera", "~uadrar"),
            Paso("Cartera", "~Planes"),
            Paso("Cartera", "~Compras"),
            Paso("Cartera", "~Participaciones de partida"),
            // «¿Y si seguimos así?» y «Cómo va la bolsa» son tarjetas de la pestaña: se cambian sus supuestos.
            Paso("Cartera", "#30 años"),
            Paso("Cartera", "7\u00A0%"),
            Paso("Cartera", "~Un mes"),
            Paso("Cartera", "Personalizar Cartera"),
            Paso("Cartera", "Ana"),
            Paso("Cartera", "Luis"),
            // Ajustes y cada una de sus pantallas.
            Paso("Ajustes"),
            Paso("Ajustes", "Nombres"),
            Paso("Ajustes", "Cuentas y bancos"),
            Paso("Ajustes", "Sincronizar"),
            Paso("Ajustes", "Copias de los datos"),
            Paso("Ajustes", "Claves"),
            Paso("Ajustes", "Notificaciones de Trade Republic"),
            Paso("Ajustes", "Apariencia"),
            Paso("Ajustes", "Avisos"),
            Paso("Ajustes", "Estado de este móvil"),
            Paso("Ajustes", "~Primeros pasos"),
        )
    }
}
