package es.carteraconjunta.app.ui.componentes

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Noche

/*
 * Menús y pantallas interiores: las filas de un menú (Ajustes) y el marco común de la pantalla a la que lleva cada una.
 */

/** Título de una pantalla interior, con lo que es encima, en pequeño, si el título no lo dice ([sobre]), y una frase debajo si hace falta. Se anuncia como encabezado. */
@Composable
fun TituloPantalla(titulo: String, modifier: Modifier = Modifier, descripcion: String? = null, sobre: String? = null) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
            if (sobre != null) Text(sobre, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(titulo, style = MaterialTheme.typography.titleLarge)
        }
        if (descripcion != null) {
            Text(descripcion, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * La cabecera de una pantalla interior: la flecha que vuelve a [volverA] y, a su lado, el [titulo] y las [acciones], con
 * una frase debajo si hace falta ([descripcion]). [sobre], lo que es, en pequeño encima: «Análisis» sobre «Diciembre».
 */
@Composable
fun CabeceraInterior(
    volverA: String,
    alVolver: () -> Unit,
    titulo: String?,
    modifier: Modifier = Modifier,
    descripcion: String? = null,
    sobre: String? = null,
    acciones: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonVolver(volverA, alVolver)
            // El aire de arriba y abajo solo se nota en un título de dos líneas, que si no toca el borde.
            Box(Modifier.weight(1f).padding(vertical = 6.dp)) { if (titulo != null) TituloPantalla(titulo, sobre = sobre) }
            acciones()
        }
        if (descripcion != null) {
            Text(descripcion, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Una pantalla interior de una pestaña: el botón atrás del móvil y la flecha de arriba llevan a [volverA], y debajo va el
 * contenido, que se desplaza. Con [titulo], su título y su [descripcion]; sin él, el contenido trae el suyo. Lo de [fijo] (el
 * [SelectorVistaFijo]) se queda bajo la cabecera.
 */
@Composable
fun PantallaInterior(
    volverA: String,
    alVolver: () -> Unit,
    modifier: Modifier = Modifier,
    titulo: String? = null,
    descripcion: String? = null,
    separacion: Dp = Espacio.entreSecciones,
    fijo: (@Composable () -> Unit)? = null,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    val desplazamiento = rememberScrollState()
    BackHandler(onBack = alVolver)
    Column(modifier.fillMaxSize()) {
        // La cabecera no se desplaza: desde cualquier sitio de la pantalla se ve dónde se está y se puede volver.
        CabeceraInterior(volverA, alVolver, titulo, Modifier.padding(horizontal = Espacio.margen))
        fijo?.invoke()
        Column(
            Modifier
                .weight(1f)
                .nieblaArriba(desplazamiento)
                .verticalScroll(desplazamiento)
                .padding(horizontal = Espacio.margen)
                .padding(top = if (fijo == null) Espacio.xs else Espacio.bajoSelector, bottom = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(separacion),
        ) {
            if (descripcion != null) {
                Text(descripcion, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            contenido()
        }
    }
}

/**
 * Una entrada de un menú: su [titulo] y una línea de [estado] que dice cómo está eso ahora. Con [atencion]
 * el estado pide que se mire (va en su color; lo dice el texto, no solo el color). [icono], el de su ficha, sobre [bloque]. Sin [alAbrir] solo informa.
 */
@Immutable
class EntradaMenu(
    val titulo: String,
    val estado: String?,
    val atencion: Boolean = false,
    @param:DrawableRes val icono: Int? = null,
    val bloque: Color = Color.Unspecified,
    val alAbrir: (() -> Unit)? = null,
)

/** Un grupo de un menú: una tarjeta con su nombre y sus [entradas], una debajo de otra. */
@Composable
fun GrupoMenu(titulo: String, entradas: List<EntradaMenu>, modifier: Modifier = Modifier) {
    if (entradas.isEmpty()) return
    Seccion(titulo, modifier) {
        entradas.forEach { FilaMenu(it) }
    }
}

/** Atajos de dos en dos, cada uno con su icono: a dónde se puede ir desde aquí. Con la letra muy grande van de uno en uno. */
@Composable
fun RejillaDeAtajos(titulo: String, entradas: List<EntradaMenu>, modifier: Modifier = Modifier) {
    val porFila = if (LocalDensity.current.fontScale > LETRA_ENORME) 1 else 2
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Text(
            titulo,
            Modifier.padding(start = 2.dp, top = Espacio.m, bottom = Espacio.xs).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        entradas.chunked(porFila).forEach { fila ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                fila.forEach { Atajo(it, Modifier.weight(1f).fillMaxHeight()) }
                if (fila.size < porFila) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Atajo(entrada: EntradaMenu, modifier: Modifier) {
    Row(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(colorDePieza())
            .clickable(role = Role.Button) { entrada.alAbrir?.invoke() }
            .heightIn(min = 64.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (entrada.icono != null) FichaIcono(entrada.icono, entrada.bloque.takeOrElse { colorBaldosa() }, lado = 38.dp)
        Text(entrada.titulo, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** La fila de una [EntradaMenu]: el nombre, cómo está y la flecha de entrar. */
@Composable
fun FilaMenu(entrada: EntradaMenu, modifier: Modifier = Modifier) {
    val alAbrir = entrada.alAbrir
    Row(
        modifier
            .fillMaxWidth()
            .then(if (alAbrir != null) Modifier.clickable(role = Role.Button, onClick = alAbrir) else Modifier)
            .heightIn(min = 62.dp)
            .padding(start = if (entrada.icono == null) Espacio.margen else 14.dp, end = Espacio.margen, top = 8.dp, bottom = 8.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SEPARACION_ICONO),
    ) {
        if (entrada.icono != null) {
            val bloque = entrada.bloque.takeOrElse { colorDePieza() }
            FichaIcono(entrada.icono, bloque, tinta = if (entrada.bloque.isSpecified) Noche else MaterialTheme.colorScheme.onSurface)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(entrada.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (entrada.estado != null) {
                Text(
                    entrada.estado,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (entrada.atencion) FontWeight.SemiBold else null,
                    color = if (entrada.atencion) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant,
                    // Con la letra al 130 % el paso que toca («Importad vuestra clave de Enable Banking») no cabía en dos
                    // líneas y acababa en «…»: el estado se deja partir.
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (alAbrir != null) Entrar()
    }
}

/** La flecha de que algo se abre. Decorativa: que se puede tocar lo dice la fila. */
@Composable
fun Entrar(modifier: Modifier = Modifier) {
    Icon(painterResource(R.drawable.ic_chevron_derecha), contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = modifier.size(20.dp))
}
