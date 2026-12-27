package es.carteraconjunta.app.pareja

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.pareja.CifrasPeriodo
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * Piezas que comparten la tarjeta de Inicio y la pantalla de la cuenta conjunta: la barra de una parte, la baldosa de
 * una cifra, el signo y su color, y el tanto por ciento de una parte.
 */

/** Lo que ha entrado en [cifras] desde vuestras cuentas: los traspasos. El resto de lo que entra llega de fuera. */
internal fun entraDeVuestrasCuentas(cifras: CifrasPeriodo): Dinero = cifras.entradasPorCategoria[Categoria.TRASPASO] ?: Dinero.CERO

/**
 * De lo que entra, cuánto son traspasos de vuestras cuentas y cuánto llega de fuera, en una frase en tinta secundaria.
 * Es lo que explica que la conjunta no dé lo mismo que «Este mes», que no cuenta los traspasos. Sin traspasos no dice
 * nada: todo llega de fuera.
 */
@Composable
internal fun DesgloseEntra(cifras: CifrasPeriodo, modifier: Modifier = Modifier) {
    val traspasos = entraDeVuestrasCuentas(cifras)
    if (traspasos.centimos <= 0) return
    Text(
        stringResource(R.string.pareja_entra_desglose, traspasos.enPantalla(), (cifras.entra - traspasos).enPantalla()),
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Con el signo delante si es positivo: `+406,83 €`, `-12,00 €`, `0,00 €`. */
internal fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()

/** Lo que entra y lo que sale de la cuenta va en tinta: lo dice el signo. */
@Composable
@ReadOnlyComposable
internal fun colorDeSigno(@Suppress("UNUSED_PARAMETER") importe: Dinero): Color = MaterialTheme.colorScheme.onSurface

/** El tanto por ciento que es [parte] de [total], con un decimal; cero si no hay total. No es dinero: es una proporción. */
internal fun porcentaje(parte: Dinero, total: Dinero): BigDecimal =
    if (total.centimos <= 0) {
        BigDecimal.ZERO
    } else {
        BigDecimal(parte.centimos).multiply(BigDecimal(100)).divide(BigDecimal(total.centimos), 1, RoundingMode.HALF_UP)
    }
