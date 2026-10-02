package es.carteraconjunta.app.cartera

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.MarcaEstimado
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.app.ui.graficos.SerieEvolucion
import es.carteraconjunta.app.ui.graficos.TarjetaEvolucion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate

/** Pestaña Inicio: patrimonio de la vista elegida, su evolución, el reparto de la cartera y la ganancia por ETF. */
@Composable
internal fun PanelInicio(app: AppConjunta, modifier: Modifier = Modifier) {
    val datos by app.panel.datos.collectAsStateWithLifecycle(DatosPanel())
    val fondos by app.cartera.fondos.collectAsStateWithLifecycle(emptyList())
    var vista by rememberSaveable { mutableStateOf(Vista.TOTAL) }
    var conEstimaciones by rememberSaveable { mutableStateOf(true) }
    val hoy = remember { AppConjunta.hoyMadridFecha() }

    LaunchedEffect(Unit) { ProgramacionCartera.alAbrir(app) }

    val valoracion = remember(datos, conEstimaciones) { Panel.valorar(datos, hoy, conEstimaciones) }
    val nombres = nombresVista { app.preferencias.nombre(it) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l, vertical = Espacio.m),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        SelectorVista(vista, nombres, { vista = it })

        AnimatedContent(
            targetState = vista,
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
            label = "vista",
        ) { v ->
            val cifras = remember(valoracion, datos.cuentas, v) { Panel.cifras(valoracion, datos.cuentas, v, datos.nombres) }
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
                Resumen(cifras, nombres.getValue(v))
                FilaEstimaciones(conEstimaciones) { conEstimaciones = it }
                Evolucion(datos.fotos, v, nombres.getValue(v), hoy)
                if (!cifras.conCartera) {
                    Tarjeta { EstadoVacio(stringResource(R.string.panel_sin_cartera), stringResource(R.string.diseno_conjunta_sin_cartera), compacto = true) }
                } else if (cifras.etfs.isEmpty() && cifras.sinAsignar == Dinero.CERO) {
                    Tarjeta {
                        EstadoVacio(stringResource(R.string.panel_sin_etf), stringResource(R.string.diseno_sin_etf_texto), compacto = true)
                    }
                } else {
                    RepartoCartera(cifras, fondos)
                    GananciaPorEtf(cifras)
                    DetalleEtf(cifras)
                }
            }
        }
    }
}

/** Tarjeta verde con el patrimonio, lo que hay en cuentas y en cartera, y la ganancia. */
@Composable
private fun Resumen(cifras: CifrasPanel, nombreVista: String) {
    TarjetaDestacada {
        Text(
            stringResource(R.string.diseno_patrimonio_de, nombreVista),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.85f),
        )
        Text(cifras.patrimonio.formatear(), style = MaterialTheme.typography.displaySmall, color = Color.White)
        if (cifras.estimada) MarcaEstimado(sobreDestacado = true)
        Row(Modifier.fillMaxWidth().padding(top = Espacio.s), horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
            MiniCifra(stringResource(R.string.panel_cuentas), cifras.efectivo.formatear(), Modifier.weight(1f))
            if (cifras.conCartera) MiniCifra(stringResource(R.string.panel_cartera), cifras.valor.formatear(), Modifier.weight(1f))
        }
        if (cifras.conCartera) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ChipVariacion(cifras.ganancia, cifras.rentabilidad, sobreDestacado = true)
                Text(
                    stringResource(R.string.diseno_sobre_invertido, cifras.invertido.formatear()),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun MiniCifra(etiqueta: String, valor: String, modifier: Modifier) {
    Column(modifier) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
        Text(valor, style = MaterialTheme.typography.titleMedium, color = Color.White)
    }
}

@Composable
private fun FilaEstimaciones(activas: Boolean, alCambiar: (Boolean) -> Unit) {
    Tarjeta(relleno = Espacio.m) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = Espacio.xs)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.panel_con_estimaciones), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.panel_estimado),
                    style = MaterialTheme.typography.bodySmall,
                    color = Conjunta.colores.estimado,
                )
            }
            Switch(checked = activas, onCheckedChange = alCambiar)
        }
    }
}

private enum class ModoEvolucion { PATRIMONIO, CARTERA }

/** Evolución con las fotos diarias. En el total, patrimonio o cartera (con lo invertido); en cada persona, su cartera. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Evolucion(fotos: List<Foto>, vista: Vista, nombreVista: String, hoy: LocalDate) {
    if (vista == Vista.CONJUNTA) return
    var modo by rememberSaveable { mutableStateOf(ModoEvolucion.PATRIMONIO) }
    val modoReal = if (vista == Vista.TOTAL) modo else ModoEvolucion.CARTERA
    val principal = MaterialTheme.colorScheme.primary
    val invertido = Conjunta.colores.serie(2)
    val textoValor = stringResource(R.string.diseno_valor)
    val textoInvertido = stringResource(R.string.panel_invertido)
    val textoPatrimonio = stringResource(R.string.panel_patrimonio)
    val ordenadas = remember(fotos) { fotos.sortedBy { it.fecha } }
    val (series, puntos) = remember(ordenadas, vista, modoReal, principal, invertido) {
        when {
            modoReal == ModoEvolucion.PATRIMONIO -> listOf(SerieEvolucion(textoPatrimonio, principal)) to
                ordenadas.map { PuntoEvolucion(it.fecha, listOf(it.valorCartera + it.efectivo), it.estimada) }
            vista == Vista.TOTAL -> listOf(
                SerieEvolucion(textoValor, principal),
                SerieEvolucion(textoInvertido, invertido, conArea = false, discontinua = true),
            ) to ordenadas.map { PuntoEvolucion(it.fecha, listOf(it.valorCartera, it.invertido), it.estimada) }
            else -> listOf(SerieEvolucion(textoValor, principal)) to
                ordenadas.map { PuntoEvolucion(it.fecha, listOf(if (vista == Vista.P1) it.valorP1 else it.valorP2), it.estimada) }
        }
    }
    TarjetaEvolucion(
        titulo = stringResource(if (modoReal == ModoEvolucion.PATRIMONIO) R.string.diseno_evolucion_patrimonio else R.string.panel_evolucion),
        subtitulo = nombreVista,
        series = series,
        puntos = puntos,
        hoy = hoy,
        extra = if (vista != Vista.TOTAL) null else {
            {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ModoEvolucion.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = modo == m,
                            onClick = { modo = m },
                            shape = SegmentedButtonDefaults.itemShape(i, ModoEvolucion.entries.size),
                        ) {
                            Text(stringResource(if (m == ModoEvolucion.PATRIMONIO) R.string.panel_patrimonio else R.string.panel_cartera))
                        }
                    }
                }
            }
        },
    )
}
