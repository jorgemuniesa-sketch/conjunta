package es.carteraconjunta.app.sincronizacion

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.Base64

/**
 * Una sincronización que falla dice por qué en Ajustes: otra versión de la app (con la del otro móvil, si la dijo), la
 * hora de un móvil o la conexión. Antes la wifi se callaba el motivo y Ajustes decía solo «la última vez falló», y un
 * reloj adelantado salía como «versiones distintas». Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MotivoDelFalloTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 11 + 4).toByte() }))

    @Before
    fun emparejar() {
        a.emparejados.guardar(Emparejado(b.id, clave))
        b.emparejados.guardar(Emparejado(a.id, clave))
    }

    @After
    fun cerrar() {
        a.cerrar()
        b.cerrar()
    }

    @Test
    fun conElRelojDeUnMovilAdelantadoSeDiceQueEsLaHora() {
        // El móvil B tiene el reloj dos días por delante: lo que manda llega «del futuro».
        val futuro = System.currentTimeMillis() + 2 * 24 * 60 * 60_000L
        b.insertar("people", mapOf("id" to "p1", "name" to "Ana", "actualizado_en" to futuro, "origen" to b.id, "borrado" to false))
        val fallo = runCatching { sincronizarJuntos(a, b) }.exceptionOrNull()
        assertTrue(fallo is ErrorSincronizacion.RelojMalPuesto)
        val ultima = a.sincronizador.ultima.value!!
        assertEquals(false, ultima.ok)
        assertEquals(MotivoFallo.RELOJ, ultima.motivo)
    }

    @Test
    fun conOtraVersionSeApuntaLaDelOtroMovilYSeGuarda() {
        a.sincronizador.anotarFallo(Via.WIFI, ErrorSincronizacion.VersionDistinta(10, 11, "1.0.130"))
        val ultima = a.sincronizador.ultima.value!!
        assertEquals(MotivoFallo.VERSION, ultima.motivo)
        assertEquals("1.0.130", ultima.appOtro)

        // Se guarda en las preferencias del módulo y se vuelve a leer al abrir la app.
        val estado = EstadoSincronizacion(ApplicationProvider.getApplicationContext())
        estado.guardar(ultima)
        assertEquals(ultima, estado.ultima())
        // Una que va bien no arrastra el motivo de la anterior.
        estado.guardar(UltimaSincronizacion(ultima.cuando + 1, Via.WIFI, true, 1, 2))
        assertNull(estado.ultima()!!.motivo)
        assertNull(estado.ultima()!!.appOtro)
    }

    @Test
    fun ajustesLoDiceEnPalabras() {
        val casos = listOf(
            UltimaSincronizacion(1, Via.WIFI, false, 0, 0, MotivoFallo.VERSION, "1.0.130") to
                "El otro móvil tiene la versión 1.0.130: instalad la última en los dos",
            UltimaSincronizacion(1, Via.WIFI, false, 0, 0, MotivoFallo.VERSION) to
                "El otro móvil tiene otra versión: instalad la última en los dos",
            UltimaSincronizacion(1, Via.WIFI, false, 0, 0, MotivoFallo.RELOJ) to
                "La hora de un móvil está mal: poned la hora automática en los dos",
            UltimaSincronizacion(1, Via.WIFI, false, 0, 0, MotivoFallo.CONEXION) to
                "La última vez no llegó a conectar con el otro móvil; se vuelve a probar sola",
        )
        var actual by mutableStateOf(casos.first().first)
        pantalla.setContent { Text(falloEnPalabras(actual) ?: "sin motivo") }
        for ((ultima, texto) in casos) {
            actual = ultima
            pantalla.onNodeWithText(texto).assertExists()
        }
        // Si fue bien, nada.
        actual = UltimaSincronizacion(1, Via.WIFI, true, 1, 1)
        pantalla.onNodeWithText("sin motivo").assertExists()
    }

    @Test
    fun laWifiApuntaQueVioAlOtroYNoLlegoAConectar() {
        a.sincronizador.anotarFallo(Via.WIFI, IOException("sin conexión"))
        assertEquals(MotivoFallo.CONEXION, a.sincronizador.ultima.value!!.motivo)
    }
}
