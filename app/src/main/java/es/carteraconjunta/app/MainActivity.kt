package es.carteraconjunta.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import es.carteraconjunta.app.ui.PantallaAjustes
import es.carteraconjunta.app.ui.PantallaBloqueo
import es.carteraconjunta.app.ui.PantallaInicio
import es.carteraconjunta.app.ui.PantallaPrimerArranque
import es.carteraconjunta.app.ui.TemaConjunta

class MainActivity : FragmentActivity() {

    private val app get() = application as AppConjunta
    private var bloqueada by mutableStateOf(true)
    private var sinBloqueoEnElMovil by mutableStateOf(false)
    private var autenticando = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TemaConjunta {
                var configurada by rememberSaveable { mutableStateOf(app.preferencias.configurada) }
                var enAjustes by rememberSaveable { mutableStateOf(false) }
                when {
                    bloqueada -> PantallaBloqueo(
                        sinBloqueoEnElMovil = sinBloqueoEnElMovil,
                        alDesbloquear = ::pedirDesbloqueo,
                        alAbrirSeguridad = { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                    )
                    !configurada -> PantallaPrimerArranque { yo, n1, n2 ->
                        app.preferencias.guardarPrimerArranque(yo, n1, n2)
                        configurada = true
                    }
                    enAjustes -> PantallaAjustes(
                        preferencias = app.preferencias,
                        secretos = app.secretos,
                        alVolver = { enAjustes = false },
                    )
                    else -> PantallaInicio(
                        version = BuildInfo.versionName(this),
                        nombre = app.preferencias.yo?.let(app.preferencias::nombre).orEmpty(),
                        alAbrirAjustes = { enAjustes = true },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.bloqueo.alVolver(SystemClock.elapsedRealtime())
        bloqueada = app.bloqueo.bloqueada
    }

    override fun onResume() {
        super.onResume()
        if (bloqueada) pedirDesbloqueo()
    }

    override fun onStop() {
        super.onStop()
        app.bloqueo.alSalir(SystemClock.elapsedRealtime())
    }

    private fun pedirDesbloqueo() {
        if (autenticando) return
        val permitidos = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        sinBloqueoEnElMovil = BiometricManager.from(this).canAuthenticate(permitidos) != BiometricManager.BIOMETRIC_SUCCESS
        if (sinBloqueoEnElMovil) return

        autenticando = true
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    autenticando = false
                    app.bloqueo.alDesbloquear()
                    bloqueada = false
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    autenticando = false
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.bloqueo_titulo))
                .setSubtitle(getString(R.string.bloqueo_subtitulo))
                .setAllowedAuthenticators(permitidos)
                .build(),
        )
    }
}
