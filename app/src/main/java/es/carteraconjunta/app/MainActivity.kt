package es.carteraconjunta.app

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import es.carteraconjunta.app.escritorio.AperturaDesdeWidget
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.sincronizacion.PantallaTraerDelOtro
import es.carteraconjunta.app.sincronizacion.nearby
import es.carteraconjunta.app.ui.PapelClaro
import es.carteraconjunta.app.ui.PapelOscuro
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.PantallaBloqueo
import es.carteraconjunta.app.ui.PantallaPrimerArranque
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.PantallaQuienEs
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.componentes.Ventana
import es.carteraconjunta.app.ui.esTemaOscuro

class MainActivity : FragmentActivity() {

    private val app get() = application as AppConjunta
    private var bloqueada by mutableStateOf(true)
    private var sinBloqueoEnElMovil by mutableStateOf(false)
    private var autenticando = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AperturaDesdeWidget.recoger(intent)
        es.carteraconjunta.app.avisos.AperturaDesdeAviso.recoger(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Si se ha abierto tocando un widget, adónde lleva (la pantalla principal va ahí tras desbloquear).
        if (savedInstanceState == null) AperturaDesdeWidget.recoger(intent)
        // Y si se ha abierto tocando el aviso de cuadrar la cartera, la pantalla de cuadrar.
        if (savedInstanceState == null) es.carteraconjunta.app.avisos.AperturaDesdeAviso.recoger(intent)
        // La miniatura de "Recientes" no muestra saldos: se ve la app en blanco hasta desbloquearla. Android 11 y 12
        // no tienen esa opción: ahí se protege la ventana entera, que además impide las capturas de pantalla.
        if (Build.VERSION.SDK_INT >= 33) {
            setRecentsScreenshotEnabled(false)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        enableEdgeToEdge()
        setContent {
            // El tema es el elegido en Ajustes > Apariencia. Con uno fijo que no es el del móvil, los iconos de las
            // barras del sistema tienen que seguir al de la app para que se lean sobre su fondo.
            val modo by app.preferencias.tema.collectAsStateWithLifecycle()
            val oscuro = esTemaOscuro(modo)
            DisposableEffect(oscuro) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { oscuro },
                    navigationBarStyle = SystemBarStyle.auto(VELO_CLARO, VELO_OSCURO) { oscuro },
                )
                // Y el fondo de la ventana, que asoma un instante al girar el móvil o al abrir un diálogo del sistema.
                window.setBackgroundDrawable((if (oscuro) PapelOscuro else PapelClaro).toArgb().toDrawable())
                onDispose { }
            }
            TemaConjunta(modo = modo) {
                var configurada by rememberSaveable { mutableStateOf(app.preferencias.configurada) }
                var trayendolo by rememberSaveable { mutableStateOf(false) }
                val faltaQuien by app.preferencias.faltaQuien.collectAsStateWithLifecycle()
                val etapa = when {
                    bloqueada -> Etapa.BLOQUEO
                    faltaQuien -> Etapa.QUIEN
                    !configurada && trayendolo -> Etapa.TRAERLO
                    !configurada -> Etapa.PRIMER_ARRANQUE
                    else -> Etapa.APP
                }
                // Lo que se estaba haciendo en la app (la pantalla abierta, un formulario a medias) sigue ahí al desbloquearla.
                val guardado = rememberSaveableStateHolder()
                // De una etapa a otra (desbloquear, terminar el primer arranque, volver a bloquear), un fundido: la que
                // llega aparece despacio mientras la que se va se apaga deprisa (ver *Movimiento* en docs/DISENO.md).
                Ventana {
                    AnimatedContent(
                        targetState = etapa,
                        transitionSpec = {
                            fadeIn(tween(Movimiento.MEDIO, delayMillis = 60, easing = Movimiento.Llegada)) togetherWith
                                fadeOut(tween(Movimiento.CORTO, easing = Movimiento.Salida))
                        },
                        label = "etapa",
                    ) { actual ->
                        when (actual) {
                            Etapa.BLOQUEO -> PantallaBloqueo(
                                sinBloqueoEnElMovil = sinBloqueoEnElMovil,
                                estrenando = !configurada,
                                alDesbloquear = ::pedirDesbloqueo,
                                alAbrirSeguridad = { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                            )
                            Etapa.PRIMER_ARRANQUE -> PantallaPrimerArranque(alTraerlo = { trayendolo = true }) { yo, n1, n2 ->
                                app.preferencias.guardarPrimerArranque(yo, n1, n2)
                                app.sembrarNombres()
                                configurada = true
                            }
                            Etapa.TRAERLO -> PantallaTraerDelOtro(app, alVolver = { trayendolo = false })
                            Etapa.QUIEN -> PantallaQuienEs(app.preferencias::nombre) { yo ->
                                app.nearby.aceptarAviso()
                                app.preferencias.elegirQuien(yo)
                                configurada = true
                            }
                            Etapa.APP -> {
                                guardado.SaveableStateProvider("app") { PantallaPrincipal(app) }
                                // Si la app se cerró por un error la última vez, un aviso para copiar el informe.
                                es.carteraconjunta.app.cierres.AvisoUltimoCierre()
                            }
                        }
                    }
                }
            }
        }
    }

    /** Lo que se ve en la ventana: el bloqueo, el primer arranque (de cero o trayéndolo todo del otro móvil) o la app. */
    private enum class Etapa { BLOQUEO, PRIMER_ARRANQUE, TRAERLO, QUIEN, APP }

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

    private companion object {
        /** Los velos que `enableEdgeToEdge` pone por defecto detrás de la barra de navegación de tres botones. */
        val VELO_CLARO = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val VELO_OSCURO = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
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
                .setSubtitle(getString(if (app.preferencias.configurada) R.string.bloqueo_subtitulo else R.string.bloqueo_subtitulo_nuevo))
                .setAllowedAuthenticators(permitidos)
                .build(),
        )
    }
}
