package es.carteraconjunta.app.ui.componentes

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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

/*
 * Menús y pantallas interiores: las filas de un menú (Ajustes) y el marco común de la pantalla a la que lleva cada una.
 */

/** Título de una pantalla interior, con una frase debajo si hace falta. Se anuncia como encabezado. */
@Composable
fun TituloPantalla(titulo: String, modifier: Modifier = Modifier, descripcion: String? = null) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(titulo, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        if (descripcion != null) {
            Text(descripcion, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * La cabecera de una pantalla interior: la flecha que vuelve a [volverA] y, a su lado, el [titulo] y las [acciones], con
 * una frase debajo si hace falta ([descripcion]).
 */
@Composable
fun CabeceraInterior(
    volverA: String,
    alVolver: () -> Unit,
    titulo: String?,
    modifier: Modifier = Modifier,
    descripcion: String? = null,
    acciones: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonVolver(volverA, alVolver)
            // El aire de arriba y abajo solo se nota en un título de dos líneas, que si no toca el borde.
            Box(Modifier.weight(1f).padding(vertical = 6.dp)) { if (titulo != null) TituloPantalla(titulo) }
            acciones()
        }
        if (descripcion != null) {
            Text(descripcion, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Una pantalla interior de una pestaña: el botón atrás del móvil y la flecha de arriba llevan a [volverA], y debajo va el
 * contenido, que se desplaza. Con [titulo], su título y su [descripcion]; sin él, el contenido trae el suyo.
 */
@Composable
fun PantallaInterior(
    volverA: String,
    alVolver: () -> Unit,
    modifier: Modifier = Modifier,
    titulo: String? = null,
    descripcion: String? = null,
    separacion: Dp = Espacio.xl,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = alVolver)
    Column(modifier.fillMaxSize()) {
        // La cabecera no se desplaza: desde cualquier sitio de la pantalla se ve dónde se está y se puede volver.
        CabeceraInterior(volverA, alVolver, titulo, Modifier.padding(horizontal = Espacio.margen))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacio.margen)
                .padding(top = Espacio.xs, bottom = Espacio.xxl),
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
 * Una entrada de un menú: su [icono], su [titulo] y una línea de [estado] que dice cómo está eso ahora. Con [atencion]
 * el estado pide que se mire (va en su color; lo dice el texto, no solo el color). Sin [alAbrir] solo informa.
 */
@Immutable
class EntradaMenu(
    val titulo: String,
    val estado: String?,
    @DrawableRes val icono: Int,
    val atencion: Boolean = false,
    val alAbrir: (() -> Unit)? = null,
)

/** Un grupo de un menú: su nombre sobre la raya y sus [entradas], una debajo de otra. */
@Composable
fun GrupoMenu(titulo: String, entradas: List<EntradaMenu>, modifier: Modifier = Modifier) {
    if (entradas.isEmpty()) return
    Seccion(titulo, modifier) {
        entradas.forEach { FilaMenu(it) }
    }
}

/** La fila de una [EntradaMenu]: el nombre, cómo está y la flecha de entrar, sobre su línea. */
@Composable
fun FilaMenu(entrada: EntradaMenu, modifier: Modifier = Modifier) {
    val alAbrir = entrada.alAbrir
    val trazo = Conjunta.colores.trazo
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind { drawRect(trazo, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .then(if (alAbrir != null) Modifier.clickable(role = Role.Button, onClick = alAbrir) else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.margen, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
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
