package es.carteraconjunta.app.bancos

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.ColoresConjunta
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Noche
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BloqueDeColor
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.FichaIcono
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.Ventana

/**
 * Recibe la vuelta del banco: `carteraconjunta://vuelta?code=…&state=…` (ver [ConexionBancos.ESQUEMA_VUELTA]), que abre
 * la página de vuelta, o la dirección que el usuario pega en Cuentas (llega como dato del intent).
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
                Ventana { PantallaVuelta(if (conVuelta) estado else null, alVolver = ::volver) }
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

/**
 * Cómo ha ido: una frase que lo dice, lo que haya que saber debajo y, abajo, a mano del pulgar, la vuelta a la app. [estado]
 * null: la pantalla se abrió sin una vuelta del banco y no enseña nada más.
 */
@Composable
internal fun PantallaVuelta(estado: EstadoConexion?, alVolver: () -> Unit) {
    val dicho = dichoDe(estado)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight - 64.dp)
                .padding(horizontal = Espacio.margen, vertical = Espacio.l),
            verticalArrangement = Arrangement.spacedBy(Espacio.xl),
        ) {
            TituloPantalla(stringResource(R.string.bancos_vuelta_titulo))
            // El resultado llega solo, sin que nadie toque nada: se anuncia.
            BloqueDeColor(bloqueDe(estado), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                FichaIcono(iconoDe(estado), Noche.copy(alpha = 0.12f))
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    Frase(dicho.frase)
                    if (dicho.detalle != null) Text(dicho.detalle, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (dicho.avisos.isNotEmpty()) BandaAviso(dicho.avisos.joinToString("\n"))
            // Mientras se guardan las cuentas, el esqueleto de las que van a llegar: no una rueda.
            if (estado is EstadoConexion.EnCurso) {
                Esqueleto(separacion = Espacio.l) { repeat(3) { HuesoDeFila() } }
            } else {
                Spacer(Modifier.weight(1f))
                Boton(onClick = alVolver, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.bancos_vuelta_volver))
                }
            }
        }
    }
}

/** Si las cuentas han llegado, el color de lo que entra; si algo ha fallado, el de lo que pide atención. */
@Composable
private fun bloqueDe(estado: EstadoConexion?): Color = when {
    estado is EstadoConexion.Fallo -> ColoresConjunta.ROSA
    estado !is EstadoConexion.Hecha -> Conjunta.colores.bloque
    (estado.resultado as? ConexionBancos.Resultado.Conectado)?.let { it.cuentas > 0 } == true -> Conjunta.colores.menta
    else -> ColoresConjunta.ROSA
}

private fun iconoDe(estado: EstadoConexion?): Int =
    if (((estado as? EstadoConexion.Hecha)?.resultado as? ConexionBancos.Resultado.Conectado)?.let { it.cuentas > 0 } == true) R.drawable.ic_check else R.drawable.ic_cuentas

/** Lo que se dice de una vuelta: la [frase], qué hacer o qué ha llegado ([detalle]) y lo que no fue del todo bien ([avisos]). */
private class Dicho(val frase: String, val detalle: String?, val avisos: List<String> = emptyList())

@Composable
private fun dichoDe(estado: EstadoConexion?): Dicho = when (estado) {
    null, EstadoConexion.Inactiva -> Dicho(stringResource(R.string.bancos_vuelta_nada), null)
    EstadoConexion.EnCurso -> Dicho(stringResource(R.string.bancos_vuelta_en_curso), stringResource(R.string.bancos_vuelta_en_curso_detalle))
    is EstadoConexion.Fallo -> Dicho(stringResource(R.string.bancos_vuelta_fallo), falloDelBanco(estado.mensaje))
    is EstadoConexion.Hecha -> dichoDe(estado.resultado)
}

@Composable
private fun dichoDe(r: ConexionBancos.Resultado): Dicho = when (r) {
    is ConexionBancos.Resultado.Conectado -> Dicho(
        if (r.cuentas == 0) {
            stringResource(R.string.bancos_vuelta_ninguna, r.banco)
        } else {
            pluralStringResource(R.plurals.bancos_vuelta_conectadas, r.cuentas, r.banco, r.cuentas)
        },
        if (r.cuentas == 0) stringResource(R.string.bancos_vuelta_otra_vez) else pluralStringResource(R.plurals.bancos_vuelta_movimientos, r.movimientos, r.movimientos),
        (if (r.sinAcceso > 0) listOf(pluralStringResource(R.plurals.bancos_vuelta_sin_acceso, r.sinAcceso, r.sinAcceso)) else emptyList()) + r.avisos.map { it.trimEnd('.') + "." },
    )
    is ConexionBancos.Resultado.Cancelado -> Dicho(
        stringResource(R.string.bancos_vuelta_cancelada),
        stringResource(R.string.bancos_vuelta_otra_vez),
        // El motivo, si el banco lo da en palabras: un código («access_denied») no dice nada a nadie.
        listOfNotNull(r.descripcion?.takeIf { ' ' in it }?.let { stringResource(R.string.bancos_vuelta_dice, it) }),
    )
    ConexionBancos.Resultado.StateNoValido -> Dicho(stringResource(R.string.bancos_vuelta_state), stringResource(R.string.bancos_vuelta_state_detalle))
    ConexionBancos.Resultado.SinPendiente -> Dicho(stringResource(R.string.bancos_vuelta_nada), stringResource(R.string.bancos_vuelta_otra_vez))
}
