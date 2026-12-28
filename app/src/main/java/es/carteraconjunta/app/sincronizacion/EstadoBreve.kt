package es.carteraconjunta.app.sincronizacion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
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
        /** A partir de cuánto sin sincronizar se dice «Sin sincronizar desde…», en ciruela. */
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

