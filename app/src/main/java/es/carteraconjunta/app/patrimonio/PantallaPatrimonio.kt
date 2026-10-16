package es.carteraconjunta.app.patrimonio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BarraComposicion
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.app.ui.graficos.SerieEvolucion
import es.carteraconjunta.app.ui.graficos.TarjetaEvolucion
import es.carteraconjunta.app.ui.graficos.Variacion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.patrimonio.Parte
import es.carteraconjunta.core.patrimonio.PatrimonioDeVista
import es.carteraconjunta.core.patrimonio.PuntoPatrimonio
import es.carteraconjunta.core.patrimonio.TipoParte
import java.math.BigDecimal
import java.math.RoundingMode

/** Cómo se mira el patrimonio: por tipo (efectivo y cartera) o por cuenta. */
private enum class Modo { POR_TIPO, POR_CUENTA }

/**
 * Una serie del desglose: lo que se pinta en el gráfico y en la lista. [valor] da lo de un día; [sinSaldo], si la cuenta
 * aún no tiene saldo leído y cuenta como cero.
 */
private class Serie(
    val nombre: String,
    val detalle: String?,
    val color: Color,
    val sinSaldo: Boolean,
    val valor: (PuntoPatrimonio) -> Dinero,
)

/**
 * La pantalla de vuestro patrimonio, dentro de Inicio: el selector de vista; lo de hoy, con lo que ha cambiado desde el
 * primer día del año del que se sabe todo; el modo (por tipo o por cuenta); la evolución semana a semana con una línea
 * por parte; y en qué está hoy, parte a parte.
 */
@Composable
internal fun ContenidoPatrimonio(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = alVolver)
    val estado by app.patrimonio.estado.collectAsStateWithLifecycle()
    val vista = vistaElegida(app)
    val nombre = { persona: Persona -> app.preferencias.nombre(persona) }
    val nombres = nombresVista(nombre)
    var modo by rememberSaveable { mutableStateOf(Modo.POR_TIPO) }

    Column(modifier.fillMaxSize()) {
        BotonVolver(stringResource(R.string.inicio), alVolver, Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.s))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacio.margen)
                .padding(top = Espacio.xs, bottom = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreTarjetas),
        ) {
            TituloPantalla(stringResource(R.string.patrimonio_titulo), descripcion = stringResource(R.string.patrimonio_subtitulo))
            SelectorVista(vista, nombres, app.preferencias::elegirVista)
            val deVista = estado?.get(vista)
            when {
                // Mientras llega el primer cálculo no se pintan ceros: el esqueleto de lo que va a salir.
                deVista == null -> EsqueletoPatrimonio()
                deVista.partes.isEmpty() -> Tarjeta {
                    EstadoVacio(
                        stringResource(R.string.patrimonio_vacio_titulo),
                        stringResource(R.string.patrimonio_vacio_texto),
                    )
                }
                else -> {
                    Hoy(deVista, nombres.getValue(vista))
                    // Sin cartera (la vista conjunta) por tipo solo habría efectivo: se mira por cuenta.
                    val conCartera = deVista.partes.any { it.tipo == TipoParte.CARTERA }
                    if (conCartera) {
                        Segmentado(
                            opciones = listOf(stringResource(R.string.patrimonio_por_tipo), stringResource(R.string.patrimonio_por_cuenta)),
                            elegida = modo.ordinal,
                            alElegir = { modo = Modo.entries[it] },
                        )
                    }
                    val real = if (conCartera) modo else Modo.POR_CUENTA
                    val series = series(deVista, real, nombre)
                    Evolucion(deVista, series, nombres.getValue(vista))
                    EnQueEsta(deVista, series, real)
                    Text(
                        stringResource(R.string.patrimonio_como),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** El esqueleto de la pantalla mientras se calcula: el panel, el selector y la tarjeta del gráfico. */
@Composable
private fun EsqueletoPatrimonio() {
    Esqueleto {
        Hueso(Modifier.fillMaxWidth().height(176.dp), MaterialTheme.shapes.extraLarge)
        Hueso(Modifier.fillMaxWidth().height(48.dp), CircleShape)
        Hueso(Modifier.fillMaxWidth().height(320.dp), MaterialTheme.shapes.large)
    }
}

/** Las series del desglose en [modo], cada una con su color de la paleta de gráficos. */
@Composable
private fun series(patrimonio: PatrimonioDeVista, modo: Modo, nombre: (Persona) -> String): List<Serie> {
    val c = Conjunta.colores
    return when (modo) {
        Modo.POR_TIPO -> listOf(
            Serie(stringResource(R.string.patrimonio_efectivo), stringResource(R.string.patrimonio_efectivo_ayuda), c.serie(1), false) { it.efectivo },
            Serie(stringResource(R.string.patrimonio_cartera), stringResource(R.string.patrimonio_cartera_ayuda), c.serie(2), false) { it.cartera },
        )
        Modo.POR_CUENTA -> patrimonio.partes.mapIndexed { i, parte ->
            val color = c.serie(i + 1)
            when (parte.tipo) {
                TipoParte.EFECTIVO -> {
                    val cuenta = parte.cuenta!!
                    val titular = when (cuenta.titular) {
                        Titular.P1 -> nombre(Persona.P1)
                        Titular.P2 -> nombre(Persona.P2)
                        Titular.CONJUNTA -> stringResource(R.string.diseno_vista_conjunta)
                    }
                    Serie(
                        cuenta.alias?.takeIf { it.isNotBlank() } ?: cuenta.nombre,
                        stringResource(R.string.patrimonio_cuenta_detalle, cuenta.banco, titular),
                        color,
                        sinSaldo = cuenta.saldo == null,
                    ) { it.de(parte) }
                }
                TipoParte.CARTERA -> Serie(
                    stringResource(R.string.patrimonio_cartera_de, nombre(parte.persona!!)),
                    stringResource(R.string.patrimonio_cartera_detalle),
                    color,
                    false,
                ) { it.de(parte) }
            }
        }
    }
}

/**
 * Lo de hoy en el panel de tinta: el patrimonio, grande; lo que ha cambiado desde el primer día que se sabe; y, si hay
 * cartera, sus dos partes con una barra que dice de un vistazo cuánto es cada una.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hoy(patrimonio: PatrimonioDeVista, nombreVista: String) {
    val hoy = patrimonio.hoy
    val blanco = Color.White
    TarjetaDestacada {
        Text(stringResource(R.string.patrimonio_de, nombreVista), style = MaterialTheme.typography.labelLarge, color = blanco.copy(alpha = 0.8f))
        TextoImporte(hoy.total.enPantalla(), estilo = MaterialTheme.typography.displaySmall, color = blanco)
        if (patrimonio.conHistoria) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                val v = Variacion.de(patrimonio.desde.total, hoy.total)
                ChipVariacion(v.importe, v.porcentaje, sobreDestacado = true)
                Text(
                    stringResource(R.string.patrimonio_desde, Formato.fecha(patrimonio.desde.fecha)),
                    style = MaterialTheme.typography.bodySmall,
                    color = blanco.copy(alpha = 0.8f),
                )
            }
        } else {
            Text(stringResource(R.string.patrimonio_sin_historia), style = MaterialTheme.typography.bodySmall, color = blanco.copy(alpha = 0.8f))
        }
        // Sin cartera (la vista conjunta) todo es efectivo: las dos cifras serían la misma que la de arriba.
        if (patrimonio.partes.any { it.tipo == TipoParte.CARTERA }) {
            Column(Modifier.padding(top = Espacio.m), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                val total = hoy.total.centimos.coerceAtLeast(1)
                // Decorativa: lo que dice va escrito debajo. Blanco entero la cartera y translúcido el efectivo.
                BarraComposicion(
                    listOf(
                        hoy.efectivo.centimos.coerceAtLeast(0).toFloat() / total to blanco.copy(alpha = 0.45f),
                        hoy.cartera.centimos.coerceAtLeast(0).toFloat() / total to blanco,
                    ),
                    alto = 6.dp,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
                    MiniCifra(stringResource(R.string.patrimonio_efectivo), hoy.efectivo.enPantalla(), blanco.copy(alpha = 0.45f), Modifier.weight(1f))
                    MiniCifra(stringResource(R.string.patrimonio_cartera), hoy.cartera.enPantalla(), blanco, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MiniCifra(etiqueta: String, valor: String, punto: Color, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(punto))
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
        }
        Text(valor, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** El gráfico de la evolución: el patrimonio entero, con área, y una línea por cada parte del desglose. */
@Composable
private fun Evolucion(patrimonio: PatrimonioDeVista, series: List<Serie>, nombreVista: String) {
    if (!patrimonio.conHistoria) return
    val principal = MaterialTheme.colorScheme.primary
    val total = stringResource(R.string.patrimonio_total)
    // Con una sola parte (una vista con una sola cuenta) su línea sería la del patrimonio, pintada encima: no se repite.
    val partes = if (series.size > 1) series else emptyList()
    val deGrafico = remember(partes, principal, total) {
        listOf(SerieEvolucion(total, principal)) + partes.map { SerieEvolucion(it.nombre, it.color, conArea = false) }
    }
    val puntos = remember(patrimonio, partes) {
        patrimonio.evolucion.map { p -> PuntoEvolucion(p.fecha, listOf(p.total) + partes.map { it.valor(p) }) }
    }
    TarjetaEvolucion(
        titulo = stringResource(R.string.patrimonio_evolucion),
        subtitulo = stringResource(R.string.patrimonio_evolucion_ayuda) + " · " + nombreVista,
        series = deGrafico,
        puntos = puntos,
        hoy = patrimonio.hoy.fecha,
        clavePeriodo = Graficas.PATRIMONIO,
    )
}

/**
 * En qué está hoy el patrimonio, parte a parte: una barra con todas las partes, del color de su línea en el gráfico, y
 * debajo cada una con su importe, lo que es del total y lo que ha cambiado.
 */
@Composable
private fun EnQueEsta(patrimonio: PatrimonioDeVista, series: List<Serie>, modo: Modo) {
    val total = patrimonio.hoy.total
    Tarjeta(separacion = Espacio.l) {
        CabeceraSeccion(
            stringResource(if (modo == Modo.POR_TIPO) R.string.patrimonio_hoy_por_tipo else R.string.patrimonio_hoy_por_cuenta),
            icono = if (modo == Modo.POR_TIPO) R.drawable.ic_cartera else R.drawable.ic_cuentas,
        )
        if (series.size > 1 && total.centimos > 0) {
            BarraComposicion(
                series.map { it.valor(patrimonio.hoy).centimos.coerceAtLeast(0).toFloat() / total.centimos to it.color },
                alto = 10.dp,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            series.forEachIndexed { i, serie ->
                if (i > 0) Separador()
                FilaParte(serie, patrimonio, total)
            }
        }
    }
}

@Composable
private fun FilaParte(serie: Serie, patrimonio: PatrimonioDeVista, total: Dinero) {
    val hoy = serie.valor(patrimonio.hoy)
    val parte = Formato.porcentaje(parteDe(hoy, total))
    val descripcion = stringResource(R.string.patrimonio_fila, serie.nombre, hoy.enPantalla(), parte)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(serie.color).clearAndSetSemantics {})
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(serie.nombre, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detalle = if (serie.sinSaldo) stringResource(R.string.patrimonio_sin_saldo) else serie.detalle
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            if (patrimonio.conHistoria) {
                val cambio = hoy - serie.valor(patrimonio.desde)
                // Solo la cifra lleva el color (y su signo); el «desde el …» va en la tinta secundaria, como todo detalle.
                val importe = conSigno(cambio)
                val frase = stringResource(R.string.patrimonio_cambio, importe, Formato.fecha(patrimonio.desde.fecha))
                val color = when {
                    cambio.centimos > 0 -> Conjunta.colores.positivo
                    cambio.centimos < 0 -> Conjunta.colores.negativo
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val inicio = frase.indexOf(importe).coerceAtLeast(0)
                Text(
                    buildAnnotatedString {
                        append(frase)
                        addStyle(SpanStyle(color = color, fontWeight = FontWeight.Medium), inicio, inicio + importe.length)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.clearAndSetSemantics { contentDescription = descripcion }) {
            Text(hoy.enPantalla(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(parte, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Con el signo delante si es positivo: `+406,83 €`, `-12,00 €`, `0,00 €`. */
private fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()

/** El tanto por ciento que es [parte] de [total], con un decimal; cero si no hay total. No es dinero: es una proporción. */
private fun parteDe(parte: Dinero, total: Dinero): BigDecimal =
    if (total.centimos <= 0) {
        BigDecimal.ZERO
    } else {
        BigDecimal(parte.centimos).multiply(BigDecimal(100)).divide(BigDecimal(total.centimos), 1, RoundingMode.HALF_UP)
    }
