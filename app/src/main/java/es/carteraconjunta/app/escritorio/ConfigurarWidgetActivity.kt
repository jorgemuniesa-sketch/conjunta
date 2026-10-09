package es.carteraconjunta.app.escritorio

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.EsquemaClaro
import es.carteraconjunta.app.ui.EsquemaOscuro
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esTemaOscuro

/**
 * La pantalla que abre el escritorio al poner un widget (y, desde Android 12, al cambiarlo): qué vista enseña y si tapa
 * los importes, con la vista previa del widget tal como va a quedar. Si se sale sin guardar, el widget no se pone.
 *
 * Enseña las cifras del widget, igual que el propio widget en el escritorio, y nada más: no deja capturas
 * (`FLAG_SECURE`) y solo se abre para un widget de esta app.
 */
class ConfigurarWidgetActivity : ComponentActivity() {

    private val app get() = application as AppConjunta

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val id = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Salir sin guardar deja el widget sin poner.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val tipo = if (id == AppWidgetManager.INVALID_APPWIDGET_ID) null else Widgets.tipoDe(this, id)
        if (tipo == null) {
            finish()
            return
        }
        val ajustes = AjustesEscritorio(this)
        val inicial = EleccionWidget(ajustes.vista(id) ?: app.preferencias.vista.value, ajustes.ocultos(id))
        val nuevo = !ajustes.elegido(id)
        // El tamaño que ya tiene en el escritorio (al cambiarlo) o, al ponerlo, el de fábrica.
        val tamano = getSystemService(AppWidgetManager::class.java)?.let { Widgets.tamanosDe(it, id) }?.firstOrNull()
            ?: PintorEscritorio.porDefecto(tipo)

        enableEdgeToEdge()
        setContent {
            val modo by app.preferencias.tema.collectAsStateWithLifecycle()
            val oscuro = esTemaOscuro(modo)
            DisposableEffect(oscuro) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { oscuro },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { oscuro },
                )
                window.setBackgroundDrawable((if (oscuro) EsquemaOscuro else EsquemaClaro).background.toArgb().toDrawable())
                onDispose { }
            }
            TemaConjunta(modo = modo) {
                PantallaConfigurarWidget(
                    app = app,
                    tipo = tipo,
                    inicial = inicial,
                    nuevo = nuevo,
                    tamano = tamano,
                    alGuardar = { eleccion ->
                        ajustes.guardar(id, eleccion.vista, eleccion.ocultos)
                        app.escritorio.pedir()
                        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                        finish()
                    },
                )
            }
        }
    }
}
