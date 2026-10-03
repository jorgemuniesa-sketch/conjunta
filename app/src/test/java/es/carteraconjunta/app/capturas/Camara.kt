package es.carteraconjunta.app.capturas

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.window.DialogWindowProvider
import org.robolectric.Shadows.shadowOf
import java.io.File

/**
 * Hace la foto de lo que se vería en el móvil: la ventana de la actividad y, encima, los diálogos abiertos (cada uno
 * es otra ventana), con el fondo oscurecido y el diálogo centrado como los pone Android. Robolectric pinta cada
 * ventana con los gráficos nativos (`robolectric.pixelCopyRenderMode=hardware`).
 */
internal object Camara {

    /** Hay que pedirlo antes de la primera foto: sin esto Robolectric pinta con el lienzo antiguo, sin sombras ni capas. */
    fun preparar() {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
    }

    fun foto(actividad: Activity): Bitmap {
        val principal = actividad.window.decorView
        val foto = copiar(actividad.window, principal.width, principal.height)
        val lienzo = Canvas(foto)
        WindowInspector.getGlobalWindowViews().forEach { raiz ->
            if (raiz === principal || raiz.width == 0 || raiz.height == 0) return@forEach
            val dialogo = buscar(raiz) { it is DialogWindowProvider } ?: return@forEach
            val ventana = (dialogo as DialogWindowProvider).window
            val entera = copiar(ventana, raiz.width, raiz.height)
            // De la ventana del diálogo solo interesa lo que ocupa su contenido.
            val sitio = IntArray(2).also { dialogo.getLocationInWindow(it) }
            val marco = Rect(sitio[0], sitio[1], sitio[0] + dialogo.width, sitio[1] + dialogo.height)
            if (!marco.intersect(0, 0, entera.width, entera.height)) return@forEach
            val recorte = Bitmap.createBitmap(entera, marco.left, marco.top, marco.width(), marco.height())
            val atributos = ventana.attributes
            if (atributos.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                lienzo.drawColor(Color.argb((atributos.dimAmount * 255).toInt(), 0, 0, 0))
            }
            lienzo.drawBitmap(recorte, (foto.width - recorte.width) / 2f, (foto.height - recorte.height) / 2f, null)
        }
        return foto
    }

    fun guardar(foto: Bitmap, archivo: File) {
        archivo.parentFile?.mkdirs()
        archivo.outputStream().use { foto.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun copiar(ventana: Window, ancho: Int, alto: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        var resultado = -1
        PixelCopy.request(ventana, bitmap, { resultado = it }, Handler(Looper.getMainLooper()))
        shadowOf(Looper.getMainLooper()).idle()
        check(resultado == PixelCopy.SUCCESS) { "No se pudo copiar la ventana: $resultado" }
        return bitmap
    }

    private fun buscar(vista: View, condicion: (View) -> Boolean): View? {
        if (condicion(vista)) return vista
        if (vista is ViewGroup) {
            for (i in 0 until vista.childCount) buscar(vista.getChildAt(i), condicion)?.let { return it }
        }
        return null
    }
}
