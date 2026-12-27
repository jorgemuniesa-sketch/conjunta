package es.carteraconjunta.app.destacados

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.AvisoBreve
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.FilaMenu
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.Libro
import es.carteraconjunta.app.ui.componentes.Raya
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.analisis.EstadoRecibo
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.analisis.Recibos
import es.carteraconjunta.core.analisis.RecibosDeVista
import es.carteraconjunta.core.analisis.SeccionRecibos
import es.carteraconjunta.core.analisis.TipoRecibo
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.flow.first
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Titular
import java.time.LocalDate

/*
 * La pantalla «Recibos y suscripciones», dentro de Inicio: todo lo que se cobra solo en las cuentas de la vista
 * elegida. Pinta lo que ya calcula [RepositorioDestacados] (los recibos de cada vista van en su previsión del mes) con
 * lo último que se ha dicho que no es un recibo, que se ve al momento. Tocar un recibo abre su detalle en el mismo
 * sitio; atrás vuelve a la lista y, desde la lista, a Inicio.
 */

@Composable
internal fun ContenidoRecibos(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    // El calendario, si se ha pedido desde la tarjeta de Inicio (se vuelve a Inicio) o desde aquí (se vuelve a la lista).
    var calendario by rememberSaveable { mutableStateOf(if (app.pedidoCalendario.tomar()) CALENDARIO_DESDE_INICIO else null) }
    when (calendario) {
        CALENDARIO_DESDE_INICIO -> {
            ContenidoCalendario(app, stringResource(R.string.inicio), alVolver, modifier)
            return
        }
        CALENDARIO_DESDE_RECIBOS -> {
            ContenidoCalendario(app, stringResource(R.string.recibos_volver), { calendario = null }, modifier)
            return
        }
    }
    val inicio by recordarDestacadosDeInicio(app)
    val claves by app.recibosOcultos.claves.collectAsStateWithLifecycle(null)
    val vista = vistaElegida(app)
    val datos = inicio?.get(vista)
    val ocultos = claves
    // Agrupar es ordenar unas decenas de recibos: no pesa. Lo pesado (reconocerlos) ya está hecho fuera.
    val grupos = remember(datos, ocultos) { if (datos != null && ocultos != null) Recibos.agrupar(datos.prevision.recibos, ocultos) else null }
    // Un recibo pedido desde «Próximos cargos» se abre ya en su detalle, y de él se vuelve a Inicio, no a la lista.
    var elegido by rememberSaveable { mutableStateOf(app.pedidoRecibo.tomar()) }
    var desdeInicio by rememberSaveable { mutableStateOf(elegido != null) }
    // El recibo que se acaba de quitar, para poder deshacerlo desde la lista.
    var quitado by remember { mutableStateOf<Recibo?>(null) }
    // La lista conserva su sitio mientras se mira un recibo.
    val desplazamiento = rememberScrollState()

    val id = elegido
    if (id != null && grupos != null && datos != null) {
        val recibo = grupos.recibo(id)
        if (recibo != null) {
            DetalleRecibo(
                recibo = recibo,
                oculto = ocultos != null && Recibos.oculto(recibo, ocultos),
                cuenta = datos.cuentas[recibo.cuentaId],
                titular = datos.cuentas[recibo.cuentaId]?.let { nombreDeTitular(app, it) },
                hoy = datos.prevision.hoy,
                volverA = stringResource(if (desdeInicio) R.string.inicio else R.string.recibos_volver),
                alVolver = { if (desdeInicio) alVolver() else elegido = null },
                alQuitar = {
                    desdeInicio = false
                    app.recibosOcultos.ocultar(recibo)
                    quitado = recibo
                    elegido = null
                },
                alVolverAContar = { app.recibosOcultos.mostrar(recibo) },
                modifier = modifier,
            )
            return
        }
        // Ya no está en esta vista (se ha cambiado de vista, o ha dejado de reconocerse): a la lista.
        LaunchedEffect(id) {
            elegido = null
            desdeInicio = false
        }
    }

    BackHandler(onBack = alVolver)
    // El aviso de lo que se acaba de quitar se va al deshacerlo o en cuanto se mueve la lista: ya se ha leído.
    LaunchedEffect(quitado) {
        if (quitado != null) {
            snapshotFlow { desplazamiento.isScrollInProgress }.first { it }
            quitado = null
        }
    }
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
        CabeceraInterior(stringResource(R.string.inicio), alVolver, stringResource(R.string.recibos_titulo), Modifier.padding(horizontal = Espacio.margen))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(desplazamiento)
                .padding(horizontal = Espacio.margen)
                .padding(bottom = if (quitado != null) 96.dp else Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, { app.preferencias.elegirVista(it) })

            val listo = grupos
            when {
                // Mientras llega el primer cálculo no se dice que no hay recibos: aún no se sabe.
                listo == null || datos == null -> Esqueleto {
                    Hueso(Modifier.fillMaxWidth().height(64.dp))
                    repeat(5) { HuesoDeFila() }
                }
                listo.vacio -> EstadoVacio(stringResource(R.string.recibos_vacio_titulo), stringResource(R.string.recibos_vacio_texto))
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
                        if (listo.activos.isNotEmpty()) ResumenRecibos(listo)
                        EnlaceCalendario { calendario = CALENDARIO_DESDE_RECIBOS }
                    }
                    // En una vista con varias cuentas, cada recibo dice de cuál se cobra.
                    val conCuenta = datos.cuentas.size > 1
                    listo.secciones.forEach { seccion ->
                        SeccionDeRecibos(seccion, datos.cuentas.takeIf { conCuenta }, datos.prevision.hoy) { elegido = it.id }
                    }
                    if (listo.cancelados.isNotEmpty()) Cancelados(listo.cancelados, datos.prevision.hoy) { elegido = it.id }
                    if (listo.ocultos.isNotEmpty()) {
                        NoSonRecibos(listo.ocultos, alAbrir = { elegido = it.id }, alVolverAContar = { app.recibosOcultos.mostrar(it) })
                    }
                    Text(
                        stringResource(R.string.recibos_nota),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        }
        val r = quitado
        if (r != null) {
            AvisoBreve(
                stringResource(R.string.recibos_quitado, nombreDeRecibo(r)),
                Modifier.align(Alignment.BottomCenter).padding(bottom = Espacio.s),
                accion = stringResource(R.string.recibos_deshacer) to {
                    app.recibosOcultos.mostrar(r)
                    quitado = null
                },
            )
        }
    }
}

/** De dónde se ha abierto el calendario desde la pantalla de recibos. */
private const val CALENDARIO_DESDE_INICIO = "inicio"
private const val CALENDARIO_DESDE_RECIBOS = "recibos"

/** La entrada al calendario de los próximos 60 días, debajo del total. */
@Composable
private fun EnlaceCalendario(alAbrir: () -> Unit) {
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        Raya()
        FilaMenu(EntradaMenu(stringResource(R.string.calendario_ver), stringResource(R.string.recibos_calendario_detalle), R.drawable.ic_calendario, alAbrir = alAbrir))
    }
}

/** Lo que suman los recibos que se cobran, en una frase: al mes y al año. Debajo, cuántos son y qué hay de nuevo. */
@Composable
private fun ResumenRecibos(grupos: RecibosDeVista) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Frase(
            stringResource(
                R.string.recibos_frase,
                aproximado(FormatoAnalisis.eurosRedondos(grupos.alMes), grupos.aproximado),
                aproximado(FormatoAnalisis.eurosRedondos(grupos.alAno), grupos.aproximado),
            ),
        )
        Text(
            listOfNotNull(
                pluralStringResource(R.plurals.recibos_cuantos, grupos.activos.size, grupos.activos.size),
                pluralStringResource(R.plurals.recibos_suben, grupos.suben, grupos.suben).takeIf { grupos.suben > 0 },
                pluralStringResource(R.plurals.recibos_nuevos, grupos.nuevos, grupos.nuevos).takeIf { grupos.nuevos > 0 },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Una sección: su nombre con lo que suma al mes, y sus recibos, del que más cuesta al que menos. */
@Composable
private fun SeccionDeRecibos(seccion: SeccionRecibos, cuentas: Map<String, Cuenta>?, hoy: LocalDate, alAbrir: (Recibo) -> Unit) {
    Seccion(
        nombreDeTipo(seccion.tipo),
        accion = {
            Text(
                stringResource(R.string.recibos_al_mes_corto, aproximado(seccion.alMes.formatear(), seccion.aproximado)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        seccion.recibos.forEach { r -> FilaRecibo(r, cuentas?.get(r.cuentaId), hoy) { alAbrir(r) } }
    }
}

/**
 * Un recibo en la lista: el nombre, cada cuánto y cuándo llega el siguiente (en ciruela si ya tocaba), y a la derecha lo
 * que se espera y, debajo, si sube, baja o es nuevo.
 */
@Composable
private fun FilaRecibo(recibo: Recibo, cuenta: Cuenta?, hoy: LocalDate, alTocar: () -> Unit) {
    val cuando = if (recibo.retrasado) {
        stringResource(R.string.recibos_tocaba, fechaCorta(recibo.siguiente, hoy))
    } else {
        stringResource(R.string.recibos_proximo, cadaCuanto(recibo.cadaMeses), fechaCorta(recibo.siguiente, hoy))
    }
    FilaLibro(
        titulo = nombreDeRecibo(recibo),
        importe = aproximado(recibo.importe.formatear(), recibo.variable),
        detalle = listOfNotNull(cuando, cuenta?.let { nombreDeCuenta(it) }).joinToString("\n"),
        colorDetalle = if (recibo.retrasado) Conjunta.colores.atencion else Color.Unspecified,
        nota = when {
            recibo.subeHacePoco -> stringResource(R.string.recibos_marca_sube)
            recibo.bajaHacePoco -> stringResource(R.string.recibos_marca_baja)
            recibo.estado == EstadoRecibo.NUEVO -> stringResource(R.string.recibos_marca_nuevo)
            else -> null
        },
        colorNota = if (recibo.subeHacePoco) Conjunta.colores.atencion else Color.Unspecified,
        icono = { IconoCategoria(recibo.categoria) },
        alTocar = alTocar,
    )
}

/** Los que no llegaron cuando tocaba: aparte, más apagados y sin contar en lo que suman. */
@Composable
private fun Cancelados(recibos: List<Recibo>, hoy: LocalDate, alAbrir: (Recibo) -> Unit) {
    Seccion(stringResource(R.string.recibos_cancelados), subtitulo = stringResource(R.string.recibos_cancelados_ayuda)) {
        recibos.forEach { r ->
            FilaApagada(r, stringResource(R.string.recibos_cancelado_linea, fechaCorta(r.ultimo.fecha, hoy), fechaCorta(r.siguiente, hoy)), alVolverAContar = null) { alAbrir(r) }
        }
    }
}

/** Lo que se ha dicho que no es un recibo: plegado al final, cada uno con su forma de volver a contarlo. */
@Composable
private fun NoSonRecibos(recibos: List<Recibo>, alAbrir: (Recibo) -> Unit, alVolverAContar: (Recibo) -> Unit) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    Seccion(
        stringResource(R.string.recibos_ocultos) + " (" + recibos.size + ")",
        subtitulo = stringResource(R.string.recibos_ocultos_ayuda),
        accion = {
            BotonTexto(onClick = { abierto = !abierto }, modifier = Modifier.offset(x = Espacio.m)) {
                Text(stringResource(if (abierto) R.string.recibos_ver_menos else R.string.recibos_ver))
            }
        },
    ) {
        AnimatedVisibility(
            abierto,
            enter = expandVertically(tween(Movimiento.MEDIO, easing = Movimiento.Llegada)) + fadeIn(tween(Movimiento.MEDIO, delayMillis = 40)),
            exit = shrinkVertically(tween(Movimiento.MEDIO, easing = Movimiento.Estandar)) + fadeOut(tween(Movimiento.CORTO)),
        ) {
            Libro {
                recibos.forEach { r ->
                    FilaApagada(
                        r,
                        stringResource(R.string.recibos_proximo, cadaCuanto(r.cadaMeses), r.importe.formatear()),
                        alVolverAContar = { alVolverAContar(r) },
                    ) { alAbrir(r) }
                }
            }
        }
    }
}

@Composable
private fun FilaApagada(recibo: Recibo, linea: String, alVolverAContar: (() -> Unit)?, alTocar: () -> Unit) = FilaLibro(
    titulo = nombreDeRecibo(recibo),
    importe = recibo.importe.formatear(),
    detalle = linea,
    apagado = true,
    icono = { IconoCategoria(recibo.categoria) },
    debajo = alVolverAContar?.let { volver ->
        {
            BotonTexto(volver, Modifier.offset(x = (-8).dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.recibos_volver_a_contar), fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)
            }
        }
    },
    alTocar = alTocar,
)

// ---- Textos ----

/** El nombre de un recibo como se lee: su concepto sin referencias, o lo que dice el banco si no trae concepto. */
@Composable
@ReadOnlyComposable
internal fun nombreDeRecibo(recibo: Recibo): String =
    FormatoDestacados.concepto(recibo.nombre) ?: recibo.segunElBanco ?: stringResource(R.string.recibos_sin_concepto)

@Composable
@ReadOnlyComposable
internal fun cadaCuanto(cadaMeses: Int): String = stringResource(
    when (cadaMeses) {
        1 -> R.string.recibos_cada_mes
        2 -> R.string.recibos_cada_dos_meses
        3 -> R.string.recibos_cada_tres_meses
        else -> R.string.recibos_cada_ano
    },
)

@Composable
@ReadOnlyComposable
internal fun nombreDeTipo(tipo: TipoRecibo): String = stringResource(
    when (tipo) {
        TipoRecibo.SUSCRIPCIONES -> R.string.recibos_tipo_suscripciones
        TipoRecibo.CASA -> R.string.recibos_tipo_casa
        TipoRecibo.TELEFONO -> R.string.recibos_tipo_telefono
        TipoRecibo.SEGUROS -> R.string.recibos_tipo_seguros
        TipoRecibo.IMPUESTOS -> R.string.recibos_tipo_impuestos
        TipoRecibo.OTROS -> R.string.recibos_tipo_otros
    },
)

/** `4 nov`, o `4 nov 2027` si no es de este año. */
internal fun fechaCorta(fecha: LocalDate, hoy: LocalDate): String = Formato.fecha(fecha, hoy)

/** De quién es una cuenta: el nombre de su persona, o «Conjunta». */
internal fun nombreDeTitular(app: AppConjunta, cuenta: Cuenta): String = when (cuenta.titular) {
    Titular.P1 -> app.preferencias.nombre(Persona.P1)
    Titular.P2 -> app.preferencias.nombre(Persona.P2)
    Titular.CONJUNTA -> app.getString(R.string.recibos_titular_conjunta)
}
