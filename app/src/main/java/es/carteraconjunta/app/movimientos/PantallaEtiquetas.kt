package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.etiquetas.ResumenEtiqueta
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Las etiquetas: la lista de las que hay, con lo que suma cada una en la vista elegida, y la pantalla de una, con sus
 * movimientos, desde la que se renombra o se borra. Se llega desde la lista de Movimientos.
 */

/**
 * La lista de etiquetas de la [vista]: cada una con cuántos movimientos tiene, lo gastado, lo ingresado y de qué día a
 * qué día. Tocar una abre su pantalla ([alAbrir]). Sin etiquetas, explica para qué sirven y lleva al buscador
 * ([alBuscar]), desde donde se ponen a muchos movimientos a la vez; con etiquetas, lo recuerda al final. [borrada] es
 * lo que se acaba de hacer desde la pantalla de una (borrarla): abajo sale el aviso para deshacerlo.
 */
@Composable
internal fun PantallaEtiquetas(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    borrada: Lote?,
    alCambiarVista: (Vista) -> Unit,
    alOlvidarBorrada: () -> Unit,
    alAbrir: (ResumenEtiqueta) -> Unit,
    alBuscar: () -> Unit,
    alVolver: () -> Unit,
) {
    BackHandler(onBack = alVolver)
    val repo = app.movimientos
    val notas = app.notas
    val calculo = LocalCalculo.current
    val flujo = remember(repo, notas, vista, calculo) {
        combine(repo.movimientosAnotados, repo.cuentas, notas.anotaciones) { movimientos, cuentas, anotaciones ->
            calcularEtiquetas(movimientos, cuentas, vista, anotaciones)
        }.flowOn(calculo)
    }
    val leido by flujo.collectAsStateWithLifecycle(null)
    // Lo calculado para otra vista no se enseña como si fuera de esta: mientras llega, «Cargando».
    val etiquetas = leido?.takeIf { it.vista == vista }
    val nombres = nombresVista { app.preferencias.nombre(it) }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Espacio.l, end = Espacio.l, bottom = Espacio.xxl * 3),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    BotonVolver(stringResource(R.string.movimientos_volver), alVolver)
                    SelectorVista(vista, nombres, alCambiarVista)
                }
            }
            item {
                Column(Modifier.padding(top = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    Text(
                        stringResource(R.string.movimientos_etiquetas),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    TextoSuave(stringResource(R.string.movimientos_etiquetas_descripcion))
                }
            }
            when {
                etiquetas == null -> item { Cargando() }
                etiquetas.resumenes.isEmpty() -> item {
                    EstadoVacio(
                        stringResource(R.string.movimientos_etiquetas_vacio_titulo),
                        stringResource(R.string.movimientos_etiquetas_vacio_texto),
                        icono = R.drawable.ic_almohadilla,
                        accion = stringResource(R.string.movimientos_etiquetas_vacio_accion) to alBuscar,
                    )
                }
                else -> {
                    item {
                        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
                            etiquetas.resumenes.forEachIndexed { i, resumen ->
                                if (i > 0) {
                                    HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                                FilaEtiqueta(resumen) { alAbrir(resumen) }
                            }
                        }
                    }
                    item { PieEtiquetas(alBuscar) }
                }
            }
        }
        borrada?.let { lote ->
            AvisoLote(
                lote = lote,
                alDeshacer = {
                    alOlvidarBorrada()
                    app.ambito.launch { notas.deshacer(lote) }
                },
                alCerrar = alOlvidarBorrada,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** Al final de la lista: cómo se pone una etiqueta a muchos movimientos a la vez, con el botón que lleva al buscador. */
@Composable
private fun PieEtiquetas(alBuscar: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = Espacio.xs), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        TextoSuave(stringResource(R.string.movimientos_etiquetas_pie))
        TextButton(onClick = alBuscar, modifier = Modifier.offset(x = -Espacio.m)) {
            Icon(painterResource(R.drawable.ic_buscar), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.movimientos_etiquetas_vacio_accion), Modifier.padding(start = Espacio.s))
        }
    }
}

/** Una etiqueta en la lista: su nombre, cuántos movimientos y de cuándo, y lo gastado y lo ingresado. */
@Composable
private fun FilaEtiqueta(resumen: ResumenEtiqueta, alTocar: () -> Unit) {
    val desde = resumen.desde
    val hasta = resumen.hasta
    val conMovimientos = desde != null && hasta != null
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = alTocar)
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.l, vertical = Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(
            R.drawable.ic_almohadilla,
            if (conMovimientos) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                resumen.etiqueta,
                style = MaterialTheme.typography.titleSmall,
                color = if (conMovimientos) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (desde != null && hasta != null) {
                    pluralStringResource(R.plurals.movimientos_etiqueta_resumen, resumen.cantidad, resumen.cantidad, periodoDe(desde, hasta))
                } else {
                    stringResource(R.string.movimientos_etiqueta_sin_movimientos)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (conMovimientos) CifrasEtiqueta(resumen)
    }
}

/** Lo gastado y, debajo, lo ingresado; sin ninguno de los dos, lo que pasó a la cartera. */
@Composable
private fun CifrasEtiqueta(resumen: ResumenEtiqueta) {
    val c = Conjunta.colores
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when {
            resumen.gastos != Dinero.CERO -> {
                Text(conSigno(-resumen.gastos), style = MaterialTheme.typography.titleSmall, color = c.negativo)
                if (resumen.ingresos != Dinero.CERO) {
                    Text("+" + resumen.ingresos.formatear(), style = MaterialTheme.typography.bodySmall, color = c.positivo)
                }
            }
            resumen.ingresos != Dinero.CERO ->
                Text("+" + resumen.ingresos.formatear(), style = MaterialTheme.typography.titleSmall, color = c.positivo)
            resumen.invertido != Dinero.CERO -> Text(
                stringResource(R.string.movimientos_etiqueta_a_la_cartera, resumen.invertido.formatear()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Una etiqueta abierta: lo que suma en la [vista] y sus movimientos por día, que se tocan para ver su detalle. Desde
 * aquí se renombra (en todos sus movimientos, de todas las vistas, con la opción de deshacerlo), se borra y se abre el
 * buscador filtrando por ella. [nombre] es cómo se llamaba al abrirla, para la cabecera mientras se calcula;
 * [alRenombrar] recibe el nombre nuevo (o el de antes, al deshacer) para seguir en la misma etiqueta.
 */
@Composable
internal fun PantallaEtiqueta(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    clave: String,
    nombre: String,
    alRenombrar: (String) -> Unit,
    alBorrar: (Lote?) -> Unit,
    alBuscar: () -> Unit,
    alVolver: () -> Unit,
) {
    val volverA = conAlmohadilla(nombre)
    ConDetalle(app, volverA = volverA, modifier = modifier) { alTocar ->
        BackHandler(onBack = alVolver)
        val repo = app.movimientos
        val notas = app.notas
        val calculo = LocalCalculo.current
        val flujo = remember(repo, notas, vista, clave, calculo) {
            combine(repo.movimientosAnotados, repo.cuentas, notas.anotaciones) { movimientos, cuentas, anotaciones ->
                calcularEtiqueta(clave, movimientos, cuentas, vista, anotaciones)
            }.flowOn(calculo)
        }
        val leido by flujo.collectAsStateWithLifecycle(null)
        // Lo calculado para otra vista u otra etiqueta no se enseña como si fuera de esta.
        val etiqueta = leido?.takeIf { it.vista == vista && it.clave == clave }
        val nombreVista = nombresVista { app.preferencias.nombre(it) }.getValue(vista)
        var renombrando by rememberSaveable { mutableStateOf(false) }
        var borrando by rememberSaveable { mutableStateOf(false) }
        // El último renombrado, para deshacerlo.
        var renombrada by remember { mutableStateOf<Lote?>(null) }
        val resumen = etiqueta?.resumen
        val titulo = resumen?.etiqueta ?: nombre

        Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            BotonVolver(stringResource(R.string.movimientos_etiquetas), alVolver, Modifier.padding(horizontal = Espacio.l))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = Espacio.l, end = Espacio.l, bottom = Espacio.l),
                verticalArrangement = Arrangement.spacedBy(Espacio.l),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                        IconoCirculo(R.drawable.ic_almohadilla, MaterialTheme.colorScheme.primary, tamano = 48.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(titulo, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                            val desde = resumen?.desde
                            val hasta = resumen?.hasta
                            TextoSuave(
                                if (desde != null && hasta != null) {
                                    stringResource(R.string.movimientos_filtrados_periodo, periodoDe(desde, hasta), nombreVista)
                                } else {
                                    stringResource(R.string.movimientos_filtrados_periodo, stringResource(R.string.movimientos_etiqueta_sin_movimientos), nombreVista)
                                },
                            )
                        }
                    }
                }
                when {
                    etiqueta == null -> item { Cargando() }
                    resumen == null -> item { TextoSuave(stringResource(R.string.movimientos_etiqueta_ya_no_esta)) }
                    else -> {
                        item { TotalEtiqueta(resumen) }
                        item { AccionesEtiqueta(alRenombrar = { renombrando = true }, alBorrar = { borrando = true }, alBuscar = alBuscar) }
                        items(etiqueta.porDia, key = { it.first.toString() }) { (fecha, movimientos) ->
                            DiaDeMovimientos(fecha, movimientos, etiqueta.cuentasPorId, etiqueta.anotaciones, alTocar)
                        }
                        // Que el aviso de deshacer no tape el último movimiento.
                        if (renombrada != null) item { Spacer(Modifier.height(Espacio.xxl * 2)) }
                    }
                }
            }
        }
            renombrada?.let { lote ->
                AvisoLote(
                    lote = lote,
                    alDeshacer = {
                        renombrada = null
                        app.ambito.launch {
                            notas.deshacer(lote)
                            lote.anterior?.let { withContext(Dispatchers.Main) { alRenombrar(it) } }
                        }
                    },
                    alCerrar = { renombrada = null },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        if (renombrando && resumen != null && etiqueta != null) {
            HojaRenombrar(
                actual = resumen.etiqueta,
                enTodas = etiqueta.enTodas,
                existe = { escrita -> etiqueta.anotaciones.forma(Etiquetas.clave(escrita))?.takeIf { Etiquetas.clave(it) != clave } },
                alCerrar = { renombrando = false },
                alGuardar = { nueva ->
                    renombrando = false
                    app.ambito.launch {
                        val lote = notas.renombrar(clave, nueva)
                        withContext(Dispatchers.Main) {
                            if (lote != null) {
                                renombrada = lote
                                alRenombrar(lote.etiqueta)
                            }
                        }
                    }
                },
            )
        }
        if (borrando && resumen != null && etiqueta != null) {
            AlertDialog(
                onDismissRequest = { borrando = false },
                title = { Text(stringResource(R.string.movimientos_etiqueta_borrar_titulo, conAlmohadilla(resumen.etiqueta))) },
                text = { Text(pluralStringResource(R.plurals.movimientos_etiqueta_borrar_texto, etiqueta.enTodas, etiqueta.enTodas)) },
                confirmButton = {
                    TextButton(onClick = {
                        borrando = false
                        app.ambito.launch {
                            val lote = notas.borrarEtiqueta(clave)
                            withContext(Dispatchers.Main) { alBorrar(lote) }
                        }
                    }) { Text(stringResource(R.string.borrar)) }
                },
                dismissButton = { TextButton(onClick = { borrando = false }) { Text(stringResource(R.string.cancelar)) } },
            )
        }
    }
}

/**
 * Lo que suma la etiqueta, con la cifra que se busca grande y sola: lo gastado (o lo ingresado, si no hay gastos).
 * Debajo, lo ingresado, lo que pasó a la cartera y el neto, cada uno solo si dice algo.
 */
@Composable
private fun TotalEtiqueta(r: ResumenEtiqueta) {
    val c = Conjunta.colores
    val soloEntradas = r.gastos == Dinero.CERO && r.ingresos != Dinero.CERO
    Tarjeta(separacion = Espacio.s) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Text(
                pluralStringResource(R.plurals.movimientos_cantidad, r.cantidad, r.cantidad),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (soloEntradas) "+" + r.ingresos.formatear() else conSigno(-r.gastos),
                style = MaterialTheme.typography.headlineMedium,
                color = when {
                    soloEntradas -> c.positivo
                    r.gastos == Dinero.CERO -> MaterialTheme.colorScheme.onSurface
                    else -> c.negativo
                },
            )
            Text(
                stringResource(if (soloEntradas) R.string.movimientos_etiqueta_ingresado else R.string.movimientos_etiqueta_gastado),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val conDesglose = (!soloEntradas && r.ingresos != Dinero.CERO) || r.invertido != Dinero.CERO
        if (conDesglose) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            if (!soloEntradas && r.ingresos != Dinero.CERO) {
                FilaDato(stringResource(R.string.movimientos_etiqueta_ingresado), "+" + r.ingresos.formatear(), color = c.positivo)
            }
            if (r.invertido != Dinero.CERO) {
                FilaDato(stringResource(R.string.movimientos_etiqueta_invertido), r.invertido.formatear())
            }
            if (!soloEntradas && r.ingresos != Dinero.CERO) {
                FilaDato(
                    stringResource(R.string.movimientos_etiqueta_neto),
                    conSigno(r.neto),
                    color = colorImporte(r.neto) ?: Color.Unspecified,
                    destacada = true,
                )
            }
        }
    }
}

/** Renombrar, borrar y abrir el buscador con la etiqueta. */
@Composable
private fun AccionesEtiqueta(alRenombrar: () -> Unit, alBorrar: () -> Unit, alBuscar: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        BotonTexto(R.drawable.ic_editar, stringResource(R.string.movimientos_etiqueta_renombrar), alRenombrar)
        BotonTexto(R.drawable.ic_papelera, stringResource(R.string.borrar), alBorrar)
        BotonTexto(R.drawable.ic_buscar, stringResource(R.string.movimientos_etiqueta_buscador), alBuscar)
    }
}

@Composable
private fun BotonTexto(@DrawableRes icono: Int, texto: String, alPulsar: () -> Unit) {
    TextButton(onClick = alPulsar) {
        Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.s), maxLines = 1)
    }
}

/**
 * La hoja para renombrar una etiqueta en todos sus movimientos ([enTodas]): el campo arriba, con el teclado abierto y
 * el nombre de ahora para cambiarlo. Si el nombre nuevo es otra etiqueta que ya existe ([existe] da cómo se escribe),
 * avisa de que se juntarán en una. Se puede deshacer después.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HojaRenombrar(
    actual: String,
    enTodas: Int,
    existe: (String) -> String?,
    alCerrar: () -> Unit,
    alGuardar: (String) -> Unit,
) {
    var texto by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(actual, selection = TextRange(0, actual.length)))
    }
    val limpia = Etiquetas.limpiar(texto.text)
    val otra = limpia?.let(existe)
    val vale = limpia != null && limpia != actual
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    ModalBottomSheet(onDismissRequest = alCerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Espacio.l).padding(bottom = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            CabeceraPagina(stringResource(R.string.movimientos_etiqueta_renombrar_titulo, conAlmohadilla(actual)), alVolver = null)
            OutlinedTextField(
                value = texto,
                onValueChange = { if (Etiquetas.largo(it.text.trimStart().trimStart('#')) <= Etiquetas.LARGO_MAXIMO) texto = it },
                label = { Text(stringResource(R.string.movimientos_etiqueta_nombre)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_almohadilla), contentDescription = null) },
                singleLine = true,
                supportingText = {
                    Text(
                        if (otra != null) {
                            stringResource(R.string.movimientos_etiqueta_se_juntan, conAlmohadilla(otra))
                        } else {
                            pluralStringResource(R.plurals.movimientos_etiqueta_renombrar_texto, enTodas, enTodas)
                        },
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (vale) limpia?.let(alGuardar) }),
                modifier = Modifier.fillMaxWidth().focusRequester(foco),
            )
            Button(onClick = { limpia?.let(alGuardar) }, enabled = vale, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.movimientos_etiqueta_renombrar))
            }
        }
    }
}
