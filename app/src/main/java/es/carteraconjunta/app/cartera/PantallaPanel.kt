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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.PantallaCuentasInterior
import es.carteraconjunta.app.bancos.TarjetaCuentasInicio
import es.carteraconjunta.app.movimientos.TarjetaEsteMes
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
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.inicio.DisposicionInicio
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.inversiones.RentabilidadCartera
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate

/**
 * Pestaña Inicio: de la vista elegida, el patrimonio, el mes en curso, la evolución, el reparto de la cartera y la
 * ganancia por ETF. Cada persona elige en su móvil qué tarjetas salen y en qué orden ([DisposicionInicio]).
 * [alAbrirMovimientos] lleva a la pestaña Movimientos desde la tarjeta del mes.
 */
@Composable
internal fun PanelInicio(app: AppConjunta, modifier: Modifier = Modifier, alAbrirMovimientos: (() -> Unit)? = null) {
    val datos by app.panel.datos.collectAsStateWithLifecycle(DatosPanel())
    val fondos by app.cartera.fondos.collectAsStateWithLifecycle(emptyList())
    var vista by rememberSaveable { mutableStateOf(Vista.TOTAL) }
    var conEstimaciones by rememberSaveable { mutableStateOf(true) }
    var disposicion by remember { mutableStateOf(DisposicionInicio.deTexto(app.preferencias.disposicionInicio)) }
    var personalizando by rememberSaveable { mutableStateOf(false) }
    var enCuentas by rememberSaveable { mutableStateOf(false) }
    val desplazamiento = rememberScrollState()
    val hoy = remember { AppConjunta.hoyMadridFecha() }

    LaunchedEffect(Unit) { ProgramacionCartera.alAbrir(app) }

    // La pantalla de cuentas (conectar, renovar, alias) es interior de Inicio: al volver, Inicio sigue donde estaba.
    if (enCuentas) {
        PantallaCuentasInterior(app, stringResource(R.string.inicio), alVolver = { enCuentas = false }, modifier = modifier)
        return
    }

    val valoracion = remember(datos, conEstimaciones) { Panel.valorar(datos, hoy, conEstimaciones) }
    val nombres = nombresVista { app.preferencias.nombre(it) }

    Column(
        modifier.fillMaxSize().verticalScroll(desplazamiento).padding(horizontal = Espacio.l, vertical = Espacio.m),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        SelectorVista(vista, nombres, { vista = it })

        AnimatedContent(
            targetState = vista,
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
            label = "vista",
        ) { v ->
            val cifras = remember(valoracion, datos.cuentas, v) { Panel.cifras(valoracion, datos.cuentas, v, datos.nombres) }
            val tir = remember(datos, valoracion, v, hoy, conEstimaciones) {
                Panel.rentabilidadAnual(datos, valoracion, v, hoy, conEstimaciones)
            }
            val visibles = disposicion.visibles
            // Las tres tarjetas de la cartera comparten un aviso cuando no hay nada que pintar (la vista conjunta no
            // tiene cartera, o aún no hay ETF): sale una sola vez, en el sitio de la primera de ellas que se vea.
            val sinDatosDeCartera = !cifras.conCartera || (cifras.etfs.isEmpty() && cifras.sinAsignar == Dinero.CERO)
            val primeraDeCartera = visibles.firstOrNull { it in TARJETAS_DE_CARTERA }
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
                visibles.forEach { tarjeta ->
                    when (tarjeta) {
                        TarjetaInicio.PATRIMONIO -> {
                            Resumen(cifras, nombres.getValue(v), tir)
                            FilaEstimaciones(conEstimaciones) { conEstimaciones = it }
                        }
                        TarjetaInicio.ESTE_MES -> TarjetaEsteMes(app, v, alAbrir = alAbrirMovimientos)
                        TarjetaInicio.CUENTAS -> TarjetaCuentasInicio(app, v, alGestionar = { enCuentas = true })
                        TarjetaInicio.EVOLUCION -> Evolucion(datos.fotos, v, nombres.getValue(v), hoy)
                        TarjetaInicio.REPARTO, TarjetaInicio.GANANCIA, TarjetaInicio.DETALLE -> {
                            if (sinDatosDeCartera) {
                                if (tarjeta == primeraDeCartera) SinCartera(cifras.conCartera)
                            } else if (tarjeta == TarjetaInicio.REPARTO) {
                                RepartoCartera(cifras, fondos)
                            } else if (tarjeta == TarjetaInicio.GANANCIA) {
                                GananciaPorEtf(cifras)
                            } else {
                                DetalleEtf(cifras)
                            }
                        }
                    }
                }
            }
        }

        TextButton(onClick = { personalizando = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Icon(painterResource(R.drawable.ic_editar), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.inicio_personalizar), Modifier.padding(start = Espacio.s))
        }
    }

    if (personalizando) {
        DialogoPersonalizarInicio(
            disposicion = disposicion,
            alCambiar = {
                disposicion = it
                app.preferencias.disposicionInicio = it.aTexto()
            },
            alCerrar = { personalizando = false },
        )
    }
}

private val TARJETAS_DE_CARTERA = setOf(TarjetaInicio.REPARTO, TarjetaInicio.GANANCIA, TarjetaInicio.DETALLE)

/** Aviso en lugar de las tarjetas de la cartera: la vista conjunta no tiene cartera, o aún no hay ningún ETF. */
@Composable
private fun SinCartera(conCartera: Boolean) {
    Tarjeta {
        if (conCartera) {
            EstadoVacio(stringResource(R.string.panel_sin_etf), stringResource(R.string.diseno_sin_etf_texto), compacto = true)
        } else {
            EstadoVacio(stringResource(R.string.panel_sin_cartera), stringResource(R.string.diseno_conjunta_sin_cartera), compacto = true)
        }
    }
}

/** Nombre de cada tarjeta de Inicio, para elegirlas. */
@Composable
private fun nombreTarjeta(tarjeta: TarjetaInicio): String = stringResource(
    when (tarjeta) {
        TarjetaInicio.PATRIMONIO -> R.string.inicio_tarjeta_patrimonio
        TarjetaInicio.ESTE_MES -> R.string.inicio_tarjeta_este_mes
        TarjetaInicio.CUENTAS -> R.string.inicio_tarjeta_cuentas
        TarjetaInicio.EVOLUCION -> R.string.inicio_tarjeta_evolucion
        TarjetaInicio.REPARTO -> R.string.inicio_tarjeta_reparto
        TarjetaInicio.GANANCIA -> R.string.inicio_tarjeta_ganancia
        TarjetaInicio.DETALLE -> R.string.inicio_tarjeta_detalle
    },
)

/**
 * Elegir qué tarjetas salen en Inicio y en qué orden: un interruptor para mostrar u ocultar cada una y dos flechas
 * para subirla o bajarla. Cada cambio se aplica y se guarda al momento.
 */
@Composable
private fun DialogoPersonalizarInicio(
    disposicion: DisposicionInicio,
    alCambiar: (DisposicionInicio) -> Unit,
    alCerrar: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.inicio_personalizar)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.inicio_personalizar_ayuda),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Espacio.s),
                )
                disposicion.orden.forEach { tarjeta ->
                    val nombre = nombreTarjeta(tarjeta)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = disposicion.estaVisible(tarjeta),
                            onCheckedChange = { alCambiar(disposicion.mostrar(tarjeta, it)) },
                            modifier = Modifier.semantics { contentDescription = nombre },
                        )
                        Text(
                            nombre,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f).padding(horizontal = Espacio.m),
                        )
                        IconButton(onClick = { alCambiar(disposicion.subir(tarjeta)) }, enabled = disposicion.puedeSubir(tarjeta)) {
                            Icon(
                                painterResource(R.drawable.ic_chevron_izquierda),
                                contentDescription = stringResource(R.string.inicio_subir, nombre),
                                modifier = Modifier.rotate(90f),
                            )
                        }
                        IconButton(onClick = { alCambiar(disposicion.bajar(tarjeta)) }, enabled = disposicion.puedeBajar(tarjeta)) {
                            Icon(
                                painterResource(R.drawable.ic_chevron_derecha),
                                contentDescription = stringResource(R.string.inicio_bajar, nombre),
                                modifier = Modifier.rotate(90f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.inicio_personalizar_hecho)) } },
        dismissButton = {
            TextButton(onClick = { alCambiar(DisposicionInicio.POR_DEFECTO) }) {
                Text(stringResource(R.string.inicio_personalizar_restablecer))
            }
        },
    )
}

/**
 * Tarjeta verde con el patrimonio, lo que hay en cuentas y en cartera, la ganancia sobre lo aportado y, si hay base,
 * la rentabilidad que cuenta cuándo entró cada euro: al año con un año de datos o más, y acumulada si hay menos.
 */
@Composable
private fun Resumen(cifras: CifrasPanel, nombreVista: String, tir: RentabilidadCartera?) {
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
            if (tir != null) {
                val anual = tir.anual
                Text(
                    if (anual != null) {
                        stringResource(R.string.inicio_tir_anual, Panel.porcentaje(anual))
                    } else {
                        stringResource(R.string.inicio_tir_periodo, Fechas.corta(tir.desde), Panel.porcentaje(tir.periodo))
                    },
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
