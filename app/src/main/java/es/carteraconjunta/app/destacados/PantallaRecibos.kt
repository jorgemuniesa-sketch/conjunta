package es.carteraconjunta.app.destacados

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.accionDeCabecera
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AvisoBreve
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.esOscuro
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
    var elegido by rememberSaveable { mutableStateOf<String?>(null) }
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
                alVolver = { elegido = null },
                alQuitar = {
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
        LaunchedEffect(id) { elegido = null }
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
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(desplazamiento)
                .padding(horizontal = Espacio.margen)
                .padding(top = Espacio.s, bottom = if (quitado != null) 96.dp else Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                BotonVolver(stringResource(R.string.inicio), alVolver)
                TituloPantalla(stringResource(R.string.recibos_titulo), descripcion = stringResource(R.string.recibos_ayuda))
            }
            SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, { app.preferencias.elegirVista(it) })

            val listo = grupos
            when {
                // Mientras llega el primer cálculo no se dice que no hay recibos: aún no se sabe.
                listo == null || datos == null -> Esqueleto {
                    Hueso(Modifier.fillMaxWidth().height(168.dp), MaterialTheme.shapes.extraLarge)
                    Hueso(Modifier.fillMaxWidth().height(64.dp), MaterialTheme.shapes.large)
                    Tarjeta(separacion = Espacio.l) { repeat(4) { HuesoDeFila() } }
                }
                listo.vacio -> Tarjeta {
                    EstadoVacio(
                        stringResource(R.string.recibos_vacio_titulo),
                        stringResource(R.string.recibos_vacio_texto),
                    )
                }
                else -> {
                    if (listo.activos.isNotEmpty()) ResumenRecibos(listo)
                    EnlaceCalendario { calendario = CALENDARIO_DESDE_RECIBOS }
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
    // Como una fila de lista: el icono a 20 dp del borde, en la vertical del texto de las demás tarjetas.
    Tarjeta(alTocar = alAbrir, relleno = 0.dp) {
        Row(
            Modifier.padding(horizontal = Espacio.relleno, vertical = Espacio.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCirculo(R.drawable.ic_calendario, MaterialTheme.colorScheme.primary, tamano = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.calendario_ver), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.recibos_calendario_detalle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_chevron_derecha), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        }
    }
}

/** Lo que suman al mes los recibos que se cobran (grande y solo), lo que suman al año, cuántos son y qué hay de nuevo. */
@Composable
private fun ResumenRecibos(grupos: RecibosDeVista) {
    TarjetaDestacada {
        Text(stringResource(R.string.recibos_al_mes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoImporte(aproximado(grupos.alMes.formatear(), grupos.aproximado), estilo = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface)
        Box(Modifier.padding(top = Espacio.xs).fillMaxWidth().height(1.dp).background(Conjunta.colores.trazo))
        Row(Modifier.fillMaxWidth().padding(top = Espacio.xs), horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
            CifraBlanca(stringResource(R.string.recibos_al_ano), aproximado(grupos.alAno.formatear(), grupos.aproximado), Modifier.weight(1f))
            CifraBlanca(
                stringResource(R.string.recibos_cuantos_etiqueta),
                pluralStringResource(R.plurals.recibos_cuantos, grupos.activos.size, grupos.activos.size),
                Modifier.weight(1f),
            )
        }
        if (grupos.suben > 0 || grupos.nuevos > 0) {
            FlowRow(Modifier.padding(top = Espacio.xs), horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                if (grupos.suben > 0) ChipBlanco(pluralStringResource(R.plurals.recibos_suben, grupos.suben, grupos.suben), R.drawable.ic_flecha_subida)
                if (grupos.nuevos > 0) ChipBlanco(pluralStringResource(R.plurals.recibos_nuevos, grupos.nuevos, grupos.nuevos), R.drawable.ic_anadir)
            }
        }
    }
}

@Composable
private fun CifraBlanca(etiqueta: String, valor: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ChipBlanco(texto: String, icono: Int) {
    Surface(color = Conjunta.colores.trazo, contentColor = MaterialTheme.colorScheme.onSurface, shape = CircleShape) {
        Row(Modifier.padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(14.dp))
            Text(texto, Modifier.padding(start = Espacio.xs), style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Una sección: su nombre con lo que suma al mes, y sus recibos en una tarjeta, del que más cuesta al que menos. */
@Composable
private fun SeccionDeRecibos(seccion: SeccionRecibos, cuentas: Map<String, Cuenta>?, hoy: LocalDate, alAbrir: (Recibo) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        CabeceraSeccion(
            nombreDeTipo(seccion.tipo),
            Modifier.padding(top = Espacio.s),
            subtitulo = stringResource(R.string.recibos_al_mes_corto, aproximado(seccion.alMes.formatear(), seccion.aproximado)),
        )
        ListaEnTarjeta(seccion.recibos) { r -> FilaRecibo(r, cuentas?.get(r.cuentaId), hoy) { alAbrir(r) } }
    }
}

/** Los recibos en una tarjeta, separados por una raya que empieza donde el texto. */
@Composable
private fun ListaEnTarjeta(recibos: List<Recibo>, fila: @Composable (Recibo) -> Unit) {
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        recibos.forEachIndexed { i, r ->
            if (i > 0) Separador(Modifier.padding(start = Espacio.relleno + 40.dp + Espacio.m, end = Espacio.relleno))
            fila(r)
        }
    }
}

/**
 * Un recibo en la lista: el icono de su categoría, el nombre, cada cuánto y cuándo llega el siguiente (en ámbar si ya
 * tocaba), y a la derecha lo que se espera y la marca si sube, baja o es nuevo.
 */
@Composable
private fun FilaRecibo(recibo: Recibo, cuenta: Cuenta?, hoy: LocalDate, alTocar: () -> Unit) {
    val cuando = if (recibo.retrasado) {
        stringResource(R.string.recibos_tocaba, fechaCorta(recibo.siguiente, hoy))
    } else {
        stringResource(R.string.recibos_proximo, cadaCuanto(recibo.cadaMeses), fechaCorta(recibo.siguiente, hoy))
    }
    // El nombre de la cuenta no se parte: si no cabe, baja entero a la segunda línea.
    val linea = listOfNotNull(cuando, cuenta?.let { nombreDeCuenta(it).replace(' ', '\u00A0') }).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = alTocar)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(recibo.categoria)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nombreDeRecibo(recibo), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                linea,
                style = MaterialTheme.typography.bodySmall,
                color = if (recibo.retrasado) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant,
                // Cada cuánto, cuándo y de qué cuenta: mejor en dos líneas que con la cuenta cortada.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Text(aproximado(recibo.importe.formatear(), recibo.variable), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            MarcaRecibo(recibo)
        }
    }
}

/** «Sube» (coral), «Baja» (verde) o «Nuevo» (azul): con texto y flecha, no solo color. */
@Composable
private fun MarcaRecibo(recibo: Recibo) {
    val (texto, color, icono) = when {
        recibo.subeHacePoco -> Triple(stringResource(R.string.recibos_marca_sube), MaterialTheme.colorScheme.onSurface, R.drawable.ic_flecha_subida)
        recibo.bajaHacePoco -> Triple(stringResource(R.string.recibos_marca_baja), MaterialTheme.colorScheme.onSurface, R.drawable.ic_flecha_bajada)
        recibo.estado == EstadoRecibo.NUEVO -> Triple(stringResource(R.string.recibos_marca_nuevo), MaterialTheme.colorScheme.primary, R.drawable.ic_anadir)
        else -> return
    }
    Surface(color = color.copy(alpha = if (esOscuro()) 0.2f else 0.11f), contentColor = color, shape = CircleShape) {
        Row(
            Modifier.padding(start = 6.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(12.dp))
            Text(texto, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Los que no llegaron cuando tocaba: aparte, más apagados y sin contar en lo que suman. */
@Composable
private fun Cancelados(recibos: List<Recibo>, hoy: LocalDate, alAbrir: (Recibo) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        CabeceraSeccion(stringResource(R.string.recibos_cancelados), Modifier.padding(top = Espacio.s), subtitulo = stringResource(R.string.recibos_cancelados_ayuda))
        ListaEnTarjeta(recibos) { r ->
            FilaApagada(
                r,
                stringResource(R.string.recibos_cancelado_linea, fechaCorta(r.ultimo.fecha, hoy), fechaCorta(r.siguiente, hoy)),
                accion = null,
            ) { alAbrir(r) }
        }
    }
}

/** Lo que se ha dicho que no es un recibo: plegado al final, cada uno con su forma de volver a contarlo. */
@Composable
private fun NoSonRecibos(recibos: List<Recibo>, alAbrir: (Recibo) -> Unit, alVolverAContar: (Recibo) -> Unit) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        CabeceraSeccion(
            stringResource(R.string.recibos_ocultos) + " (" + recibos.size + ")",
            Modifier.padding(top = Espacio.s),
            subtitulo = stringResource(R.string.recibos_ocultos_ayuda),
            accion = {
                BotonTexto(onClick = { abierto = !abierto }, modifier = Modifier.accionDeCabecera()) {
                    Text(stringResource(if (abierto) R.string.recibos_ver_menos else R.string.recibos_ver))
                }
            },
        )
        if (abierto) {
            ListaEnTarjeta(recibos) { r ->
                FilaApagada(
                    r,
                    stringResource(R.string.recibos_proximo, cadaCuanto(r.cadaMeses), r.importe.formatear()),
                    accion = { BotonTexto(onClick = { alVolverAContar(r) }) { Text(stringResource(R.string.recibos_volver_a_contar)) } },
                ) { alAbrir(r) }
            }
        }
    }
}

@Composable
private fun FilaApagada(recibo: Recibo, linea: String, accion: (@Composable () -> Unit)?, alTocar: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = alTocar)
            .padding(start = Espacio.relleno, end = if (accion == null) Espacio.relleno else Espacio.s, top = Espacio.m, bottom = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(recibo.categoria)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                nombreDeRecibo(recibo),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(linea, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (accion != null) accion() else Text(recibo.importe.formatear(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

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
