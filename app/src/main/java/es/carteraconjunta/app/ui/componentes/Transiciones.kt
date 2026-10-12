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
import androidx.compose.runtime.Composable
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
 * ya se ha calculado) se recuerda fuera, en quien llama.
 */
@Composable
fun <T : Any> ConInterior(
    interior: T?,
    modifier: Modifier = Modifier,
    principal: @Composable () -> Unit,
    pantalla: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = interior,
        modifier = modifier,
        transitionSpec = { transicionInterior(haciaDentro = targetState != null) },
        label = "interior",
    ) { actual ->
        if (actual == null) principal() else pantalla(actual)
    }
}
