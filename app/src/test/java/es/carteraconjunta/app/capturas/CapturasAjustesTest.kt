package es.carteraconjunta.app.capturas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.EstadoNearby
import es.carteraconjunta.app.sincronizacion.Modo
import es.carteraconjunta.app.sincronizacion.MotivoFallo
import es.carteraconjunta.app.sincronizacion.ProgresoNearby
import es.carteraconjunta.app.sincronizacion.TarjetaEmparejamiento
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Base64

/**
 * El lote de Ajustes del rediseño: el menú, sincronizar, avisos y apariencia con la letra del móvil al 130 %, y el
 * emparejamiento paso a paso (los aros que se van juntando, el código de seis cifras, hecho y un fallo). Cómo se ejecutan
 * está en [CapturasBase]. Todas las fotos empiezan por `ajustes-`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasAjustesTest : CapturasBase() {

    private fun emparejar() {
        Emparejados(app.secretos).guardar(
            Emparejado("movil-de-luis", ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))),
        )
    }

    @Test
    fun conLetraGrande() {
        configurar()
        emparejar()
        sembrar()
        escena(contenido = { LetraGrande { PantallaPrincipal(app) } }) {
            pestana("Ajustes")
            esperar("Vosotros")
            foto("ajustes-menu-letra-130", alta = true)
            pulsar("Sincronizar")
            esperar("Estando juntos")
            foto("ajustes-sincronizar-letra-130", alta = true)
            pulsar("Ajustes")
            arriba("Apariencia")
            pulsar("Apariencia")
            esperar("Como el móvil")
            foto("ajustes-apariencia-letra-130", alta = true)
            pulsar("Ajustes")
            // Las filas de abajo del todo quedarían detrás de la barra de pestañas: se suben antes de tocarlas.
            arriba("Avisos")
            pulsar("Avisos")
            esperar("Avisos inteligentes")
            foto("ajustes-avisos-letra-130", alta = true)
        }
    }

    /**
     * Cada pantalla de Ajustes con letra normal: el menú (emparejado, con la clave de Ana y sin la de EODHD), nombres,
     * claves, precios, copias y apariencia. La clave es inventada y no se enseña: solo si está.
     */
    @Test
    fun cadaPantalla() {
        configurar()
        emparejar()
        app.secretos.guardarClaveBanco(Persona.P1, "0f1e2d3c-4b5a-4978-8796-a5b4c3d2e1f0", claveInventada())
        sembrar()
        escena {
            pestana("Ajustes")
            esperar("Vosotros")
            foto("ajustes-menu", alta = true)
            pulsar("Ana y Luis")
            esperar("Persona 1")
            foto("ajustes-nombres")
            pulsar("Ajustes")
            pulsar("Claves de los bancos")
            esperar("Clave de Luis")
            foto("ajustes-claves", alta = true)
            pulsar("Ajustes")
            pulsar("Precios de los ETF")
            esperar("API token de EODHD")
            foto("ajustes-precios")
            pulsar("Ajustes")
            pulsar("Copias de los datos")
            esperar("Exportar datos")
            foto("ajustes-copias")
            pulsar("Ajustes")
            arriba("Apariencia")
            pulsar("Apariencia")
            esperar("Como el móvil")
            foto("ajustes-apariencia")
        }
    }

    @Test
    fun emparejarPasoAPaso() {
        configurar()
        escena(contenido = { Pasos() }) { foto("ajustes-emparejar-pasos", alta = true) }
        escena(contenido = { LetraGrande { Pasos() } }) { foto("ajustes-emparejar-pasos-letra-130", alta = true) }
    }

    /** Cada momento del emparejamiento, uno debajo de otro, con su tarjeta tal cual sale en Ajustes > Sincronizar. */
    @Composable
    private fun Pasos() = Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            listOf(
                "Sin emparejar" to EstadoNearby.Inactivo,
                "Buscando" to EstadoNearby.Buscando(Modo.EMPAREJAR),
                "Conectando" to EstadoNearby.Conectando,
                "El código" to EstadoNearby.Codigo("482913"),
                "Esperando al otro" to EstadoNearby.EsperandoAlOtro,
                "Hecho" to EstadoNearby.Hecho(Modo.EMPAREJAR, 128, 96),
                "No coincide" to EstadoNearby.Fallo(MotivoFallo.NO_COINCIDE),
                "Falla Google" to EstadoNearby.Fallo(MotivoFallo.FALLO_GOOGLE, 8),
                "Buscando por la wifi" to EstadoNearby.Buscando(Modo.EMPAREJAR, via = Via.WIFI),
                "Sin wifi" to EstadoNearby.Fallo(MotivoFallo.SIN_WIFI, via = Via.WIFI),
            ).forEach { (titulo, estado) ->
                Text(titulo, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Tarjeta(emparejado = estado is EstadoNearby.Hecho, estado = estado)
            }
            Text("Ya emparejados", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Tarjeta(emparejado = true, estado = EstadoNearby.Inactivo)
        }
    }


    @Composable
    private fun Tarjeta(emparejado: Boolean, estado: EstadoNearby) {
        val enCurso = estado != EstadoNearby.Inactivo
        TarjetaEmparejamiento(
            emparejado = emparejado,
            este = "Ana",
            otro = "Luis",
            estado = estado,
            volviendo = emparejado && !enCurso,
            ocupado = enCurso,
            desemparejando = false,
            noSePudoDesemparejar = false,
            sinPermiso = null,
            alEmparejar = {},
            alDesemparejar = {},
            progreso = { ProgresoNearby(estado, Modo.EMPAREJAR, {}, {}, {}, {}) },
        )
    }
}

/** La letra del móvil al 130 %, como la pone quien la tiene grande en Accesibilidad. */
@Composable
private fun LetraGrande(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
}
