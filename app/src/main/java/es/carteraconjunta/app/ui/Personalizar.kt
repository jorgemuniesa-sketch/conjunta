package es.carteraconjunta.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.GrupoMenu
import es.carteraconjunta.app.ui.componentes.HojaInferior
import es.carteraconjunta.app.ui.componentes.Interruptor
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.pantallas.Disposicion
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import es.carteraconjunta.core.pantallas.PestanaEntrada
import es.carteraconjunta.core.pantallas.SeccionAnalisis
import es.carteraconjunta.core.pantallas.SeccionCartera
import es.carteraconjunta.core.pantallas.SeccionCuenta
import es.carteraconjunta.core.pantallas.SeccionEtf
import es.carteraconjunta.core.pantallas.SeccionMovimientos
import es.carteraconjunta.core.pantallas.SeccionPantalla

/*
 * Cada pantalla a tu gusto: qué secciones salen y en qué orden (`Disposicion`, en core). Lo elige cada persona en su
 * móvil, se guarda en sus preferencias (una clave por pantalla) y no viaja al otro. Aquí está lo común: leerla y
 * guardarla, el editor que usan todas, el acceso discreto del final de cada pantalla y la lista de Ajustes > Apariencia.
 */

/**
 * La disposición de [pantalla] en este móvil, viva: un cambio hecho en su editor o en Ajustes se ve al momento en
 * cualquier sitio que la pinte.
 */
@Composable
fun <S : SeccionPantalla> recordarDisposicion(app: AppConjunta, pantalla: PantallaPersonalizable<S>): Disposicion<S> {
    val flujo = remember(app, pantalla) { app.preferencias.disposicion(pantalla.id) }
    val texto by flujo.collectAsStateWithLifecycle()
    return remember(pantalla, texto) { pantalla.deTexto(texto) }
}

/** Guarda la disposición de [pantalla] en este móvil. */
fun <S : SeccionPantalla> guardarDisposicion(app: AppConjunta, pantalla: PantallaPersonalizable<S>, disposicion: Disposicion<S>) {
    app.preferencias.guardarDisposicion(pantalla.id, disposicion.aTexto())
}

/**
 * El acceso discreto del final de una pantalla («Personalizar Cartera») y su editor. [texto] cambia lo que dice el
 * acceso; sin él, el título del editor de esa pantalla.
 */
@Composable
fun <S : SeccionPantalla> PersonalizarAlFinal(
    app: AppConjunta,
    pantalla: PantallaPersonalizable<S>,
    modifier: Modifier = Modifier,
    texto: String? = null,
) {
    var abierto by rememberSaveable(pantalla.id) { mutableStateOf(false) }
    BotonPersonalizar(texto ?: tituloEditor(pantalla), { abierto = true }, modifier)
    if (abierto) EditorDePantalla(app, pantalla, alCerrar = { abierto = false })
}

/** El botón de texto con el lápiz que abre un editor. Pequeño y al final: es algo que se hace de tarde en tarde. */
@Composable
fun BotonPersonalizar(texto: String, alPulsar: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = alPulsar, modifier = modifier) {
        Icon(painterResource(R.drawable.ic_editar), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.s))
    }
}

/** El editor de [pantalla], que lee y guarda él solo su disposición en este móvil. */
@Composable
fun <S : SeccionPantalla> EditorDePantalla(app: AppConjunta, pantalla: PantallaPersonalizable<S>, alCerrar: () -> Unit) {
    DialogoPersonalizar(
        titulo = tituloEditor(pantalla),
        ayuda = ayudaEditor(pantalla),
        disposicion = recordarDisposicion(app, pantalla),
        alCambiar = { guardarDisposicion(app, pantalla, it) },
        alCerrar = alCerrar,
    )
}

/**
 * Elegir qué secciones salen en una pantalla y en qué orden, en una hoja inferior: un interruptor para mostrar u ocultar
 * cada una (las que no se pueden ocultar llevan un candado y lo dicen) y dos flechas para subirla o bajarla. Cada cambio
 * se aplica y se guarda al momento. La lista se desplaza dentro de la hoja si no cabe; los botones de abajo se quedan
 * siempre a la vista. «Volver a lo de fábrica» deja la pantalla como viene la app.
 */
@Composable
fun <S : SeccionPantalla> DialogoPersonalizar(
    titulo: String,
    ayuda: String,
    disposicion: Disposicion<S>,
    alCambiar: (Disposicion<S>) -> Unit,
    alCerrar: () -> Unit,
) {
    HojaInferior(alCerrar = alCerrar, titulo = titulo) {
        val lista = rememberScrollState()
        Text(ayuda, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Cuántas hay ocultas, en una línea discreta: Inicio viene corto de fábrica y lo oculto no se echa de menos si no
        // se sabe que está.
        val ocultas = disposicion.ocultas.size
        if (ocultas > 0) {
            Text(
                pluralStringResource(R.plurals.personalizar_ocultas, ocultas, ocultas),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.weight(1f, fill = false)) {
            // Una línea arriba y otra abajo mientras quede lista por ver en ese lado: sin ellas, en un móvil bajo la
            // lista parece acabarse donde se corta.
            LineaDeCorte(visible = lista.canScrollBackward)
            Column(Modifier.weight(1f, fill = false).verticalScroll(lista)) {
                disposicion.orden.forEach { seccion -> FilaSeccion(seccion, disposicion, alCambiar) }
            }
            LineaDeCorte(visible = lista.canScrollForward)
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Espacio.s, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { alCambiar(disposicion.deFabrica()) },
                enabled = !disposicion.esDeFabrica,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.personalizar_volver_fabrica)) }
            Button(onClick = alCerrar, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.inicio_personalizar_hecho))
            }
        }
    }
}

@Composable
private fun <S : SeccionPantalla> FilaSeccion(seccion: S, disposicion: Disposicion<S>, alCambiar: (Disposicion<S>) -> Unit) {
    val nombre = nombreSeccion(seccion)
    val visible = disposicion.estaVisible(seccion)
    Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (seccion.ocultable) {
            Interruptor(
                encendido = visible,
                alCambiar = { alCambiar(disposicion.mostrar(seccion, it)) },
                modifier = Modifier.semantics { contentDescription = nombre },
            )
        } else {
            // Lo que no se puede ocultar lleva un candado en el sitio del interruptor: uno apagado parecería oculto.
            Box(Modifier.width(ANCHO_INTERRUPTOR), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_candado),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = Espacio.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                nombre,
                style = MaterialTheme.typography.titleSmall,
                color = if (visible) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!seccion.ocultable) {
                Text(
                    stringResource(R.string.personalizar_siempre),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        BotonMover(R.drawable.ic_flecha_subida, stringResource(R.string.inicio_subir, nombre), disposicion.puedeSubir(seccion)) {
            alCambiar(disposicion.subir(seccion))
        }
        BotonMover(R.drawable.ic_flecha_bajada, stringResource(R.string.inicio_bajar, nombre), disposicion.puedeBajar(seccion)) {
            alCambiar(disposicion.bajar(seccion))
        }
    }
}

/** Subir o bajar una sección: una flecha en una baldosa redonda de 40 dp (48 con su margen para el dedo). */
@Composable
private fun BotonMover(@DrawableRes icono: Int, descripcion: String, activo: Boolean, alPulsar: () -> Unit) {
    IconButton(
        onClick = alPulsar,
        enabled = activo,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = colorBaldosa(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.padding(start = Espacio.xs),
    ) {
        Icon(painterResource(icono), contentDescription = descripcion, modifier = Modifier.size(18.dp))
    }
}

/** Lo que mide un interruptor de Material 3: el candado ocupa lo mismo, para que los nombres vayan alineados. */
private val ANCHO_INTERRUPTOR = 52.dp

/** La línea que marca que una lista sigue por ese lado. Ocupa su sitio aunque no se vea, para que nada salte. */
@Composable
private fun LineaDeCorte(visible: Boolean) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(if (visible) Conjunta.colores.trazo else Color.Transparent))
}

/**
 * Ajustes > Apariencia > Qué se ve en cada pantalla: con qué pestaña se abre la app y, debajo, cada pantalla con cómo
 * está ahora; tocar una abre su editor.
 */
@Composable
internal fun PantallaQueSeVe(app: AppConjunta, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val preferencias = app.preferencias
    val otra = preferencias.yo?.let { yo -> Persona.entries.firstOrNull { it != yo } }?.let(preferencias::nombre)
    val entradaGuardada by preferencias.pestanaEntrada.collectAsStateWithLifecycle()
    val entrada = PestanaEntrada.deId(entradaGuardada)
    var editando by rememberSaveable { mutableStateOf<String?>(null) }
    PantallaInterior(
        volverA,
        alVolver,
        modifier,
        titulo = stringResource(R.string.personalizar_ajustes_titulo),
        descripcion = if (otra.isNullOrBlank()) {
            stringResource(R.string.personalizar_ajustes_descripcion_sin_nombre)
        } else {
            stringResource(R.string.personalizar_ajustes_descripcion, otra)
        },
    ) {
        Tarjeta {
            CabeceraSeccion(
                stringResource(R.string.personalizar_al_abrir),
                icono = R.drawable.ic_inicio,
                subtitulo = stringResource(R.string.personalizar_al_abrir_ayuda),
            )
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                PestanaEntrada.entries.forEach { p ->
                    ChipOpcion(stringResource(nombrePestana(p)), entrada == p, { preferencias.elegirPestanaEntrada(p.id) })
                }
            }
        }
        val (pestanas, interiores) = PantallaPersonalizable.TODAS.partition { it in PESTANAS }
        GrupoMenu(stringResource(R.string.personalizar_pantallas), pestanas.map { entradaDe(app, it) { editando = it.id } })
        GrupoMenu(stringResource(R.string.personalizar_pantallas_interiores), interiores.map { entradaDe(app, it) { editando = it.id } })
    }
    editando?.let { PantallaPersonalizable.deId(it) }?.let { pantalla ->
        EditorDePantalla(app, pantalla, alCerrar = { editando = null })
    }
}

/** Las pantallas que son una pestaña; las demás se abren dentro de ellas. */
private val PESTANAS = setOf(PantallaPersonalizable.INICIO, PantallaPersonalizable.MOVIMIENTOS, PantallaPersonalizable.CARTERA)

@Composable
private fun entradaDe(app: AppConjunta, pantalla: PantallaPersonalizable<*>, alAbrir: () -> Unit): EntradaMenu =
    EntradaMenu(nombrePantalla(pantalla), estadoDe(recordarDisposicion(app, pantalla)), iconoPantalla(pantalla), alAbrir = alAbrir)

/** Cómo está una pantalla, en pocas palabras: como viene, en otro orden o cuántas secciones tiene ocultas. */
@Composable
private fun estadoDe(disposicion: Disposicion<*>): String {
    val ocultas = disposicion.ocultas.size
    return when {
        disposicion.esDeFabrica -> stringResource(R.string.personalizar_estado_fabrica)
        ocultas == 0 -> stringResource(R.string.personalizar_estado_orden)
        else -> pluralStringResource(R.plurals.personalizar_estado_ocultas, ocultas, ocultas, disposicion.orden.size)
    }
}

/** Lo que dice la entrada de Ajustes > Apariencia: si todo está como viene la app o en cuántas pantallas no. */
@Composable
internal fun estadoQueSeVe(app: AppConjunta): String {
    val cambiadas = PantallaPersonalizable.TODAS.count { !recordarDisposicion(app, it).esDeFabrica }
    return if (cambiadas == 0) {
        stringResource(R.string.personalizar_ajustes_entrada_todo)
    } else {
        stringResource(
            R.string.personalizar_ajustes_entrada_cambiado,
            pluralStringResource(R.plurals.personalizar_pantallas_cambiadas, cambiadas, cambiadas),
        )
    }
}

@StringRes
internal fun nombrePestana(pestana: PestanaEntrada): Int = when (pestana) {
    PestanaEntrada.INICIO -> R.string.inicio
    PestanaEntrada.MOVIMIENTOS -> R.string.movimientos
    PestanaEntrada.CARTERA -> R.string.cartera
}

@Composable
fun nombrePantalla(pantalla: PantallaPersonalizable<*>): String = stringResource(
    when (pantalla) {
        PantallaPersonalizable.INICIO -> R.string.personalizar_pantalla_inicio
        PantallaPersonalizable.MOVIMIENTOS -> R.string.personalizar_pantalla_movimientos
        PantallaPersonalizable.ANALISIS -> R.string.personalizar_pantalla_analisis
        PantallaPersonalizable.CARTERA -> R.string.personalizar_pantalla_cartera
        PantallaPersonalizable.ETF -> R.string.personalizar_pantalla_etf
        else -> R.string.personalizar_pantalla_cuenta
    },
)

@DrawableRes
private fun iconoPantalla(pantalla: PantallaPersonalizable<*>): Int = when (pantalla) {
    PantallaPersonalizable.INICIO -> R.drawable.ic_inicio
    PantallaPersonalizable.MOVIMIENTOS -> R.drawable.ic_movimientos
    PantallaPersonalizable.ANALISIS -> R.drawable.ic_calendario
    PantallaPersonalizable.CARTERA -> R.drawable.ic_cartera
    PantallaPersonalizable.ETF -> R.drawable.ic_cat_inversion
    else -> R.drawable.ic_cuentas
}

/** El título del editor de una pantalla, que es también lo que dice su acceso: «Personalizar Cartera». */
@Composable
fun tituloEditor(pantalla: PantallaPersonalizable<*>): String = stringResource(
    when (pantalla) {
        PantallaPersonalizable.INICIO -> R.string.inicio_personalizar
        PantallaPersonalizable.MOVIMIENTOS -> R.string.personalizar_movimientos
        PantallaPersonalizable.ANALISIS -> R.string.personalizar_analisis
        PantallaPersonalizable.CARTERA -> R.string.personalizar_cartera
        PantallaPersonalizable.ETF -> R.string.personalizar_etf
        else -> R.string.personalizar_cuenta
    },
)

@Composable
private fun ayudaEditor(pantalla: PantallaPersonalizable<*>): String = stringResource(
    when (pantalla) {
        PantallaPersonalizable.INICIO -> R.string.inicio_personalizar_ayuda
        PantallaPersonalizable.MOVIMIENTOS -> R.string.personalizar_ayuda_movimientos
        PantallaPersonalizable.ANALISIS -> R.string.personalizar_ayuda_analisis
        PantallaPersonalizable.CARTERA -> R.string.personalizar_ayuda_cartera
        PantallaPersonalizable.ETF -> R.string.personalizar_ayuda_etf
        else -> R.string.personalizar_ayuda_cuenta
    },
)

/** El nombre de una sección para la persona, en el editor. */
@Composable
fun nombreSeccion(seccion: SeccionPantalla): String = stringResource(
    when (seccion) {
        is TarjetaInicio -> nombreTarjetaInicio(seccion)
        is SeccionMovimientos -> when (seccion) {
            SeccionMovimientos.ACCESOS -> R.string.personalizar_mov_accesos
            SeccionMovimientos.RESUMEN -> R.string.personalizar_mov_resumen
            SeccionMovimientos.POR_REVISAR -> R.string.personalizar_mov_por_revisar
            SeccionMovimientos.LISTA -> R.string.personalizar_mov_lista
        }
        is SeccionAnalisis -> when (seccion) {
            SeccionAnalisis.ANO -> R.string.personalizar_ana_ano
            SeccionAnalisis.PRESUPUESTOS -> R.string.personalizar_ana_presupuestos
            SeccionAnalisis.GASTOS_POR_CATEGORIA -> R.string.personalizar_ana_gastos_categoria
            SeccionAnalisis.INGRESOS_Y_GASTOS -> R.string.personalizar_ana_ingresos_gastos
            SeccionAnalisis.RESUMEN -> R.string.personalizar_ana_resumen
            SeccionAnalisis.RITMO -> R.string.personalizar_ana_ritmo
            SeccionAnalisis.CATEGORIAS -> R.string.personalizar_ana_categorias
            SeccionAnalisis.COMERCIOS -> R.string.personalizar_ana_comercios
            SeccionAnalisis.EVOLUCION -> R.string.personalizar_ana_evolucion
            SeccionAnalisis.SUSCRIPCIONES -> R.string.personalizar_ana_suscripciones
        }
        is SeccionCartera -> when (seccion) {
            SeccionCartera.PENDIENTE -> R.string.personalizar_car_pendiente
            SeccionCartera.RESUMEN -> R.string.personalizar_car_resumen
            SeccionCartera.CUADRE -> R.string.personalizar_car_cuadre
            SeccionCartera.ETF -> R.string.personalizar_car_etf
            SeccionCartera.MERCADO -> R.string.personalizar_car_mercado
            SeccionCartera.GRAFICO -> R.string.personalizar_car_grafico
            SeccionCartera.COSTE -> R.string.personalizar_car_coste
            SeccionCartera.PROYECCION -> R.string.personalizar_car_proyeccion
            SeccionCartera.GESTION -> R.string.personalizar_car_gestion
        }
        is SeccionEtf -> when (seccion) {
            SeccionEtf.POSICION -> R.string.personalizar_etf_posicion
            SeccionEtf.PRECIO -> R.string.personalizar_etf_precio
            SeccionEtf.COMPRAS -> R.string.personalizar_etf_compras
            SeccionEtf.PLANES -> R.string.personalizar_etf_planes
            SeccionEtf.COSTE -> R.string.personalizar_etf_coste
        }
        is SeccionCuenta -> when (seccion) {
            SeccionCuenta.SALDO -> R.string.personalizar_cta_saldo
            SeccionCuenta.MES -> R.string.personalizar_cta_mes
            SeccionCuenta.MOVIMIENTOS -> R.string.personalizar_cta_movimientos
            SeccionCuenta.CONEXION -> R.string.personalizar_cta_conexion
            SeccionCuenta.AJUSTES -> R.string.personalizar_cta_ajustes
        }
        else -> error("Sección sin nombre: ${seccion.id}")
    },
)

@StringRes
private fun nombreTarjetaInicio(tarjeta: TarjetaInicio): Int = when (tarjeta) {
    TarjetaInicio.PATRIMONIO -> R.string.inicio_tarjeta_patrimonio
    TarjetaInicio.MERCADO -> R.string.inicio_tarjeta_mercado
    TarjetaInicio.ESTE_MES -> R.string.inicio_tarjeta_este_mes
    TarjetaInicio.CUENTAS -> R.string.inicio_tarjeta_cuentas
    TarjetaInicio.DESTACADOS -> R.string.inicio_tarjeta_destacados
    TarjetaInicio.PROXIMOS -> R.string.inicio_tarjeta_proximos
    TarjetaInicio.CONJUNTA -> R.string.inicio_tarjeta_conjunta
    TarjetaInicio.OBJETIVOS -> R.string.inicio_tarjeta_objetivos
    TarjetaInicio.COLCHON -> R.string.inicio_tarjeta_colchon
    TarjetaInicio.EVOLUCION -> R.string.inicio_tarjeta_evolucion
    TarjetaInicio.REPARTO -> R.string.inicio_tarjeta_reparto
    TarjetaInicio.GANANCIA -> R.string.inicio_tarjeta_ganancia
    TarjetaInicio.DETALLE -> R.string.inicio_tarjeta_detalle
}
