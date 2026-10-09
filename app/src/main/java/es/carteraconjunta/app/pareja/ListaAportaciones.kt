package es.carteraconjunta.app.pareja

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.pareja.Aportacion
import es.carteraconjunta.core.pareja.AsignacionManual
import es.carteraconjunta.core.pareja.CifrasPeriodo
import es.carteraconjunta.core.pareja.ClaveMovimiento
import es.carteraconjunta.core.pareja.EntradaAparte
import es.carteraconjunta.core.pareja.MotivoAparte
import es.carteraconjunta.core.pareja.Pista

/*
 * La lista de aportaciones del periodo: las sin identificar arriba, con sus dos botones; debajo las de cada uno y, al
 * final y plegadas, las demás entradas (intereses, devoluciones…). Tocar cualquiera abre el diálogo para decir de quién
 * es: así se sabe de dónde viene el dinero de la casa.
 */

/** La entrada sobre la que se ha abierto el diálogo: lo que vale ahora y si se puso a mano. */
internal data class EntradaElegida(val movimiento: Movimiento, val actual: AsignacionManual?, val aMano: Boolean) {
    val clave: ClaveMovimiento get() = ClaveMovimiento.de(movimiento)

    companion object {
        fun de(a: Aportacion) = EntradaElegida(a.movimiento, a.persona?.let(AsignacionManual::de), a.pista == Pista.MANUAL)
        fun de(e: EntradaAparte) = EntradaElegida(e.movimiento, AsignacionManual.NO_ES, e.motivo == MotivoAparte.MANUAL)
    }
}

/** Cuántas aportaciones identificadas se enseñan antes de «Ver las N». */
private const val VISIBLES = 6

@Composable
internal fun ListaAportaciones(
    cifras: CifrasPeriodo,
    nombre: (Persona) -> String,
    alElegir: (EntradaElegida) -> Unit,
    alAsignar: (ClaveMovimiento, AsignacionManual) -> Unit,
) {
    val pendientes = cifras.pendientes
    val identificadas = cifras.identificadas
    var todas by rememberSaveable(cifras.periodo) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        CabeceraSeccion(
            stringResource(R.string.pareja_aportaciones),
            subtitulo = pluralStringResource(R.plurals.pareja_cuantas, cifras.aportaciones.size, cifras.aportaciones.size),
        )
        if (cifras.aportaciones.isEmpty()) {
            Tarjeta {
                Text(
                    stringResource(R.string.pareja_periodo_sin_aportaciones),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (pendientes.isNotEmpty()) {
            Tarjeta(separacion = Espacio.s) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                    Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = colorSinIdentificar(), modifier = Modifier.size(20.dp))
                    Column {
                        Text(stringResource(R.string.pareja_sin_identificar), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.pareja_pendientes_ayuda),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                pendientes.forEach { a ->
                    Separador()
                    FilaEntrada(
                        inicial = null,
                        color = colorSinIdentificar(),
                        movimiento = a.movimiento,
                        detalle = stringResource(if (a.pista == Pista.LAS_DOS) R.string.pareja_pista_las_dos else R.string.pareja_pista_ninguna),
                        alTocar = { alElegir(EntradaElegida.de(a)) },
                    )
                    Row(Modifier.fillMaxWidth().padding(bottom = Espacio.xs), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        Persona.entries.forEach { persona ->
                            FilledTonalButton(onClick = { alAsignar(a.clave, AsignacionManual.de(persona)) }, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.pareja_es_de, nombre(persona)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        if (identificadas.isNotEmpty()) {
            val visibles = if (todas) identificadas else identificadas.take(VISIBLES)
            Tarjeta(separacion = 0.dp) {
                visibles.forEachIndexed { i, a ->
                    if (i > 0) Separador()
                    a.persona?.let { persona ->
                        FilaEntrada(
                            inicial = nombre(persona),
                            color = colorDe(persona),
                            movimiento = a.movimiento,
                            detalle = stringResource(
                                when (a.pista) {
                                    Pista.TRASPASO -> R.string.pareja_pista_traspaso
                                    Pista.MANUAL -> R.string.pareja_pista_manual
                                    else -> R.string.pareja_pista_texto
                                },
                                nombre(persona),
                            ),
                            alTocar = { alElegir(EntradaElegida.de(a)) },
                        )
                    }
                }
                if (identificadas.size > VISIBLES) {
                    TextButton(onClick = { todas = !todas }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(if (todas) stringResource(R.string.pareja_ver_menos) else stringResource(R.string.pareja_ver_todas, identificadas.size))
                    }
                }
            }
        }
        EntradasAparte(cifras.aparte, alElegir)
    }
}

/**
 * Las entradas de la conjunta que no son una aportación de ninguno de los dos, plegadas: intereses, devoluciones y
 * abonos, lo que alguien ha apartado a mano y lo que llega de otra cuenta conjunta. Tocar una deja decir que sí es de
 * una de las dos personas.
 */
@Composable
internal fun EntradasAparte(aparte: List<EntradaAparte>, alElegir: (EntradaElegida) -> Unit) {
    if (aparte.isEmpty()) return
    var abierto by rememberSaveable { mutableStateOf(false) }
    Tarjeta(separacion = 0.dp) {
        Row(Modifier.padding(bottom = if (abierto) Espacio.s else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.pareja_aparte), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.pareja_aparte_ayuda),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { abierto = !abierto }) {
                Text(stringResource(if (abierto) R.string.pareja_aparte_ocultar else R.string.pareja_aparte_mostrar))
            }
        }
        if (abierto) {
            aparte.forEach { e ->
                Separador()
                FilaEntrada(
                    inicial = null,
                    color = MaterialTheme.colorScheme.outline,
                    movimiento = e.movimiento,
                    detalle = stringResource(
                        when (e.motivo) {
                            MotivoAparte.INTERESES -> R.string.pareja_motivo_intereses
                            MotivoAparte.DEVOLUCION -> R.string.pareja_motivo_devolucion
                            MotivoAparte.ENTRE_CONJUNTAS -> R.string.pareja_motivo_entre_conjuntas
                            MotivoAparte.MANUAL -> R.string.pareja_motivo_manual
                        },
                    ),
                    alTocar = { alElegir(EntradaElegida.de(e)) },
                    marca = "–",
                )
            }
        }
    }
}

@Composable
private fun Separador() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

/** Una entrada: la inicial de quien la pone (o [marca] si no es de nadie), el concepto, la fecha con [detalle] y el importe. */
@Composable
private fun FilaEntrada(
    inicial: String?,
    color: Color,
    movimiento: Movimiento,
    detalle: String,
    alTocar: () -> Unit,
    marca: String = "?",
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = alTocar).heightIn(min = 56.dp).padding(vertical = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Inicial(inicial ?: marca, color)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(concepto(movimiento), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.pareja_detalle, Fechas.corta(movimiento.fecha), detalle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(movimiento.importe.enPantalla(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

/** El texto con el que llegó el movimiento: la descripción o, si no trae, la contraparte. */
@Composable
private fun concepto(m: Movimiento): String =
    m.descripcion.ifBlank { m.contraparte?.takeIf { it.isNotBlank() } ?: stringResource(R.string.pareja_sin_concepto) }

/**
 * Decir a mano de quién es una entrada de la conjunta, o que no es una aportación. Si ya estaba puesta a mano, se
 * puede volver a dejar que se decida sola ([alElegir] con null).
 */
@Composable
internal fun DialogoDeQuien(
    entrada: EntradaElegida,
    nombre: (Persona) -> String,
    alElegir: (AsignacionManual?) -> Unit,
    alCerrar: () -> Unit,
) {
    val m = entrada.movimiento
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.pareja_de_quien)) },
        text = {
            Column {
                Text(
                    "${concepto(m)} · ${Fechas.corta(m.fecha)} · ${m.importe.enPantalla()}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = Espacio.s),
                )
                AsignacionManual.entries.forEach { opcion ->
                    val marcada = opcion == entrada.actual
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = marcada, onClick = { alElegir(opcion) }, role = Role.RadioButton)
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = marcada, onClick = null)
                        Text(
                            opcion.persona?.let { stringResource(R.string.pareja_es_de, nombre(it)) } ?: stringResource(R.string.pareja_no_es),
                            modifier = Modifier.padding(start = Espacio.m),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
        dismissButton = if (entrada.aMano) {
            { TextButton(onClick = { alElegir(null) }) { Text(stringResource(R.string.pareja_volver_automatico)) } }
        } else {
            null
        },
    )
}
