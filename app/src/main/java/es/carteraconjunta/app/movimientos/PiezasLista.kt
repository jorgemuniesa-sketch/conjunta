package es.carteraconjunta.app.movimientos

import androidx.annotation.DrawableRes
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Raya
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.suma
import java.time.LocalDate

/*
 * Las piezas de las listas de movimientos (ver *Componentes* en docs/DISENO.md): la fila de un movimiento, la cabecera
 * de un día y el tramo de tarjeta con el que las filas de una lista perezosa se ven juntas en una tarjeta. Las usan la
 * lista del mes, el buscador, los movimientos de una categoría, de una cifra o de una etiqueta, y «Por revisar»: un
 * movimiento se ve igual en todas.
 */

/** Dónde empieza el texto de una fila: el relleno de la tarjeta, el icono y su separación. Ahí empiezan las líneas. */
val SANGRIA_FILA: Dp = Espacio.relleno

/**
 * La fila de un movimiento: el icono de su categoría, su nombre (en dos líneas como mucho) y debajo la categoría y la
 * cuenta y, si tiene nota o etiquetas, una línea pequeña con ellas. En la columna de la derecha, el importe con su signo:
 * en gris si solo cambia de sitio (un traspaso o una inversión no son gasto ni ingreso). Se toca entera.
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
    FilaLibro(
        titulo = conceptoDe(m),
        // La categoría delante de la cuenta: es lo que se mira (y lo que se corrige) al repasar una lista.
        detalle = listOfNotNull(delante, textoCategoria(m), cuenta?.let(::nombreCuenta)).joinToString(" · "),
        importe = conSigno(m.importe),
        modifier = modifier,
        apagado = Totales.cambiaDeSitio(m),
        icono = { IconoCategoria(m.categoria) },
        debajo = if (anotacion != null && !anotacion.vacia) { { LineaAnotacion(anotacion) } } else null,
        accion = stringResource(R.string.movimientos_ver_detalle),
        alTocar = alTocar,
    )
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
 * La cabecera de un día de una lista: «Hoy · lunes, 12 de octubre», «Ayer · …» o el día a secas (con el año si no es el de
 * ahora) sobre su raya, anunciada como encabezado. Con [total], a la derecha, lo que suma ese día.
 */
@Composable
fun CabeceraDia(fecha: LocalDate, modifier: Modifier = Modifier, total: String? = null) {
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }) {
        Row(Modifier.padding(top = Espacio.m, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(nombreDelDia(fecha, AppConjunta.hoyMadridFecha()), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (total != null) Text(total, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Raya()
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
 * Los movimientos de un día: su cabecera, con lo que suma, y sus filas. Tocar uno abre su detalle. Los que tienen nota o
 * etiquetas ([anotaciones]) lo dicen en una línea pequeña.
 */
@Composable
internal fun DiaDeMovimientos(
    fecha: LocalDate,
    movimientos: List<Movimiento>,
    cuentasPorId: Map<String, Cuenta>,
    anotaciones: Anotaciones,
    alTocar: (Movimiento) -> Unit,
) {
    Column {
        // Lo que suma el día, sin lo que solo cambia de sitio. Con un solo movimiento ya lo dice su fila.
        val cuentan = movimientos.filterNot(Totales::cambiaDeSitio)
        CabeceraDia(fecha, total = if (cuentan.size > 1) conSigno(cuentan.map { it.importe }.suma()) else null)
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            movimientos.forEach { m -> FilaMovimiento(m, cuentasPorId[m.cuentaId], anotaciones.de(m)) { alTocar(m) } }
        }
    }
}

/** Una fila suelta de una lista perezosa (el buscador), de borde a borde como las de una [Tarjeta]. */
@Suppress("UNUSED_PARAMETER")
fun Modifier.tramoDeTarjeta(primera: Boolean, ultima: Boolean): Modifier = aSangre()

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
 * La cifra protagonista de una pantalla interior: arriba la [etiqueta] (cuántos movimientos), la [cifra] grande con los
 * céntimos pequeños y debajo lo que hay que saber de ella. Nunca se corta: con millones o con la letra grande se encoge.
 */
@Composable
internal fun CifraProtagonista(
    etiqueta: String,
    cifra: String,
    color: Color,
    modifier: Modifier = Modifier,
    detalle: @Composable ColumnScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoImporte(cifra, estilo = MaterialTheme.typography.displayMedium, color = color)
        Column(Modifier.padding(top = Espacio.xs), verticalArrangement = Arrangement.spacedBy(Espacio.xs), content = detalle)
    }
}

/** Un título de bloque dentro de una lista («Los movimientos»), sin raya: la pone el primer día. Anunciado como encabezado. */
@Composable
internal fun TituloBloque(texto: String, modifier: Modifier = Modifier) =
    Text(texto, modifier.padding(top = Espacio.l).semantics { heading() }, style = MaterialTheme.typography.titleMedium)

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
