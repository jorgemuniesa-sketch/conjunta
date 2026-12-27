package es.carteraconjunta.app.cartera

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.HojaInferior
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.alineadoConPrimeraLinea
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.MotivoEtf
import es.carteraconjunta.core.inversiones.SavebackYRedondeos
import es.carteraconjunta.core.inversiones.PropuestaCsv
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.precios.PrecioManual
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/*
 * Piezas de la pestaña Cartera que vienen de las fases 4 y 9: lo pendiente (planes detectados y compras sin asignar),
 * la lista de compras deducidas, el precio a mano y la lectura del archivo CSV.
 */

/**
 * Compras deducidas, de la más reciente a la más antigua y agrupadas por mes, con el día en que Trade Republic compró en
 * una baldosa como la de un calendario. Las participaciones salen del concepto si lo dice o, si no, del cierre de Xetra
 * de ese día; debajo, por qué va a su ETF ([motivo]). Las sin asignar se pueden asignar a un ETF a mano. Con
 * [nombreFondo] cada fila dice de qué ETF es; en la pantalla de un ETF no hace falta. Enseña [visibles] y, si hay más,
 * un botón para verlas todas.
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
    val lista = if (todas) compras else compras.take(visibles)
    var mes: YearMonth? = null
    lista.forEachIndexed { i, c ->
        val suyo = YearMonth.from(c.fecha)
        if (suyo != mes) {
            mes = suyo
            Text(
                Formato.mesLargo(suyo).replaceFirstChar { it.uppercaseChar() },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = if (i > 0) Espacio.s else 0.dp).semantics { heading() },
            )
        } else {
            Separador(Modifier.padding(start = 44.dp + Espacio.m))
        }
        FilaCompra(c, nombre, nombreFondo, alAsignar, motivo(c))
    }
    if (compras.size > visibles) {
        BotonTexto(onClick = { todas = !todas }, modifier = Modifier.conTextoAlineado().heightIn(min = 48.dp)) {
            Text(if (todas) stringResource(R.string.cartera_ver_menos) else stringResource(R.string.cartera_ver_todas, compras.size))
        }
    }
}

/** Una compra: el día en su baldosa, de quién (y de qué ETF), el importe, las participaciones y por qué va a su ETF. */
@Composable
private fun FilaCompra(c: Compra, nombre: (Persona) -> String, nombreFondo: ((String) -> String)?, alAsignar: (Compra) -> Unit, porQue: MotivoEtf?) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        DiaDeCompra(c.fecha)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val etf = when {
                nombreFondo == null -> null
                else -> c.isin?.let(nombreFondo) ?: stringResource(R.string.cartera_sin_asignar)
            }
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    listOfNotNull(nombre(c.persona), etf).joinToString(" · "),
                    Modifier.weight(1f).padding(end = Espacio.s),
                    style = MaterialTheme.typography.titleSmall,
                )
                // Un Saveback no sale de vuestras cuentas (invertido 0): se dice lo que regaló Trade Republic.
                Text(SavebackYRedondeos.entrado(c).formatear(), style = MaterialTheme.typography.titleSmall)
            }
            val partes = c.participaciones
            val precio = c.precio
            val fechaPrecio = c.fechaPrecio
            val detalle = when {
                partes == null || precio == null || fechaPrecio == null -> stringResource(R.string.cartera_compra_sin_precio)
                // Una venta (por su notificación) es una compra en negativo: se dice lo vendido.
                c.importe.esNegativo -> stringResource(R.string.cartera_compra_venta, participacionesEnLista(partes.abs()), precioRedondo(precio))
                porQue is MotivoEtf.PorConcepto && porQue.conSusCifras ->
                    stringResource(R.string.cartera_compra_precio_concepto, participacionesEnLista(partes), precioRedondo(precio))
                // Con el cierre del mismo día de la compra (lo normal), la fecha ya la dice su baldosa: no se repite.
                fechaPrecio == c.fecha ->
                    stringResource(R.string.cartera_compra_con_precio_del_dia, participacionesEnLista(partes), precioRedondo(precio))
                else -> stringResource(
                    R.string.cartera_compra_con_precio,
                    participacionesEnLista(partes), precioRedondo(precio), Fechas.corta(fechaPrecio),
                )
            }
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Por qué va a su ETF: un dato más, en la tinta secundaria (el verde es para lo que se toca), con la marca de hecho;
            // si aún no tiene ETF, en el ámbar de lo que pide atención.
            porQue?.let { textoMotivoEtf(it) }?.let {
                val estilo = MaterialTheme.typography.bodySmall
                val falta = porQue == MotivoEtf.SinAsignar
                val color = if (falta) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    Icon(
                        painterResource(if (falta) R.drawable.ic_info else R.drawable.ic_check_circulo),
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.alineadoConPrimeraLinea(estilo, 14.dp).size(14.dp),
                    )
                    Text(it, style = estilo, color = color)
                }
            }
            if (c.isin == null) {
                BotonTexto(onClick = { alAsignar(c) }, modifier = Modifier.conTextoAlineado().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.cartera_asignar))
                }
            }
        }
    }
}

/** El día de una compra en su baldosa, como en un calendario: el número grande y el mes debajo. Se lee la fecha entera. */
@Composable
internal fun DiaDeCompra(fecha: LocalDate) {
    val entera = Fechas.corta(fecha)
    Column(
        Modifier
            // Al menos 44 dp, pero crece con la letra: con una altura fija, al 130 % el mes se salía de su baldosa.
            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            .clip(MaterialTheme.shapes.small)
            .background(colorBaldosa())
            .padding(horizontal = Espacio.xs, vertical = Espacio.xs)
            .clearAndSetSemantics { contentDescription = entera },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(fecha.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(Formato.mesCorto(YearMonth.from(fecha)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

internal const val COMPRAS_VISIBLES = 10

/** Elegir un ETF de la lista (para un plan detectado o una compra sin asignar), con los de la persona delante. */
@Composable
internal fun DialogoElegirEtf(titulo: String, fondos: List<Fondo>, alCerrar: () -> Unit, alElegir: (Fondo) -> Unit) {
    HojaInferior(alCerrar = alCerrar, titulo = titulo, desplazable = true) {
        Column {
            fondos.forEachIndexed { i, f ->
                if (i > 0) Separador(Modifier.padding(start = 40.dp + Espacio.m))
                FilaDeHoja(alPulsar = { alElegir(f) }) {
                    MarcaEtf(f.ticker, MaterialTheme.colorScheme.primary)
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
            fondos.forEachIndexed { i, f ->
                if (i > 0) Separador(Modifier.padding(start = 40.dp + Espacio.m))
                val esEste = f.isin == elegido
                FilaDeHoja(alPulsar = { alElegir(f.isin) }, seleccionada = esEste) {
                    MarcaEtf(f.ticker, MaterialTheme.colorScheme.primary)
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
            .clip(MaterialTheme.shapes.medium)
            .then(pulsable)
            .heightIn(min = 56.dp)
            .padding(vertical = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        content = contenido,
    )
}

/** Precio a mano de un ETF, validado con [PrecioManual]. */
@Composable
internal fun DialogoPrecioManual(fondo: Fondo, hoy: LocalDate, alCerrar: () -> Unit, alGuardar: (Precio) -> Unit) {
    var fecha by remember { mutableStateOf(Fechas.escrita(hoy)) }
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
            Persona.entries.forEachIndexed { i, p ->
                if (i > 0) Separador(Modifier.padding(start = 40.dp + Espacio.m))
                FilaDeHoja(alPulsar = { alElegir(p) }) {
                    IconoCirculo(R.drawable.ic_persona, MaterialTheme.colorScheme.primary)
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
 * partida nueva, un cuadre o nada. Lo que no menciona no se toca. Solo se guarda al confirmarlo.
 */
@Composable
internal fun DialogoConfirmarCsv(
    propuesta: PropuestaCsv,
    nombre: (Persona) -> String,
    nombreFondo: (String?) -> String,
    alCerrar: () -> Unit,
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
        texto = (lineas + stringResource(R.string.cartera_csv_confirmar_resto)).joinToString("\n\n"),
        confirmar = stringResource(R.string.cartera_csv_confirmar),
        alConfirmar = alConfirmar,
        cancelar = stringResource(R.string.cancelar),
        alCancelar = alCerrar,
    )
}

/** Unas participaciones con todos sus decimales (seis como mucho), a la española: las del detalle y los cuadres. */
internal fun participacionesExactas(participaciones: BigDecimal): String =
    Decimales.formatear(participaciones.setScale(6, RoundingMode.HALF_UP))

/** Lee el archivo elegido sin pasar de [ImportadorCsv.TAMANO_MAXIMO]. null si no se puede leer o es mayor. */
internal fun leerArchivo(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    val nombre = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "trade_republic.csv"
    val bytes = context.contentResolver.openInputStream(uri)?.use { entrada ->
        val salida = java.io.ByteArrayOutputStream()
        val bloque = ByteArray(BLOQUE)
        while (true) {
            val leidos = entrada.read(bloque)
            if (leidos < 0) break
            salida.write(bloque, 0, leidos)
            if (salida.size() > ImportadorCsv.TAMANO_MAXIMO) return@runCatching null
        }
        salida.toByteArray()
    } ?: return@runCatching null
    nombre to bytes.toString(Charsets.UTF_8)
}.getOrNull()

private const val BLOQUE = 64 * 1024

/** Tipos que ofrece el selector de archivos: los CSV llegan con tipos distintos según la app que los guardó. */
internal val TIPOS_CSV = arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream")
