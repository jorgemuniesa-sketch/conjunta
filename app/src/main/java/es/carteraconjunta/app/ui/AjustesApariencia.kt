package es.carteraconjunta.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.ModoTema
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ConInterior
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.FilaInterruptor
import es.carteraconjunta.app.ui.componentes.FilaMenu
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.core.Persona

/*
 * Ajustes > Nombres y Ajustes > Apariencia: lo que cada persona cambia de cómo se ve la app en su móvil. Lo de qué se ve
 * en cada pantalla está en `Personalizar.kt`.
 */

/** Cómo se llama cada uno. De quién es el móvil se dijo al instalar la app y no se cambia: de ello depende qué se lee. */
@Composable
internal fun PantallaNombres(app: AppConjunta, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val preferencias = app.preferencias
    PantallaInterior(
        volverA,
        alVolver,
        modifier,
        titulo = stringResource(R.string.ajustes_nombres),
        descripcion = stringResource(R.string.ajustes_este_movil, preferencias.yo?.let(preferencias::nombre).orEmpty()),
    ) {
        Tarjeta(separacion = Espacio.l) {
            Persona.entries.forEach { p -> CampoNombre(preferencias, p, app::guardarNombre) }
        }
    }
}

/** El nombre de una persona, con su inicial delante en su baldosa, del color que la distingue en los gráficos. */
@Composable
private fun CampoNombre(preferencias: Preferencias, persona: Persona, alGuardar: (Persona, String) -> Unit) {
    var nombre by remember { mutableStateOf(preferencias.nombre(persona)) }
    val color = Conjunta.colores.serie(if (persona == Persona.P1) 0 else 1)
    OutlinedTextField(
        value = nombre,
        onValueChange = {
            nombre = it.take(40)
            if (nombre.isNotBlank()) alGuardar(persona, nombre)
        },
        label = { Text(stringResource(if (persona == Persona.P1) R.string.persona_1 else R.string.persona_2)) },
        leadingIcon = { Inicial(nombre, color) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * La inicial de un nombre en su baldosa, del [color] de esa persona. Decorativa: el nombre ya está escrito al lado. Con
 * [conBorde], un filo del color de la tarjeta alrededor, para ponerla encima de otra (las dos de Ajustes).
 */
@Composable
internal fun Inicial(nombre: String, color: Color, tamano: Dp = 32.dp, conBorde: Boolean = false) {
    val forma = RoundedCornerShape(percent = 32)
    Box(
        Modifier
            .size(tamano)
            .clip(forma)
            // Debajo, la tarjeta opaca: el color diluido no deja ver lo que tapa.
            .background(colorTarjeta())
            .padding(if (conBorde) 2.dp else 0.dp)
            .clip(forma)
            .background(color.copy(alpha = if (esOscuro()) 0.20f else 0.12f))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            nombre.trim().take(1).uppercase(),
            style = if (tamano >= 40.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            color = color,
        )
    }
}

/**
 * El tema de la app (como el móvil, claro u oscuro), si los importes de Inicio van tapados y qué se ve en cada pantalla
 * ([PantallaQueSeVe], que se abre dentro de esta con la transición de las pantallas interiores). Todo es de este móvil.
 */
@Composable
internal fun PantallaApariencia(app: AppConjunta, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val preferencias = app.preferencias
    val tema by preferencias.tema.collectAsStateWithLifecycle()
    val ocultos by preferencias.importesOcultos.collectAsStateWithLifecycle()
    var queSeVe by rememberSaveable { mutableStateOf(false) }
    val apariencia = stringResource(R.string.ajustes_apariencia)
    ConInterior(
        if (queSeVe) Unit else null,
        modifier,
        principal = {
            PantallaInterior(volverA, alVolver, titulo = apariencia) {
                Tarjeta(separacion = Espacio.l) {
                    CabeceraSeccion(stringResource(R.string.ajustes_tema), icono = R.drawable.ic_apariencia)
                    ElegirTema(tema, preferencias::elegirTema)
                }
                Tarjeta {
                    FilaInterruptor(
                        titulo = stringResource(R.string.ajustes_ocultar_importes),
                        ayuda = stringResource(R.string.ajustes_ocultar_importes_ayuda),
                        encendido = ocultos,
                        alCambiar = preferencias::ocultarImportes,
                        icono = if (ocultos) R.drawable.ic_importes_ocultos else R.drawable.ic_importes_visibles,
                    )
                }
                Tarjeta(relleno = 0.dp, separacion = 0.dp) {
                    FilaMenu(
                        EntradaMenu(stringResource(R.string.personalizar_ajustes_titulo), estadoQueSeVe(app), R.drawable.ic_editar) {
                            queSeVe = true
                        },
                    )
                }
            }
        },
    ) {
        PantallaQueSeVe(app, apariencia, alVolver = { queSeVe = false })
    }
}

/**
 * Los tres temas como tres muestras de la app en pequeño (el lienzo, una tarjeta con su cifra y un botón), cada una con
 * los colores de verdad de su tema; la de «Como el móvil», mitad y mitad. La elegida lleva el borde y la marca en el
 * verde de la marca, y su nombre debajo en tinta.
 */
@Composable
private fun ElegirTema(tema: ModoTema, alElegir: (ModoTema) -> Unit) {
    val haptico = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        ModoTema.entries.forEach { modo ->
            val elegida = tema == modo
            val borde by animateColorAsState(
                if (elegida) MaterialTheme.colorScheme.primary else Conjunta.colores.trazo,
                tween(Movimiento.CORTO),
                label = "borde",
            )
            Column(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .selectable(selected = elegida, role = Role.RadioButton) {
                        if (!elegida) {
                            haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            alElegir(modo)
                        }
                    }
                    .padding(Espacio.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Espacio.s),
            ) {
                Box {
                    MuestraTema(
                        modo,
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.8f)
                            .clip(MaterialTheme.shapes.medium)
                            .border(if (elegida) 2.dp else 1.dp, borde, MaterialTheme.shapes.medium),
                    )
                    if (elegida) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(Espacio.s)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
                Text(
                    stringResource(nombreDeOpcion(modo)),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (elegida) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** La app en pequeño con los colores de [modo]: lienzo, una tarjeta con su cifra y una línea, y un botón. Decorativa. */
@Composable
private fun MuestraTema(modo: ModoTema, modifier: Modifier) {
    Canvas(modifier) {
        when (modo) {
            ModoTema.CLARO -> pintarMuestra(EsquemaClaro, ColoresConjunta.CLAROS, oscuro = false)
            ModoTema.OSCURO -> pintarMuestra(EsquemaOscuro, ColoresConjunta.OSCUROS, oscuro = true)
            ModoTema.SISTEMA -> {
                // Mitad y mitad, cortadas en diagonal: como el móvil, de día o de noche.
                val corte = Path().apply {
                    moveTo(size.width * 0.62f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(size.width * 0.38f, size.height)
                    close()
                }
                pintarMuestra(EsquemaClaro, ColoresConjunta.CLAROS, oscuro = false)
                clipPath(corte) { pintarMuestra(EsquemaOscuro, ColoresConjunta.OSCUROS, oscuro = true) }
            }
        }
    }
}

/** Pinta la muestra de un tema en una rejilla de 20 unidades de ancho. */
private fun DrawScope.pintarMuestra(esquema: ColorScheme, colores: ColoresConjunta, oscuro: Boolean) {
    val u = size.width / 20f
    val redondo = CornerRadius(u)
    drawRect(esquema.background)
    // La cabecera: el título de la pestaña.
    drawRoundRect(esquema.onSurface, Offset(2.5f * u, 2.6f * u), Size(8f * u, 1.6f * u), redondo)
    // Una tarjeta con su etiqueta, su cifra y una línea de detalle.
    val tarjeta = if (oscuro) esquema.surfaceContainer else esquema.surfaceContainerLowest
    val origen = Offset(2f * u, 6.2f * u)
    val medida = Size(16f * u, 10f * u)
    drawRoundRect(tarjeta, origen, medida, CornerRadius(2.4f * u))
    drawRoundRect(colores.trazo, origen, medida, CornerRadius(2.4f * u), style = Stroke(0.25f * u))
    drawRoundRect(esquema.onSurfaceVariant, Offset(4f * u, 8.4f * u), Size(6f * u, 1f * u), redondo)
    drawRoundRect(esquema.onSurface, Offset(4f * u, 10.6f * u), Size(10f * u, 2f * u), redondo)
    drawRoundRect(colores.positivo, Offset(4f * u, 13.8f * u), Size(5f * u, 0.9f * u), redondo)
    // El botón, en el verde de la marca de ese tema.
    drawRoundRect(esquema.primary, Offset(2f * u, size.height - 5.4f * u), Size(16f * u, 3f * u), CornerRadius(1.5f * u))
}

private fun nombreDeOpcion(modo: ModoTema): Int = when (modo) {
    ModoTema.SISTEMA -> R.string.ajustes_tema_opcion_sistema
    ModoTema.CLARO -> R.string.ajustes_tema_opcion_claro
    ModoTema.OSCURO -> R.string.ajustes_tema_opcion_oscuro
}
