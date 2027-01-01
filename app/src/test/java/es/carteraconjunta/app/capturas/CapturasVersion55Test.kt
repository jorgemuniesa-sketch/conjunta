package es.carteraconjunta.app.capturas

import es.carteraconjunta.app.cartera.ArchivoElegido
import es.carteraconjunta.app.cartera.PeticionCsv
import es.carteraconjunta.app.cartera.importacionCsv
import es.carteraconjunta.app.datos.db.MovimientoE
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Las capturas de lo que trajo la versión 5.5: el extracto en PDF. El icono, en [CapturasIconoTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasVersion55Test : CapturasBase() {

    @Test
    fun extractoEnPdf() {
        configurar()
        sembrar()
        // Dos pagos del extracto inventado, que el banco da sin ningún texto.
        runBlocking {
            app.db.bancos().guardarMovimientos(
                listOf("2026-10-02" to -640L, "2026-10-02" to -30_000L).mapIndexed { i, (dia, centimos) ->
                    MovimientoE(DatosCapturas.BROKER, "cap-pdf-$i", dia, centimos, "", null, "banco", null, null, null, System.currentTimeMillis(), "movil-capturas")
                },
            )
        }
        val pdf = { nombre: String -> File("../core/src/test/resources/extracto/$nombre.pdf").readBytes() }
        escena {
            esperar("Dinero en las cuentas")
            app.importacionCsv.peticion.value =
                PeticionCsv.Recibido(listOf(ArchivoElegido("Extracto octubre.pdf", pdf("chromium-comprimido")), ArchivoElegido("Extracto cifrado.pdf", pdf("contrasena"))))
            esperar("¿De quién es el extracto?")
            foto("v55-de-quien")
            pulsar("Luis", indice = 1)
            esperar("Extracto importado", subcadena = true)
            foto("v55-resultado")
        }
    }
}
