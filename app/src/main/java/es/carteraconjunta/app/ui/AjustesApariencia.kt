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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.ModoTema
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ConInterior
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.FilaMenu
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.InterruptorDeLibro
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista

/*
 * Ajustes > Nombres y Ajustes > Apariencia: lo que cada persona cambia de cómo se ve la app en su móvil. Lo de qué se ve
 * en cada pantalla está en `Personalizar.kt`.
 */

/** Cómo se llama cada uno. De quién es el móvil se dijo al instalar la app y no se cambia: de ello depende qué se lee. */
@Composable
internal fun PantallaNombres(app: AppConjunta, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val preferencias = app.preferencias
    val escritos = remember { mutableStateMapOf<Persona, String>().apply { Persona.entries.forEach { put(it, preferencias.nombre(it)) } } }
    val iguales = sonIguales(escritos.getValue(Persona.P1), escritos.getValue(Persona.P2))
    PantallaInterior(
        volverA,
        alVolver,
        modifier,
        titulo = stringResource(R.string.ajustes_nombres),
    ) {
        preferencias.yo?.let { Frase(stringResource(R.string.ajustes_nombres_frase, preferencias.nombre(it))) }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Persona.entries.forEach { p ->
                val nombre = escritos.getValue(p)
                CampoNombre(
                    p,
                    nombre,
                    error = when {
                        nombre.isBlank() -> stringResource(R.string.ajustes_nombres_vacio, preferencias.nombre(p))
                        iguales && p == Persona.P2 -> stringResource(R.string.inicio_nombres_iguales)
                        else -> null
                    },
                ) { escrito ->
                    escritos[p] = escrito
                    // Se guarda según se escribe, los dos a la vez: así también se pueden cruzar («Ana» y «Luis» por «Luis» y «Ana»).
                    if (escritos.values.none { it.isBlank() } && !sonIguales(escritos.getValue(Persona.P1), escritos.getValue(Persona.P2))) {
                        Persona.entries.filter { preferencias.nombre(it) != escritos.getValue(it).trim() }.forEach { app.guardarNombre(it, escritos.getValue(it)) }
                    }
                }
            }
            Text(
                stringResource(R.string.ajustes_nombres_ayuda),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** El nombre de una persona, con su círculo delante, en su tinta. Con [error], por qué lo escrito no se ha guardado. */
@Composable
private fun CampoNombre(persona: Persona, nombre: String, error: String?, alEscribir: (String) -> Unit) {
    OutlinedTextField(
        value = nombre,
        onValueChange = { alEscribir(it.take(40)) },
        label = { Text(stringResource(if (persona == Persona.P1) R.string.persona_1 else R.string.persona_2)) },
        leadingIcon = { Inicial(nombre, if (persona == Persona.P1) Conjunta.colores.uno else Conjunta.colores.dos) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Si dos nombres son el mismo, sin mirar mayúsculas ni espacios: así nada en la app diría de quién es. */
internal fun sonIguales(uno: String, otro: String): Boolean = uno.trim().equals(otro.trim(), ignoreCase = true)

/** La inicial de un nombre sobre el círculo de la tinta de esa persona ([color]). Decorativa: el nombre va escrito al lado. */
@Composable
internal fun Inicial(nombre: String, color: Color, tamano: Dp = 32.dp) {
    Box(Modifier.size(tamano).clip(CircleShape).background(color).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Text(
            nombre.trim().take(1).uppercase(),
            style = if (tamano >= 40.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            color = if (color.luminance() > 0.3f) Color(0xFF15171C) else Color.White,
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
                    CabeceraSeccion(stringResource(R.string.ajustes_tema))
                    ElegirTema(tema, preferencias::elegirTema)
                }
                Seccion(stringResource(R.string.personalizar_pantallas)) {
                    InterruptorDeLibro(
                        titulo = stringResource(R.string.ajustes_ocultar_importes),
                        ayuda = stringResource(R.string.ajustes_ocultar_importes_ayuda),
                        encendido = ocultos,
                        alCambiar = preferencias::ocultarImportes,
                    )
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
 * Los tres temas como tres muestras de la app en pequeño, cada una con los colores de verdad de su tema; la de «Como el
 * móvil», mitad y mitad. La elegida lleva debajo de su nombre la raya de la vista, como en cualquier sitio donde se elige.
 */
@Composable
private fun ElegirTema(tema: ModoTema, alElegir: (ModoTema) -> Unit) {
    val haptico = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        ModoTema.entries.forEach { modo ->
            val elegida = tema == modo
            val raya by animateColorAsState(
                if (elegida) Conjunta.colores.acento else Color.Transparent,
                tween(Movimiento.CORTO),
                label = "raya",
            )
            Column(
                Modifier
                    .weight(1f)
                    .selectable(selected = elegida, role = Role.RadioButton) {
                        if (!elegida) {
                            haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            alElegir(modo)
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Espacio.s),
            ) {
                MuestraTema(modo, Modifier.fillMaxWidth().aspectRatio(0.8f).border(1.dp, MaterialTheme.colorScheme.outlineVariant))
                Text(
                    stringResource(nombreDeOpcion(modo)),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (elegida) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (elegida) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Box(Modifier.fillMaxWidth().height(3.dp).background(raya))
            }
        }
    }
}

/** La app en pequeño con los colores de [modo]: su frase, su gráfico y dos filas. Decorativa. */
@Composable
private fun MuestraTema(modo: ModoTema, modifier: Modifier) {
    val vista = LocalContext.current.let { (it.applicationContext as? AppConjunta)?.preferencias?.vista?.value } ?: Vista.TOTAL
    val claro = remember(vista) { tintaDe(vista, oscuro = false).let { esquemaDe(false, it) to ColoresConjunta.de(false, it) } }
    val oscuro = remember(vista) { tintaDe(vista, oscuro = true).let { esquemaDe(true, it) to ColoresConjunta.de(true, it) } }
    Canvas(modifier) {
        when (modo) {
            ModoTema.CLARO -> pintarMuestra(claro.first, claro.second)
            ModoTema.OSCURO -> pintarMuestra(oscuro.first, oscuro.second)
            ModoTema.SISTEMA -> {
                // Mitad y mitad: como el móvil, de día o de noche.
                pintarMuestra(claro.first, claro.second)
                clipRect(left = size.width / 2f) { pintarMuestra(oscuro.first, oscuro.second) }
            }
        }
    }
}

/** Pinta la muestra de un tema en una rejilla de 20 unidades de ancho. */
private fun DrawScope.pintarMuestra(esquema: ColorScheme, colores: ColoresConjunta) {
    val u = size.width / 20f
    drawRect(esquema.background)
    // La frase.
    drawRect(esquema.onSurface, Offset(2f * u, 2.4f * u), Size(13f * u, 1.3f * u))
    drawRect(esquema.onSurface, Offset(2f * u, 4.6f * u), Size(9f * u, 1.3f * u))
    // El gráfico, en escalera, con su eje.
    listOf(1f, 1.6f, 1.6f, 3.4f, 4.2f).forEachIndexed { i, alto ->
        drawRect(colores.acento.copy(alpha = 0.22f), Offset(i * 2.6f * u, (13f - alto) * u), Size(2.6f * u, alto * u))
        drawRect(colores.acento, Offset(i * 2.6f * u, (13f - alto) * u), Size(2.6f * u, 0.45f * u))
    }
    drawRect(colores.raya, Offset(0f, 13f * u), Size(size.width, 0.35f * u))
    // Dos filas con su importe.
    for (y in listOf(16f, 20f)) {
        drawRect(esquema.onSurfaceVariant, Offset(2f * u, y * u), Size(7f * u, 1f * u))
        drawRect(esquema.onSurface, Offset(13.5f * u, y * u), Size(4.5f * u, 1f * u))
        drawRect(colores.trazo, Offset(0f, (y + 2.3f) * u), Size(size.width, 0.2f * u))
    }
}

private fun nombreDeOpcion(modo: ModoTema): Int = when (modo) {
    ModoTema.SISTEMA -> R.string.ajustes_tema_opcion_sistema
    ModoTema.CLARO -> R.string.ajustes_tema_opcion_claro
    ModoTema.OSCURO -> R.string.ajustes_tema_opcion_oscuro
}
