package es.carteraconjunta.app.capturas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.objetivos.objetivos
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.time.LocalDate

/**
 * El formato de los números y las fechas con la letra al 130 %: el `€` y el `%` no bajan solos a la línea siguiente
 * (espacio que no se parte) y las fechas se ven como `18 feb 2026` en Inicio, la Cartera y los objetivos.
 * Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasFormatoTest : CapturasBase() {

    /** La misma frase con el espacio de antes y con el de ahora, en una columna estrecha y con la letra al 130 %. */
    @Test
    fun elEuroNoBajaSolo() {
        escena(contenido = {
            LetraAl130 {
                    Column(
                        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val importe = Dinero(1_579_470).formatear()
                        val porcentaje = Formato.porcentaje(BigDecimal("12.5"))
                        // A unos anchos la cifra cabe y el «€» no: con el espacio de antes bajaba solo.
                        listOf(250, 265, 280).forEach { ancho ->
                            Muestra("Antes, $ancho dp", "Hacen falta ${importe.replace('\u00A0', ' ')}.", ancho)
                            Muestra("Ahora, $ancho dp", "Hacen falta $importe.", ancho)
                        }
                        Muestra("Antes", "Sube un ${porcentaje.replace('\u00A0', ' ')}.", 175)
                        Muestra("Ahora", "Sube un $porcentaje.", 175)
                        Muestra("Fecha", "Con los cierres del ${Fechas.corta(LocalDate.of(2026, 10, 15))}.", 320)
                    }
            }
        }) {
            foto("formato-euro-130", alta = true)
        }
    }

    @Test
    fun inicioYCarteraConLetraGrande() {
        configurar()
        sembrar()
        sembrarObjetivos()
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            esperar("MSCI World Acc")
            foto("formato-inicio-130", alta = true)
            pestana("Cartera")
            esperar("Con los cierres del", subcadena = true)
            foto("formato-cartera-130", alta = true)
        }
        escena(contenido = { LetraAl130 { PantallaPrincipal(app) } }) {
            esperar("MSCI World Acc")
            esperar("Ver todos")
            pulsar("Ver todos")
            esperar("Añadir")
            foto("formato-objetivos-130", alta = true)
        }
    }

    private fun sembrarObjetivos(hoy: LocalDate = AppConjunta.hoyMadridFecha()) = runBlocking {
        app.objetivos.guardar(
            Objetivo("fmt-piso", "Entrada del piso", Dinero(6_000_000), LocalDate.of(hoy.year + 1, 4, 30), Vista.TOTAL, QueCuenta.TODO, null, IconoObjetivo.CASA, 1),
        )
        app.objetivos.guardar(
            Objetivo("fmt-coche", "Coche de Luis", Dinero(1_579_470), hoy.plusMonths(18), Vista.P2, QueCuenta.TODO, null, IconoObjetivo.COCHE, 2),
        )
    }
}

@Composable
private fun Muestra(etiqueta: String, texto: String, ancho: Int) {
    Column(Modifier.width(ancho.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(texto, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
private fun LetraAl130(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
}
