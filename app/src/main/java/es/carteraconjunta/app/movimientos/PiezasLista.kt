package es.carteraconjunta.app.movimientos

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Noche
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.BloqueDeColor
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.FichaIcono
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.LocalDate
import java.time.YearMonth

/*
 * Las piezas de las listas de movimientos (ver *Componentes* en docs/DISENO.md): la fila de un movimiento, la cabecera
 * de un día y el tramo de tarjeta con el que las filas de una lista perezosa se ven juntas en una tarjeta. Las usan la
 * lista del mes, el buscador, los movimientos de una categoría, de una cifra o de una etiqueta, y «Por revisar»: un
 * movimiento se ve igual en todas.
 */

/**
 * La fila de un movimiento: el icono de su categoría, su nombre (en dos líneas como mucho) y debajo la categoría y la
 * cuenta y, si tiene nota o etiquetas, una línea pequeña con ellas. En la columna de la derecha, el importe con su signo:
 * en gris si solo cambia de sitio (un traspaso o una inversión no son gasto ni ingreso). Se toca entera.
 *
 * [delante] va antes de la cuenta en la línea de debajo (la fecha, en una lista que no va por días). Lo que ya dice el
 * título de la lista ([sabido]) no se repite en cada fila.
 */
@Composable
fun FilaMovimiento(
    m: Movimiento,
    cuenta: Cuenta?,
    anotacion: Anotacion?,
    modifier: Modifier = Modifier,
    delante: String? = null,
    sabido: LoSabido = LoSabido.NADA,
    alTocar: () -> Unit,
) {
    val suya = if (anotacion == null || sabido.etiqueta == null) anotacion else anotacion.copy(etiquetas = anotacion.etiquetas.filter { Etiquetas.clave(it) != sabido.etiqueta })
    FilaLibro(
        titulo = conceptoDe(m),
        // La categoría delante de la cuenta: es lo que se mira (y lo que se corrige) al repasar una lista.
        detalle = listOfNotNull(delante, textoCategoria(m, sabido.categoria), cuenta?.takeUnless { sabido.unaCuenta }?.let(::nombreCuenta)).joinToString(" · ").ifEmpty { null },
        importe = conSigno(m.importe),
        modifier = modifier,
        apagado = Totales.cambiaDeSitio(m),
        icono = { IconoCategoria(m.categoria) },
        debajo = if (suya != null && !suya.vacia) { { LineaAnotacion(suya) } } else null,
        accion = stringResource(R.string.movimientos_ver_detalle),
        alTocar = alTocar,
    )
}

/**
 * Lo que ya se sabe de todos los movimientos de una lista y no hace falta decir en cada fila: su categoría, la clave de la
 * etiqueta que llevan o, si la vista solo tiene una ([unaCuenta]), la cuenta.
 */
@Immutable
class LoSabido(val categoria: Categoria? = null, val etiqueta: String? = null, val unaCuenta: Boolean = false) {
    companion object {
        val NADA = LoSabido()
    }
}

/**
 * Lo que dice la fila de la categoría: «Traspaso, no cuenta», «Sin categoría», «Ropa · a mano» o su nombre. En la lista de
 * esa misma categoría ([sabida]), solo lo que tiene de particular: «Devolución», «A mano» o nada.
 */
@Composable
private fun textoCategoria(m: Movimiento, sabida: Categoria?): String? {
    val actual = m.categoria
    return when {
        actual != null && actual == sabida -> when {
            Devoluciones.esDevolucion(m) -> stringResource(R.string.movimientos_fila_devolucion)
            m.origenCategoria == OrigenCategoria.MANUAL -> stringResource(R.string.movimientos_fila_a_mano)
            else -> null
        }
        actual == Categoria.TRASPASO -> stringResource(R.string.movimientos_traspaso)
        actual == null -> stringResource(R.string.movimientos_sin_categoria)
        m.origenCategoria == OrigenCategoria.MANUAL -> stringResource(R.string.movimientos_a_mano, nombreDeCategoria(m, actual))
        else -> nombreDeCategoria(m, actual)
    }
}

/**
 * La cabecera de un día de una lista: «Hoy · lunes, 12 de octubre», «Ayer · …» o el día a secas (con el año si no es el de
 * ahora), anunciada como encabezado. Con [total], a la derecha, lo que suma ese día.
 */
@Composable
fun CabeceraDia(fecha: LocalDate, modifier: Modifier = Modifier, total: String? = null) {
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }) {
        Row(Modifier.padding(start = 2.dp, end = 2.dp, top = Espacio.m, bottom = 10.dp), Arrangement.spacedBy(Espacio.m), Alignment.CenterVertically) {
            Text(nombreDelDia(fecha, AppConjunta.hoyMadridFecha()), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (total != null) Text(total, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
 * Los movimientos de un día: su cabecera, con lo que suma, y sus filas. Tocar uno abre su detalle. Los que tienen nota o
 * etiquetas ([anotaciones]) lo dicen en una línea pequeña. [sabido] es lo que ya dice el título de la lista.
 */
@Composable
internal fun DiaDeMovimientos(
    fecha: LocalDate,
    movimientos: List<Movimiento>,
    cuentasPorId: Map<String, Cuenta>,
    anotaciones: Anotaciones,
    alTocar: (Movimiento) -> Unit,
    sabido: LoSabido = LoSabido.NADA,
) {
    Column {
        // Lo que suma el día, sin lo que solo cambia de sitio. Con un solo movimiento ya lo dice su fila.
        val cuentan = movimientos.filterNot(Totales::cambiaDeSitio)
        CabeceraDia(fecha, total = if (cuentan.size > 1) conSigno(cuentan.map { it.importe }.suma()) else null)
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            movimientos.forEach { m -> FilaMovimiento(m, cuentasPorId[m.cuentaId], anotaciones.de(m), sabido = sabido) { alTocar(m) } }
        }
    }
}

/**
 * Lo que abre la pantalla de una cifra: un bloque de color ([bloque]: el de la categoría, el del dinero que entra o el de la
 * vista) con la [frase] que la dice, lo que importa en negrita, y debajo lo que hay que saber de ella ([notas]) y, plegado,
 * qué cuenta y qué no ([ayuda]), que es siempre lo mismo.
 */
@Composable
internal fun FraseDeCifra(frase: String, notas: List<String> = emptyList(), ayuda: String? = null, bloque: Color = Conjunta.colores.bloque, @DrawableRes icono: Int? = null) {
    BloqueDeColor(bloque) {
        if (icono != null) FichaIcono(icono, Noche.copy(alpha = 0.12f))
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Frase(frase)
            notas.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = Noche.copy(alpha = 0.76f)) }
            if (ayuda != null) AyudaPlegada(ayuda, etiqueta = stringResource(R.string.movimientos_cifra_que_cuenta), color = Noche.copy(alpha = 0.76f))
        }
    }
}

/** «12 movimientos», «1 movimiento», dentro de una frase: la cifra no se queda sola al final de una línea. */
@Composable
internal fun cuantosMovimientos(cantidad: Int): String = pluralStringResource(R.plurals.movimientos_cantidad, cantidad, cantidad).replaceFirst(' ', Dinero.ESPACIO_FIJO)

/** `diciembre`, o `diciembre de 2025` si no es de este año: un mes dentro de una frase. */
internal fun mesEnFrase(mes: YearMonth, hoy: LocalDate = AppConjunta.hoyMadridFecha()): String =
    Formato.mesLargo(mes).lowercase().let { if (mes.year == hoy.year) it.substringBefore(" de ") else it }

/** Si la [vista] solo tiene una de estas cuentas: entonces no hace falta decir de cuál es cada movimiento. */
internal fun unaSolaCuenta(cuentas: Collection<Cuenta>, vista: Vista): Boolean = cuentas.count { vista.incluye(it.titular) } == 1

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
        // El relleno del botón es de 12 dp a cada lado: se lleva a la derecha para que el texto se alinee.
        modifier = Modifier.offset(x = Espacio.m).heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = Espacio.m),
    ) {
        if (icono != null) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.padding(end = Espacio.s).size(18.dp))
        }
        // Un texto corto («Ver») se quedaría en medio del ancho mínimo del botón, separado del margen.
        Text(texto, Modifier.widthIn(min = ButtonDefaults.MinWidth - Espacio.m * 2), textAlign = TextAlign.End, maxLines = 1)
    }
}
