package es.carteraconjunta.app.movimientos

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import java.time.LocalDate

/*
 * Las piezas de las listas de movimientos (ver *Componentes* en docs/DISENO.md): la fila de un movimiento, la cabecera
 * de un día y el tramo de tarjeta con el que las filas de una lista perezosa se ven juntas en una tarjeta. Las usan la
 * lista del mes, el buscador, los movimientos de una categoría, de una cifra o de una etiqueta, y «Por revisar»: un
 * movimiento se ve igual en todas.
 */

/** Dónde empieza el texto de una fila: el relleno de la tarjeta, el icono y su separación. Ahí empiezan las líneas. */
val SANGRIA_FILA: Dp = Espacio.relleno + 40.dp + Espacio.m

/**
 * La fila de un movimiento: el icono de su categoría, su nombre (en dos líneas como mucho), la categoría y la cuenta debajo y, si
 * tiene nota o etiquetas, una línea pequeña con ellas. A la derecha el importe con su signo, en cifras de ancho fijo
 * para que la columna se lea: verde lo que entra, rojo lo que sale, y en tinta secundaria lo que solo cambia de sitio
 * (un traspaso o una inversión no son gasto ni ingreso). Mide al menos 64 dp y se toca entera.
 *
 * [delante] va antes de la cuenta en la línea de debajo (la fecha, en una lista que no va por días).
 */
@Composable
fun FilaMovimiento(
    m: Movimiento,
    cuenta: Cuenta?,
    anotacion: Anotacion?,
    modifier: Modifier = Modifier,
    delante: String? = null,
    alTocar: () -> Unit,
) {
    // La categoría delante de la cuenta: es lo que se mira (y lo que se corrige) al repasar una lista.
    val detalle = listOfNotNull(delante, textoCategoria(m), cuenta?.let(::nombreCuenta)).joinToString(" · ")
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.movimientos_ver_detalle), role = Role.Button, onClick = alTocar)
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(m.categoria, tamano = 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Hasta dos líneas: con la letra grande, mejor un nombre partido que uno cortado.
            Text(conceptoDe(m), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                detalle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (anotacion != null && !anotacion.vacia) LineaAnotacion(anotacion)
        }
        TextoImporte(
            conSigno(m.importe),
            Modifier.padding(start = Espacio.xs),
            estilo = MaterialTheme.typography.titleSmall,
            color = colorDeFila(m),
            proporcion = 1f,
        )
    }
}

/** El color del importe de una fila: el de lo que entra o sale, o tinta secundaria si el dinero solo cambia de sitio. */
@Composable
internal fun colorDeFila(m: Movimiento): Color =
    if (Totales.cambiaDeSitio(m)) Conjunta.colores.neutro else colorImporte(m.importe) ?: MaterialTheme.colorScheme.onSurface

/** Lo que dice la fila de la categoría: «Traspaso, no cuenta», «Sin categoría», «Ropa · a mano» o su nombre. */
@Composable
private fun textoCategoria(m: Movimiento): String {
    val actual = m.categoria
    return when {
        actual == Categoria.TRASPASO -> stringResource(R.string.movimientos_traspaso)
        actual == null -> stringResource(R.string.movimientos_sin_categoria)
        m.origenCategoria == OrigenCategoria.MANUAL -> stringResource(R.string.movimientos_a_mano, nombreDeCategoria(m, actual))
        else -> nombreDeCategoria(m, actual)
    }
}

/**
 * La cabecera de un día de una lista: «Hoy · Lunes, 12 de octubre», «Ayer · …» o el día a secas (con el año si no es
 * el de ahora), en tinta secundaria y anunciada como encabezado. Con [total], a la derecha, lo que suma ese día.
 */
@Composable
fun CabeceraDia(fecha: LocalDate, modifier: Modifier = Modifier, total: String? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = Espacio.s).semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            nombreDelDia(fecha, AppConjunta.hoyMadridFecha()),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (total != null) {
            Text(total, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** El nombre de un día en una cabecera: «Hoy · …» y «Ayer · …» delante, y el año solo si no es el de [hoy]. */
@Composable
internal fun nombreDelDia(fecha: LocalDate, hoy: LocalDate): String {
    val dia = Formato.dia(fecha) + if (fecha.year != hoy.year) " de " + fecha.year else ""
    return when (fecha) {
        hoy -> stringResource(R.string.movimientos_hoy, dia.replaceFirstChar { it.lowercaseChar() })
        hoy.minusDays(1) -> stringResource(R.string.movimientos_ayer, dia.replaceFirstChar { it.lowercaseChar() })
        else -> dia
    }
}

/**
 * Los movimientos de un día: su cabecera y sus filas en una tarjeta, separadas por una línea que empieza donde el
 * texto. Tocar uno abre su detalle. Los que tienen nota o etiquetas ([anotaciones]) lo dicen en una línea pequeña.
 */
@Composable
internal fun DiaDeMovimientos(
    fecha: LocalDate,
    movimientos: List<Movimiento>,
    cuentasPorId: Map<String, Cuenta>,
    anotaciones: Anotaciones,
    alTocar: (Movimiento) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        CabeceraDia(fecha)
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            movimientos.forEachIndexed { i, m ->
                if (i > 0) Separador(Modifier.padding(start = SANGRIA_FILA))
                FilaMovimiento(m, cuentasPorId[m.cuentaId], anotaciones.de(m)) { alTocar(m) }
            }
        }
    }
}

/**
 * Un trozo de una tarjeta, para las listas perezosas que pintan cada fila por separado (el buscador): con el fondo y el
 * borde de una [Tarjeta], las esquinas redondas solo en la [primera] y la [ultima] fila del grupo, y una línea arriba
 * (desde donde empieza el texto) en las que no son la primera. Las filas seguidas se ven como una sola tarjeta.
 */
fun Modifier.tramoDeTarjeta(primera: Boolean, ultima: Boolean, fondo: Color, trazo: Color, radio: Dp = 24.dp): Modifier =
    clipToBounds().drawBehind {
        val r = radio.toPx()
        val grosor = 1.dp.toPx()
        // El rectángulo se alarga por fuera de lo que se ve en los lados que no son el principio o el final del grupo:
        // así solo se ven las esquinas que tocan y los bordes de los lados.
        val arriba = if (primera) 0f else -2 * r
        val abajo = if (ultima) size.height else size.height + 2 * r
        val esquina = CornerRadius(r)
        drawRoundRect(fondo, Offset(0f, arriba), Size(size.width, abajo - arriba), esquina)
        val medio = grosor / 2
        drawRoundRect(trazo, Offset(medio, arriba + medio), Size(size.width - grosor, abajo - arriba - grosor), esquina, style = Stroke(grosor))
        if (!primera) drawRect(trazo, Offset(SANGRIA_FILA.toPx(), 0f), Size(size.width - SANGRIA_FILA.toPx(), grosor))
    }

/** [tramoDeTarjeta] con los colores de una tarjeta. */
@Composable
fun Modifier.tramoDeTarjeta(primera: Boolean, ultima: Boolean): Modifier =
    tramoDeTarjeta(primera, ultima, colorTarjeta(), Conjunta.colores.trazo)

/**
 * La cabecera de una pantalla interior de una lista (una categoría, una cifra, una etiqueta): su icono en grande, el
 * título en la letra de los títulos y debajo de qué periodo y de qué vista es.
 */
@Composable
internal fun CabeceraDeLista(titulo: String, subtitulo: String, icono: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        icono()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            TextoSuave(subtitulo)
        }
    }
}

/**
 * La cifra protagonista de una pantalla interior, al aire sobre el lienzo (ver *Portada* en docs/DISENO.md): arriba la
 * [etiqueta] (cuántos movimientos), la [cifra] grande con los céntimos pequeños en su [color] y debajo lo que hay que
 * saber de ella. Nunca se corta: con millones o con la letra grande se encoge.
 */
@Composable
internal fun CifraProtagonista(
    etiqueta: String,
    cifra: String,
    color: Color,
    modifier: Modifier = Modifier,
    detalle: @Composable ColumnScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(vertical = Espacio.xs), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Text(etiqueta, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoImporte(cifra, estilo = MaterialTheme.typography.displaySmall, color = color)
        Column(Modifier.padding(top = Espacio.xs), verticalArrangement = Arrangement.spacedBy(Espacio.xs), content = detalle)
    }
}

/** Un título de bloque dentro de una lista («Los movimientos»), anunciado como encabezado. */
@Composable
internal fun TituloBloque(texto: String, modifier: Modifier = Modifier) {
    Text(
        texto,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(top = Espacio.s).semantics { heading() },
    )
}

/**
 * La acción de la derecha de una cabecera («Palabras clave», «Editar», «Ver movimientos»): un botón de texto en el verde
 * de la marca, con su icono si lo tiene, cuyo texto termina justo en el borde del contenido (el relleno del botón queda
 * por fuera, donde se ve la onda al tocarlo). Mide 48 dp de alto.
 */
@Composable
fun AccionCabecera(texto: String, @DrawableRes icono: Int? = null, activa: Boolean = true, alPulsar: () -> Unit) {
    BotonTexto(
        onClick = alPulsar,
        enabled = activa,
        // El relleno de un botón de texto es de 12 dp a cada lado: se lleva a la derecha para que el texto se alinee.
        modifier = Modifier.offset(x = Espacio.m).heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = Espacio.m),
    ) {
        if (icono != null) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.padding(end = Espacio.s).size(18.dp))
        }
        Text(texto, maxLines = 1)
    }
}

/** Un hueco al final de una lista, para que lo último no quede pegado a la barra de pestañas. */
@Composable
internal fun FinDeLista() = Spacer(Modifier.height(Espacio.l))
