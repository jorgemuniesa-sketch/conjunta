package es.carteraconjunta.app.ui.componentes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import kotlinx.coroutines.delay

/**
 * Cuánto hace de algo, dicho como lo diría una persona: sin segundos y sin fechas. Sin Android, para probarlo con JUnit;
 * el texto lo pone [textoHace].
 */
sealed interface Hace {
    /** Menos de un minuto (o un momento que el reloj de este móvil aún no ha alcanzado). */
    data object Ahora : Hace
    data class Minutos(val n: Int) : Hace
    data class Horas(val n: Int) : Hace

    /** Entre uno y dos días. */
    data object Ayer : Hace
    data class Dias(val n: Int) : Hace

    companion object {
        private const val MINUTO_MS = 60_000L
        private const val HORA_MS = 60 * MINUTO_MS
        private const val DIA_MS = 24 * HORA_MS

        /** Lo que hace de [cuandoMs] visto desde [ahoraMs], los dos en milisegundos. Siempre redondea hacia abajo. */
        fun entre(cuandoMs: Long, ahoraMs: Long): Hace {
            val pasado = ahoraMs - cuandoMs
            return when {
                pasado < MINUTO_MS -> Ahora
                pasado < HORA_MS -> Minutos((pasado / MINUTO_MS).toInt())
                pasado < DIA_MS -> Horas((pasado / HORA_MS).toInt())
                pasado < 2 * DIA_MS -> Ayer
                else -> Dias((pasado / DIA_MS).toInt())
            }
        }
    }
}

/** `ahora mismo`, `hace 35 min`, `hace 3 h`, `ayer` o `hace 12 días`. */
@Composable
fun textoHace(hace: Hace): String = when (hace) {
    Hace.Ahora -> stringResource(R.string.diseno_hace_nada)
    is Hace.Minutos -> stringResource(R.string.diseno_hace_min, hace.n)
    is Hace.Horas -> stringResource(R.string.diseno_hace_horas, hace.n)
    Hace.Ayer -> stringResource(R.string.diseno_ayer)
    is Hace.Dias -> pluralStringResource(R.plurals.diseno_hace_dias, hace.n, hace.n)
}

/**
 * La hora del móvil, que se vuelve a mirar cada minuto mientras la pantalla está a la vista: con ella, un «hace 35 min»
 * no se queda parado.
 */
@Composable
fun horaDeAhora(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) {
        delay(60_000)
        value = System.currentTimeMillis()
    }
}
