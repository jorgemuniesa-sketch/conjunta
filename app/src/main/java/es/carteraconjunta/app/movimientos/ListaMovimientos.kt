package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.PantallaAnalisis
import es.carteraconjunta.app.buscador.PantallaBuscador
import es.carteraconjunta.app.presupuestos.PantallaPresupuestos
import es.carteraconjunta.app.presupuestos.TarjetasPresupuesto
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Meses
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Vista
import java.time.YearMonth
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/** Lo que se ve en la pestaña Movimientos: la lista del mes o una de las pantallas interiores a las que lleva. */
private enum class Subpantalla { LISTA, PALABRAS, BUSCADOR, ANALISIS, PRESUPUESTOS }

/**
 * El mes en la vista, vivo: se vuelve a calcular al cambiar los movimientos o las cuentas. null mientras llega la
 * primera lectura. Al cambiar de vista o de mes se deja de esperar el cálculo anterior, así que uno antiguo nunca pisa
 * a uno nuevo; mientras llega el nuevo se sigue viendo el que había, en vez de un «no hay movimientos» que no es verdad.
 */
@Composable
private fun recordarMes(app: AppConjunta, vista: Vista, mes: YearMonth): MesEnVista? {
    val repo = app.movimientos
    val calculo = LocalCalculo.current
    val flujo = remember(repo, vista, mes, calculo) {
        combine(repo.movimientosDelMes(mes), repo.cuentas) { delMes, cuentas -> calcularMes(delMes, cuentas, vista, mes) }
            .flowOn(calculo)
    }
    val leido by flujo.collectAsStateWithLifecycle(null)
    return leido
}

/**
 * La lista del mes nada más entrar y, desde ella, el buscador, el análisis del mes (con los presupuestos y los
 * gráficos) y las palabras clave. El mes y la posición de la lista se conservan al entrar en una pantalla interior y
 * volver; la vista es la de toda la app. Siembra las reglas iniciales la primera vez.
 */
@Composable
internal fun ContenidoMovimientos(app: AppConjunta, modifier: Modifier) {
    var subpantalla by rememberSaveable { mutableStateOf(Subpantalla.LISTA) }
    val mesActual = YearMonth.from(AppConjunta.hoyMadridFecha())
    // La vista es la de toda la app: la que se elija aquí es la de Inicio y el buscador, y se recuerda.
    val vista = vistaElegida(app)
    val alCambiarVista = { nueva: Vista -> app.preferencias.elegirVista(nueva) }
    var mesTexto by rememberSaveable { mutableStateOf(mesActual.toString()) }
    val mes = YearMonth.parse(mesTexto)
    val estadoLista = rememberLazyListState()
    val volver = { subpantalla = Subpantalla.LISTA }
    // Se recuerda aquí, por encima de las pantallas interiores: al volver de una, la lista ya tiene sus datos y sigue
    // donde estaba en vez de volver arriba.
    val delMes = recordarMes(app, vista, mes)

    LaunchedEffect(Unit) { app.ambito.launch { app.movimientos.sembrarReglas() } }
    when (subpantalla) {
        Subpantalla.LISTA -> ListaMovimientos(
            app = app,
            modifier = modifier,
            vista = vista,
            mes = mes,
            mesActual = mesActual,
            delMes = delMes,
            estadoLista = estadoLista,
            alCambiarVista = alCambiarVista,
            alCambiarMes = { mesTexto = it.toString() },
            alAbrir = { subpantalla = it },
        )
        Subpantalla.PALABRAS -> {
            BackHandler(onBack = volver)
            EditorPalabras(app, modifier, alVolver = volver)
        }
        // El buscador ya gestiona el botón atrás.
        Subpantalla.BUSCADOR -> PantallaBuscador(app, alCerrar = volver, modifier = modifier)
        Subpantalla.ANALISIS -> AnalisisDelMes(
            app = app,
            modifier = modifier,
            vista = vista,
            mes = mes,
            mesActual = mesActual,
            delMes = delMes,
            alCambiarVista = alCambiarVista,
            alCambiarMes = { mesTexto = it.toString() },
            alEditarPresupuestos = { subpantalla = Subpantalla.PRESUPUESTOS },
            alVolver = volver,
        )
        // A los presupuestos se llega desde el análisis, y allí se vuelve.
        Subpantalla.PRESUPUESTOS -> PantallaPresupuestos(
            app,
            stringResource(R.string.movimientos_analisis),
            alVolver = { subpantalla = Subpantalla.ANALISIS },
            modifier = modifier,
            vistaInicial = vista,
        )
    }
}

/**
 * El análisis del mes y de la vista que se estaban viendo en la lista, con los presupuestos, los gastos por categoría
 * y los ingresos y gastos de los últimos 12 meses por delante. La vista y el mes se pueden cambiar sin salir.
 * [delMes] es lo ya calculado para la lista (null si aún no ha llegado).
 */
@Composable
private fun AnalisisDelMes(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    mes: YearMonth,
    mesActual: YearMonth,
    delMes: MesEnVista?,
    alCambiarVista: (Vista) -> Unit,
    alCambiarMes: (YearMonth) -> Unit,
    alEditarPresupuestos: () -> Unit,
    alVolver: () -> Unit,
) {
    BackHandler(onBack = alVolver)
    val repo = app.movimientos
    val calculo = LocalCalculo.current
    // Los últimos 12 meses para el gráfico de ingresos y gastos: una lectura por mes, con lo que ya da el repositorio.
    // Los totales de cada mes se calculan fuera del hilo de la pantalla; null mientras llegan los primeros.
    val meses = remember(mesActual) { Meses.ultimos(mesActual, 12) }
    val porMesFlujo = remember(repo, meses, vista, calculo) {
        val anual = combine(meses.map { repo.movimientosDelMes(it) }) { porMes -> porMes.toList().flatten() }
        combine(anual, repo.cuentas) { movimientos, cuentas -> Meses.alinear(Totales.porMes(movimientos, cuentas, vista), meses) }
            .flowOn(calculo)
    }
    val porMes by porMesFlujo.collectAsStateWithLifecycle(null)
    val totales = delMes?.totales

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Espacio.l)) {
            BotonVolver(stringResource(R.string.movimientos_volver), alVolver)
            SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, alCambiarVista)
        }
        PantallaAnalisis(app, vista, mes, Modifier.weight(1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                CabeceraSeccion(
                    stringResource(R.string.presupuestos_titulo),
                    accion = {
                        TextButton(onClick = alEditarPresupuestos) {
                            Icon(painterResource(R.drawable.ic_editar), contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.movimientos_editar_presupuestos), Modifier.padding(start = Espacio.s))
                        }
                    },
                )
                TarjetasPresupuesto(app, vista, mes)
            }
            if (totales != null && totales.gastosPorCategoria.isNotEmpty()) GastosPorCategoria(totales)
            porMes?.let { IngresosYGastos(it, mes, alCambiarMes) }
        }
    }
}

@Composable
private fun ListaMovimientos(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    mes: YearMonth,
    mesActual: YearMonth,
    delMes: MesEnVista?,
    estadoLista: LazyListState,
    alCambiarVista: (Vista) -> Unit,
    alCambiarMes: (YearMonth) -> Unit,
    alAbrir: (Subpantalla) -> Unit,
) {
    val repo = app.movimientos

    val hay by repo.hayMovimientos.collectAsStateWithLifecycle(true)
    var tocado by remember { mutableStateOf<Movimiento?>(null) }
    val nombres = nombresVista { app.preferencias.nombre(it) }

    if (!hay) {
        Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            EstadoVacio(
                stringResource(R.string.movimientos_vacio_titulo),
                stringResource(R.string.movimientos_vacio_texto),
                icono = R.drawable.ic_movimientos,
                accion = stringResource(R.string.movimientos_palabras_clave) to { alAbrir(Subpantalla.PALABRAS) },
            )
        }
        return
    }

    if (delMes == null) {
        // Aún no ha llegado la primera lectura: se dice que está cargando en vez de «no hay movimientos este mes», que
        // todavía no se sabe. Sin la lista, para que su posición guardada siga valiendo cuando lleguen los movimientos.
        Column(
            modifier.fillMaxSize().padding(horizontal = Espacio.l, vertical = Espacio.m),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            SelectorVista(vista, nombres, alCambiarVista)
            NavegadorMes(
                mes = mes,
                hayAnterior = true,
                haySiguiente = mes < mesActual,
                alAnterior = { alCambiarMes(mes.minusMonths(1)) },
                alSiguiente = { alCambiarMes(mes.plusMonths(1)) },
            )
            AccionesLista(alAbrir)
            Cargando()
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = estadoLista,
        contentPadding = PaddingValues(horizontal = Espacio.l, vertical = Espacio.m),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        item { SelectorVista(vista, nombres, alCambiarVista) }
        item {
            NavegadorMes(
                mes = mes,
                hayAnterior = true,
                haySiguiente = mes < mesActual,
                alAnterior = { alCambiarMes(mes.minusMonths(1)) },
                alSiguiente = { alCambiarMes(mes.plusMonths(1)) },
            )
        }
        item { AccionesLista(alAbrir) }
        // Las cifras del mes en una línea: el desglose, los presupuestos y los gráficos están en Análisis.
        item { ResumenCompacto(delMes.totales) { alAbrir(Subpantalla.ANALISIS) } }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.diseno_movimientos_del_mes, delMes.cantidad),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                TextButton(onClick = { alAbrir(Subpantalla.PALABRAS) }) {
                    Icon(painterResource(R.drawable.ic_etiqueta), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.movimientos_palabras_clave), Modifier.padding(start = Espacio.s))
                }
            }
        }
        if (delMes.cantidad == 0) {
            item { TextoSuave(stringResource(R.string.movimientos_vacio_mes)) }
        }
        items(delMes.porDia, key = { it.first.toString() }) { (fecha, movimientos) ->
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Text(
                    Formato.dia(fecha),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = Espacio.xs),
                )
                Tarjeta(relleno = 0.dp, separacion = 0.dp) {
                    movimientos.forEachIndexed { i, m ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        FilaMovimiento(m, delMes.cuentasPorId[m.cuentaId]) { tocado = m }
                    }
                }
            }
        }
    }

    tocado?.let { m ->
        DialogoCategoria(
            movimiento = m,
            alCerrar = { tocado = null },
            alElegir = { categoria ->
                tocado = null
                app.ambito.launch {
                    repo.ponerManual(m.cuentaId, m.id, categoria)
                    app.alCambiarMovimientos()
                }
            },
            alVolverAAutomatica = if (m.origenCategoria == OrigenCategoria.MANUAL) {
                {
                    tocado = null
                    app.ambito.launch {
                        repo.quitarManual(m.cuentaId, m.id)
                        app.alCambiarMovimientos()
                    }
                }
            } else {
                null
            },
        )
    }
}

/** Los dos botones de la lista: el buscador y el análisis del mes. */
@Composable
private fun AccionesLista(alAbrir: (Subpantalla) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        BotonAccion(R.drawable.ic_buscar, stringResource(R.string.movimientos_buscar), Modifier.weight(1f)) {
            alAbrir(Subpantalla.BUSCADOR)
        }
        BotonAccion(R.drawable.ic_grafico, stringResource(R.string.movimientos_analisis), Modifier.weight(1f)) {
            alAbrir(Subpantalla.ANALISIS)
        }
    }
}

/** Botón ancho con icono que lleva a una pantalla interior. */
@Composable
private fun BotonAccion(@DrawableRes icono: Int, texto: String, modifier: Modifier = Modifier, alPulsar: () -> Unit) {
    FilledTonalButton(onClick = alPulsar, modifier = modifier) {
        Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.s), maxLines = 1)
    }
}

@Composable
private fun NavegadorMes(mes: YearMonth, hayAnterior: Boolean, haySiguiente: Boolean, alAnterior: () -> Unit, alSiguiente: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = alAnterior, enabled = hayAnterior) {
            Icon(painterResource(R.drawable.ic_chevron_izquierda), contentDescription = stringResource(R.string.movimientos_mes_anterior))
        }
        Text(
            nombreMes(mes),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        IconButton(onClick = alSiguiente, enabled = haySiguiente) {
            Icon(painterResource(R.drawable.ic_chevron_derecha), contentDescription = stringResource(R.string.movimientos_mes_siguiente))
        }
    }
}

@Composable
private fun FilaMovimiento(m: Movimiento, cuenta: Cuenta?, alTocar: () -> Unit) {
    val actual = m.categoria
    val esTraspaso = actual == Categoria.TRASPASO
    val concepto = conceptoDe(m)
    val categoria = when {
        esTraspaso -> stringResource(R.string.movimientos_traspaso)
        actual == null -> stringResource(R.string.movimientos_sin_categoria)
        m.origenCategoria == OrigenCategoria.MANUAL -> stringResource(R.string.movimientos_a_mano, actual.nombre)
        else -> actual.nombre
    }
    val detalle = listOfNotNull(cuenta?.let(::nombreCuenta), categoria).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = alTocar)
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.l, vertical = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(actual)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(concepto, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Text(
            conSigno(m.importe),
            style = MaterialTheme.typography.titleSmall,
            color = if (esTraspaso) MaterialTheme.colorScheme.onSurfaceVariant else colorImporte(m.importe) ?: Color.Unspecified,
        )
    }
}

/** La descripción; si no hay, la contraparte; si tampoco, «Sin concepto» (Trade Republic no da concepto). */
@Composable
internal fun conceptoDe(m: Movimiento): String =
    m.descripcion.ifBlank { m.contraparte.orEmpty() }.ifBlank { stringResource(R.string.movimientos_sin_concepto) }

@Composable
internal fun TextoSuave(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Verde si entra dinero, coral si sale; null (color normal) si es cero. El signo va siempre en el texto. */
@Composable
internal fun colorImporte(importe: Dinero): Color? = when {
    importe.centimos > 0 -> Conjunta.colores.positivo
    importe.centimos < 0 -> Conjunta.colores.negativo
    else -> null
}

/** `Octubre de 2026`. */
internal fun nombreMes(mes: YearMonth): String = Formato.mesLargo(mes).replaceFirstChar { it.uppercaseChar() }

/** `+1.234,56 €` si entra dinero, `-12,00 €` si sale. */
internal fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()

internal fun nombreCuenta(cuenta: Cuenta): String = cuenta.alias?.takeIf { it.isNotBlank() } ?: cuenta.nombre
