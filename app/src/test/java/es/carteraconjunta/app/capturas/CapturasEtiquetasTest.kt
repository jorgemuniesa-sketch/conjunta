package es.carteraconjunta.app.capturas

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.movimientos.notas
import es.carteraconjunta.core.etiquetas.IdMovimiento
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de las notas y las etiquetas: la nota y las etiquetas en el detalle de un movimiento y sus páginas, la
 * señal en la lista, la pantalla Etiquetas y la de una etiqueta, renombrar y borrar, y el buscador filtrando por una
 * etiqueta y poniéndola a todos los resultados a la vez. Con los datos inventados de [DatosCapturas] y unas etiquetas
 * inventadas puestas encima. Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasEtiquetasTest : CapturasBase() {

    /** Los datos de siempre, clasificados, con una escapada, una reforma y un cumpleaños etiquetados. */
    private fun datos() {
        configurar()
        sembrar()
        runBlocking {
            app.alCambiarMovimientos()
            val todos = app.db.movimientos().movimientos().filter { !it.borrado }.sortedByDescending { it.date }
            fun ids(texto: String, cuantos: Int) = todos.filter { it.description == texto }.take(cuantos).map { IdMovimiento(it.accountId, it.id) }
            val notas = app.notas
            notas.etiquetarEnLote(ids("IKEA", 3) + ids("DECATHLON", 1) + ids("EL CORTE INGLES", 1), "#reforma salón")
            notas.etiquetarEnLote(ids("RENFE VIAJEROS", 2) + ids("BAR EL TUBO", 2) + ids("CABIFY", 1), "#escapada Bilbao")
            val cena = ids("RESTAURANTE CASA PASCUAL", 1).single()
            notas.etiquetarEnLote(listOf(cena) + ids("BIZUM DE MARTA CENA", 1), "cumple Marta")
            notas.anadirEtiqueta(cena.cuentaId, cena.id, "cenas fuera")
            notas.guardarNota(cena.cuentaId, cena.id, "Cena del cumpleaños de Marta, con sus padres. Marta pagó el vino por Bizum.")
        }
    }

    @Test
    fun notaYEtiquetasEnElDetalle() {
        datos()
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            foto("etiquetas-movimientos-accesos")
            esperar("#cumple Marta", subcadena = true, enLista = true)
            foto("etiquetas-lista-del-mes")
            pulsar("Restaurante Casa Pascual", enLista = true)
            esperar("Cena del cumpleaños", subcadena = true)
            arriba("Nota")
            foto("etiquetas-detalle")
            pulsar("Añadir")
            esperar("En este movimiento")
            foto("etiquetas-pagina-etiquetas")
            escribir(null, "re")
            esperar("#reforma salón")
            foto("etiquetas-pagina-autocompletar")
        }
        escena {
            pestana("Movimientos")
            pulsar("Lidl Supermercados", enLista = true)
            esperar("Añadir una nota")
            arriba("Nota")
            foto("etiquetas-detalle-sin-nada")
            pulsar("Añadir una nota")
            esperar("Listo")
            foto("etiquetas-pagina-nota")
        }
    }

    @Test
    fun pantallaEtiquetas() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("Etiquetas")
            esperar("#reforma salón")
            foto("etiquetas-lista", alta = true)
            pulsar("#reforma salón")
            esperar("Se han gastado", subcadena = true)
            foto("etiquetas-una", alta = true)
            pulsar("Renombrar")
            esperar("Renombrar #reforma salón")
            foto("etiquetas-renombrar")
            escribir(null, "obra del salón")
            foto("etiquetas-renombrar-escrito")
        }
        escena {
            pestana("Movimientos")
            pulsar("Etiquetas")
            pulsar("#escapada Bilbao")
            esperar("Se han gastado", subcadena = true)
            pulsar("Borrar")
            esperar("¿Borrar #escapada Bilbao?")
            foto("etiquetas-borrar")
            pulsar("Borrar", indice = 1)
            esperar("Deshacer")
            foto("etiquetas-borrada-deshacer")
            // Lo mismo en oscuro: se deshace para que la siguiente pasada la encuentre.
            pulsar("Deshacer")
            esperar("#escapada Bilbao")
        }
    }

    @Test
    fun buscadorConEtiquetas() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("Etiquetas")
            pulsar("#reforma salón")
            esperar("Se han gastado", subcadena = true)
            pulsar("Buscador")
            esperar("Etiquetar", subcadena = true, enLista = true)
            foto("etiquetas-buscador-filtrado", alta = true)
        }
        escena {
            pestana("Movimientos")
            pulsar("Buscar")
            esperar("Etiquetar", subcadena = true, enLista = true)
            pulsarLoQueContiene("Etiquetar")
            esperar("En estos movimientos")
            foto("etiquetas-buscador-lote")
            pulsarEnLaHoja("#escapada Bilbao", "Usadas hace poco")
            esperar("Deshacer")
            foto("etiquetas-buscador-lote-hecho")
            pulsar("Deshacer")
            esperar("Deshacer", falta = true)
        }
    }

    /**
     * Pulsa lo que lleva justo ese texto dentro de la hoja abierta, la que enseña [deLaHoja]. Detrás de la hoja sigue el
     * buscador, y la fila de un movimiento que lleva esa etiqueta sola dice lo mismo («#escapada Bilbao»): con los datos
     * de un día en el que ese movimiento es de hoy, va arriba de la lista y era lo primero que se encontraba, así que se
     * abría su detalle en vez de poner la etiqueta. En el móvil no pasa, porque el velo de la hoja tapa la lista, pero la
     * prueba pulsa por semántica. La hoja va en su propia ventana, con su raíz: se busca entre lo que cuelga de ella.
     */
    private fun pulsarEnLaHoja(texto: String, deLaHoja: String) {
        val candidatos = pantalla.onAllNodes(hasText(texto) and hasClickAction() and hasAnyAncestor(hasAnyDescendant(hasText(deLaHoja))))
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            pantalla.mainClock.advanceTimeByFrame()
            candidatos.fetchSemanticsNodes().size == 1
        }
        candidatos.onFirst().performClick()
    }

    /** Pulsa lo primero que se puede pulsar y lleva ese trozo de texto. */
    private fun pulsarLoQueContiene(texto: String) {
        val candidatos = pantalla.onAllNodes(hasText(texto, substring = true) and hasClickAction())
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            pantalla.mainClock.advanceTimeByFrame()
            candidatos.fetchSemanticsNodes().isNotEmpty()
        }
        candidatos.onFirst().performClick()
    }
}
