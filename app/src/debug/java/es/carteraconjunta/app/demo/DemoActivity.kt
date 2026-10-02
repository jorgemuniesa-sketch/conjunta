package es.carteraconjunta.app.demo

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.launch

/**
 * Solo en debug: guarda los datos de demostración de [DatosDemo] (todo inventado) y se cierra. Sirve para revisar el
 * diseño y los gráficos en el emulador sin bancos ni claves. No existe en la versión publicada.
 */
class DemoActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as AppConjunta
        app.ambito.launch {
            DatosDemo.cargar(app)
            runOnUiThread {
                Toast.makeText(app, "Datos de demostración cargados", Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }
}
