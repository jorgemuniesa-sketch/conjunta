package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.cartera.pedirCsv
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AvisoBreve
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BandaPendiente
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonPequeno
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.TrozoDeTarjeta
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.analisis.GrupoPorRevisar
import es.carteraconjunta.core.analisis.PorRevisar
import es.carteraconjunta.core.analisis.Revision
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/*
 * La bandeja «Por revisar»: lo que la app no ha sabido clasificar en los últimos 90 días, agrupado por comercio. Elegir
 * la categoría de un grupo crea su regla y todos sus movimientos salen de la bandeja; dejarlo como está también lo saca.
 * Debajo, las salidas sin ningún concepto (Trade Republic sin notificación), con «Es un Bizum» a un toque, y las compras
 * supuestas: pagos con tarjeta en comercios que la app no conoce, que van a compras mientras no se diga otra cosa.
 */

/** Lo que hay por revisar en una vista, con la vista para la que se calculó y las cuentas para nombrarlas. */
internal class Bandeja(val vista: Vista, val revision: Revision, val cuentas: List<Cuenta> = emptyList()) {
    /** Cuántos movimientos hay por revisar. */
    val cantidad: Int = revision.cantidad

    /** De ellos, los que la app no sabe de qué son: los de los comercios sin clasificar y las salidas sin concepto. */
    val sinSaber: Int = revision.grupos.sumOf { it.cantidad } + revision.sinConcepto.size

    /** Y las compras supuestas, que ya cuentan en compras: se dicen aparte. */
    val compras: Int = revision.supuestos.sumOf { it.cantidad }
}

/**
 * La bandeja de la vista, viva: se vuelve a calcular al cambiar los movimientos o las cuentas, fuera del hilo de la
 * pantalla. null mientras llega la primera lectura.
 */
@Composable
internal fun recordarBandeja(app: AppConjunta, vista: Vista): Bandeja? {
    val repo = app.movimientos
    val calculo = LocalCalculo.current
    val hoy = AppConjunta.hoyMadridFecha()
    val flujo = remember(repo, vista, hoy, calculo) {
        combine(repo.recientes(hoy), repo.cuentas) { movimientos, cuentas ->
            Bandeja(vista, PorRevisar.revision(movimientos, cuentas, vista, hoy), cuentas)
        }.flowOn(calculo)
    }
    val leida by flujo.collectAsStateWithLifecycle(null)
    return leida
}

/**
 * La banda de la lista del mes que lleva a la bandeja: no corre prisa, todo ya cuenta donde toca y lo
 * único que se puede hacer es decir de qué es lo que la app no sabe. Quien la pinta la quita cuando no hay nada. Las
 * compras supuestas no son «sin saber de qué»: ya cuentan en compras, así que se dicen aparte («2 compras supuestas»).
 */
@Composable
internal fun FilaPorRevisar(sinSaber: Int, compras: Int, alAbrir: () -> Unit) {
    val deQue = pluralStringResource(R.plurals.movimientos_por_revisar, sinSaber, sinSaber)
    val supuestas = pluralStringResource(R.plurals.movimientos_por_revisar_compras, compras, compras)
    val texto = when {
        compras == 0 -> deQue
        sinSaber == 0 -> supuestas.replaceFirstChar(Char::uppercaseChar)
        else -> stringResource(R.string.movimientos_por_revisar_y, deQue, supuestas)
    }
    BandaPendiente(texto, null, alTocar = alAbrir)
}

/** Desde cuántos movimientos de Trade Republic sin concepto se propone importar su CSV: menos se hacen antes a mano. */
private const val MINIMO_PARA_CSV = 3

/** Lo que dura a la vista el aviso de «Puesto en Bizum», con su «Deshacer». */
private const val AVISO_BIZUM_MS = 10_000L

/**
 * La pantalla de la bandeja: los comercios por revisar de la vista, de mayor a menor importe, las salidas sin concepto y
 * las compras supuestas. Tocar un comercio abre la pantalla de la regla, con su palabra clave ya propuesta; tocar una
 * salida sin concepto, su detalle (donde se elige cualquier categoría o se pone la notificación que la explique).
 * [bandeja] es lo ya calculado para la fila de la lista.
 */
@Composable
internal fun PantallaPorRevisar(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    bandeja: Bandeja?,
    alCambiarVista: (Vista) -> Unit,
    alVolver: () -> Unit,
) {
    var regla by rememberSaveable(stateSaver = GuardaBorrador) { mutableStateOf<BorradorRegla?>(null) }
    // La salida que se acaba de poner en Bizum, para el aviso con «Deshacer».
    var puestoEnBizum by remember { mutableStateOf<Movimiento?>(null) }
    val estados = rememberSaveableStateHolder()
    val titulo = stringResource(R.string.movimientos_por_revisar_titulo)
    val borrador = regla
    if (borrador != null) {
        PantallaRegla(app, borrador, titulo, modifier, alCerrar = { regla = null })
        return
    }
    BackHandler(onBack = alVolver)
    estados.SaveableStateProvider("bandeja") {
        ConDetalle(app, volverA = titulo, modifier = modifier) { abrirDetalle ->
            Box(modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(horizontal = Espacio.margen)) {
                        CabeceraInterior(stringResource(R.string.movimientos_volver), alVolver, titulo)
                        SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, alCambiarVista)
                    }
                    // Lo calculado para otra vista no se enseña como si fuera de esta: mientras llega, «Cargando».
                    val deLaVista = bandeja?.takeIf { it.vista == vista }
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.l, bottom = Espacio.xl),
                    ) {
                        item(key = "titulo") {
                            Column(Modifier.padding(bottom = Espacio.xl)) { TextoSuave(stringResource(R.string.movimientos_por_revisar_ayuda)) }
                        }
                        when {
                            deLaVista == null -> item(key = "cargando") { Cargando() }
                            deLaVista.revision.isEmpty() -> item(key = "vacio") {
                                EstadoVacio(
                                    stringResource(R.string.movimientos_por_revisar_vacio_titulo),
                                    stringResource(R.string.movimientos_por_revisar_vacio_texto),
                                )
                            }
                            else -> contenido(
                                deLaVista,
                                alGrupo = { grupo ->
                                    regla = BorradorRegla(comercio = grupo.nombre, palabra = grupo.palabra, categoria = null, dejarEn = grupo.categoria)
                                },
                                alTocar = abrirDetalle,
                                alCsv = { app.pedirCsv() },
                                alBizum = { m ->
                                    puestoEnBizum = m
                                    app.ambito.launch {
                                        app.movimientos.ponerManual(m.cuentaId, m.id, Categoria.BIZUM)
                                        app.alCambiarMovimientos()
                                    }
                                },
                            )
                        }
                    }
                }
                puestoEnBizum?.let { m ->
                    AvisoBizum(
                        m,
                        alDeshacer = {
                            puestoEnBizum = null
                            app.ambito.launch {
                                app.movimientos.quitarManual(m.cuentaId, m.id)
                                app.alCambiarMovimientos()
                            }
                        },
                        alCerrar = { puestoEnBizum = null },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

/** Las tres partes de la bandeja, cada una con su cabecera y en su tarjeta. */
private fun LazyListScope.contenido(
    bandeja: Bandeja,
    alGrupo: (GrupoPorRevisar) -> Unit,
    alTocar: (Movimiento) -> Unit,
    alCsv: () -> Unit,
    alBizum: (Movimiento) -> Unit,
) {
    val revision = bandeja.revision
    val grupos = revision.grupos
    if (grupos.isNotEmpty()) {
        // Con cabecera, como las otras dos partes: sin ella, la primera tarjeta parecía colgar de la frase de la pantalla.
        item(key = "grupos") {
            CabeceraSeccion(
                stringResource(R.string.movimientos_por_revisar_grupos),
                            )
        }
    }
    itemsIndexed(grupos, key = { _, g -> g.categoria.id + "\u0000" + g.clave }) { i, grupo ->
        TrozoDeTarjeta(i == 0, i == grupos.lastIndex) { FilaGrupo(grupo) { alGrupo(grupo) } }
    }

    val sinConcepto = revision.sinConceptoALaVista
    if (sinConcepto.isNotEmpty()) {
        item(key = "sin-concepto") {
            val total = revision.sinConcepto.size
            CabeceraSeccion(
                stringResource(R.string.movimientos_por_revisar_sin_concepto),
                Modifier.padding(top = if (grupos.isEmpty()) 0.dp else Espacio.xl),
                subtitulo = listOfNotNull(
                    stringResource(R.string.movimientos_por_revisar_sin_concepto_ayuda),
                    if (total > sinConcepto.size) stringResource(R.string.movimientos_por_revisar_sin_concepto_mas, sinConcepto.size, total) else null,
                ).joinToString(" "),
            )
        }
        // Lo que los arregla todos de una vez, antes que ir uno a uno.
        val deTradeRepublic = bandeja.cuentas.filter { it.esTradeRepublic }.mapTo(HashSet()) { it.id }
        if (revision.sinConcepto.count { it.cuentaId in deTradeRepublic } >= MINIMO_PARA_CSV) {
            item(key = "sin-concepto-csv") {
                BandaAviso(
                    stringResource(R.string.movimientos_por_revisar_csv),
                    Modifier.padding(bottom = Espacio.m),
                    titulo = stringResource(R.string.movimientos_por_revisar_csv_titulo),
                    gravedad = Gravedad.INFORMACION,
                    accion = stringResource(R.string.movimientos_por_revisar_csv_elegir) to alCsv,
                )
            }
        }
        itemsIndexed(sinConcepto, key = { _, m -> "sin\u0000" + m.cuentaId + "\u0000" + m.id }) { i, m ->
            TrozoDeTarjeta(i == 0, i == sinConcepto.lastIndex) {
                FilaSinConcepto(m, bandeja.cuentas.firstOrNull { it.id == m.cuentaId }, alTocar = { alTocar(m) }, alBizum = { alBizum(m) })
            }
        }
    }

    val supuestos = revision.supuestos
    if (supuestos.isNotEmpty()) {
        item(key = "supuestos") {
            CabeceraSeccion(
                stringResource(R.string.movimientos_por_revisar_supuestos),
                Modifier.padding(top = if (grupos.isEmpty() && sinConcepto.isEmpty()) 0.dp else Espacio.xl),
                subtitulo = stringResource(R.string.movimientos_por_revisar_supuestos_ayuda),
            )
        }
        itemsIndexed(supuestos, key = { _, g -> "supuesto\u0000" + g.clave }) { i, grupo ->
            TrozoDeTarjeta(i == 0, i == supuestos.lastIndex) { FilaGrupo(grupo) { alGrupo(grupo) } }
        }
    }
}

/**
 * Un comercio por revisar, como una fila de la lista: su icono, el nombre, cuántos movimientos y de cuándo el último, y a
 * la derecha lo que suma. Lleva a crear su regla.
 */
@Composable
private fun FilaGrupo(grupo: GrupoPorRevisar, alTocar: () -> Unit) = FilaLibro(
    titulo = NombreVisible.deComercio(grupo.nombre),
    importe = conSigno(if (grupo.esGasto) -grupo.total else grupo.total),
    detalle = pluralStringResource(
        R.plurals.movimientos_por_revisar_grupo,
        grupo.cantidad,
        grupo.cantidad,
        Formato.fecha(grupo.movimientos.first().fecha, AppConjunta.hoyMadridFecha()),
    ),
    icono = { IconoCategoria(grupo.categoria) },
    alTocar = alTocar,
)

/**
 * Una salida sin concepto: «Sin concepto», su cuenta y su día, el importe y, debajo, «Es un Bizum», lo más corriente (un
 * Bizum enviado desde Trade Republic no deja notificación). Tocar la fila abre su detalle, para cualquier otra categoría.
 */
@Composable
private fun FilaSinConcepto(m: Movimiento, cuenta: Cuenta?, alTocar: () -> Unit, alBizum: () -> Unit) = FilaLibro(
    titulo = conceptoDe(m),
    importe = conSigno(m.importe),
    detalle = listOfNotNull(cuenta?.let(::nombreCuenta), Formato.fecha(m.fecha, AppConjunta.hoyMadridFecha())).joinToString(" · "),
    icono = { IconoCategoria(m.categoria) },
    debajo = {
        BotonPequeno(stringResource(R.string.movimientos_por_revisar_es_bizum), Modifier.padding(vertical = Espacio.xs), R.drawable.ic_cat_bizum, onClick = alBizum)
    },
    alTocar = alTocar,
)

/** «Puesto en Bizum», con «Deshacer», abajo; se va solo al cabo de unos segundos ([alCerrar]). */
@Composable
private fun AvisoBizum(m: Movimiento, alDeshacer: () -> Unit, alCerrar: () -> Unit, modifier: Modifier = Modifier) {
    val cerrar by rememberUpdatedState(alCerrar)
    LaunchedEffect(m) {
        delay(AVISO_BIZUM_MS)
        cerrar()
    }
    AvisoBreve(
        texto = stringResource(R.string.movimientos_por_revisar_puesto_bizum, conSigno(m.importe)),
        modifier = modifier,
        accion = stringResource(R.string.movimientos_deshacer) to alDeshacer,
    )
}
