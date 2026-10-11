package es.carteraconjunta.app.cartera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.FormularioPlan
import es.carteraconjunta.core.inversiones.PropuestaEtf
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Plan

/*
 * Lo pendiente de la pestaña Cartera, arriba del todo y en todas las vistas: los ETF que dicen los conceptos y aún no
 * están dados de alta, los planes detectados a los que la app no ha podido dar su ETF sola y las compras sin ETF. Todo
 * se resuelve con un toque: el ETF más probable ya va propuesto y, si no lo hay, los ETF de la persona salen a mano.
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

/** Cabecera de una tarjeta de lo pendiente: el icono de aviso, el título y qué hay que hacer. */
@Composable
private fun CabeceraPendiente(titulo: String, ayuda: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        IconoCirculo(R.drawable.ic_info, Conjunta.colores.estimado, tamano = 36.dp)
        Column(Modifier.weight(1f)) {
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
    Tarjeta(separacion = Espacio.s) {
        CabeceraPendiente(stringResource(R.string.cartera_nuevos), stringResource(R.string.cartera_nuevos_ayuda))
        nuevos.forEach { n ->
            Separador()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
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
                        Text(
                            pluralStringResource(R.plurals.cartera_nuevo_planes, n.planes, n.planes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                FilledTonalButton(onClick = { alDarDeAlta(n) }) { Text(stringResource(R.string.cartera_dar_de_alta)) }
            }
        }
    }
}

/**
 * Planes detectados a los que la app no ha podido dar su ETF sola. Se elige con un toque: el más probable, si lo hay, o
 * uno de los ETF de la persona. Elegido una vez, vale para todas sus compras. Descartarlo no lo vuelve a proponer.
 */
@Composable
internal fun PlanesDetectados(
    planes: List<Plan>,
    nombre: (Persona) -> String,
    opciones: (Plan) -> OpcionesEtf,
    alElegirEtf: (Plan, String) -> Unit,
    alElegirOtro: (Plan) -> Unit,
    alDescartar: (Plan) -> Unit,
) {
    if (planes.isEmpty()) return
    Tarjeta(separacion = Espacio.s) {
        CabeceraPendiente(stringResource(R.string.cartera_detectados), stringResource(R.string.cartera_detectados_ayuda))
        planes.forEach { p ->
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text("${nombre(p.persona)} · ${p.importe.formatear()}", style = MaterialTheme.typography.titleSmall)
                // Una propuesta lleva «hasta» cuando ya hay un plan de ese importe que empieza después: acaba la víspera.
                val fin = p.fin
                val fechas = if (fin == null) {
                    Fechas.corta(p.inicio)
                } else {
                    stringResource(R.string.cartera_detectado_hasta, Fechas.corta(p.inicio), Fechas.corta(fin))
                }
                Text(
                    "${FormularioPlan.nombreDia(p.diaSemana)} · $fechas",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
    Tarjeta(separacion = Espacio.s) {
        CabeceraPendiente(stringResource(R.string.cartera_pendientes_compras), stringResource(R.string.cartera_pendientes_compras_ayuda))
        compras.forEach { c ->
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${nombre(c.persona)} · ${Fechas.corta(c.fecha)}",
                        Modifier.weight(1f),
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

/**
 * Elegir un ETF con un toque. Con una propuesta, la propuesta y por qué, con «Es este» y «Otro ETF»; sin ella, la
 * pregunta y un chip por cada ETF (los de la persona delante; si hay muchos, «Otro…» abre la lista entera). Si el concepto
 * dice un ETF que aún no está en Cartera, solo se dice: hasta darlo de alta no hay nada que elegir.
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
        if (alDescartar != null) TextButton(onClick = alDescartar) { Text(stringResource(R.string.cartera_descartar)) }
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
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = Espacio.m, vertical = Espacio.s), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.cartera_lo_mas_probable),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(propuesta.first.nombre, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(
                        porQuePropuesta(propuesta.second, persona),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), itemVerticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = { alElegir(propuesta.first.isin) }) { Text(stringResource(R.string.cartera_es_este)) }
                TextButton(onClick = alElegirOtro) { Text(stringResource(R.string.cartera_otro_etf)) }
                descartar()
            }
        }
        else -> {
            Text(pregunta, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = Espacio.xs))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                val aMano = opciones.fondos.take(MAXIMO_CHIPS)
                aMano.forEach { f -> ChipOpcion(nombreCorto(f), elegida = false, alElegir = { alElegir(f.isin) }) }
                if (opciones.fondos.size > aMano.size) ChipOpcion(stringResource(R.string.cartera_otro_etf_chip), elegida = false, alElegir = alElegirOtro)
            }
            descartar()
        }
    }
}

@Composable
private fun porQuePropuesta(por: PropuestaEtf.Por, persona: String): String = when (por) {
    PropuestaEtf.Por.UNICO_ETF -> stringResource(R.string.cartera_propuesta_unico, persona)
    PropuestaEtf.Por.SIN_PLAN -> stringResource(R.string.cartera_propuesta_sin_plan, persona)
    PropuestaEtf.Por.CUADRE -> stringResource(R.string.cartera_propuesta_cuadre)
}

/** El nombre de un ETF para un chip: si es muy largo, cortado. */
private fun nombreCorto(fondo: Fondo): String =
    if (fondo.nombre.length <= LARGO_CHIP) fondo.nombre else fondo.nombre.take(LARGO_CHIP - 1).trimEnd() + "…"

private const val MAXIMO_CHIPS = 4
private const val LARGO_CHIP = 26
