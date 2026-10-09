package es.carteraconjunta.app.cartera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/*
 * El día de hoy para las pantallas que valoran la cartera. Una pantalla que se queda abierta de un día para otro (la app
 * en segundo plano toda la noche) no puede seguir valorando con el día de ayer: dejaría fuera las compras y los cuadres
 * de hoy, y el otro móvil, abierto hoy, daría otras cifras con los mismos datos.
 */

/**
 * El día de [zona] en cada momento: el de ahora al empezar y el nuevo justo después de cada medianoche. [ahora] y
 * [esperar] se cambian en las pruebas.
 */
internal fun diasDeHoy(
    zona: ZoneId = AppConjunta.MADRID,
    ahora: () -> ZonedDateTime = { ZonedDateTime.now(zona) },
    esperar: suspend (Duration) -> Unit = { delay(it.toMillis()) },
): Flow<LocalDate> = flow {
    while (true) {
        val momento = ahora().withZoneSameInstant(zona)
        emit(momento.toLocalDate())
        val manana = momento.toLocalDate().plusDays(1).atStartOfDay(zona)
        // Un segundo de margen, para despertar ya en el día nuevo aunque el reloj vaya justo.
        esperar(Duration.between(momento, manana).plusSeconds(1))
    }
}.distinctUntilChanged()

/**
 * El día de hoy en Madrid, que cambia solo a medianoche y se vuelve a leer al volver a la app (el flujo se para con la
 * pantalla en segundo plano y empieza de nuevo al volver).
 */
@Composable
internal fun recordarHoy(): State<LocalDate> {
    val dias = remember { diasDeHoy() }
    return dias.collectAsStateWithLifecycle(AppConjunta.hoyMadridFecha())
}
