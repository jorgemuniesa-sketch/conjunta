package es.carteraconjunta.app.destacados

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.modelo.Vista

/*
 * Enganches del módulo de destacados con Inicio. Las firmas no se cambian: las usa `PantallaPanel`.
 */

/**
 * Tarjeta «Destacado» de Inicio: lo más importante del mes de [vista] dicho en una frase cada cosa. Si no hay nada
 * que destacar, no pinta nada.
 */
@Composable
fun TarjetaDestacados(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alAbrirMovimientos: (() -> Unit)? = null) {
}

/**
 * Tarjeta «Próximos cargos» de Inicio: los recibos y suscripciones que quedan por llegar este mes en [vista] y el
 * saldo que quedará. Si no hay ninguno previsto, no pinta nada.
 */
@Composable
fun TarjetaProximosCargos(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier) {
}
