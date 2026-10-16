package es.carteraconjunta.app.capturas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import es.carteraconjunta.app.bancos.TIPO_EJECUCION
import es.carteraconjunta.app.bancos.TIPO_EJECUCION_CUENTA
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.app.ui.graficos.SerieEvolucion
import es.carteraconjunta.app.ui.graficos.TarjetaEvolucion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Las capturas de lo que eligió el dueño el 16/10/2026: los puntos de las aportaciones en la línea de la cartera (y lo
 * aportado al elegir un día), y el historial de lecturas de los bancos. Las fotos empiezan por `nov-`. Cómo se
 * ejecutan, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasNovedadesTest : CapturasBase() {

    @Test
    fun aportacionesEnLaCartera() {
        configurar()
        sembrar()
        escena {
            esperar("Gasto total del mes")
            pestana("Cartera")
            esperar("Vuestros ETF")
            arriba("Aportado y valor")
            foto("nov-cartera-aportado-y-valor")
            // En Inicio, la vista de Luis: la evolución de su cartera, con sus compras de cada lunes.
            pestana("Inicio")
            esperar("Gasto total del mes")
            pulsar("Luis")
            arriba("Evolución de la cartera")
            foto("nov-inicio-evolucion-cartera-luis")
        }
    }

    /** Una tarjeta con aportaciones semanales y el día de una compra elegido: «Aportado: 50,00 €». */
    @Test
    fun unDiaConAportacion() {
        for ((nombre, escala) in listOf("nov-grafico-aportacion" to 1f, "nov-grafico-aportacion-letra-130" to 1.3f)) {
            escena(contenido = { ConLetra(escala) { TarjetaDePrueba() } }) {
                foto("$nombre-sin-elegir")
                // Se toca de derecha a izquierda hasta dar con un lunes, que es cuando hay compra: el eje de la derecha
                // mide distinto con cada letra y no se sabe de antemano dónde cae cada día.
                val grafico = pantalla.onNode(hasContentDescription("Con aportaciones", substring = true))
                pantalla.mainClock.autoAdvance = true
                for (paso in 0 until 40) {
                    grafico.performTouchInput { click(Offset(width * (0.80f - paso * 0.01f), centerY)) }
                    pantalla.waitForIdle()
                    if (pantalla.onAllNodesWithText("Aportado:", substring = true).fetchSemanticsNodes().isNotEmpty()) break
                }
                pantalla.mainClock.autoAdvance = false
                foto("$nombre-elegido")
            }
        }
    }

    @Test
    fun historialDeLecturas() {
        configurar()
        sembrar()
        runBlocking {
            DatosCapturas.conPermisoPorCaducar(app)
            val dao = app.db.bancos()
            val ahora = System.currentTimeMillis()
            val hora = 60 * 60 * 1000L
            val dia = 24 * hora
            val bien = "Leídas 3 de 3 cuentas; 2 movimientos nuevos o cambiados."
            listOf(
                EjecucionE(kind = TIPO_EJECUCION, startedAt = ahora - 30 * 60 * 1000L, ok = true, note = bien),
                EjecucionE(kind = TIPO_EJECUCION, startedAt = ahora - 4 * hora, ok = true, note = bien),
                EjecucionE(
                    kind = TIPO_EJECUCION, startedAt = ahora - dia, ok = false,
                    note = "Leídas 2 de 3 cuentas; 0 movimientos nuevos o cambiados.\nTrade Republic: No se pudo conectar con Enable Banking (tiempo agotado)",
                ),
                EjecucionE(kind = TIPO_EJECUCION, startedAt = ahora - dia - 3 * hora, ok = true, note = bien),
                EjecucionE(
                    kind = TIPO_EJECUCION_CUENTA, startedAt = ahora - 3 * dia, ok = false,
                    note = "Ibercaja ···7740: El banco no permite más lecturas por ahora; se reintentará más tarde",
                ),
                EjecucionE(
                    kind = TIPO_EJECUCION, startedAt = ahora - 5 * dia, ok = true,
                    note = "Leídas 3 de 3 cuentas; 0 movimientos nuevos o cambiados.\nTrade Republic: la copia del permiso en este móvil ha caducado; la lee el otro móvil",
                ),
            ).forEach { dao.registrar(it) }
        }
        app.secretos.guardarClaveBanco(Persona.P1, APP_ID, claveInventada())
        escena {
            esperar("Gasto total del mes")
            arriba("Gestionar")
            pulsar("Gestionar")
            esperar("Saldo total")
            pulsar("Historial de lecturas", enLista = true)
            esperar("Cada cuenta")
            foto("nov-historial-lecturas", alta = true)
        }
        escena(contenido = { ConLetra(1.3f) { PantallaPrincipal(app) } }) {
            esperar("Gasto total del mes")
            arriba("Gestionar")
            pulsar("Gestionar")
            esperar("Saldo total")
            pulsar("Historial de lecturas", enLista = true)
            esperar("Cada cuenta")
            foto("nov-historial-lecturas-letra-130", alta = true)
        }
    }
}

/** Sesenta días de cartera con una compra de 50 € cada lunes. */
@Composable
private fun TarjetaDePrueba() {
    val hoy = LocalDate.of(2026, 10, 16)
    val puntos = (59 downTo 0).map { atras ->
        val fecha = hoy.minusDays(atras.toLong())
        val n = 59 - atras
        val lunes = fecha.dayOfWeek.value == 1
        // Sube con cada compra y se mueve un poco con el mercado.
        val compras = (0..n).count { hoy.minusDays(59L - it).dayOfWeek.value == 1 }
        val mercado = ((n * 37) % 23 - 11) * 900L + n * 450L
        PuntoEvolucion(fecha, listOf(Dinero(1_200_000 + compras * 5_000L + mercado)), aportado = if (lunes) Dinero(5_000) else Dinero.CERO)
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(Espacio.margen)) {
        TarjetaEvolucion(
            titulo = "Aportado y valor",
            series = listOf(SerieEvolucion("Valor", MaterialTheme.colorScheme.primary)),
            puntos = puntos,
            hoy = hoy,
        )
    }
}

@Composable
private fun ConLetra(escala: Float, contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = escala)) { contenido() }
}
