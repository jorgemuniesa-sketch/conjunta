package es.carteraconjunta.app.sincronizacion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.animacionesReducidas
import es.carteraconjunta.app.ui.componentes.dosCirculos

/*
 * El emparejamiento dicho con el signo de la app: dos círculos, uno por móvil, que se acercan a medida que los móviles se
 * encuentran, se conectan y comprueban el código, y que acaban pisándose como en el icono cuando ya están emparejados.
 * No se mueven solos: cada paso lo da el otro móvil o la persona (ver *Movimiento* en docs/DISENO.md).
 */

/** Lo cerca que están los círculos (0, separados; 1, pisándose como en el icono) en cada momento de [estado]. */
internal fun cercania(estado: EstadoNearby, emparejado: Boolean): Float = when (estado) {
    EstadoNearby.Inactivo -> if (emparejado) 1f else 0f
    // No se han encontrado: cada uno por su lado.
    is EstadoNearby.Fallo -> 0f
    is EstadoNearby.Buscando -> 0.12f
    EstadoNearby.Conectando -> 0.42f
    is EstadoNearby.Codigo -> 0.42f
    EstadoNearby.EsperandoAlOtro -> 0.7f
    EstadoNearby.Sincronizando -> 0.85f
    is EstadoNearby.Hecho -> 1f
}

/** Lo que va escrito en un círculo mientras están separados: de quién es ese móvil y si es [este]. */
internal class DeQuien(val nombre: String, val este: Boolean)

/**
 * Los dos círculos, enormes y de borde a borde: el azul siempre a la izquierda y el naranja a la derecha, en los dos
 * móviles igual, para que las dos pantallas se comparen de un vistazo. [cercania] los acerca hasta que se pisan como en el
 * icono. Dentro, de quién es cada móvil; mientras hay un [codigo] que comparar, sus seis cifras, tres en cada uno.
 */
@Composable
internal fun ArosEmparejar(cercania: Float, uno: DeQuien, dos: DeQuien, modifier: Modifier = Modifier, codigo: String? = null) {
    val quieto = animacionesReducidas()
    val juntos by animateFloatAsState(
        cercania.coerceIn(0f, 1f),
        if (quieto) snap() else tween(Movimiento.LARGO * 2, easing = Movimiento.Llegada),
        label = "circulos",
    )
    val c = Conjunta.colores
    BoxWithConstraints(modifier.fillMaxWidth().aSangre().padding(vertical = Espacio.s), contentAlignment = Alignment.Center) {
        // Con los círculos ya pisados ocupan lo que en el icono; separados, los mismos dos, a los lados.
        val alto = (maxWidth - Espacio.margen * 2) / 1.72f
        Canvas(Modifier.fillMaxWidth().height(alto)) { dosCirculos(c.uno, c.dos, c.ambos, juntos) }
        val cifras = codigo?.filter(Char::isDigit)
        if (cifras != null) {
            // Se leen las seis de una vez, no dos números de tres.
            Row(Modifier.fillMaxWidth().padding(horizontal = Espacio.margen).clearAndSetSemantics { contentDescription = cifras }) {
                Cifras(cifras.take(cifras.length / 2), c.uno, Modifier.weight(1f).padding(end = Espacio.l))
                Cifras(cifras.drop(cifras.length / 2), c.dos, Modifier.weight(1f).padding(start = Espacio.l))
            }
        } else if (cercania < 1f) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Espacio.margen), horizontalArrangement = Arrangement.SpaceAround) {
                Nombre(uno, c.uno, Modifier.weight(1f))
                Nombre(dos, c.dos, Modifier.weight(1f))
            }
        }
    }
}

/** Lo que se lee sobre un círculo: blanco, o tinta si el círculo es claro. */
private fun tintaSobre(fondo: Color) = if (fondo.luminance() > 0.3f) Color(0xFF15171C) else Color.White

@Composable
private fun Cifras(texto: String, sobre: Color, modifier: Modifier) {
    Text(texto, modifier, style = MaterialTheme.typography.displayLarge, color = tintaSobre(sobre), textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
}

@Composable
private fun Nombre(movil: DeQuien, sobre: Color, modifier: Modifier) {
    val tinta = tintaSobre(sobre)
    Column(modifier.padding(horizontal = Espacio.s), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(movil.nombre, style = MaterialTheme.typography.titleMedium, color = tinta, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (movil.este) Text(stringResource(R.string.sinc_este_movil), style = MaterialTheme.typography.bodySmall, color = tinta, textAlign = TextAlign.Center)
    }
}
