package es.carteraconjunta.app.ui.componentes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import es.carteraconjunta.core.Dinero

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
