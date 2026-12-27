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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.Espacio
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.busqueda.Orden
import es.carteraconjunta.core.busqueda.Periodo
import es.carteraconjunta.core.busqueda.TipoMovimiento
import es.carteraconjunta.core.etiquetas.EtiquetaUsada
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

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
            // «Todo», con el que se abre, el primero: así se ve cuál está puesto.
            Periodo.entries.sortedBy { it != Periodo.TODO }.forEach { p ->
                ChipOpcion(nombres.getValue(p), filtro.periodo == p, { if (p == Periodo.PERSONALIZADO) alPedirFechas() else alElegirPeriodo(p) })
            }
        }
        if (filtro.periodo == Periodo.PERSONALIZADO) {
            val sinLimite = stringResource(R.string.buscador_sin_limite)
            BotonTexto(onClick = alPedirFechas) {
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

/**
 * Cuentas, etiquetas, tipo, categorías, importe y orden. Un conjunto vacío no filtra. Las etiquetas salen de la usada
 * más recientemente a la que menos, y solo si hay alguna (o alguna elegida, aunque ya no exista).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MasFiltros(
    filtro: Filtro,
    cuentas: List<Cuenta>,
    etiquetas: List<EtiquetaUsada>,
    minimoTexto: String,
    maximoTexto: String,
    alCambiar: (Filtro) -> Unit,
    alEscribirMinimo: (String) -> Unit,
    alEscribirMaximo: (String) -> Unit,
) {
    Tarjeta(Modifier.padding(top = Espacio.xs, bottom = Espacio.s), separacion = Espacio.s) {
        if (cuentas.size > 1) {
            Seccion(stringResource(R.string.buscador_seccion_cuentas))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                cuentas.forEach { c ->
                    ChipOpcion(nombreCuenta(c), c.id in filtro.cuentas, { alCambiar(filtro.copy(cuentas = filtro.cuentas.alternar(c.id))) })
                }
            }
        }

        // Las que existen y, si alguna elegida ya no está en ningún movimiento, también, para poder quitarla.
        val claves = etiquetas.map { it.clave }.toSet()
        val elegibles = etiquetas.map { it.clave to it.etiqueta } + filtro.etiquetas.filter { it !in claves }.map { it to it }
        if (elegibles.isNotEmpty()) {
            Seccion(stringResource(R.string.buscador_seccion_etiquetas))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                elegibles.forEach { (clave, nombre) ->
                    ChipOpcion("#$nombre", clave in filtro.etiquetas, { alCambiar(filtro.copy(etiquetas = filtro.etiquetas.alternar(clave))) })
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
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            tipos.forEach { (tipo, nombre) ->
                ChipOpcion(nombre, tipo in filtro.tipos, { alCambiar(filtro.copy(tipos = filtro.tipos.alternar(tipo))) })
            }
        }

        Seccion(stringResource(R.string.buscador_seccion_categorias))
        // Por grupos (comida, casa, moverse…), para encontrarlas antes entre tantas.
        Categoria.entries.groupBy { it.grupo }.forEach { (grupo, categorias) ->
            Text(grupo.nombre, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Espacio.xs))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                categorias.forEach { cat ->
                    ChipOpcion(cat.nombre, cat in filtro.categorias, { alCambiar(filtro.copy(categorias = filtro.categorias.alternar(cat))) })
                }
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
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            ordenes.forEach { (orden, nombre) ->
                ChipOpcion(nombre, filtro.orden == orden, { alCambiar(filtro.copy(orden = orden)) })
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
            BotonTexto(onClick = { alElegir(estado.selectedStartDateMillis?.let(::aFecha), estado.selectedEndDateMillis?.let(::aFecha)) }) {
                Text(stringResource(R.string.buscador_aceptar))
            }
        },
        dismissButton = { BotonTexto(onClick = alCerrar) { Text(stringResource(R.string.buscador_cancelar)) } },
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

/** El nombre de un grupo de filtros, anunciado como encabezado. */
@Composable
private fun Seccion(texto: String) {
    Text(texto, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = Espacio.s).semantics { heading() })
}

@Composable
internal fun FilaDeslizable(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().aSangre().horizontalScroll(rememberScrollState()).padding(horizontal = Espacio.margen),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

private fun <T> Set<T>.alternar(valor: T): Set<T> = if (valor in this) this - valor else this + valor

private fun aMilis(fecha: LocalDate): Long = fecha.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun aFecha(milis: Long): LocalDate = Instant.ofEpochMilli(milis).atZone(ZoneOffset.UTC).toLocalDate()

internal fun nombreCuenta(cuenta: Cuenta): String = cuenta.alias?.takeIf { it.isNotBlank() } ?: cuenta.nombre
