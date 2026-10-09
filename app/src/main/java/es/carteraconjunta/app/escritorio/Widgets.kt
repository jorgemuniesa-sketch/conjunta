package es.carteraconjunta.app.escritorio

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import androidx.core.os.BundleCompat
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.core.pantallas.PestanaEntrada

/**
 * Lo común de los tres widgets: se pintan con las cifras de ahora al ponerse, cuando el escritorio lo pide y al cambiar
 * de tamaño. El cálculo va fuera del hilo principal ([ServicioEscritorio]); mientras tanto, el aviso del sistema espera
 * con `goAsync`. No tienen configuración: enseñan la vista elegida en la app, como el resto de la app.
 */
abstract class WidgetEscritorio internal constructor(internal val tipo: TipoWidget) : AppWidgetProvider() {

    override fun onUpdate(context: Context, gestor: AppWidgetManager, ids: IntArray) = pintar(context)

    override fun onAppWidgetOptionsChanged(context: Context, gestor: AppWidgetManager, id: Int, opciones: Bundle?) = pintar(context)

    override fun onEnabled(context: Context) {
        val app = context.applicationContext as? AppConjunta ?: return
        ProgramacionEscritorio.vigilar(app)
        TareasEscritorio.programarMedianoche(context)
    }

    override fun onDisabled(context: Context) {
        if (!Widgets.hay(context)) TareasEscritorio.cancelar(context)
    }

    private fun pintar(context: Context) {
        val app = context.applicationContext as? AppConjunta ?: return
        // Fuera de un aviso del sistema (en las pruebas) no hay nada que retener: goAsync da null.
        val retenido: PendingResult? = goAsync()
        app.escritorio.pedir(inmediato = true).invokeOnCompletion { retenido?.finish() }
    }
}

/** El widget «Este mes»: lo gastado en el mes frente a lo gastado el mes pasado a estas alturas. */
class WidgetEsteMes : WidgetEscritorio(TipoWidget.ESTE_MES)

/** El widget «Cuentas»: el saldo de cada cuenta de la vista, tal como lo da el banco, y su suma. */
class WidgetCuentas : WidgetEscritorio(TipoWidget.CUENTAS)

/** El widget «Cartera»: lo que vale la cartera y lo que ha hecho en la última sesión de la bolsa. */
class WidgetCartera : WidgetEscritorio(TipoWidget.CARTERA)

/** Piezas que comparten los widgets y su servicio. */
internal object Widgets {

    fun componente(context: Context, tipo: TipoWidget): ComponentName = ComponentName(
        context,
        when (tipo) {
            TipoWidget.ESTE_MES -> WidgetEsteMes::class.java
            TipoWidget.CUENTAS -> WidgetCuentas::class.java
            TipoWidget.CARTERA -> WidgetCartera::class.java
        },
    )

    /** Los widgets de la app que hay en el escritorio, por tipo. */
    fun ids(context: Context): Map<TipoWidget, IntArray> {
        val gestor = context.getSystemService(AppWidgetManager::class.java) ?: return emptyMap()
        return TipoWidget.entries.associateWith { gestor.getAppWidgetIds(componente(context, it)) ?: IntArray(0) }
    }

    /** Si hay en el escritorio algún widget de la app. */
    fun hay(context: Context): Boolean = ids(context).values.any { it.isNotEmpty() }

    /**
     * Los tamaños (dp) que puede tener el widget [id] en el escritorio. Desde Android 12, los que dice el escritorio; si
     * no los dice, o en Android 11, el de vertical (ancho mínimo y alto máximo) y el de horizontal (al revés). Vacío si
     * aún no se sabe.
     */
    fun tamanosDe(gestor: AppWidgetManager, id: Int): List<SizeF> {
        val opciones = gestor.getAppWidgetOptions(id) ?: return emptyList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val tamanos = BundleCompat.getParcelableArrayList(opciones, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            if (!tamanos.isNullOrEmpty()) return tamanos
        }
        val minAncho = opciones.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val maxAncho = opciones.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val minAlto = opciones.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val maxAlto = opciones.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        if (minAncho <= 0 || maxAlto <= 0) return emptyList()
        return listOf(SizeF(minAncho.toFloat(), maxAlto.toFloat()), SizeF(maxAncho.toFloat(), minAlto.toFloat()))
    }

    /** La pestaña que abre cada widget. */
    fun pestanaDe(tipo: TipoWidget): PestanaEntrada = when (tipo) {
        TipoWidget.ESTE_MES -> PestanaEntrada.MOVIMIENTOS
        TipoWidget.CUENTAS -> PestanaEntrada.INICIO
        TipoWidget.CARTERA -> PestanaEntrada.CARTERA
    }

    /**
     * Tocar el widget abre la app en su pestaña ([pestanaDe]), con su bloqueo de huella de siempre: si ya estaba
     * abierta, vuelve a ella y le llega el destino nuevo. Con [cuenta] (una fila del widget «Cuentas»), esa cuenta.
     * [codigo] distingue cada destino: dos con el mismo código se pisarían los extras.
     */
    fun alTocar(context: Context, tipo: TipoWidget, codigo: Int = tipo.ordinal, cuenta: String? = null): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(ACCION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(AperturaDesdeWidget.EXTRA_DESTINO, pestanaDe(tipo).id)
        if (cuenta != null) intent.putExtra(AperturaDesdeWidget.EXTRA_CUENTA, cuenta)
        return PendingIntent.getActivity(context, codigo, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Una acción propia, para que el sistema no confunda estos intents con el del icono de la app. */
    private const val ACCION = "es.carteraconjunta.app.escritorio.ABRIR"
}
