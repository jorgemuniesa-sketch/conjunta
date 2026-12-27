package es.carteraconjunta.app.ui.componentes

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Dónde hacen las pantallas sus cálculos sobre listas enteras (totales del mes, valoración, rentabilidad, búsquedas):
 * fuera del hilo que pinta, para que la pantalla no vaya a tirones con muchos movimientos. Una prueba de pantalla puede
 * poner otro con `CompositionLocalProvider(LocalCalculo provides …)`.
 */
val LocalCalculo = staticCompositionLocalOf<CoroutineDispatcher> { Dispatchers.Default }

/**
 * Lo que se ve mientras llega el primer cálculo: el esqueleto de lo que va a salir, en bloques del color de la
 * superficie con un brillo suave. No es lo mismo que «no hay datos»: eso solo se dice cuando ya se sabe. Los lectores de
 * pantalla leen «Cargando…».
 *
 * Sin más, es el esqueleto de una pantalla: un bloque y unas filas de lista. Con [compacto], el de un trozo de una
 * tarjeta: tres líneas.
 */
@Composable
fun Cargando(modifier: Modifier = Modifier, compacto: Boolean = false) {
    Esqueleto(modifier, separacion = if (compacto) Espacio.s else Espacio.l) {
        if (compacto) {
            Hueso(Modifier.fillMaxWidth(0.45f).height(14.dp))
            Hueso(Modifier.fillMaxWidth().height(14.dp))
            Hueso(Modifier.fillMaxWidth(0.7f).height(14.dp))
        } else {
            Hueso(Modifier.fillMaxWidth().height(96.dp))
            repeat(FILAS_DE_LISTA) { HuesoDeFila() }
        }
    }
}

/**
 * El marco de un esqueleto: anuncia «Cargando…» una sola vez y mueve el brillo de todos los [Hueso] que tenga dentro, a
 * la vez. Con las animaciones del móvil quitadas («reducir animaciones») los bloques se quedan quietos.
 */
@Composable
fun Esqueleto(modifier: Modifier = Modifier, separacion: Dp = Espacio.l, contenido: @Composable ColumnScope.() -> Unit) {
    val cargando = stringResource(R.string.diseno_cargando)
    val brillo = if (animacionesReducidas()) {
        null
    } else {
        rememberInfiniteTransition(label = "esqueleto").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(BARRIDO_MS, delayMillis = PAUSA_MS, easing = LinearEasing), RepeatMode.Restart),
            label = "brillo",
        )
    }
    CompositionLocalProvider(LocalBrillo provides brillo) {
        Column(
            modifier.fillMaxWidth().semantics(mergeDescendants = true) { text = AnnotatedString(cargando) },
            verticalArrangement = Arrangement.spacedBy(separacion),
            content = contenido,
        )
    }
}

/**
 * Un bloque de un [Esqueleto]: ocupa el sitio de lo que va a llegar, a escuadra como todo lo que va sobre el papel. El brillo cruza la pantalla de izquierda a derecha
 * y pasa por todos los bloques a la vez, como una sola luz.
 */
@Composable
fun Hueso(modifier: Modifier = Modifier, forma: Shape = RectangleShape) {
    val oscuro = esOscuro()
    val base = if (oscuro) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHighest
    val luz = (if (oscuro) MaterialTheme.colorScheme.surfaceBright else MaterialTheme.colorScheme.surfaceContainerLowest).copy(alpha = 0.7f)
    val brillo = LocalBrillo.current
    val anchoPantalla = LocalWindowInfo.current.containerSize.width.toFloat()
    // Dónde empieza el bloque en la pantalla: se lee al dibujar, sin volver a componer.
    val origen = remember { FloatArray(1) }
    Box(
        modifier
            .onGloballyPositioned { origen[0] = it.positionInRoot().x }
            .clip(forma)
            .drawBehind {
                drawRect(base)
                val avance = brillo?.value ?: return@drawBehind
                val franja = anchoPantalla * ANCHO_FRANJA
                val centro = -franja + avance * (anchoPantalla + 2 * franja) - origen[0]
                drawRect(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, luz, Color.Transparent),
                        startX = centro - franja / 2,
                        endX = centro + franja / 2,
                    ),
                )
            },
    )
}

/** El hueso de una fila de lista: un círculo y dos líneas. */
@Composable
fun HuesoDeFila(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        Hueso(Modifier.size(22.dp), CircleShape)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Hueso(Modifier.fillMaxWidth(0.6f).height(14.dp))
            Hueso(Modifier.fillMaxWidth(0.35f).height(12.dp))
        }
        Hueso(Modifier.padding(start = Espacio.s).size(width = 64.dp, height = 14.dp))
    }
}

/** true si en el móvil se han quitado las animaciones (Accesibilidad > Quitar animaciones, o su escala a cero). */
@Composable
fun animacionesReducidas(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** Por dónde va el brillo del [Esqueleto] que hay alrededor, de 0 a 1; null si no hay brillo. */
private val LocalBrillo = compositionLocalOf<State<Float>?> { null }

private const val FILAS_DE_LISTA = 5
private const val BARRIDO_MS = 1_300
private const val PAUSA_MS = 500

/** Lo que mide la franja de luz, en anchos de pantalla. */
private const val ANCHO_FRANJA = 0.6f

/**
 * Una pestaña mientras llega lo primero: las cuatro vistas del selector, la frase en dos líneas, el dibujo y las filas de la
 * primera sección, donde van a salir, para que nada salte.
 */
@Composable
fun EsqueletoDePestana(modifier: Modifier = Modifier) {
    Esqueleto(modifier) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(VISTAS) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    Hueso(Modifier.size(width = 22.dp, height = 14.dp), CircleShape)
                    Hueso(Modifier.size(width = 48.dp, height = 12.dp))
                }
            }
        }
        Column(Modifier.padding(vertical = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Hueso(Modifier.fillMaxWidth(0.9f).height(28.dp))
            Hueso(Modifier.fillMaxWidth(0.6f).height(28.dp))
        }
        Hueso(Modifier.fillMaxWidth().height(150.dp).aSangre())
        Hueso(Modifier.padding(top = Espacio.m).fillMaxWidth(0.35f).height(18.dp))
        repeat(4) { HuesoDeFila(Modifier.padding(vertical = Espacio.xs)) }
    }
}

/** Las del selector: total, cada persona y la conjunta. */
private const val VISTAS = 4
