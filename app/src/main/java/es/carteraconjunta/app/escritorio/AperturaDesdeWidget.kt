package es.carteraconjunta.app.escritorio

import android.content.Intent
import es.carteraconjunta.core.pantallas.PestanaEntrada
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Adónde lleva tocar un widget: una pestaña y, en el widget «Cuentas», a veces una cuenta concreta. */
data class DestinoWidget(val pestana: PestanaEntrada, val cuenta: String? = null)

/**
 * Lo que un widget ha pedido abrir. Tocar un widget abre `MainActivity` con su bloqueo de siempre y unos extras que dicen
 * adónde ir; la app los recoge aquí y la pantalla principal va a esa pestaña cuando se puede ver (tras la huella).
 *
 * Enganche (del integrador):
 * - `MainActivity.onCreate` y `onNewIntent`: `AperturaDesdeWidget.recoger(intent)`.
 * - `PantallaPrincipal`: recoger [pedida]; si no es null, ir a su pestaña (y, con `cuenta`, abrir esa cuenta como lo hace
 *   la tarjeta de cuentas de Inicio) y llamar a [atendida].
 */
object AperturaDesdeWidget {

    internal const val EXTRA_DESTINO = "es.carteraconjunta.app.escritorio.DESTINO"
    internal const val EXTRA_CUENTA = "es.carteraconjunta.app.escritorio.CUENTA"

    private val destino = MutableStateFlow<DestinoWidget?>(null)

    /** Lo pedido por el último widget tocado y aún sin atender. */
    val pedida: StateFlow<DestinoWidget?> = destino.asStateFlow()

    /** Apunta lo que pide [intent] si viene de un widget; si no, no hace nada. Devuelve lo apuntado. */
    fun recoger(intent: Intent?): DestinoWidget? {
        val leido = leer(intent) ?: return null
        destino.value = leido
        return leido
    }

    /** Ya se ha ido adonde pedía el widget. */
    fun atendida() {
        destino.value = null
    }

    /** Lo que pide [intent], sin apuntarlo; null si no viene de un widget o pide algo que esta versión no conoce. */
    fun leer(intent: Intent?): DestinoWidget? {
        val id = intent?.getStringExtra(EXTRA_DESTINO) ?: return null
        val pestana = PestanaEntrada.entries.firstOrNull { it.id == id } ?: return null
        return DestinoWidget(pestana, intent.getStringExtra(EXTRA_CUENTA)?.takeIf { it.isNotBlank() })
    }
}
