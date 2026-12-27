package es.carteraconjunta.app.avisos

import android.content.Intent
import es.carteraconjunta.app.ui.SeccionAjustes
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.pantallas.PestanaEntrada
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Adónde lleva tocar un aviso: a donde se arregla o se mira lo que dice. */
internal sealed interface DestinoAviso {
    /** La app, donde estuviera: como abrirla desde su icono. */
    data object App : DestinoAviso
    data class Pestana(val pestana: PestanaEntrada) : DestinoAviso
    data class Cuenta(val id: String) : DestinoAviso
    data class Ajuste(val seccion: SeccionAjustes) : DestinoAviso
    data class Cuadrar(val persona: Persona) : DestinoAviso

    companion object {
        /** El de una notificación, que junta los [avisos] vigentes de su [tipo]. */
        fun de(tipo: TipoAviso, avisos: List<Aviso>): DestinoAviso = when (tipo) {
            // Con una sola cuenta que arreglar aquí, a ella, que es donde está «Reconectar»; con varias, a la lista.
            TipoAviso.PERMISO, TipoAviso.CUENTA -> avisos.mapNotNull { it.idCuenta }.distinct().singleOrNull()?.let(::Cuenta) ?: Ajuste(SeccionAjustes.CUENTAS)
            TipoAviso.LECTURAS -> Ajuste(SeccionAjustes.CUENTAS)
            TipoAviso.SINCRONIZAR -> Ajuste(SeccionAjustes.SINCRONIZAR)
            TipoAviso.NOTIFICACIONES -> Ajuste(SeccionAjustes.NOTIFICACIONES)
            TipoAviso.CUADRAR -> avisos.filterIsInstance<Aviso.CarteraPorCuadrar>().firstOrNull()?.let { Cuadrar(it.persona) } ?: App
            TipoAviso.RESUMEN -> Pestana(PestanaEntrada.MOVIMIENTOS)
            TipoAviso.PRUEBA -> App
        }
    }
}

/**
 * Lo que pide abrir un aviso tocado y no es una pestaña ni una cuenta (de eso se encargan los extras de los widgets,
 * `AperturaDesdeWidget`): la pantalla de cuadrar de la persona del móvil o una pantalla de Ajustes. Lo recoge `MainActivity`
 * y, tras la huella, lo atienden `PantallaCartera` ([cuadre]) y `PantallaPrincipal` ([ajuste]).
 */
object AperturaDesdeAviso {

    internal const val EXTRA_CUADRAR = "es.carteraconjunta.app.avisos.CUADRAR"
    internal const val EXTRA_AJUSTE = "es.carteraconjunta.app.avisos.AJUSTE"

    private val pedido = MutableStateFlow<Persona?>(null)
    private val pedida = MutableStateFlow<SeccionAjustes?>(null)

    /** La persona cuya pantalla de cuadrar pidió abrir el último aviso tocado, aún sin atender. */
    val cuadre: StateFlow<Persona?> = pedido.asStateFlow()

    /** La pantalla de Ajustes que pidió abrir el último aviso tocado, aún sin atender. */
    val ajuste: StateFlow<SeccionAjustes?> = pedida.asStateFlow()

    /** Apunta lo que pide [intent] si viene de un aviso; si no, no hace nada. */
    fun recoger(intent: Intent?) {
        intent?.getStringExtra(EXTRA_CUADRAR)?.let { id -> Persona.entries.firstOrNull { it.id == id } }?.let { pedido.value = it }
        intent?.getStringExtra(EXTRA_AJUSTE)?.let { id -> SeccionAjustes.entries.firstOrNull { it.name == id } }?.let { pedida.value = it }
    }

    fun atendido() {
        pedido.value = null
    }

    fun ajusteAtendido() {
        pedida.value = null
    }
}
