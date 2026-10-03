package es.carteraconjunta.app.datos

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La vista elegida para toda la app: se guarda en este móvil y se lee sin fallar aunque lo guardado sea raro. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PreferenciasVistaTest {

    private val contexto = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun sinNadaGuardadoLaVistaEsLaTotal() {
        assertEquals(Vista.TOTAL, Preferencias(contexto).vista.value)
    }

    @Test
    fun laVistaElegidaSeVeAlMomentoYSeRecuerdaAlVolverAAbrir() {
        val preferencias = Preferencias(contexto)
        preferencias.elegirVista(Vista.P2)
        assertEquals(Vista.P2, preferencias.vista.value)
        // Otra lectura de las preferencias, como al volver a abrir la app.
        assertEquals(Vista.P2, Preferencias(contexto).vista.value)

        preferencias.elegirVista(Vista.CONJUNTA)
        assertEquals(Vista.CONJUNTA, Preferencias(contexto).vista.value)
    }

    @Test
    fun cadaVistaSeGuardaYSeLeeIgual() {
        Vista.entries.forEach { vista ->
            Preferencias(contexto).elegirVista(vista)
            assertEquals(vista, Preferencias(contexto).vista.value)
        }
    }

    @Test
    fun unValorQueEstaVersionNoConoceSeLeeComoLaTotal() {
        contexto.getSharedPreferences("preferencias", Context.MODE_PRIVATE).edit().putString("vista", "otra-cosa").commit()
        assertEquals(Vista.TOTAL, Preferencias(contexto).vista.value)
    }
}
