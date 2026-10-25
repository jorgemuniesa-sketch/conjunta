package es.carteraconjunta.app.ui.componentes

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Text(titulo, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        if (descripcion != null) {
            Text(descripcion, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Una pantalla interior de una pestaña: el botón atrás del móvil y la vuelta de arriba llevan a [volverA], y debajo
 * va el contenido, que se desplaza. Con [titulo], su título y su [descripcion]; sin él, el contenido trae el suyo.
 */
@Composable
fun PantallaInterior(
    volverA: String,
    alVolver: () -> Unit,
    modifier: Modifier = Modifier,
    titulo: String? = null,
    descripcion: String? = null,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = alVolver)
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.l)
            .padding(top = Espacio.s, bottom = Espacio.xl),
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        BotonVolver(volverA, alVolver)
        if (titulo != null) TituloPantalla(titulo, descripcion = descripcion)
        contenido()
    }
}

/**
 * Una entrada de un menú: su [icono], su [titulo] y una línea de [estado] que dice cómo está eso ahora. Con [atencion]
 * el estado pide que se mire (va en ámbar; lo dice el texto, no solo el color). Sin [alAbrir] solo informa.
 */
@Immutable
class EntradaMenu(
    val titulo: String,
    val estado: String?,
    @DrawableRes val icono: Int,
    val atencion: Boolean = false,
    val alAbrir: (() -> Unit)? = null,
)

/** Un grupo de un menú: su nombre encima y sus [entradas] en una tarjeta, separadas por una línea. */
@Composable
fun GrupoMenu(titulo: String, entradas: List<EntradaMenu>, modifier: Modifier = Modifier) {
    if (entradas.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Text(
            titulo,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // En el margen, como los títulos de las listas: 4 dp hacia dentro se veían como un descuido.
            modifier = Modifier.semantics { heading() },
        )
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            entradas.forEachIndexed { i, entrada ->
                if (i > 0) {
                    // La línea empieza donde el texto, debajo del icono no hay nada que separar.
                    Separador(Modifier.padding(start = SANGRIA_TEXTO, end = Espacio.l))
                }
                FilaMenu(entrada)
            }
        }
    }
}

/** La fila de una [EntradaMenu]: icono en su círculo, nombre, estado y la flecha de entrar. */
@Composable
fun FilaMenu(entrada: EntradaMenu, modifier: Modifier = Modifier) {
    val alAbrir = entrada.alAbrir
    Row(
        modifier
            .fillMaxWidth()
            .then(if (alAbrir != null) Modifier.clickable(role = Role.Button, onClick = alAbrir) else Modifier)
            .heightIn(min = 68.dp)
            .padding(horizontal = Espacio.l, vertical = Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(entrada.icono, if (entrada.atencion) Conjunta.colores.atencion else MaterialTheme.colorScheme.primary, tamano = TAMANO_ICONO)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // El nombre en medio peso: un menú entero en seminegrita pesa demasiado con Inter.
            Text(entrada.titulo, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (entrada.estado != null) {
                // Lo que pide atención lleva además su icono delante: no se dice solo con el color.
                Row(horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    if (entrada.atencion) {
                        Icon(
                            painterResource(R.drawable.ic_info),
                            contentDescription = null,
                            tint = Conjunta.colores.atencion,
                            modifier = Modifier.alineadoConPrimeraLinea(MaterialTheme.typography.bodyMedium, 16.dp).size(16.dp),
                        )
                    }
                    Text(
                        entrada.estado,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (entrada.atencion) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant,
                        // Con la letra al 130 % el paso que toca («Importad vuestra clave de Enable Banking») no cabía en
                        // dos líneas y acababa en «…»: el estado se deja partir.
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (alAbrir != null) {
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private val TAMANO_ICONO = 40.dp

/** Donde empieza el texto de una fila: el relleno, el icono y su separación. */
private val SANGRIA_TEXTO = Espacio.l + TAMANO_ICONO + Espacio.m
