package es.carteraconjunta.app.objetivos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn

/*
 * Enganches del módulo de objetivos con Inicio. Las firmas no se cambian: las usa `PantallaPanel`.
 */

/**
 * Si ya se sabe cómo van los objetivos. Quien pinta Inicio lo espera antes de enseñar nada, para que la tarjeta salga
 * con todo lo demás y no con su «Cargando…». Solo mira el primer cálculo: después la tarjeta lleva el suyo.
 */
@Composable
fun objetivosDeInicioListos(app: AppConjunta): Boolean {
    val repo = app.objetivos
    val calculo = LocalCalculo.current
    return produceState(repo.ultimo != null, repo, calculo) {
        if (!value) {
            repo.estado().flowOn(calculo).first()
            value = true
        }
    }.value
}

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
