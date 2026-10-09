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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.MarcaEstimado
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.Formato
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ContenidoPatrimonio(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = alVolver)
    val estado by app.patrimonio.estado.collectAsStateWithLifecycle()
    val vista = vistaElegida(app)
    val nombre = { persona: Persona -> app.preferencias.nombre(persona) }
    val nombres = nombresVista(nombre)
    var modo by rememberSaveable { mutableStateOf(Modo.POR_TIPO) }

    Column(modifier.fillMaxSize()) {
        BotonVolver(stringResource(R.string.inicio), alVolver, Modifier.padding(horizontal = Espacio.l))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l).padding(bottom = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text(
                    stringResource(R.string.patrimonio_titulo),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.patrimonio_subtitulo),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SelectorVista(vista, nombres, app.preferencias::elegirVista)
            val deVista = estado?.get(vista)
            when {
                // Mientras llega el primer cálculo no se pintan ceros.
                deVista == null -> Cargando()
                deVista.partes.isEmpty() -> Tarjeta {
                    EstadoVacio(
                        stringResource(R.string.patrimonio_vacio_titulo),
                        stringResource(R.string.patrimonio_vacio_texto),
                        icono = R.drawable.ic_grafico,
                    )
                }
                else -> {
                    Hoy(deVista, nombres.getValue(vista))
                    // Sin cartera (la vista conjunta) por tipo solo habría efectivo: se mira por cuenta.
                    val conCartera = deVista.partes.any { it.tipo == TipoParte.CARTERA }
                    if (conCartera) {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            Modo.entries.forEachIndexed { i, m ->
                                SegmentedButton(
                                    selected = modo == m,
                                    onClick = { modo = m },
                                    shape = SegmentedButtonDefaults.itemShape(i, Modo.entries.size),
                                ) {
                                    Text(stringResource(if (m == Modo.POR_TIPO) R.string.patrimonio_por_tipo else R.string.patrimonio_por_cuenta))
                                }
                            }
                        }
                    }
                    val real = if (conCartera) modo else Modo.POR_CUENTA
                    val series = series(deVista, real, nombre)
                    Evolucion(deVista, series, nombres.getValue(vista))
                    EnQueEsta(deVista, series, real)
                    Text(
                        stringResource(R.string.patrimonio_como),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Espacio.xs),
                    )
                }
            }
        }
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

/** Lo de hoy en la tarjeta destacada, como en Inicio, y lo que ha cambiado desde el primer día que se sabe. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hoy(patrimonio: PatrimonioDeVista, nombreVista: String) {
    val hoy = patrimonio.hoy
    val blanco = Color.White
    TarjetaDestacada {
        Text(stringResource(R.string.patrimonio_de, nombreVista), style = MaterialTheme.typography.labelLarge, color = blanco.copy(alpha = 0.85f))
        Text(hoy.total.enPantalla(), style = MaterialTheme.typography.displaySmall, color = blanco)
        if (hoy.estimado) MarcaEstimado(sobreDestacado = true)
        // Sin cartera (la vista conjunta) todo es efectivo: las dos cifras serían la misma que la de arriba.
        if (patrimonio.partes.any { it.tipo == TipoParte.CARTERA }) {
            Row(Modifier.fillMaxWidth().padding(top = Espacio.s), horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
                MiniCifra(stringResource(R.string.patrimonio_efectivo), hoy.efectivo.enPantalla(), Modifier.weight(1f))
                MiniCifra(stringResource(R.string.patrimonio_cartera), hoy.cartera.enPantalla(), Modifier.weight(1f))
            }
        }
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
                    color = blanco.copy(alpha = 0.85f),
                )
            }
        } else {
            Text(stringResource(R.string.patrimonio_sin_historia), style = MaterialTheme.typography.bodySmall, color = blanco.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun MiniCifra(etiqueta: String, valor: String, modifier: Modifier) {
    Column(modifier) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
        Text(valor, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        patrimonio.evolucion.map { p -> PuntoEvolucion(p.fecha, listOf(p.total) + partes.map { it.valor(p) }, p.estimado) }
    }
    TarjetaEvolucion(
        titulo = stringResource(R.string.patrimonio_evolucion),
        subtitulo = stringResource(R.string.patrimonio_evolucion_ayuda) + " · " + nombreVista,
        series = deGrafico,
        puntos = puntos,
        hoy = patrimonio.hoy.fecha,
    )
}

/** En qué está hoy el patrimonio, parte a parte: su importe, lo que es del total y lo que ha cambiado. */
@Composable
private fun EnQueEsta(patrimonio: PatrimonioDeVista, series: List<Serie>, modo: Modo) {
    val total = patrimonio.hoy.total
    Tarjeta {
        CabeceraSeccion(
            stringResource(if (modo == Modo.POR_TIPO) R.string.patrimonio_hoy_por_tipo else R.string.patrimonio_hoy_por_cuenta),
            icono = if (modo == Modo.POR_TIPO) R.drawable.ic_cartera else R.drawable.ic_cuentas,
        )
        series.forEachIndexed { i, serie ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            FilaParte(serie, patrimonio, total)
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
        Box(Modifier.padding(top = 6.dp).size(10.dp).clip(CircleShape).background(serie.color).clearAndSetSemantics {})
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(serie.nombre, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detalle = if (serie.sinSaldo) stringResource(R.string.patrimonio_sin_saldo) else serie.detalle
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            if (patrimonio.conHistoria) {
                val cambio = hoy - serie.valor(patrimonio.desde)
                Text(
                    stringResource(R.string.patrimonio_cambio, conSigno(cambio), Formato.fecha(patrimonio.desde.fecha)),
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        cambio.centimos > 0 -> Conjunta.colores.positivo
                        cambio.centimos < 0 -> Conjunta.colores.negativo
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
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
