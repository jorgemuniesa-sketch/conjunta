package es.carteraconjunta.app.ui.graficos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import java.time.LocalDate

/**
 * Lo que ha cambiado un saldo, un patrimonio o el valor de la cartera, dicho en una frase y en tinta: «Ha subido
 * 3.819,88 € desde el 23 jul 2026, con lo que ha entrado y salido de las cuentas.» No es una ganancia (lleva dentro las
 * nóminas, los gastos o lo aportado), así que no va en `ChipVariacion`, que es solo para la ganancia o la pérdida de
 * la cartera, ni lleva su verde o su rojo. [detalle] dice qué lleva dentro el cambio, sin punto final. El importe pasa
 * por `enPantalla()`: con los importes ocultos se tapa.
 */
@Composable
@ReadOnlyComposable
fun textoCambio(inicio: Dinero, fin: Dinero, desde: LocalDate, detalle: String? = null): String {
    val cambio = fin - inicio
    val cuando = Formato.fecha(desde)
    val base = when {
        cambio.centimos > 0 -> stringResource(R.string.diseno_cambio_sube, cambio.enPantalla(), cuando)
        cambio.centimos < 0 -> stringResource(R.string.diseno_cambio_baja, Dinero(-cambio.centimos).enPantalla(), cuando)
        else -> stringResource(R.string.diseno_cambio_igual, cuando)
    }
    return base + (detalle?.let { ", $it" } ?: "") + "."
}
