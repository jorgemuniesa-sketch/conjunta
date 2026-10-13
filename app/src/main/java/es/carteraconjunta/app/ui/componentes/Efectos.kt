package es.carteraconjunta.app.ui.componentes

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Hace [accion] cada vez que la pantalla vuelve a primer plano (y al entrar): lo que hace falta para mirar de nuevo un
 * ajuste del sistema que la persona ha podido cambiar fuera de la app (un permiso, las notificaciones, la batería).
 *
 * Es lo mismo que `LifecycleResumeEffect`, pero el observador se pone y se quita siempre en el hilo principal, que es
 * donde lo exige el ciclo de vida de Android. `LifecycleResumeEffect` lo quitaba en el hilo en que se deshacía la
 * composición y, alguna vez, eso no era el principal: la prueba de humo (`EstabilidadTest`) fallaba en CI con «Method
 * removeObserver must be called on the main thread».
 */
@Composable
fun AlVolverALaPantalla(accion: () -> Unit) {
    val dueno = LocalLifecycleOwner.current
    val ultima by rememberUpdatedState(accion)
    DisposableEffect(dueno) {
        val observador = LifecycleEventObserver { _, evento -> if (evento == Lifecycle.Event.ON_RESUME) ultima() }
        enHiloPrincipal { dueno.lifecycle.addObserver(observador) }
        onDispose { enHiloPrincipal { dueno.lifecycle.removeObserver(observador) } }
    }
}

/** [bloque] ahora si ya se está en el hilo principal; si no, en cuanto el hilo principal pueda. */
private fun enHiloPrincipal(bloque: () -> Unit) {
    val principal = Looper.getMainLooper()
    if (Looper.myLooper() == principal) bloque() else Handler(principal).post(bloque)
}
