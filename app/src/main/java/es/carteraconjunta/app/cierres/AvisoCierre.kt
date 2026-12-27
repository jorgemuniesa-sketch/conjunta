package es.carteraconjunta.app.cierres

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AvisoBreve
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.graficos.Formato
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Lo que se ve del último cierre inesperado (ver [RegistroCierres]): el aviso al volver a abrir la app y su fila en Ajustes.
 */

/** Lo que ocupa la barra de pestañas de abajo: el aviso va justo encima, sin taparla. */
private val ALTO_PESTANAS = 56.dp

/**
 * El aviso discreto al abrir la app tras un cierre inesperado: «La app se cerró por un error. ¿Copiar el informe para
 * enviarlo?», abajo y encima de las pestañas, con «Copiar» y una cruz. Sale una sola vez por cierre; el informe sigue en
 * Ajustes hasta borrarlo. Va encima de la pantalla principal (`MainActivity`), tras desbloquear.
 */
@Composable
fun AvisoUltimoCierre(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var cierre by remember { mutableStateOf<UltimoCierre?>(null) }
    LaunchedEffect(Unit) { cierre = withContext(Dispatchers.IO) { RegistroCierres.leer(context) }?.takeIf { !it.avisado } }
    val actual = cierre ?: return
    val copiado = stringResource(R.string.cierres_copiado)
    fun cerrar() {
        RegistroCierres.marcarAvisado(context)
        cierre = null
    }
    Box(modifier.fillMaxSize().navigationBarsPadding().padding(bottom = ALTO_PESTANAS), contentAlignment = Alignment.BottomCenter) {
        AvisoBreve(
            stringResource(R.string.cierres_aviso),
            accion = stringResource(R.string.cierres_copiar) to {
                copiar(context, actual, copiado)
                cerrar()
            },
            cerrar = stringResource(R.string.cierres_ahora_no) to ::cerrar,
        )
    }
}

/**
 * La fila «Último cierre inesperado» de Ajustes: cuándo fue y con qué versión, con «Copiar» y «Borrar». No pinta nada si
 * no hay ninguno guardado. Va al final del menú de Ajustes, encima del pie con la versión.
 */
@Composable
fun FilaUltimoCierre(modifier: Modifier = Modifier) {
    FilaInforme(R.string.cierres_titulo, R.string.cierres_ayuda, RegistroCierres::leer, RegistroCierres::borrar, modifier)
}

/**
 * La fila «Último fallo en segundo plano» de Ajustes, debajo de la del último cierre: algo que la app hacía por detrás
 * falló sin cerrarla ([RegistroCierres.guardarFallo]). Igual que la del cierre: cuándo, «Copiar» y «Borrar».
 */
@Composable
fun FilaUltimoFallo(modifier: Modifier = Modifier) {
    FilaInforme(R.string.cierres_fallo_titulo, R.string.cierres_fallo_ayuda, RegistroCierres::leerFallo, RegistroCierres::borrarFallo, modifier)
}

@Composable
private fun FilaInforme(
    @StringRes titulo: Int,
    @StringRes ayuda: Int,
    leer: (Context) -> UltimoCierre?,
    borrar: (Context) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    var cierre by remember { mutableStateOf<UltimoCierre?>(null) }
    LaunchedEffect(Unit) { cierre = withContext(Dispatchers.IO) { leer(context) } }
    val actual = cierre ?: return
    val copiado = stringResource(R.string.cierres_copiado)
    Tarjeta(modifier, separacion = Espacio.s) {
        CabeceraSeccion(
            stringResource(titulo),
            subtitulo = stringResource(R.string.cierres_cuando, cuando(actual.hora), actual.informe.substringBefore('\n')),
        )
        Text(
            stringResource(ayuda),
            Modifier.padding(top = Espacio.xs),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Los botones de texto llevan su relleno: así su primera letra cae en el margen, con el resto.
        Row(Modifier.offset(x = (-8).dp), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            BotonTexto(onClick = { copiar(context, actual, copiado) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cierres_copiar))
            }
            BotonTexto(
                onClick = {
                    borrar(context)
                    cierre = null
                },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
            ) { Text(stringResource(R.string.cierres_borrar)) }
        }
    }
}

private fun copiar(context: Context, cierre: UltimoCierre, copiado: String) {
    RegistroCierres.copiar(context, cierre)
    // Desde Android 13 el propio sistema dice que se ha copiado.
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, copiado, Toast.LENGTH_SHORT).show()
}

/** `12 oct, 13:42` (`12 oct 2025, 13:42` si no es de este año), en hora de Madrid. */
private fun cuando(hora: Long): String {
    val momento = Instant.ofEpochMilli(hora).atZone(ZoneId.of("Europe/Madrid"))
    return Formato.fecha(momento.toLocalDate(), LocalDate.now(momento.zone)) + ", " + "%02d:%02d".format(momento.hour, momento.minute)
}
