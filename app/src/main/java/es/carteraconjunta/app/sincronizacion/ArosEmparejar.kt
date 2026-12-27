package es.carteraconjunta.app.sincronizacion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.animacionesReducidas
import es.carteraconjunta.app.ui.componentes.dosCirculos

/*
 * El emparejamiento dicho con el signo de la app: dos círculos, uno por móvil, que se acercan a medida que los móviles se
 * encuentran, se conectan y comprueban el código, y que acaban pisándose como en el icono cuando ya están emparejados.
 * No se mueven solos: cada paso lo da Nearby o la persona (ver *Movimiento* en docs/DISENO.md).
 */

/** Lo cerca que están los círculos (0, separados; 1, pisándose como en el icono) en cada momento de [estado]. */
internal fun cercania(estado: EstadoNearby, emparejado: Boolean): Float = when (estado) {
    EstadoNearby.Inactivo -> if (emparejado) 1f else 0f
    is EstadoNearby.Buscando -> 0.12f
    EstadoNearby.Conectando -> 0.42f
    is EstadoNearby.Codigo -> 0.64f
    EstadoNearby.EsperandoAlOtro -> 0.8f
    EstadoNearby.Sincronizando -> 0.9f
    is EstadoNearby.Hecho -> 1f
    is EstadoNearby.Fallo -> if (emparejado) 1f else 0f
}

/**
 * Los dos círculos del emparejamiento, enormes y de borde a borde, con el nombre de cada móvil dentro: a la izquierda, este
 * ([este]); a la derecha, el otro ([otro]). [cercania] los acerca (con la curva de llegada, en dos tiempos largos) hasta
 * que se pisan como en el icono. El [codigo] que hay que comparar, cuando lo hay, va escrito encima, a lo grande.
 */
@Composable
internal fun ArosEmparejar(cercania: Float, este: String, otro: String, modifier: Modifier = Modifier, codigo: String? = null, uno: Boolean = true) {
    val quieto = animacionesReducidas()
    val juntos by animateFloatAsState(
        cercania.coerceIn(0f, 1f),
        if (quieto) snap() else tween(Movimiento.LARGO * 2, easing = Movimiento.Llegada),
        label = "circulos",
    )
    val c = Conjunta.colores
    // El color es el de la persona, no el del sitio: el azul es siempre la 1, también en el móvil de la 2.
    val (izquierda, derecha) = if (uno) c.uno to c.dos else c.dos to c.uno
    BoxWithConstraints(modifier.fillMaxWidth().aSangre().padding(vertical = Espacio.s), contentAlignment = Alignment.Center) {
        // Con los círculos ya pisados ocupan lo que en el icono; separados, los mismos dos, a los lados.
        val alto = (maxWidth - Espacio.margen * 2) / 1.72f
        Canvas(Modifier.fillMaxWidth().height(alto)) { dosCirculos(izquierda, derecha, c.ambos, juntos) }
        if (codigo != null) {
            Text(codigo, style = MaterialTheme.typography.displayLarge, color = Color.White, maxLines = 1, softWrap = false)
        } else if (cercania < 1f) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Espacio.margen), horizontalArrangement = Arrangement.SpaceAround) {
                Nombre(este, izquierda, Modifier.weight(1f))
                Nombre(otro, derecha, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Nombre(texto: String, sobre: Color, modifier: Modifier) {
    Text(
        texto,
        style = MaterialTheme.typography.titleMedium,
        color = if (sobre.luminance() > 0.3f) Color(0xFF15171C) else Color.White,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = modifier.padding(horizontal = Espacio.s),
    )
}

/** Los dos círculos ya juntos, en pequeño: el emparejamiento hecho, junto a «Emparejado con…». Decorativo. */
@Composable
internal fun ArosEmparejados(modifier: Modifier = Modifier) {
    LogoConjunta(28.dp, modifier)
}
