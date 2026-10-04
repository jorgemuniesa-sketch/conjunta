package es.carteraconjunta.app.cartera

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado

/*
 * «Cómo va la bolsa»: lo que han hecho los ETF de la cartera de la vista, sin contar lo aportado (ver *Cómo va la
 * bolsa* en docs/PLAN.md). Las cuentas son de core ([es.carteraconjunta.core.inversiones.Mercado]) y llegan ya hechas
 * en el estado de cada pestaña; aquí solo se pintan. Las firmas no se cambian: las usan `PantallaCartera` y
 * `PantallaPanel`.
 */

/**
 * La tarjeta de la pestaña Cartera: el periodo que se elige, lo que ha hecho el mercado con la cartera en euros y en
 * tanto por ciento, la línea del periodo y una fila por ETF. Sin nada que contar ([CarteraDeVista.mercado] vacío) no
 * pinta nada.
 */
@Composable
internal fun ComoVaLaBolsa(cartera: CarteraDeVista, nombreVista: String, modifier: Modifier = Modifier) {
}

/**
 * La tarjeta de Inicio: de un vistazo, el último día, el mes y el año. [alAbrir] lleva a la pestaña Cartera. Sin nada
 * que contar no pinta nada.
 */
@Composable
internal fun TarjetaMercado(mercado: Map<PeriodoMercado, MercadoDePeriodo>, modifier: Modifier = Modifier, alAbrir: (() -> Unit)? = null) {
}
