package es.carteraconjunta.app.buscador

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.busqueda.Orden
import es.carteraconjunta.core.busqueda.Periodo
import es.carteraconjunta.core.busqueda.TipoMovimiento
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Vista
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Vista (P1, P2, Conjunta, Total) en una fila de chips. */
@Composable
internal fun ChipsVista(app: AppConjunta, actual: Vista, alElegir: (Vista) -> Unit) {
    val nombres = mapOf(
        Vista.P1 to app.preferencias.nombre(Persona.P1),
        Vista.P2 to app.preferencias.nombre(Persona.P2),
        Vista.CONJUNTA to stringResource(R.string.buscador_conjunta),
        Vista.TOTAL to stringResource(R.string.buscador_total),
    )
    FilaDeslizable {
        Vista.entries.forEach { v ->
            FilterChip(selected = actual == v, onClick = { alElegir(v) }, label = { Text(nombres.getValue(v)) })
        }
    }
}

/** Periodos rápidos y, en el personalizado, el rango elegido (al tocarlo se vuelve a elegir). */
@Composable
internal fun ChipsPeriodo(filtro: Filtro, alElegirPeriodo: (Periodo) -> Unit, alPedirFechas: () -> Unit) {
    val nombres = mapOf(
        Periodo.ESTE_MES to stringResource(R.string.buscador_este_mes),
        Periodo.MES_PASADO to stringResource(R.string.buscador_mes_pasado),
        Periodo.TRES_MESES to stringResource(R.string.buscador_tres_meses),
        Periodo.ESTE_ANO to stringResource(R.string.buscador_este_ano),
        Periodo.TODO to stringResource(R.string.buscador_todo),
        Periodo.PERSONALIZADO to stringResource(R.string.buscador_personalizado),
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilaDeslizable {
            Periodo.entries.forEach { p ->
                FilterChip(
                    selected = filtro.periodo == p,
                    onClick = { if (p == Periodo.PERSONALIZADO) alPedirFechas() else alElegirPeriodo(p) },
                    label = { Text(nombres.getValue(p)) },
                )
            }
        }
        if (filtro.periodo == Periodo.PERSONALIZADO) {
            val sinLimite = stringResource(R.string.buscador_sin_limite)
            TextButton(onClick = alPedirFechas) {
                Text(
                    stringResource(
                        R.string.buscador_rango,
                        filtro.desde?.let { Fechas.corta(it) } ?: sinLimite,
                        filtro.hasta?.let { Fechas.corta(it) } ?: sinLimite,
                    ),
                )
            }
        }
    }
}

/** Cuentas, categorías, tipo, importe y orden. Un conjunto vacío no filtra. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MasFiltros(
    filtro: Filtro,
    cuentas: List<Cuenta>,
    minimoTexto: String,
    maximoTexto: String,
    alCambiar: (Filtro) -> Unit,
    alEscribirMinimo: (String) -> Unit,
    alEscribirMaximo: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (cuentas.size > 1) {
            Seccion(stringResource(R.string.buscador_seccion_cuentas))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cuentas.forEach { c ->
                    FilterChip(
                        selected = c.id in filtro.cuentas,
                        onClick = { alCambiar(filtro.copy(cuentas = filtro.cuentas.alternar(c.id))) },
                        label = { Text(nombreCuenta(c)) },
                    )
                }
            }
        }

        Seccion(stringResource(R.string.buscador_seccion_tipo))
        val tipos = mapOf(
            TipoMovimiento.GASTO to stringResource(R.string.buscador_gastos),
            TipoMovimiento.INGRESO to stringResource(R.string.buscador_ingresos),
            TipoMovimiento.INVERSION to stringResource(R.string.buscador_inversion),
            TipoMovimiento.TRASPASO to stringResource(R.string.buscador_traspasos),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tipos.forEach { (tipo, nombre) ->
                FilterChip(
                    selected = tipo in filtro.tipos,
                    onClick = { alCambiar(filtro.copy(tipos = filtro.tipos.alternar(tipo))) },
                    label = { Text(nombre) },
                )
            }
        }

        Seccion(stringResource(R.string.buscador_seccion_categorias))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Categoria.entries.forEach { cat ->
                FilterChip(
                    selected = cat in filtro.categorias,
                    onClick = { alCambiar(filtro.copy(categorias = filtro.categorias.alternar(cat))) },
                    label = { Text(cat.nombre) },
                )
            }
        }

        Seccion(stringResource(R.string.buscador_seccion_importe))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CampoImporte(stringResource(R.string.buscador_minimo), minimoTexto, filtro.minimo == null, alEscribirMinimo, Modifier.weight(1f))
            CampoImporte(stringResource(R.string.buscador_maximo), maximoTexto, filtro.maximo == null, alEscribirMaximo, Modifier.weight(1f))
        }

        Seccion(stringResource(R.string.buscador_seccion_orden))
        val ordenes = mapOf(
            Orden.FECHA_RECIENTE to stringResource(R.string.buscador_orden_reciente),
            Orden.FECHA_ANTIGUA to stringResource(R.string.buscador_orden_antiguo),
            Orden.IMPORTE_MAYOR to stringResource(R.string.buscador_orden_mayor),
            Orden.IMPORTE_MENOR to stringResource(R.string.buscador_orden_menor),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ordenes.forEach { (orden, nombre) ->
                FilterChip(selected = filtro.orden == orden, onClick = { alCambiar(filtro.copy(orden = orden)) }, label = { Text(nombre) })
            }
        }
    }
}

/** Calendario para elegir desde y hasta. Las fechas del selector van en UTC: se leen como días, sin zona. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DialogoFechas(desde: LocalDate?, hasta: LocalDate?, alCerrar: () -> Unit, alElegir: (LocalDate?, LocalDate?) -> Unit) {
    val estado = rememberDateRangePickerState(
        initialSelectedStartDateMillis = desde?.let(::aMilis),
        initialSelectedEndDateMillis = hasta?.let(::aMilis),
    )
    DatePickerDialog(
        onDismissRequest = alCerrar,
        confirmButton = {
            TextButton(onClick = { alElegir(estado.selectedStartDateMillis?.let(::aFecha), estado.selectedEndDateMillis?.let(::aFecha)) }) {
                Text(stringResource(R.string.buscador_aceptar))
            }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.buscador_cancelar)) } },
    ) {
        DateRangePicker(state = estado, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CampoImporte(etiqueta: String, texto: String, vacio: Boolean, alEscribir: (String) -> Unit, modifier: Modifier = Modifier) {
    val error = texto.isNotBlank() && vacio
    OutlinedTextField(
        value = texto,
        onValueChange = alEscribir,
        label = { Text(etiqueta) },
        singleLine = true,
        isError = error,
        supportingText = if (error) {
            { Text(stringResource(R.string.buscador_importe_no_valido)) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
private fun Seccion(texto: String) {
    Text(texto, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun FilaDeslizable(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

private fun <T> Set<T>.alternar(valor: T): Set<T> = if (valor in this) this - valor else this + valor

private fun aMilis(fecha: LocalDate): Long = fecha.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun aFecha(milis: Long): LocalDate = Instant.ofEpochMilli(milis).atZone(ZoneOffset.UTC).toLocalDate()

internal fun nombreCuenta(cuenta: Cuenta): String = cuenta.alias?.takeIf { it.isNotBlank() } ?: cuenta.nombre
