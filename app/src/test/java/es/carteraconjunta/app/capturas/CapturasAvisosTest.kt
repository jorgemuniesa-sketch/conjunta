package es.carteraconjunta.app.capturas

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import es.carteraconjunta.app.ui.PantallaPrincipal
import android.content.ComponentName
import android.os.PowerManager
import es.carteraconjunta.app.BuildInfo
import es.carteraconjunta.app.avisos.AjustesInteligentes
import es.carteraconjunta.app.avisos.MarcasDeFondo
import es.carteraconjunta.app.avisos.VersionesDeLaApp
import es.carteraconjunta.app.notificaciones.EscuchaNotificaciones
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.app.sincronizacion.MotivoFallo
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Base64
import kotlinx.coroutines.runBlocking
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

    /** Copias de los datos (mejoras de octubre): la pantalla y la pregunta de la contraseña al exportar, con y sin ella. */
    @Test
    fun copiasConContrasena() {
        configurar()
        sembrar()
        escena {
            pestana("Ajustes")
            pulsar("Copias de los datos")
            esperar("Guardar una copia")
            foto("avisos-copias")
            // Con campos de texto, el diálogo no llega a reposar en Robolectric: se fotografía sin esperarlo.
            pulsar("Guardar una copia")
            fotoDeDialogoConCampos("avisos-copias-con-contrasena")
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

    private val hora = 60 * 60 * 1000L

    private fun emparejar() {
        Emparejados(app.secretos).guardar(
            Emparejado("movil-de-luis", ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))),
        )
    }

    /** Ajustes > Estado de este móvil con todo bien: sin restricciones de batería, tareas a su hora y la misma versión. */
    @Test
    fun estadoDelMovilEnOrden() {
        configurar()
        sembrar()
        emparejar()
        val ahora = System.currentTimeMillis()
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        // La lectura de la mañana a las 8:03 (la de hoy o, de madrugada, la de ayer) y un turno de la wifi a su hora.
        val madrid = ZonedDateTime.now(ZoneId.of("Europe/Madrid"))
        val ocho = madrid.with(LocalTime.of(8, 3)).let { if (it.isAfter(madrid)) it.minusDays(1) else it }
        MarcasDeFondo(app).anotarLectura(ocho.toInstant().toEpochMilli())
        MarcasDeFondo(app).anotarTurnoWifi(aTiempo = true, cuando = ahora / (2 * hora) * (2 * hora) + 60_000)
        EstadoSincronizacion(app).guardar(UltimaSincronizacion(ahora - 3 * hora, Via.WIFI, ok = true, enviados = 4, recibidos = 2))
        runBlocking { app.ajustesCompartidos.esperar() }
        app.ajustesCompartidos.guardar(VersionesDeLaApp.PREFIJO + "p2", BuildInfo.versionName(app))
        escena {
            pestana("Ajustes")
            pulsar("Estado de este móvil")
            esperar("Versión de la app")
            foto("avisos-estado-bien", alta = true)
        }
    }

    /**
     * Lo que pide atención: la batería optimizada con la lectura de la mañana llegando tarde, un turno de la wifi tarde,
     * Android que ha parado lo que lee las notificaciones y el otro móvil con otra versión. Y el menú
     * de Ajustes, que lo dice en sus filas.
     */
    @Test
    fun estadoDelMovilConCosasQueArreglar() {
        conCosasQueArreglar()
        escena {
            pestana("Ajustes")
            esperar("Estado de este móvil")
            arriba("Estado de este móvil")
            foto("avisos-estado-menu")
            pulsar("Estado de este móvil")
            esperar("Versión de la app")
            foto("avisos-estado-arreglar", alta = true)
        }
    }

    /** Lo mismo con la letra del móvil al 130 %: nada se corta y los botones siguen enteros. */
    @Test
    fun estadoDelMovilConLetraGrande() {
        conCosasQueArreglar()
        escena(contenido = { LetraGrande { PantallaPrincipal(app) } }) {
            pestana("Ajustes")
            esperar("Estado de este móvil")
            arriba("Estado de este móvil")
            foto("avisos-estado-menu-130")
            pulsar("Estado de este móvil")
            esperar("Versión de la app")
            foto("avisos-estado-arreglar-130", alta = true)
        }
    }

    /** Ajustes > Avisos con la letra al 130 %. */
    @Test
    fun pantallaDeAvisosConLetraGrande() {
        configurar()
        sembrar()
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        escena(contenido = { LetraGrande { PantallaPrincipal(app) } }) {
            pestana("Ajustes")
            pulsar("Avisos")
            esperar("Avisos inteligentes")
            foto("avisos-ajustes-130", alta = true)
        }
    }

    private fun conCosasQueArreglar() {
        configurar()
        sembrar()
        emparejar()
        val ahora = System.currentTimeMillis()
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, false)
        // La de las 8:00 de ayer llegó a las 13:40.
        val ayer = ZonedDateTime.now(ZoneId.of("Europe/Madrid")).minusDays(1).with(LocalTime.of(13, 40))
        MarcasDeFondo(app).anotarLectura(ayer.toInstant().toEpochMilli())
        MarcasDeFondo(app).anotarTurnoWifi(aTiempo = false, cuando = ahora - hora)
        EstadoSincronizacion(app).guardar(UltimaSincronizacion(ahora - 20 * hora, Via.WIFI, ok = true, enviados = 4, recibidos = 2))
        EstadoSincronizacion(app).guardar(UltimaSincronizacion(ahora - hora, Via.WIFI, ok = false, enviados = 0, recibidos = 0, MotivoFallo.VERSION, "1.0.40"))
        val componente = ComponentName(app, EscuchaNotificaciones::class.java)
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(componente, true)
        EscuchaNotificaciones.ponerEnMarcha(false)
        // La app lleva rato abierta: el servicio parado se dice como parado, no como que está arrancando.
        es.carteraconjunta.app.avisos.ArranqueDelProceso.fijo = Long.MAX_VALUE
    }
}

/** La letra del móvil al 130 %, como la pone quien la tiene grande en Accesibilidad. */
@Composable
private fun LetraGrande(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
}
