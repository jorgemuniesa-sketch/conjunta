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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.PantallaCuentasInterior
import es.carteraconjunta.app.bancos.TarjetaCuentasInicio
import es.carteraconjunta.app.bancos.recordarCuentasDeInicio
import es.carteraconjunta.app.bancos.cuentaQueRepiteElPatrimonio
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.destacados.TarjetaDestacados
import es.carteraconjunta.app.destacados.TarjetaProximosCargos
import es.carteraconjunta.app.destacados.recordarDestacadosDeInicio
import es.carteraconjunta.app.movimientos.TarjetaEsteMes
import es.carteraconjunta.app.movimientos.recordarPresupuestosDelMes
import es.carteraconjunta.app.movimientos.recordarTotalesDelMes
import es.carteraconjunta.app.objetivos.PantallaObjetivos
import es.carteraconjunta.app.objetivos.TarjetaObjetivos
import es.carteraconjunta.app.objetivos.objetivosDeInicioListos
import es.carteraconjunta.app.pareja.PantallaConjunta
import es.carteraconjunta.app.pareja.TarjetaConjunta
import es.carteraconjunta.app.pareja.recordarConjuntaDeInicio
import es.carteraconjunta.app.patrimonio.patrimonio
import es.carteraconjunta.app.ui.BotonPersonalizar
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.EditorDePantalla
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.SeccionAjustes
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.ComposicionPatrimonio
import es.carteraconjunta.app.ui.componentes.ConInterior
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.Hace
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Portada
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.componentes.variacionEnPantalla
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.textoHace
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.app.ui.graficos.SerieEvolucion
import es.carteraconjunta.app.ui.graficos.TarjetaEvolucion
import es.carteraconjunta.app.ui.inicio.EstadoActualizacion
import es.carteraconjunta.app.ui.inicio.Paso
import es.carteraconjunta.app.ui.inicio.ResultadoActualizar
import es.carteraconjunta.app.ui.inicio.TarjetaPrimerosPasos
import es.carteraconjunta.app.ui.inicio.actualizadorInicio
import es.carteraconjunta.app.ui.inicio.lecturaDeBancosEnMarcha
import es.carteraconjunta.app.ui.inicio.recordarPrimerosPasos
import es.carteraconjunta.app.ui.recordarDisposicion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.inversiones.RentabilidadCartera
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicReference

/**
 * Pestaña Inicio: de la vista elegida, el patrimonio, el mes en curso, la evolución, el reparto de la cartera y la
 * ganancia por ETF. Cada persona elige en su móvil qué tarjetas salen y en qué orden (`Disposicion` de
 * [PantallaPersonalizable.INICIO], con el editor común de `ui/Personalizar.kt`).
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
    cuentaPedida: String? = null,
    alAbrirCuentaPedida: () -> Unit = {},
) {
    val fondos by app.cartera.fondos.collectAsStateWithLifecycle(emptyList())
    // La vista es la de toda la app: la que se elija aquí es la de Movimientos y el buscador, y se recuerda.
    val vista = vistaElegida(app)
    // Qué tarjetas salen y en qué orden: se cambia aquí abajo o en Ajustes > Apariencia, y se ve al momento.
    val disposicion = recordarDisposicion(app, PantallaPersonalizable.INICIO)
    var personalizando by rememberSaveable { mutableStateOf(false) }
    // La pantalla interior de Inicio que está abierta (cuentas, conjunta, objetivos), o ninguna.
    var interior by rememberSaveable { mutableStateOf<InteriorInicio?>(null) }
    // Si se llega a las cuentas tocando una en concreto, su identificador: la pantalla se abre en su detalle.
    var cuentaInterior by rememberSaveable { mutableStateOf<String?>(null) }
    // Una cuenta pedida desde fuera (tocar su fila en el widget «Cuentas»): se abre en su detalle, como al tocarla aquí.
    LaunchedEffect(cuentaPedida) {
        if (cuentaPedida != null) {
            cuentaInterior = cuentaPedida
            interior = InteriorInicio.CUENTAS
            alAbrirCuentaPedida()
        }
    }
    val desplazamiento = rememberScrollState()
    // El día con el que se valora: cambia solo a medianoche aunque Inicio siga abierto toda la noche.
    val hoy by recordarHoy()
    val mes = remember(hoy) { YearMonth.from(hoy) }
    val calculo = LocalCalculo.current
    // La valoración, las cifras de cada vista, la rentabilidad y la evolución se calculan fuera del hilo de la pantalla.
    // null mientras llega lo primero. Al cambiar el día se deja de esperar el cálculo anterior.
    val flujoEstado = remember(app, hoy, calculo) {
        // Al volver a la app se vuelve a leer todo: la rentabilidad que ya se veía sigue hasta que llega la nueva.
        val ultimaRentabilidad = AtomicReference(emptyMap<Vista, RentabilidadCartera?>())
        // Lo que espera una decisión en Cartera se cuenta como allí, con sus ETF, sus planes y las salidas de inversión.
        val cartera = app.cartera
        val deLaCartera = combine(cartera.fondos, cartera.planes, cartera.inversiones) { f, p, m -> DeLaCartera(f, p, m) }
        estadosDeInicio(app.panel.datos, hoy, { ultimaRentabilidad.get() }, deLaCartera) { app.preferencias.vista.value }
            .onEach { ultimaRentabilidad.set(it.rentabilidad) }
            .flowOn(calculo)
    }
    val estado by flujoEstado.collectAsStateWithLifecycle(null)
    // Las cifras del mes y las cuentas se leen una sola vez para las cuatro vistas: al cambiar de vista ya están ahí.
    val totalesDelMes by recordarTotalesDelMes(app, mes)
    val presupuestosDelMes by recordarPresupuestosDelMes(app, mes)
    val cuentas by recordarCuentasDeInicio(app)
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
    // de esto tarda o falla, Inicio sale sin ello al cabo de un momento y aparece cuando llegue. Se leen aquí, fuera de
    // la transición a las pantallas interiores, para que al volver de una ya estén y no se vea otra vez el esqueleto.
    val visibles = disposicion.visibles
    val faltaPresupuesto = TarjetaInicio.ESTE_MES in visibles && presupuestosDelMes == null
    // Lo que falta por llegar este mes: lo pintan «Destacado» y «Próximos cargos», y «Este mes» cuenta con ello para
    // el ahorro previsto. Una sola previsión para las tres.
    val conPrevision = TarjetaInicio.DESTACADOS in visibles || TarjetaInicio.PROXIMOS in visibles || TarjetaInicio.ESTE_MES in visibles
    val deDestacados = if (conPrevision) recordarDestacadosDeInicio(app).value else null
    val faltaDestacados = conPrevision && deDestacados == null
    val conjunta = if (TarjetaInicio.CONJUNTA in visibles) recordarConjuntaDeInicio(app).value else null
    val faltaConjunta = TarjetaInicio.CONJUNTA in visibles && conjunta == null
    // La evolución del patrimonio es la de su pantalla (semana a semana, con los saldos rehechos con los movimientos): la
    // misma cifra y el mismo «desde» en las dos. Solo se calcula si la tarjeta está a la vista.
    val patrimonios = if (TarjetaInicio.EVOLUCION in visibles) app.patrimonio.estado.collectAsStateWithLifecycle().value else null
    val faltaPatrimonio = TarjetaInicio.EVOLUCION in visibles && patrimonios == null
    val evolucionPatrimonio = remember(patrimonios) {
        patrimonios?.get(Vista.TOTAL)?.evolucion.orEmpty().map { PuntoEvolucion(it.fecha, listOf(it.total)) }
    }
    val faltanObjetivos = (TarjetaInicio.OBJETIVOS in visibles && !objetivosDeInicioListos(app)) ||
        (TarjetaInicio.COLCHON in visibles && !es.carteraconjunta.app.objetivos.colchonDeInicioListo(app))
    var esperaAgotada by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(ESPERA_TARJETAS_MS)
        esperaAgotada = true
    }
    val faltanTarjetas = !esperaAgotada && (faltaPresupuesto || faltaDestacados || faltaConjunta || faltanObjetivos || faltaPatrimonio)
    val pasosALaVista = susPasos?.takeIf { !it.completos && !pasosCerrados }
    val tirar = rememberPullToRefreshState()
    val actualizando = actualizacion is EstadoActualizacion.EnCurso
    // Un desplazamiento que no es de un dedo (el de TalkBack, «subir» estando arriba) puede dejar el indicador a medio
    // tirar: nadie lo suelta, y se quedaba asomando bajo el selector. Al pararse la lista sin actualizar, vuelve a su sitio.
    // Un dedo que suelta ya lo devuelve él (está animándose) o actualiza.
    LaunchedEffect(desplazamiento.isScrollInProgress, actualizando) {
        if (!desplazamiento.isScrollInProgress && !actualizando && !tirar.isAnimating && tirar.distanceFraction > 0f) {
            tirar.animateToHidden()
        }
    }
    val haptico = LocalHapticFeedback.current

    // Las pantallas interiores de Inicio se pintan en su lugar y entran desde la derecha: al volver, Inicio sigue donde
    // estaba. Quien entra en una va a ver sus cifras: ocultar los importes es cosa de las tarjetas de Inicio.
    ConInterior(
        interior,
        modifier,
        principal = {
            if (listo == null || susPasos == null || susCuentas == null || faltanTarjetas) {
                // Aún no hay nada calculado: se pinta el esqueleto de Inicio en vez de ceros y «aún no hay ETF», que no
                // es verdad. Sin la columna que se desplaza, para que su posición guardada siga valiendo cuando llegue el
                // contenido, y sin botones: al llegar se cambia todo lo pintado, y un toque dado justo entonces se perdería.
                Column(Modifier.fillMaxSize().padding(horizontal = Espacio.margen, vertical = Espacio.s)) { EsqueletoInicio() }
            } else {
                PullToRefreshBox(
                    isRefreshing = actualizando,
                    // En el ámbito de la app: termina aunque se cambie de pestaña a medias, y al volver dice cómo fue.
                    onRefresh = {
                        haptico.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        app.ambito.launch { actualizador.actualizar() }
                    },
                    modifier = Modifier.fillMaxSize(),
                    state = tirar,
                    indicator = { IndicadorActualizar(tirar, actualizando, Modifier.align(Alignment.TopCenter)) },
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(desplazamiento)
                            .padding(horizontal = Espacio.margen)
                            .padding(top = Espacio.xs, bottom = Espacio.xxl),
                        verticalArrangement = Arrangement.spacedBy(Espacio.entreTarjetas),
                    ) {
                        if (vacio) {
                            if (pasosALaVista != null) Bienvenida(app.preferencias.yo?.let(app.preferencias::nombre))
                            LineaDeEstado(app, actualizacion, susCuentas, vista, alVisto = actualizador::visto)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                                SelectorVista(vista, nombres, alElegirVista)
                                LineaDeEstado(app, actualizacion, susCuentas, vista, alVisto = actualizador::visto)
                            }
                        }

                        if (pasosALaVista != null) {
                            // Con la app vacía los pasos son lo único que hay y van enteros; con tarjetas debajo, solo lo
                            // que falta y en una línea, para que no le quiten el sitio al patrimonio.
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
                            // Lo que espera una decisión en Cartera, con las mismas palabras que la línea de allí. Se avisa
                            // aquí, que es donde se entra a la app.
                            val porDecidir = estado?.porDecidir ?: 0
                            if (alAbrirCartera != null && porDecidir > 0) {
                                // Cartera se abre con lo pendiente ya desplegado y a la vista.
                                PendienteEnCartera(porDecidir) {
                                    app.pendientePedido().value = true
                                    alAbrirCartera()
                                }
                            }

                            AnimatedContent(
                                targetState = vista,
                                transitionSpec = {
                                    fadeIn(tween(Movimiento.MEDIO, delayMillis = 40, easing = Movimiento.Llegada)) togetherWith
                                        fadeOut(tween(Movimiento.CORTO, easing = Movimiento.Salida))
                                },
                                label = "vista",
                            ) { v ->
                                // Todo lo de la vista ya está calculado: aquí solo se elige, y el fundido no enseña nada a medias.
                                val cifras = listo.cifras.getValue(v)
                                // Las tres tarjetas de la cartera comparten un aviso cuando aún no hay ETF: sale una sola vez, en
                                // el sitio de la primera de ellas que se vea.
                                val sinDatosDeCartera = cifras.etfs.isEmpty() && cifras.sinAsignar == Dinero.CERO
                                val primeraDeCartera = visibles.firstOrNull { it in TARJETAS_DE_CARTERA }
                                // En la vista conjunta, «Cuenta conjunta» va en el sitio de «Este mes»: cuenta el mes en bruto
                                // (con los traspasos que la llenan) y lleva su presupuesto, y «Este mes», sin traspasos, solo
                                // diría que sale más de lo que entra. Si esa tarjeta está oculta o aún no hay cuenta conjunta,
                                // sale «Este mes».
                                val mesEnLaConjunta = v == Vista.CONJUNTA && conjunta?.hayConjunta == true
                                // En una vista sin cartera con una sola cuenta, el patrimonio ya es su saldo: «Cuentas» solo
                                // repetiría la cifra de la portada y no sale, y la portada abre esa cuenta en su lugar.
                                val cuentaDeLaPortada = cuentaQueRepiteElPatrimonio(cuentas, v)
                                    ?.takeIf { !cifras.conCartera && TarjetaInicio.PATRIMONIO in visibles }
                                Column(verticalArrangement = Arrangement.spacedBy(Espacio.entreTarjetas)) {
                                    visibles.forEach { tarjeta ->
                                        when (tarjeta) {
                                            TarjetaInicio.PATRIMONIO -> Resumen(
                                                cifras,
                                                nombres.getValue(v),
                                                listo.rentabilidad[v],
                                                calculandoTir = v !in listo.rentabilidad,
                                                alAbrir = {
                                                    if (cuentaDeLaPortada != null) {
                                                        cuentaInterior = cuentaDeLaPortada
                                                        interior = InteriorInicio.CUENTAS
                                                    } else {
                                                        interior = InteriorInicio.PATRIMONIO
                                                    }
                                                },
                                                abreLaCuenta = cuentaDeLaPortada != null,
                                            )
                                            TarjetaInicio.MERCADO -> TarjetaMercado(listo.mercado[v].orEmpty(), nombres.getValue(v), alAbrir = alAbrirCartera)
                                            TarjetaInicio.ESTE_MES -> if (mesEnLaConjunta) {
                                                // En su sitio, la de la conjunta, con el presupuesto del mes.
                                                TarjetaConjunta(
                                                    app,
                                                    v,
                                                    alAbrir = { interior = InteriorInicio.CONJUNTA },
                                                    presupuesto = presupuestosDelMes?.get(v),
                                                )
                                            } else {
                                                TarjetaEsteMes(
                                                    mes,
                                                    totalesDelMes?.get(v),
                                                    presupuestosDelMes?.get(v),
                                                    alAbrir = alAbrirMovimientos,
                                                    prevision = deDestacados?.get(v)?.prevision,
                                                )
                                            }
                                            TarjetaInicio.CUENTAS -> if (cuentaDeLaPortada == null) {
                                                TarjetaCuentasInicio(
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
                                            }
                                            TarjetaInicio.DESTACADOS -> TarjetaDestacados(app, v, alAbrirMovimientos = alAbrirMovimientos)
                                            TarjetaInicio.PROXIMOS -> TarjetaProximosCargos(app, v, alVerRecibos = { interior = InteriorInicio.RECIBOS })
                                            TarjetaInicio.CONJUNTA -> if (!mesEnLaConjunta || TarjetaInicio.ESTE_MES !in visibles) {
                                                TarjetaConjunta(app, v, alAbrir = { interior = InteriorInicio.CONJUNTA })
                                            }
                                            TarjetaInicio.OBJETIVOS -> TarjetaObjetivos(app, v, alAbrir = { interior = InteriorInicio.OBJETIVOS })
                                            TarjetaInicio.COLCHON -> es.carteraconjunta.app.objetivos.TarjetaColchon(app, v, alAbrir = { interior = InteriorInicio.COLCHON })
                                            TarjetaInicio.EVOLUCION -> Evolucion(listo, evolucionPatrimonio, v, nombres.getValue(v), hoy)
                                            TarjetaInicio.REPARTO, TarjetaInicio.GANANCIA, TarjetaInicio.DETALLE -> {
                                                // Una vista que no puede tener cartera (la conjunta) no pinta nada de ella:
                                                // ni las tarjetas ni un aviso de que no la tiene.
                                                if (!cifras.conCartera) return@forEach
                                                if (sinDatosDeCartera) {
                                                    if (tarjeta == primeraDeCartera) SinCartera()
                                                } else if (tarjeta == TarjetaInicio.REPARTO) {
                                                    // Cada cifra en una sola tarjeta: lo que vale cada ETF lo dice «Por ETF»
                                                    // y lo que vale la cartera, la portada.
                                                    RepartoCartera(
                                                        cifras,
                                                        fondos,
                                                        conImportes = TarjetaInicio.DETALLE !in visibles,
                                                        conTotal = TarjetaInicio.PATRIMONIO !in visibles,
                                                    )
                                                } else if (tarjeta == TarjetaInicio.GANANCIA) {
                                                    GananciaPorEtf(cifras)
                                                } else {
                                                    // La ganancia de cada ETF, si se ve, la dice su tarjeta.
                                                    DetalleEtf(cifras, conGanancia = TarjetaInicio.GANANCIA !in visibles)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            BotonPersonalizar(
                                stringResource(R.string.inicio_personalizar),
                                { personalizando = true },
                                Modifier.align(Alignment.CenterHorizontally),
                            )
                        }
                    }
                }
            }
        },
        pantalla = { abierta ->
            CompositionLocalProvider(LocalImportesOcultos provides false) {
                when (abierta) {
                    InteriorInicio.CUENTAS -> PantallaCuentasInterior(
                        app,
                        stringResource(R.string.inicio),
                        alVolver = { interior = null },
                        cuentaInicial = cuentaInterior,
                    )
                    InteriorInicio.CONJUNTA -> PantallaConjunta(app, alVolver = { interior = null })
                    InteriorInicio.OBJETIVOS -> PantallaObjetivos(app, alVolver = { interior = null })
                    InteriorInicio.PATRIMONIO -> es.carteraconjunta.app.patrimonio.PantallaPatrimonio(app, alVolver = { interior = null })
                    InteriorInicio.RECIBOS -> es.carteraconjunta.app.destacados.PantallaRecibos(app, alVolver = { interior = null })
                    InteriorInicio.COLCHON -> es.carteraconjunta.app.objetivos.PantallaColchon(app, alVolver = { interior = null })
                }
            }
        },
    )

    if (personalizando) EditorDePantalla(app, PantallaPersonalizable.INICIO, alCerrar = { personalizando = false })
}

/**
 * El indicador de tirar para actualizar: un círculo de la superficie de las tarjetas con el anillo en el verde de la
 * marca, que baja con el dedo y gira mientras se actualiza.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IndicadorActualizar(estado: PullToRefreshState, actualizando: Boolean, modifier: Modifier) {
    PullToRefreshDefaults.Indicator(
        state = estado,
        isRefreshing = actualizando,
        modifier = modifier,
        containerColor = colorTarjeta(),
        color = MaterialTheme.colorScheme.primary,
    )
}

/** Las pantallas que se abren dentro de la pestaña Inicio, en lugar de ella. */
internal enum class InteriorInicio { CUENTAS, CONJUNTA, OBJETIVOS, PATRIMONIO, RECIBOS, COLCHON }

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
        ResultadoActualizar.PRECIOS_CON_FALLOS -> R.string.actualizar_precios_fallo
        ResultadoActualizar.SIGUE_EN_SEGUNDO_PLANO -> R.string.actualizar_sigue
    },
)

/** El saludo de una app recién instalada, encima de los primeros pasos: a quién y qué va a salir aquí. */
@Composable
private fun Bienvenida(nombre: String?) {
    Column(Modifier.padding(top = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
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
 * Lo que se ve mientras llegan las primeras cifras: el sitio del selector de vista, de la portada del patrimonio, del
 * mes y de las cuentas, sin una sola cifra. Tiene la misma forma que Inicio, para que al llegar no salte nada.
 */
@Composable
internal fun EsqueletoInicio() {
    Esqueleto {
        Hueso(Modifier.fillMaxWidth().height(48.dp), CircleShape)
        Column(Modifier.padding(vertical = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Hueso(Modifier.fillMaxWidth(0.32f).height(14.dp))
            Hueso(Modifier.fillMaxWidth(0.72f).height(52.dp), MaterialTheme.shapes.medium)
            Hueso(Modifier.fillMaxWidth(0.5f).height(26.dp), CircleShape)
            Hueso(Modifier.fillMaxWidth().height(8.dp), CircleShape)
        }
        Hueso(Modifier.fillMaxWidth().height(208.dp), MaterialTheme.shapes.large)
        Hueso(Modifier.fillMaxWidth().height(168.dp), MaterialTheme.shapes.large)
    }
}

/** Aviso en lugar de las tarjetas de la cartera de una vista que puede tenerla y aún no tiene ningún ETF. */
@Composable
private fun SinCartera() {
    Tarjeta {
        EstadoVacio(stringResource(R.string.panel_sin_etf), stringResource(R.string.diseno_sin_etf_texto), compacto = true)
    }
}

/**
 * La portada de Inicio: el patrimonio de la vista, grande y al aire sobre el lienzo, sin tarjeta, y debajo de qué está
 * hecho ([ComposicionPatrimonio]): lo que hay en las cuentas y en la cartera, con los mismos nombres y colores que la
 * pantalla del patrimonio. La ganancia es de la cartera, no del patrimonio: va con ella, debajo de su fila, con lo
 * aportado y, si hay base, la rentabilidad que cuenta cuándo entró cada euro (al año con un año de datos o más; en
 * total si hay menos). Con [calculandoTir] la rentabilidad aún no ha llegado: se guarda su sitio para que nada salte.
 * Con los importes ocultos se quedan los porcentajes y la forma de la barra, que no dicen cuánto hay.
 */
@Composable
private fun Resumen(
    cifras: CifrasPanel,
    nombreVista: String,
    tir: RentabilidadCartera?,
    calculandoTir: Boolean,
    alAbrir: () -> Unit,
    abreLaCuenta: Boolean = false,
) {
    // Al tocarla se abre vuestro patrimonio: su evolución y en qué está, por tipo o por cuenta. Con [abreLaCuenta] (una
    // vista sin cartera con una sola cuenta), la pantalla de esa cuenta, que dice lo mismo y más.
    Portada(
        etiqueta = stringResource(R.string.diseno_patrimonio_de, nombreVista),
        cifra = cifras.patrimonio.enPantalla(),
        alTocar = alAbrir,
        accion = stringResource(if (abreLaCuenta) R.string.bancos_abrir_cuenta else R.string.inicio_ver_patrimonio),
        modifier = Modifier.padding(bottom = Espacio.xs),
    ) {
        // Sin nada invertido no hay ganancia de la que hablar: un «0,00 € sobre 0,00 € invertidos» solo estorba. Con
        // todo vendido, solo lo ganado al vender.
        val queda = cifras.invertido != Dinero.CERO || cifras.valor != Dinero.CERO
        val conGanancia = cifras.conCartera && (queda || cifras.realizada != Dinero.CERO)
        ComposicionPatrimonio(
            cuentas = cifras.efectivo,
            cartera = cifras.valor.takeIf { cifras.conCartera },
            modifier = Modifier.padding(top = Espacio.s),
            deLaCartera = if (!conGanancia) null else {
                {
                    if (queda) {
                        // Se lee junto y diciendo qué es: la pastilla sola («Sube +556,34 €») parecía una subida del
                        // patrimonio, que es la cifra grande de encima.
                        val invertido = importeEnPantalla(cifras.invertido.formatear())
                        val voz = stringResource(
                            when {
                                cifras.ganancia.centimos > 0 -> R.string.cartera_voz_ganancia
                                cifras.ganancia.centimos < 0 -> R.string.cartera_voz_perdida
                                else -> R.string.cartera_voz_ni_gana
                            },
                            variacionEnPantalla(cifras.ganancia, cifras.rentabilidad),
                            invertido,
                        )
                        FlowRow(
                            modifier = Modifier.clearAndSetSemantics { contentDescription = voz },
                            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                            verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            ChipVariacion(cifras.ganancia, cifras.rentabilidad)
                            Text(
                                stringResource(R.string.diseno_sobre_invertido, importeEnPantalla(cifras.invertido.formatear())),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    // La ganancia de arriba es la de lo que queda; lo ganado al vender ya volvió a las cuentas.
                    GanadoAlVender(cifras.realizada)
                    val textoTir = when {
                        tir != null -> tir.anual?.let { stringResource(R.string.inicio_tir_anual, Panel.porcentaje(it)) }
                            ?: stringResource(R.string.diseno_tir_total, Panel.porcentaje(tir.periodo))
                        // Sin valor en la cartera no hay rentabilidad que esperar: ahí no se guarda el sitio.
                        calculandoTir && cifras.valor.centimos > 0 -> stringResource(R.string.inicio_tir_anual, "…")
                        else -> null
                    }
                    if (textoTir != null) {
                        Text(textoTir, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
        )
    }
}

private enum class ModoEvolucion { PATRIMONIO, CARTERA }

/**
 * Evolución. En el total, patrimonio o cartera; en cada persona, su cartera. La del patrimonio es la de su pantalla
 * ([patrimonio], semana a semana), para que las dos digan lo mismo desde el mismo día; la de la cartera, la de las fotos
 * diarias, ya montada en [estado]. Aquí solo se eligen y se les pone nombre y color.
 *
 * La de la cartera es la de «Aportado y valor» ([AportadoYValor]), con su mismo criterio: el valor y, en discontinua, lo
 * que valía el primer día del periodo más lo aportado después, con la misma leyenda y la misma frase. Con el mismo periodo
 * y la misma vista, las dos dicen las mismas cifras.
 */
@Composable
internal fun Evolucion(estado: EstadoInicio, patrimonio: List<PuntoEvolucion>, vista: Vista, nombreVista: String, hoy: LocalDate) {
    if (vista == Vista.CONJUNTA) return
    var modo by rememberSaveable { mutableStateOf(ModoEvolucion.PATRIMONIO) }
    val modoReal = if (vista == Vista.TOTAL) modo else ModoEvolucion.CARTERA
    // Los colores de cada cosa, los mismos en todas las pantallas: el patrimonio en tinta, la cartera en pino y lo
    // aportado en ámbar.
    val colorPatrimonio = Conjunta.colores.patrimonio
    val principal = Conjunta.colores.cartera
    val aportado = Conjunta.colores.aportado
    val textoValor = stringResource(R.string.diseno_valor)
    val textoAportado = stringResource(R.string.diseno_aportado)
    val textoPatrimonio = stringResource(R.string.panel_patrimonio)
    val series = remember(modoReal, colorPatrimonio, principal, aportado, textoValor, textoAportado, textoPatrimonio) {
        when (modoReal) {
            ModoEvolucion.PATRIMONIO -> listOf(SerieEvolucion(textoPatrimonio, colorPatrimonio))
            ModoEvolucion.CARTERA -> listOf(
                SerieEvolucion(textoValor, principal),
                SerieEvolucion(textoAportado, aportado, conArea = false, discontinua = true, deLoAportado = true),
            )
        }
    }
    val puntos = if (modoReal == ModoEvolucion.PATRIMONIO) patrimonio else estado.evolucionCartera.getValue(vista)
    val nombresModo = listOf(stringResource(R.string.panel_patrimonio), stringResource(R.string.panel_cartera))
    TarjetaEvolucion(
        titulo = stringResource(if (modoReal == ModoEvolucion.PATRIMONIO) R.string.diseno_evolucion_patrimonio else R.string.panel_evolucion),
        // La del patrimonio es semanal, como en su pantalla, y la de la cartera dice qué es su línea discontinua.
        subtitulo = stringResource(
            if (modoReal == ModoEvolucion.PATRIMONIO) R.string.patrimonio_evolucion_ayuda else R.string.diseno_aportado_vs_valor_ayuda,
        ) + " · " + nombreVista,
        series = series,
        puntos = puntos,
        hoy = hoy,
        extra = if (vista != Vista.TOTAL) null else {
            { Segmentado(nombresModo, modo.ordinal, { modo = ModoEvolucion.entries[it] }) }
        },
        clavePeriodo = Graficas.INICIO,
        // La cifra de hoy ya está grande en la portada (el patrimonio) o junto a «Cartera»: aquí, pequeña.
        cifraGrande = false,
        detalleCambio = if (modoReal == ModoEvolucion.PATRIMONIO) stringResource(R.string.diseno_cambio_cuentas) else null,
        // La cartera empieza el primer día con cartera: si es dentro del periodo, se dice desde cuándo.
        diceDesdeCuando = modoReal == ModoEvolucion.CARTERA,
    )
}

/**
 * Aviso de lo que espera una decisión en Cartera, en el ámbar de lo que pide atención (lo dice también el texto): cuántas
 * cosas, con las mismas palabras y la misma cuenta que la línea de lo pendiente de allí ([PorDecidir]). Al tocarlo se va
 * a esa pestaña, con lo pendiente desplegado ([pendientePedido]).
 */
@Composable
private fun PendienteEnCartera(porDecidir: Int, alAbrir: () -> Unit) {
    val detalle = pluralStringResource(R.plurals.cartera_por_decidir, porDecidir, porDecidir)
    // Como una fila de lista: el icono a 20 dp del borde, igual que los títulos de las demás tarjetas.
    Tarjeta(alTocar = alAbrir, relleno = 0.dp) {
        Row(
            Modifier.padding(horizontal = Espacio.relleno, vertical = Espacio.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCirculo(R.drawable.ic_info, Conjunta.colores.atencion, tamano = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.inicio_pendiente_titulo), style = MaterialTheme.typography.titleSmall)
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
