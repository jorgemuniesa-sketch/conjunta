package es.carteraconjunta.app.bancos

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import es.carteraconjunta.app.ui.componentes.Tarjeta

/**
 * Recibe la vuelta del banco: `carteraconjunta://vuelta?code=…&state=…` (ver [ConexionBancos.ESQUEMA_VUELTA]), que abre
 * la página de vuelta, o la dirección que el usuario pega en la pestaña Cuentas (llega como dato del intent).
 * La comprobación del `state` evita que otra app o una página fuerce una conexión.
 *
 * Es una actividad exportada que no pide el desbloqueo, así que solo enseña el resultado de la vuelta que la abrió: si
 * se abre sin `code`, `error` ni `state`, no enseña nada de ninguna conexión anterior. Y al dejar de verse olvida el
 * resultado, para que no quede a la vista de quien la abra después.
 */
class VueltaBancoActivity : ComponentActivity() {

    private val app get() = application as AppConjunta

    /** true si esta pantalla se abrió con una vuelta del banco; si no, solo dice que no hay nada pendiente. */
    private var conVuelta by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Al girar la pantalla no se vuelve a procesar la misma vuelta, pero se sigue enseñando su resultado.
        if (savedInstanceState == null) procesar(intent) else conVuelta = savedInstanceState.getBoolean(CON_VUELTA, false)
        setContent {
            TemaConjunta {
                val estado by app.bancos.estadoConexion.collectAsStateWithLifecycle()
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PantallaVuelta(if (conVuelta) estado else null, alVolver = ::volver)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        procesar(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(CON_VUELTA, conVuelta)
    }

    override fun onStop() {
        super.onStop()
        // Al salir de la pantalla (no al girarla) se olvida el resultado. Si la conexión sigue en marcha, termina en
        // segundo plano y su resultado solo se ve si se vuelve a esta misma pantalla.
        if (!isChangingConfigurations) {
            olvidarSiTerminada()
            if (app.bancos.estadoConexion.value !is EstadoConexion.EnCurso) conVuelta = false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isChangingConfigurations) olvidarSiTerminada()
    }

    private fun procesar(intent: Intent?) {
        val datos = intent?.data
        conVuelta = datos != null && esVuelta(datos)
        if (!conVuelta || datos == null) return
        app.bancos.completarConexion(datos.toString())
        // Sin el `code` en el intent: si Android recrea la actividad, no se intenta usar otra vez.
        intent.data = null
    }

    private fun olvidarSiTerminada() {
        if (app.bancos.estadoConexion.value !is EstadoConexion.EnCurso) app.bancos.olvidarConexion()
    }

    private fun volver() {
        olvidarSiTerminada()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    private companion object {
        const val CON_VUELTA = "con_vuelta"

        /** Una vuelta del banco trae en la consulta `code`, `error` o `state`. */
        fun esVuelta(uri: Uri): Boolean = uri.isHierarchical &&
            listOf("code", "error", "state").any { !uri.getQueryParameter(it).isNullOrEmpty() }
    }
}

/** [estado] null: la pantalla se abrió sin una vuelta del banco y no enseña nada más. */
@Composable
private fun PantallaVuelta(estado: EstadoConexion?, alVolver: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = Espacio.margen, vertical = Espacio.xl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LogoConjunta(56.dp, Modifier.padding(top = Espacio.xl))
        Text(
            stringResource(R.string.bancos_vuelta_titulo),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Tarjeta(separacion = Espacio.l) {
            when (estado) {
                null -> Aviso(R.drawable.ic_info, MaterialTheme.colorScheme.onSurfaceVariant) { Linea(stringResource(R.string.bancos_vuelta_no_pendiente)) }
                EstadoConexion.Inactiva -> Aviso(R.drawable.ic_info, MaterialTheme.colorScheme.onSurfaceVariant) {
                    Linea(stringResource(R.string.bancos_vuelta_nada))
                }
                // Mientras se guardan las cuentas, el esqueleto de las que van a llegar: no una rueda.
                EstadoConexion.EnCurso -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
                    Esqueleto(separacion = Espacio.l) { repeat(3) { HuesoDeFila() } }
                    Linea(stringResource(R.string.bancos_vuelta_en_curso))
                }
                is EstadoConexion.Fallo -> Aviso(R.drawable.ic_error_circulo, Conjunta.colores.atencion) {
                    Linea(stringResource(R.string.bancos_vuelta_fallo, estado.mensaje))
                }
                is EstadoConexion.Hecha -> TextoResultado(estado.resultado)
            }
        }
        if (estado !is EstadoConexion.EnCurso) {
            Boton(onClick = alVolver, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.bancos_vuelta_volver))
            }
        }
    }
}

/** Un resultado: su icono en su baldosa de color, centrado, y lo que dice debajo. */
@Composable
private fun Aviso(icono: Int, color: androidx.compose.ui.graphics.Color, contenido: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        IconoCirculo(icono, color, Modifier.padding(bottom = Espacio.xs), tamano = 56.dp)
        contenido()
    }
}

@Composable
private fun Linea(texto: String, destacada: Boolean = false, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        texto,
        style = if (destacada) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
        color = if (destacada) MaterialTheme.colorScheme.onSurface else color,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun TextoResultado(r: ConexionBancos.Resultado) {
    when (r) {
        is ConexionBancos.Resultado.Conectado -> Aviso(R.drawable.ic_check_circulo, Conjunta.colores.positivo) {
            Linea(pluralStringResource(R.plurals.bancos_vuelta_conectadas, r.cuentas, r.banco, r.cuentas), destacada = true)
            Linea(pluralStringResource(R.plurals.bancos_vuelta_movimientos, r.movimientos, r.movimientos))
            if (r.sinAcceso > 0) Linea(pluralStringResource(R.plurals.bancos_vuelta_sin_acceso, r.sinAcceso, r.sinAcceso), color = Conjunta.colores.atencion)
            r.avisos.forEach { Linea(it, color = Conjunta.colores.atencion) }
        }
        is ConexionBancos.Resultado.Cancelado -> Aviso(R.drawable.ic_error_circulo, Conjunta.colores.atencion) {
            Linea(stringResource(R.string.bancos_vuelta_cancelada, r.descripcion.orEmpty()))
        }
        ConexionBancos.Resultado.StateNoValido -> Aviso(R.drawable.ic_error_circulo, Conjunta.colores.atencion) {
            Linea(stringResource(R.string.bancos_vuelta_state))
        }
        ConexionBancos.Resultado.SinPendiente -> Aviso(R.drawable.ic_info, MaterialTheme.colorScheme.onSurfaceVariant) {
            Linea(stringResource(R.string.bancos_vuelta_sin_pendiente))
        }
    }
}
