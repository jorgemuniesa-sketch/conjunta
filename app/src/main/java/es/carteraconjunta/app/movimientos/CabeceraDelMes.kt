package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.BotonRedondo
import java.time.YearMonth

/** El mes que se mira en Movimientos y lo que hacen sus botones: las flechas, elegir otro y buscar. */
data class MesEnCabecera(
    val mes: YearMonth,
    val mesActual: YearMonth,
    val alCambiar: (YearMonth) -> Unit,
    val alElegir: () -> Unit,
    val alBuscar: () -> Unit,
)

/**
 * Lo que Movimientos pone en la cabecera de la app en lugar de su nombre: el mes con sus flechas. Lo da `PantallaPrincipal`;
 * fuera de ella (una prueba de la pestaña suelta) no hay cabecera y la pestaña lo pinta dentro.
 *
 * Son datos y no un trozo de interfaz a propósito: la cabecera y la lista son composiciones distintas, y con un trozo de
 * interfaz la cabecera se quedaba con el mes de antes al bloquear y desbloquear la app. Un dato nuevo siempre se repinta.
 */
class CabeceraDelMes {
    /** null si no hay movimientos que mirar por meses: queda el nombre de la pestaña. */
    var mes by mutableStateOf<MesEnCabecera?>(null)
        internal set

    /** Si la pestaña ya ha dicho qué va en la cabecera; hasta entonces no se pone su nombre, que se vería un instante. */
    var dicha by mutableStateOf(false)
        internal set
}

val LocalCabeceraDelMes = staticCompositionLocalOf<CabeceraDelMes?> { null }

/** El mes con sus flechas y la lupa. Con la letra grande el mes cede el sitio que le falte a los botones de la derecha. */
@Composable
internal fun RowScope.MesYBuscar(en: MesEnCabecera) {
    Box(Modifier.weight(1f)) {
        NavegadorMes(
            mes = en.mes,
            mesActual = en.mesActual,
            alAnterior = { en.alCambiar(en.mes.minusMonths(1)) },
            alSiguiente = { en.alCambiar(en.mes.plusMonths(1)) },
            alElegir = en.alElegir,
        )
    }
    BotonRedondo(R.drawable.ic_buscar, stringResource(R.string.movimientos_buscar), alPulsar = en.alBuscar)
}
