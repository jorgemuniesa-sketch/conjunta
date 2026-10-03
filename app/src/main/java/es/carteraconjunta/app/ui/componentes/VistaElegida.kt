package es.carteraconjunta.app.ui.componentes

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.modelo.Vista

/**
 * La vista elegida, la misma en toda la app y recordada en este móvil (ver `Preferencias.vista`). Todos los selectores
 * de vista pintan esta y la cambian con `app.preferencias.elegirVista`: al cambiarla en una pantalla cambia en todas.
 */
@Composable
fun vistaElegida(app: AppConjunta): Vista = app.preferencias.vista.collectAsStateWithLifecycle().value
