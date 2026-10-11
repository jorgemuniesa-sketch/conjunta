package es.carteraconjunta.app.movimientos

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.modelo.Categoria
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicReference

/*
 * Lo que Inicio pide ver en Movimientos al tocar una cifra de «Este mes» o un destacado: la pestaña se abre con esos
 * movimientos ya filtrados, del mismo mes y la misma vista, y con atrás se vuelve a Inicio.
 */

/** Adónde lleva una cifra o un destacado de Inicio dentro de Movimientos. */
sealed interface DestinoMovimientos {
    val mes: YearMonth

    /** De dónde sale una cifra del mes: los ingresos, los gastos, el ahorro, lo invertido o los traspasos. */
    data class Cifra(val cifra: CifraDelMes, override val mes: YearMonth) : DestinoMovimientos

    /** Los movimientos de una categoría en el mes. */
    data class DeCategoria(val categoria: Categoria, override val mes: YearMonth) : DestinoMovimientos
}

/**
 * Lo pedido desde Inicio y aún sin atender: se apunta antes de cambiar de pestaña y Movimientos lo recoge al entrar.
 * Uno por app; lo último pedido gana.
 */
class IrAMovimientos {
    private val pedido = AtomicReference<DestinoMovimientos?>(null)

    fun pedir(destino: DestinoMovimientos) {
        pedido.set(destino)
    }

    /** Lo pedido, que deja de estarlo; null si no hay nada. */
    fun tomar(): DestinoMovimientos? = pedido.getAndSet(null)
}

val AppConjunta.irAMovimientos: IrAMovimientos
    get() = servicio("movimientos.ir") { IrAMovimientos() }

/**
 * Lo que hay que llamar para ir a Movimientos con [destino]: lo apunta y llama a [alAbrirMovimientos], que cambia de
 * pestaña. null si no hay a donde ir ([alAbrirMovimientos] null) o la app no es la de verdad (una vista previa).
 */
@Composable
internal fun abrirEnMovimientos(alAbrirMovimientos: (() -> Unit)?): ((DestinoMovimientos) -> Unit)? {
    val app = LocalContext.current.applicationContext as? AppConjunta
    if (alAbrirMovimientos == null || app == null) return null
    return { destino ->
        app.irAMovimientos.pedir(destino)
        alAbrirMovimientos()
    }
}
