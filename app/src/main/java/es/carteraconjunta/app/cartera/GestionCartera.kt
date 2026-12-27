package es.carteraconjunta.app.cartera

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.ImportacionE
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Movimiento
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.suma

/*
 * La gestión de la cartera, debajo de todo y discreta: planes semanales, participaciones de partida, compras deducidas,
 * CSV de Trade Republic y precios. Cada sección va plegada en una línea que dice lo que hay y se abre al tocarla.
 */

/** Lo que se puede hacer en la pestaña Cartera y en la pantalla de un ETF. Los diálogos los pone [PantallaCartera]. */
internal class AccionesCartera(
    val abrirEtf: (String) -> Unit,
    val anadirFondo: () -> Unit,
    val editarFondo: (Fondo) -> Unit,
    val borrarFondo: (Fondo) -> Unit,
    val precioAMano: (Fondo) -> Unit,
    /** Con un ISIN, el plan nuevo sale con ese ETF ya elegido. */
    val anadirPlan: (String?) -> Unit,
    val editarPlan: (Plan) -> Unit,
    val anadirPartida: () -> Unit,
    val editarPartida: (Participaciones) -> Unit,
    val importarPartida: () -> Unit,
    val importarCsv: () -> Unit,
    /** Abre la lista de los ETF para elegir el de un plan detectado. */
    val elegirEtfDePlan: (Plan) -> Unit,
    val descartarPlan: (Plan) -> Unit,
    /** Abre la lista de los ETF para elegir el de una compra sin ETF. */
    val asignarCompra: (Compra) -> Unit,
    /** Abre la pantalla de cuadrar con Trade Republic; con una persona, con ella ya elegida. */
    val cuadrar: (Persona?) -> Unit = {},
    /** Da a un plan detectado el ETF elegido con un toque (su ISIN). */
    val darEtfAPlan: (Plan, String) -> Unit = { _, _ -> },
    /** Da a una compra sin ETF el elegido con un toque (su ISIN). */
    val darEtfACompra: (Compra, String) -> Unit = { _, _ -> },
    /** Abre el alta de un ETF que dicen los conceptos, con lo que se sabe ya escrito. */
    val darDeAlta: (EtfNuevo) -> Unit = {},
    /** Termina un plan que ha dejado de ejecutarse, con el fin que le corresponde ([es.carteraconjunta.core.inversiones.PlanesParados]). */
    val terminarPlan: (Plan, java.time.LocalDate) -> Unit = { _, _ -> },
    /** Con dos planes iguales, el que se paró es el otro: termina el que seguía y reabre el que se dio por parado. */
    val cambiarPlanParado: (parado: Plan, sigue: Plan) -> Unit = { _, _ -> },
    /** Abre la elección del ETF al que una persona lleva el Saveback y los redondeos. */
    val elegirSaveback: (Persona) -> Unit = {},
)

/** Las cinco secciones de gestión en una tarjeta. [importando] es que se está leyendo un CSV. */
@Composable
internal fun GestionCartera(
    estado: EstadoCartera,
    importaciones: List<ImportacionE>,
    lecturaPrecios: String?,
    importando: Boolean,
    nombre: (Persona) -> String,
    acciones: AccionesCartera,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        // Sobre el lienzo, en el margen como los títulos de la pestaña: ni a 4 dp de él ni metida como el texto de dentro.
        CabeceraSeccion(
            stringResource(R.string.cartera_gestion),
            modifier = Modifier.padding(top = Espacio.s),
            subtitulo = stringResource(R.string.cartera_gestion_ayuda),
        )
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            Planes(estado, nombre, acciones)
            SeparadorDeSeccion()
            Partida(estado, nombre, acciones)
            SeparadorDeSeccion()
            Compras(estado, nombre, acciones)
            SeparadorDeSeccion()
            Csv(importaciones, importando, nombre, acciones)
            SeparadorDeSeccion()
            Precios(estado, lecturaPrecios, acciones)
        }
    }
}

@Composable
private fun Planes(estado: EstadoCartera, nombre: (Persona) -> String, acciones: AccionesCartera) {
    val activos = estado.planes.filter { it.activoEn(estado.hoy) }
    val resumen = if (estado.planes.isEmpty()) {
        stringResource(R.string.cartera_planes_ninguno)
    } else {
        pluralStringResource(R.plurals.cartera_planes_resumen, activos.size, activos.size, activos.map { it.importe }.suma().formatear())
    }
    Seccion(stringResource(R.string.cartera_planes), resumen, R.drawable.ic_calendario) {
        if (estado.planes.isEmpty()) Ayuda(stringResource(R.string.cartera_sin_planes))
        estado.planes.forEachIndexed { i, p ->
            if (i > 0) Separador()
            FilaGestion(
                titulo = "${nombre(p.persona)} · ${p.isin?.let(estado::nombreFondo) ?: stringResource(R.string.cartera_sin_etf)}",
                detalle = cuandoPlan(p),
                alTocar = { acciones.editarPlan(p) },
            )
        }
        BotonAnadir(stringResource(R.string.cartera_plan_anadir), { acciones.anadirPlan(null) }, modifier = Modifier.conTextoAlineado())
        Saveback(estado, nombre, acciones)
    }
}

/**
 * El Saveback y los redondeos de cada persona, con los planes porque Trade Republic los invierte con ellos: a qué ETF van
 * o, si nadie lo ha elegido, que no entran hasta cuadrar. Se toca para elegirlo.
 */
@Composable
private fun Saveback(estado: EstadoCartera, nombre: (Persona) -> String, acciones: AccionesCartera) {
    Text(
        stringResource(R.string.cartera_saveback),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Espacio.s).semantics { heading() },
    )
    Persona.entries.forEachIndexed { i, p ->
        if (i > 0) Separador()
        val isin = estado.destinoSaveback[p]
        FilaGestion(
            titulo = nombre(p),
            detalle = if (isin == null) {
                stringResource(R.string.cartera_saveback_apagado)
            } else {
                stringResource(R.string.cartera_saveback_a, estado.nombreFondo(isin))
            },
            alTocar = { acciones.elegirSaveback(p) },
        )
    }
}

@Composable
private fun Partida(estado: EstadoCartera, nombre: (Persona) -> String, acciones: AccionesCartera) {
    val resumen = if (estado.partidas.isEmpty()) {
        stringResource(R.string.cartera_gestion_ninguna)
    } else {
        pluralStringResource(R.plurals.cartera_partida_resumen, estado.partidas.size, estado.partidas.size)
    }
    Seccion(stringResource(R.string.cartera_partida), resumen, R.drawable.ic_persona) {
        Ayuda(stringResource(R.string.cartera_partida_ayuda))
        estado.partidas.forEachIndexed { i, h ->
            if (i > 0) Separador()
            FilaGestion(
                titulo = "${nombre(h.persona)} · ${estado.nombreFondo(h.isin)}",
                detalle = stringResource(
                    R.string.cartera_partida_fila,
                    participacionesEnLista(h.participaciones), precioEnEuros(h.precioMedio), Fechas.corta(h.aFecha),
                ),
                alTocar = { acciones.editarPartida(h) },
            )
        }
        FlowRow(Modifier.conTextoAlineado(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            BotonAnadir(stringResource(R.string.cartera_partida_anadir), acciones.anadirPartida)
            BotonArchivo(stringResource(R.string.cartera_partida_importar), acciones.importarPartida)
        }
    }
}

@Composable
private fun Compras(estado: EstadoCartera, nombre: (Persona) -> String, acciones: AccionesCartera) {
    val resumen = if (estado.compras.isEmpty()) {
        stringResource(R.string.cartera_gestion_ninguna)
    } else {
        pluralStringResource(
            R.plurals.cartera_compras_resumen, estado.compras.size, estado.compras.size, Fechas.corta(estado.compras.first().fecha),
        )
    }
    Seccion(stringResource(R.string.cartera_compras), resumen, R.drawable.ic_cat_inversion) {
        Ayuda(stringResource(if (estado.compras.isEmpty()) R.string.cartera_sin_compras else R.string.cartera_compras_ayuda))
        ListaCompras(estado.compras, nombre, estado::nombreFondo, acciones.asignarCompra, motivo = estado::motivo)
    }
}

@Composable
private fun Csv(importaciones: List<ImportacionE>, importando: Boolean, nombre: (Persona) -> String, acciones: AccionesCartera) {
    val resumen = if (importaciones.isEmpty()) {
        stringResource(R.string.cartera_csv_ninguno)
    } else {
        pluralStringResource(R.plurals.cartera_csv_resumen, importaciones.size, importaciones.size)
    }
    Seccion(stringResource(R.string.cartera_csv), resumen, R.drawable.ic_archivo) {
        Ayuda(stringResource(R.string.cartera_csv_ayuda))
        importaciones.forEach { i ->
            val quien = runCatching { nombre(Persona.deId(i.person)) }.getOrDefault(i.person)
            Text(
                stringResource(R.string.cartera_csv_importacion, i.filename, quien, i.rows),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BotonArchivo(
            stringResource(if (importando) R.string.cartera_csv_importando else R.string.cartera_csv_importar),
            acciones.importarCsv,
            activo = !importando,
            modifier = Modifier.conTextoAlineado(),
        )
    }
}

@Composable
private fun Precios(estado: EstadoCartera, lecturaPrecios: String?, acciones: AccionesCartera) {
    val conPrecio = estado.precios.values.mapNotNull { it.ultimo }
    val antiguos = estado.precios.values.count { it.antiguo }
    val masReciente = conPrecio.maxOfOrNull { it.fecha }
    val resumen = when {
        estado.fondos.isEmpty() || masReciente == null && antiguos == 0 -> stringResource(R.string.cartera_precios_sin_etf)
        antiguos > 0 || masReciente == null -> pluralStringResource(R.plurals.cartera_precios_antiguos, antiguos, antiguos)
        else -> stringResource(R.string.cartera_precios_al_dia, Fechas.corta(masReciente))
    }
    Seccion(stringResource(R.string.cartera_precios), resumen, R.drawable.ic_grafico, aviso = antiguos > 0) {
        Ayuda(stringResource(R.string.cartera_precios_ayuda))
        estado.fondos.forEachIndexed { i, f ->
            if (i > 0) Separador()
            val precio = estado.precios[f.isin]
            val ultimo = precio?.ultimo
            FilaGestion(
                titulo = f.nombre,
                detalle = if (ultimo == null) {
                    stringResource(R.string.cartera_sin_precio)
                } else {
                    stringResource(R.string.cartera_precio_cierre, precioEnEuros(ultimo.precio), Fechas.corta(ultimo.fecha))
                },
                alTocar = { acciones.precioAMano(f) },
                aviso = stringResource(R.string.cartera_precio_antiguo).takeIf { precio?.antiguo == true },
                accion = stringResource(R.string.cartera_precio_a_mano),
            )
        }
        lecturaPrecios?.let { Ayuda(it) }
    }
}

/**
 * Una sección plegada: icono, título, lo que hay dentro en una línea y un chevron que apunta abajo (arriba si está
 * abierta). Al tocarla se abre debajo (y otra vez la pliega), y se recuerda abierta mientras se va a otra pestaña y se
 * vuelve. Con [aviso], el resumen va en el color de lo que pide atención.
 */
@Composable
private fun Seccion(
    titulo: String,
    resumen: String,
    @DrawableRes icono: Int,
    aviso: Boolean = false,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    var abierta by rememberSaveable { mutableStateOf(false) }
    val giro by animateFloatAsState(if (abierta) -90f else 90f, tween(Movimiento.MEDIO, easing = Movimiento.Estandar), label = "seccion")
    val estado = stringResource(if (abierta) R.string.cartera_seccion_abierta else R.string.cartera_seccion_plegada)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(if (abierta) R.string.cartera_plegar else R.string.cartera_ver),
                role = Role.Button,
            ) { abierta = !abierta }
            .semantics { stateDescription = estado }
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(icono, MaterialTheme.colorScheme.primary, tamano = 36.dp)
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
            Text(
                resumen,
                style = MaterialTheme.typography.bodySmall,
                color = if (aviso) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Solo el chevron: dice que se despliega sin quitarle sitio al resumen (que «Ver» partía en dos líneas).
        Icon(
            painterResource(R.drawable.ic_chevron_derecha),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp).rotate(giro),
        )
    }
    AnimatedVisibility(
        abierta,
        enter = expandVertically(tween(Movimiento.MEDIO, easing = Movimiento.Llegada)) + fadeIn(tween(Movimiento.MEDIO, delayMillis = 40)),
        exit = shrinkVertically(tween(Movimiento.MEDIO, easing = Movimiento.Estandar)) + fadeOut(tween(Movimiento.CORTO)),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = Espacio.relleno, end = Espacio.relleno, bottom = Espacio.l),
            verticalArrangement = Arrangement.spacedBy(Espacio.s),
            content = contenido,
        )
    }
}

/** Botón de importar un archivo: el icono del archivo y el texto. */
@Composable
private fun BotonArchivo(texto: String, alPulsar: () -> Unit, activo: Boolean = true, modifier: Modifier = Modifier) {
    BotonTexto(onClick = alPulsar, enabled = activo, modifier = modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(R.drawable.ic_archivo), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.xs))
    }
}

@Composable
private fun SeparadorDeSeccion() = Separador(Modifier.padding(start = Espacio.relleno + 36.dp + Espacio.m, end = Espacio.relleno))

@Composable
private fun Ayuda(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Una fila que se toca para editar lo que enseña (lo dice un lápiz). Con [accion], al tocarla se hace otra cosa, que va
 * escrita a la derecha. Su texto empieza en la misma vertical que el de la tarjeta: sin relleno a los lados.
 */
@Composable
internal fun FilaGestion(
    titulo: String,
    detalle: String,
    alTocar: () -> Unit,
    aviso: String? = null,
    accion: String? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = accion ?: stringResource(R.string.cartera_editar), role = Role.Button, onClick = alTocar)
            .heightIn(min = 48.dp)
            .padding(vertical = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            aviso?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Conjunta.colores.atencion) }
        }
        if (accion != null) {
            Text(accion, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        } else {
            Icon(
                painterResource(R.drawable.ic_editar),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
