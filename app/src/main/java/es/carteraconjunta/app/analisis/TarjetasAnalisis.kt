package es.carteraconjunta.app.analisis

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.movimientos.accionDe
import es.carteraconjunta.core.analisis.AnalisisMes
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.Comercio
import es.carteraconjunta.core.analisis.GastoCategoria
import es.carteraconjunta.core.analisis.Variacion
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import java.time.YearMonth

/** Cifras clave del mes: gastos frente al mes anterior y a la media, ingresos, ahorro, previsión y fijos. */
@Composable
fun ResumenMensual(app: AppConjunta, vista: Vista, mes: YearMonth, modifier: Modifier = Modifier) {
    val analisis = recordarAnalisis(app, vista, mes).value
    if (analisis == null) CargandoAnalisis(modifier) else ResumenMensual(analisis, modifier)
}

/**
 * Con [alVerCifra], los gastos, los ingresos, el ahorro y lo invertido se tocan (con su chevron) para ver de dónde
 * salen: en Movimientos abren sus movimientos del mes.
 */
@Composable
fun ResumenMensual(analisis: AnalisisMes, modifier: Modifier = Modifier, alVerCifra: ((CifraDelMes) -> Unit)? = null) {
    val r = analisis.resumen
    val t = r.totales
    TarjetaAnalisis(FormatoAnalisis.mes(r.mes), modifier) {
        Row(
            Modifier.tocable(alVerCifra?.let { { it(CifraDelMes.GASTOS) } }, accionDe(CifraDelMes.GASTOS), MaterialTheme.shapes.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.analisis_resumen_gastos),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(t.gastos.formatear(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            }
            if (alVerCifra != null) Flecha()
        }
        ChipVariacion(r.gastosVsAnterior, masEsMejor = false, R.string.analisis_vs_mes_anterior)
        r.gastosVsMedia?.let { ChipVariacion(it, masEsMejor = false, R.string.analisis_vs_media) }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            CifraTocable(
                stringResource(R.string.analisis_ingresos), FormatoAnalisis.eurosRedondos(t.ingresos), ColoresAnalisis.mejor(),
                CifraDelMes.INGRESOS, alVerCifra,
            )
            CifraTocable(
                stringResource(R.string.analisis_ahorro), FormatoAnalisis.eurosRedondos(t.ahorro),
                ColoresAnalisis.deTono(FormatoAnalisis.tono(t.ahorro, masEsMejor = true)),
                CifraDelMes.AHORRO, alVerCifra,
            )
            Cifra(
                stringResource(R.string.analisis_tasa_ahorro),
                r.tasaAhorro?.let(FormatoAnalisis::porcentaje) ?: stringResource(R.string.analisis_sin_dato),
                MaterialTheme.colorScheme.onSurface,
                Modifier.padding(vertical = 4.dp),
            )
        }
        if (t.invertido.centimos > 0) {
            Row(
                Modifier.fillMaxWidth().tocable(alVerCifra?.let { { it(CifraDelMes.INVERTIDO) } }, accionDe(CifraDelMes.INVERTIDO), MaterialTheme.shapes.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Secundario(stringResource(R.string.analisis_invertido, t.invertido.formatear()), Modifier.weight(1f))
                if (alVerCifra != null) Flecha()
            }
        }
        val acumulado = analisis.acumulado
        val proyeccion = acumulado.proyeccion
        if (proyeccion != null && acumulado.actual.size < acumulado.diasMes) {
            Text(
                stringResource(R.string.analisis_prevision_texto, proyeccion.estimada.formatear()),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                color = ColoresAnalisis.deTono(FormatoAnalisis.tono(proyeccion.estimada - r.anterior.gastos, masEsMejor = false)),
            )
            Secundario(stringResource(R.string.analisis_mismo_dia, acumulado.anteriorMismoDia.formatear()))
        }
        if (analisis.recurrentes.isNotEmpty()) {
            Secundario(stringResource(R.string.analisis_fijos_al_mes, analisis.recurrentesAlMes.formatear()))
        }
    }
}

/** Gasto por categoría con barras y su variación frente a la media (o al mes anterior si no hay media). */
@Composable
fun RankingCategorias(app: AppConjunta, vista: Vista, mes: YearMonth, modifier: Modifier = Modifier) {
    val analisis = recordarAnalisis(app, vista, mes).value
    if (analisis == null) CargandoAnalisis(modifier) else RankingCategorias(analisis.resumen.categorias, modifier)
}

/** Con [alVer], tocar una categoría lo llama (en Movimientos abre sus movimientos del mes). */
@Composable
fun RankingCategorias(categorias: List<GastoCategoria>, modifier: Modifier = Modifier, alVer: ((Categoria) -> Unit)? = null) {
    val conGasto = categorias.filter { it.gasto.centimos > 0 }
    val verMovimientos = stringResource(R.string.analisis_ver_movimientos)
    TarjetaAnalisis(stringResource(R.string.analisis_categorias_titulo), modifier) {
        if (conGasto.isEmpty()) Secundario(stringResource(R.string.analisis_sin_gastos))
        val maximo = conGasto.maxOfOrNull { it.gasto }
        conGasto.forEach { c ->
            Column(
                Modifier.tocable(alVer?.let { { it(c.categoria) } }, verMovimientos, MaterialTheme.shapes.small),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.categoria.nombre, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(c.gasto.formatear(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (alVer != null) Flecha()
                }
                Barra(FormatoAnalisis.fraccion(c.gasto, maximo ?: c.gasto), MaterialTheme.colorScheme.primary)
                Row {
                    Secundario(stringResource(R.string.analisis_peso, FormatoAnalisis.porcentaje(c.peso)), Modifier.weight(1f))
                    val (variacion, texto) = c.vsMedia?.let { it to R.string.analisis_vs_media_corto }
                        ?: (c.vsMesAnterior to R.string.analisis_vs_anterior_corto)
                    TextoVariacion(variacion, masEsMejor = false, texto)
                }
            }
        }
    }
}

/** Los cinco comercios o contrapartes donde más se ha gastado en el mes. */
@Composable
fun TopComercios(app: AppConjunta, vista: Vista, mes: YearMonth, modifier: Modifier = Modifier) {
    val analisis = recordarAnalisis(app, vista, mes).value
    if (analisis == null) CargandoAnalisis(modifier) else TopComercios(analisis.comercios, modifier)
}

/** Con [alVer], tocar un comercio lo llama (en Movimientos abre sus movimientos del mes). */
@Composable
fun TopComercios(comercios: List<Comercio>, modifier: Modifier = Modifier, alVer: ((Comercio) -> Unit)? = null) {
    val verMovimientos = stringResource(R.string.analisis_ver_movimientos)
    TarjetaAnalisis(stringResource(R.string.analisis_comercios_titulo), modifier) {
        if (comercios.isEmpty()) Secundario(stringResource(R.string.analisis_sin_gastos))
        comercios.forEachIndexed { i, c ->
            Row(
                Modifier.tocable(alVer?.let { { it(c) } }, verMovimientos, MaterialTheme.shapes.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(32.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        (i + 1).toString(), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        c.nombre.ifBlank { stringResource(R.string.analisis_sin_concepto) },
                        style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    val detalle = listOfNotNull(c.categoria?.nombre, stringResource(R.string.analisis_movimientos_veces, c.veces))
                    Secundario(detalle.joinToString(" · "))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(c.total.formatear(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Secundario(FormatoAnalisis.porcentaje(c.peso))
                }
                if (alVer != null) Flecha()
            }
        }
    }
}

// ---- Piezas comunes ----

/**
 * Si hay [alTocar], la fila se puede tocar: toda ella, con su onda recortada con [forma]. [accion] dice a quien no ve
 * qué pasa al tocarla.
 */
internal fun Modifier.tocable(alTocar: (() -> Unit)?, accion: String, forma: Shape): Modifier =
    if (alTocar == null) this else clip(forma).clickable(onClickLabel = accion, onClick = alTocar).padding(vertical = 4.dp)

/** Una cifra del resumen que, con [alVer], se toca para ver de dónde sale: lleva un chevron pequeño junto al título. */
@Composable
private fun CifraTocable(titulo: String, valor: String, color: Color, cifra: CifraDelMes, alVer: ((CifraDelMes) -> Unit)?) {
    Column(
        Modifier.tocable(alVer?.let { { it(cifra) } }, accionDe(cifra), MaterialTheme.shapes.small).heightIn(min = 48.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(titulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (alVer != null) {
                Icon(
                    painterResource(R.drawable.ic_chevron_derecha),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp).size(14.dp),
                )
            }
        }
        Text(valor, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

/** La flecha que dice que la fila lleva a otra pantalla. */
@Composable
internal fun Flecha() {
    Icon(
        painterResource(R.drawable.ic_chevron_derecha),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp).size(18.dp),
    )
}

/** Tarjeta con título de todas las piezas del análisis. */
@Composable
fun TarjetaAnalisis(titulo: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Tarjeta(modifier, separacion = Espacio.s) {
        Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
fun CargandoAnalisis(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.analisis_cargando), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Variación en una pastilla de color: verde si mejora, rojo si empeora. [texto] lleva un `%1$s`. */
@Composable
internal fun ChipVariacion(variacion: Variacion, masEsMejor: Boolean, @StringRes texto: Int) {
    val color = ColoresAnalisis.deTono(FormatoAnalisis.tono(variacion.diferencia, masEsMejor))
    Text(
        stringResource(texto, flecha(variacion) + " " + cifraVariacion(variacion)),
        Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelLarge, color = color,
    )
}

@Composable
internal fun TextoVariacion(variacion: Variacion, masEsMejor: Boolean, @StringRes texto: Int) {
    val color = ColoresAnalisis.deTono(FormatoAnalisis.tono(variacion.diferencia, masEsMejor))
    Text(
        stringResource(texto, flecha(variacion) + " " + cifraVariacion(variacion)),
        style = MaterialTheme.typography.labelMedium, color = color,
    )
}

@Composable
internal fun Barra(fraccion: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
        Box(Modifier.fillMaxWidth(fraccion).height(8.dp).background(color, RoundedCornerShape(4.dp)))
    }
}

@Composable
internal fun Secundario(texto: String, modifier: Modifier = Modifier) {
    Text(texto, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun flecha(v: Variacion): String = when {
    v.diferencia.centimos > 0 -> "▲"
    v.diferencia.centimos < 0 -> "▼"
    else -> "="
}

/** El porcentaje si hay referencia; si no (mes anterior a cero), la diferencia en euros. */
private fun cifraVariacion(v: Variacion): String =
    v.porcentaje?.let(FormatoAnalisis::porcentajeConSigno) ?: FormatoAnalisis.conSigno(v.diferencia)
