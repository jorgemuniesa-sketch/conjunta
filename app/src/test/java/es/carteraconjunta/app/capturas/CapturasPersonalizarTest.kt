package es.carteraconjunta.app.capturas

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de «cada pantalla a tu gusto»: la lista de Ajustes > Apariencia, el editor, y Cartera y Movimientos con
 * secciones ocultas y en otro orden. Datos inventados de [DatosCapturas]. Cómo ejecutarlas, en [CapturasBase].
 *
 * Lo elegido se guarda en el móvil y una escena se pinta dos veces (en claro y en oscuro): cada pasada empieza dejando
 * la pantalla como la quiere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasPersonalizarTest : CapturasBase() {

    private fun disponer(pantalla: String, texto: String?) = app.preferencias.guardarDisposicion(pantalla, texto)

    @Test
    fun ajustes() {
        configurar()
        sembrar()
        escena {
            disponer("cartera", "resumen,pendiente,cuadre,etf,mercado,-grafico,coste,-proyeccion,gestion")
            disponer("movimientos", null)
            disponer("etf", "posicion,precio,planes,compras,coste")
            pestana("Ajustes")
            // Apariencia queda abajo del menú, detrás de la barra de pestañas: se sube antes de tocarla.
            arriba("Apariencia")
            pulsar("Apariencia")
            esperar("Qué se ve en cada pantalla")
            foto("personalizar-apariencia")
            pulsar("Qué se ve en cada pantalla")
            esperar("Al abrir la app")
            foto("personalizar-pantallas", alta = true)
            // Inicio va entero (`inicioEntero`), ya no como viene la app: su fila es la primera de «Todo a la vista».
            pulsar("Todo a la vista, en vuestro orden")
            esperar("Personalizar Inicio")
            foto("personalizar-editor-inicio")
        }
    }

    @Test
    fun editorDeCartera() {
        configurar()
        sembrar()
        escena {
            disponer("cartera", null)
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("Personalizar Cartera")
            esperar("Volver a lo de fábrica")
            foto("personalizar-editor-cartera")
            pulsar("¿Y si seguimos así?")
            pulsar("Subir Lista de ETF")
            pulsar("Subir Lista de ETF")
            foto("personalizar-editor-cartera-cambiado")
        }
    }
}
