package es.carteraconjunta.app.cartera

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.AvisoFaltaElOtro
import es.carteraconjunta.app.bancos.AvisoSinLeer
import es.carteraconjunta.app.bancos.quienFalta
import es.carteraconjunta.app.bancos.PantallaCuentasInterior
import es.carteraconjunta.app.bancos.deVista
import es.carteraconjunta.app.bancos.mesSinLeer
import es.carteraconjunta.app.bancos.recordarCuentasDeInicio
import es.carteraconjunta.app.bancos.recordarCuentasParadas
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.destacados.TarjetaDestacados
import es.carteraconjunta.app.destacados.TarjetaProximosCargos
import es.carteraconjunta.app.destacados.pedidoCalendario
import es.carteraconjunta.app.destacados.recordarDestacadosDeInicio
import es.carteraconjunta.app.movimientos.TarjetaEsteMes
import es.carteraconjunta.app.movimientos.recordarPresupuestosDelMes
import es.carteraconjunta.app.movimientos.recordarTotalesDelMes
import es.carteraconjunta.app.movimientos.sinNada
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
import es.carteraconjunta.app.ui.componentes.BandaPendiente
import es.carteraconjunta.app.ui.componentes.ConInterior
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.EsqueletoDePestana
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Hace
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.RejillaDeAtajos
import es.carteraconjunta.app.ui.componentes.SelectorVistaFijo
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.app.ui.componentes.nieblaArriba
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.textoHace
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.inicio.EstadoActualizacion
import es.carteraconjunta.app.ui.inicio.Paso
import es.carteraconjunta.app.ui.inicio.ResultadoActualizar
import es.carteraconjunta.app.ui.inicio.TarjetaPrimerosPasos
import es.carteraconjunta.app.ui.inicio.actualizadorInicio
import es.carteraconjunta.app.ui.inicio.lecturaDeBancosEnMarcha
import es.carteraconjunta.app.ui.inicio.recordarPrimerosPasos
import es.carteraconjunta.app.ui.recordarDisposicion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.avisos.ReglasEstado
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import java.time.YearMonth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * Pestaña Inicio. Contesta, por orden, a lo que se quiere saber al abrir la app: cómo va el mes, qué hay que mirar, qué
 * falta por llegar, qué tenéis y cómo va la bolsa; al final, un menú con todo lo demás que se abre desde aquí. Cada persona
 * elige en su móvil qué sale y en qué orden (`Disposicion` de [PantallaPersonalizable.INICIO], con el editor común de
 * `ui/Personalizar.kt`).
 *
 * Es también el contenedor: tirando de ella se actualiza todo (`ActualizadorInicio`), arriba dice lo frescos que están los
 * datos y, mientras la app no está del todo en marcha, lo primero son los primeros pasos (`PrimerosPasos`). Los importes
 * se tapan si quien la monta lo pide con [LocalImportesOcultos].
 *
 * [alAbrirMovimientos] y [alAbrirCartera] llevan a esas pestañas; [alAbrirAjustes], a una pantalla de Ajustes.
 * [alTenerImportes] avisa de si Inicio está enseñando sus secciones, que es cuando hay importes que ocultar: no con una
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
    // La valoración y las cifras de cada vista se calculan fuera del hilo de la pantalla.
    // null mientras llega lo primero. Al cambiar el día se deja de esperar el cálculo anterior.
    val flujoEstado = remember(app, hoy, calculo) {
        // Lo que espera una decisión en Cartera se cuenta como allí, con sus ETF, sus planes y las salidas de inversión.
        val cartera = app.cartera
        val deLaCartera = combine(cartera.fondos, cartera.planes, cartera.inversiones) { f, p, m -> DeLaCartera(f, p, m) }
        estadosDeInicio(app.panel.datos, hoy, deLaCartera).flowOn(calculo)
    }
    val estado by flujoEstado.collectAsStateWithLifecycle(null)
    // Las cifras del mes y las cuentas se leen una sola vez para las cuatro vistas: al cambiar de vista ya están ahí.
    val totalesDelMes by recordarTotalesDelMes(app, mes)
    val presupuestosDelMes by recordarPresupuestosDelMes(app, mes)
    val cuentas by recordarCuentasDeInicio(app)
    // Lo que falta para dejar la app en marcha, y si la persona ha cerrado su tarjeta («Ahora no»).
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
    // La cuenta conjunta sale siempre en su vista; en las demás, si se ha pedido.
    val conConjunta = TarjetaInicio.CONJUNTA in visibles || vista == Vista.CONJUNTA
    val conjunta = if (conConjunta) recordarConjuntaDeInicio(app).value else null
    val faltaConjunta = conConjunta && conjunta == null
    val faltanObjetivos = (TarjetaInicio.OBJETIVOS in visibles && !objetivosDeInicioListos(app)) ||
        (TarjetaInicio.COLCHON in visibles && !es.carteraconjunta.app.objetivos.colchonDeInicioListo(app))
    var esperaAgotada by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(ESPERA_TARJETAS_MS)
        esperaAgotada = true
    }
    val faltanTarjetas = !esperaAgotada && (faltaPresupuesto || faltaDestacados || faltaConjunta || faltanObjetivos)
    val pasosALaVista = susPasos?.takeIf { !it.completos && !pasosCerrados }
    val tirar = rememberPullToRefreshState()
    val actualizando = actualizacion is EstadoActualizacion.EnCurso
    // Las cuentas que llevan días sin leerse y si se están leyendo ahora: lo que falta no es un cero, y se dice arriba.
    val paradas = recordarCuentasParadas(app, cuentas)
    val leyendoFlujo = remember(app) { lecturaDeBancosEnMarcha(app) }
    val leyendo by leyendoFlujo.collectAsStateWithLifecycle(false)
    val actualizar: () -> Unit = { app.ambito.launch { actualizador.actualizar() } }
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
            if (listo == null || susPasos == null || susCuentas == null || paradas == null || faltanTarjetas) {
                // Aún no hay nada calculado: se pinta el esqueleto de Inicio en vez de ceros y «aún no hay ETF», que no
                // es verdad. Sin la columna que se desplaza, para que su posición guardada siga valiendo cuando llegue el
                // contenido, y sin botones: al llegar se cambia todo lo pintado, y un toque dado justo entonces se perdería.
                Column(Modifier.fillMaxSize().padding(horizontal = Espacio.margen, vertical = Espacio.s)) { EsqueletoDePestana() }
            } else Column(Modifier.fillMaxSize()) {
                if (!vacio) SelectorVistaFijo(vista, nombres, alElegirVista, Modifier.padding(top = Espacio.xs))
                PullToRefreshBox(
                    isRefreshing = actualizando,
                    // En el ámbito de la app: termina aunque se cambie de pestaña a medias, y al volver dice cómo fue.
                    onRefresh = {
                        haptico.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        actualizar()
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    state = tirar,
                    indicator = { IndicadorActualizar(tirar, actualizando, Modifier.align(Alignment.TopCenter)) },
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .nieblaArriba(desplazamiento)
                            .verticalScroll(desplazamiento)
                            .padding(horizontal = Espacio.margen)
                            .padding(top = if (vacio) Espacio.xs else Espacio.bajoSelector, bottom = Espacio.xxl),
                        verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
                    ) {
                        if (vacio) {
                            if (pasosALaVista != null) Bienvenida(app.preferencias.yo?.let(app.preferencias::nombre))
                            LineaDeEstado(app, actualizacion, susCuentas, vista, alVisto = actualizador::visto)
                        }

                        // Con la app vacía los pasos son lo único que hay y van enteros, aquí. Con cuentas, lo primero es el
                        // dinero: van debajo, solo lo que falta y en una línea.
                        val pasos: @Composable () -> Unit = {
                            if (pasosALaVista != null) {
                                TarjetaPrimerosPasos(
                                    pasosALaVista,
                                    abrirPaso,
                                    alCerrar = { app.preferencias.cerrarPrimerosPasos(true) },
                                    compacta = !vacio,
                                )
                            }
                        }
                        if (vacio) pasos()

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
                                val hayConjunta = conjunta?.hayConjunta == true
                                // Con el mes sin leer, «Este mes» lo dice, y lo que sale del mes (lo destacado, lo que falta por
                                // llegar, la cuenta conjunta) no se enseña: daría por pendiente lo que quizá ya ha llegado.
                                val sinLeerDesde = remember(susCuentas, v, mes) { mesSinLeer(susCuentas, v, mes) }
                                    ?.takeIf { totalesDelMes?.get(v)?.sinNada == true }
                                Column(verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones)) {
                                    ElDinero(
                                        app,
                                        susCuentas,
                                        cifras,
                                        v,
                                        nombres,
                                        alAbrirCuenta = {
                                            cuentaInterior = it
                                            interior = InteriorInicio.CUENTAS
                                        },
                                        alAbrirCartera = alAbrirCartera,
                                        alAbrirPatrimonio = { interior = InteriorInicio.PATRIMONIO },
                                    )
                                    LineaDeEstado(app, actualizacion, susCuentas, v, alVisto = actualizador::visto)
                                    val deLaVista = remember(susCuentas, v) { susCuentas.deVista(v) }
                                    if (alAbrirAjustes != null) {
                                        quienFalta(susCuentas, app.preferencias.yo)?.let { falta ->
                                            AvisoFaltaElOtro(falta, v, susPasos.hecho(Paso.EMPAREJAR), app.preferencias::nombre) {
                                                alAbrirAjustes(SeccionAjustes.SINCRONIZAR)
                                            }
                                        }
                                    }
                                    AvisoSinLeer(
                                        paradas.filter { p -> deLaVista.any { it.id == p.id } },
                                        deLaVista,
                                        leyendo = leyendo || actualizando,
                                        nombre = app.preferencias::nombre,
                                        alVerCuenta = {
                                            cuentaInterior = it
                                            interior = InteriorInicio.CUENTAS
                                        },
                                        alActualizar = actualizar,
                                    )
                                    pasos()
                                    // Lo que espera una decisión en Cartera, con las mismas palabras que la línea de allí. Se
                                    // avisa aquí, que es donde se entra a la app.
                                    val porDecidir = estado?.porDecidir ?: 0
                                    if (alAbrirCartera != null && porDecidir > 0) {
                                        // Cartera se abre con lo pendiente ya desplegado y a la vista.
                                        PendienteEnCartera(porDecidir) {
                                            app.pendientePedido().value = true
                                            alAbrirCartera()
                                        }
                                    }
                                    visibles.forEach { tarjeta ->
                                        when (tarjeta) {
                                            // Sin cuentas en la vista no hay mes que contar: ya lo dice la portada.
                                            TarjetaInicio.ESTE_MES -> if (deLaVista.isNotEmpty()) {
                                                TarjetaEsteMes(
                                                    mes,
                                                    totalesDelMes?.get(v),
                                                    presupuestosDelMes?.get(v),
                                                    alAbrir = alAbrirMovimientos,
                                                    vista = v,
                                                    deLaVista = deDestacados?.get(v),
                                                    sinLeerDesde = sinLeerDesde,
                                                )
                                                // En la vista conjunta, lo que entra y sale de su cuenta, en bruto: con los
                                                // traspasos que la llenan, que en «Este mes» no son ingresos.
                                                if (v == Vista.CONJUNTA && hayConjunta && sinLeerDesde == null) TarjetaConjunta(app, v, alAbrir = { interior = InteriorInicio.CONJUNTA })
                                            }
                                            TarjetaInicio.DESTACADOS -> if (sinLeerDesde == null) TarjetaDestacados(app, v, alAbrirMovimientos = alAbrirMovimientos)
                                            TarjetaInicio.PROXIMOS -> if (sinLeerDesde == null) TarjetaProximosCargos(app, v, alVerRecibos = { interior = InteriorInicio.RECIBOS })
                                            TarjetaInicio.MERCADO -> TarjetaMercado(listo.mercado[v].orEmpty(), nombres.getValue(v), alAbrir = alAbrirCartera)
                                            TarjetaInicio.CONJUNTA -> if (v != Vista.CONJUNTA || TarjetaInicio.ESTE_MES !in visibles) {
                                                TarjetaConjunta(app, v, alAbrir = { interior = InteriorInicio.CONJUNTA })
                                            }
                                            TarjetaInicio.OBJETIVOS -> TarjetaObjetivos(app, v, alAbrir = { interior = InteriorInicio.OBJETIVOS })
                                            TarjetaInicio.COLCHON -> es.carteraconjunta.app.objetivos.TarjetaColchon(app, v, alAbrir = { interior = InteriorInicio.COLCHON })
                                        }
                                    }
                                }
                            }

                            TodoLoDemas(
                                hayConjunta = susCuentas.any { it.owner == Titular.CONJUNTA.id },
                                alCalendario = {
                                    app.pedidoCalendario.pedir()
                                    interior = InteriorInicio.RECIBOS
                                },
                                alAbrir = {
                                    cuentaInterior = null
                                    interior = it
                                },
                            )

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

/** Lo que dura a la vista el resultado de una actualización antes de irse solo. */
private const val DURACION_RESULTADO_MS = 4_000L

/** Lo más que Inicio espera al presupuesto del mes y a las tarjetas de otros módulos antes de salir sin ellos. */
private const val ESPERA_TARJETAS_MS = 2_000L

/**
 * Una línea muy discreta debajo de las cuentas: lo frescos que están los datos de las cuentas de [vista]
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
        // Lo que lleva días sin leerse ya lo dice su aviso, justo debajo.
        desde != null && ReglasEstado.diasSinLeer(desde, ahora) == null -> stringResource(R.string.inicio_actualizado, textoHace(Hace.entre(desde, ahora)))
        else -> return
    }
    Text(
        texto,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        // El resultado de actualizar se anuncia; la frescura, que cambia sola cada minuto, no.
        modifier = Modifier
            .fillMaxWidth()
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
private fun Bienvenida(nombre: String?) =
    Frase(
        if (nombre.isNullOrBlank()) stringResource(R.string.inicio_hola_sin_nombre) else stringResource(R.string.inicio_hola, nombre),
        Modifier.padding(top = Espacio.s),
    )

/**
 * Lo que espera una decisión en Cartera: cuántas cosas, con las mismas palabras y la misma cuenta que allí ([PorDecidir]).
 * Al tocarlo se va a esa pestaña, con lo pendiente desplegado ([pendientePedido]).
 */
@Composable
private fun PendienteEnCartera(porDecidir: Int, alAbrir: () -> Unit) =
    BandaPendiente(stringResource(R.string.inicio_pendiente_titulo), pluralStringResource(R.plurals.cartera_por_decidir, porDecidir, porDecidir), alTocar = alAbrir)

/** El final de Inicio: todo lo que se abre desde aquí, con su nombre, se vea o no en la pantalla. */
@Composable
private fun TodoLoDemas(hayConjunta: Boolean, alCalendario: () -> Unit, alAbrir: (InteriorInicio) -> Unit) {
    val c = Conjunta.colores
    RejillaDeAtajos(
        stringResource(R.string.inicio_mas),
        listOfNotNull(
            EntradaMenu(stringResource(R.string.inicio_mas_calendario), null, icono = R.drawable.ic_calendario, bloque = c.uno, alAbrir = alCalendario),
            EntradaMenu(stringResource(R.string.recibos_titulo), null, icono = R.drawable.ic_refrescar, bloque = c.dos) { alAbrir(InteriorInicio.RECIBOS) },
            if (hayConjunta) EntradaMenu(stringResource(R.string.inicio_mas_conjunta), null, icono = R.drawable.ic_conjunta, bloque = c.conjunta) { alAbrir(InteriorInicio.CONJUNTA) } else null,
            EntradaMenu(stringResource(R.string.inicio_mas_patrimonio), null, icono = R.drawable.ic_cat_inversion, bloque = c.menta) { alAbrir(InteriorInicio.PATRIMONIO) },
            EntradaMenu(stringResource(R.string.inicio_mas_objetivos), null, icono = R.drawable.ic_objetivo_meta, bloque = c.total) { alAbrir(InteriorInicio.OBJETIVOS) },
            EntradaMenu(stringResource(R.string.inicio_mas_colchon), null, icono = R.drawable.ic_objetivo_colchon, bloque = c.serie(4)) { alAbrir(InteriorInicio.COLCHON) },
            EntradaMenu(stringResource(R.string.cuentas), null, icono = R.drawable.ic_cuentas, bloque = c.serie(6)) { alAbrir(InteriorInicio.CUENTAS) },
        ),
    )
}
