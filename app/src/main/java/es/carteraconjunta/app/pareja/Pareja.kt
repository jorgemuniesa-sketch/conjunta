package es.carteraconjunta.app.pareja

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista

/*
 * Enganches del módulo de pareja con Inicio. Las firmas no se cambian: las usa `PantallaPanel`.
 */

/** Las aportaciones a la conjunta y los ajustes de este móvil con los que se reparten entre las dos personas. */
val AppConjunta.pareja: RepositorioPareja
    get() = servicio("pareja.repo") {
        val nombre = { persona: Persona -> preferencias.nombre(persona) }
        RepositorioPareja(db, PreferenciasPareja(this, nombre), nombre, ambito) { AppConjunta.hoyMadridFecha() }
    }

/**
 * Tarjeta «Cuenta conjunta» de Inicio: lo que ha puesto cada uno en la conjunta. Solo tiene sentido en las vistas
 * conjunta y total; en las demás, o si no hay cuenta conjunta, no pinta nada. [alAbrir] abre [PantallaConjunta].
 */
@Composable
fun TarjetaConjunta(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alAbrir: () -> Unit) {
    if (vista != Vista.CONJUNTA && vista != Vista.TOTAL) return
    // Mientras no se sabe si hay cuenta conjunta no se pinta nada: ni ceros ni un hueco que luego desaparezca.
    val resumen by app.pareja.resumen.collectAsStateWithLifecycle()
    val listo = resumen?.takeIf { it.hayConjunta } ?: return
    TarjetaAportaciones(listo, { app.preferencias.nombre(it) }, modifier, alAbrir)
}

/** Pantalla interior de Inicio con el detalle de las aportaciones a la conjunta. [alVolver] vuelve a Inicio. */
@Composable
fun PantallaConjunta(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    ContenidoConjunta(app, alVolver, modifier)
}
