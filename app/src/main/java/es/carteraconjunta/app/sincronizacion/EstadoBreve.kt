package es.carteraconjunta.app.sincronizacion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lo que dice la línea breve de la sincronización. Sin Android, para probarlo con JUnit; el texto lo pone
 * [EstadoSincronizacionBreve].
 */
sealed interface SincronizacionBreve {
    /** Sin emparejar: no hay nada que decir (los primeros pasos ya lo piden). */
    data object Nada : SincronizacionBreve

    /** Emparejado, pero aún no se ha pasado nada con el otro móvil. */
    data object Nunca : SincronizacionBreve

    /** La última sincronización que fue bien, por [via], en [cuando]: reciente. */
    data class AlDia(val via: Via, val cuando: Long) : SincronizacionBreve

    /** Sin sincronizar desde [desde], hace más de [SincronizacionBreve.ATRASADA_MS]. */
    data class Atrasada(val desde: Long) : SincronizacionBreve

    companion object {
        /** A partir de cuánto sin sincronizar se dice «Sin sincronizar desde…», en ámbar. */
        const val ATRASADA_MS = 24 * 60 * 60_000L

        /** La línea según lo último que fue bien por cada vía ([bienPor]; 0 si nunca). */
        fun de(emparejado: Boolean, bienPor: Map<Via, Long>, ahora: Long): SincronizacionBreve {
            if (!emparejado) return Nada
            val (via, cuando) = bienPor.maxByOrNull { it.value }?.toPair() ?: return Nunca
            return when {
                cuando <= 0 -> Nunca
                ahora - cuando > ATRASADA_MS -> Atrasada(cuando)
                else -> AlDia(via, cuando)
            }
        }
    }
}

/**
 * Cómo va la sincronización con el otro móvil ([SincronizacionBreve]), al día con lo que va pasando; null mientras se
 * lee (el almacén cifrado y las preferencias, fuera del hilo de la pantalla). La usan la línea breve de Inicio, la fila
 * de Ajustes y la cabecera de Ajustes > Sincronizar.
 */
@Composable
fun recordarSincronizacionBreve(app: AppConjunta): SincronizacionBreve? {
    val ultima by app.sincronizador.ultima.collectAsStateWithLifecycle()
    val emparejamientos by app.sincronizador.emparejamientos.collectAsStateWithLifecycle()
    val ahora by horaDeAhora()
    val datos by produceState<Pair<Boolean, Map<Via, Long>>?>(null, ultima, emparejamientos) {
        value = withContext(Dispatchers.IO) {
            val estado = EstadoSincronizacion(app)
            app.emparejado() to Via.entries.associateWith(estado::bienPor)
        }
    }
    val (emparejado, bienPor) = datos ?: return null
    return SincronizacionBreve.de(emparejado, bienPor, ahora)
}

/**
 * Por qué falló la última sincronización ([u]), en palabras y con lo que hay que hacer, para la fila de Ajustes: otra
 * versión de la app en el otro móvil (con su nombre, si lo dijo), la hora de un móvil o la conexión. null si fue bien o
 * si el motivo no tiene nada que decir más allá de que falló.
 */
@Composable
fun falloEnPalabras(u: UltimaSincronizacion?): String? {
    val fallo = u?.takeIf { !it.ok } ?: return null
    return when (fallo.motivo) {
        MotivoFallo.VERSION -> fallo.appOtro?.let { stringResource(R.string.sinc_ajustes_fallo_version_de, it) }
            ?: stringResource(R.string.sinc_ajustes_fallo_version)
        MotivoFallo.RELOJ -> stringResource(R.string.sinc_ajustes_fallo_reloj)
        MotivoFallo.CONEXION -> stringResource(R.string.sinc_ajustes_fallo_conexion)
        else -> null
    }
}

/**
 * Una línea con el estado de la sincronización con el otro móvil, para ponerla fuera de Ajustes (en Inicio, debajo de
 * la frescura de los datos, por ejemplo): «Sincronizado estando juntos hace 5 minutos», «Sincronizado en casa ayer a
 * las 20:10» o, si pasa de un día, «Sin sincronizar desde el 3 de octubre», en ámbar. Sin emparejar no pinta nada. Con
 * [alTocar] (por ejemplo, abrir Ajustes > Sincronizar) se puede tocar.
 */
@Composable
fun EstadoSincronizacionBreve(app: AppConjunta, modifier: Modifier = Modifier, alTocar: (() -> Unit)? = null) {
    val ahora by horaDeAhora()
    val breve = recordarSincronizacionBreve(app) ?: return
    val texto = when (breve) {
        SincronizacionBreve.Nada -> return
        SincronizacionBreve.Nunca -> stringResource(R.string.sinc_breve_nunca)
        is SincronizacionBreve.Atrasada -> stringResource(R.string.sinc_breve_desde, cuandoDicho(breve.desde, ahora))
        is SincronizacionBreve.AlDia -> stringResource(
            when (breve.via) {
                Via.NEARBY -> R.string.sinc_breve_juntos
                Via.WIFI -> R.string.sinc_breve_casa
            },
            cuandoDicho(breve.cuando, ahora),
        )
    }
    val color = if (breve is SincronizacionBreve.Atrasada) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .then(if (alTocar != null) Modifier.clickable(role = Role.Button, onClick = alTocar).heightIn(min = 48.dp) else Modifier)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Icon(painterResource(R.drawable.ic_sincronizar), contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Text(texto, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
