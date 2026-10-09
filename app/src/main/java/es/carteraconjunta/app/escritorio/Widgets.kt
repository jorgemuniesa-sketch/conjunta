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

/**
 * Lo común de los dos widgets: se pintan con las cifras de ahora al ponerse, al tocar su hora y al cambiar de tamaño,
 * y olvidan lo elegido al quitarse. El cálculo va fuera del hilo principal ([ServicioEscritorio]); mientras tanto, el
 * escritorio espera con `goAsync`.
 */
abstract class WidgetEscritorio internal constructor(internal val tipo: TipoWidget) : AppWidgetProvider() {

    override fun onUpdate(context: Context, gestor: AppWidgetManager, ids: IntArray) = pintar(context)

    override fun onAppWidgetOptionsChanged(context: Context, gestor: AppWidgetManager, id: Int, opciones: Bundle?) = pintar(context)

    override fun onDeleted(context: Context, ids: IntArray) = AjustesEscritorio(context).olvidar(ids)

    override fun onEnabled(context: Context) = TareasEscritorio.programar(context)

    override fun onDisabled(context: Context) {
        if (!Widgets.hay(context)) TareasEscritorio.cancelar(context)
    }

    private fun pintar(context: Context) {
        val app = context.applicationContext as? AppConjunta ?: return
        // Fuera de un aviso del sistema (en las pruebas) no hay nada que retener: goAsync da null.
        val retenido: PendingResult? = goAsync()
        app.escritorio.pedir().invokeOnCompletion { retenido?.finish() }
    }
}

/** El widget «Este mes»: lo gastado, lo ingresado y el ahorro del mes de una vista, con su presupuesto. */
class WidgetEsteMes : WidgetEscritorio(TipoWidget.ESTE_MES)

/** El widget «Patrimonio»: el patrimonio de una vista, lo que ha cambiado este mes y su reparto. */
class WidgetPatrimonio : WidgetEscritorio(TipoWidget.PATRIMONIO)

/** Piezas que comparten los widgets, su servicio y su pantalla de configuración. */
internal object Widgets {

    /**
     * Extra con el que el widget abre la app: `movimientos` o `inicio`, por si la app quiere ir directa a esa pestaña.
     * La app se abre como desde su icono, con su bloqueo de siempre.
     */
    const val EXTRA_DESTINO = "es.carteraconjunta.app.escritorio.DESTINO"

    fun componente(context: Context, tipo: TipoWidget): ComponentName = ComponentName(
        context,
        when (tipo) {
            TipoWidget.ESTE_MES -> WidgetEsteMes::class.java
            TipoWidget.PATRIMONIO -> WidgetPatrimonio::class.java
        },
    )

    /** De qué tipo es el widget [id]; null si no es de esta app. */
    fun tipoDe(context: Context, id: Int): TipoWidget? {
        val proveedor = context.getSystemService(AppWidgetManager::class.java)?.getAppWidgetInfo(id)?.provider ?: return null
        return TipoWidget.entries.firstOrNull { componente(context, it) == proveedor }
    }

    /** Si hay en el escritorio algún widget de la app. */
    fun hay(context: Context): Boolean {
        val gestor = context.getSystemService(AppWidgetManager::class.java) ?: return false
        return TipoWidget.entries.any { gestor.getAppWidgetIds(componente(context, it))?.isNotEmpty() == true }
    }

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

    /** Tocar el widget abre la app como su icono: trae la que ya estaba abierta, con su bloqueo de huella de siempre. */
    fun alTocar(context: Context, id: Int, tipo: TipoWidget): PendingIntent {
        val destino = when (tipo) {
            TipoWidget.ESTE_MES -> "movimientos"
            TipoWidget.PATRIMONIO -> "inicio"
        }
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            .putExtra(EXTRA_DESTINO, destino)
        return PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
