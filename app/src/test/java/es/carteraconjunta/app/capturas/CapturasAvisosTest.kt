package es.carteraconjunta.app.capturas

import android.Manifest
import android.app.Application
import es.carteraconjunta.app.avisos.AjustesInteligentes
import es.carteraconjunta.core.avisos.TipoInteligente
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas del módulo de avisos: Ajustes > Avisos entera, con los avisos activados y los avisos inteligentes de
 * fábrica, y con los avisos sin activar y otra elección (todas las cuentas, la nómina encendida). Todas empiezan por
 * `avisos-`. Cómo se ejecutan está en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasAvisosTest : CapturasBase() {

    @Test
    fun pantallaDeAvisos() {
        configurar()
        sembrar()
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        escena {
            pestana("Ajustes")
            pulsar("Avisos")
            esperar("Avisos inteligentes")
            foto("avisos-ajustes", alta = true)
            arriba("Avisos inteligentes")
            foto("avisos-ajustes-inteligentes")
        }
    }

    @Test
    fun pantallaDeAvisosSinActivarYConTodasLasCuentas() {
        configurar()
        sembrar()
        shadowOf(app as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AjustesInteligentes(app).apply {
            todasLasCuentas = true
            activar(TipoInteligente.NOMINA, true)
            activar(TipoInteligente.CARGO_REPETIDO, false)
        }
        escena {
            pestana("Ajustes")
            pulsar("Avisos")
            esperar("Avisos inteligentes")
            foto("avisos-ajustes-sin-activar", alta = true)
        }
    }
}
