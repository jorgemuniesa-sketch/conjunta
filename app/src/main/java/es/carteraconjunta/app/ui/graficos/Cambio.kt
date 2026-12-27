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
 * 3.819,88 € desde el 23 jul, con lo que ha entrado y salido de las cuentas.» No es una ganancia (lleva dentro las
 * nóminas, los gastos o lo aportado), así que no va en `ChipVariacion`, que es solo para la ganancia o la pérdida de
 * la cartera, ni lleva su verde o su rojo. La fecha lleva el año solo si no es el de [hoy]. [detalle] dice qué lleva dentro el cambio, sin punto final. El importe pasa
 * por `enPantalla()`: con los importes ocultos se tapa.
 */
@Composable
@ReadOnlyComposable
fun textoCambio(inicio: Dinero, fin: Dinero, desde: LocalDate, hoy: LocalDate, detalle: String? = null): String {
    val cambio = fin - inicio
    val cuando = Formato.fecha(desde, hoy)
    val base = when {
        cambio.centimos > 0 -> stringResource(R.string.diseno_cambio_sube, cambio.enPantalla(), cuando)
        cambio.centimos < 0 -> stringResource(R.string.diseno_cambio_baja, Dinero(-cambio.centimos).enPantalla(), cuando)
        else -> stringResource(R.string.diseno_cambio_igual, cuando)
    }
    return base + (detalle?.let { ", $it" } ?: "") + "."
}

/**
 * Lo mismo dentro de un gráfico, donde las fechas del periodo ya van en su eje: «Ha subido 812,40 € en este periodo, con
 * lo que ha entrado y salido de las cuentas.» Con un día elegido ([hasta]), del primer día del periodo a ese: «Ha subido
 * 812,40 € del 24 jul al 15 sept, …», con el año en los dos extremos o en ninguno ([Formato.extremos]). Así el gráfico no
 * dice otro «desde el…» distinto del de la portada.
 */
@Composable
@ReadOnlyComposable
fun textoCambioEnPeriodo(inicio: Dinero, fin: Dinero, desde: LocalDate, hasta: LocalDate?, detalle: String? = null): String {
    val cambio = fin - inicio
    val cuanto = Dinero(kotlin.math.abs(cambio.centimos)).enPantalla()
    val base = if (hasta == null) {
        when {
            cambio.centimos > 0 -> stringResource(R.string.diseno_cambio_sube_periodo, cuanto)
            cambio.centimos < 0 -> stringResource(R.string.diseno_cambio_baja_periodo, cuanto)
            else -> stringResource(R.string.diseno_cambio_igual_periodo)
        }
    } else {
        val (de, a) = Formato.extremos(desde, hasta)
        when {
            cambio.centimos > 0 -> stringResource(R.string.diseno_cambio_sube_entre, cuanto, de, a)
            cambio.centimos < 0 -> stringResource(R.string.diseno_cambio_baja_entre, cuanto, de, a)
            else -> stringResource(R.string.diseno_cambio_igual_entre, de, a)
        }
    }
    return base + (detalle?.let { ", $it" } ?: "") + "."
}
