package es.carteraconjunta.tester.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import es.carteraconjunta.tester.android.EstadoTester

/** La única actividad: inicio, clave, permiso y resultado, con una navegación mínima. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TemaTester {
                var ruta by rememberSaveable { mutableStateOf(RUTA_INICIO) }
                BackHandler(enabled = ruta != RUTA_INICIO) { ruta = RUTA_INICIO }
                when {
                    ruta == RUTA_CLAVE -> PantallaClave(alVolver = { ruta = RUTA_INICIO })
                    ruta == RUTA_PERMISO -> PantallaPermiso(alVolver = { ruta = RUTA_INICIO })
                    ruta.startsWith(RUTA_RESULTADO) -> PantallaResultado(
                        fecha = ruta.removePrefix(RUTA_RESULTADO).toLongOrNull() ?: 0,
                        alVolver = { ruta = RUTA_INICIO },
                    )
                    else -> PantallaInicio(alIr = { ruta = it })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        EstadoTester.visible = true
    }

    override fun onPause() {
        EstadoTester.visible = false
        super.onPause()
    }

    companion object {
        const val RUTA_INICIO = "inicio"
        const val RUTA_CLAVE = "clave"
        const val RUTA_PERMISO = "permiso"
        const val RUTA_RESULTADO = "resultado:"
    }
}
