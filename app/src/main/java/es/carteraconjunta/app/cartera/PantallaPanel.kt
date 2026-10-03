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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.destacados.TarjetaDestacados
import es.carteraconjunta.app.destacados.TarjetaProximosCargos
import es.carteraconjunta.app.objetivos.PantallaObjetivos
import es.carteraconjunta.app.objetivos.TarjetaObjetivos
import es.carteraconjunta.app.pareja.PantallaConjunta
import es.carteraconjunta.app.pareja.TarjetaConjunta
import es.carteraconjunta.app.bancos.PantallaCuentasInterior
import es.carteraconjunta.app.bancos.TarjetaCuentasInicio
import es.carteraconjunta.app.bancos.recordarCuentasDeInicio
import es.carteraconjunta.app.movimientos.TarjetaEsteMes
import es.carteraconjunta.app.movimientos.recordarTotalesDelMes
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.MarcaEstimado
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.SerieEvolucion
import es.carteraconjunta.app.ui.graficos.TarjetaEvolucion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.inicio.DisposicionInicio
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.inversiones.RentabilidadCartera
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicReference

/**
 * Pestaña Inicio: de la vista elegida, el patrimonio, el mes en curso, la evolución, el reparto de la cartera y la
 * ganancia por ETF. Cada persona elige en su móvil qué tarjetas salen y en qué orden ([DisposicionInicio]).
 * [alAbrirMovimientos] lleva a la pestaña Movimientos desde la tarjeta del mes.
 */
@Composable
internal fun PanelInicio(
    app: AppConjunta,
    modifier: Modifier = Modifier,
    alAbrirMovimientos: (() -> Unit)? = null,
    alAbrirCartera: (() -> Unit)? = null,
) {
    val fondos by app.cartera.fondos.collectAsStateWithLifecycle(emptyList())
    // La vista es la de toda la app: la que se elija aquí es la de Movimientos y el buscador, y se recuerda.
    val vista = vistaElegida(app)
    var conEstimaciones by rememberSaveable { mutableStateOf(true) }
    var disposicion by remember { mutableStateOf(DisposicionInicio.deTexto(app.preferencias.disposicionInicio)) }
    var personalizando by rememberSaveable { mutableStateOf(false) }
    // La pantalla interior de Inicio que está abierta (cuentas, conjunta, objetivos), o ninguna.
    var interior by rememberSaveable { mutableStateOf<InteriorInicio?>(null) }
    // Si se llega a las cuentas tocando una en concreto, su identificador: la pantalla se abre en su detalle.
    var cuentaInterior by rememberSaveable { mutableStateOf<String?>(null) }
    val desplazamiento = rememberScrollState()
    val hoy = remember { AppConjunta.hoyMadridFecha() }
    val mes = remember(hoy) { YearMonth.from(hoy) }
    val calculo = LocalCalculo.current
    // La valoración, las cifras de cada vista, la rentabilidad y la evolución se calculan fuera del hilo de la pantalla.
    // null mientras llega lo primero. Al cambiar las estimaciones se deja de esperar el cálculo anterior.
    val flujoEstado = remember(app, hoy, conEstimaciones, calculo) {
        // Al volver a la app se vuelve a leer todo: la rentabilidad que ya se veía sigue hasta que llega la nueva.
        val ultimaRentabilidad = AtomicReference(emptyMap<Vista, RentabilidadCartera?>())
        estadosDeInicio(app.panel.datos, hoy, conEstimaciones, { ultimaRentabilidad.get() }) { app.preferencias.vista.value }
            .onEach { ultimaRentabilidad.set(it.rentabilidad) }
            .flowOn(calculo)
    }
    val estado by flujoEstado.collectAsStateWithLifecycle(null)
    // Las cifras del mes y las cuentas se leen una sola vez para las cuatro vistas: al cambiar de vista ya están ahí.
    val totalesDelMes by recordarTotalesDelMes(app, mes)
    val cuentas by recordarCuentasDeInicio(app)
    // Lo que espera una decisión en Cartera: planes detectados sin ETF y compras sin asignar. Se avisa aquí, que es
    // donde se entra a la app.
    val planes by app.cartera.planes.collectAsStateWithLifecycle(emptyList())
    val planesSinEtf = planes.count { it.origen == OrigenPlan.DETECTADO && it.isin == null }
    val comprasSinEtfFlujo = remember(app, calculo) { app.panel.compras.map { compras -> compras.count { it.isin == null } }.flowOn(calculo) }
    val comprasSinEtf by comprasSinEtfFlujo.collectAsStateWithLifecycle(0)

    LaunchedEffect(Unit) { ProgramacionCartera.alAbrir(app) }

    // Las pantallas interiores de Inicio se pintan en su lugar: al volver, Inicio sigue donde estaba.
    when (interior) {
        InteriorInicio.CUENTAS -> {
            PantallaCuentasInterior(
                app,
                stringResource(R.string.inicio),
                alVolver = { interior = null },
                modifier = modifier,
                cuentaInicial = cuentaInterior,
            )
            return
        }
        InteriorInicio.CONJUNTA -> {
            PantallaConjunta(app, alVolver = { interior = null }, modifier = modifier)
            return
        }
        InteriorInicio.OBJETIVOS -> {
            PantallaObjetivos(app, alVolver = { interior = null }, modifier = modifier)
            return
        }
        null -> Unit
    }

    val nombres = nombresVista { app.preferencias.nombre(it) }
    val alElegirVista = { nueva: Vista -> app.preferencias.elegirVista(nueva) }
    // Inicio sale entero de una vez, cuando ya están las cifras, las del mes y las cuentas: así no se mueve nada debajo
    // del dedo mientras van llegando.
    val listo = estado.takeIf { totalesDelMes != null && cuentas != null }

    if (listo == null) {
        // Aún no hay nada calculado: se dice que está cargando en vez de pintar ceros y «aún no hay ETF», que no es
        // verdad. Sin la columna que se desplaza, para que su posición guardada siga valiendo cuando llegue el contenido,
        // y sin botones: al llegar se cambia todo lo pintado, y un toque dado justo entonces se perdería.
        Column(modifier.fillMaxSize().padding(horizontal = Espacio.l, vertical = Espacio.m)) { Cargando() }
    } else {
        Column(
            modifier.fillMaxSize().verticalScroll(desplazamiento).padding(horizontal = Espacio.l, vertical = Espacio.m),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            SelectorVista(vista, nombres, alElegirVista)

            if (alAbrirCartera != null && (planesSinEtf > 0 || comprasSinEtf > 0)) {
                PendienteEnCartera(planesSinEtf, comprasSinEtf, alAbrirCartera)
            }

            AnimatedContent(
                targetState = vista,
                transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                label = "vista",
            ) { v ->
                // Todo lo de la vista ya está calculado: aquí solo se elige, y el fundido no enseña nada a medias.
                val cifras = listo.cifras.getValue(v)
                val visibles = disposicion.visibles
                // Las tres tarjetas de la cartera comparten un aviso cuando no hay nada que pintar (la vista conjunta no
                // tiene cartera, o aún no hay ETF): sale una sola vez, en el sitio de la primera de ellas que se vea.
                val sinDatosDeCartera = !cifras.conCartera || (cifras.etfs.isEmpty() && cifras.sinAsignar == Dinero.CERO)
                val primeraDeCartera = visibles.firstOrNull { it in TARJETAS_DE_CARTERA }
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
                    visibles.forEach { tarjeta ->
                        when (tarjeta) {
                            TarjetaInicio.PATRIMONIO -> {
                                Resumen(cifras, nombres.getValue(v), listo.rentabilidad[v], calculandoTir = v !in listo.rentabilidad)
                                FilaEstimaciones(conEstimaciones) { conEstimaciones = it }
                            }
                            TarjetaInicio.ESTE_MES -> TarjetaEsteMes(app, v, mes, totalesDelMes?.get(v), alAbrir = alAbrirMovimientos)
                            TarjetaInicio.CUENTAS -> TarjetaCuentasInicio(
                                cuentas,
                                v,
                                alAbrirCuenta = {
                                    cuentaInterior = it
                                    interior = InteriorInicio.CUENTAS
                                },
                                alGestionar = {
                                    cuentaInterior = null
                                    interior = InteriorInicio.CUENTAS
                                },
                            )
                            TarjetaInicio.DESTACADOS -> TarjetaDestacados(app, v, alAbrirMovimientos = alAbrirMovimientos)
                            TarjetaInicio.PROXIMOS -> TarjetaProximosCargos(app, v)
                            TarjetaInicio.CONJUNTA -> TarjetaConjunta(app, v, alAbrir = { interior = InteriorInicio.CONJUNTA })
                            TarjetaInicio.OBJETIVOS -> TarjetaObjetivos(app, v, alAbrir = { interior = InteriorInicio.OBJETIVOS })
                            TarjetaInicio.EVOLUCION -> Evolucion(listo, v, nombres.getValue(v), hoy)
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

/** Las pantallas que se abren dentro de la pestaña Inicio, en lugar de ella. */
internal enum class InteriorInicio { CUENTAS, CONJUNTA, OBJETIVOS }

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
        TarjetaInicio.DESTACADOS -> R.string.inicio_tarjeta_destacados
        TarjetaInicio.PROXIMOS -> R.string.inicio_tarjeta_proximos
        TarjetaInicio.CONJUNTA -> R.string.inicio_tarjeta_conjunta
        TarjetaInicio.OBJETIVOS -> R.string.inicio_tarjeta_objetivos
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
 * Con [calculandoTir] la rentabilidad aún no ha llegado: se guarda su sitio para que la tarjeta no salte al llegar.
 */
@Composable
private fun Resumen(cifras: CifrasPanel, nombreVista: String, tir: RentabilidadCartera?, calculandoTir: Boolean) {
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
            } else if (calculandoTir && cifras.valor.centimos > 0) {
                // Sin valor en la cartera no hay rentabilidad que esperar: ahí no se guarda el sitio.
                Text(
                    stringResource(R.string.inicio_tir_anual, "…"),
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

/**
 * Evolución con las fotos diarias. En el total, patrimonio o cartera (con lo invertido); en cada persona, su cartera.
 * Los puntos llegan ya ordenados y montados en [estado]: aquí solo se eligen y se les pone nombre y color.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Evolucion(estado: EstadoInicio, vista: Vista, nombreVista: String, hoy: LocalDate) {
    if (vista == Vista.CONJUNTA) return
    var modo by rememberSaveable { mutableStateOf(ModoEvolucion.PATRIMONIO) }
    val modoReal = if (vista == Vista.TOTAL) modo else ModoEvolucion.CARTERA
    val principal = MaterialTheme.colorScheme.primary
    val invertido = Conjunta.colores.serie(2)
    val textoValor = stringResource(R.string.diseno_valor)
    val textoInvertido = stringResource(R.string.panel_invertido)
    val textoPatrimonio = stringResource(R.string.panel_patrimonio)
    val series = remember(vista, modoReal, principal, invertido, textoValor, textoInvertido, textoPatrimonio) {
        when {
            modoReal == ModoEvolucion.PATRIMONIO -> listOf(SerieEvolucion(textoPatrimonio, principal))
            vista == Vista.TOTAL -> listOf(
                SerieEvolucion(textoValor, principal),
                SerieEvolucion(textoInvertido, invertido, conArea = false, discontinua = true),
            )
            else -> listOf(SerieEvolucion(textoValor, principal))
        }
    }
    val puntos = if (modoReal == ModoEvolucion.PATRIMONIO) estado.evolucionPatrimonio else estado.evolucionCartera.getValue(vista)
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

/** Aviso de lo que espera una decisión en Cartera. Al tocarlo se va a esa pestaña. */
@Composable
private fun PendienteEnCartera(planesSinEtf: Int, comprasSinEtf: Int, alAbrir: () -> Unit) {
    val detalle = listOfNotNull(
        pluralStringResource(R.plurals.inicio_pendiente_planes, planesSinEtf, planesSinEtf).takeIf { planesSinEtf > 0 },
        pluralStringResource(R.plurals.inicio_pendiente_compras, comprasSinEtf, comprasSinEtf).takeIf { comprasSinEtf > 0 },
    ).joinToString(" · ")
    Tarjeta(alTocar = alAbrir) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(R.drawable.ic_info, Conjunta.colores.estimado, tamano = 36.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.inicio_pendiente_titulo), style = MaterialTheme.typography.titleSmall)
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
