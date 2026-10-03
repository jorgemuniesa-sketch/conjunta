package es.carteraconjunta.app.objetivos

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.modelo.Vista

/*
 * Enganches del módulo de objetivos con Inicio. Las firmas no se cambian: las usa `PantallaPanel`.
 */

/**
 * Tarjeta «Objetivos» de Inicio: el progreso de cada objetivo de ahorro que toca a [vista]. Sin objetivos, invita a
 * crear el primero. [alAbrir] abre [PantallaObjetivos].
 */
@Composable
fun TarjetaObjetivos(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alAbrir: () -> Unit) =
    ObjetivosEnInicio(app, vista, modifier, alAbrir)

/** Pantalla interior de Inicio para ver, crear, editar y borrar objetivos. [alVolver] vuelve a Inicio. */
@Composable
fun PantallaObjetivos(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) =
    PantallaDeObjetivos(app, alVolver, modifier)
