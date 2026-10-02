package es.carteraconjunta.app.bancos

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.TemaConjunta

/**
 * Recibe la vuelta del banco: `carteraconjunta://vuelta?code=…&state=…` (ver [ConexionBancos.ESQUEMA_VUELTA]), que abre
 * la página de vuelta, o la dirección que el usuario pega en la pestaña Cuentas (llega como dato del intent).
 * La comprobación del `state` evita que otra app o una página fuerce una conexión. No muestra datos de las cuentas:
 * solo cuántas se conectaron, así que no necesita el desbloqueo de la app.
 */
class VueltaBancoActivity : ComponentActivity() {

    private val app get() = application as AppConjunta

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Al girar la pantalla no se vuelve a procesar la misma vuelta.
        if (savedInstanceState == null) procesar(intent)
        setContent {
            TemaConjunta {
                val estado by app.bancos.estadoConexion.collectAsStateWithLifecycle()
                Surface(Modifier.fillMaxSize()) {
                    PantallaVuelta(estado, alVolver = ::volver)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        procesar(intent)
    }

    private fun procesar(intent: Intent?) {
        val datos = intent?.data?.toString() ?: return
        app.bancos.completarConexion(datos)
        // Sin el `code` en el intent: si Android recrea la actividad, no se intenta usar otra vez.
        intent.data = null
    }

    private fun volver() {
        if (app.bancos.estadoConexion.value !is EstadoConexion.EnCurso) app.bancos.olvidarConexion()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}

@Composable
private fun PantallaVuelta(estado: EstadoConexion, alVolver: () -> Unit) {
    Column(
        Modifier.safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.bancos_vuelta_titulo), style = MaterialTheme.typography.headlineSmall)
        when (estado) {
            EstadoConexion.Inactiva -> Text(stringResource(R.string.bancos_vuelta_nada))
            EstadoConexion.EnCurso -> {
                CircularProgressIndicator()
                Text(stringResource(R.string.bancos_vuelta_en_curso))
            }
            is EstadoConexion.Fallo -> Text(stringResource(R.string.bancos_vuelta_fallo, estado.mensaje))
            is EstadoConexion.Hecha -> TextoResultado(estado.resultado)
        }
        if (estado !is EstadoConexion.EnCurso) {
            Button(onClick = alVolver) { Text(stringResource(R.string.bancos_vuelta_volver)) }
        }
    }
}

@Composable
private fun TextoResultado(r: ConexionBancos.Resultado) {
    when (r) {
        is ConexionBancos.Resultado.Conectado -> {
            Text(pluralStringResource(R.plurals.bancos_vuelta_conectadas, r.cuentas, r.banco, r.cuentas))
            Text(pluralStringResource(R.plurals.bancos_vuelta_movimientos, r.movimientos, r.movimientos))
            if (r.sinAcceso > 0) Text(pluralStringResource(R.plurals.bancos_vuelta_sin_acceso, r.sinAcceso, r.sinAcceso))
            r.avisos.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        is ConexionBancos.Resultado.Cancelado ->
            Text(stringResource(R.string.bancos_vuelta_cancelada, r.descripcion.orEmpty()))
        ConexionBancos.Resultado.StateNoValido -> Text(stringResource(R.string.bancos_vuelta_state))
        ConexionBancos.Resultado.SinPendiente -> Text(stringResource(R.string.bancos_vuelta_sin_pendiente))
    }
}
