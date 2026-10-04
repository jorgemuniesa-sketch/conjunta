package es.carteraconjunta.app.cartera

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.destacados.TarjetaDestacados
import es.carteraconjunta.app.destacados.TarjetaProximosCargos
import es.carteraconjunta.app.destacados.recordarDestacadosDeInicio
import es.carteraconjunta.app.objetivos.PantallaObjetivos
import es.carteraconjunta.app.objetivos.TarjetaObjetivos
import es.carteraconjunta.app.objetivos.objetivosDeInicioListos
import es.carteraconjunta.app.pareja.PantallaConjunta
import es.carteraconjunta.app.pareja.TarjetaConjunta
import es.carteraconjunta.app.pareja.recordarConjuntaDeInicio
import es.carteraconjunta.app.bancos.PantallaCuentasInterior
import es.carteraconjunta.app.bancos.TarjetaCuentasInicio
import es.carteraconjunta.app.bancos.recordarCuentasDeInicio
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.movimientos.TarjetaEsteMes
import es.carteraconjunta.app.movimientos.recordarPresupuestosDelMes
import es.carteraconjunta.app.movimientos.recordarTotalesDelMes
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.SeccionAjustes
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.Hace
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.MarcaEstimado
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.textoHace
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.SerieEvolucion
import es.carteraconjunta.app.ui.graficos.TarjetaEvolucion
import es.carteraconjunta.app.ui.inicio.EstadoActualizacion
import es.carteraconjunta.app.ui.inicio.Paso
import es.carteraconjunta.app.ui.inicio.ResultadoActualizar
import es.carteraconjunta.app.ui.inicio.TarjetaPrimerosPasos
import es.carteraconjunta.app.ui.inicio.actualizadorInicio
import es.carteraconjunta.app.ui.inicio.lecturaDeBancosEnMarcha
import es.carteraconjunta.app.ui.inicio.recordarPrimerosPasos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.inicio.DisposicionInicio
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.inversiones.RentabilidadCartera
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicReference

/**
 * Pestaña Inicio: de la vista elegida, el patrimonio, el mes en curso, la evolución, el reparto de la cartera y la
 * ganancia por ETF. Cada persona elige en su móvil qué tarjetas salen y en qué orden ([DisposicionInicio]).
 *
 * Es también el contenedor: tirando de ella se actualiza todo (`ActualizadorInicio`), debajo del selector de vista dice
 * lo frescos que están los datos y, mientras la app no está del todo en marcha, lo primero son los primeros pasos
 * (`PrimerosPasos`). Los importes de sus tarjetas se tapan si quien la monta lo pide con [LocalImportesOcultos].
 *
 * [alAbrirMovimientos] y [alAbrirCartera] llevan a esas pestañas; [alAbrirAjustes], a una pantalla de Ajustes.
 * [alTenerImportes] avisa de si Inicio está enseñando sus tarjetas, que es cuando hay importes que ocultar: no con una
 * pantalla interior abierta (cuentas, conjunta, objetivos) ni con la app aún vacía.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelInicio(
    app: AppConjunta,
    modifier: Modifier = Modifier,
    alAbrirMovimientos: (() -> Unit)? = null,
    alAbrirCartera: (() -> Unit)? = null,
    alAbrirAjustes: ((SeccionAjustes) -> Unit)? = null,
    alTenerImportes: ((Boolean) -> Unit)? = null,
) {
    val fondos by app.cartera.fondos.collectAsStateWithLifecycle(emptyList())
    // La vista es la de toda la app: la que se elija aquí es la de Movimientos y el buscador, y se recuerda.
    val vista = vistaElegida(app)
    var conEstimaciones by rememberSaveable { mutableStateOf(true) }
    var disposicion by remember { mutableStateOf(DisposicionInicio.deTexto(app.preferencias.disposicionInicio)) }
    var personalizando by rememberSaveable { mutableStateOf(false) }
    // La pantalla interior de Inicio que está abierta (cuentas, conjunta, objetivos), o ninguna.
    var interior by rememberSaveable { mutableStateOf<InteriorInicio?>(null) }
    // Si se llega a las cuentas tocando una en concreto, su identificador: la pantalla se abre en su detalle.
    var cuentaInterior by rememberSaveable { mutableStateOf<String?>(null) }
    val desplazamiento = rememberScrollState()
    val hoy = remember { AppConjunta.hoyMadridFecha() }
    val mes = remember(hoy) { YearMonth.from(hoy) }
    val calculo = LocalCalculo.current
    // La valoración, las cifras de cada vista, la rentabilidad y la evolución se calculan fuera del hilo de la pantalla.
    // null mientras llega lo primero. Al cambiar las estimaciones se deja de esperar el cálculo anterior.
    val flujoEstado = remember(app, hoy, conEstimaciones, calculo) {
        // Al volver a la app se vuelve a leer todo: la rentabilidad que ya se veía sigue hasta que llega la nueva.
        val ultimaRentabilidad = AtomicReference(emptyMap<Vista, RentabilidadCartera?>())
        estadosDeInicio(app.panel.datos, hoy, conEstimaciones, { ultimaRentabilidad.get() }) { app.preferencias.vista.value }
            .onEach { ultimaRentabilidad.set(it.rentabilidad) }
            .flowOn(calculo)
    }
    val estado by flujoEstado.collectAsStateWithLifecycle(null)
    // Las cifras del mes y las cuentas se leen una sola vez para las cuatro vistas: al cambiar de vista ya están ahí.
    val totalesDelMes by recordarTotalesDelMes(app, mes)
    val presupuestosDelMes by recordarPresupuestosDelMes(app, mes)
    val cuentas by recordarCuentasDeInicio(app)
    // Lo que espera una decisión en Cartera: planes detectados sin ETF y compras sin asignar. Se avisa aquí, que es
    // donde se entra a la app.
    val planes by app.cartera.planes.collectAsStateWithLifecycle(emptyList())
    val planesSinEtf = planes.count { it.origen == OrigenPlan.DETECTADO && it.isin == null }
    val comprasSinEtfFlujo = remember(app, calculo) { app.panel.compras.map { compras -> compras.count { it.isin == null } }.flowOn(calculo) }
    val comprasSinEtf by comprasSinEtfFlujo.collectAsStateWithLifecycle(0)
    // Lo que falta para dejar la app en marcha, y si la persona ha cerrado su tarjeta («Ya lo haré»).
    val pasos by recordarPrimerosPasos(app)
    val pasosCerrados by app.preferencias.primerosPasosCerrados.collectAsStateWithLifecycle()
    val actualizador = app.actualizadorInicio
    val actualizacion by actualizador.estado.collectAsStateWithLifecycle()

    // Sin cuentas ni cartera no hay nada que enseñar: en vez de tarjetas a cero, por dónde se empieza. Mientras no se
    // sabe (aún cargando) no se da por vacía.
    val vacio = cuentas?.isEmpty() == true &&
        estado?.cifras?.get(Vista.TOTAL)?.let { it.etfs.isEmpty() && it.sinAsignar == Dinero.CERO } == true

    LaunchedEffect(Unit) { ProgramacionCartera.alAbrir(app) }
    LaunchedEffect(interior, vacio) { alTenerImportes?.invoke(interior == null && !vacio) }

    // Las pantallas interiores de Inicio se pintan en su lugar: al volver, Inicio sigue donde estaba. Quien entra en una
    // va a ver sus cifras: ocultar los importes es cosa de las tarjetas de Inicio.
    if (interior != null) {
        CompositionLocalProvider(LocalImportesOcultos provides false) {
            when (interior) {
                InteriorInicio.CUENTAS -> {
                    PantallaCuentasInterior(
                        app,
                        stringResource(R.string.inicio),
                        alVolver = { interior = null },
                        modifier = modifier,
                        cuentaInicial = cuentaInterior,
                    )
                }
                InteriorInicio.CONJUNTA -> {
                    PantallaConjunta(app, alVolver = { interior = null }, modifier = modifier)
                }
                InteriorInicio.OBJETIVOS -> {
                    PantallaObjetivos(app, alVolver = { interior = null }, modifier = modifier)
                }
                null -> Unit
            }
        }
        return
    }

    // Cada paso lleva justo al sitio donde se hace: otra pestaña, la pantalla de cuentas o una de Ajustes.
    val abrirPaso: (Paso) -> Unit = { paso ->
        when (paso) {
            Paso.CLAVE -> alAbrirAjustes?.invoke(SeccionAjustes.CLAVES)
            Paso.BANCO -> {
                cuentaInterior = null
                interior = InteriorInicio.CUENTAS
            }
            Paso.CARTERA -> alAbrirCartera?.invoke()
            Paso.EMPAREJAR -> alAbrirAjustes?.invoke(SeccionAjustes.SINCRONIZAR)
            Paso.AVISOS -> alAbrirAjustes?.invoke(SeccionAjustes.AVISOS)
        }
    }

    val nombres = nombresVista { app.preferencias.nombre(it) }
    val alElegirVista = { nueva: Vista -> app.preferencias.elegirVista(nueva) }
    // Inicio sale entero de una vez, cuando ya están las cifras, las del mes, las cuentas y los primeros pasos: así no se
    // mueve nada debajo del dedo mientras van llegando.
    val susPasos = pasos
    val susCuentas = cuentas
    val listo = estado.takeIf { totalesDelMes != null }
    // También se espera al presupuesto del mes y a las tarjetas de otros módulos que calculan lo suyo aparte, si la
    // persona las tiene a la vista: llegarían un instante después y empujarían a las demás. No son lo principal: si algo
    // de esto tarda o falla, Inicio sale sin ello al cabo de un momento y aparece cuando llegue.
    val visibles = disposicion.visibles
    val faltaPresupuesto = TarjetaInicio.ESTE_MES in visibles && presupuestosDelMes == null
    val faltaDestacados = (TarjetaInicio.DESTACADOS in visibles || TarjetaInicio.PROXIMOS in visibles) &&
        recordarDestacadosDeInicio(app).value == null
    val faltaConjunta = TarjetaInicio.CONJUNTA in visibles && recordarConjuntaDeInicio(app).value == null
    val faltanObjetivos = TarjetaInicio.OBJETIVOS in visibles && !objetivosDeInicioListos(app)
    var esperaAgotada by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(ESPERA_TARJETAS_MS)
        esperaAgotada = true
    }
    val faltanTarjetas = !esperaAgotada && (faltaPresupuesto || faltaDestacados || faltaConjunta || faltanObjetivos)

    if (listo == null || susPasos == null || susCuentas == null || faltanTarjetas) {
        // Aún no hay nada calculado: se pinta el esqueleto de Inicio en vez de ceros y «aún no hay ETF», que no es
        // verdad. Sin la columna que se desplaza, para que su posición guardada siga valiendo cuando llegue el contenido,
        // y sin botones: al llegar se cambia todo lo pintado, y un toque dado justo entonces se perdería.
        Column(modifier.fillMaxSize().padding(horizontal = Espacio.l, vertical = Espacio.m)) { EsqueletoInicio() }
    } else {
        val pasosALaVista = susPasos.takeIf { !it.completos && !pasosCerrados }
        val tirar = rememberPullToRefreshState()
        val actualizando = actualizacion is EstadoActualizacion.EnCurso
        PullToRefreshBox(
            isRefreshing = actualizando,
            // En el ámbito de la app: termina aunque se cambie de pestaña a medias, y al volver dice cómo fue.
            onRefresh = { app.ambito.launch { actualizador.actualizar() } },
            modifier = modifier.fillMaxSize(),
            state = tirar,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = tirar,
                    isRefreshing = actualizando,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
        ) {
            Column(
                Modifier.fillMaxSize().verticalScroll(desplazamiento).padding(horizontal = Espacio.l, vertical = Espacio.m),
                verticalArrangement = Arrangement.spacedBy(Espacio.l),
            ) {
                if (vacio) {
                    if (pasosALaVista != null) Bienvenida(app.preferencias.yo?.let(app.preferencias::nombre))
                    LineaDeEstado(app, actualizacion, susCuentas, vista, alVisto = actualizador::visto)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                        SelectorVista(vista, nombres, alElegirVista)
                        LineaDeEstado(app, actualizacion, susCuentas, vista, alVisto = actualizador::visto)
                    }
                }

                if (pasosALaVista != null) {
                    // Con la app vacía los pasos son lo único que hay y van enteros; con tarjetas debajo, solo lo que
                    // falta y en una línea, para que no le quiten el sitio al patrimonio.
                    TarjetaPrimerosPasos(
                        pasosALaVista,
                        abrirPaso,
                        alCerrar = { app.preferencias.cerrarPrimerosPasos(true) },
                        compacta = !vacio,
                    )
                }

                if (vacio) {
                    // Con los pasos cerrados queda dicho por qué no hay nada, y cómo volver a ellos.
                    if (pasosALaVista == null) {
                        EstadoVacio(
                            stringResource(R.string.inicio_vacio_titulo),
                            stringResource(R.string.inicio_vacio_texto),
                            accion = (stringResource(R.string.inicio_vacio_accion) to { app.preferencias.cerrarPrimerosPasos(false) })
                                .takeIf { !susPasos.completos },
                        )
                    }
                } else {
                    if (alAbrirCartera != null && (planesSinEtf > 0 || comprasSinEtf > 0)) {
                        PendienteEnCartera(planesSinEtf, comprasSinEtf, alAbrirCartera)
                    }

                    AnimatedContent(
                        targetState = vista,
                        transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                        label = "vista",
                    ) { v ->
                        // Todo lo de la vista ya está calculado: aquí solo se elige, y el fundido no enseña nada a medias.
                        val cifras = listo.cifras.getValue(v)
                        // Las tres tarjetas de la cartera comparten un aviso cuando no hay nada que pintar (la vista conjunta no
                        // tiene cartera, o aún no hay ETF): sale una sola vez, en el sitio de la primera de ellas que se vea.
                        val sinDatosDeCartera = !cifras.conCartera || (cifras.etfs.isEmpty() && cifras.sinAsignar == Dinero.CERO)
                        val primeraDeCartera = visibles.firstOrNull { it in TARJETAS_DE_CARTERA }
                        Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
                            visibles.forEach { tarjeta ->
                                when (tarjeta) {
                                    TarjetaInicio.PATRIMONIO -> Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                                        Resumen(cifras, nombres.getValue(v), listo.rentabilidad[v], calculandoTir = v !in listo.rentabilidad)
                                        // Sin compras deducidas no hay nada estimado que quitar: el interruptor sobraría.
                                        if (listo.hayEstimaciones && cifras.conCartera) {
                                            FilaEstimaciones(conEstimaciones) { conEstimaciones = it }
                                        }
                                    }
                                    TarjetaInicio.MERCADO -> TarjetaMercado(listo.mercado[v].orEmpty(), alAbrir = alAbrirCartera)
                                    TarjetaInicio.ESTE_MES -> TarjetaEsteMes(
                                        mes,
                                        totalesDelMes?.get(v),
                                        presupuestosDelMes?.get(v),
                                        alAbrir = alAbrirMovimientos,
                                    )
                                    TarjetaInicio.CUENTAS -> TarjetaCuentasInicio(
                                        cuentas,
                                        v,
                                        alAbrirCuenta = {
                                            cuentaInterior = it
                                            interior = InteriorInicio.CUENTAS
                                        },
                                        alGestionar = {
                                            cuentaInterior = null
                                            interior = InteriorInicio.CUENTAS
                                        },
                                    )
                                    TarjetaInicio.DESTACADOS -> TarjetaDestacados(app, v, alAbrirMovimientos = alAbrirMovimientos)
                                    TarjetaInicio.PROXIMOS -> TarjetaProximosCargos(app, v)
                                    TarjetaInicio.CONJUNTA -> TarjetaConjunta(app, v, alAbrir = { interior = InteriorInicio.CONJUNTA })
                                    TarjetaInicio.OBJETIVOS -> TarjetaObjetivos(app, v, alAbrir = { interior = InteriorInicio.OBJETIVOS })
                                    TarjetaInicio.EVOLUCION -> Evolucion(listo, v, nombres.getValue(v), hoy)
                                    TarjetaInicio.REPARTO, TarjetaInicio.GANANCIA, TarjetaInicio.DETALLE -> {
                                        if (sinDatosDeCartera) {
                                            if (tarjeta == primeraDeCartera) SinCartera(cifras.conCartera)
                                        } else if (tarjeta == TarjetaInicio.REPARTO) {
                                            RepartoCartera(cifras, fondos)
                                        } else if (tarjeta == TarjetaInicio.GANANCIA) {
                                            GananciaPorEtf(cifras)
                                        } else {
                                            DetalleEtf(cifras)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    TextButton(onClick = { personalizando = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Icon(painterResource(R.drawable.ic_editar), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.inicio_personalizar), Modifier.padding(start = Espacio.s))
                    }
                }
            }
        }
    }

    if (personalizando) {
        DialogoPersonalizarInicio(
            disposicion = disposicion,
            alCambiar = {
                disposicion = it
                app.preferencias.disposicionInicio = it.aTexto()
            },
            alCerrar = { personalizando = false },
        )
    }
}

/** Las pantallas que se abren dentro de la pestaña Inicio, en lugar de ella. */
internal enum class InteriorInicio { CUENTAS, CONJUNTA, OBJETIVOS }

private val TARJETAS_DE_CARTERA = setOf(TarjetaInicio.REPARTO, TarjetaInicio.GANANCIA, TarjetaInicio.DETALLE)

/** Lo que dura a la vista el resultado de una actualización antes de irse solo. */
private const val DURACION_RESULTADO_MS = 4_000L

/** Lo más que Inicio espera al presupuesto del mes y a las tarjetas de otros módulos antes de salir sin ellos. */
private const val ESPERA_TARJETAS_MS = 2_000L

/**
 * Una línea muy discreta debajo del selector de vista: lo frescos que están los datos de las cuentas de [vista]
 * («Actualizado hace 35 min») y, mientras se actualiza y un momento después, cómo va o cómo ha ido. Sin nada que decir
 * no ocupa sitio. El resultado se va solo ([alVisto]).
 */
@Composable
private fun LineaDeEstado(app: AppConjunta, actualizacion: EstadoActualizacion, cuentas: List<CuentaE>, vista: Vista, alVisto: () -> Unit) {
    val leyendoFlujo = remember(app) { lecturaDeBancosEnMarcha(app) }
    val leyendo by leyendoFlujo.collectAsStateWithLifecycle(false)
    val ahora by horaDeAhora()
    val desde = remember(cuentas, vista) { frescura(cuentas, vista) }
    LaunchedEffect(actualizacion) {
        if (actualizacion is EstadoActualizacion.Terminada) {
            delay(DURACION_RESULTADO_MS)
            alVisto()
        }
    }
    val texto = when {
        actualizacion is EstadoActualizacion.EnCurso -> stringResource(R.string.actualizar_en_curso)
        actualizacion is EstadoActualizacion.Terminada -> textoResultado(actualizacion.resultado)
        leyendo -> stringResource(R.string.inicio_leyendo_bancos)
        desde != null -> stringResource(R.string.inicio_actualizado, textoHace(Hace.entre(desde, ahora)))
        else -> return
    }
    Text(
        texto,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        // El resultado de actualizar se anuncia; la frescura, que cambia sola cada minuto, no.
        modifier = Modifier
            .padding(horizontal = Espacio.xs)
            .then(if (actualizacion is EstadoActualizacion.Terminada) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
    )
}

@Composable
private fun textoResultado(resultado: ResultadoActualizar): String = stringResource(
    when (resultado) {
        ResultadoActualizar.AL_DIA -> R.string.actualizar_al_dia
        ResultadoActualizar.NADA_QUE_ACTUALIZAR -> R.string.actualizar_nada
        ResultadoActualizar.SIN_CONEXION -> R.string.actualizar_sin_conexion
        ResultadoActualizar.BANCOS_CON_FALLOS -> R.string.actualizar_bancos_fallo
        ResultadoActualizar.SIGUE_EN_SEGUNDO_PLANO -> R.string.actualizar_sigue
        ResultadoActualizar.BUZON_CON_FALLO -> R.string.actualizar_buzon_fallo
    },
)

/** El saludo de una app recién instalada, encima de los primeros pasos: a quién y qué va a salir aquí. */
@Composable
private fun Bienvenida(nombre: String?) {
    Column(Modifier.padding(horizontal = Espacio.xs), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Text(
            if (nombre.isNullOrBlank()) stringResource(R.string.inicio_hola_sin_nombre) else stringResource(R.string.inicio_hola, nombre),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.inicio_bienvenida_texto),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Lo que se ve mientras llegan las primeras cifras: el sitio del selector de vista, de la tarjeta del patrimonio, del
 * mes y de las cuentas, sin una sola cifra.
 */
@Composable
internal fun EsqueletoInicio() {
    Esqueleto {
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            repeat(Vista.entries.size) { Hueso(Modifier.size(width = 76.dp, height = 32.dp), CircleShape) }
        }
        Hueso(Modifier.fillMaxWidth().height(228.dp), MaterialTheme.shapes.extraLarge)
        Hueso(Modifier.fillMaxWidth(0.35f).height(18.dp))
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                repeat(2) { Hueso(Modifier.weight(1f).height(68.dp), MaterialTheme.shapes.medium) }
            }
        }
        Hueso(Modifier.fillMaxWidth(0.3f).height(18.dp))
        repeat(3) { HuesoDeFila() }
    }
}

/** Aviso en lugar de las tarjetas de la cartera: la vista conjunta no tiene cartera, o aún no hay ningún ETF. */
@Composable
private fun SinCartera(conCartera: Boolean) {
    Tarjeta {
        if (conCartera) {
            EstadoVacio(stringResource(R.string.panel_sin_etf), stringResource(R.string.diseno_sin_etf_texto), compacto = true)
        } else {
            EstadoVacio(stringResource(R.string.panel_sin_cartera), stringResource(R.string.diseno_conjunta_sin_cartera), compacto = true)
        }
    }
}

/** Nombre de cada tarjeta de Inicio, para elegirlas. */
@Composable
private fun nombreTarjeta(tarjeta: TarjetaInicio): String = stringResource(
    when (tarjeta) {
        TarjetaInicio.PATRIMONIO -> R.string.inicio_tarjeta_patrimonio
        TarjetaInicio.MERCADO -> R.string.inicio_tarjeta_mercado
        TarjetaInicio.ESTE_MES -> R.string.inicio_tarjeta_este_mes
        TarjetaInicio.CUENTAS -> R.string.inicio_tarjeta_cuentas
        TarjetaInicio.DESTACADOS -> R.string.inicio_tarjeta_destacados
        TarjetaInicio.PROXIMOS -> R.string.inicio_tarjeta_proximos
        TarjetaInicio.CONJUNTA -> R.string.inicio_tarjeta_conjunta
        TarjetaInicio.OBJETIVOS -> R.string.inicio_tarjeta_objetivos
        TarjetaInicio.EVOLUCION -> R.string.inicio_tarjeta_evolucion
        TarjetaInicio.REPARTO -> R.string.inicio_tarjeta_reparto
        TarjetaInicio.GANANCIA -> R.string.inicio_tarjeta_ganancia
        TarjetaInicio.DETALLE -> R.string.inicio_tarjeta_detalle
    },
)

/**
 * Elegir qué tarjetas salen en Inicio y en qué orden: un interruptor para mostrar u ocultar cada una y dos flechas
 * para subirla o bajarla. Cada cambio se aplica y se guarda al momento. La lista se desplaza dentro del diálogo si no
 * cabe; los botones de abajo se quedan siempre a la vista.
 */
@Composable
private fun DialogoPersonalizarInicio(
    disposicion: DisposicionInicio,
    alCambiar: (DisposicionInicio) -> Unit,
    alCerrar: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.inicio_personalizar)) },
        text = {
            val lista = rememberScrollState()
            Column {
                Text(
                    stringResource(R.string.inicio_personalizar_ayuda),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Espacio.s),
                )
                // Una línea arriba y otra abajo mientras quede lista por ver en ese lado: sin ellas, en un móvil bajo
                // la lista parece acabarse donde se corta.
                LineaDeCorte(visible = lista.canScrollBackward)
                Column(Modifier.weight(1f, fill = false).verticalScroll(lista)) {
                    disposicion.orden.forEach { tarjeta ->
                        val nombre = nombreTarjeta(tarjeta)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = disposicion.estaVisible(tarjeta),
                                onCheckedChange = { alCambiar(disposicion.mostrar(tarjeta, it)) },
                                modifier = Modifier.semantics { contentDescription = nombre },
                            )
                            Text(
                                nombre,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f).padding(horizontal = Espacio.m),
                            )
                            IconButton(onClick = { alCambiar(disposicion.subir(tarjeta)) }, enabled = disposicion.puedeSubir(tarjeta)) {
                                Icon(
                                    painterResource(R.drawable.ic_chevron_izquierda),
                                    contentDescription = stringResource(R.string.inicio_subir, nombre),
                                    modifier = Modifier.rotate(90f),
                                )
                            }
                            IconButton(onClick = { alCambiar(disposicion.bajar(tarjeta)) }, enabled = disposicion.puedeBajar(tarjeta)) {
                                Icon(
                                    painterResource(R.drawable.ic_chevron_derecha),
                                    contentDescription = stringResource(R.string.inicio_bajar, nombre),
                                    modifier = Modifier.rotate(90f),
                                )
                            }
                        }
                    }
                }
                LineaDeCorte(visible = lista.canScrollForward)
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.inicio_personalizar_hecho)) } },
        dismissButton = {
            TextButton(onClick = { alCambiar(DisposicionInicio.POR_DEFECTO) }) {
                Text(stringResource(R.string.inicio_personalizar_restablecer))
            }
        },
    )
}

/** La línea que marca que una lista sigue por ese lado. Ocupa su sitio aunque no se vea, para que nada salte. */
@Composable
private fun LineaDeCorte(visible: Boolean) {
    HorizontalDivider(color = if (visible) MaterialTheme.colorScheme.outlineVariant else Color.Transparent)
}

/**
 * Tarjeta verde con el patrimonio, lo que hay en cuentas y en cartera, la ganancia sobre lo aportado y, si hay base,
 * la rentabilidad que cuenta cuándo entró cada euro: al año con un año de datos o más, y acumulada si hay menos.
 * Con [calculandoTir] la rentabilidad aún no ha llegado: se guarda su sitio para que la tarjeta no salte al llegar.
 * Con los importes ocultos se quedan los porcentajes, que no dicen cuánto hay.
 */
@Composable
private fun Resumen(cifras: CifrasPanel, nombreVista: String, tir: RentabilidadCartera?, calculandoTir: Boolean) {
    TarjetaDestacada {
        Text(
            stringResource(R.string.diseno_patrimonio_de, nombreVista),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.85f),
        )
        Text(cifras.patrimonio.enPantalla(), style = MaterialTheme.typography.displaySmall, color = Color.White)
        if (cifras.estimada) MarcaEstimado(sobreDestacado = true)
        Row(Modifier.fillMaxWidth().padding(top = Espacio.s), horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
            MiniCifra(stringResource(R.string.panel_cuentas), cifras.efectivo.enPantalla(), Modifier.weight(1f))
            if (cifras.conCartera) MiniCifra(stringResource(R.string.panel_cartera), cifras.valor.enPantalla(), Modifier.weight(1f))
        }
        // Sin nada invertido no hay ganancia de la que hablar: un «0,00 € sobre 0,00 € invertidos» solo estorba.
        if (cifras.conCartera && (cifras.invertido != Dinero.CERO || cifras.valor != Dinero.CERO)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ChipVariacion(cifras.ganancia, cifras.rentabilidad, sobreDestacado = true)
                Text(
                    stringResource(R.string.diseno_sobre_invertido, importeEnPantalla(cifras.invertido.formatear())),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
            if (tir != null) {
                val anual = tir.anual
                Text(
                    if (anual != null) {
                        stringResource(R.string.inicio_tir_anual, Panel.porcentaje(anual))
                    } else {
                        stringResource(R.string.inicio_tir_periodo, Fechas.corta(tir.desde), Panel.porcentaje(tir.periodo))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            } else if (calculandoTir && cifras.valor.centimos > 0) {
                // Sin valor en la cartera no hay rentabilidad que esperar: ahí no se guarda el sitio.
                Text(
                    stringResource(R.string.inicio_tir_anual, "…"),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun MiniCifra(etiqueta: String, valor: String, modifier: Modifier) {
    Column(modifier) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
        Text(valor, style = MaterialTheme.typography.titleMedium, color = Color.White)
    }
}

/**
 * El interruptor de las estimaciones, pegado a la tarjeta del patrimonio a la que afecta y sin tarjeta propia, para que
 * no compita con ella.
 */
@Composable
private fun FilaEstimaciones(activas: Boolean, alCambiar: (Boolean) -> Unit) {
    val nombre = stringResource(R.string.panel_con_estimaciones)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Column(Modifier.weight(1f)) {
            Text(nombre, style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.panel_estimado),
                style = MaterialTheme.typography.bodySmall,
                color = Conjunta.colores.estimado,
            )
        }
        Switch(checked = activas, onCheckedChange = alCambiar, modifier = Modifier.semantics { contentDescription = nombre })
    }
}

private enum class ModoEvolucion { PATRIMONIO, CARTERA }

/**
 * Evolución con las fotos diarias. En el total, patrimonio o cartera (con lo invertido); en cada persona, su cartera.
 * Los puntos llegan ya ordenados y montados en [estado]: aquí solo se eligen y se les pone nombre y color.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Evolucion(estado: EstadoInicio, vista: Vista, nombreVista: String, hoy: LocalDate) {
    if (vista == Vista.CONJUNTA) return
    var modo by rememberSaveable { mutableStateOf(ModoEvolucion.PATRIMONIO) }
    val modoReal = if (vista == Vista.TOTAL) modo else ModoEvolucion.CARTERA
    val principal = MaterialTheme.colorScheme.primary
    val invertido = Conjunta.colores.serie(2)
    val textoValor = stringResource(R.string.diseno_valor)
    val textoInvertido = stringResource(R.string.panel_invertido)
    val textoPatrimonio = stringResource(R.string.panel_patrimonio)
    val series = remember(vista, modoReal, principal, invertido, textoValor, textoInvertido, textoPatrimonio) {
        when {
            modoReal == ModoEvolucion.PATRIMONIO -> listOf(SerieEvolucion(textoPatrimonio, principal))
            vista == Vista.TOTAL -> listOf(
                SerieEvolucion(textoValor, principal),
                SerieEvolucion(textoInvertido, invertido, conArea = false, discontinua = true),
            )
            else -> listOf(SerieEvolucion(textoValor, principal))
        }
    }
    val puntos = if (modoReal == ModoEvolucion.PATRIMONIO) estado.evolucionPatrimonio else estado.evolucionCartera.getValue(vista)
    TarjetaEvolucion(
        titulo = stringResource(if (modoReal == ModoEvolucion.PATRIMONIO) R.string.diseno_evolucion_patrimonio else R.string.panel_evolucion),
        subtitulo = nombreVista,
        series = series,
        puntos = puntos,
        hoy = hoy,
        extra = if (vista != Vista.TOTAL) null else {
            {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ModoEvolucion.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = modo == m,
                            onClick = { modo = m },
                            shape = SegmentedButtonDefaults.itemShape(i, ModoEvolucion.entries.size),
                        ) {
                            Text(stringResource(if (m == ModoEvolucion.PATRIMONIO) R.string.panel_patrimonio else R.string.panel_cartera))
                        }
                    }
                }
            }
        },
    )
}

/** Aviso de lo que espera una decisión en Cartera. Al tocarlo se va a esa pestaña. */
@Composable
private fun PendienteEnCartera(planesSinEtf: Int, comprasSinEtf: Int, alAbrir: () -> Unit) {
    val detalle = listOfNotNull(
        pluralStringResource(R.plurals.inicio_pendiente_planes, planesSinEtf, planesSinEtf).takeIf { planesSinEtf > 0 },
        pluralStringResource(R.plurals.inicio_pendiente_compras, comprasSinEtf, comprasSinEtf).takeIf { comprasSinEtf > 0 },
    ).joinToString(" · ")
    Tarjeta(alTocar = alAbrir) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(R.drawable.ic_info, Conjunta.colores.estimado, tamano = 36.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.inicio_pendiente_titulo), style = MaterialTheme.typography.titleSmall)
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
