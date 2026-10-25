package es.carteraconjunta.app.estabilidad

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.DatosCapturas
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.objetivos.objetivos
import es.carteraconjunta.app.ui.inicioEntero
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ninguna pantalla cierra la app: el recorrido de humo ([RecorridoDeHumo]) por todas, con la app vacía, con los datos de
 * las capturas (Ana y Luis, 13 meses) y con un juego de datos al límite ([DatosExtremos]). En español, como en el móvil:
 * los plurales y los formatos de los textos son los de verdad.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h891dp")
class EstabilidadTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val recorrido by lazy { RecorridoDeHumo(pantalla, app) }

    @Before
    fun preparar() {
        // Robolectric no trae el Keystore de Android: sin uno, Ajustes no puede mirar qué claves hay.
        KeystoreDePrueba.poner()
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    @Test
    fun conLaAppVacia() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.sembrarNombres()
        // Sin datos solo hay las pestañas y Ajustes.
        recorrer(minimo = RecorridoDeHumo.PASOS_SIN_DATOS.size, pasos = RecorridoDeHumo.PASOS_SIN_DATOS)
    }

    @Test
    fun conLosDatosDeLasCapturas() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.sembrarNombres()
        runBlocking {
            DatosCapturas.sembrar(app)
            DatosCapturas.conCompraSinAsignar(app)
            app.objetivos.guardar(
                Objetivo("hum-piso", "Entrada del piso", Dinero(6_000_000), null, Vista.TOTAL, QueCuenta.TODO, null, IconoObjetivo.CASA, 1),
            )
            app.alCambiarMovimientos()
        }
        // De fábrica Inicio viene corto: para pasar por todas sus tarjetas, a la vista todas.
        app.inicioEntero()
        recorrer(minimo = 60)
    }

    @Test
    fun conDatosAlLimite() {
        runBlocking { DatosExtremos.sembrar(app) }
        app.inicioEntero()
        recorrer(minimo = 45)
    }

    private fun recorrer(minimo: Int, pasos: List<RecorridoDeHumo.Paso> = RecorridoDeHumo.PASOS) {
        recorrido.montar()
        recorrido.dar(pasos)
        println("Pasos dados: ${recorrido.dados.size}; sin dar: ${recorrido.sinDar.size}")
        recorrido.sinDar.forEach { println("  sin dar: $it") }
        assertTrue("Solo se dieron ${recorrido.dados.size} pasos: ${recorrido.sinDar}", recorrido.dados.size >= minimo)
    }
}
