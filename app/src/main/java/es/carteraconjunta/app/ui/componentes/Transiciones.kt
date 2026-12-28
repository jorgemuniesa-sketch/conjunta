package es.carteraconjunta.app.ui.componentes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.ui.Movimiento

/*
 * Cómo se entra y se sale de una pantalla interior (ver *Movimiento* en docs/DISENO.md): la que entra llega desde la
 * derecha, un octavo de pantalla, mientras aparece; la que queda debajo se aparta un poco a la izquierda y se apaga.
 * Al volver, al revés. Es el mismo eje en toda la app: adentro es a la derecha.
 */

/** La transición de entrar ([haciaDentro]) o salir de una pantalla interior. */
fun <S> AnimatedContentTransitionScope<S>.transicionInterior(haciaDentro: Boolean): ContentTransform {
    val llega = tween<androidx.compose.ui.unit.IntOffset>(Movimiento.LARGO, easing = Movimiento.Llegada)
    val aparece = tween<Float>(Movimiento.MEDIO, delayMillis = 40, easing = Movimiento.Llegada)
    val seVa = tween<Float>(Movimiento.CORTO, easing = Movimiento.Salida)
    return if (haciaDentro) {
        (slideInHorizontally(llega) { it / 8 } + fadeIn(aparece)) togetherWith
            (slideOutHorizontally(llega) { -it / 16 } + fadeOut(seVa))
    } else {
        (slideInHorizontally(llega) { -it / 16 } + fadeIn(aparece)) togetherWith
            (slideOutHorizontally(llega) { it / 8 } + fadeOut(seVa))
    }.using(SizeTransform(clip = false))
}

/**
 * Una pestaña con pantallas interiores: sin [interior] se ve [principal]; con uno, [pantalla] de ese interior, que
 * entra y sale con [transicionInterior]. Lo que tenga que sobrevivir al ir y volver (la posición de la lista, lo que
 * ya se ha calculado) se recuerda fuera, en quien llama. [haciaDentro] dice si ir de un interior a otro es entrar o volver;
 * por sí solo, todo lo que no es ir a [principal] es entrar.
 */
@Composable
fun <T : Any> ConInterior(
    interior: T?,
    modifier: Modifier = Modifier,
    haciaDentro: (desde: T?, hasta: T?) -> Boolean = { _, hasta -> hasta != null },
    principal: @Composable () -> Unit,
    pantalla: @Composable (T) -> Unit,
) {
    AvisarInterior(interior != null)
    AnimatedContent(
        targetState = interior,
        modifier = modifier,
        transitionSpec = { transicionInterior(haciaDentro(initialState, targetState)) },
        label = "interior",
    ) { actual ->
        if (actual == null) principal() else pantalla(actual)
    }
}

/**
 * Cuántas pantallas interiores hay abiertas en la pestaña que se ve. Mientras haya alguna, la cabecera de la pestaña se
 * aparta: la pantalla interior ya dice a dónde se vuelve («‹ Cartera») y cuál es su título, y el nombre de la pestaña
 * encima sobraría.
 */
class InterioresAbiertos {
    var cuantos by mutableIntStateOf(0)
        internal set
}

/** Lo pone `PantallaPrincipal`; fuera de ella (pruebas de una pantalla suelta, vistas previas) no hay nadie a quien avisar. */
val LocalInterioresAbiertos = staticCompositionLocalOf<InterioresAbiertos?> { null }

/**
 * Avisa a la cabecera de la pestaña de que hay una pantalla interior [abierto]. Lo llaman [ConInterior] y las pestañas
 * que llevan sus interiores a su manera (Cartera, Movimientos), fuera de cualquier lista, para que no deje de avisar al
 * desplazarse.
 */
@Composable
fun AvisarInterior(abierto: Boolean) {
    val abiertos = LocalInterioresAbiertos.current ?: return
    DisposableEffect(abiertos, abierto) {
        if (abierto) abiertos.cuantos++
        onDispose { if (abierto) abiertos.cuantos-- }
    }
}

/**
 * Lo que una pestaña pone en la cabecera en lugar de su nombre: Movimientos, el mes con sus flechas. Lo da
 * `PantallaPrincipal`; fuera de ella (una prueba de la pestaña suelta) no hay cabecera y la pestaña lo pinta dentro.
 */
class CabeceraDePestana {
    var contenido by mutableStateOf<(@Composable RowScope.() -> Unit)?>(null)
}

val LocalCabecera = staticCompositionLocalOf<CabeceraDePestana?> { null }
