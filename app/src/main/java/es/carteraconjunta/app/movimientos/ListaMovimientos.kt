package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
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
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Meses
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.YearMonth

/** Lista de movimientos o editor de palabras clave. Siembra las reglas iniciales la primera vez. */
@Composable
internal fun ContenidoMovimientos(app: AppConjunta, modifier: Modifier) {
    var enEditor by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { app.ambito.launch { app.movimientos.sembrarReglas() } }
    if (enEditor) {
        BackHandler { enEditor = false }
        EditorPalabras(app, modifier, alVolver = { enEditor = false })
    } else {
        ListaMovimientos(app, modifier, alEditarPalabras = { enEditor = true })
    }
}

@Composable
private fun ListaMovimientos(app: AppConjunta, modifier: Modifier, alEditarPalabras: () -> Unit) {
    val repo = app.movimientos
    val mesActual = YearMonth.from(AppConjunta.hoyMadridFecha())
    var vista by rememberSaveable { mutableStateOf(Vista.TOTAL) }
    var mesTexto by rememberSaveable { mutableStateOf(mesActual.toString()) }
    val mes = YearMonth.parse(mesTexto)

    val hay by repo.hayMovimientos.collectAsStateWithLifecycle(true)
    val cuentas by repo.cuentas.collectAsStateWithLifecycle(emptyList())
    val delMesFlujo = remember(mes) { repo.movimientosDelMes(mes) }
    val delMes by delMesFlujo.collectAsStateWithLifecycle(emptyList())
    // Los últimos 12 meses para el gráfico de ingresos y gastos: una lectura por mes, con lo que ya da el repositorio.
    val meses = remember(mesActual) { Meses.ultimos(mesActual, 12) }
    val anualFlujo = remember(meses) { combine(meses.map { repo.movimientosDelMes(it) }) { porMes -> porMes.toList().flatten() } }
    val anual by anualFlujo.collectAsStateWithLifecycle(emptyList())
    var tocado by remember { mutableStateOf<Movimiento?>(null) }

    val cuentasPorId = remember(cuentas) { cuentas.associateBy { it.id } }
    val deLaVista = remember(delMes, cuentas, vista) { Totales.deLaVista(delMes, cuentas, vista) }
    val totales = remember(delMes, cuentas, vista, mes) { Totales.delMes(delMes, cuentas, vista, mes) }
    val porMes = remember(anual, cuentas, vista, meses) { Meses.alinear(Totales.porMes(anual, cuentas, vista), meses) }
    val porDia = remember(deLaVista) { deLaVista.groupBy { it.fecha }.toSortedMap(compareByDescending { it }).toList() }

    if (!hay) {
        Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            EstadoVacio(
                stringResource(R.string.movimientos_vacio_titulo),
                stringResource(R.string.movimientos_vacio_texto),
                icono = R.drawable.ic_movimientos,
                accion = stringResource(R.string.movimientos_palabras_clave) to alEditarPalabras,
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Espacio.l, vertical = Espacio.m),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        item { SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, { vista = it }) }
        item {
            NavegadorMes(
                mes = mes,
                hayAnterior = true,
                haySiguiente = mes < mesActual,
                alAnterior = { mesTexto = mes.minusMonths(1).toString() },
                alSiguiente = { mesTexto = mes.plusMonths(1).toString() },
            )
        }
        item { ResumenMes(totales) }
        item {
            IngresosYGastos(porMes, mes) { elegido -> mesTexto = elegido.toString() }
        }
        if (totales.gastosPorCategoria.isNotEmpty()) {
            item { GastosPorCategoria(totales) }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.diseno_movimientos_del_mes, deLaVista.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                TextButton(onClick = alEditarPalabras) {
                    Icon(painterResource(R.drawable.ic_etiqueta), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.movimientos_palabras_clave), Modifier.padding(start = Espacio.s))
                }
            }
        }
        if (deLaVista.isEmpty()) {
            item { TextoSuave(stringResource(R.string.movimientos_vacio_mes)) }
        }
        items(porDia, key = { it.first.toString() }) { (fecha, movimientos) ->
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
                        FilaMovimiento(m, cuentasPorId[m.cuentaId]) { tocado = m }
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
