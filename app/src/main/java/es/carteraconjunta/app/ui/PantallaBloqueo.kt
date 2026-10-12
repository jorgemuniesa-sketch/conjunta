package es.carteraconjunta.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.ArosConjunta
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.animacionesReducidas

/**
 * Lo que se ve con la app bloqueada: la pantalla entera en el verde pino de la marca (el mismo de la pantalla de
 * arranque del sistema, así que se pasa de una a otra sin salto), los dos aros que se juntan, el nombre de la app y,
 * abajo, a mano del pulgar, el botón de desbloquear. Si el móvil no tiene bloqueo de pantalla ([sinBloqueoEnElMovil])
 * la app no se abre: explica por qué y lleva a los ajustes de seguridad del móvil.
 */
@Composable
fun PantallaBloqueo(sinBloqueoEnElMovil: Boolean, alDesbloquear: () -> Unit, alAbrirSeguridad: () -> Unit) {
    val c = Conjunta.colores
    IconosClarosEnLasBarras()
    // El texto y el botón llegan un instante después que los aros: primero la marca, luego lo que hay que hacer.
    val quieto = animacionesReducidas()
    var aLaVista by remember { mutableStateOf(quieto) }
    LaunchedEffect(Unit) { aLaVista = true }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(c.destacadoInicio, c.destacadoFin)))
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = 0.08f), Color.Transparent), center = Offset(size.width / 2, size.height * 0.36f), radius = size.width * 0.8f),
                    radius = size.width * 0.8f,
                    center = Offset(size.width / 2, size.height * 0.36f),
                )
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacio.xl, vertical = Espacio.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            ArosConjunta(112.dp, Color.White)
            AnimatedVisibility(
                aLaVista,
                enter = fadeIn(tween(Movimiento.LARGO, delayMillis = 260, easing = Movimiento.Llegada)) +
                    slideInVertically(tween(Movimiento.LARGO, delayMillis = 260, easing = Movimiento.Llegada)) { it / 6 },
            ) {
                Column(
                    Modifier.padding(top = Espacio.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Espacio.s),
                ) {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.bloqueo_subtitulo),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (sinBloqueoEnElMovil) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = Espacio.l)
                        .clip(MaterialTheme.shapes.large)
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), MaterialTheme.shapes.large)
                        .padding(Espacio.relleno),
                    verticalArrangement = Arrangement.spacedBy(Espacio.m),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                        IconoCirculo(R.drawable.ic_candado, Color.White, tamano = 36.dp)
                        Text(
                            stringResource(R.string.bloqueo_sin_bloqueo_titulo),
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        stringResource(R.string.bloqueo_sin_bloqueo),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.82f),
                    )
                }
                BotonClaro(stringResource(R.string.bloqueo_abrir_seguridad), alAbrirSeguridad)
                OutlinedButton(
                    onClick = alDesbloquear,
                    modifier = Modifier.fillMaxWidth().padding(top = Espacio.s).heightIn(min = 56.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                ) {
                    Text(stringResource(R.string.bloqueo_reintentar), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                }
            } else {
                BotonClaro(stringResource(R.string.bloqueo_desbloquear), alDesbloquear, icono = R.drawable.ic_candado)
            }
        }
    }
}

/** El botón principal sobre el verde: blanco, con el texto en el verde de la marca. */
@Composable
private fun BotonClaro(texto: String, alPulsar: () -> Unit, icono: Int? = null) {
    Button(
        onClick = alPulsar,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = VerdeMarca),
    ) {
        if (icono != null) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(20.dp))
            Box(Modifier.size(Espacio.s))
        }
        Text(texto, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}

/**
 * Mientras esta pantalla está a la vista, los iconos de la barra de estado y de navegación van en blanco para leerse
 * sobre el verde, también con el tema claro. Al irse se vuelven a poner como estaban.
 */
@Composable
private fun IconosClarosEnLasBarras() {
    val vista = LocalView.current
    DisposableEffect(vista) {
        val ventana = vista.context.actividad()?.window
        val control = ventana?.let { WindowCompat.getInsetsController(it, vista) }
        val antesArriba = control?.isAppearanceLightStatusBars
        val antesAbajo = control?.isAppearanceLightNavigationBars
        control?.isAppearanceLightStatusBars = false
        control?.isAppearanceLightNavigationBars = false
        onDispose {
            antesArriba?.let { control.isAppearanceLightStatusBars = it }
            antesAbajo?.let { control.isAppearanceLightNavigationBars = it }
        }
    }
}

private tailrec fun Context.actividad(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.actividad()
    else -> null
}
