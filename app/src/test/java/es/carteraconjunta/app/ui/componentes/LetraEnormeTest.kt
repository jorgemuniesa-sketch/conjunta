package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.TemaConjunta
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Las piezas comunes con la letra del móvil muy grande (Android llega al 200 %): nada se pisa ni se parte a media palabra. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1200dp")
class LetraEnormeTest {

    @get:Rule
    val pantalla = createComposeRule()

    /** Con la letra grande la columna crece: antes la línea le pasaba por encima al importe. */
    @Test
    fun elImporteCabeEnSuColumnaConLaLetraGrande() {
        var columna = 0.dp
        conLetra(1.4f) {
            columna = columnaDeImportes()
            FilaLibro("Cuenta nómina de Ana", "-12.345,67\u00A0€", detalle = "Banco Inventado")
        }
        val importe = dondeEsta("-12.345,67\u00A0€")
        assertTrue("$importe con la columna de $columna", importe.left > ANCHO - Espacio.margen - columna)
        assertTrue("$importe", importe.right <= ANCHO - Espacio.margen + 1.dp)
    }

    /** Al 200 % el importe baja y el nombre tiene la fila entera: antes se partía a media palabra, «Mercado|na». */
    @Test
    fun conLaLetraEnormeElImporteVaDebajoDelNombre() {
        conLetra(2f) { FilaLibro("Mercadona Avda. Goya", "-12.345,67\u00A0€", detalle = "Supermercado · Cuenta de casa") }
        val importe = dondeEsta("-12.345,67\u00A0€")
        assertTrue("$importe", importe.top >= dondeEsta("Supermercado · Cuenta de casa").bottom)
        assertTrue("$importe", importe.right <= ANCHO - Espacio.margen + 1.dp)
    }

    /** Los nombres de una tira, que al 200 % se pisaban, van en una lista debajo de ella. */
    @Test
    fun losNombresDeUnaTiraNoSePisanConLaLetraEnorme() {
        conLetra(2f) { Tira(listOf(ParteDeTira("Hogar", "1.032\u00A0€", 0.6f), ParteDeTira("Supermercado", "509\u00A0€", 0.2f), ParteDeTira("Compras", "279\u00A0€", 0.2f))) }
        assertTrue(dondeEsta("Supermercado").bottom <= dondeEsta("Compras").top)
        assertTrue(dondeEsta("Hogar").left == dondeEsta("Compras").left)
    }

    @Test
    fun conLaLetraNormalLaColumnaEsLaDeSiempre() {
        var columna = 0.dp
        conLetra(1f) { columna = columnaDeImportes() }
        assertTrue("$columna", columna == COLUMNA_IMPORTES)
    }

    /** En una ficha, el nombre del dato va encima cuando ya no cabe al lado: no «Notificacio|nes». */
    @Test
    fun elNombreDeUnDatoVaEncimaConLaLetraEnorme() {
        conLetra(2f) { Dato("Notificaciones", "Activadas") }
        val nombre = dondeEsta("Notificaciones")
        val valor = dondeEsta("Activadas")
        assertTrue("$nombre y $valor", nombre.bottom <= valor.top + 1.dp && nombre.left == valor.left)
    }

    @Test
    fun conLaLetraNormalElNombreDeUnDatoVaAlLado() {
        conLetra(1f) { Dato("Notificaciones", "Activadas") }
        val nombre = dondeEsta("Notificaciones")
        val valor = dondeEsta("Activadas")
        assertTrue("$nombre y $valor", nombre.right <= valor.left)
    }

    private fun dondeEsta(texto: String) = pantalla.onNodeWithText(texto, useUnmergedTree = true).getBoundsInRoot()

    private fun conLetra(veces: Float, contenido: @androidx.compose.runtime.Composable () -> Unit) = pantalla.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, veces)) {
            TemaConjunta { Column(Modifier.padding(0.dp)) { contenido() } }
        }
    }

    private companion object {
        val ANCHO: Dp = 411.dp
    }
}
