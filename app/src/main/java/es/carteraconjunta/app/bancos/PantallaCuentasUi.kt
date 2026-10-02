package es.carteraconjunta.app.bancos

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ErrorBanco
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.seguridad.SecretosIlegibles
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Lo que el diálogo de conexión trae ya elegido (al reconectar una cuenta). */
internal class Conectar(val persona: Persona?, val banco: BancoConocido?)

@Composable
internal fun ContenidoCuentas(app: AppConjunta, modifier: Modifier) {
    val context = LocalContext.current
    val ambito = rememberCoroutineScope()
    val servicio = app.bancos
    val cuentas by servicio.repo.cuentas.collectAsStateWithLifecycle(emptyList())
    val ultima by servicio.repo.ultimaEjecucion.collectAsStateWithLifecycle(null)
    val trabajos = remember {
        try {
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(TrabajoBancos.AHORA)
        } catch (e: IllegalStateException) {
            flowOf(emptyList())
        }
    }
    val lectura by trabajos.collectAsStateWithLifecycle(emptyList())
    val estadoLectura = lectura.firstOrNull { !it.state.isFinished }?.state

    var conectar by remember { mutableStateOf<Conectar?>(null) }
    var abriendo by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var editandoAlias by remember { mutableStateOf<CuentaE?>(null) }
    var pegandoVuelta by remember { mutableStateOf(false) }

    // Al abrir la pestaña: lectura si la última tiene más de 3 horas, y la diaria por si aún no estaba programada.
    LaunchedEffect(Unit) {
        TrabajoBancos.leerSiHaceFalta(app)
        TrabajoBancos.programarDiaria(app)
    }

    val conClave = remember(conectar) {
        try {
            Persona.entries.filter { app.secretos.estadoClaveBanco(it).presente }
        } catch (e: SecretosIlegibles) {
            null
        }
    }

    val textoSinNavegador = stringResource(R.string.bancos_sin_navegador)
    fun irAlBanco(persona: Persona, banco: BancoConocido) {
        conectar = null
        abriendo = true
        ambito.launch {
            try {
                val url = servicio.conexion.iniciar(persona, banco)
                context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
            } catch (e: ActivityNotFoundException) {
                mensaje = textoSinNavegador
            } catch (e: ErrorBanco) {
                mensaje = e.message
            } catch (e: SinClaveBanco) {
                mensaje = e.message
            } catch (e: BancoNoEncontrado) {
                mensaje = e.message
            } catch (e: SecretosIlegibles) {
                mensaje = e.message
            } finally {
                abriendo = false
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { TrabajoBancos.leerAhora(app) }, enabled = cuentas.isNotEmpty() && estadoLectura == null) {
                        Text(stringResource(R.string.bancos_actualizar))
                    }
                    OutlinedButton(onClick = { conectar = Conectar(null, null) }, enabled = !abriendo) {
                        Text(stringResource(R.string.bancos_conectar))
                    }
                }
                TextButton(onClick = { pegandoVuelta = true }) { Text(stringResource(R.string.bancos_pegar_vuelta)) }
                when {
                    abriendo -> Fila(stringResource(R.string.bancos_conectando))
                    estadoLectura == WorkInfo.State.RUNNING -> Fila(stringResource(R.string.bancos_leyendo))
                    estadoLectura != null -> Text(stringResource(R.string.bancos_esperando_red), style = MaterialTheme.typography.bodySmall)
                }
                ultima?.let { e ->
                    Text(
                        stringResource(R.string.bancos_ultima_pasada, FormatoCuentas.fechaHora(e.startedAt)) + " · " + e.note.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (e.ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                }
                if (conClave == null) {
                    Text(stringResource(R.string.bancos_claves_ilegibles), color = MaterialTheme.colorScheme.error)
                } else if (conClave.isEmpty()) {
                    Text(stringResource(R.string.bancos_sin_claves), style = MaterialTheme.typography.bodyMedium)
                }
                if (cuentas.isEmpty()) Text(stringResource(R.string.bancos_sin_cuentas), style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(cuentas, key = { it.id }) { c ->
            TarjetaCuenta(
                cuenta = c,
                ahora = app.ahora(),
                nombre = app.preferencias::nombre,
                alCambiarTitular = { t -> ambito.launch { servicio.repo.cambiarTitular(c.id, t) } },
                alEditarAlias = { editandoAlias = c },
                alReconectar = { conectar = Conectar(Persona.deId(c.connectedBy), bancoConocido(c.bank)) },
            )
        }
        item { Column(Modifier.padding(bottom = 16.dp)) {} }
    }

    conectar?.let { inicial ->
        DialogoConectar(
            inicial = inicial,
            conClave = conClave.orEmpty(),
            nombre = app.preferencias::nombre,
            alCancelar = { conectar = null },
            alConectar = ::irAlBanco,
        )
    }

    editandoAlias?.let { c ->
        DialogoAlias(
            inicial = c.alias ?: c.name,
            alCancelar = { editandoAlias = null },
            alGuardar = { alias ->
                editandoAlias = null
                ambito.launch { servicio.repo.cambiarAlias(c.id, alias) }
            },
        )
    }

    if (pegandoVuelta) {
        DialogoPegarVuelta(
            alCancelar = { pegandoVuelta = false },
            alAceptar = { texto ->
                pegandoVuelta = false
                // La misma pantalla y el mismo proceso que cuando el navegador abre la app.
                context.startActivity(Intent(context, VueltaBancoActivity::class.java).setData(texto.trim().toUri()))
            },
        )
    }

    mensaje?.let {
        AlertDialog(
            onDismissRequest = { mensaje = null },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { mensaje = null }) { Text(stringResource(R.string.aceptar)) } },
        )
    }
}

@Composable
private fun Fila(texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(texto, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun bancoConocido(nombre: String): BancoConocido? =
    BancoConocido.entries.firstOrNull { nombre.contains(it.nombre, ignoreCase = true) }

/** Nombre que se enseña de un titular. */
@Composable
internal fun nombreTitular(t: Titular, nombre: (Persona) -> String): String = when (t) {
    Titular.P1 -> nombre(Persona.P1)
    Titular.P2 -> nombre(Persona.P2)
    Titular.CONJUNTA -> stringResource(R.string.bancos_conjunta)
}
