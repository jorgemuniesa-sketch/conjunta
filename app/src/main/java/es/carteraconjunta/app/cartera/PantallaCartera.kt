package es.carteraconjunta.app.cartera

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.DatosDePartida
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Fondos con su último precio, planes (también los detectados), participaciones de partida, compras deducidas e
 * importación opcional del CSV de Trade Republic.
 */
@Composable
fun PantallaCartera(app: AppConjunta, modifier: Modifier = Modifier) {
    val repo = app.cartera
    val calculo = LocalCalculo.current
    val fondos by repo.fondos.collectAsStateWithLifecycle(emptyList())
    val todosLosPlanes by repo.planes.collectAsStateWithLifecycle(emptyList())
    val partidas by repo.participaciones.collectAsStateWithLifecycle(emptyList())
    // Los precios son miles de filas: convertirlas y buscar el último de cada ETF se hace fuera del hilo de la pantalla.
    // null mientras llega la primera lectura, para no decir «sin precio» de un ETF antes de saberlo.
    val estadoPreciosFlujo = remember(app, calculo) {
        combine(repo.fondos, app.panel.precios) { deFondos, dePrecios ->
            EstadoPrecios.de(deFondos.map { it.isin }, dePrecios, Instant.now())
        }.flowOn(calculo)
    }
    val estadoPrecios by estadoPreciosFlujo.collectAsStateWithLifecycle(null)
    // Lo mismo con las compras y las fotos diarias: sus filas se convierten fuera del hilo de la pantalla.
    val comprasFlujo = remember(app, calculo) { app.panel.compras.flowOn(calculo) }
    val compras by comprasFlujo.collectAsStateWithLifecycle(emptyList())
    val importaciones by app.db.cartera().importaciones().collectAsStateWithLifecycle(emptyList())
    val fotosFlujo = remember(app, calculo) { app.panel.fotos.flowOn(calculo) }
    val fotos by fotosFlujo.collectAsStateWithLifecycle(emptyList())
    val detectados = todosLosPlanes.filter { it.origen == OrigenPlan.DETECTADO && it.isin == null }
    val planes = todosLosPlanes - detectados.toSet()
    var lecturaPrecios by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(estadoPrecios) {
        lecturaPrecios = app.db.cartera().ultimaEjecucion(PasadaPrecios.TIPO)?.let { e ->
            app.getString(R.string.cartera_lectura_precios, MOMENTO.format(Instant.ofEpochMilli(e.startedAt)), e.note.orEmpty())
        }
    }
    val alcance = rememberCoroutineScope()
    val nombre = { p: Persona -> app.preferencias.nombre(p) }

    var editandoFondo by remember { mutableStateOf<Fondo?>(null) }
    var nuevoFondo by remember { mutableStateOf(false) }
    var editandoPlan by remember { mutableStateOf<Plan?>(null) }
    var nuevoPlan by remember { mutableStateOf(false) }
    var editandoPartida by remember { mutableStateOf<Participaciones?>(null) }
    var nuevaPartida by remember { mutableStateOf(false) }
    var precioDe by remember { mutableStateOf<Fondo?>(null) }
    var etfDePlan by remember { mutableStateOf<Plan?>(null) }
    var etfDeCompra by remember { mutableStateOf<Compra?>(null) }
    var importando by remember { mutableStateOf(false) }
    // Lo que rodea al selector de archivos se conserva aunque Android vuelva a crear la pantalla mientras el selector
    // está encima (al girar el móvil, por ejemplo): sin la persona elegida, la importación no hacía nada al volver; sin
    // el diálogo de los datos de partida, tampoco; y el aviso con el resultado no se pierde.
    var aviso by rememberSaveable { mutableStateOf<String?>(null) }
    var eligiendoPersonaCsv by rememberSaveable { mutableStateOf(false) }
    var personaCsv by rememberSaveable { mutableStateOf<Persona?>(null) }
    var pegandoPartida by rememberSaveable { mutableStateOf(false) }
    val contexto = LocalContext.current
    val selectorCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val persona = personaCsv
        if (uri == null || persona == null) return@rememberLauncherForActivityResult
        importando = true
        alcance.launch {
            aviso = importarCsv(app, contexto, uri, persona)
            importando = false
        }
    }
    val textoFondoEnUso = stringResource(R.string.cartera_fondo_en_uso)
    val nombreFondo = { isin: String? -> fondos.firstOrNull { it.isin == isin }?.nombre ?: isin.orEmpty() }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l, vertical = Espacio.m),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        AportadoVsValor(fotos, remember { AppConjunta.hoyMadridFecha() })

        Bloque(stringResource(R.string.cartera_fondos), R.drawable.ic_cat_inversion, stringResource(R.string.anadir), { nuevoFondo = true }) {
            if (fondos.isEmpty()) Vacio(stringResource(R.string.cartera_sin_fondos))
            fondos.forEachIndexed { i, f ->
                val estado = estadoPrecios?.get(f.isin)
                val ultimo = estado?.ultimo
                val textoPrecio = when {
                    // Aún se están leyendo los precios: no se dice «sin precio» antes de saberlo.
                    estadoPrecios == null -> "…"
                    ultimo == null -> stringResource(R.string.cartera_sin_precio)
                    else -> stringResource(R.string.cartera_ultimo_precio, Decimales.formatear(ultimo.precio), Fechas.corta(ultimo.fecha))
                }
                if (i > 0) Separador()
                Fila(
                    titulo = f.nombre,
                    detalle = listOfNotNull(f.isin, f.ticker, f.ter?.let { Decimales.formatear(it) + " % TER" }).joinToString(" · ") +
                        "\n" + textoPrecio,
                    alTocar = { editandoFondo = f },
                    aviso = stringResource(R.string.cartera_precio_antiguo).takeIf { estado?.antiguo == true },
                    accion = stringResource(R.string.cartera_precio_a_mano) to { precioDe = f },
                )
            }
            lecturaPrecios?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        PlanesDetectados(
            planes = detectados,
            nombre = nombre,
            alElegirEtf = { if (fondos.isEmpty()) aviso = textoFondoPrimero(app) else etfDePlan = it },
            alDescartar = { p ->
                app.ambito.launch {
                    app.inversiones.descartarPlan(p.id)
                    app.alCambiarMovimientos()
                }
            },
        )

        Bloque(
            stringResource(R.string.cartera_planes),
            R.drawable.ic_calendario,
            stringResource(R.string.anadir),
            { if (fondos.isEmpty()) aviso = textoFondoPrimero(app) else nuevoPlan = true },
        ) {
            if (planes.isEmpty()) Vacio(stringResource(R.string.cartera_sin_planes))
            planes.forEachIndexed { i, p ->
                if (i > 0) Separador()
                val cuando = buildString {
                    append(p.importe.formatear()).append(" ").append(es.carteraconjunta.core.cartera.FormularioPlan.cuando(p.diaSemana))
                    append(" desde el ").append(Fechas.corta(p.inicio))
                    p.fin?.let { append(" hasta el ").append(Fechas.corta(it)) }
                }
                Fila(
                    titulo = "${nombre(p.persona)} · ${p.isin?.let(nombreFondo) ?: stringResource(R.string.cartera_sin_etf)}",
                    detalle = cuando,
                    alTocar = { editandoPlan = p },
                )
            }
        }

        Bloque(
            stringResource(R.string.cartera_partida),
            R.drawable.ic_persona,
            stringResource(R.string.anadir),
            { if (fondos.isEmpty()) aviso = textoFondoPrimero(app) else nuevaPartida = true },
        ) {
            Text(
                stringResource(R.string.cartera_partida_ayuda),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { pegandoPartida = true }) { Text(stringResource(R.string.cartera_partida_importar)) }
            partidas.forEach { h ->
                Separador()
                Fila(
                    titulo = "${nombre(h.persona)} · ${nombreFondo(h.isin)}",
                    detalle = "${Decimales.formatear(h.participaciones)} part. a ${Decimales.formatear(h.precioMedio)} € · ${Fechas.corta(h.aFecha)}",
                    alTocar = { editandoPartida = h },
                )
            }
        }

        ComprasDeducidas(
            compras = compras,
            nombre = nombre,
            nombreFondo = { nombreFondo(it) },
            alAsignar = { if (fondos.isEmpty()) aviso = textoFondoPrimero(app) else etfDeCompra = it },
        )

        Bloque(
            stringResource(R.string.cartera_csv),
            R.drawable.ic_archivo,
            stringResource(if (importando) R.string.cartera_csv_importando else R.string.cartera_csv_importar),
            { if (!importando) eligiendoPersonaCsv = true },
        ) {
            Text(stringResource(R.string.cartera_csv_ayuda), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            importaciones.forEach { i ->
                val quien = runCatching { nombre(Persona.deId(i.person)) }.getOrDefault(i.person)
                Text(
                    stringResource(R.string.cartera_csv_importacion, i.filename, quien, i.rows),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    precioDe?.let { f ->
        DialogoPrecioManual(f, AppConjunta.hoyMadridFecha(), alCerrar = { precioDe = null }) { precio ->
            precioDe = null
            app.ambito.launch {
                app.precios.guardar(listOf(precio))
                Inversiones.recalcular(app)
            }
        }
    }

    etfDePlan?.let { p ->
        DialogoElegirEtf(stringResource(R.string.cartera_elegir_etf_titulo), fondos, alCerrar = { etfDePlan = null }) { f ->
            etfDePlan = null
            app.ambito.launch {
                app.inversiones.aceptarPlan(p.id, f.isin)
                app.alCambiarMovimientos()
            }
        }
    }

    etfDeCompra?.let { c ->
        DialogoElegirEtf(stringResource(R.string.cartera_asignar_titulo, Fechas.corta(c.fecha)), fondos, alCerrar = { etfDeCompra = null }) { f ->
            etfDeCompra = null
            app.ambito.launch {
                app.inversiones.asignarCompra(c.persona, c.movimientoId, f.isin)
                Inversiones.recalcular(app)
            }
        }
    }

    if (eligiendoPersonaCsv) {
        DialogoPersonaCsv(nombre, alCerrar = { eligiendoPersonaCsv = false }) { p ->
            eligiendoPersonaCsv = false
            personaCsv = p
            selectorCsv.launch(TIPOS_CSV)
        }
    }

    if (nuevoFondo || editandoFondo != null) {
        DialogoFondo(
            inicial = editandoFondo,
            alCerrar = { nuevoFondo = false; editandoFondo = null },
            alGuardar = { f -> alcance.launch { repo.guardarFondo(f) }; nuevoFondo = false; editandoFondo = null },
            alBorrar = editandoFondo?.let { f ->
                {
                    alcance.launch { if (!repo.borrarFondo(f.isin)) aviso = textoFondoEnUso }
                    editandoFondo = null
                }
            },
        )
    }

    if (nuevoPlan || editandoPlan != null) {
        DialogoPlan(
            inicial = editandoPlan,
            fondos = fondos,
            nombre = nombre,
            hoy = AppConjunta.hoyMadridFecha(),
            alCerrar = { nuevoPlan = false; editandoPlan = null },
            alGuardar = { p -> app.ambito.launch { repo.guardarPlan(p); app.alCambiarMovimientos() }; nuevoPlan = false; editandoPlan = null },
            alBorrar = editandoPlan?.let { p -> { app.ambito.launch { repo.borrarPlan(p.id); app.alCambiarMovimientos() }; editandoPlan = null } },
        )
    }

    if (nuevaPartida || editandoPartida != null) {
        DialogoPartida(
            inicial = editandoPartida,
            fondos = fondos,
            nombre = nombre,
            alCerrar = { nuevaPartida = false; editandoPartida = null },
            alGuardar = { h -> app.ambito.launch { repo.guardarParticipaciones(h); app.alCambiarMovimientos() }; nuevaPartida = false; editandoPartida = null },
            alBorrar = editandoPartida?.let { h ->
                { app.ambito.launch { repo.borrarParticipaciones(h.persona, h.isin); app.alCambiarMovimientos() }; editandoPartida = null }
            },
        )
    }

    if (pegandoPartida) {
        DialogoDatosDePartida(
            yo = app.preferencias.yo,
            isinConocidos = fondos.mapTo(HashSet()) { it.isin },
            alCerrar = { pegandoPartida = false },
        ) { datos ->
            pegandoPartida = false
            app.ambito.launch { guardarPartida(app, datos) }
            aviso = app.getString(R.string.cartera_partida_importado, datos.fondos.size, datos.participaciones.size)
        }
    }

    aviso?.let { Aviso(it) { aviso = null } }
}

private fun textoFondoPrimero(app: AppConjunta) = app.getString(R.string.cartera_fondo_primero)

private val MOMENTO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Europe/Madrid"))

/**
 * Importa el CSV elegido y, si va bien, recalcula categorías y compras. Devuelve el texto para el usuario: el
 * resumen o el motivo del error, que nunca lleva datos de las filas.
 */
private suspend fun importarCsv(app: AppConjunta, contexto: Context, uri: Uri, persona: Persona): String {
    val archivo = withContext(Dispatchers.IO) { leerArchivo(contexto, uri) }
        ?: return app.getString(R.string.cartera_csv_ilegible)
    // El archivo de datos de partida también vale aquí: es el botón que cualquiera prueba primero con un CSV.
    if (DatosDePartida.loParece(archivo.second)) return importarPartida(app, archivo.second, persona)
    val resumen = try {
        withContext(Dispatchers.IO) { app.importadorCsv.importar(archivo.second, persona, archivo.first) }
    } catch (e: IllegalArgumentException) {
        // Los mensajes del lector del CSV no llevan datos de las filas.
        return app.getString(R.string.cartera_csv_error, e.message.orEmpty())
    } catch (e: RuntimeException) {
        // Cualquier otro fallo: solo el tipo, por si su mensaje llevara datos.
        return app.getString(R.string.cartera_csv_error, e.javaClass.simpleName)
    }
    app.ambito.launch { app.alCambiarMovimientos() }
    return app.getString(R.string.cartera_csv_hecho) + "\n\n" + app.getString(
        R.string.cartera_csv_resumen,
        resumen.nuevas, resumen.repetidas, resumen.ignoradas, resumen.etf,
        resumen.asOf?.let(Fechas::corta) ?: app.getString(R.string.cartera_csv_sin_fecha),
        resumen.movimientosCompletados,
    )
}

/**
 * Importa unos datos de partida que llegan por el botón del CSV. «yo» es la persona elegida para el CSV. Devuelve el
 * texto para el usuario: lo importado o qué líneas no valen (los motivos no llevan los datos de la línea).
 */
private suspend fun importarPartida(app: AppConjunta, texto: String, persona: Persona): String {
    val conocidos = app.db.cartera().fondos().mapTo(HashSet()) { it.isin }
    return when (val lectura = DatosDePartida.leer(texto, persona, conocidos)) {
        is DatosDePartida.Lectura.Valida -> {
            guardarPartida(app, lectura.datos)
            app.getString(R.string.cartera_partida_importado, lectura.datos.fondos.size, lectura.datos.participaciones.size)
        }
        is DatosDePartida.Lectura.Errores -> app.getString(R.string.cartera_partida_importar_error) + "\n\n" +
            lectura.porLinea.take(MAXIMO_ERRORES).joinToString("\n") { (linea, motivo) ->
                if (linea > 0) app.getString(R.string.cartera_partida_importar_linea, linea, motivo) else motivo
            }
    }
}

/** Guarda los datos de partida ya validados y recalcula. Primero los ETF: las participaciones son de uno que existe. */
private suspend fun guardarPartida(app: AppConjunta, datos: DatosDePartida.Leidos) {
    datos.fondos.forEach { app.cartera.guardarFondo(it) }
    datos.participaciones.forEach { app.cartera.guardarParticipaciones(it) }
    app.alCambiarMovimientos()
}

private const val MAXIMO_ERRORES = 6

/** Una sección de la pestaña en su tarjeta, con icono y una acción (añadir, importar) arriba a la derecha. */
@Composable
private fun Bloque(titulo: String, @DrawableRes icono: Int, accion: String, alAccion: () -> Unit, contenido: @Composable () -> Unit) {
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(titulo, icono = icono, accion = {
            TextButton(onClick = alAccion) {
                Icon(painterResource(R.drawable.ic_anadir), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(accion, Modifier.padding(start = Espacio.xs))
            }
        })
        contenido()
    }
}

@Composable
internal fun Separador() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

@Composable
private fun Fila(
    titulo: String,
    detalle: String,
    alTocar: () -> Unit,
    aviso: String? = null,
    accion: Pair<String, () -> Unit>? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = alTocar)
            .heightIn(min = 48.dp)
            .padding(vertical = Espacio.s, horizontal = Espacio.xs),
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Text(titulo, style = MaterialTheme.typography.titleSmall)
        Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        aviso?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        accion?.let { (texto, alPulsar) -> TextButton(onClick = alPulsar) { Text(texto) } }
    }
}

@Composable
private fun Vacio(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Aviso(texto: String, alCerrar: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = alCerrar,
        text = { Text(texto) },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.aceptar)) } },
    )
}
