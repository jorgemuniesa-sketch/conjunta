package es.carteraconjunta.app.patrimonio

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.panel

/*
 * Enganches de «Vuestro patrimonio» con Inicio: el efectivo de todas las cuentas más la cartera, con su evolución, por
 * tipo o por cuenta. No dice de quién es nada: cada vista suma sus cuentas tal cual.
 */

/** El patrimonio de las cuatro vistas, con su evolución. */
val AppConjunta.patrimonio: RepositorioPatrimonio
    get() = servicio("patrimonio.repo") { RepositorioPatrimonio(db, panel.datos, ambito) { AppConjunta.hoyMadridFecha() } }

/**
 * Pantalla interior de Inicio con vuestro patrimonio, de la vista elegida en toda la app: lo de hoy, cómo ha ido el
 * último año y en qué está, por tipo (efectivo y cartera) o por cuenta. [alVolver] vuelve a Inicio. Se abre tocando la
 * tarjeta del patrimonio.
 */
@Composable
fun PantallaPatrimonio(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    ContenidoPatrimonio(app, alVolver, modifier)
}
