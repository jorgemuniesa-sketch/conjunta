package es.carteraconjunta.app.cartera

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.ImportacionE
import es.carteraconjunta.app.notificaciones.notificaciones
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.PersonalizarAlFinal
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.EsqueletoDePestana
import es.carteraconjunta.app.ui.componentes.nieblaArriba
import es.carteraconjunta.app.ui.recordarDisposicion
import es.carteraconjunta.app.ui.componentes.AvisarInterior
import es.carteraconjunta.app.ui.componentes.AvisoBreve
import es.carteraconjunta.app.ui.componentes.transicionInterior
import androidx.compose.animation.AnimatedContent
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.SelectorVistaFijo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.DatosDePartida
import es.carteraconjunta.core.inversiones.CompraDeHoy
import es.carteraconjunta.core.inversiones.RentabilidadCartera
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.notificaciones.TipoNotificacion
import es.carteraconjunta.core.pantallas.Disposicion
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import es.carteraconjunta.core.pantallas.SeccionCartera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

/**
 * Pestaña Cartera: de arriba abajo, el resumen de la cartera de la vista elegida, lo que espera una decisión (planes
 * detectados, compras sin asignar…) plegado en una línea ([PorDecidir]), sus ETF como filas que abren la pantalla de
 * cada uno ([PantallaEtf]), el gráfico de lo aportado y el valor, lo que cuesta al año, la cuenta de «¿Y si seguimos así?» y, debajo y plegada, la gestión. Ese es
 * el orden de fábrica: cada persona elige en su móvil qué sale y en qué orden ([SeccionCartera]), y lo mismo en la
 * pantalla de un ETF.
 */
@Composable
fun PantallaCartera(app: AppConjunta, modifier: Modifier = Modifier) {
    val repo = app.cartera
    val calculo = LocalCalculo.current
    // El día con el que se valora: cambia solo a medianoche aunque la pestaña siga abierta.
    val hoy by recordarHoy()
    // La valoración, las filas de cada vista y la ficha de cada ETF son cuentas sobre todas las compras y todos los
    // precios (miles de filas): se hacen fuera del hilo de la pantalla. null mientras llega lo primero, para no decir
    // «sin precio» ni «no hay ETF» antes de saberlo.
    val flujoEstado = remember(app, calculo, hoy) {
        estadosDeCartera(app.panel.datos, repo.fondos, repo.planes, hoy, repo.inversiones, app.destinoSaveback).flowOn(calculo)
    }
    val estado by flujoEstado.collectAsStateWithLifecycle(null)
    // Lo que rinde al año es lo más lento de calcular: llega después, sin hacer esperar a lo demás.
    val flujoRentabilidades = remember(app, calculo, hoy) {
        rentabilidadesDeCartera(app.panel.datos, hoy) { app.preferencias.vista.value }.flowOn(calculo)
    }
    val rentabilidades by flujoRentabilidades.collectAsStateWithLifecycle(emptyMap())
    val importaciones by remember(app) { app.db.cartera().importaciones() }.collectAsStateWithLifecycle(emptyList())
    // Desde «Pendiente en Cartera» de Inicio: lo pendiente se abre desplegado y a la vista.
    val pendientePedido by app.pendientePedido().collectAsStateWithLifecycle()
    // La vista es la de toda la app: la que se elija aquí es la de Inicio y Movimientos, y se recuerda.
    val vista = vistaElegida(app)
    val fondos = estado?.fondos.orEmpty()
    var lecturaPrecios by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(estado?.precios) {
        lecturaPrecios = app.db.cartera().ultimaEjecucion(PasadaPrecios.TIPO)?.let { e ->
            app.getString(R.string.cartera_lectura_precios, momento(e.startedAt), e.note.orEmpty())
        }
    }
    val alcance = rememberCoroutineScope()
    val nombre = { p: Persona -> app.preferencias.nombre(p) }

    // El ETF cuya pantalla está abierta, o ninguno. Mientras tanto la pestaña conserva su sitio y lo que tenía elegido
    // (las secciones abiertas, el periodo del gráfico, el plazo de la cuenta).
    var etfAbierto by rememberSaveable { mutableStateOf<String?>(null) }
    // La persona cuyos ETF se están cuadrando con Trade Republic, o nadie. Se vuelve a donde se estaba: la pestaña o un ETF.
    var cuadrando by rememberSaveable { mutableStateOf<Persona?>(null) }
    val desplazamiento = rememberScrollState()
    val guardado = rememberSaveableStateHolder()

    var editandoFondo by remember { mutableStateOf<Fondo?>(null) }
    var nuevoFondo by remember { mutableStateOf(false) }
    // El ETF que dicen los conceptos y se va a dar de alta, con su ISIN y su nombre ya escritos.
    var etfNuevo by remember { mutableStateOf<EtfNuevo?>(null) }
    var borrandoFondo by remember { mutableStateOf<Fondo?>(null) }
    var editandoPlan by remember { mutableStateOf<Plan?>(null) }
    var nuevoPlan by remember { mutableStateOf(false) }
    var isinDelPlanNuevo by remember { mutableStateOf<String?>(null) }
    var editandoPartida by remember { mutableStateOf<Participaciones?>(null) }
    var nuevaPartida by remember { mutableStateOf(false) }
    var isinDeLaPartidaNueva by remember { mutableStateOf<String?>(null) }
    var precioDe by remember { mutableStateOf<Fondo?>(null) }
    var etfDePlan by remember { mutableStateOf<Plan?>(null) }
    var etfDeCompra by remember { mutableStateOf<Compra?>(null) }
    // La persona cuyo ETF del Saveback y los redondeos se está eligiendo.
    var savebackDe by remember { mutableStateOf<Persona?>(null) }
    var importando by remember { mutableStateOf(false) }
    // Lo que rodea al selector de archivos se conserva aunque Android vuelva a crear la pantalla mientras el selector
    // está encima (al girar el móvil, por ejemplo): sin la persona elegida, la importación no hacía nada al volver; sin
    // el diálogo de los datos de partida, tampoco; y el aviso con el resultado no se pierde.
    var aviso by rememberSaveable { mutableStateOf<String?>(null) }
    var eligiendoPersonaCsv by rememberSaveable { mutableStateOf(false) }
    var personaCsv by rememberSaveable { mutableStateOf<Persona?>(null) }
    var pegandoPartida by rememberSaveable { mutableStateOf(false) }
    // La pregunta de si Trade Republic ya muestra la compra de hoy, antes de guardar un cuadre o una partida de hoy.
    var preguntaDeHoy by remember { mutableStateOf<PreguntaDeHoy?>(null) }
    // Si la persona cuadra o mete su partida el día de un plan cuya compra aún no ha llegado (ni su notificación), se
    // pregunta; si Trade Republic aún no la muestra, el dato va con fecha de ayer y la compra de hoy se suma al llegar.
    val conCompraDeHoy = { persona: Persona, fecha: java.time.LocalDate, seguir: (Boolean) -> Unit ->
        val listo = estado
        val planes = if (listo == null || fecha != hoy) {
            emptyList()
        } else {
            // Las notificaciones solo se miran si falta alguna compra.
            CompraDeHoy.sinLlegar(persona, hoy, listo.planes, listo.compras)
                .let { faltan -> if (faltan.isEmpty()) faltan else faltan.drop(avisosDePlanDeHoy(app, persona, hoy)) }
        }
        if (planes.isEmpty()) {
            seguir(true)
        } else {
            preguntaDeHoy = PreguntaDeHoy(
                planes.map { app.getString(R.string.cartera_hoy_plan, it.importe.formatear(), listo?.nombreFondo(it.isin).orEmpty()) },
                seguir,
            )
        }
    }
    // El CSV leído que espera a que se confirme lo que hará con las participaciones.
    var csvPorConfirmar by remember { mutableStateOf<ImportadorCsv.Preparada?>(null) }
    val contexto = LocalContext.current
    val selectorCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val persona = personaCsv
        if (uri == null || persona == null) return@rememberLauncherForActivityResult
        importando = true
        alcance.launch {
            when (val leido = leerCsv(app, contexto, uri, persona)) {
                is LecturaCsv.Aviso -> aviso = leido.texto
                // Si cambia las participaciones de algún ETF, primero se enseña qué y se pregunta; si no, se importa.
                is LecturaCsv.Lista -> if (leido.preparada.propuesta.lineas.isNotEmpty()) {
                    csvPorConfirmar = leido.preparada
                } else {
                    aviso = guardarCsv(app, leido.preparada)
                }
            }
            importando = false
        }
    }
    val textoFondoEnUso = stringResource(R.string.cartera_fondo_en_uso)
    // Un plan, unas participaciones o el ETF de una compra necesitan que haya algún ETF: si no, se dice.
    val conFondos = { hacer: () -> Unit -> if (fondos.isEmpty()) aviso = textoFondoPrimero(app) else hacer() }

    val acciones = AccionesCartera(
        abrirEtf = { etfAbierto = it },
        anadirFondo = { nuevoFondo = true },
        editarFondo = { editandoFondo = it },
        borrarFondo = { borrandoFondo = it },
        precioAMano = { precioDe = it },
        anadirPlan = { isin ->
            conFondos {
                isinDelPlanNuevo = isin
                nuevoPlan = true
            }
        },
        editarPlan = { editandoPlan = it },
        anadirPartida = { isin ->
            conFondos {
                isinDeLaPartidaNueva = isin
                nuevaPartida = true
            }
        },
        editarPartida = { editandoPartida = it },
        importarPartida = { pegandoPartida = true },
        importarCsv = { if (!importando) eligiendoPersonaCsv = true },
        elegirEtfDePlan = { plan -> conFondos { etfDePlan = plan } },
        descartarPlan = { plan ->
            app.ambito.launch {
                app.inversiones.descartarPlan(plan.id)
                app.alCambiarMovimientos()
            }
        },
        asignarCompra = { compra -> conFondos { etfDeCompra = compra } },
        darEtfAPlan = { plan, isin ->
            app.ambito.launch {
                app.inversiones.aceptarPlan(plan.id, isin)
                app.alCambiarMovimientos()
            }
        },
        darEtfACompra = { compra, isin ->
            app.ambito.launch {
                app.inversiones.asignarCompra(compra.persona, compra.movimientoId, isin)
                Inversiones.recalcular(app)
            }
        },
        darDeAlta = { etfNuevo = it },
        terminarPlan = { plan, fin ->
            app.ambito.launch {
                app.inversiones.terminarPlan(plan.id, fin)
                app.alCambiarMovimientos()
            }
        },
        cambiarPlanParado = { parado, sigue ->
            val fin = parado.fin
            if (fin != null) {
                app.ambito.launch {
                    app.inversiones.terminarPlan(sigue.id, fin, reabrir = parado.id)
                    app.alCambiarMovimientos()
                }
            }
        },
        elegirSaveback = { persona -> conFondos { savebackDe = persona } },
        cuadrar = { persona ->
            // En el total se abre con quien usa el móvil, salvo que solo la otra persona tenga compras sin cuadrar.
            val yo = app.preferencias.yo ?: Persona.P1
            val conCompras = Persona.entries.filter { p -> estado?.paraCuadrar?.get(p).orEmpty().any { it.conCompras } }
            cuadrando = persona ?: when (vista) {
                Vista.P1 -> Persona.P1
                Vista.P2 -> Persona.P2
                else -> if (yo in conCompras) yo else conCompras.firstOrNull() ?: yo
            }
        },
    )

    // Qué sale en la pestaña y en la pantalla de un ETF, y en qué orden: lo elige cada persona en su móvil.
    val disposicion = recordarDisposicion(app, PantallaPersonalizable.CARTERA)
    val disposicionEtf = recordarDisposicion(app, PantallaPersonalizable.ETF)

    val listo = estado
    val ficha = etfAbierto?.let { listo?.fichas?.get(it) }
    // Si el ETF abierto deja de existir (se ha borrado aquí o en el otro móvil), se vuelve a la pestaña.
    LaunchedEffect(listo, etfAbierto) {
        if (listo != null && etfAbierto != null && ficha == null) etfAbierto = null
    }
    // El aviso de cuadrar la cartera abre aquí la pantalla de cuadrar de la persona del móvil (ver `AperturaDesdeAviso`).
    val cuadrePedido by es.carteraconjunta.app.avisos.AperturaDesdeAviso.cuadre.collectAsStateWithLifecycle()
    LaunchedEffect(cuadrePedido, listo != null) {
        val persona = cuadrePedido ?: return@LaunchedEffect
        if (listo == null) return@LaunchedEffect
        cuadrando = persona
        es.carteraconjunta.app.avisos.AperturaDesdeAviso.atendido()
    }
    // La pantalla interior abierta, si hay alguna: el cuadre manda sobre el ETF, porque se abre desde él.
    val interior: InteriorCartera? = when {
        listo == null -> null
        cuadrando != null -> InteriorCartera.Cuadre(cuadrando ?: Persona.P1)
        ficha != null -> InteriorCartera.Etf(ficha.fondo.isin)
        else -> null
    }
    val colores = Conjunta.colores
    Box(modifier) {
        if (listo == null) {
            // Aún no hay nada calculado: el esqueleto de la pestaña en vez de ceros y «aún no hay ETF».
            EsqueletoDePestana(Modifier.fillMaxSize().padding(horizontal = Espacio.margen, vertical = Espacio.m))
        } else {
            // Como `ConInterior`, pero con dos niveles: del ETF se entra al cuadre y al volver se sale hacia la izquierda.
            AvisarInterior(interior != null)
            AnimatedContent(
                targetState = interior,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { transicionInterior(haciaDentro = nivel(targetState) > nivel(initialState)) },
                label = "interior",
            ) { abierto ->
                when (abierto) {
                    null -> guardado.SaveableStateProvider(CLAVE_PESTANA) {
                        ContenidoCartera(
                            estado = listo,
                            rentabilidad = rentabilidades[vista],
                            rentabilidadSabida = vista in rentabilidades,
                            vista = vista,
                            alElegirVista = { app.preferencias.elegirVista(it) },
                            importaciones = importaciones,
                            lecturaPrecios = lecturaPrecios,
                            importando = importando,
                            nombre = nombre,
                            acciones = acciones,
                            desplazamiento = desplazamiento,
                            disposicion = disposicion,
                            pendientePedido = pendientePedido,
                            alAtenderPedido = { app.pendientePedido().value = false },
                            personalizar = {
                                PersonalizarAlFinal(app, PantallaPersonalizable.CARTERA, Modifier.align(Alignment.CenterHorizontally))
                            },
                            modifier = Modifier,
                        )
                    }
                    is InteriorCartera.Cuadre -> PantallaCuadre(
                        estado = listo,
                        personaInicial = abierto.persona,
                        nombre = nombre,
                        alGuardar = { cuadres ->
                            val persona = cuadres.firstOrNull()?.persona
                            val guardar = { aGuardar: List<Cuadre> ->
                                cuadrando = null
                                app.ambito.launch {
                                    repo.guardarCuadres(aGuardar)
                                    app.alCambiarMovimientos()
                                }
                                if (persona != null) aviso = app.getString(R.string.cartera_cuadre_hecho, nombre(persona))
                            }
                            if (persona == null) {
                                guardar(cuadres)
                            } else {
                                conCompraDeHoy(persona, cuadres.first().fecha) { yaLaMuestra ->
                                    guardar(if (yaLaMuestra) cuadres else cuadres.map { it.copy(fecha = it.fecha.minusDays(1)) })
                                }
                            }
                        },
                        alBorrar = { cuadre ->
                            app.ambito.launch {
                                repo.borrarCuadre(cuadre)
                                app.alCambiarMovimientos()
                            }
                        },
                        alVolver = { cuadrando = null },
                    )
                    // Mientras se va (borrado aquí o en el otro móvil), la ficha puede no estar ya: no se pinta nada.
                    is InteriorCartera.Etf -> listo.fichas[abierto.isin]?.let { f ->
                        PantallaEtf(
                            f,
                            hoy,
                            nombre,
                            acciones,
                            alVolver = { etfAbierto = null },
                            disposicion = disposicionEtf,
                            motivo = listo::motivo,
                            color = listo.vistas[Vista.TOTAL]?.filas?.firstOrNull { it.etf.isin == abierto.isin }?.let { colores.serie(it.color) }
                                ?: MaterialTheme.colorScheme.primary,
                            personalizar = {
                                PersonalizarAlFinal(
                                    app,
                                    PantallaPersonalizable.ETF,
                                    Modifier.align(Alignment.CenterHorizontally),
                                    texto = stringResource(R.string.personalizar_esta_pantalla),
                                )
                            },
                        )
                    }
                }
            }
        }
        // Lo que acaba de pasar, en una línea, abajo y un momento; lo largo (el resumen de un CSV), en un diálogo.
        val textoAviso = aviso
        if (textoAviso != null && !textoAviso.contains('\n')) {
            LaunchedEffect(textoAviso) {
                delay(AVISO_MS)
                aviso = null
            }
            AvisoBreve(textoAviso, Modifier.align(Alignment.BottomCenter))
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
        DialogoElegirEtf(stringResource(R.string.cartera_elegir_etf_titulo), listo?.fondosPara(p.persona) ?: fondos, alCerrar = { etfDePlan = null }) { f ->
            etfDePlan = null
            app.ambito.launch {
                app.inversiones.aceptarPlan(p.id, f.isin)
                app.alCambiarMovimientos()
            }
        }
    }

    etfDeCompra?.let { c ->
        DialogoElegirEtf(
            stringResource(R.string.cartera_asignar_titulo, Fechas.corta(c.fecha)),
            listo?.fondosPara(c.persona) ?: fondos,
            alCerrar = { etfDeCompra = null },
        ) { f ->
            etfDeCompra = null
            app.ambito.launch {
                app.inversiones.asignarCompra(c.persona, c.movimientoId, f.isin)
                Inversiones.recalcular(app)
            }
        }
    }

    savebackDe?.let { p ->
        DialogoSaveback(
            nombre(p),
            listo?.fondosPara(p) ?: fondos,
            elegido = listo?.destinoSaveback?.get(p),
            alCerrar = { savebackDe = null },
        ) { isin ->
            savebackDe = null
            app.ambito.launch { SavebackApp.elegir(app, p, isin) }
        }
    }

    if (eligiendoPersonaCsv) {
        DialogoPersonaCsv(nombre, alCerrar = { eligiendoPersonaCsv = false }) { p ->
            eligiendoPersonaCsv = false
            personaCsv = p
            selectorCsv.launch(TIPOS_CSV)
        }
    }

    csvPorConfirmar?.let { preparada ->
        DialogoConfirmarCsv(
            preparada.propuesta,
            nombre,
            { isin -> listo?.nombreFondo(isin) ?: isin.orEmpty() },
            alCerrar = { csvPorConfirmar = null },
        ) {
            csvPorConfirmar = null
            importando = true
            alcance.launch {
                aviso = guardarCsv(app, preparada)
                importando = false
            }
        }
    }

    if (nuevoFondo || editandoFondo != null || etfNuevo != null) {
        val propuesto = etfNuevo
        val esNuevo = editandoFondo == null
        // Borrar un ETF se hace desde su pantalla, con su botón y su pregunta: aquí solo se guardan sus datos.
        DialogoFondo(
            inicial = editandoFondo,
            alCerrar = { nuevoFondo = false; editandoFondo = null; etfNuevo = null },
            alGuardar = { f ->
                app.ambito.launch {
                    repo.guardarFondo(f)
                    // Un ETF nuevo puede ser el de compras y planes que lo esperaban (por su ISIN, su ticker o su nombre
                    // en el concepto): se vuelven a deducir, y se piden sus cierres si falta alguno.
                    if (esNuevo) {
                        Inversiones.recalcular(app)
                        runCatching { ProgramacionCartera.alAbrir(app) }
                    }
                }
                nuevoFondo = false
                editandoFondo = null
                etfNuevo = null
            },
            alBorrar = null,
            isinPropuesto = propuesto?.isin,
            nombrePropuesto = propuesto?.nombre,
        )
    }

    borrandoFondo?.let { f ->
        DialogoBorrarFondo(f, alCerrar = { borrandoFondo = null }) {
            borrandoFondo = null
            alcance.launch { if (!repo.borrarFondo(f.isin)) aviso = textoFondoEnUso }
        }
    }

    // Lo que se añade es de quien se está mirando o, en el total, de quien usa el móvil: casi siempre es lo suyo.
    val deQuienLoNuevo = when (vista) {
        Vista.P1 -> Persona.P1
        Vista.P2 -> Persona.P2
        else -> app.preferencias.yo ?: Persona.P1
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
            isinInicial = isinDelPlanNuevo,
            personaInicial = deQuienLoNuevo,
        )
    }

    if (nuevaPartida || editandoPartida != null) {
        DialogoPartida(
            inicial = editandoPartida,
            fondos = fondos,
            nombre = nombre,
            hoy = AppConjunta.hoyMadridFecha(),
            isinInicial = isinDeLaPartidaNueva,
            personaInicial = deQuienLoNuevo,
            alCerrar = { nuevaPartida = false; editandoPartida = null },
            alGuardar = { h ->
                nuevaPartida = false
                editandoPartida = null
                conCompraDeHoy(h.persona, h.aFecha) { yaLaMuestra ->
                    val aGuardar = if (yaLaMuestra) h else h.copy(aFecha = h.aFecha.minusDays(1))
                    app.ambito.launch { repo.guardarParticipaciones(aGuardar); app.alCambiarMovimientos() }
                }
            },
            alBorrar = editandoPartida?.let { h ->
                { app.ambito.launch { repo.borrarParticipaciones(h.persona, h.isin); app.alCambiarMovimientos() }; editandoPartida = null }
            },
        )
    }

    if (pegandoPartida) {
        DialogoDatosDePartida(
            yo = app.preferencias.yo,
            isinConocidos = fondos.mapTo(HashSet()) { it.isin },
            nombre = nombre,
            alCerrar = { pegandoPartida = false },
        ) { datos ->
            pegandoPartida = false
            app.ambito.launch { guardarPartida(app, datos) }
            aviso = app.getString(R.string.cartera_partida_importado, loQueTrae(app.resources, datos))
        }
    }

    preguntaDeHoy?.let { pregunta ->
        DialogoCompraDeHoy(pregunta.planes, alCerrar = { preguntaDeHoy = null }) { yaLaMuestra ->
            preguntaDeHoy = null
            pregunta.seguir(yaLaMuestra)
        }
    }

    aviso?.takeIf { it.contains('\n') }?.let { DialogoResultado(it) { aviso = null } }
}

/** Lo que se pregunta antes de guardar un dato de hoy: los planes cuya compra no ha llegado y qué hacer con la respuesta. */
private class PreguntaDeHoy(val planes: List<String>, val seguir: (yaLaMuestra: Boolean) -> Unit)

/**
 * Las notificaciones de un plan ejecutado que han llegado hoy a este móvil y aún esperan su movimiento. Solo las de quien
 * usa el móvil: cada uno lee las de su Trade Republic.
 */
private fun avisosDePlanDeHoy(app: AppConjunta, persona: Persona, hoy: java.time.LocalDate): Int {
    if (app.preferencias.yo != persona) return 0
    return runCatching {
        app.notificaciones.capturas.value.entendidas.count {
            it.tipo == TipoNotificacion.PLAN.id && Fechas.deMadrid(Instant.ofEpochMilli(it.hora)) == hoy
        }
    }.getOrDefault(0)
}

/** Las pantallas interiores de la pestaña Cartera, que entran y salen con [ConInterior]. */
private sealed interface InteriorCartera {
    data class Etf(val isin: String) : InteriorCartera
    data class Cuadre(val persona: Persona) : InteriorCartera
}

/** Lo hondo que está una pantalla: la pestaña, un ETF o el cuadre (que se abre desde la pestaña o desde un ETF). */
private fun nivel(interior: InteriorCartera?): Int = when (interior) {
    null -> 0
    is InteriorCartera.Etf -> 1
    is InteriorCartera.Cuadre -> 2
}

/** Lo que se queda a la vista un aviso breve. */
private const val AVISO_MS = 4_000L

/**
 * La pestaña, de arriba abajo: el selector de vista, que se queda fijo, y las secciones de [disposicion] en su orden.
 * Si la vista no tiene nada que enseñar (no hay ETF, la vista conjunta, o aún no hay participaciones), lo que dice qué
 * hacer va donde estaría la primera de sus secciones; al final, el acceso para personalizarla ([personalizar]).
 */
@Composable
private fun ContenidoCartera(
    estado: EstadoCartera,
    rentabilidad: RentabilidadCartera?,
    rentabilidadSabida: Boolean,
    vista: Vista,
    alElegirVista: (Vista) -> Unit,
    importaciones: List<ImportacionE>,
    lecturaPrecios: String?,
    importando: Boolean,
    nombre: (Persona) -> String,
    acciones: AccionesCartera,
    desplazamiento: ScrollState,
    disposicion: Disposicion<SeccionCartera>,
    pendientePedido: Boolean,
    alAtenderPedido: () -> Unit,
    personalizar: @Composable ColumnScope.() -> Unit,
    modifier: Modifier,
) {
    val nombres = nombresVista(nombre)
    val cartera = estado.vistas.getValue(vista)
    val conVista = estado.fondos.isNotEmpty() && vista != Vista.CONJUNTA
    // El aviso de la vista sin nada que enseñar va donde la primera de sus secciones que se vea (o, si se han ocultado
    // todas, donde está la primera de ellas): así no queda un hueco ni se pierde lo que hay que hacer.
    val sitioDelAviso = disposicion.visibles.firstOrNull { it in DE_LA_VISTA } ?: disposicion.orden.first { it in DE_LA_VISTA }
    // Un posible split ya se avisa en lo pendiente, con su botón de cuadrar: la tarjeta del cuadre no lo repite.
    val splitAvisado = estado.splits.isNotEmpty() && disposicion.estaVisible(SeccionCartera.PENDIENTE)
    Column(modifier.fillMaxSize()) {
        // Sin ningún ETF no hay cartera que mirar por vistas: sobra el selector.
        if (estado.fondos.isNotEmpty()) SelectorVistaFijo(vista, nombres, alElegirVista)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .nieblaArriba(desplazamiento)
                .verticalScroll(desplazamiento)
                .padding(horizontal = Espacio.margen)
                .padding(top = if (estado.fondos.isEmpty()) 0.dp else Espacio.bajoSelector, bottom = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            disposicion.orden.forEach { seccion ->
                if (seccion == sitioDelAviso) AvisoDeLaVista(estado, vista, cartera, acciones)
                if (!disposicion.estaVisible(seccion)) return@forEach
                when (seccion) {
                    // Lo pendiente sale en todas las vistas: espera una decisión, sea de quien sea. Va plegado en una línea,
                    // para que el resumen se vea sin desplazar, y sus tarjetas se despliegan ahí mismo.
                    SeccionCartera.PENDIENTE -> PorDecidir(
                        cuantas = estado.porDecidir,
                        conSplit = estado.splits.isNotEmpty(),
                        informativas = estado.gemelos.size,
                        pedido = pendientePedido,
                        alAtenderPedido = alAtenderPedido,
                    ) {
                        EtfsPorDarDeAlta(estado.asignaciones.nuevos, nombre, acciones.darDeAlta)
                        AvisosDeSplit(estado.splits, nombre, acciones.cuadrar)
                        PlanesQueYaNoSeEjecutan(
                            estado.parados, estado.gemelos, nombre, estado::nombreFondo,
                            alTerminar = acciones.terminarPlan,
                            alCambiar = acciones.cambiarPlanParado,
                        )
                        PlanesDetectados(
                            estado.detectados, nombre, { estado.opciones(it) },
                            salidas = { estado.salidasDePlan[it.id] ?: 0 },
                            alElegirEtf = acciones.darEtfAPlan,
                            alElegirOtro = acciones.elegirEtfDePlan,
                            alDescartar = acciones.descartarPlan,
                        )
                        ComprasSinAsignar(
                            estado.comprasSinAsignar, nombre, { estado.opciones(it) },
                            alAsignar = acciones.darEtfACompra,
                            alElegirOtro = acciones.asignarCompra,
                        )
                    }
                    SeccionCartera.GESTION -> GestionCartera(estado, cartera, importaciones, lecturaPrecios, importando, nombre, acciones)
                    else -> if (conVista) SeccionDeLaVista(seccion, estado, vista, nombres.getValue(vista), nombre, cartera, rentabilidad, rentabilidadSabida, acciones, splitAvisado)
                }
            }

            personalizar()
        }
    }
}

/** Las secciones que pintan la cartera de la vista elegida: no salen sin ETF ni en la vista conjunta. */
private val DE_LA_VISTA = SeccionCartera.entries - setOf(SeccionCartera.PENDIENTE, SeccionCartera.GESTION)

/** Lo que dice qué hacer cuando la vista no tiene nada que enseñar: no hay ETF, es la conjunta o no hay participaciones. */
@Composable
private fun AvisoDeLaVista(estado: EstadoCartera, vista: Vista, cartera: CarteraDeVista, acciones: AccionesCartera) {
    when {
        estado.fondos.isEmpty() -> Column {
            EstadoVacio(
                stringResource(R.string.cartera_vacia_titulo),
                stringResource(R.string.cartera_vacia_texto),
                accion = stringResource(R.string.cartera_etf_anadir) to acciones.anadirFondo,
            )
            BotonTexto(
                onClick = acciones.importarPartida,
                modifier = Modifier.offset(x = (-8).dp).heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.cartera_partida_importar))
            }
        }
        // La conjunta es la cuenta compartida: no tiene ETF, y se dice con los dos aros, que es lo que la representa.
        vista == Vista.CONJUNTA -> EstadoVacio(stringResource(R.string.panel_sin_cartera), stringResource(R.string.diseno_conjunta_sin_cartera))
        !cartera.conPosiciones -> Tarjeta {
            EstadoVacio(
                stringResource(R.string.cartera_sin_posiciones_titulo),
                stringResource(R.string.cartera_sin_posiciones_texto),
                accion = stringResource(R.string.cartera_partida_anadir) to { acciones.anadirPartida(null) },
                compacto = true,
            )
        }
    }
}

/** Una sección de la cartera de la vista. El resumen, el cuadre y el gráfico no salen sin participaciones. */
@Composable
private fun SeccionDeLaVista(
    seccion: SeccionCartera,
    estado: EstadoCartera,
    vista: Vista,
    nombreVista: String,
    nombre: (Persona) -> String,
    cartera: CarteraDeVista,
    rentabilidad: RentabilidadCartera?,
    rentabilidadSabida: Boolean,
    acciones: AccionesCartera,
    splitAvisado: Boolean,
) {
    when (seccion) {
        SeccionCartera.RESUMEN -> if (cartera.conPosiciones) ResumenCartera(cartera, vista, nombreVista, estado.hoy, rentabilidad, rentabilidadSabida)
        // Al día no hay nada que hacer: entonces la entrada para cuadrar está en la gestión.
        SeccionCartera.CUADRE -> if (cartera.conPosiciones && cartera.porCuadrar && !(splitAvisado && cartera.porSplit)) HayQueCuadrar(cartera) { acciones.cuadrar(null) }
        SeccionCartera.ETF -> TusEtf(vista, nombreVista, cartera, estado.precios, acciones.abrirEtf, acciones.anadirFondo) { isin ->
            acciones.darDeAlta(estado.asignaciones.nuevos.firstOrNull { it.isin == isin } ?: EtfNuevo(isin, null, 0, Dinero.CERO, emptySet(), 0))
        }
        SeccionCartera.MERCADO -> ComoVaLaBolsa(cartera, nombreVista, hoy = estado.hoy)
        SeccionCartera.PROYECCION -> TarjetaProyeccion(cartera.cifras.valor, cartera.aportaciones, nombre, estado.hoy)
        SeccionCartera.PENDIENTE, SeccionCartera.GESTION -> Unit
    }
}

private const val CLAVE_PESTANA = "pestana"

private fun textoFondoPrimero(app: AppConjunta) = app.getString(R.string.cartera_fondo_primero)

/** `16 oct 2026, 09:40`, en hora de Madrid: el día como en el resto de la app y la hora. */
private fun momento(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(Fechas.MADRID)
    return Fechas.corta(t.toLocalDate()) + ", " + "%02d:%02d".format(t.hour, t.minute)
}

/** Lo leído de un CSV: un texto para el usuario (un error, o los datos de partida ya importados) o lo que haría. */
private sealed interface LecturaCsv {
    data class Aviso(val texto: String) : LecturaCsv
    class Lista(val preparada: ImportadorCsv.Preparada) : LecturaCsv
}

/**
 * Lee el CSV elegido y prepara lo que haría, sin guardar nada. El motivo de un error nunca lleva datos de las filas.
 */
private suspend fun leerCsv(app: AppConjunta, contexto: Context, uri: Uri, persona: Persona): LecturaCsv {
    val archivo = withContext(Dispatchers.IO) { leerArchivo(contexto, uri) }
        ?: return LecturaCsv.Aviso(app.getString(R.string.cartera_csv_ilegible))
    // El archivo de datos de partida también vale aquí: es el botón que cualquiera prueba primero con un CSV.
    if (DatosDePartida.loParece(archivo.second)) return LecturaCsv.Aviso(importarPartida(app, archivo.second, persona))
    return try {
        LecturaCsv.Lista(withContext(Dispatchers.IO) { app.importadorCsv.preparar(archivo.second, persona, archivo.first) })
    } catch (e: IllegalArgumentException) {
        // Los mensajes del lector del CSV no llevan datos de las filas.
        LecturaCsv.Aviso(app.getString(R.string.cartera_csv_error, e.message.orEmpty()))
    } catch (e: RuntimeException) {
        // Cualquier otro fallo: solo el tipo, por si su mensaje llevara datos.
        LecturaCsv.Aviso(app.getString(R.string.cartera_csv_error, e.javaClass.simpleName))
    }
}

/** Guarda el CSV ya confirmado y recalcula categorías y compras. Devuelve el resumen para el usuario. */
private suspend fun guardarCsv(app: AppConjunta, preparada: ImportadorCsv.Preparada): String {
    val resumen = try {
        withContext(Dispatchers.IO) { app.importadorCsv.guardar(preparada) }
    } catch (e: RuntimeException) {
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
            app.getString(R.string.cartera_partida_importado, loQueTrae(app.resources, lectura.datos))
        }
        is DatosDePartida.Lectura.Errores -> app.getString(R.string.cartera_partida_importar_error) + "\n\n" +
            lectura.porLinea.take(MAXIMO_ERRORES).joinToString("\n") { (linea, motivo) ->
                if (linea > 0) app.getString(R.string.cartera_partida_importar_linea, linea, motivo) else motivo
            }
    }
}

/** Guarda los datos ya validados (los ETF, la partida y los planes) y recalcula. */
private suspend fun guardarPartida(app: AppConjunta, datos: DatosDePartida.Leidos) {
    app.cartera.importar(datos)
    app.alCambiarMovimientos()
}

private const val MAXIMO_ERRORES = 6
