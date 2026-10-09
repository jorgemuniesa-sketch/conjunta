package es.carteraconjunta.app.sincronizacion

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.core.sincronizacion.DireccionBuzon
import es.carteraconjunta.core.sincronizacion.DireccionLeida
import es.carteraconjunta.core.sincronizacion.FalloDireccion
import es.carteraconjunta.core.sincronizacion.PruebaBuzon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cómo va la prueba de una dirección en el diálogo. */
private sealed interface EstadoPrueba {
    data object Nada : EstadoPrueba

    data object Probando : EstadoPrueba

    /** [direccion] es la dirección limpia que se probó; [sinInternet], si al no responder el móvil no tenía conexión. */
    data class Hecha(val direccion: String, val prueba: PruebaBuzon, val sinInternet: Boolean) : EstadoPrueba
}

/**
 * El diálogo para poner o cambiar la dirección del buzón: se pega, se puede probar y se guarda. Guardar prueba antes la
 * dirección si no se ha probado ya; si la prueba no sale bien, lo dice y deja guardarla igualmente (puede que ahora no
 * haya conexión). Lo guardado llega solo al otro móvil ([BuzonApp.cambiar]).
 */
@Composable
internal fun DialogoDireccionBuzon(app: AppConjunta, inicial: String, alCerrar: () -> Unit) {
    val context = LocalContext.current
    var texto by rememberSaveable { mutableStateOf(inicial) }
    var fallo by remember { mutableStateOf<FalloDireccion?>(null) }
    var prueba by remember { mutableStateOf<EstadoPrueba>(EstadoPrueba.Nada) }
    // Tras una prueba que no salió bien al guardar: el botón pasa a «Guardar igualmente».
    var guardarIgualmente by remember { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()

    fun leer(): String? = when (val leida = DireccionBuzon.leer(texto)) {
        is DireccionLeida.Valida -> leida.url.also { fallo = null }
        is DireccionLeida.NoValida -> null.also { fallo = leida.fallo }
    }

    fun guardar(url: String) {
        // En el ámbito de la app: guardar y la primera pasada siguen aunque se cierre la pantalla.
        app.ambito.launch { app.buzon.cambiar(url) }
        alCerrar()
    }

    fun probar(despues: (String, PruebaBuzon) -> Unit = { _, _ -> }) {
        val url = leer() ?: return
        prueba = EstadoPrueba.Probando
        ambito.launch {
            val resultado = withContext(Dispatchers.IO) { app.buzon.probar(url) }
            val sinInternet = resultado is PruebaBuzon.SinRespuesta && !withContext(Dispatchers.IO) { hayInternet(context) }
            prueba = EstadoPrueba.Hecha(url, resultado, sinInternet)
            despues(url, resultado)
        }
    }

    val probando = prueba == EstadoPrueba.Probando
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.sinc_direccion_titulo)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                Text(stringResource(R.string.sinc_direccion_texto), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = texto,
                    onValueChange = {
                        texto = it
                        fallo = null
                        guardarIgualmente = false
                        if (!probando) prueba = EstadoPrueba.Nada
                    },
                    label = { Text(stringResource(R.string.sinc_direccion_campo)) },
                    placeholder = { Text(stringResource(R.string.sinc_direccion_ejemplo)) },
                    singleLine = true,
                    isError = fallo != null,
                    supportingText = fallo?.let { f -> { Text(stringResource(textoFalloDireccion(f))) } },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = { probar() }, enabled = !probando) { Text(stringResource(R.string.sinc_direccion_probar)) }
                ResultadoPrueba(prueba)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val url = leer() ?: return@TextButton
                    val hecha = prueba as? EstadoPrueba.Hecha
                    when {
                        guardarIgualmente -> guardar(url)
                        hecha?.direccion == url && hecha.prueba == PruebaBuzon.EsElBuzon -> guardar(url)
                        else -> probar { probada, resultado ->
                            if (resultado == PruebaBuzon.EsElBuzon) guardar(probada) else guardarIgualmente = true
                        }
                    }
                },
                enabled = !probando,
            ) {
                Text(stringResource(if (guardarIgualmente) R.string.sinc_direccion_guardar_igual else R.string.sinc_direccion_guardar))
            }
        },
        dismissButton = {
            TextButton(onClick = alCerrar) { Text(stringResource(R.string.sinc_cancelar)) }
        },
    )
}

/** Lo que salió al probar la dirección: bien, en verde y con su marca; si no, en rojo y por qué. */
@Composable
private fun ResultadoPrueba(estado: EstadoPrueba) {
    if (estado == EstadoPrueba.Nada) return
    val bien = estado is EstadoPrueba.Hecha && estado.prueba == PruebaBuzon.EsElBuzon
    val color = when {
        estado !is EstadoPrueba.Hecha -> MaterialTheme.colorScheme.onSurfaceVariant
        bien -> Conjunta.colores.positivo
        else -> MaterialTheme.colorScheme.error
    }
    Row(
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Box(Modifier.padding(top = 1.dp).size(18.dp), contentAlignment = Alignment.Center) {
            if (estado is EstadoPrueba.Hecha) {
                Icon(
                    painterResource(if (bien) R.drawable.ic_check_circulo else R.drawable.ic_error_circulo),
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            }
        }
        val mensaje = when (estado) {
            is EstadoPrueba.Hecha -> textoPrueba(estado)
            else -> stringResource(R.string.sinc_direccion_probando)
        }
        Text(mensaje, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
private fun textoPrueba(hecha: EstadoPrueba.Hecha): String = when (val p = hecha.prueba) {
    PruebaBuzon.EsElBuzon -> stringResource(R.string.sinc_prueba_bien)
    is PruebaBuzon.NoEsElBuzon -> stringResource(R.string.sinc_prueba_no_es, p.codigo)
    is PruebaBuzon.SinRespuesta -> stringResource(
        when {
            hecha.sinInternet -> R.string.sinc_prueba_sin_internet
            p.tipo == "UnknownHostException" -> R.string.sinc_prueba_no_existe
            p.tipo.startsWith("SSL") -> R.string.sinc_prueba_segura
            else -> R.string.sinc_prueba_no_responde
        },
    )
}

@StringRes
private fun textoFalloDireccion(fallo: FalloDireccion): Int = when (fallo) {
    FalloDireccion.VACIA -> R.string.sinc_direccion_vacia
    FalloDireccion.SIN_HTTPS -> R.string.sinc_direccion_sin_https
    FalloDireccion.NO_ES_DIRECCION -> R.string.sinc_direccion_no_vale
}
