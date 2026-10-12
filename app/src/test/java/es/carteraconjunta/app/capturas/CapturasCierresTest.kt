package es.carteraconjunta.app.capturas

import es.carteraconjunta.app.cierres.AvisoUltimoCierre
import es.carteraconjunta.app.cierres.RegistroCierres
import es.carteraconjunta.app.ui.PantallaPrincipal
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Las capturas del último cierre inesperado: el aviso al volver a abrir la app y su fila al final de Ajustes. El informe
 * es inventado. Cómo se ejecutan, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasCierresTest : CapturasBase() {

    private fun conCierre() {
        RegistroCierres.borrar(app)
        RegistroCierres.guardar(
            File(app.noBackupFilesDir, "cierres"),
            "Cartera conjunta 1.0.128 (128)\nAndroid 14 (API 34) · Inventado Móvil\n\njava.lang.IllegalStateException: inventado\n",
            System.currentTimeMillis() - 3 * 60 * 1000,
        )
    }

    @Test
    fun avisoAlVolverAAbrir() {
        configurar()
        sembrar()
        conCierre()
        escena(contenido = {
            PantallaPrincipal(app)
            AvisoUltimoCierre()
        }) {
            esperar("La app se cerró por un error. ¿Copiar el informe para enviarlo?")
            foto("cierre-aviso")
        }
    }

    @Test
    fun filaEnAjustes() {
        configurar()
        sembrar()
        conCierre()
        escena {
            pestana("Ajustes")
            esperar("Último cierre inesperado")
            arriba("Último cierre inesperado")
            foto("cierre-ajustes", alta = true)
        }
    }
}
