package es.carteraconjunta.app.analisis

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.style.TextAlign
import es.carteraconjunta.app.movimientos.NombreVisible
import androidx.annotation.StringRes
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.BarraProgreso
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorCategoria
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
 * salen: en Movimientos abren sus movimientos del mes. Con [antesDeCobrar], el ahorro negativo va en tinta: aún falta la
 * nómina, como dice «Este mes» de Inicio.
 */
@Composable
fun ResumenMensual(
    analisis: AnalisisMes,
    modifier: Modifier = Modifier,
    alVerCifra: ((CifraDelMes) -> Unit)? = null,
    antesDeCobrar: Boolean = false,
) {
    val r = analisis.resumen
    val t = r.totales
    TarjetaAnalisis(FormatoAnalisis.mes(r.mes), modifier, icono = R.drawable.ic_calendario) {
        Row(
            Modifier.tocable(alVerCifra?.let { { it(CifraDelMes.GASTOS) } }, accionDe(CifraDelMes.GASTOS), MaterialTheme.shapes.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text(
                    stringResource(R.string.analisis_resumen_gastos),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextoImporte(t.gastos.formatear(), estilo = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            if (alVerCifra != null) Flecha()
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            ChipVariacion(r.gastosVsAnterior, masEsMejor = false, R.string.analisis_vs_mes_anterior)
            r.gastosVsMedia?.let { ChipVariacion(it, masEsMejor = false, R.string.analisis_vs_media) }
        }
        Separador(Modifier.padding(vertical = Espacio.xs))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            CifraTocable(
                stringResource(R.string.analisis_ingresos), FormatoAnalisis.eurosRedondos(t.ingresos), ColoresAnalisis.mejor(),
                CifraDelMes.INGRESOS, alVerCifra,
            )
            CifraTocable(
                stringResource(R.string.analisis_ahorro), FormatoAnalisis.eurosRedondos(t.ahorro),
                if (antesDeCobrar) MaterialTheme.colorScheme.onSurface else ColoresAnalisis.deTono(FormatoAnalisis.tono(t.ahorro, masEsMejor = true)),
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
            // Si mandan los recibos que faltan (la hipoteca del 28 a día 25), se dice, plegado tras su (i).
            proyeccion.porRecibos?.let { recibos ->
                AyudaPlegada(
                    stringResource(R.string.analisis_prevision_recibos_ayuda),
                    etiqueta = stringResource(R.string.analisis_prevision_recibos, recibos.formatear()),
                )
            }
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
    TarjetaAnalisis(stringResource(R.string.analisis_categorias_titulo), modifier, icono = R.drawable.ic_grafico) {
        if (conGasto.isEmpty()) Secundario(stringResource(R.string.analisis_sin_gastos))
        val maximo = conGasto.maxOfOrNull { it.gasto }
        conGasto.forEach { c ->
            Row(
                Modifier.fillMaxWidth().tocable(alVer?.let { { it(c.categoria) } }, verMovimientos, MaterialTheme.shapes.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                IconoCategoria(c.categoria, tamano = 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.categoria.nombre, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextoImporte(c.gasto.formatear(), Modifier.padding(start = Espacio.s), estilo = MaterialTheme.typography.titleSmall, proporcion = 1f)
                    }
                    BarraProgreso(FormatoAnalisis.fraccion(c.gasto, maximo ?: c.gasto), colorCategoria(c.categoria), alto = 6.dp)
                    // El peso entero en una línea a la izquierda; la variación, a la derecha, se parte ella si no cabe.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        Text(
                            stringResource(R.string.analisis_peso, FormatoAnalisis.porcentaje(c.peso)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                            val (variacion, texto) = c.vsMedia?.let { it to R.string.analisis_vs_media_corto }
                                ?: (c.vsMesAnterior to R.string.analisis_vs_anterior_corto)
                            TextoVariacion(variacion, masEsMejor = false, texto)
                        }
                    }
                }
                if (alVer != null) Flecha()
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
    TarjetaAnalisis(stringResource(R.string.analisis_comercios_titulo), modifier, icono = R.drawable.ic_cat_compras) {
        if (comercios.isEmpty()) Secundario(stringResource(R.string.analisis_sin_gastos))
        comercios.forEach { c ->
            Row(
                Modifier.fillMaxWidth().tocable(alVer?.let { { it(c) } }, verMovimientos, MaterialTheme.shapes.small).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                IconoCategoria(c.categoria, tamano = 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        c.nombre.ifBlank { stringResource(R.string.analisis_sin_concepto) }.let(NombreVisible::de),
                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    val detalle = listOfNotNull(c.categoria?.nombre, pluralStringResource(R.plurals.movimientos_cantidad, c.veces, c.veces))
                    Secundario(detalle.joinToString(" · "))
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextoImporte(c.total.formatear(), estilo = MaterialTheme.typography.titleSmall, proporcion = 1f)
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
    if (alTocar == null) this else clip(forma).clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar).padding(vertical = 4.dp)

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
        TextoImporte(valor, estilo = MaterialTheme.typography.titleMedium, color = color, proporcion = 1f)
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

/** Tarjeta con título (y su icono, si lo tiene) de todas las piezas del análisis. */
@Composable
fun TarjetaAnalisis(
    titulo: String,
    modifier: Modifier = Modifier,
    @DrawableRes icono: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Tarjeta(modifier, separacion = Espacio.m) {
        CabeceraSeccion(titulo, icono = icono)
        content()
    }
}

/**
 * Lo que se ve mientras se calcula el análisis: el esqueleto de una tarjeta (un título, una cifra y unas filas), nunca
 * ceros ni un «no hay».
 */
@Composable
fun CargandoAnalisis(modifier: Modifier = Modifier) {
    Tarjeta(modifier) {
        Esqueleto(separacion = Espacio.m) {
            Hueso(Modifier.fillMaxWidth(0.4f).height(16.dp))
            Hueso(Modifier.fillMaxWidth(0.6f).height(32.dp))
            repeat(3) { HuesoDeFila() }
        }
    }
}

/**
 * Variación en una pastilla de su color suave, con flecha y signo (no solo color): verde si mejora, rojo si empeora.
 * [texto] lleva un `%1$s`.
 */
@Composable
internal fun ChipVariacion(variacion: Variacion, masEsMejor: Boolean, @StringRes texto: Int) {
    val tono = FormatoAnalisis.tono(variacion.diferencia, masEsMejor)
    val color = ColoresAnalisis.deTono(tono)
    Row(
        Modifier.clip(CircleShape).background(ColoresAnalisis.suaveDeTono(tono)).padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconoFlecha(variacion, color)
        Text(stringResource(texto, cifraVariacion(variacion)), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** La flecha de una variación: arriba si sube, abajo si baja; sin flecha si no cambia. */
@Composable
private fun IconoFlecha(variacion: Variacion, color: Color, tamano: androidx.compose.ui.unit.Dp = 14.dp) {
    val signo = java.lang.Long.signum(variacion.diferencia.centimos)
    if (signo == 0) return
    Icon(
        painterResource(if (signo > 0) R.drawable.ic_flecha_subida else R.drawable.ic_flecha_bajada),
        contentDescription = null,
        tint = color,
        modifier = Modifier.size(tamano),
    )
}

@Composable
internal fun TextoVariacion(variacion: Variacion, masEsMejor: Boolean, @StringRes texto: Int) {
    val color = ColoresAnalisis.deTono(FormatoAnalisis.tono(variacion.diferencia, masEsMejor))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        IconoFlecha(variacion, color, 12.dp)
        Text(stringResource(texto, cifraVariacion(variacion)), style = MaterialTheme.typography.labelMedium, color = color, textAlign = TextAlign.End)
    }
}

/** Una barra de una lista del análisis: la [BarraProgreso] de la app, más fina. */
@Composable
internal fun Barra(fraccion: Float, color: Color) = BarraProgreso(fraccion, color, alto = 6.dp)

@Composable
internal fun Secundario(texto: String, modifier: Modifier = Modifier) {
    Text(texto, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** El porcentaje si hay referencia; si no (mes anterior a cero), la diferencia en euros. */
private fun cifraVariacion(v: Variacion): String =
    v.porcentaje?.let(FormatoAnalisis::porcentajeConSigno) ?: FormatoAnalisis.conSigno(v.diferencia)
