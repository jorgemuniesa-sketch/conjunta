package es.carteraconjunta.app

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.robolectric.TestLifecycleApplication
import java.lang.reflect.Method

/**
 * La app de todas las pruebas de Robolectric (`src/test/resources/robolectric.properties`): la de verdad, y al acabar
 * cada prueba espera, con tope, a lo que dejó en segundo plano (las reparaciones del arranque, las pasadas de
 * `alCambiarMovimientos` y la revisión de avisos inteligentes que va detrás de cada una). Si no, ese trabajo seguía vivo en la prueba siguiente, escribiendo preferencias que
 * Robolectric vacía entre una prueba y otra: de ahí salían los cuelgues sueltos de CI.
 */
class AppConjuntaDePrueba : AppConjunta(), TestLifecycleApplication {

    override fun beforeTest(method: Method) = Unit

    override fun prepareTest(test: Any) = Unit

    override fun afterTest(method: Method) {
        val inicio = System.currentTimeMillis()
        val limite = inicio + TOPE_MS
        runBlocking { withTimeoutOrNull(TOPE_MS) { reparaciones?.join() } }
        while (!recalculosQuietos() && System.currentTimeMillis() < limite) Thread.sleep(PAUSA_MS)
        val espera = System.currentTimeMillis() - inicio
        if (!recalculosQuietos() || reparaciones?.isActive == true) {
            println("AppConjuntaDePrueba: ${method.name} dejó trabajo en marcha tras ${espera} ms; se sigue igual")
        } else if (espera >= AVISO_MS) {
            println("AppConjuntaDePrueba: ${method.name} esperó ${espera} ms a su trabajo en segundo plano")
        }
    }

    private companion object {
        /** Lo más que se espera: una pasada con muchos datos tarda unos segundos en una máquina cargada. */
        const val TOPE_MS = 15_000L
        const val PAUSA_MS = 20L
        const val AVISO_MS = 2_000L
    }
}
