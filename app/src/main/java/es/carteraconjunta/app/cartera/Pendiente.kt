package es.carteraconjunta.app.cartera

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.FormularioPlan
import es.carteraconjunta.core.inversiones.PlanesParados
import es.carteraconjunta.core.inversiones.PropuestaEtf
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Plan
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate

/*
 * Lo pendiente de la pestaña Cartera, debajo del resumen y en todas las vistas: los ETF que dicen los conceptos y aún no
 * están dados de alta, los posibles splits, los planes que ya no se ejecutan, los planes detectados a los que la app no
 * ha podido dar su ETF sola y las compras sin ETF. Va plegado en una línea («2 cosas por decidir · Ver») para que el
 * valor de la cartera se vea sin desplazar; al tocarla, se despliegan ahí mismo sus tarjetas. Todo se resuelve con un
 * toque: el ETF más probable ya va propuesto y, si no lo hay, los ETF de la persona salen a mano.
 *
 * No es un error, es una pregunta: cada tarjeta lleva el icono de lo que pregunta (un ETF, un plan, una compra) en el
 * ámbar de lo que pide atención, y la respuesta en el verde de la marca, a un toque.
 */

/** Cómo elegir el ETF de algo pendiente: la propuesta, si la hay, y los ETF para elegir con un toque. */
internal data class OpcionesEtf(
    /** El ETF más probable y por qué. */
    val propuesta: Pair<Fondo, PropuestaEtf.Por>? = null,
    /** Los ETF dados de alta, primero los de la persona. */
    val fondos: List<Fondo> = emptyList(),
    /** El ISIN que dice el concepto y que aún no está en Cartera: hasta que se dé de alta no se elige nada. */
    val esperaA: String? = null,
)

/** Las opciones de un plan detectado sin ETF, con lo que sabe [estado]. */
internal fun EstadoCartera.opciones(plan: Plan): OpcionesEtf = OpcionesEtf(
    propuesta = asignaciones.propuestasPlan[plan.id]?.let { p -> fondos.firstOrNull { it.isin == p.isin }?.let { it to p.por } },
    fondos = fondosPara(plan.persona),
    esperaA = asignaciones.esperanAlta[plan.id],
)

/** Las opciones de una compra sin ETF. */
internal fun EstadoCartera.opciones(compra: Compra): OpcionesEtf = OpcionesEtf(
    propuesta = asignaciones.propuestasCompra[compra.clave]?.let { p -> fondos.firstOrNull { it.isin == p.isin }?.let { it to p.por } },
    fondos = fondosPara(compra.persona),
)

/**
 * Lo que pide Inicio al tocar «Pendiente en Cartera»: que Cartera se abra con lo pendiente desplegado y a la vista. Lo
 * atiende [PorDecidir], que lo vuelve a poner a false. Solo vive mientras la app está abierta; no se guarda.
 */
internal fun AppConjunta.pendientePedido(): MutableStateFlow<Boolean> = servicio("cartera.pendientePedido") { MutableStateFlow(false) }

/**
 * Lo pendiente, plegado: una línea con su icono que dice cuántas cosas esperan una decisión ([cuantas],
 * [EstadoCartera.porDecidir]) y «Ver»; al tocarla se despliegan debajo, ahí mismo, las [tarjetas] de siempre (y otra vez
 * se pliegan). Para TalkBack es un botón con su estado, plegado o desplegado. Se recuerda desplegada mientras se va a otra
 * pestaña y se vuelve.
 *
 * - Con un posible split ([conSplit]) no se pliega: un split cambia mucho la cifra y no puede quedar escondido. La línea
 *   lo nombra («Posible split · 2 cosas por decidir») y las tarjetas se ven siempre.
 * - Lo que pide algo va en el ámbar de lo que pide atención. Si solo hay planes iguales de los que la app ya ha elegido
 *   cuál sigue ([informativas]), no piden nada: la línea va en gris («1 plan dado por terminado · Ver») y se despliega
 *   igual. Con otras cosas pendientes, su tarjeta va en el desplegado sin contar.
 * - Sin nada de eso no sale.
 *
 * Con [pedido] (desde Inicio, [pendientePedido]) se despliega y se trae a la vista; después se avisa con [alAtenderPedido].
 */
@Composable
internal fun PorDecidir(
    cuantas: Int,
    conSplit: Boolean,
    informativas: Int,
    pedido: Boolean = false,
    alAtenderPedido: () -> Unit = {},
    tarjetas: @Composable () -> Unit,
) {
    if (cuantas <= 0 && informativas <= 0) {
        // Nada que enseñar: el pedido de Inicio ya no tiene a qué llevar.
        LaunchedEffect(pedido) { if (pedido) alAtenderPedido() }
        return
    }
    var abierta by rememberSaveable { mutableStateOf(false) }
    val desplegada = abierta || conSplit
    val traer = remember { BringIntoViewRequester() }
    LaunchedEffect(pedido) {
        if (!pedido) return@LaunchedEffect
        abierta = true
        // Que termine de desplegarse antes de traerla a la vista, para que se vean también sus tarjetas.
        delay(Movimiento.MEDIO.toLong())
        traer.bringIntoView()
        alAtenderPedido()
    }
    val giro by animateFloatAsState(if (desplegada) -90f else 90f, tween(Movimiento.MEDIO, easing = Movimiento.Estandar), label = "por-decidir")
    val estado = stringResource(if (desplegada) R.string.cartera_por_decidir_desplegado else R.string.cartera_por_decidir_plegado)
    val accion = stringResource(if (desplegada) R.string.cartera_plegar else R.string.cartera_ver)
    val pide = cuantas > 0
    val color = if (pide) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant
    val cuantasCosas = if (pide) {
        pluralStringResource(R.plurals.cartera_por_decidir, cuantas, cuantas)
    } else {
        pluralStringResource(R.plurals.cartera_gemelos_linea, informativas, informativas)
    }
    Column(Modifier.bringIntoViewRequester(traer)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(if (pide) Conjunta.colores.atencionSuave else colorBaldosa())
                .then(
                    if (conSplit) {
                        // Siempre desplegada: no hay nada que tocar, la línea solo dice lo que hay debajo.
                        Modifier.semantics(mergeDescendants = true) { heading() }
                    } else {
                        Modifier
                            .clickable(onClickLabel = accion, role = Role.Button) { abierta = !abierta }
                            .semantics { stateDescription = estado }
                    },
                )
                .heightIn(min = 48.dp)
                .padding(horizontal = Espacio.l, vertical = Espacio.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
        ) {
            Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Text(
                if (conSplit) {
                    stringResource(R.string.cartera_por_decidir_split, cuantasCosas)
                } else {
                    stringResource(R.string.cartera_por_decidir_linea, cuantasCosas, accion)
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = color,
            )
            if (!conSplit) {
                Icon(
                    painterResource(R.drawable.ic_chevron_derecha),
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp).rotate(giro),
                )
            }
        }
        AnimatedVisibility(
            desplegada,
            enter = expandVertically(tween(Movimiento.MEDIO, easing = Movimiento.Llegada)) + fadeIn(tween(Movimiento.MEDIO, delayMillis = 40)),
            exit = shrinkVertically(tween(Movimiento.MEDIO, easing = Movimiento.Estandar)) + fadeOut(tween(Movimiento.CORTO)),
        ) {
            // El hueco de encima va dentro: plegada, la línea no deja un hueco de más debajo.
            Column(Modifier.padding(top = Espacio.entreSecciones), verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones)) {
                tarjetas()
            }
        }
    }
}

/** Cabecera de una tarjeta de lo pendiente: el icono de lo que se pregunta, el título y qué hay que hacer. */
@Composable
private fun CabeceraPendiente(@DrawableRes icono: Int, titulo: String, ayuda: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        IconoCirculo(icono, Conjunta.colores.atencion, tamano = 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(ayuda, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Los ETF que dicen los conceptos de Trade Republic y aún no están en Cartera. Sus compras ya van a ellos; darlos de alta
 * (con el ISIN y, si el concepto lo dice, el nombre ya escritos) les pone nombre y precio, y los planes que los esperan
 * pasan a comprarlos solos.
 */
@Composable
internal fun EtfsPorDarDeAlta(nuevos: List<EtfNuevo>, nombre: (Persona) -> String, alDarDeAlta: (EtfNuevo) -> Unit) {
    if (nuevos.isEmpty()) return
    Tarjeta(separacion = Espacio.m) {
        CabeceraPendiente(R.drawable.ic_anadir, stringResource(R.string.cartera_nuevos), stringResource(R.string.cartera_nuevos_ayuda))
        nuevos.forEach { n ->
            Separador()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(n.nombre ?: n.isin, style = MaterialTheme.typography.titleSmall)
                    val gris = MaterialTheme.colorScheme.onSurfaceVariant
                    if (n.nombre != null) Text(n.isin, style = MaterialTheme.typography.bodySmall, color = gris)
                    val partes = buildList {
                        if (n.personas.isNotEmpty()) add(n.personas.joinToString(" y ") { nombre(it) })
                        if (n.compras > 0) {
                            add(pluralStringResource(R.plurals.cartera_nuevo_compras, n.compras, n.compras))
                            add(n.importe.formatear())
                        }
                    }
                    if (partes.isNotEmpty()) Text(partes.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = gris)
                    if (n.planes > 0) {
                        Text(pluralStringResource(R.plurals.cartera_nuevo_planes, n.planes, n.planes), style = MaterialTheme.typography.bodySmall, color = gris)
                    }
                }
                Boton(onClick = { alDarDeAlta(n) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cartera_dar_de_alta)) }
            }
        }
    }
}

/**
 * Los ETF cuyo precio de cierre ha saltado más de un 30 % de un día para otro: lo normal es un split, y Trade Republic
 * habrá cambiado las participaciones. Hasta que se cuadran, la app cuenta las de antes con el precio nuevo. Ese día no
 * cuenta en «Cómo va la bolsa».
 */
@Composable
internal fun AvisosDeSplit(avisos: List<AvisoSplit>, nombre: (Persona) -> String, alCuadrar: (Persona?) -> Unit) {
    if (avisos.isEmpty()) return
    Tarjeta(separacion = Espacio.m) {
        CabeceraPendiente(R.drawable.ic_info, stringResource(R.string.cartera_split_titulo), stringResource(R.string.cartera_split_ayuda))
        avisos.forEach { a ->
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${a.fondo.nombre} · ${a.personas.joinToString(" y ") { nombre(it) }}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(
                            R.string.cartera_split_detalle,
                            precioEnEuros(a.salto.antes.precio),
                            precioEnEuros(a.salto.despues.precio),
                            Fechas.corta(a.salto.fecha),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Boton(onClick = { alCuadrar(a.personas.singleOrNull()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.cartera_cuadrar))
                }
            }
        }
    }
}

/**
 * Planes que han dejado de ejecutarse ([PlanesParados]). Uno dado de alta a mano lleva la propuesta de terminarlo el día
 * de su última ejecución, para que deje de contar en la proyección. Con dos planes iguales de los que solo sigue uno, la
 * app ya ha terminado uno (el que no se lleva las salidas, que van al más antiguo): se dice cuál sigue y, si en Trade
 * Republic se paró el otro, un toque lo cambia.
 */
@Composable
internal fun PlanesQueYaNoSeEjecutan(
    parados: List<PlanesParados.Parado>,
    gemelos: List<Pair<Plan, Plan>>,
    nombre: (Persona) -> String,
    nombreFondo: (String?) -> String,
    alTerminar: (Plan, LocalDate) -> Unit,
    alCambiar: (parado: Plan, sigue: Plan) -> Unit,
) {
    if (parados.isEmpty() && gemelos.isEmpty()) return
    Tarjeta(separacion = Espacio.m) {
        CabeceraPendiente(R.drawable.ic_calendario, stringResource(R.string.cartera_parados), stringResource(R.string.cartera_parados_ayuda))
        val gris = MaterialTheme.colorScheme.onSurfaceVariant
        parados.forEach { p ->
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${nombre(p.plan.persona)} · ${nombreFondo(p.plan.isin)}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.cartera_parado_detalle, cuandoPlan(p.plan), Fechas.corta(p.fin)),
                        style = MaterialTheme.typography.bodySmall,
                        color = gris,
                    )
                }
                Boton(onClick = { alTerminar(p.plan, p.fin) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.cartera_parado_terminar, Fechas.corta(p.fin)))
                }
            }
        }
        gemelos.forEach { (parado, sigue) ->
            val fin = parado.fin ?: return@forEach
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "${nombre(parado.persona)} · ${parado.importe.formatear()} ${FormularioPlan.cuando(parado.diaSemana)}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        stringResource(
                            R.string.cartera_gemelo_detalle,
                            Fechas.corta(fin),
                            nombreFondo(sigue.isin),
                            nombreFondo(parado.isin),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = gris,
                    )
                }
                BotonTexto(onClick = { alCambiar(parado, sigue) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.cartera_gemelo_cambiar, nombreFondo(sigue.isin)))
                }
            }
        }
    }
}

/**
 * Planes detectados a los que la app no ha podido dar su ETF sola. Se elige con un toque: el más probable, si lo hay, o
 * uno de los ETF de la persona. Elegido una vez, vale para todas sus compras. Descartarlo no lo vuelve a proponer.
 * Debajo de la persona y el importe, cada cuánto es, desde qué día (su primera salida) y cuántas salidas lleva
 * ([salidas]): «Cada semana · desde el 3 ago 2026 · 12 compras».
 */
@Composable
internal fun PlanesDetectados(
    planes: List<Plan>,
    nombre: (Persona) -> String,
    opciones: (Plan) -> OpcionesEtf,
    alElegirEtf: (Plan, String) -> Unit,
    alElegirOtro: (Plan) -> Unit,
    alDescartar: (Plan) -> Unit,
    salidas: (Plan) -> Int = { 0 },
) {
    if (planes.isEmpty()) return
    Tarjeta(separacion = Espacio.m) {
        CabeceraPendiente(R.drawable.ic_calendario, stringResource(R.string.cartera_detectados), stringResource(R.string.cartera_detectados_ayuda))
        planes.forEach { p ->
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${nombre(p.persona)} · ${p.importe.formatear()}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        cuandoDetectado(p, salidas(p)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ElegirEtfConUnToque(
                    opciones(p),
                    nombre(p.persona),
                    pregunta = stringResource(R.string.cartera_que_etf_plan),
                    alElegir = { alElegirEtf(p, it) },
                    alElegirOtro = { alElegirOtro(p) },
                    alDescartar = { alDescartar(p) },
                )
            }
        }
    }
}

/**
 * Cada cuánto es un plan detectado, desde su primera salida y cuántas lleva: «Cada lunes · desde el 1 jun 2026 · 13
 * compras». Una propuesta lleva fin cuando ya hay un plan de ese importe que empieza después (acaba la víspera): «del 1
 * jun 2026 al 30 ago 2026».
 */
@Composable
private fun cuandoDetectado(plan: Plan, salidas: Int): String {
    val cada = if (plan.diaFijo) {
        stringResource(R.string.cartera_detectado_cada_dia, FormularioPlan.nombreDia(plan.diaSemana))
    } else {
        stringResource(R.string.cartera_detectado_cada_semana)
    }
    val fin = plan.fin
    val fechas = if (fin == null) {
        stringResource(R.string.cartera_detectado_desde, Fechas.corta(plan.inicio))
    } else {
        stringResource(R.string.cartera_detectado_entre, Fechas.corta(plan.inicio), Fechas.corta(fin))
    }
    val cuantas = pluralStringResource(R.plurals.cartera_nuevo_compras, salidas, salidas).takeIf { salidas > 0 }
    return listOfNotNull(cada, fechas, cuantas).joinToString(" · ")
}

/**
 * Compras sin ETF: salidas de inversión sin plan y sin ETF en su concepto. Cuentan a coste hasta que se dice de qué ETF
 * son, con un toque: el más probable, si lo hay, o uno de los ETF de la persona.
 */
@Composable
internal fun ComprasSinAsignar(
    compras: List<Compra>,
    nombre: (Persona) -> String,
    opciones: (Compra) -> OpcionesEtf,
    alAsignar: (Compra, String) -> Unit,
    alElegirOtro: (Compra) -> Unit,
) {
    if (compras.isEmpty()) return
    Tarjeta(separacion = Espacio.m) {
        CabeceraPendiente(R.drawable.ic_cat_inversion, stringResource(R.string.cartera_pendientes_compras), stringResource(R.string.cartera_pendientes_compras_ayuda))
        compras.forEach { c ->
            Separador()
            // El día de la compra en su baldosa, como en la lista de compras; lo que se elige va con el texto.
            Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                DiaDeCompra(c.fecha)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text(
                            nombre(c.persona),
                            Modifier.weight(1f).padding(end = Espacio.s),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(c.importe.formatear(), style = MaterialTheme.typography.titleSmall)
                    }
                    ElegirEtfConUnToque(
                        opciones(c),
                        nombre(c.persona),
                        pregunta = stringResource(R.string.cartera_que_etf_compra),
                        alElegir = { alAsignar(c, it) },
                        alElegirOtro = { alElegirOtro(c) },
                    )
                }
            }
        }
    }
}

/**
 * Elegir un ETF con un toque. Con una propuesta, la propuesta y por qué en una baldosa con su marca, y debajo «Es este»
 * (el botón principal), «Otro ETF» y, si se puede, «Descartar»; sin ella, la pregunta y una fila por cada ETF (los de la
 * persona delante; si hay muchos, «Otro ETF» abre la lista entera). Si el concepto dice un ETF que aún no está en Cartera,
 * solo se dice: hasta darlo de alta no hay nada que elegir.
 */
@Composable
private fun ElegirEtfConUnToque(
    opciones: OpcionesEtf,
    persona: String,
    pregunta: String,
    alElegir: (String) -> Unit,
    alElegirOtro: () -> Unit,
    alDescartar: (() -> Unit)? = null,
) {
    val descartar: @Composable () -> Unit = {
        if (alDescartar != null) {
            BotonTexto(
                onClick = alDescartar,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            ) { Text(stringResource(R.string.cartera_descartar)) }
        }
    }
    val propuesta = opciones.propuesta
    when {
        opciones.esperaA != null -> {
            Text(
                stringResource(R.string.cartera_detectado_espera, opciones.esperaA),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            descartar()
        }
        propuesta != null -> {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(colorBaldosa())
                    .padding(Espacio.m),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                MarcaEtf(propuesta.first.ticker, MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.cartera_lo_mas_probable),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(propuesta.first.nombre, style = MaterialTheme.typography.titleSmall)
                    Text(
                        porQuePropuesta(propuesta.second, persona),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Espacio.xs),
                verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Boton(onClick = { alElegir(propuesta.first.isin) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.cartera_es_este))
                }
                BotonTexto(onClick = alElegirOtro, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cartera_otro_etf)) }
                descartar()
            }
        }
        else -> {
            Text(pregunta, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Una fila por ETF, con el nombre entero y su ticker e ISIN: lo que distingue dos fondos parecidos (la clase,
            // la divisa) va al final del nombre y en un chip se cortaba.
            val aMano = opciones.fondos.take(MAXIMO_A_MANO)
            Column {
                aMano.forEachIndexed { i, f ->
                    if (i > 0) Separador(Modifier.padding(start = 40.dp + Espacio.m))
                    OpcionEtf(f) { alElegir(f.isin) }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Espacio.xs),
                verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (opciones.fondos.size > aMano.size) {
                    BotonTexto(onClick = alElegirOtro, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cartera_otro_etf)) }
                }
                descartar()
            }
        }
    }
}

/**
 * Un ETF que se elige con un toque: su marca, el nombre entero y, debajo, su ticker y su ISIN. Es un botón (elegirlo lo
 * da por bueno al momento) y se anuncia con su nombre y lo que hace.
 */
@Composable
private fun OpcionEtf(fondo: Fondo, alElegir: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = stringResource(R.string.cartera_elegir_este_etf), role = Role.Button, onClick = alElegir)
            .heightIn(min = 56.dp)
            .padding(vertical = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        MarcaEtf(fondo.ticker, MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(fondo.nombre, style = MaterialTheme.typography.titleSmall)
            Text(
                listOf(fondo.ticker, fondo.isin).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun porQuePropuesta(por: PropuestaEtf.Por, persona: String): String = when (por) {
    PropuestaEtf.Por.UNICO_ETF -> stringResource(R.string.cartera_propuesta_unico, persona)
    PropuestaEtf.Por.SIN_PLAN -> stringResource(R.string.cartera_propuesta_sin_plan, persona)
    PropuestaEtf.Por.CUADRE -> stringResource(R.string.cartera_propuesta_cuadre)
}

/** Los ETF que se enseñan para elegir con un toque; con más, «Otro ETF» abre la lista entera. */
private const val MAXIMO_A_MANO = 4
