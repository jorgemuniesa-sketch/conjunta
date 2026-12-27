package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.HojaInferior
import es.carteraconjunta.app.ui.componentes.Raya
import androidx.annotation.DrawableRes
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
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
        Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Espacio.margen)) {
            CabeceraInterior(stringResource(R.string.movimientos_volver), alVolver, stringResource(R.string.movimientos_etiquetas))
            SelectorVista(vista, nombres, alCambiarVista)
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.l, bottom = Espacio.xxl * 3),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            when {
                etiquetas == null -> item(key = "cargando") { Cargando() }
                etiquetas.resumenes.isEmpty() -> item(key = "vacio") {
                    EstadoVacio(
                        stringResource(R.string.movimientos_etiquetas_vacio_titulo),
                        stringResource(R.string.movimientos_etiquetas_vacio_texto),
                        accion = stringResource(R.string.movimientos_etiquetas_vacio_accion) to alBuscar,
                    )
                }
                else -> {
                    item(key = "titulo") { TextoSuave(stringResource(R.string.movimientos_etiquetas_descripcion)) }
                    item(key = "lista") {
                        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
                            Raya()
                            etiquetas.resumenes.forEach { resumen -> FilaEtiqueta(resumen) { alAbrir(resumen) } }
                        }
                    }
                    item(key = "pie") { PieEtiquetas(alBuscar) }
                }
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
        BotonTexto(onClick = alBuscar, modifier = Modifier.offset(x = -Espacio.s).heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_buscar), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.movimientos_etiquetas_vacio_accion), Modifier.padding(start = Espacio.s))
        }
    }
}

/** Una etiqueta en la lista: su nombre, cuántos movimientos y de cuándo, y lo gastado (o lo ingresado, o lo invertido). */
@Composable
private fun FilaEtiqueta(resumen: ResumenEtiqueta, alTocar: () -> Unit) {
    val desde = resumen.desde
    val hasta = resumen.hasta
    val gastos = resumen.gastos != Dinero.CERO
    val ingresos = resumen.ingresos != Dinero.CERO
    FilaLibro(
        titulo = conAlmohadilla(resumen.etiqueta),
        importe = when {
            gastos -> conSigno(-resumen.gastos)
            ingresos -> "+" + resumen.ingresos.formatear()
            resumen.invertido != Dinero.CERO -> resumen.invertido.formatear()
            else -> null
        },
        detalle = if (desde != null && hasta != null) {
            pluralStringResource(R.plurals.movimientos_etiqueta_resumen, resumen.cantidad, resumen.cantidad, periodoDe(desde, hasta, AppConjunta.hoyMadridFecha().year))
        } else {
            stringResource(R.string.movimientos_etiqueta_sin_movimientos)
        },
        nota = when {
            gastos && ingresos -> "+" + resumen.ingresos.formatear()
            !gastos && !ingresos && resumen.invertido != Dinero.CERO -> stringResource(R.string.movimientos_etiqueta_invertido)
            else -> null
        },
        apagado = !gastos && !ingresos,
        accion = stringResource(R.string.movimientos_ver_etiqueta),
        alTocar = alTocar,
    )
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
    alCambiarVista: (Vista) -> Unit,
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
        var renombrando by rememberSaveable { mutableStateOf(false) }
        var borrando by rememberSaveable { mutableStateOf(false) }
        // El último renombrado, para deshacerlo.
        var renombrada by remember { mutableStateOf<Lote?>(null) }
        val resumen = etiqueta?.resumen
        val titulo = resumen?.etiqueta ?: nombre

        Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = Espacio.margen)) {
                CabeceraInterior(stringResource(R.string.movimientos_etiquetas), alVolver, conAlmohadilla(titulo))
                SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, alCambiarVista)
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.s, bottom = Espacio.xl),
                verticalArrangement = Arrangement.spacedBy(Espacio.l),
            ) {
                when {
                    etiqueta == null -> item(key = "cargando") { Cargando() }
                    resumen == null -> item(key = "ya-no") { TextoSuave(stringResource(R.string.movimientos_etiqueta_ya_no_esta)) }
                    else -> {
                        item(key = "total") { TotalEtiqueta(resumen) }
                        item(key = "acciones") { AccionesEtiqueta(alRenombrar = { renombrando = true }, alBorrar = { borrando = true }, alBuscar = alBuscar) }
                        val sabido = LoSabido(etiqueta = clave, unaCuenta = unaSolaCuenta(etiqueta.cuentasPorId.values, vista))
                        items(etiqueta.porDia, key = { it.first.toString() }, contentType = { "dia" }) { (fecha, movimientos) ->
                            DiaDeMovimientos(fecha, movimientos, etiqueta.cuentasPorId, etiqueta.anotaciones, alTocar, sabido)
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

        if (renombrando && resumen != null) {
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
        if (borrando && resumen != null) {
            val haptico = LocalHapticFeedback.current
            DialogoConfirmar(
                titulo = stringResource(R.string.movimientos_etiqueta_borrar_titulo, conAlmohadilla(resumen.etiqueta)),
                texto = pluralStringResource(R.plurals.movimientos_etiqueta_borrar_texto, etiqueta.enTodas, etiqueta.enTodas),
                confirmar = stringResource(R.string.borrar),
                alConfirmar = {
                    haptico.performHapticFeedback(HapticFeedbackType.Confirm)
                    borrando = false
                    app.ambito.launch {
                        val lote = notas.borrarEtiqueta(clave)
                        withContext(Dispatchers.Main) { alBorrar(lote) }
                    }
                },
                cancelar = stringResource(R.string.cancelar),
                alCancelar = { borrando = false },
                destructivo = true,
            )
        }
    }
}

/**
 * Lo que suma la etiqueta en una frase: lo gastado (o lo ingresado, o lo invertido, si no hay gastos), en cuántos movimientos
 * y de cuándo. Debajo, lo ingresado, lo que pasó a la cartera y el neto, cada uno solo si dice algo.
 */
@Composable
private fun TotalEtiqueta(r: ResumenEtiqueta) {
    val desde = r.desde
    val hasta = r.hasta
    if (desde == null || hasta == null) {
        TextoSuave(stringResource(R.string.movimientos_etiqueta_sin_movimientos))
        return
    }
    val conGastos = r.gastos != Dinero.CERO
    val conIngresos = conGastos && r.ingresos != Dinero.CERO
    val soloInvertido = !conGastos && r.ingresos == Dinero.CERO && r.invertido != Dinero.CERO
    val cuantos = cuantosMovimientos(r.cantidad)
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
        FraseDeCifra(
            when {
                soloInvertido -> stringResource(R.string.etiqueta_se_ha_invertido, r.invertido.formatear(), cuantos)
                !conGastos && r.ingresos != Dinero.CERO -> stringResource(R.string.etiqueta_de_ingresos, r.ingresos.formatear(), cuantos)
                else -> stringResource(R.string.etiqueta_se_ha_gastado, r.gastos.formatear(), cuantos)
            },
            notas = listOf(periodoDe(desde, hasta)),
        )
        if (conIngresos || (r.invertido != Dinero.CERO && !soloInvertido)) {
            Tarjeta(relleno = 0.dp, separacion = 0.dp) {
                Raya()
                if (r.invertido != Dinero.CERO) FilaLibro(stringResource(R.string.movimientos_etiqueta_invertido), r.invertido.formatear(), apagado = true)
                if (conIngresos) {
                    FilaLibro(stringResource(R.string.movimientos_etiqueta_ingresado), "+" + r.ingresos.formatear())
                    FilaLibro(stringResource(R.string.movimientos_etiqueta_neto), conSigno(r.neto), total = true)
                }
            }
        }
    }
}

/** Renombrar, borrar y abrir el buscador con la etiqueta. */
@Composable
private fun AccionesEtiqueta(alRenombrar: () -> Unit, alBorrar: () -> Unit, alBuscar: () -> Unit) {
    Row(Modifier.fillMaxWidth().offset(x = -Espacio.s), horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        BotonTexto(R.drawable.ic_editar, stringResource(R.string.movimientos_etiqueta_renombrar), alRenombrar)
        BotonTexto(R.drawable.ic_papelera, stringResource(R.string.borrar), alBorrar)
        BotonTexto(R.drawable.ic_buscar, stringResource(R.string.movimientos_etiqueta_buscador), alBuscar)
    }
}

@Composable
private fun BotonTexto(@DrawableRes icono: Int, texto: String, alPulsar: () -> Unit) {
    BotonTexto(onClick = alPulsar, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.s), maxLines = 1)
    }
}

/**
 * La hoja para renombrar una etiqueta en todos sus movimientos ([enTodas]): el campo arriba, con el teclado abierto y
 * el nombre de ahora para cambiarlo. Si el nombre nuevo es otra etiqueta que ya existe ([existe] da cómo se escribe),
 * avisa de que se juntarán en una. Se puede deshacer después.
 */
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
    HojaInferior(alCerrar = alCerrar) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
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
            Boton(onClick = { limpia?.let(alGuardar) }, enabled = vale, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.movimientos_etiqueta_renombrar))
            }
        }
    }
}
