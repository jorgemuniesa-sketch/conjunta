package es.carteraconjunta.app.bancos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.HojaInferior
import es.carteraconjunta.app.ui.componentes.DialogoFormulario
import es.carteraconjunta.core.Persona

/*
 * Los diálogos de las cuentas: conectar un banco, pegar la dirección de vuelta y cambiar el alias.
 */

/** Lo que el diálogo de conexión trae ya elegido (al reconectar una cuenta). */
internal class Conectar(val persona: Persona?, val banco: BancoConocido?)

/**
 * Conectar un banco, en una hoja: quién conecta (solo quien tiene su clave en este móvil), qué banco y qué va a pasar.
 * «Ir al banco» se enciende cuando están las dos cosas elegidas.
 */
@Composable
internal fun DialogoConectar(
    inicial: Conectar,
    conClave: List<Persona>,
    nombre: (Persona) -> String,
    alCancelar: () -> Unit,
    alConectar: (Persona, BancoConocido) -> Unit,
) {
    var persona by remember { mutableStateOf(inicial.persona?.takeIf { it in conClave } ?: conClave.singleOrNull()) }
    var banco by remember { mutableStateOf(inicial.banco) }
    HojaInferior(alCerrar = alCancelar, titulo = stringResource(R.string.bancos_conectar), desplazable = true) {
        if (conClave.isEmpty()) {
            BandaAviso(stringResource(R.string.bancos_sin_claves), gravedad = Gravedad.INFORMACION)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                TituloDeBloque(stringResource(R.string.bancos_conectar_quien))
                Text(stringResource(R.string.bancos_conectar_quien_ayuda), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    Persona.entries.forEach { p ->
                        ChipOpcion(nombre(p), persona == p, { persona = p }, activa = p in conClave)
                    }
                }
                Persona.entries.filter { it !in conClave }.forEach { p ->
                    Text(stringResource(R.string.bancos_conectar_sin_clave, nombre(p)), style = MaterialTheme.typography.bodySmall, color = Conjunta.colores.atencion)
                }
            }
            Column(Modifier.padding(top = Espacio.xs), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                TituloDeBloque(stringResource(R.string.bancos_conectar_banco))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    BancoConocido.entries.forEach { b ->
                        ChipOpcion(b.nombre, banco == b, { banco = b })
                    }
                }
            }
            BandaAviso(stringResource(R.string.bancos_conectar_ayuda), gravedad = Gravedad.INFORMACION, icono = R.drawable.ic_candado)
        }
        val p = persona
        val b = banco
        Column(Modifier.fillMaxWidth().padding(top = Espacio.s), horizontalAlignment = Alignment.End) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Espacio.s, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotonTexto(onClick = alCancelar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancelar)) }
                Boton(
                    onClick = { if (p != null && b != null) alConectar(p, b) },
                    enabled = p != null && b != null,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.bancos_conectar_ir))
                }
            }
            // Un botón apagado dice qué le falta: nunca gris sin explicación.
            val falta = when {
                conClave.isEmpty() -> null
                p == null && b == null -> R.string.bancos_conectar_falta_todo
                p == null -> R.string.bancos_conectar_falta_quien
                b == null -> R.string.bancos_conectar_falta_banco
                else -> null
            }
            if (falta != null) {
                Text(
                    stringResource(falta),
                    Modifier.padding(top = Espacio.xs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun TituloDeBloque(texto: String) {
    Text(texto, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

/** Por si el navegador no vuelve solo a la app: se pega la dirección a la que volvió (con `code` y `state`). */
@Composable
internal fun DialogoPegarVuelta(alCancelar: () -> Unit, alAceptar: (String) -> Unit) {
    var texto by remember { mutableStateOf("") }
    val valida = texto.trim().let { it.contains("state=") && (it.contains("code=") || it.contains("error=")) }
    DialogoFormulario(
        titulo = stringResource(R.string.bancos_pegar_vuelta),
        confirmar = stringResource(R.string.siguiente),
        alConfirmar = { alAceptar(texto) },
        cancelar = stringResource(R.string.cancelar),
        alCancelar = alCancelar,
        activo = valida,
    ) {
        Text(stringResource(R.string.bancos_pegar_vuelta_ayuda), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = texto,
            onValueChange = { texto = it.take(MAX_URL_VUELTA) },
            label = { Text(stringResource(R.string.bancos_pegar_vuelta_campo)) },
            isError = texto.isNotBlank() && !valida,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private const val MAX_URL_VUELTA = 4096

@Composable
internal fun DialogoAlias(inicial: String, alCancelar: () -> Unit, alGuardar: (String) -> Unit) {
    var alias by remember { mutableStateOf(inicial) }
    DialogoFormulario(
        titulo = stringResource(R.string.bancos_cambiar_alias),
        confirmar = stringResource(R.string.guardar),
        alConfirmar = { alGuardar(alias) },
        cancelar = stringResource(R.string.cancelar),
        alCancelar = alCancelar,
    ) {
        OutlinedTextField(
            value = alias,
            onValueChange = { alias = it.take(RepositorioBancos.MAX_ALIAS) },
            label = { Text(stringResource(R.string.bancos_alias)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
