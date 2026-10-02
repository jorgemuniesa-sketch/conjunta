package es.carteraconjunta.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import es.carteraconjunta.app.ui.PantallaInicio
import es.carteraconjunta.app.ui.TemaConjunta

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TemaConjunta {
                PantallaInicio(version = BuildInfo.versionName(this))
            }
        }
    }
}
