package es.carteraconjunta.app.cartera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import kotlinx.coroutines.launch

/** Fondos, planes semanales y participaciones de partida, editables desde el móvil. */
@Composable
fun PantallaCartera(app: AppConjunta, modifier: Modifier = Modifier) {
    val repo = app.cartera
    val fondos by repo.fondos.collectAsStateWithLifecycle(emptyList())
    val planes by repo.planes.collectAsStateWithLifecycle(emptyList())
    val partidas by repo.participaciones.collectAsStateWithLifecycle(emptyList())
    val alcance = rememberCoroutineScope()
    val nombre = { p: Persona -> app.preferencias.nombre(p) }

    var editandoFondo by remember { mutableStateOf<Fondo?>(null) }
    var nuevoFondo by remember { mutableStateOf(false) }
    var editandoPlan by remember { mutableStateOf<Plan?>(null) }
    var nuevoPlan by remember { mutableStateOf(false) }
    var editandoPartida by remember { mutableStateOf<Participaciones?>(null) }
    var nuevaPartida by remember { mutableStateOf(false) }
    var aviso by remember { mutableStateOf<String?>(null) }
    val textoFondoEnUso = stringResource(R.string.cartera_fondo_en_uso)
    val nombreFondo = { isin: String? -> fondos.firstOrNull { it.isin == isin }?.nombre ?: isin.orEmpty() }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Bloque(stringResource(R.string.cartera_fondos), stringResource(R.string.anadir), { nuevoFondo = true }) {
            if (fondos.isEmpty()) Vacio(stringResource(R.string.cartera_sin_fondos))
            fondos.forEach { f ->
                Fila(
                    titulo = f.nombre,
                    detalle = listOfNotNull(f.isin, f.ticker, f.ter?.let { Decimales.formatear(it) + " % TER" }).joinToString(" · "),
                    alTocar = { editandoFondo = f },
                )
            }
        }

        Bloque(
            stringResource(R.string.cartera_planes),
            stringResource(R.string.anadir),
            { if (fondos.isEmpty()) aviso = textoFondoPrimero(app) else nuevoPlan = true },
        ) {
            if (planes.isEmpty()) Vacio(stringResource(R.string.cartera_sin_planes))
            planes.forEach { p ->
                val cuando = buildString {
                    append(p.importe.formatear()).append(" los ").append(Fechas.DIAS[p.diaSemana - 1])
                    append(" desde el ").append(Fechas.corta(p.inicio))
                    p.fin?.let { append(" hasta el ").append(Fechas.corta(it)) }
                }
                Fila(
                    titulo = "${nombre(p.persona)} · ${p.isin?.let(nombreFondo) ?: stringResource(R.string.cartera_sin_etf)}",
                    detalle = cuando,
                    alTocar = { editandoPlan = p },
                )
            }
        }

        Bloque(
            stringResource(R.string.cartera_partida),
            stringResource(R.string.anadir),
            { if (fondos.isEmpty()) aviso = textoFondoPrimero(app) else nuevaPartida = true },
        ) {
            Text(stringResource(R.string.cartera_partida_ayuda), style = MaterialTheme.typography.bodySmall)
            partidas.forEach { h ->
                Fila(
                    titulo = "${nombre(h.persona)} · ${nombreFondo(h.isin)}",
                    detalle = "${Decimales.formatear(h.participaciones)} part. a ${Decimales.formatear(h.precioMedio)} € · ${Fechas.corta(h.aFecha)}",
                    alTocar = { editandoPartida = h },
                )
            }
        }
    }

    if (nuevoFondo || editandoFondo != null) {
        DialogoFondo(
            inicial = editandoFondo,
            alCerrar = { nuevoFondo = false; editandoFondo = null },
            alGuardar = { f -> alcance.launch { repo.guardarFondo(f) }; nuevoFondo = false; editandoFondo = null },
            alBorrar = editandoFondo?.let { f ->
                {
                    alcance.launch { if (!repo.borrarFondo(f.isin)) aviso = textoFondoEnUso }
                    editandoFondo = null
                }
            },
        )
    }

    if (nuevoPlan || editandoPlan != null) {
        DialogoPlan(
            inicial = editandoPlan,
            fondos = fondos,
            nombre = nombre,
            hoy = AppConjunta.hoyMadridFecha(),
            alCerrar = { nuevoPlan = false; editandoPlan = null },
            alGuardar = { p -> alcance.launch { repo.guardarPlan(p) }; nuevoPlan = false; editandoPlan = null },
            alBorrar = editandoPlan?.let { p -> { alcance.launch { repo.borrarPlan(p.id) }; editandoPlan = null } },
        )
    }

    if (nuevaPartida || editandoPartida != null) {
        DialogoPartida(
            inicial = editandoPartida,
            fondos = fondos,
            nombre = nombre,
            alCerrar = { nuevaPartida = false; editandoPartida = null },
            alGuardar = { h -> alcance.launch { repo.guardarParticipaciones(h) }; nuevaPartida = false; editandoPartida = null },
            alBorrar = editandoPartida?.let { h ->
                { alcance.launch { repo.borrarParticipaciones(h.persona, h.isin) }; editandoPartida = null }
            },
        )
    }

    aviso?.let { Aviso(it) { aviso = null } }
}

private fun textoFondoPrimero(app: AppConjunta) = app.getString(R.string.cartera_fondo_primero)

@Composable
private fun Bloque(titulo: String, accion: String, alAccion: () -> Unit, contenido: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            TextButton(onClick = alAccion) { Text(accion) }
        }
        contenido()
    }
}

@Composable
private fun Fila(titulo: String, detalle: String, alTocar: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = alTocar)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Vacio(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Aviso(texto: String, alCerrar: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = alCerrar,
        text = { Text(texto) },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.aceptar)) } },
    )
}
