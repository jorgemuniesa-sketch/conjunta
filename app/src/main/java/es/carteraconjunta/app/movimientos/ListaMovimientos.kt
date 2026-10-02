package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Vista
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
    var tocado by remember { mutableStateOf<Movimiento?>(null) }

    val cuentasPorId = remember(cuentas) { cuentas.associateBy { it.id } }
    val deLaVista = remember(delMes, cuentas, vista) { Totales.deLaVista(delMes, cuentas, vista) }
    val totales = remember(delMes, cuentas, vista, mes) { Totales.delMes(delMes, cuentas, vista, mes) }

    if (!hay) {
        Vacio(modifier, alEditarPalabras)
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SelectorVista(app, vista) { vista = it }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { mesTexto = mes.minusMonths(1).toString() }) {
                    Text(stringResource(R.string.movimientos_mes_anterior))
                }
                Text(
                    nombreMes(mes),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { mesTexto = mes.plusMonths(1).toString() }, enabled = mes < mesActual) {
                    Text(stringResource(R.string.movimientos_mes_siguiente))
                }
            }
        }
        item { Resumen(totales) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = alEditarPalabras) { Text(stringResource(R.string.movimientos_palabras_clave)) }
            }
        }
        if (deLaVista.isEmpty()) {
            item { TextoSuave(stringResource(R.string.movimientos_vacio_mes)) }
        }
        items(deLaVista, key = { "${it.cuentaId}\u0000${it.id}" }) { m ->
            FilaMovimiento(m, cuentasPorId[m.cuentaId]) { tocado = m }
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
private fun SelectorVista(app: AppConjunta, actual: Vista, alElegir: (Vista) -> Unit) {
    val nombres = mapOf(
        Vista.P1 to app.preferencias.nombre(Persona.P1),
        Vista.P2 to app.preferencias.nombre(Persona.P2),
        Vista.CONJUNTA to stringResource(R.string.movimientos_conjunta),
        Vista.TOTAL to stringResource(R.string.movimientos_total),
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Vista.entries.forEach { v ->
            FilterChip(selected = actual == v, onClick = { alElegir(v) }, label = { Text(nombres.getValue(v)) })
        }
    }
}

@Composable
private fun Resumen(t: TotalesMes) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Cifra(stringResource(R.string.movimientos_ingresos), t.ingresos.formatear(), colorImporte(t.ingresos))
            Cifra(stringResource(R.string.movimientos_gastos), t.gastos.formatear(), null)
            Cifra(stringResource(R.string.movimientos_ahorro), t.ahorro.formatear(), colorImporte(t.ahorro), destacada = true)
            Cifra(stringResource(R.string.movimientos_invertido), t.invertido.formatear(), null)
            if (t.gastosPorCategoria.isNotEmpty()) {
                Text(
                    stringResource(R.string.movimientos_gastos_por_categoria),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp),
                )
                t.gastosPorCategoria.entries.sortedByDescending { it.value }.forEach { (categoria, importe) ->
                    Cifra(categoria.nombre, importe.formatear(), null, suave = true)
                }
            }
        }
    }
}

@Composable
private fun Cifra(etiqueta: String, valor: String, color: Color?, destacada: Boolean = false, suave: Boolean = false) {
    val estilo = when {
        destacada -> MaterialTheme.typography.titleMedium
        suave -> MaterialTheme.typography.bodySmall
        else -> MaterialTheme.typography.bodyLarge
    }
    Row(Modifier.fillMaxWidth()) {
        Text(etiqueta, style = estilo, modifier = Modifier.weight(1f))
        Text(valor, style = estilo, color = color ?: Color.Unspecified)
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
    val detalle = listOfNotNull(Fechas.corta(m.fecha), cuenta?.let(::nombreCuenta), categoria).joinToString(" · ")
    Card(Modifier.fillMaxWidth().clickable(onClick = alTocar)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(concepto, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                conSigno(m.importe),
                style = MaterialTheme.typography.titleSmall,
                color = if (esTraspaso) MaterialTheme.colorScheme.onSurfaceVariant else colorImporte(m.importe) ?: Color.Unspecified,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

@Composable
private fun Vacio(modifier: Modifier, alEditarPalabras: () -> Unit) {
    Column(modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.movimientos_vacio_titulo), style = MaterialTheme.typography.titleLarge)
        TextoSuave(stringResource(R.string.movimientos_vacio_texto))
        TextButton(onClick = alEditarPalabras) { Text(stringResource(R.string.movimientos_palabras_clave)) }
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

/** Verde si entra dinero, el color de error si sale; null (color normal) si es cero. */
@Composable
private fun colorImporte(importe: Dinero): Color? {
    val oscuro = isSystemInDarkTheme()
    return when {
        importe.centimos > 0 -> if (oscuro) VERDE_OSCURO else VERDE
        importe.centimos < 0 -> MaterialTheme.colorScheme.error
        else -> null
    }
}

private val VERDE = Color(0xFF2E7D32)
private val VERDE_OSCURO = Color(0xFF81C784)

private val MESES = listOf(
    "enero", "febrero", "marzo", "abril", "mayo", "junio",
    "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
)

/** `Octubre de 2026`. */
internal fun nombreMes(mes: YearMonth): String =
    MESES[mes.monthValue - 1].replaceFirstChar { it.uppercaseChar() } + " de " + mes.year

/** `+1.234,56 €` si entra dinero, `-12,00 €` si sale. */
internal fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()

internal fun nombreCuenta(cuenta: Cuenta): String = cuenta.alias?.takeIf { it.isNotBlank() } ?: cuenta.nombre
