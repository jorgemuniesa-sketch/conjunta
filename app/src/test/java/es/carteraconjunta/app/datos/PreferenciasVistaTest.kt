package es.carteraconjunta.app.datos

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.PersonaE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import es.carteraconjunta.core.pantallas.SeccionCuenta
import es.carteraconjunta.core.pantallas.SeccionEtf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La vista elegida para toda la app: se guarda en este móvil y se lee sin fallar aunque lo guardado sea raro. Igual quién
 * es este móvil y los nombres que viajan entre los dos.
 */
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

    @Test
    fun unaPersonaQueEstaVersionNoConoceSeLeeComoSinElegir() {
        contexto.getSharedPreferences("preferencias", Context.MODE_PRIVATE).edit().putString("yo", "p3").commit()
        assertNull(Preferencias(contexto).yo)
    }

    /** Lo ordenado en la versión 1.0.160: las pantallas que no han cambiado de secciones lo conservan al actualizar. */
    @Test
    fun alActualizarLaPantallaDeUnEtfYLaDeUnaCuentaSiguenComoSeOrdenaron() {
        contexto.getSharedPreferences("preferencias", Context.MODE_PRIVATE).edit()
            .putString("pantalla_etf", "compras,posicion,-precio,planes,coste")
            .putString("pantalla_cuenta", "movimientos,saldo,-mes,conexion,ajustes")
            .putString("inicio_tarjetas", "cuentas,patrimonio,-reparto")
            .putString("pantalla_cartera", "grafico,-etf")
            .commit()
        val preferencias = Preferencias(contexto)
        val etf = PantallaPersonalizable.ETF.deTexto(preferencias.disposicion(PantallaPersonalizable.ETF.id).value)
        assertEquals(listOf(SeccionEtf.COMPRAS, SeccionEtf.POSICION, SeccionEtf.PLANES, SeccionEtf.COSTE), etf.visibles)
        val cuenta = PantallaPersonalizable.CUENTA.deTexto(preferencias.disposicion(PantallaPersonalizable.CUENTA.id).value)
        assertEquals(listOf(SeccionCuenta.MOVIMIENTOS, SeccionCuenta.SALDO, SeccionCuenta.CONEXION, SeccionCuenta.AJUSTES), cuenta.visibles)
        // Inicio y Cartera son otras pantallas, con otras secciones: empiezan por lo de fábrica.
        assertNull(preferencias.disposicionInicio)
        assertNull(preferencias.disposicion(PantallaPersonalizable.CARTERA.id).value)
    }

    @Test
    fun unNombreDeUnaPersonaQueNoEsDeLaAppSeSalta() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(contexto, BaseDatos::class.java).allowMainThreadQueries().build()
        try {
            db.personas().guardar(PersonaE("p1", "Ana", 1, "movil-a"))
            db.personas().guardar(PersonaE("p3", "Nadie", 1, "movil-b"))
            assertEquals(mapOf(Persona.P1 to "Ana"), RepositorioPersonas(db, { "movil-a" }, { 2 }).personas.first())
        } finally {
            db.close()
        }
    }
}
