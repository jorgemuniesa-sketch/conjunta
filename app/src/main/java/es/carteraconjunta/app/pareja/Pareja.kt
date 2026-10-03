package es.carteraconjunta.app.pareja

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.modelo.Vista

/*
 * Enganches del módulo de pareja con Inicio. Las firmas no se cambian: las usa `PantallaPanel`.
 */

/**
 * Tarjeta «Cuenta conjunta» de Inicio: lo que ha puesto cada uno en la conjunta. Solo tiene sentido en las vistas
 * conjunta y total; en las demás, o si no hay cuenta conjunta, no pinta nada. [alAbrir] abre [PantallaConjunta].
 */
@Composable
fun TarjetaConjunta(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alAbrir: () -> Unit) {
}

/** Pantalla interior de Inicio con el detalle de las aportaciones a la conjunta. [alVolver] vuelve a Inicio. */
@Composable
fun PantallaConjunta(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
}
