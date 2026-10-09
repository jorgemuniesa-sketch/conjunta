package es.carteraconjunta.app.pareja

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pareja.ResumenPareja

/*
 * Enganches del módulo de pareja con Inicio. Las firmas no se cambian: las usa `PantallaPanel`.
 */

/** Lo que entra, sale y queda en la conjunta, y lo que la pareja dice para saber de dónde viene el dinero. */
val AppConjunta.pareja: RepositorioPareja
    get() = servicio("pareja.repo") {
        val nombre = { persona: Persona -> preferencias.nombre(persona) }
        RepositorioPareja(db, AcuerdosPareja(db, ambito, { preferencias.origen }, ::ahora, nombre), nombre, ambito) { AppConjunta.hoyMadridFecha() }
    }

/**
 * El resumen que pinta la tarjeta, o null mientras se calcula. Quien pinta Inicio lo recuerda antes de enseñar nada,
 * para que la tarjeta salga con todo lo demás.
 */
@Composable
fun recordarConjuntaDeInicio(app: AppConjunta): State<ResumenPareja?> = app.pareja.resumen.collectAsStateWithLifecycle()

/**
 * Tarjeta «Cuenta conjunta» de Inicio: lo que ha entrado, salido y quedado este mes en la cuenta común. Solo tiene
 * sentido en las vistas conjunta y total; en las demás, o si no hay cuenta conjunta, no pinta nada. [alAbrir] abre
 * [PantallaConjunta].
 */
@Composable
fun TarjetaConjunta(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alAbrir: () -> Unit) {
    if (vista != Vista.CONJUNTA && vista != Vista.TOTAL) return
    // Mientras no se sabe si hay cuenta conjunta no se pinta nada: ni ceros ni un hueco que luego desaparezca.
    val resumen by recordarConjuntaDeInicio(app)
    val listo = resumen?.takeIf { it.hayConjunta } ?: return
    TarjetaAportaciones(listo, modifier, alAbrir)
}

/**
 * Pantalla interior de Inicio con la cuenta conjunta: lo que entra (y de dónde viene), lo que sale (por categoría) y lo
 * que queda, mes a mes, y las entradas una a una. [alVolver] vuelve a Inicio.
 */
@Composable
fun PantallaConjunta(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    ContenidoConjunta(app, alVolver, modifier)
}
