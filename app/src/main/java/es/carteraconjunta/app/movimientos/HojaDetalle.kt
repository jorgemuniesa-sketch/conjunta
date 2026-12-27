package es.carteraconjunta.app.movimientos

import androidx.compose.runtime.produceState
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.core.inversiones.MotivoEtf
import es.carteraconjunta.app.cartera.textoMotivoEtf
import es.carteraconjunta.app.cartera.motivoDeCompra
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.clickable
import es.carteraconjunta.core.categorias.BizumRecibido
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.Concepto
import es.carteraconjunta.core.categorias.NombreComercio
import es.carteraconjunta.core.notificaciones.Capturada
import es.carteraconjunta.core.notificaciones.ConceptoDeNotificacion
import es.carteraconjunta.app.notificaciones.FormatoNotificaciones
import es.carteraconjunta.app.notificaciones.notificaciones
import es.carteraconjunta.app.notificaciones.recordarEnEspera
import es.carteraconjunta.app.ui.componentes.AvisarInterior
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.app.ui.componentes.nombresVista
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.text.font.FontWeight
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.HojaInferior
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.esOscuro
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.DatosDelBanco
import es.carteraconjunta.app.bancos.hayDatosDelBanco
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.categorias.Motivo
import es.carteraconjunta.core.modelo.ReglaCategoria
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.etiquetas.IdMovimiento
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.GrupoCategoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Plan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/*
 * El detalle de un movimiento: una hoja que sube desde abajo, para llegar a todo con una mano. Sirve igual en la lista
 * del mes, en el buscador y en las listas a las que lleva el análisis: basta envolver la lista en [ConDetalle].
 */

private const val SEPARADOR = "\u0000"

/**
 * Envuelve una lista de movimientos para que tocar uno abra su detalle y, desde él, la pantalla de crear una regla con
 * su comercio. [contenido] recibe lo que hay que llamar al tocar un movimiento. Mientras se crea la regla, la lista deja
 * de pintarse pero conserva su estado (el sitio, los filtros), y [volverA] es el nombre con el que se vuelve a ella.
 * [modifier] es el de la pantalla: lo usa la de la regla; la lista lo recibe por su cuenta.
 */
@Composable
fun ConDetalle(
    app: AppConjunta,
    volverA: String,
    modifier: Modifier = Modifier,
    contenido: @Composable (alTocar: (Movimiento) -> Unit) -> Unit,
) {
    var abierto by rememberSaveable { mutableStateOf<String?>(null) }
    var regla by rememberSaveable(stateSaver = GuardaBorrador) { mutableStateOf<BorradorRegla?>(null) }
    val estados = rememberSaveableStateHolder()
    val borrador = regla

    if (borrador != null) {
        // Es una pantalla interior: la cabecera de la pestaña se aparta, como en las demás (abierta desde la lista del
        // mes, salía «Movimientos» encima de «‹ Movimientos»).
        AvisarInterior(true)
        PantallaRegla(app, borrador, volverA, modifier, alCerrar = { regla = null })
        return
    }
    estados.SaveableStateProvider("lista") {
        contenido { m -> abierto = m.cuentaId + SEPARADOR + m.id }
    }
    abierto?.split(SEPARADOR)?.takeIf { it.size == 2 }?.let { (cuentaId, id) ->
        HojaDetalle(
            app = app,
            cuentaId = cuentaId,
            id = id,
            alCerrar = { abierto = null },
            alCrearRegla = {
                abierto = null
                regla = it
            },
        )
    }
}

/** Lo leído de un movimiento: [detalle] es null si ya no está (lo dio de baja el banco mientras se miraba). */
private class Leido(val detalle: DetalleMovimiento?)

/**
 * Lo que enseña la hoja: el detalle o una de sus páginas para cambiar algo. [TRASPASO]: la categoría elegida para una pata
 * de un traspaso dejaría suelta la otra; se pregunta si cambiar las dos.
 */
private enum class PaginaDetalle { DETALLE, CATEGORIA, TRASPASO, NOTA, ETIQUETAS }

@Composable
private fun HojaDetalle(app: AppConjunta, cuentaId: String, id: String, alCerrar: () -> Unit, alCrearRegla: (BorradorRegla) -> Unit) {
    val repo = app.movimientos
    // Cualquier escritura en las tablas vuelve a leerlo: solo se pinta otra vez si ha cambiado algo de lo que enseña.
    val flujo = remember(repo, cuentaId, id) { repo.detalle(cuentaId, id).distinctUntilChanged().map(::Leido) }
    // Se lee aquí, en la composición de la pantalla, y no solo dentro de la hoja: la hoja se compone aparte y más tarde,
    // y un valor que llegara justo entonces desde otro hilo (pasa en las pruebas) podría quedarse sin pintar.
    val leido = flujo.collectAsStateWithLifecycle(null).value
    val notas = app.notas
    val anotaciones = remember(notas) { notas.anotaciones }.collectAsStateWithLifecycle(null).value
    val anotacion = anotaciones?.de(IdMovimiento(cuentaId, id))
    // Si la salida es una compra de ETF, por qué va a ese ETF («Por el ISIN del concepto», «Por el plan de los lunes…»).
    // Se vuelve a mirar solo si cambia la compra o el concepto, no con cada escritura en la base de datos. Es una línea
    // de explicación: si no se puede saber, no se dice, pero la hoja (y la app) siguen abiertas.
    val compra = leido?.detalle?.compra
    val concepto = leido?.detalle?.movimiento?.descripcion
    val motivoEtf = produceState<MotivoEtf?>(null, cuentaId, id, compra, concepto) {
        value = if (compra == null) {
            null
        } else {
            try {
                motivoDeCompra(app, cuentaId, id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }.value
    // La nota recién escrita se enseña ya, sin esperar a que vuelva de la base de datos: así no se ve un momento la anterior.
    var notaEscrita by remember(cuentaId, id) { mutableStateOf<String?>(null) }
    LaunchedEffect(anotacion?.nota, notaEscrita) { if (notaEscrita != null && anotacion?.nota.orEmpty() == notaEscrita) notaEscrita = null }
    // Si el concepto lo puso una notificación de Trade Republic, de cuál (viaja: el otro móvil también lo dice).
    val conceptoPuesto = es.carteraconjunta.app.notificaciones.recordarConceptoPuesto(app, cuentaId, id)
    var pagina by rememberSaveable { mutableStateOf(PaginaDetalle.DETALLE) }
    val contexto = LocalContext.current
    val textoCambiada = stringResource(R.string.movimientos_categoria_cambiada)
    val textoQuitada = stringResource(R.string.movimientos_aprendida_quitada)
    // La palabra clave que se acaba de aprender del cambio a mano, para el aviso con «Deshacer».
    var aprendida by remember(cuentaId, id) { mutableStateOf<ReglaAprendida?>(null) }
    // Tras «Pasar a regla por cuenta», la palabra genérica que ya sobra (para ofrecer quitarla) y la que se ha quitado
    // (para «Deshacer»).
    var sobrante by remember(cuentaId, id) { mutableStateOf<ReglaCategoria?>(null) }
    var quitada by remember(cuentaId, id) { mutableStateOf<ReglaCategoria?>(null) }
    val ambitoUi = rememberCoroutineScope()
    // La categoría elegida para una pata de un traspaso y las otras patas que se quedarían sueltas, mientras se pregunta.
    var elegidaId by rememberSaveable(cuentaId, id) { mutableStateOf<String?>(null) }
    var sueltas by remember(cuentaId, id) { mutableStateOf<List<PataSuelta>>(emptyList()) }
    // Las notificaciones de este móvil que pueden ser de este movimiento, si es de Trade Republic y llegó sin texto.
    val movimiento = leido?.detalle?.movimiento
    val enEspera = recordarEnEspera(
        app, cuentaId, id, sinTexto = movimiento != null && movimiento.descripcion.isBlank() && movimiento.contraparte.isNullOrBlank(),
    )

    /**
     * Pone [categoria] a mano en este movimiento y en [otras] (las otras patas de su traspaso, si se cambian todas) y
     * aprende del cambio de este: la palabra de su comercio o la regla por su cuenta, con «Deshacer».
     */
    fun cambiar(categoria: Categoria, otras: List<Pair<String, String>>) {
        aprendida = null
        ambitoUi.launch {
            // Lo que se escribe no se corta aunque se cierre la hoja.
            val nueva = withContext(NonCancellable + Dispatchers.IO) {
                repo.ponerManual(listOf(cuentaId to id) + otras, categoria)
                repo.aprender(cuentaId, id, categoria)
            }
            app.ambito.launch { app.alCambiarMovimientos() }
            withContext(Dispatchers.Main) {
                if (nueva == null) Toast.makeText(contexto, textoCambiada, Toast.LENGTH_SHORT).show() else aprendida = nueva
            }
        }
    }

    HojaInferior(alCerrar = alCerrar) {
        val detalle = leido?.detalle
        when {
            leido == null || anotaciones == null -> EsqueletoDetalle()
            detalle == null -> LaunchedEffect(Unit) { alCerrar() }
            pagina == PaginaDetalle.CATEGORIA -> {
                BackHandler { pagina = PaginaDetalle.DETALLE }
                ElegirCategoria(
                    actual = detalle.movimiento.categoria,
                    entra = detalle.movimiento.importe.centimos > 0,
                    alVolver = { pagina = PaginaDetalle.DETALLE },
                    alElegir = { categoria ->
                        val m = detalle.movimiento
                        if (m.origenCategoria != OrigenCategoria.TRASPASO || m.parId == null) {
                            pagina = PaginaDetalle.DETALLE
                            cambiar(categoria, emptyList())
                        } else {
                            // Una pata de un traspaso: lo puesto a mano no se empareja, así que la otra se quedaría suelta y
                            // contaría como ingreso o gasto. Si es así, se pregunta antes.
                            ambitoUi.launch {
                                val patas = withContext(Dispatchers.IO) { repo.patasSueltas(cuentaId, id, categoria) }
                                if (patas.isEmpty()) {
                                    pagina = PaginaDetalle.DETALLE
                                    cambiar(categoria, emptyList())
                                } else {
                                    sueltas = patas
                                    elegidaId = categoria.id
                                    pagina = PaginaDetalle.TRASPASO
                                }
                            }
                        }
                    },
                )
            }
            pagina == PaginaDetalle.TRASPASO -> {
                val elegida = Categoria.deId(elegidaId)
                if (elegida == null) {
                    LaunchedEffect(Unit) { pagina = PaginaDetalle.CATEGORIA }
                } else if (sueltas.isEmpty()) {
                    // Tras girar el móvil (o recrear la pantalla) solo se guarda la categoría elegida: las patas que se
                    // quedarían sueltas se vuelven a contar. Si ya no queda ninguna (llegó un cambio del otro móvil), se
                    // vuelve a elegir.
                    EsqueletoDetalle()
                    LaunchedEffect(elegida) {
                        val patas = withContext(Dispatchers.IO) { repo.patasSueltas(cuentaId, id, elegida) }
                        if (patas.isEmpty()) pagina = PaginaDetalle.CATEGORIA else sueltas = patas
                    }
                } else {
                    BackHandler { pagina = PaginaDetalle.CATEGORIA }
                    ConfirmarTraspaso(
                        categoria = elegida,
                        sueltas = sueltas,
                        alCambiarTodas = {
                            pagina = PaginaDetalle.DETALLE
                            cambiar(elegida, sueltas.map { it.movimiento.cuentaId to it.movimiento.id })
                        },
                        alCambiarSolo = {
                            pagina = PaginaDetalle.DETALLE
                            cambiar(elegida, emptyList())
                        },
                        alVolver = { pagina = PaginaDetalle.CATEGORIA },
                    )
                }
            }
            pagina == PaginaDetalle.NOTA -> PaginaNota(
                inicial = notaEscrita ?: anotacion?.nota.orEmpty(),
                alGuardar = { texto ->
                    val limpia = Etiquetas.limpiarNota(texto)
                    if (limpia != (notaEscrita ?: anotacion?.nota.orEmpty())) {
                        notaEscrita = limpia
                        app.ambito.launch { notas.guardarNota(cuentaId, id, limpia) }
                    }
                },
                alVolver = { pagina = PaginaDetalle.DETALLE },
            )
            pagina == PaginaDetalle.ETIQUETAS -> PaginaEtiquetas(
                puestas = anotacion?.etiquetas.orEmpty(),
                anotaciones = anotaciones,
                alPoner = { etiqueta -> app.ambito.launch { notas.anadirEtiqueta(cuentaId, id, etiqueta) } },
                alQuitar = { clave -> app.ambito.launch { notas.quitarEtiqueta(cuentaId, id, clave) } },
                alVolver = { pagina = PaginaDetalle.DETALLE },
            )
            else -> ContenidoDetalle(
                detalle = detalle,
                nombres = nombresVista { app.preferencias.nombre(it) },
                motivoEtf = motivoEtf,
                conceptoPuesto = conceptoPuesto,
                aprendida = aprendida,
                sobrante = sobrante,
                quitada = quitada,
                alQuitarPalabra = { regla ->
                    sobrante = null
                    quitada = regla
                    app.ambito.launch {
                        repo.borrarRegla(regla.id)
                        app.alCambiarMovimientos()
                    }
                },
                alRestaurarPalabra = { regla ->
                    quitada = null
                    sobrante = regla
                    app.ambito.launch {
                        repo.restaurarRegla(regla.id)
                        app.alCambiarMovimientos()
                    }
                },
                alDeshacer = { a ->
                    aprendida = null
                    sobrante = null
                    // Sin la regla por cuenta, la palabra quitada vuelve a hacer falta: vuelve con ella.
                    val devolver = quitada
                    quitada = null
                    ambitoUi.launch {
                        withContext(NonCancellable + Dispatchers.IO) {
                            repo.deshacer(a)
                            devolver?.let { repo.restaurarRegla(it.id) }
                        }
                        app.ambito.launch { app.alCambiarMovimientos() }
                        withContext(Dispatchers.Main) { Toast.makeText(contexto, textoQuitada, Toast.LENGTH_SHORT).show() }
                    }
                },
                anotacion = notaEscrita?.let { Anotacion(it, anotacion?.etiquetas.orEmpty()) } ?: anotacion,
                anotaciones = anotaciones,
                alEditarNota = { pagina = PaginaDetalle.NOTA },
                alAnadirEtiqueta = { pagina = PaginaDetalle.ETIQUETAS },
                alPonerEtiqueta = { etiqueta -> app.ambito.launch { notas.anadirEtiqueta(cuentaId, id, etiqueta) } },
                alQuitarEtiqueta = { clave -> app.ambito.launch { notas.quitarEtiqueta(cuentaId, id, clave) } },
                alCambiar = { pagina = PaginaDetalle.CATEGORIA },
                alVolverAAutomatica = {
                    app.ambito.launch {
                        repo.quitarManual(cuentaId, id)
                        app.alCambiarMovimientos()
                    }
                },
                alPasarACuenta = {
                    aprendida = null
                    sobrante = null
                    quitada = null
                    // La palabra genérica que lo llevaba a su categoría: si con la regla nueva ya sobra, se ofrece quitarla.
                    val generica = (detalle.motivo as? Motivo.PorPalabra)?.regla?.takeIf(Categorizador::encajaConCualquierTransferencia)
                    ambitoUi.launch {
                        val (nueva, sobra) = withContext(NonCancellable + Dispatchers.IO) {
                            val nueva = repo.pasarACuenta(cuentaId, id)
                            nueva to generica?.takeIf { nueva != null && it.id in repo.palabrasQueSobran() }
                        }
                        app.ambito.launch { app.alCambiarMovimientos() }
                        withContext(Dispatchers.Main) {
                            aprendida = nueva
                            sobrante = sobra
                        }
                    }
                },
                enEspera = enEspera,
                alPonerNotificacion = { capturada ->
                    app.ambito.launch { if (app.notificaciones.asignar(capturada.id, cuentaId, id)) app.alCambiarMovimientos() }
                },
                alCrearRegla = {
                    val m = detalle.movimiento
                    val cuenta = detalle.cuentaDeFuera
                    alCrearRegla(
                        if (cuenta != null) {
                            // Con la cuenta de fuera, la categoría que ya tiene suele ser la buena: la hipoteca, en vivienda
                            // por una palabra genérica, pasa a ir ahí por su cuenta.
                            BorradorRegla(
                                comercio = m.cuentaOtraParte.orEmpty(),
                                palabra = cuenta,
                                categoria = m.categoria?.takeIf { it in RepositorioMovimientos.CATEGORIAS_DE_REGLA && it != Categoria.TRASPASO },
                                dejarEn = null,
                                porCuenta = true,
                            )
                        } else {
                            BorradorRegla(
                                comercio = textoDelBanco(m),
                                palabra = detalle.palabra,
                                // Si ya se le puso una categoría a mano, lo normal es querer esa misma para la regla.
                                categoria = m.categoria?.takeIf {
                                    m.origenCategoria == OrigenCategoria.MANUAL && it in RepositorioMovimientos.CATEGORIAS_DE_REGLA
                                },
                                dejarEn = null,
                            )
                        },
                    )
                },
            )
        }
    }
}

/** El texto del banco de un movimiento, entero: la descripción y, si dice otra cosa, la contraparte. */
internal fun textoDelBanco(m: Movimiento): String =
    listOfNotNull(m.descripcion.trim().takeIf { it.isNotEmpty() }, m.contraparte?.trim()?.takeIf { it.isNotEmpty() })
        .distinct().joinToString(" · ")

@Composable
private fun ContenidoDetalle(
    detalle: DetalleMovimiento,
    nombres: Map<Vista, String>,
    aprendida: ReglaAprendida?,
    alDeshacer: (ReglaAprendida) -> Unit,
    sobrante: ReglaCategoria? = null,
    quitada: ReglaCategoria? = null,
    alQuitarPalabra: (ReglaCategoria) -> Unit = {},
    alRestaurarPalabra: (ReglaCategoria) -> Unit = {},
    anotacion: Anotacion?,
    anotaciones: Anotaciones,
    alEditarNota: () -> Unit,
    alAnadirEtiqueta: () -> Unit,
    alPonerEtiqueta: (String) -> Unit,
    alQuitarEtiqueta: (String) -> Unit,
    alCambiar: () -> Unit,
    alVolverAAutomatica: () -> Unit,
    alCrearRegla: () -> Unit,
    alPasarACuenta: () -> Unit = {},
    motivoEtf: MotivoEtf? = null,
    conceptoPuesto: es.carteraconjunta.core.notificaciones.ConceptoPuesto? = null,
    enEspera: List<Capturada> = emptyList(),
    alPonerNotificacion: (Capturada) -> Unit = {},
) {
    val m = detalle.movimiento
    // Por una palabra vuestra que encaja con cualquier transferencia («transferencia interna»): se avisa en ámbar y, si
    // el banco dice a qué cuenta de fuera va, se propone pasarla a una regla por esa cuenta.
    val generica = (detalle.motivo as? Motivo.PorPalabra)?.regla?.let(Categorizador::encajaConCualquierTransferencia) == true
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        // Arriba, lo que es: el icono de su categoría, el importe grande y solo, el concepto entero y el día.
        Column(
            Modifier.fillMaxWidth().padding(top = Espacio.xs, bottom = Espacio.s).semantics(mergeDescendants = true) { heading() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Espacio.xs),
        ) {
            IconoCategoria(m.categoria, Modifier.padding(bottom = Espacio.s), tamano = 56.dp)
            TextoImporte(
                conSigno(m.importe),
                estilo = MaterialTheme.typography.displaySmall,
                color = if (Totales.cambiaDeSitio(m)) MaterialTheme.colorScheme.onSurface else colorImporte(m.importe) ?: MaterialTheme.colorScheme.onSurface,
            )
            // El nombre entero, sin cortar: es lo que no cabe en la lista. El texto del banco tal cual va más abajo.
            Text(
                conceptoDe(m),
                Modifier.padding(horizontal = Espacio.l),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                fechaLarga(m.fecha),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        // Lo que la app ha aprendido del cambio a mano, con «Deshacer»: se ve hasta que se cierra la hoja.
        aprendida?.let { AvisoAprendida(it, alDeshacer = { alDeshacer(it) }) }
        // Con la regla por cuenta, la palabra genérica ya no hace nada: se ofrece quitarla, con «Deshacer».
        sobrante?.let { regla ->
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Text(
                    stringResource(R.string.movimientos_palabra_sobra, regla.palabra),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BotonContorno(onClick = { alQuitarPalabra(regla) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.movimientos_palabra_quitar))
                }
            }
        }
        quitada?.let { regla ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.movimientos_palabra_quitada, regla.palabra),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                BotonTexto(onClick = { alRestaurarPalabra(regla) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.movimientos_deshacer))
                }
            }
        }

        // La categoría, lo que más se corrige, arriba y sola: la fila entera se toca para cambiarla (con su flecha, como
        // toda fila que abre algo; un botón «Cambiar la categoría» debajo decía lo mismo otra vez). Debajo, en una línea,
        // cómo cuenta en las cifras del mes, y lo que se puede hacer además, en enlaces discretos.
        // Cómo cuenta en las cifras del mes: se dice aquí, debajo de la categoría, y la cuenta de destino ya no lo repite.
        val comoCuenta = textoComoCuenta(m, detalle.cuenta?.titular, nombres)
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            BloqueHoja {
                // Un traspaso se llama «Traspaso», sin más: que no cuenta lo dice la línea de debajo (antes, «Traspaso, no
                // cuenta» y debajo «Traspaso: no cuenta como gasto ni ingreso»).
                DatoCategoria(
                    valor = m.categoria?.let { nombreDeCategoria(m, it) } ?: stringResource(R.string.movimientos_sin_categoria),
                    motivo = textoMotivo(detalle),
                    alCambiar = alCambiar,
                    aviso = if (generica) stringResource(R.string.movimientos_palabra_generica) else null,
                ) { IconoCategoria(m.categoria) }
            }
            comoCuenta?.let { como ->
                Text(
                    como,
                    Modifier.padding(horizontal = Espacio.l, vertical = Espacio.xs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Una regla solo tiene sentido con un comercio o con una cuenta de fuera de la app que dé el banco: sin texto
            // del banco (Trade Republic no lo da) o si lo que hay es un número de cuenta, no se ofrece. Con la cuenta, por
            // ella: dice a quién va el dinero mejor que el texto («Transferencia Interna» lo pone Ibercaja a todo). Ni con un
            // Bizum: la otra parte es una persona, y un Bizum va siempre a Bizum, diga lo que diga su texto.
            when {
                BizumRecibido.esBizum(m) -> Unit
                generica && detalle.cuentaDeFuera != null ->
                    EnlaceHoja(stringResource(R.string.movimientos_pasar_a_cuenta), R.drawable.ic_etiqueta, alPasarACuenta)
                detalle.cuentaDeFuera != null ->
                    EnlaceHoja(stringResource(R.string.movimientos_detalle_regla_cuenta), R.drawable.ic_etiqueta, alCrearRegla)
                NombreComercio.de(m) != null ->
                    EnlaceHoja(stringResource(R.string.movimientos_detalle_regla), R.drawable.ic_etiqueta, alCrearRegla)
            }
            if (m.origenCategoria == OrigenCategoria.MANUAL) {
                EnlaceHoja(stringResource(R.string.movimientos_volver_automatica), R.drawable.ic_refrescar, alVolverAAutomatica)
            }
        }

        // Trade Republic no da el concepto: si en este móvil espera una notificación de su importe, se pone con un toque.
        if (enEspera.isNotEmpty()) NotificacionesEnEspera(enEspera, alPonerNotificacion)

        BloqueHoja {
            var primero = true
            // Antes de cada fila menos la primera, su línea.
            val separar: @Composable () -> Unit = { if (primero) primero = false else SeparadorHoja() }
            detalle.compra?.let { compra ->
                separar()
                DatoCompra(compra, motivoEtf)
            }
            detalle.cuenta?.let { cuenta ->
                separar()
                Dato(
                    etiqueta = stringResource(R.string.movimientos_detalle_cuenta),
                    valor = nombreCuenta(cuenta),
                    detalle = bancoDe(cuenta),
                ) { IconoDato(R.drawable.ic_cuentas) }
            }
            // De dónde salió el concepto, si lo puso una notificación de Trade Republic y sigue siendo ese.
            if (es.carteraconjunta.app.notificaciones.esDeEsteConcepto(conceptoPuesto, m.descripcion)) {
                separar()
                es.carteraconjunta.app.notificaciones.FilaConceptoDeNotificacion(conceptoPuesto!!)
            }
            // El texto del banco tal cual, si arriba se ve arreglado («COMPRA TARJ. 5402XXXX ZARA» es «Zara»).
            Concepto.de(m)?.takeIf { it != conceptoDe(m) }?.let { original ->
                separar()
                Dato(stringResource(R.string.movimientos_detalle_texto_banco), original, null, valorLargo = true) { IconoDato(R.drawable.ic_archivo) }
            }
            // A qué cuenta fue (o de cuál vino) el dinero, si el banco lo dice: vuestra o de fuera de la app.
            detalle.otraParte?.let { otra ->
                separar()
                Dato(
                    etiqueta = stringResource(
                        if (m.importe.centimos < 0) R.string.movimientos_detalle_cuenta_destino else R.string.movimientos_detalle_cuenta_origen,
                    ),
                    valor = otra.iban,
                    detalle = when {
                        otra.nuestra != null -> nombreCuenta(otra.nuestra)
                        // «Cuenta como gasto en …» ya va bajo la categoría: aquí basta con decir que es de fuera.
                        otra.fuera && comoCuenta != null -> stringResource(R.string.movimientos_detalle_fuera)
                        otra.fuera && m.importe.centimos < 0 -> stringResource(R.string.movimientos_detalle_fuera_gasto)
                        otra.fuera -> stringResource(R.string.movimientos_detalle_fuera_ingreso)
                        else -> null
                    },
                ) { IconoDato(R.drawable.ic_cuentas) }
            }
            // Lo que dice el banco del movimiento (tipo de operación y de comercio), si lo da.
            if (hayDatosDelBanco(m)) {
                separar()
                DatosDelBanco(m)
            }
            // La contraparte solo se enseña aparte si el concepto de arriba es la descripción y dice otra cosa.
            m.contraparte?.trim()?.takeIf { it.isNotEmpty() && m.descripcion.isNotBlank() && it != m.descripcion.trim() }?.let { contraparte ->
                separar()
                // «Contraparte» es palabra de banco: se dice quién lo manda o a quién va.
                val etiqueta = if (m.importe.centimos > 0) R.string.movimientos_detalle_de_quien else R.string.movimientos_detalle_a_quien
                Dato(stringResource(etiqueta), contraparte, null) { IconoDato(R.drawable.ic_persona) }
            }
        }

        // Lo que escribís vosotros: la nota y las etiquetas, que se cambian aquí mismo.
        TarjetaAnotacion(anotacion, anotaciones, alEditarNota, alAnadirEtiqueta, alPonerEtiqueta, alQuitarEtiqueta)
    }
}

/**
 * Lo que se puede hacer con el movimiento además de cambiar su categoría (crear una regla, volver a la automática): un
 * enlace en el verde de la marca, con su icono, alineado con el texto de los bloques. Secundario: no compite con la fila
 * de la categoría, que es lo que más se toca. 48 dp de alto.
 */
@Composable
private fun EnlaceHoja(texto: String, @DrawableRes icono: Int, alPulsar: () -> Unit) {
    BotonTexto(
        onClick = alPulsar,
        modifier = Modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = Espacio.l),
    ) {
        Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.s))
    }
}

/**
 * Cómo cuenta [m] en las cifras del mes, en una línea: «Cuenta como gasto en Total y Conjunta», «Traspaso: no cuenta
 * como gasto ni ingreso» ([ComoCuenta]). Las vistas son las de su cuenta ([titular]); sin cuenta conocida, la línea que
 * las necesita no sale. Un importe a cero no dice nada.
 */
@Composable
private fun textoComoCuenta(m: Movimiento, titular: Titular?, nombres: Map<Vista, String>): String? {
    val vistas = titular?.let { ComoCuenta.vistas(it).joinToVistas(nombres) }
    return when (ComoCuenta.de(m)) {
        ComoCuenta.NADA -> null
        ComoCuenta.TRASPASO -> stringResource(R.string.movimientos_cuenta_traspaso)
        ComoCuenta.INVERSION_VUELVE -> stringResource(R.string.movimientos_cuenta_inversion_vuelve)
        ComoCuenta.GASTO -> vistas?.let { stringResource(R.string.movimientos_cuenta_gasto, it) }
        ComoCuenta.INGRESO -> vistas?.let { stringResource(R.string.movimientos_cuenta_ingreso, it) }
        ComoCuenta.DEVOLUCION -> vistas?.let { stringResource(R.string.movimientos_cuenta_devolucion, it) }
        ComoCuenta.INVERSION -> vistas?.let { stringResource(R.string.movimientos_cuenta_inversion, it) }
    }
}

/** «Total y Conjunta»: los nombres de las vistas, como se dicen. */
@Composable
private fun List<Vista>.joinToVistas(nombres: Map<Vista, String>): String {
    val dichos = map { nombres[it] ?: it.name }
    return if (dichos.size < 2) dichos.joinToString() else stringResource(R.string.movimientos_vistas_y, dichos.dropLast(1).joinToString(", "), dichos.last())
}

/**
 * La categoría del movimiento en su bloque: el icono, «Categoría», su nombre y por qué la tiene, y a la derecha una
 * flecha. La fila entera se toca para cambiarla: es lo que más se hace en esta hoja.
 */
@Composable
private fun DatoCategoria(valor: String, motivo: String, alCambiar: () -> Unit, aviso: String? = null, icono: @Composable () -> Unit) {
    val cambiar = stringResource(R.string.movimientos_detalle_cambiar)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = cambiar, role = Role.Button, onClick = alCambiar)
            .padding(start = Espacio.l, end = Espacio.m, top = Espacio.m, bottom = Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Box(Modifier.padding(top = 2.dp)) { icono() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.movimientos_elegir_categoria), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valor, style = MaterialTheme.typography.titleMedium)
            // El motivo, siempre en tinta secundaria; con [aviso], una sola línea corta en ámbar con su icono (no depende
            // solo del color). Qué hacer lo dice el enlace de debajo de la fila.
            Text(motivo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (aviso != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(Espacio.xs), verticalAlignment = Alignment.Top) {
                    Icon(
                        painterResource(R.drawable.ic_info),
                        contentDescription = null,
                        tint = Conjunta.colores.atencion,
                        modifier = Modifier.padding(top = 1.dp).size(14.dp),
                    )
                    Text(aviso, style = MaterialTheme.typography.bodySmall, color = Conjunta.colores.atencion)
                }
            }
        }
        Icon(
            painterResource(R.drawable.ic_chevron_derecha),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically).size(18.dp),
        )
    }
}

/**
 * El esqueleto del detalle mientras se lee el movimiento: el icono, el importe y el concepto en el centro y el bloque de
 * los datos, con la forma de lo que va a salir.
 */
@Composable
private fun EsqueletoDetalle() {
    Esqueleto(Modifier.padding(bottom = Espacio.l), separacion = Espacio.s) {
        Hueso(Modifier.align(Alignment.CenterHorizontally).size(56.dp), RoundedCornerShape(percent = 32))
        Hueso(Modifier.align(Alignment.CenterHorizontally).padding(top = Espacio.s).size(width = 160.dp, height = 36.dp))
        Hueso(Modifier.align(Alignment.CenterHorizontally).size(width = 200.dp, height = 16.dp))
        Hueso(Modifier.align(Alignment.CenterHorizontally).padding(bottom = Espacio.l).size(width = 140.dp, height = 14.dp))
        Hueso(Modifier.fillMaxWidth().height(160.dp), MaterialTheme.shapes.medium)
    }
}

/**
 * Un bloque de la hoja del detalle: una baldosa (el gris verdoso apenas distinto de la hoja, sin borde) que agrupa unas
 * filas separadas por una línea fina. Dentro de una hoja no van tarjetas: la hoja ya es una.
 */
@Composable
internal fun BloqueHoja(contenido: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()), content = contenido)
}

/** La línea entre dos filas de un [BloqueHoja]: empieza donde el texto, debajo del icono no hay nada que separar. */
@Composable
internal fun SeparadorHoja() {
    Box(
        Modifier
            .padding(start = SANGRIA_BLOQUE)
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (esOscuro()) 1f else 0.7f)),
    )
}

/** Donde empieza el texto de una fila de un [BloqueHoja]: su relleno, el icono y la separación. */
private val SANGRIA_BLOQUE = Espacio.l + 40.dp + Espacio.m

/**
 * Las notificaciones de este móvil que esperan su movimiento y pueden ser de este, que llegó sin concepto: de cada una, el
 * concepto que pondrá y cuándo llegó, con «Poner». Ponerla deja el movimiento como si se hubieran emparejado solos.
 */
@Composable
private fun NotificacionesEnEspera(enEspera: List<Capturada>, alPoner: (Capturada) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Text(
            pluralStringResource(R.plurals.movimientos_detalle_en_espera, enEspera.size),
            Modifier.padding(horizontal = Espacio.l).semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BloqueHoja {
            enEspera.forEachIndexed { i, c ->
                if (i > 0) SeparadorHoja()
                val concepto = c.leida()?.let(ConceptoDeNotificacion::de) ?: c.comercio.orEmpty()
                Row(
                    Modifier.fillMaxWidth().padding(start = Espacio.l, end = Espacio.xs, top = Espacio.s, bottom = Espacio.s),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Espacio.m),
                ) {
                    IconoDato(R.drawable.ic_avisos)
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(concepto, style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.movimientos_detalle_notificacion_del, FormatoNotificaciones.diaYHora(c.hora)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BotonTexto(onClick = { alPoner(c) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.movimientos_detalle_poner_notificacion))
                    }
                }
            }
        }
    }
}

/**
 * Antes de cambiar a mano una pata de un traspaso: lo que se pone a mano deja de emparejarse, y las otras patas
 * ([sueltas], con la categoría que tendrían) contarían sueltas como ingreso o gasto. Se dice cuáles y se elige entre
 * cambiarlas todas a [categoria] o solo esta.
 */
@Composable
private fun ConfirmarTraspaso(
    categoria: Categoria,
    sueltas: List<PataSuelta>,
    alCambiarTodas: () -> Unit,
    alCambiarSolo: () -> Unit,
    alVolver: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        CabeceraPagina(stringResource(R.string.movimientos_traspaso_titulo), alVolver)
        Text(
            pluralStringResource(R.plurals.movimientos_traspaso_texto, sueltas.size, categoria.nombre),
            style = MaterialTheme.typography.bodyMedium,
        )
        BloqueHoja {
            sueltas.forEachIndexed { i, pata ->
                if (i > 0) SeparadorHoja()
                val otra = pata.movimiento
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Espacio.l, vertical = Espacio.m).semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Espacio.m),
                ) {
                    IconoCategoria(otra.categoria)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            listOfNotNull(pata.cuenta?.let { nombreCuenta(it) }, Formato.fecha(otra.fecha, AppConjunta.hoyMadridFecha())).joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            stringResource(R.string.movimientos_traspaso_pasaria, otra.categoria?.let { nombreDeCategoria(otra, it) }.orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextoImporte(
                        conSigno(otra.importe),
                        estilo = MaterialTheme.typography.titleSmall,
                        color = colorImporte(otra.importe) ?: MaterialTheme.colorScheme.onSurface,
                        proporcion = 1f,
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            // Las dos patas en la misma categoría solo tienen sentido en una de gasto (la entrada devuelve la salida) o en
            // otros gastos u otros ingresos: con una de ingresos, la salida sería un gasto con nombre de ingreso.
            if (RepositorioMovimientos.todasLasPatasEn(categoria)) {
                BotonContorno(onClick = alCambiarTodas, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(
                        if (sueltas.size == 1) {
                            stringResource(R.string.movimientos_traspaso_los_dos, categoria.nombre)
                        } else {
                            stringResource(R.string.movimientos_traspaso_todos, sueltas.size + 1, categoria.nombre)
                        },
                    )
                }
            }
            BotonContorno(onClick = alCambiarSolo, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.movimientos_traspaso_solo))
            }
        }
    }
}

/**
 * El aviso de una palabra clave aprendida de un cambio a mano: «A partir de ahora, Mercadona irá a Supermercado», cuántos
 * movimientos ya guardados cambian con ella y «Deshacer». Los lectores de pantalla lo leen en cuanto sale. Si es una regla
 * por cuenta: «A partir de ahora, lo que vaya a la cuenta ···4444 irá a Vivienda».
 */
@Composable
private fun AvisoAprendida(aprendida: ReglaAprendida, alDeshacer: () -> Unit) {
    val colores = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(colores.primaryContainer)
            .padding(start = Espacio.l, top = Espacio.m, bottom = Espacio.m, end = Espacio.xs)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(aprendida.categoria, tamano = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val cuenta = aprendida.cuenta
            Text(
                when {
                    cuenta == null -> stringResource(R.string.movimientos_aprendida, aprendida.comercio, aprendida.categoria.nombre)
                    aprendida.entra -> stringResource(R.string.movimientos_aprendida_cuenta_entra, cuenta, aprendida.categoria.nombre)
                    else -> stringResource(R.string.movimientos_aprendida_cuenta, cuenta, aprendida.categoria.nombre)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colores.onPrimaryContainer,
            )
            if (aprendida.cambian > 0) {
                Text(
                    pluralStringResource(R.plurals.movimientos_aprendida_cambian, aprendida.cambian, aprendida.cambian),
                    style = MaterialTheme.typography.bodySmall,
                    color = colores.onPrimaryContainer.copy(alpha = 0.8f),
                )
            }
        }
        BotonTexto(
            onClick = alDeshacer,
            modifier = Modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = colores.onPrimaryContainer),
        ) {
            Text(stringResource(R.string.movimientos_deshacer))
        }
    }
}

/** Un dato del detalle: su icono, qué es, lo que vale y, debajo, una explicación. */
@Composable
private fun Dato(
    etiqueta: String,
    valor: String,
    detalle: String?,
    extra: (@Composable () -> Unit)? = null,
    valorLargo: Boolean = false,
    icono: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Espacio.l, vertical = Espacio.m).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        icono()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Un texto largo (el del banco) en la letra de las frases, que se lee mejor partido en líneas.
            Text(valor, style = if (valorLargo) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall)
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            extra?.invoke()
        }
    }
}

/** La compra de ETF que se dedujo de la salida: el ETF y las participaciones, con el cierre de Xetra del día de la compra. */
@Composable
private fun DatoCompra(compra: CompraDeEtf, motivo: MotivoEtf?) {
    val participaciones = compra.participaciones
    val precio = compra.precio
    val fechaPrecio = compra.fechaPrecio
    val conPrecio = if (compra.isin != null && participaciones != null && precio != null && fechaPrecio != null) {
        stringResource(
            R.string.movimientos_etf_participaciones,
            Decimales.formatear(participaciones), Decimales.formatear(precio), Fechas.corta(fechaPrecio),
        )
    } else {
        null
    }
    Dato(
        etiqueta = stringResource(R.string.movimientos_detalle_etf),
        valor = when {
            compra.isin == null -> stringResource(R.string.movimientos_etf_sin_asignar)
            compra.nombre != null && compra.ticker != null -> stringResource(R.string.movimientos_etf_nombre, compra.nombre, compra.ticker)
            else -> compra.nombre ?: compra.isin
        },
        detalle = listOfNotNull(
            when {
                compra.isin == null -> stringResource(R.string.movimientos_etf_sin_asignar_ayuda)
                else -> conPrecio ?: stringResource(R.string.movimientos_etf_sin_precio)
            },
            // Por el plan ya lo dice la categoría, justo encima: aquí solo lo que no se ve en otro sitio.
            motivo?.takeIf { compra.isin != null && (it is MotivoEtf.PorConcepto || it == MotivoEtf.AMano) }
                ?.let { textoMotivoEtf(it) },
        ).joinToString("\n"),
    ) { IconoDato(R.drawable.ic_cartera) }
}

@Composable
private fun IconoDato(@DrawableRes icono: Int) = IconoCirculo(icono, MaterialTheme.colorScheme.primary)

/** Por qué el movimiento tiene su categoría, dicho en una línea. */
@Composable
private fun textoMotivo(detalle: DetalleMovimiento): String = when (val motivo = detalle.motivo) {
    Motivo.AMano -> stringResource(R.string.movimientos_motivo_mano)
    Motivo.SinClasificar -> stringResource(R.string.movimientos_motivo_sin_clasificar)
    Motivo.SinRegla -> stringResource(R.string.movimientos_motivo_sin_regla)
    Motivo.Automatica -> stringResource(R.string.movimientos_motivo_automatica)
    Motivo.PorPagoConTarjeta -> stringResource(R.string.movimientos_motivo_tarjeta)
    Motivo.PorTextoDeInversion -> stringResource(R.string.movimientos_motivo_texto_inversion)
    Motivo.PorBizum -> stringResource(R.string.movimientos_motivo_bizum)
    Motivo.PorCuentaDeInversion -> stringResource(R.string.movimientos_motivo_cuenta_inversion)
    is Motivo.PorPalabra -> Texto.normalizar(motivo.regla.palabra).let { palabra ->
        if (Categorizador.esPalabraDeCuenta(palabra)) {
            stringResource(R.string.movimientos_motivo_cuenta, Categorizador.finalDeCuenta(palabra))
        } else {
            stringResource(R.string.movimientos_motivo_palabra, motivo.regla.palabra)
        }
    }
    is Motivo.PorPlan -> textoPlan(motivo.plan)
    // Las dos de lo que dice el banco las pone el módulo de bancos (textos en strings_bancos.xml).
    is Motivo.PorTipoDeComercio -> motivo.descripcion?.let { stringResource(R.string.bancos_motivo_comercio, motivo.mcc, it) }
        ?: stringResource(R.string.bancos_motivo_comercio_sin_nombre, motivo.mcc)
    is Motivo.PorCodigoDelBanco -> stringResource(R.string.bancos_motivo_codigo, motivo.operacion.enFrase(detalle.movimiento.importe.centimos > 0))
    is Motivo.PorDevolucion -> motivo.gasto?.let { stringResource(R.string.bancos_motivo_devolucion, Fechas.corta(it.fecha, AppConjunta.hoyMadridFecha())) }
        ?: stringResource(R.string.bancos_motivo_devolucion_sin_gasto)
    is Motivo.Traspaso -> {
        val otra = motivo.otra
        val cuenta = detalle.otraCuenta
        if (otra != null && cuenta != null) {
            // Cuándo pasó: sin año si es de este año, como en el resto de la app («del 1 oct»).
            stringResource(R.string.movimientos_motivo_traspaso, nombreCuenta(cuenta), Fechas.corta(otra.fecha, AppConjunta.hoyMadridFecha()))
        } else {
            stringResource(R.string.movimientos_motivo_traspaso_sin_par)
        }
    }
}

@Composable
private fun textoPlan(plan: Plan): String =
    if (plan.diaFijo) {
        stringResource(R.string.movimientos_motivo_plan, importeCorto(plan.importe), diasEnPlural(plan.diaSemana))
    } else {
        stringResource(R.string.movimientos_motivo_plan_cualquier_dia, importeCorto(plan.importe))
    }

/** `50 €` si no lleva céntimos; si los lleva, `49,90 €`. */
internal fun importeCorto(importe: Dinero): String = importe.formatear().replace(",00\u00A0€", "\u00A0€")

/** `lunes` (1) … `domingos` (7): el día de la semana como se dice de algo que pasa todas las semanas. */
internal fun diasEnPlural(diaSemana: Int): String =
    Fechas.DIAS[(diaSemana - 1).coerceIn(0, 6)].let { if (it.endsWith("s")) it else it + "s" }

/** `Viernes, 2 de octubre de 2026`. */
internal fun fechaLarga(fecha: LocalDate): String = Formato.dia(fecha) + " de " + fecha.year

/** `Ibercaja ···7740`, como en las pantallas de las cuentas, o solo el banco si no se sabe el final del IBAN. */
private fun bancoDe(cuenta: Cuenta): String? =
    listOfNotNull(cuenta.banco.takeIf { it.isNotBlank() }, cuenta.ibanUltimos4?.takeIf { it.isNotBlank() }?.let { "···$it" })
        .joinToString(" ").takeIf { it.isNotEmpty() }

/**
 * Elegir la categoría a mano, dentro de la misma hoja: todas, por grupos y en dos columnas, con la actual marcada. Si el
 * dinero entra ([entra]), los ingresos van primero.
 */
@Composable
private fun ElegirCategoria(actual: Categoria?, entra: Boolean, alVolver: () -> Unit, alElegir: (Categoria) -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        CabeceraPagina(stringResource(R.string.movimientos_elegir_categoria), alVolver)
        RejillaCategorias(Categoria.entries, actual, alElegir, primeroLosIngresos = entra)
    }
}

/**
 * Las categorías por grupos ([GrupoCategoria]: comida, casa, moverse…), cada grupo con su título y en dos columnas, cada
 * una con su icono; la elegida, resaltada y con su marca. Con [primeroLosIngresos], el grupo de los ingresos va el
 * primero (para una entrada de dinero). Para el lector de pantalla, cada grupo es un grupo de opciones que se lee como
 * una lista («2 de 7»), aunque se vea en dos columnas.
 */
@Composable
internal fun RejillaCategorias(
    categorias: List<Categoria>,
    elegida: Categoria?,
    alElegir: (Categoria) -> Unit,
    modifier: Modifier = Modifier,
    primeroLosIngresos: Boolean = false,
) {
    val grupos = categorias.groupBy { it.grupo }.entries
        .sortedBy { (grupo, _) -> if (primeroLosIngresos && grupo == GrupoCategoria.INGRESOS) -1 else grupo.ordinal }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        grupos.forEach { (grupo, deGrupo) ->
            Text(
                grupo.nombre,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Espacio.s, top = Espacio.s).semantics { heading() },
            )
            Column(
                Modifier.fillMaxWidth().selectableGroup().semantics { collectionInfo = CollectionInfo(rowCount = deGrupo.size, columnCount = 1) },
                verticalArrangement = Arrangement.spacedBy(Espacio.xs),
            ) {
                deGrupo.chunked(2).forEachIndexed { f, fila ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                        fila.forEachIndexed { i, c ->
                            val posicion = Modifier.semantics { collectionItemInfo = CollectionItemInfo(f * 2 + i, 1, 0, 1) }
                            CeldaCategoria(c, c == elegida, Modifier.weight(1f).then(posicion)) { alElegir(c) }
                        }
                        if (fila.size == 1) Row(Modifier.weight(1f)) {}
                    }
                }
            }
        }
    }
}

@Composable
private fun CeldaCategoria(categoria: Categoria, elegida: Boolean, modifier: Modifier, alElegir: () -> Unit) {
    Row(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(if (elegida) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .selectable(selected = elegida, onClick = alElegir, role = Role.RadioButton)
            .heightIn(min = 56.dp)
            .padding(horizontal = Espacio.s, vertical = Espacio.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        IconoCategoria(categoria, tamano = 40.dp)
        Text(
            categoria.nombre,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (elegida) FontWeight.SemiBold else FontWeight.Normal,
            color = if (elegida) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
        )
        if (elegida) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
