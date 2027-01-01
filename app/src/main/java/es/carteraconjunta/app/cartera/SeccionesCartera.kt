package es.carteraconjunta.app.cartera

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonPequeno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.FichaPersona
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.HojaInferior
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.MotivoEtf
import es.carteraconjunta.core.inversiones.PropuestaCsv
import es.carteraconjunta.core.inversiones.SavebackYRedondeos
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.precios.CalendarioXetra
import es.carteraconjunta.core.precios.PrecioManual
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate

/*
 * Piezas de la pestaña Cartera que vienen de las fases 4 y 9: lo pendiente (planes detectados y compras sin asignar),
 * la lista de compras deducidas, el precio a mano y la lectura del archivo CSV.
 */

/**
 * Compras deducidas, de la más reciente a la más antigua, una por fila: el día en que Trade Republic compró, de quién (y de
 * qué ETF, con [nombreFondo]), las participaciones, que salen del concepto si lo dice o si no del cierre de Xetra de ese
 * día, y por qué va a su ETF ([motivo]). Las sin asignar se pueden asignar a un ETF a mano. Enseña [visibles] y, si hay
 * más, un botón para verlas todas. Va dentro de una sección, de borde a borde.
 */
@Composable
internal fun ListaCompras(
    compras: List<Compra>,
    nombre: (Persona) -> String,
    nombreFondo: ((String) -> String)?,
    alAsignar: (Compra) -> Unit,
    visibles: Int = COMPRAS_VISIBLES,
    motivo: (Compra) -> MotivoEtf? = { null },
) {
    var todas by rememberSaveable { mutableStateOf(false) }
    (if (todas) compras else compras.take(visibles)).forEach { c -> FilaCompra(c, nombre, nombreFondo, alAsignar, motivo(c)) }
    if (compras.size > visibles) {
        BotonTexto(onClick = { todas = !todas }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (todas) stringResource(R.string.cartera_ver_menos) else stringResource(R.string.cartera_ver_todas, compras.size))
        }
    }
}

/** Una compra: el día y de quién (y de qué ETF), el importe, las participaciones y por qué va a su ETF. */
@Composable
private fun FilaCompra(c: Compra, nombre: (Persona) -> String, nombreFondo: ((String) -> String)?, alAsignar: (Compra) -> Unit, porQue: MotivoEtf?) {
    val etf = if (nombreFondo == null) null else c.isin?.let(nombreFondo) ?: stringResource(R.string.cartera_sin_asignar)
    val partes = c.participaciones
    val precio = c.precio
    val fechaPrecio = c.fechaPrecio
    val cifras = when {
        partes == null || precio == null || fechaPrecio == null -> stringResource(R.string.cartera_compra_sin_precio)
        // Una venta (por su notificación) es una compra en negativo: se dice lo vendido.
        c.importe.esNegativo -> stringResource(R.string.cartera_compra_venta, participacionesEnLista(partes.abs()), precioRedondo(precio))
        porQue is MotivoEtf.PorConcepto && porQue.conSusCifras ->
            stringResource(R.string.cartera_compra_precio_concepto, participacionesEnLista(partes), precioRedondo(precio))
        // Con el cierre del mismo día de la compra (lo normal), la fecha ya la dice la fila: no se repite.
        fechaPrecio == c.fecha -> stringResource(R.string.cartera_compra_con_precio_del_dia, participacionesEnLista(partes), precioRedondo(precio))
        else -> stringResource(R.string.cartera_compra_con_precio, participacionesEnLista(partes), precioRedondo(precio), Fechas.corta(fechaPrecio))
    }
    FilaLibro(
        titulo = listOfNotNull(Formato.fecha(c.fecha, AppConjunta.hoyMadridFecha()), nombre(c.persona), etf).joinToString(" · "),
        // Un Saveback no sale de vuestras cuentas (invertido 0): se dice lo que regaló Trade Republic.
        importe = SavebackYRedondeos.entrado(c).formatear(),
        detalle = cifras,
        debajo = {
            // Por qué va a su ETF; si aún no tiene ETF, en el color de lo que pide atención.
            porQue?.let { textoMotivoEtf(it) }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (porQue == MotivoEtf.SinAsignar) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (c.isin == null) {
                BotonPequeno(stringResource(R.string.cartera_asignar), Modifier.padding(vertical = Espacio.xs)) { alAsignar(c) }
            }
        },
    )
}

internal const val COMPRAS_VISIBLES = 10

/** Elegir un ETF de la lista (para un plan detectado o una compra sin asignar), con los de la persona delante. */
@Composable
internal fun DialogoElegirEtf(titulo: String, fondos: List<Fondo>, alCerrar: () -> Unit, alElegir: (Fondo) -> Unit) {
    HojaInferior(alCerrar = alCerrar, titulo = titulo, desplazable = true) {
        Column {
            fondos.forEach { f ->
                FilaDeHoja(alPulsar = { alElegir(f) }) {
                    Column(Modifier.weight(1f)) {
                        Text(f.nombre, style = MaterialTheme.typography.titleSmall)
                        Text(f.ticker, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        BotonTexto(onClick = alCerrar, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) { Text(stringResource(R.string.cancelar)) }
    }
}

/**
 * A qué ETF lleva [persona] el Saveback y los redondeos: lo que hace y cómo cuenta, la lista de los ETF (el elegido, con
 * su marca) y, si ya hay uno, dejar de hacerlo. Elegir o quitar cierra la hoja.
 */
@Composable
internal fun DialogoSaveback(
    nombre: String,
    fondos: List<Fondo>,
    elegido: String?,
    alCerrar: () -> Unit,
    alElegir: (String?) -> Unit,
) {
    HojaInferior(alCerrar = alCerrar, titulo = stringResource(R.string.cartera_saveback_titulo, nombre), desplazable = true) {
        Text(stringResource(R.string.cartera_saveback_explicacion), style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.cartera_saveback_ganancia),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Espacio.xs, bottom = Espacio.s),
        )
        Column {
            fondos.forEach { f ->
                val esEste = f.isin == elegido
                FilaDeHoja(alPulsar = { alElegir(f.isin) }, seleccionada = esEste) {
                    Column(Modifier.weight(1f)) {
                        Text(f.nombre, style = MaterialTheme.typography.titleSmall)
                        Text(f.ticker, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (esEste) {
                        Icon(
                            painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            if (elegido != null) {
                BotonTexto(onClick = { alElegir(null) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.cartera_saveback_quitar))
                }
            }
            BotonTexto(onClick = alCerrar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancelar)) }
        }
    }
}

/** Una fila que se toca dentro de una hoja: 56 dp, con lo que lleve dentro en fila. */
@Composable
private fun FilaDeHoja(
    alPulsar: () -> Unit,
    seleccionada: Boolean? = null,
    contenido: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    // Con [seleccionada], es una opción de una lista (se anuncia si es la elegida); sin ella, un botón.
    val pulsable = if (seleccionada == null) {
        Modifier.clickable(role = Role.Button, onClick = alPulsar)
    } else {
        Modifier.selectable(selected = seleccionada, role = Role.RadioButton, onClick = alPulsar)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .aSangre()
            .then(pulsable)
            .heightIn(min = 60.dp)
            .padding(horizontal = Espacio.margen, vertical = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        content = contenido,
    )
}

/** Precio a mano de un ETF, validado con [PrecioManual]. */
@Composable
internal fun DialogoPrecioManual(fondo: Fondo, hoy: LocalDate, alCerrar: () -> Unit, alGuardar: (Precio) -> Unit) {
    // El último cierre que ya ha salido: un domingo, o antes de que cierre la bolsa, el de hoy no existe.
    var fecha by remember { mutableStateOf(Fechas.escrita(minOf(CalendarioXetra.ultimoCierreDisponible(Instant.now()), hoy))) }
    var precio by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val fechaMala = stringResource(R.string.cartera_fecha_no_valida)
    Formulario(
        titulo = stringResource(R.string.cartera_precio_titulo, fondo.nombre),
        alCerrar = alCerrar,
        alBorrar = null,
        alGuardar = {
            val dia = Fechas.parsearCorta(fecha)
            if (dia == null) {
                error = fechaMala
            } else {
                when (val r = PrecioManual.crear(fondo.isin, dia, precio, hoy)) {
                    is PrecioManual.Resultado.Valido -> alGuardar(r.precio)
                    is PrecioManual.Resultado.Invalido -> error = r.motivo
                }
            }
        },
    ) {
        OutlinedTextField(
            value = fecha, onValueChange = { fecha = it.take(10) }, singleLine = true,
            label = { Text(stringResource(R.string.cartera_fecha)) }, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = precio, onValueChange = { precio = it.take(16) }, singleLine = true,
            label = { Text(stringResource(R.string.cartera_precio)) }, isError = error != null,
            supportingText = error?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Elegir de quién es el CSV antes de abrir el selector de archivos: una fila por persona. */
@Composable
internal fun DialogoPersonaCsv(nombre: (Persona) -> String, alCerrar: () -> Unit, alElegir: (Persona) -> Unit) {
    HojaInferior(alCerrar = alCerrar, titulo = stringResource(R.string.cartera_csv_de_quien)) {
        Column {
            Persona.entries.forEach { p ->
                FilaDeHoja(alPulsar = { alElegir(p) }) {
                    FichaPersona(p, nombre(p))
                    Text(nombre(p), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Flecha()
                }
            }
        }
        BotonTexto(onClick = alCerrar, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) { Text(stringResource(R.string.cancelar)) }
    }
}

/**
 * Lo que hará el CSV con las participaciones de cada ETF que menciona, antes de guardarlo: «antes → después» y si es una
 * partida nueva, un cuadre o nada. Lo que no menciona no se toca. Solo se guarda al confirmarlo; con [alSoloConceptos], los
 * movimientos se completan y los ETF se quedan como están.
 */
@Composable
internal fun DialogoConfirmarCsv(
    propuesta: PropuestaCsv,
    nombre: (Persona) -> String,
    nombreFondo: (String?) -> String,
    alCerrar: () -> Unit,
    alSoloConceptos: () -> Unit,
    alConfirmar: () -> Unit,
) {
    val lineas = propuesta.lineas.map { l ->
        val cifras = "${nombreFondo(l.isin)}: ${participacionesExactas(l.antes)} → ${participacionesExactas(l.despues)}"
        val como = when (l.modo) {
            PropuestaCsv.Modo.PARTIDA -> stringResource(R.string.cartera_csv_linea_partida, Fechas.corta(l.fecha))
            PropuestaCsv.Modo.CUADRE -> stringResource(R.string.cartera_csv_linea_cuadre, Fechas.corta(l.fecha))
            PropuestaCsv.Modo.SE_QUEDA -> stringResource(R.string.cartera_csv_linea_se_queda, Fechas.corta(l.fecha))
        }
        "$cifras\n$como"
    }
    DialogoConfirmar(
        titulo = stringResource(R.string.cartera_csv_confirmar_titulo, nombre(propuesta.persona)),
        texto = (listOf(stringResource(R.string.cartera_csv_confirmar_antes)) + lineas + stringResource(R.string.cartera_csv_confirmar_resto)).joinToString("\n\n"),
        confirmar = stringResource(R.string.cartera_csv_confirmar),
        alConfirmar = alConfirmar,
        cancelar = stringResource(R.string.cancelar),
        alCancelar = alCerrar,
        otra = stringResource(R.string.cartera_csv_solo_conceptos) to alSoloConceptos,
    )
}

/** Unas participaciones con todos sus decimales (seis como mucho), a la española: las del detalle y los cuadres. */
internal fun participacionesExactas(participaciones: BigDecimal): String =
    Decimales.formatear(participaciones.setScale(6, RoundingMode.HALF_UP))

/** Lee el archivo elegido sin pasar de [ImportadorCsv.TAMANO_MAXIMO]. Sin datos si no se puede leer o es mayor. */
internal fun leerArchivo(context: Context, uri: Uri): ArchivoElegido {
    val nombre = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: "trade_republic"
    val datos = runCatching {
        context.contentResolver.openInputStream(uri)?.use { entrada ->
            val salida = java.io.ByteArrayOutputStream()
            val bloque = ByteArray(BLOQUE)
            while (true) {
                val leidos = entrada.read(bloque)
                if (leidos < 0) break
                salida.write(bloque, 0, leidos)
                if (salida.size() > ImportadorCsv.TAMANO_MAXIMO) return@runCatching null
            }
            salida.toByteArray()
        }
    }.getOrNull()
    return ArchivoElegido(nombre, datos)
}

private const val BLOQUE = 64 * 1024

/** Tipos que ofrece el selector de archivos: los CSV llegan con tipos distintos según la app que los guardó. */
internal val TIPOS_CSV = arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream")

/** Los de un extracto de Trade Republic: el PDF y los del CSV. */
internal val TIPOS_EXTRACTO = arrayOf("application/pdf") + TIPOS_CSV
