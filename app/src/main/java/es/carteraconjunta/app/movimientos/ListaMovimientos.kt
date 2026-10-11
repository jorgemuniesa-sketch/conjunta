package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.PantallaAnalisis
import es.carteraconjunta.app.analisis.PantallaResumenAnual
import es.carteraconjunta.app.buscador.PantallaBuscador
import es.carteraconjunta.app.presupuestos.PantallaDiaADia
import es.carteraconjunta.app.presupuestos.PantallaPresupuestos
import es.carteraconjunta.app.presupuestos.TarjetasPresupuesto
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.PersonalizarAlFinal
import es.carteraconjunta.app.ui.recordarDisposicion
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Meses
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.busqueda.Periodo
import es.carteraconjunta.core.categorias.Concepto
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import es.carteraconjunta.core.pantallas.PestanaEntrada
import es.carteraconjunta.core.pantallas.SeccionAnalisis
import es.carteraconjunta.core.pantallas.SeccionMovimientos
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * Lo que se ve en la pestaña Movimientos: la lista del mes o una de las pantallas interiores a las que lleva. [INICIO]
 * no es una pantalla de aquí: es la pestaña Inicio, desde la que se ha abierto una cifra o una categoría.
 */
private enum class Subpantalla {
    LISTA, PALABRAS, BUSCADOR, ANALISIS, PRESUPUESTOS, POR_REVISAR, RESUMEN_ANUAL, FILTRADOS, ETIQUETAS, ETIQUETA, CIFRA, INICIO, DIA_A_DIA
}

/**
 * El mes en la vista, vivo: se vuelve a calcular al cambiar los movimientos, las cuentas o las notas. null mientras
 * llega la primera lectura. Al cambiar de vista o de mes se deja de esperar el cálculo anterior, así que uno antiguo
 * nunca pisa a uno nuevo; mientras llega el nuevo se sigue viendo el que había, en vez de un «no hay movimientos» que
 * no es verdad.
 */
@Composable
private fun recordarMes(app: AppConjunta, vista: Vista, mes: YearMonth): MesEnVista? {
    val repo = app.movimientos
    val notas = app.notas
    val calculo = LocalCalculo.current
    val flujo = remember(repo, notas, vista, mes, calculo) {
        combine(repo.movimientosDelMes(mes), repo.cuentas, notas.anotaciones) { delMes, cuentas, anotaciones ->
            calcularMes(delMes, cuentas, vista, mes, anotaciones)
        }.flowOn(calculo)
    }
    val leido by flujo.collectAsStateWithLifecycle(null)
    return leido
}

/**
 * La lista del mes nada más entrar y, desde ella, el buscador, lo que queda por revisar, el análisis del mes (con los
 * presupuestos, los gráficos y el resumen del año) y las palabras clave. El mes y la posición de la lista se conservan
 * al entrar en una pantalla interior y volver, y cada pantalla interior conserva lo suyo mientras se entra en otra desde
 * ella (el análisis sigue donde estaba al volver de los movimientos de una categoría); la vista es la de toda la app.
 * Siembra las reglas iniciales la primera vez.
 */
@Composable
internal fun ContenidoMovimientos(app: AppConjunta, modifier: Modifier, alVolverAInicio: (() -> Unit)? = null) {
    var subpantalla by rememberSaveable { mutableStateOf(Subpantalla.LISTA) }
    val mesActual = YearMonth.from(AppConjunta.hoyMadridFecha())
    // La vista es la de toda la app: la que se elija aquí es la de Inicio y el buscador, y se recuerda.
    val vista = vistaElegida(app)
    val alCambiarVista = { nueva: Vista -> app.preferencias.elegirVista(nueva) }
    var mesTexto by rememberSaveable { mutableStateOf(mesActual.toString()) }
    var ano by rememberSaveable { mutableIntStateOf(mesActual.year) }
    // Los movimientos de una categoría o de un comercio que se han pedido ver, y la pantalla desde la que se pidieron.
    var filtro by rememberSaveable(stateSaver = GuardaFiltroLista) { mutableStateOf<FiltroLista?>(null) }
    var filtroDesde by rememberSaveable { mutableStateOf(Subpantalla.ANALISIS) }
    // Las cifras del mes abiertas, una encima de otra (el ahorro y, desde él, los gastos), por sus ids separados por
    // comas, y la pantalla desde la que se abrió la primera.
    var cifrasTexto by rememberSaveable { mutableStateOf("") }
    var cifraDesde by rememberSaveable { mutableStateOf(Subpantalla.LISTA) }
    // La etiqueta abierta (su clave) y la pantalla desde la que se abrió el buscador, con la etiqueta que filtra si se
    // abrió desde ella ("" si no).
    var etiqueta by rememberSaveable { mutableStateOf("") }
    var etiquetaNombre by rememberSaveable { mutableStateOf("") }
    var buscadorDesde by rememberSaveable { mutableStateOf(Subpantalla.LISTA) }
    var buscadorEtiqueta by rememberSaveable { mutableStateOf("") }
    // La etiqueta recién borrada, para poder deshacerlo desde la lista de etiquetas.
    var borrada by remember { mutableStateOf<Lote?>(null) }
    val estadoLista = rememberLazyListState()
    val estados = rememberSaveableStateHolder()
    // Lo pedido desde Inicio (una cifra de «Este mes» o un destacado) se abre al entrar en la pestaña, del mes pedido
    // y en la vista de toda la app. Lo que se abrió así no se queda: si se vuelve a Inicio y luego se entra en la
    // pestaña por abajo, se ve la lista, como siempre.
    val alEntrar = remember { AlEntrar() }
    if (!alEntrar.hecho) {
        alEntrar.hecho = true
        val pedido = app.irAMovimientos.tomar()
        val desdeInicio = (subpantalla == Subpantalla.CIFRA && cifraDesde == Subpantalla.INICIO) ||
            (
                subpantalla == Subpantalla.FILTRADOS &&
                    (filtroDesde == Subpantalla.INICIO || (filtroDesde == Subpantalla.CIFRA && cifraDesde == Subpantalla.INICIO))
                )
        if (pedido != null || desdeInicio) {
            if (subpantalla == Subpantalla.CIFRA) estados.removeState(claveDe(Subpantalla.CIFRA, cifrasTexto))
            estados.removeState(Subpantalla.FILTRADOS.name)
            subpantalla = Subpantalla.LISTA
            cifrasTexto = ""
        }
        when (pedido) {
            null -> Unit
            is DestinoMovimientos.Cifra -> {
                mesTexto = pedido.mes.toString()
                cifrasTexto = pedido.cifra.id
                cifraDesde = Subpantalla.INICIO
                subpantalla = Subpantalla.CIFRA
            }
            is DestinoMovimientos.DeCategoria -> {
                mesTexto = pedido.mes.toString()
                filtro = FiltroLista.deCategoria(pedido.categoria, pedido.mes)
                filtroDesde = Subpantalla.INICIO
                subpantalla = Subpantalla.FILTRADOS
            }
        }
    }
    val mes = YearMonth.parse(mesTexto)
    val cifras = cifrasTexto.split(',').mapNotNull(CifraDelMes::deId)
    // Cada cifra abierta guarda lo suyo (por dónde iba), aunque sean la misma pantalla.
    val clave = claveDe(subpantalla, cifrasTexto)
    // Entrar en una pantalla interior conserva la que se deja; salir de ella hacia atrás la olvida.
    val abrir = { destino: Subpantalla -> subpantalla = destino }
    val volver = { destino: Subpantalla ->
        estados.removeState(clave)
        subpantalla = destino
    }
    // Volver a Inicio: con el enganche de la app si lo hay; si no, con el botón atrás del móvil, que lleva a la pestaña
    // de entrada cuando es Inicio. Si la pestaña de entrada es otra, se vuelve a la lista.
    val entrada by app.preferencias.pestanaEntrada.collectAsStateWithLifecycle()
    val inicioPorAtras = alVolverAInicio == null && PestanaEntrada.deId(entrada) == PestanaEntrada.INICIO
    val despachador = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val volverAInicio = {
        when {
            alVolverAInicio != null -> alVolverAInicio()
            inicioPorAtras && despachador != null -> despachador.onBackPressed()
            else -> volver(Subpantalla.LISTA)
        }
    }
    val volverAInicioTexto = stringResource(
        if (alVolverAInicio != null || inicioPorAtras) R.string.movimientos_volver_inicio else R.string.movimientos_volver,
    )
    val abrirCifra = { cifra: CifraDelMes, desde: Subpantalla ->
        cifrasTexto = cifra.id
        cifraDesde = desde
        abrir(Subpantalla.CIFRA)
    }
    val titulosCifras = cifras.map { tituloDe(it) }
    // Se recuerdan aquí, por encima de las pantallas interiores: al volver de una, la lista ya tiene sus datos y sigue
    // donde estaba en vez de volver arriba.
    val delMes = recordarMes(app, vista, mes)
    val bandeja = recordarBandeja(app, vista)
    val volverAMovimientos = stringResource(R.string.movimientos_volver)
    val volverAAnalisis = stringResource(R.string.movimientos_analisis)
    val volverADiaADia = stringResource(R.string.presupuestos_dia_a_dia)
    val volverAAno = stringResource(R.string.analisis_ano_titulo, ano)
    val volverAEtiquetas = stringResource(R.string.movimientos_etiquetas)
    val abrirBuscador = { desde: Subpantalla, conEtiqueta: String ->
        buscadorDesde = desde
        buscadorEtiqueta = conEtiqueta
        abrir(Subpantalla.BUSCADOR)
    }

    LaunchedEffect(Unit) { app.ambito.launch { app.movimientos.sembrarReglas() } }
    estados.SaveableStateProvider(clave) {
        when (subpantalla) {
            Subpantalla.LISTA -> ConDetalle(app, volverAMovimientos, modifier) { alTocar ->
                ListaMovimientos(
                    app = app,
                    modifier = modifier,
                    vista = vista,
                    mes = mes,
                    mesActual = mesActual,
                    delMes = delMes,
                    porRevisar = bandeja?.takeIf { it.vista == vista }?.cantidad ?: 0,
                    estadoLista = estadoLista,
                    alCambiarVista = alCambiarVista,
                    alCambiarMes = { mesTexto = it.toString() },
                    alAbrir = { destino -> if (destino == Subpantalla.BUSCADOR) abrirBuscador(Subpantalla.LISTA, "") else abrir(destino) },
                    alTocar = alTocar,
                )
            }
            Subpantalla.PALABRAS -> {
                BackHandler { volver(Subpantalla.LISTA) }
                EditorPalabras(app, modifier, alVolver = { volver(Subpantalla.LISTA) })
            }
            // El buscador ya gestiona el botón atrás. Abierto desde una etiqueta, empieza filtrando por ella.
            Subpantalla.BUSCADOR -> PantallaBuscador(
                app,
                alCerrar = { volver(buscadorDesde) },
                modifier = modifier,
                volverA = when (buscadorDesde) {
                    Subpantalla.ETIQUETAS -> volverAEtiquetas
                    Subpantalla.ETIQUETA -> conAlmohadilla(etiquetaNombre)
                    else -> null
                },
                inicial = buscadorEtiqueta.takeIf { it.isNotEmpty() }?.let { Filtro(etiquetas = setOf(it), periodo = Periodo.TODO) },
            )
            Subpantalla.ETIQUETAS -> PantallaEtiquetas(
                app = app,
                modifier = modifier,
                vista = vista,
                borrada = borrada,
                alCambiarVista = alCambiarVista,
                alOlvidarBorrada = { borrada = null },
                alAbrir = { resumen ->
                    etiqueta = resumen.clave
                    etiquetaNombre = resumen.etiqueta
                    borrada = null
                    abrir(Subpantalla.ETIQUETA)
                },
                alBuscar = { abrirBuscador(Subpantalla.ETIQUETAS, "") },
                alVolver = {
                    borrada = null
                    volver(Subpantalla.LISTA)
                },
            )
            Subpantalla.ETIQUETA -> PantallaEtiqueta(
                app = app,
                modifier = modifier,
                vista = vista,
                clave = etiqueta,
                nombre = etiquetaNombre,
                alRenombrar = { nueva ->
                    etiqueta = Etiquetas.clave(nueva)
                    etiquetaNombre = nueva
                },
                alBorrar = { lote ->
                    borrada = lote
                    volver(Subpantalla.ETIQUETAS)
                },
                alBuscar = { abrirBuscador(Subpantalla.ETIQUETA, etiqueta) },
                alVolver = { volver(Subpantalla.ETIQUETAS) },
            )
            Subpantalla.POR_REVISAR -> PantallaPorRevisar(app, modifier, vista, bandeja, alCambiarVista, alVolver = { volver(Subpantalla.LISTA) })
            Subpantalla.ANALISIS -> AnalisisDelMes(
                app = app,
                modifier = modifier,
                vista = vista,
                mes = mes,
                mesActual = mesActual,
                delMes = delMes,
                alCambiarVista = alCambiarVista,
                alCambiarMes = { mesTexto = it.toString() },
                alEditarPresupuestos = { abrir(Subpantalla.PRESUPUESTOS) },
                alVerDiaADia = { abrir(Subpantalla.DIA_A_DIA) },
                alVerFiltrados = {
                    filtro = it
                    filtroDesde = Subpantalla.ANALISIS
                    abrir(Subpantalla.FILTRADOS)
                },
                alVerCifra = { abrirCifra(it, Subpantalla.ANALISIS) },
                alVerAno = {
                    ano = mes.year
                    abrir(Subpantalla.RESUMEN_ANUAL)
                },
                alVolver = { volver(Subpantalla.LISTA) },
            )
            // A los presupuestos se llega desde el análisis, y allí se vuelve.
            Subpantalla.PRESUPUESTOS -> PantallaPresupuestos(
                app,
                volverAAnalisis,
                alVolver = { volver(Subpantalla.ANALISIS) },
                modifier = modifier,
            )
            // Al gasto del día a día se llega desde los presupuestos del análisis, y allí se vuelve.
            Subpantalla.DIA_A_DIA -> PantallaDiaADia(
                app = app,
                vista = vista,
                mes = mes,
                volverA = volverAAnalisis,
                alVolver = { volver(Subpantalla.ANALISIS) },
                alVerCategoria = { categoria ->
                    filtro = FiltroLista.deCategoria(categoria, mes)
                    filtroDesde = Subpantalla.DIA_A_DIA
                    abrir(Subpantalla.FILTRADOS)
                },
                modifier = modifier,
            )
            // Al resumen del año también se llega desde el análisis.
            Subpantalla.RESUMEN_ANUAL -> PantallaResumenAnual(
                app = app,
                vista = vista,
                ano = ano,
                volverA = volverAAnalisis,
                modifier = modifier,
                alCambiarVista = alCambiarVista,
                alElegirAno = { ano = it },
                alVerCategoria = { categoria ->
                    filtro = FiltroLista.deCategoria(categoria, ano)
                    filtroDesde = Subpantalla.RESUMEN_ANUAL
                    abrir(Subpantalla.FILTRADOS)
                },
                alVerMes = { elegido ->
                    mesTexto = elegido.toString()
                    // Se vuelve al análisis, pero al de ese mes y desde arriba.
                    estados.removeState(Subpantalla.ANALISIS.name)
                    volver(Subpantalla.ANALISIS)
                },
                alVolver = { volver(Subpantalla.ANALISIS) },
            )
            Subpantalla.FILTRADOS -> {
                val pedido = filtro
                if (pedido == null) {
                    LaunchedEffect(Unit) { volver(Subpantalla.ANALISIS) }
                } else {
                    PantallaFiltrados(
                        app = app,
                        modifier = modifier,
                        vista = vista,
                        filtro = pedido,
                        volverA = when (filtroDesde) {
                            Subpantalla.RESUMEN_ANUAL -> volverAAno
                            Subpantalla.CIFRA -> titulosCifras.lastOrNull() ?: volverAMovimientos
                            Subpantalla.INICIO -> volverAInicioTexto
                            Subpantalla.DIA_A_DIA -> volverADiaADia
                            else -> volverAAnalisis
                        },
                        alVolver = { if (filtroDesde == Subpantalla.INICIO) volverAInicio() else volver(filtroDesde) },
                        // Abierta desde Inicio, el botón atrás del móvil ya lleva allí.
                        conAtras = !(filtroDesde == Subpantalla.INICIO && inicioPorAtras),
                    )
                }
            }
            Subpantalla.CIFRA -> {
                val cifra = cifras.lastOrNull()
                if (cifra == null) {
                    LaunchedEffect(Unit) { volver(Subpantalla.LISTA) }
                } else {
                    val enLaBase = cifras.size == 1
                    val atras = {
                        when {
                            !enLaBase -> {
                                estados.removeState(clave)
                                cifrasTexto = cifras.dropLast(1).joinToString(",") { it.id }
                            }
                            cifraDesde == Subpantalla.INICIO -> volverAInicio()
                            else -> volver(cifraDesde)
                        }
                    }
                    // Abierta desde Inicio, el botón atrás del móvil ya lleva allí.
                    BackHandler(enabled = !(enLaBase && cifraDesde == Subpantalla.INICIO && inicioPorAtras), onBack = atras)
                    PantallaCifra(
                        app = app,
                        modifier = modifier,
                        vista = vista,
                        cifra = cifra,
                        mes = mes,
                        volverA = when {
                            !enLaBase -> titulosCifras[titulosCifras.size - 2]
                            cifraDesde == Subpantalla.INICIO -> volverAInicioTexto
                            cifraDesde == Subpantalla.ANALISIS -> volverAAnalisis
                            else -> volverAMovimientos
                        },
                        alVolver = atras,
                        alVerCifra = { otra -> if (otra != cifra) cifrasTexto = (cifras + otra).joinToString(",") { it.id } },
                        alVerCategoria = { categoria ->
                            filtro = FiltroLista.deCategoria(categoria, mes)
                            filtroDesde = Subpantalla.CIFRA
                            abrir(Subpantalla.FILTRADOS)
                        },
                    )
                }
            }
            Subpantalla.INICIO -> LaunchedEffect(Unit) { subpantalla = Subpantalla.LISTA }
        }
    }
}

/** Lo que se hace una sola vez cada vez que se entra en la pestaña: atender lo pedido desde Inicio. */
private class AlEntrar {
    var hecho = false
}

/** La clave con la que cada pantalla interior guarda lo suyo; la de una cifra lleva las cifras abiertas. */
private fun claveDe(subpantalla: Subpantalla, cifras: String): String =
    if (subpantalla == Subpantalla.CIFRA) subpantalla.name + ":" + cifras else subpantalla.name

/**
 * El análisis del mes y de la vista que se estaban viendo en la lista, con los presupuestos, los gastos por categoría
 * y los ingresos y gastos de los últimos 12 meses por delante. La vista y el mes se pueden cambiar sin salir.
 * [delMes] es lo ya calculado para la lista (null si aún no ha llegado).
 */
@Composable
private fun AnalisisDelMes(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    mes: YearMonth,
    mesActual: YearMonth,
    delMes: MesEnVista?,
    alCambiarVista: (Vista) -> Unit,
    alCambiarMes: (YearMonth) -> Unit,
    alEditarPresupuestos: () -> Unit,
    alVerDiaADia: () -> Unit,
    alVerFiltrados: (FiltroLista) -> Unit,
    alVerCifra: (CifraDelMes) -> Unit,
    alVerAno: () -> Unit,
    alVolver: () -> Unit,
) {
    BackHandler(onBack = alVolver)
    val repo = app.movimientos
    val calculo = LocalCalculo.current
    val disposicion = recordarDisposicion(app, PantallaPersonalizable.ANALISIS)
    // Los últimos 12 meses para el gráfico de ingresos y gastos: una lectura por mes, con lo que ya da el repositorio.
    // Los totales de cada mes se calculan fuera del hilo de la pantalla; null mientras llegan los primeros. Con el
    // gráfico oculto no se leen.
    val conDoceMeses = disposicion.estaVisible(SeccionAnalisis.INGRESOS_Y_GASTOS)
    val meses = remember(mesActual) { Meses.ultimos(mesActual, 12) }
    val porMesFlujo = remember<Flow<List<TotalesMes>?>>(repo, meses, vista, calculo, conDoceMeses) {
        if (!conDoceMeses) {
            flowOf(null)
        } else {
            val anual = combine(meses.map { repo.movimientosDelMes(it) }) { porMes -> porMes.toList().flatten() }
            combine(anual, repo.cuentas) { movimientos, cuentas -> Meses.alinear(Totales.porMes(movimientos, cuentas, vista), meses) }
                .flowOn(calculo)
        }
    }
    val porMes by porMesFlujo.collectAsStateWithLifecycle(null)
    val totales = delMes?.totales

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Espacio.l)) {
            BotonVolver(stringResource(R.string.movimientos_volver), alVolver)
            SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, alCambiarVista)
        }
        PantallaAnalisis(
            app,
            vista,
            mes,
            Modifier.weight(1f),
            alVerCategoria = { alVerFiltrados(FiltroLista.deCategoria(it, mes)) },
            alVerComercio = { alVerFiltrados(FiltroLista.deComercio(it.clave, it.nombre, mes)) },
            alVerCifra = alVerCifra,
            alVerAno = alVerAno,
            disposicion = disposicion,
            extra = { seccion ->
                when (seccion) {
                    SeccionAnalisis.PRESUPUESTOS -> Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        CabeceraSeccion(
                            stringResource(R.string.presupuestos_titulo),
                            accion = {
                                TextButton(onClick = alEditarPresupuestos) {
                                    Icon(painterResource(R.drawable.ic_editar), contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text(stringResource(R.string.movimientos_editar_presupuestos), Modifier.padding(start = Espacio.s))
                                }
                            },
                        )
                        TarjetasPresupuesto(app, vista, mes, alVerDiaADia = alVerDiaADia)
                    }
                    SeccionAnalisis.GASTOS_POR_CATEGORIA -> if (totales != null && totales.gastosPorCategoria.isNotEmpty()) {
                        GastosPorCategoria(totales) { alVerFiltrados(FiltroLista.deCategoria(it, mes)) }
                    }
                    SeccionAnalisis.INGRESOS_Y_GASTOS -> porMes?.let { IngresosYGastos(it, mes, alCambiarMes) }
                    else -> Unit
                }
            },
            personalizar = { PersonalizarAlFinal(app, PantallaPersonalizable.ANALISIS, Modifier.align(Alignment.CenterHorizontally)) },
        )
    }
}

@Composable
private fun ListaMovimientos(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    mes: YearMonth,
    mesActual: YearMonth,
    delMes: MesEnVista?,
    porRevisar: Int,
    estadoLista: LazyListState,
    alCambiarVista: (Vista) -> Unit,
    alCambiarMes: (YearMonth) -> Unit,
    alAbrir: (Subpantalla) -> Unit,
    alTocar: (Movimiento) -> Unit,
) {
    val repo = app.movimientos

    val hay by repo.hayMovimientos.collectAsStateWithLifecycle(true)
    val nombres = nombresVista { app.preferencias.nombre(it) }
    val disposicion = recordarDisposicion(app, PantallaPersonalizable.MOVIMIENTOS)

    if (!hay) {
        Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            EstadoVacio(
                stringResource(R.string.movimientos_vacio_titulo),
                stringResource(R.string.movimientos_vacio_texto),
                icono = R.drawable.ic_movimientos,
                accion = stringResource(R.string.movimientos_palabras_clave) to { alAbrir(Subpantalla.PALABRAS) },
            )
        }
        return
    }

    if (delMes == null) {
        // Aún no ha llegado la primera lectura: se dice que está cargando en vez de «no hay movimientos este mes», que
        // todavía no se sabe. Sin la lista, para que su posición guardada siga valiendo cuando lleguen los movimientos,
        // y sin botones: al llegar se cambia todo lo pintado, y un toque dado justo entonces se perdería.
        Column(modifier.fillMaxSize().padding(horizontal = Espacio.l, vertical = Espacio.m)) { Cargando() }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = estadoLista,
        contentPadding = PaddingValues(horizontal = Espacio.l, vertical = Espacio.m),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        item { SelectorVista(vista, nombres, alCambiarVista) }
        item {
            NavegadorMes(
                mes = mes,
                hayAnterior = true,
                haySiguiente = mes < mesActual,
                alAnterior = { alCambiarMes(mes.minusMonths(1)) },
                alSiguiente = { alCambiarMes(mes.plusMonths(1)) },
            )
        }
        // Lo de debajo del mes va en el orden que ha elegido la persona, y sin lo que haya ocultado.
        disposicion.visibles.forEach { seccion ->
            when (seccion) {
                SeccionMovimientos.ACCESOS -> item(key = "accesos") { AccionesLista(alAbrir) }
                // Las cifras del mes en una línea: el desglose, los presupuestos y los gráficos están en Análisis.
                SeccionMovimientos.RESUMEN -> item(key = "resumen") { ResumenCompacto(delMes.totales) { alAbrir(Subpantalla.ANALISIS) } }
                // Lo que la app no ha sabido clasificar: una fila discreta que desaparece cuando no queda nada.
                SeccionMovimientos.POR_REVISAR -> if (porRevisar > 0) {
                    item(key = "por-revisar") { FilaPorRevisar(porRevisar) { alAbrir(Subpantalla.POR_REVISAR) } }
                }
                SeccionMovimientos.LISTA -> listaDelMes(delMes, alAbrir, alTocar)
            }
        }
        item(key = "personalizar") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PersonalizarAlFinal(app, PantallaPersonalizable.MOVIMIENTOS) }
        }
    }
}

/** La cabecera de los movimientos del mes (con el acceso a las palabras clave) y sus días, como filas de la lista. */
private fun LazyListScope.listaDelMes(delMes: MesEnVista, alAbrir: (Subpantalla) -> Unit, alTocar: (Movimiento) -> Unit) {
    item(key = "cabecera-lista") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.diseno_movimientos_del_mes, delMes.cantidad),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextButton(onClick = { alAbrir(Subpantalla.PALABRAS) }) {
                Icon(painterResource(R.drawable.ic_etiqueta), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.movimientos_palabras_clave), Modifier.padding(start = Espacio.s))
            }
        }
    }
    if (delMes.cantidad == 0) {
        item(key = "mes-vacio") { TextoSuave(stringResource(R.string.movimientos_vacio_mes)) }
    }
    items(delMes.porDia, key = { it.first.toString() }) { (fecha, movimientos) ->
        DiaDeMovimientos(fecha, movimientos, delMes.cuentasPorId, delMes.anotaciones, alTocar)
    }
}

/**
 * Los movimientos de un día en una tarjeta, con el día encima. Tocar uno abre su detalle. Los que tienen nota o
 * etiquetas ([anotaciones]) lo dicen en una línea pequeña.
 */
@Composable
internal fun DiaDeMovimientos(
    fecha: LocalDate,
    movimientos: List<Movimiento>,
    cuentasPorId: Map<String, Cuenta>,
    anotaciones: Anotaciones,
    alTocar: (Movimiento) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Text(
            Formato.dia(fecha),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Espacio.xs),
        )
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            movimientos.forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                FilaMovimiento(m, cuentasPorId[m.cuentaId], anotaciones.de(m)) { alTocar(m) }
            }
        }
    }
}

/** Los botones de la lista: el buscador, el análisis del mes y las etiquetas. */
@Composable
private fun AccionesLista(alAbrir: (Subpantalla) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        BotonAccion(R.drawable.ic_buscar, stringResource(R.string.movimientos_buscar), Modifier.weight(1f)) {
            alAbrir(Subpantalla.BUSCADOR)
        }
        BotonAccion(R.drawable.ic_grafico, stringResource(R.string.movimientos_analisis), Modifier.weight(1f)) {
            alAbrir(Subpantalla.ANALISIS)
        }
        BotonAccion(R.drawable.ic_almohadilla, stringResource(R.string.movimientos_etiquetas), Modifier.weight(1f)) {
            alAbrir(Subpantalla.ETIQUETAS)
        }
    }
}

/** Botón ancho con icono que lleva a una pantalla interior. */
@Composable
private fun BotonAccion(@DrawableRes icono: Int, texto: String, modifier: Modifier = Modifier, alPulsar: () -> Unit) {
    FilledTonalButton(onClick = alPulsar, modifier = modifier, contentPadding = PaddingValues(horizontal = Espacio.m, vertical = Espacio.s)) {
        Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NavegadorMes(mes: YearMonth, hayAnterior: Boolean, haySiguiente: Boolean, alAnterior: () -> Unit, alSiguiente: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = alAnterior, enabled = hayAnterior) {
            Icon(painterResource(R.drawable.ic_chevron_izquierda), contentDescription = stringResource(R.string.movimientos_mes_anterior))
        }
        Text(
            nombreMes(mes),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        IconButton(onClick = alSiguiente, enabled = haySiguiente) {
            Icon(painterResource(R.drawable.ic_chevron_derecha), contentDescription = stringResource(R.string.movimientos_mes_siguiente))
        }
    }
}

@Composable
private fun FilaMovimiento(m: Movimiento, cuenta: Cuenta?, anotacion: Anotacion?, alTocar: () -> Unit) {
    val actual = m.categoria
    val esTraspaso = actual == Categoria.TRASPASO
    val concepto = conceptoDe(m)
    val categoria = when {
        esTraspaso -> stringResource(R.string.movimientos_traspaso)
        actual == null -> stringResource(R.string.movimientos_sin_categoria)
        m.origenCategoria == OrigenCategoria.MANUAL -> stringResource(R.string.movimientos_a_mano, nombreDeCategoria(m, actual))
        else -> nombreDeCategoria(m, actual)
    }
    val detalle = listOfNotNull(cuenta?.let(::nombreCuenta), categoria).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = alTocar)
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.l, vertical = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(actual)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(concepto, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            if (anotacion != null && !anotacion.vacia) LineaAnotacion(anotacion)
        }
        Text(
            conSigno(m.importe),
            style = MaterialTheme.typography.titleSmall,
            // Un traspaso o una inversión no son un gasto ni un ingreso: el dinero solo cambia de sitio, y no va en color.
            color = if (Totales.cambiaDeSitio(m)) MaterialTheme.colorScheme.onSurfaceVariant else colorImporte(m.importe) ?: Color.Unspecified,
        )
    }
}

/**
 * El nombre de [categoria] para [m]. Una inversión dice además hacia dónde va el dinero, porque no es un gasto: pasa del
 * efectivo a la cartera (o vuelve de ella, si entra). Una devolución lo dice: «Restaurantes, devolución».
 */
@Composable
internal fun nombreDeCategoria(m: Movimiento, categoria: Categoria): String = when {
    // Una devolución (también un Bizum que entra) no es un ingreso: lo dice para que el verde no engañe.
    Devoluciones.esDevolucion(m) -> stringResource(R.string.movimientos_devolucion_de, categoria.nombre)
    categoria != Categoria.INVERSION -> categoria.nombre
    m.importe.centimos > 0 -> stringResource(R.string.movimientos_inversion_entra)
    else -> stringResource(R.string.movimientos_inversion_sale)
}

/**
 * Todo lo que da el banco ([Concepto]): la descripción; si no hay, la contraparte (si es una cuenta, con la operación
 * delante: «Transferencia enviada · ES91 2100 …»); si tampoco, lo que dice el banco de la operación; y solo si no hay
 * nada, «Sin concepto» (Trade Republic no da concepto).
 */
@Composable
internal fun conceptoDe(m: Movimiento): String = Concepto.de(m) ?: stringResource(R.string.movimientos_sin_concepto)

@Composable
internal fun TextoSuave(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Verde si entra dinero, coral si sale; null (color normal) si es cero. El signo va siempre en el texto. */
@Composable
internal fun colorImporte(importe: Dinero): Color? = when {
    importe.centimos > 0 -> Conjunta.colores.positivo
    importe.centimos < 0 -> Conjunta.colores.negativo
    else -> null
}

/** `Octubre de 2026`. */
internal fun nombreMes(mes: YearMonth): String = Formato.mesLargo(mes).replaceFirstChar { it.uppercaseChar() }

/** `+1.234,56 €` si entra dinero, `-12,00 €` si sale. */
internal fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()

internal fun nombreCuenta(cuenta: Cuenta): String = cuenta.alias?.takeIf { it.isNotBlank() } ?: cuenta.nombre
