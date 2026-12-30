package es.carteraconjunta.app.bancos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El aviso de Inicio de que el total no lleva las cuentas de la otra persona. Con cuentas inventadas. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h1600dp")
class QuienFaltaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private fun cuenta(titular: String) = CuentaE(
        id = "c-$titular", bank = "Banco Inventado", country = "ES", name = "Cuenta", ibanLast4 = null, currency = "EUR", owner = titular, connectedBy = "p1",
        alias = null, balanceCents = 1_000, balanceDate = null, consentUntil = null, status = "activa", lastSync = null, identificationHash = "h-$titular",
        psuHeaders = null, actualizadoEn = 1, origen = "movil-a",
    )

    @Test
    fun faltaLaOtraPersonaSoloSiEstanLasDeQuienUsaElMovil() {
        val deAna = cuenta("p1")
        val deLuis = cuenta("p2")
        val conjunta = cuenta("conjunta")
        assertEquals(Persona.P2, quienFalta(listOf(deAna, conjunta), Persona.P1))
        assertEquals(Persona.P1, quienFalta(listOf(deLuis), Persona.P2))
        assertNull(quienFalta(listOf(deAna, deLuis), Persona.P1))
        // Lo suyo lo dicen los primeros pasos, y sin cuentas de nadie no hay un total a medias.
        assertNull(quienFalta(listOf(deLuis, conjunta), Persona.P1))
        assertNull(quienFalta(listOf(conjunta), Persona.P1))
        assertNull(quienFalta(emptyList(), Persona.P1))
    }

    @Test
    fun loDiceEnElTotalYEnSuVistaYLlevaASincronizar() {
        var vista by mutableStateOf(Vista.TOTAL)
        var emparejado by mutableStateOf(false)
        var tocado = 0
        pantalla.setContent { TemaConjunta { AvisoFaltaElOtro(Persona.P2, vista, emparejado, { if (it == Persona.P1) "Ana" else "Luis" }) { tocado++ } } }
        pantalla.esperarTexto("Faltan las cuentas de Luis")
        pantalla.esperarTexto("Este total no las lleva. Llegan al emparejar los dos móviles.")
        pantalla.onNodeWithText("Faltan las cuentas de Luis").performClick()
        assertEquals(1, tocado)

        vista = Vista.P2
        emparejado = true
        pantalla.esperarTexto("Llegan al sincronizar los dos móviles.")
        vista = Vista.P1
        pantalla.esperarTexto("Faltan las cuentas de Luis", falta = true)
    }
}
