package es.carteraconjunta.app.ui.componentes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import java.math.BigDecimal

/**
 * true si la persona ha pedido ocultar los importes (para abrir la app delante de otros). Lo decide quien pinta la
 * pestaña; las tarjetas solo lo leen a través de [enPantalla] e [importeEnPantalla].
 */
val LocalImportesOcultos = compositionLocalOf { false }

/** Lo que se pinta en lugar de un importe oculto. */
const val IMPORTE_OCULTO = "••••"

/** El importe como se enseña en una tarjeta: formateado, o [IMPORTE_OCULTO] si están ocultos. */
@Composable
@ReadOnlyComposable
fun Dinero.enPantalla(): String = importeEnPantalla(formatear())

/** Un texto con importes ya formateado (con signo, con porcentaje…), o [IMPORTE_OCULTO] si están ocultos. */
@Composable
@ReadOnlyComposable
fun importeEnPantalla(texto: String): String = if (LocalImportesOcultos.current) IMPORTE_OCULTO else texto

/**
 * Una variación como se enseña en una tarjeta: `+1.234,56 € · +5,2 %`. Con los importes ocultos se queda el
 * porcentaje, que no delata ninguna cifra, o [IMPORTE_OCULTO] si no lo hay.
 */
@Composable
@ReadOnlyComposable
fun variacionEnPantalla(importe: Dinero, porcentaje: BigDecimal?): String =
    textoVariacion(importe, porcentaje, LocalImportesOcultos.current)

/** Lo mismo que [variacionEnPantalla] para quien ya sabe si los importes están [ocultos] (fuera de una función que pinta). */
fun textoVariacion(importe: Dinero, porcentaje: BigDecimal?, ocultos: Boolean): String = when {
    !ocultos -> textoVariacion(importe, porcentaje)
    porcentaje == null -> IMPORTE_OCULTO
    else -> (if (porcentaje.signum() > 0) "+" else "") + Formato.porcentaje(porcentaje)
}
