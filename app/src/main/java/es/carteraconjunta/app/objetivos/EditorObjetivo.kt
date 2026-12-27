package es.carteraconjunta.app.objetivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.cartera.Resultado
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.FormularioObjetivo
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.Objetivos
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * El formulario de un objetivo, nuevo ([anterior] null) o ya creado: nombre, importe, fecha límite si se quiere, de
 * quién es, qué cuenta para su progreso y su dibujo. Los errores de cada campo salen al intentar guardar y se van
 * corrigiendo a la vista. Borrar pide confirmación.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorObjetivo(app: AppConjunta, estado: EstadoObjetivos, anterior: Objetivo?, alCerrar: () -> Unit, modifier: Modifier) {
    BackHandler(onBack = alCerrar)
    val repo = app.objetivos
    val hoy = remember { AppConjunta.hoyMadridFecha() }
    val cuentas = estado.cuentas

    var nombre by rememberSaveable { mutableStateOf(anterior?.nombre ?: "") }
    var importe by rememberSaveable { mutableStateOf(anterior?.importe?.let(FormularioObjetivo::textoImporte) ?: "") }
    var fechaIso by rememberSaveable { mutableStateOf(anterior?.fechaLimite?.toString()) }
    // Un objetivo nuevo nace en la vista que se está mirando en la app.
    var vista by rememberSaveable { mutableStateOf(anterior?.vista ?: app.preferencias.vista.value) }
    var queCuenta by rememberSaveable { mutableStateOf(anterior?.queCuenta ?: Objetivos.opciones(vista).first()) }
    var cuentaId by rememberSaveable { mutableStateOf(anterior?.cuentaId) }
    var icono by rememberSaveable { mutableStateOf(anterior?.icono ?: IconoObjetivo.META) }
    var intentado by rememberSaveable { mutableStateOf(false) }
    var eligiendoFecha by rememberSaveable { mutableStateOf(false) }
    var confirmandoBorrado by rememberSaveable { mutableStateOf(false) }

    val fecha = fechaIso?.let(LocalDate::parse)
    val resultado = FormularioObjetivo.validar(
        id = anterior?.id ?: "",
        creadoEn = anterior?.creadoEn ?: 0,
        nombre = nombre,
        importe = importe,
        fecha = fecha,
        vista = vista,
        queCuenta = queCuenta,
        cuentaId = cuentaId,
        icono = icono,
        cuentas = cuentas,
        hoy = hoy,
        anterior = anterior,
    )
    val errores = if (intentado) (resultado as? Resultado.Errores)?.porCampo.orEmpty() else emptyMap()

    // Las cuentas que se pueden elegir: las de la vista y, si el objetivo ya contaba otra, también esa.
    val elegibles = remember(cuentas, vista, anterior) {
        val deLaVista = Objetivos.cuentasDe(cuentas, vista)
        val laQueTenia = cuentas.firstOrNull { anterior != null && it.id == anterior.cuentaId && anterior.vista == vista }
        if (laQueTenia == null || laQueTenia in deLaVista) deLaVista else deLaVista + laQueTenia
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.s, bottom = Espacio.xxl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            BotonVolver(stringResource(R.string.inicio_tarjeta_objetivos), alCerrar)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                // El dibujo elegido, en grande: se ve qué objetivo se está haciendo.
                IconoCirculo(dibujo(icono), colorDe(icono), tamano = 48.dp)
                TituloPantalla(stringResource(if (anterior == null) R.string.objetivos_nuevo else R.string.objetivos_editar), Modifier.weight(1f))
            }
        }

        Tarjeta(separacion = Espacio.l) {
            OutlinedTextField(
                value = nombre,
                onValueChange = { nombre = it.take(FormularioObjetivo.LARGO_NOMBRE) },
                label = { Text(stringResource(R.string.objetivos_campo_nombre)) },
                placeholder = { Text(stringResource(R.string.objetivos_campo_nombre_ejemplo)) },
                singleLine = true,
                isError = FormularioObjetivo.NOMBRE in errores,
                supportingText = errores[FormularioObjetivo.NOMBRE]?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = importe,
                onValueChange = { importe = it.take(16) },
                label = { Text(stringResource(R.string.objetivos_campo_importe)) },
                placeholder = { Text(stringResource(R.string.objetivos_campo_importe_ejemplo)) },
                singleLine = true,
                isError = FormularioObjetivo.IMPORTE in errores,
                supportingText = errores[FormularioObjetivo.IMPORTE]?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(start = Espacio.m, end = Espacio.xs, top = Espacio.xs, bottom = Espacio.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_calendario),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = Espacio.m).size(20.dp),
                    )
                    Column(Modifier.weight(1f).padding(vertical = Espacio.s).semantics(mergeDescendants = true) {}) {
                        Text(
                            stringResource(R.string.objetivos_campo_fecha),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(fecha?.let(Fechas::corta) ?: stringResource(R.string.objetivos_sin_fecha), style = MaterialTheme.typography.bodyLarge)
                    }
                    if (fecha != null) {
                        BotonTexto(onClick = { fechaIso = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.objetivos_quitar_fecha)) }
                    }
                    BotonTexto(onClick = { eligiendoFecha = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(if (fecha == null) R.string.objetivos_elegir_fecha else R.string.objetivos_cambiar_fecha))
                    }
                }
                errores[FormularioObjetivo.FECHA]?.let { TextoDeError(it) }
            }
        }

        Tarjeta(separacion = Espacio.l) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                TituloDeCampo(stringResource(R.string.objetivos_campo_de_quien))
                val nombres = nombresVista { app.preferencias.nombre(it) }
                SelectorVista(vista, nombres, { v ->
                    vista = v
                    // Lo que contaba puede no valer en la vista nueva: la conjunta no tiene cartera, y cada
                    // vista tiene sus cuentas.
                    val cuentaVale = queCuenta != QueCuenta.CUENTA ||
                        Objetivos.cuentasDe(cuentas, v).any { it.id == cuentaId } ||
                        (v == anterior?.vista && cuentaId == anterior.cuentaId)
                    if (queCuenta !in Objetivos.opciones(v) || !cuentaVale) {
                        queCuenta = Objetivos.opciones(v).first()
                        cuentaId = null
                    }
                })
            }
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                TituloDeCampo(stringResource(R.string.objetivos_campo_que_cuenta))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    Objetivos.opciones(vista).filter { it != QueCuenta.CUENTA }.forEach { opcion ->
                        ChipOpcion(
                            stringResource(
                                when (opcion) {
                                    QueCuenta.TODO -> R.string.objetivos_cuenta_todo
                                    QueCuenta.CUENTAS -> R.string.objetivos_cuenta_cuentas
                                    else -> R.string.objetivos_cuenta_cartera
                                },
                            ),
                            queCuenta == opcion,
                            {
                                queCuenta = opcion
                                cuentaId = null
                            },
                        )
                    }
                }
                if (elegibles.isNotEmpty()) {
                    Text(
                        stringResource(R.string.objetivos_o_una_cuenta),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                        elegibles.forEach { cuenta ->
                            ChipOpcion(nombreDeCuenta(cuenta), queCuenta == QueCuenta.CUENTA && cuentaId == cuenta.id, {
                                queCuenta = QueCuenta.CUENTA
                                cuentaId = cuenta.id
                            })
                        }
                    }
                }
                errores[FormularioObjetivo.CUENTA]?.let { TextoDeError(it) }
                // Lo que hoy hay de lo elegido, con las mismas cuentas que el progreso: se ve qué se está contando.
                val hay = remember(estado, vista, queCuenta, cuentaId) {
                    Objetivos.hay(Objetivo("", "", Dinero.CERO, null, vista, queCuenta, cuentaId, IconoObjetivo.META, 0), estado.datos)
                }
                if (hay != null) {
                    Text(
                        stringResource(R.string.objetivos_hoy_hay, hay.enPantalla()),
                        Modifier.padding(top = Espacio.xs).fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.m),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Tarjeta {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                TituloDeCampo(stringResource(R.string.objetivos_campo_icono))
                SelectorDeIcono(icono) { icono = it }
            }
        }

        Column(Modifier.padding(top = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Boton(
                onClick = {
                    when (resultado) {
                        is Resultado.Errores -> intentado = true
                        is Resultado.Valido -> {
                            val objetivo = if (anterior != null) {
                                resultado.valor
                            } else {
                                resultado.valor.copy(id = Objetivos.nuevoId(), creadoEn = repo.horaDeCreacion())
                            }
                            // Se guarda aunque la pantalla se cierre antes de terminar.
                            app.ambito.launch { repo.guardar(objetivo) }
                            alCerrar()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.guardar)) }
            if (errores.isNotEmpty()) TextoDeError(stringResource(R.string.objetivos_revisa), Modifier.align(Alignment.CenterHorizontally))
            if (anterior != null) {
                BotonTexto(onClick = { confirmandoBorrado = true }, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                    Icon(painterResource(R.drawable.ic_papelera), contentDescription = null, tint = Conjunta.colores.negativo, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.objetivos_borrar), Modifier.padding(start = Espacio.s), color = Conjunta.colores.negativo)
                }
            }
        }
    }

    if (eligiendoFecha) {
        DialogoFecha(
            inicial = fecha,
            hoy = hoy,
            alCerrar = { eligiendoFecha = false },
            alElegir = {
                fechaIso = it.toString()
                eligiendoFecha = false
            },
        )
    }

    if (confirmandoBorrado && anterior != null) {
        val haptico = LocalHapticFeedback.current
        DialogoConfirmar(
            titulo = stringResource(R.string.objetivos_borrar_titulo, anterior.nombre),
            texto = stringResource(R.string.objetivos_borrar_texto),
            confirmar = stringResource(R.string.borrar),
            alConfirmar = {
                haptico.performHapticFeedback(HapticFeedbackType.Confirm)
                confirmandoBorrado = false
                app.ambito.launch { repo.borrar(anterior.id) }
                alCerrar()
            },
            cancelar = stringResource(R.string.cancelar),
            alCancelar = { confirmandoBorrado = false },
            destructivo = true,
        )
    }
}

@Composable
private fun TituloDeCampo(texto: String) {
    Text(texto, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

@Composable
private fun TextoDeError(texto: String, modifier: Modifier = Modifier) {
    Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/** Los dibujos de la lista corta, cada uno en su color; el elegido lleva un aro. Se elige uno, como en un grupo de opciones. */
@Composable
private fun SelectorDeIcono(elegido: IconoObjetivo, alElegir: (IconoObjetivo) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
        IconoObjetivo.entries.forEach { icono ->
            val color = colorDe(icono)
            val nombre = nombreDe(icono)
            val marcado = icono == elegido
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(percent = 32))
                    .then(if (marcado) Modifier.border(BorderStroke(2.dp, color), RoundedCornerShape(percent = 32)) else Modifier)
                    .selectable(selected = marcado, role = Role.RadioButton, onClick = { alElegir(icono) })
                    .semantics { contentDescription = nombre },
                contentAlignment = Alignment.Center,
            ) {
                IconoCirculo(dibujo(icono), color, tamano = if (marcado) 40.dp else 36.dp)
            }
        }
    }
}

/** Calendario para la fecha límite: solo días posteriores a hoy. Las fechas del selector van en UTC: se leen como días. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DialogoFecha(inicial: LocalDate?, hoy: LocalDate, alCerrar: () -> Unit, alElegir: (LocalDate) -> Unit) {
    val hoyMs = remember(hoy) { aMilis(hoy) }
    val estado = rememberDatePickerState(
        initialSelectedDateMillis = inicial?.takeIf { it.isAfter(hoy) }?.let(::aMilis),
        initialDisplayedMonthMillis = aMilis(inicial?.takeIf { it.isAfter(hoy) } ?: hoy.plusDays(1)),
        yearRange = hoy.year..hoy.year + ANOS_DEL_CALENDARIO,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis > hoyMs
            override fun isSelectableYear(year: Int) = year >= hoy.year
        },
    )
    DatePickerDialog(
        onDismissRequest = alCerrar,
        confirmButton = {
            BotonTexto(onClick = { estado.selectedDateMillis?.let { alElegir(aFecha(it)) } }, enabled = estado.selectedDateMillis != null) {
                Text(stringResource(R.string.aceptar))
            }
        },
        dismissButton = { BotonTexto(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    ) {
        DatePicker(state = estado)
    }
}

private const val ANOS_DEL_CALENDARIO = 50

private fun aMilis(fecha: LocalDate): Long = fecha.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun aFecha(milis: Long): LocalDate = Instant.ofEpochMilli(milis).atZone(ZoneOffset.UTC).toLocalDate()
