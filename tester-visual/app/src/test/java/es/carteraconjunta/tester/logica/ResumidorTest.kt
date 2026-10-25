package es.carteraconjunta.tester.logica

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** El resumen del árbol de accesibilidad que se manda con cada captura (datos inventados). */
class ResumidorTest {

    private val ancho = 1080
    private val alto = 2400

    private fun pantallaInicio(): Nodo = Nodo(
        Rect(0, 0, ancho, alto),
        hijos = listOf(
            Nodo(Rect(48, 120, 600, 200), texto = "Inicio"),
            Nodo(
                Rect(0, 220, ancho, 2200), desplazable = true, clase = "androidx.compose.ui.platform.ComposeView",
                hijos = listOf(
                    // Una tarjeta pulsable: sus textos van en su etiqueta.
                    Nodo(
                        Rect(32, 260, 1048, 700), pulsable = true, clase = "android.widget.Button",
                        hijos = listOf(
                            Nodo(Rect(64, 290, 500, 340), texto = "Este mes"),
                            Nodo(Rect(64, 360, 700, 460), texto = "1.234,56 €"),
                        ),
                    ),
                    // Un control segmentado de vistas.
                    Nodo(Rect(32, 740, 360, 820), texto = "Conjunta", pulsable = true, seleccionado = true, clase = "android.widget.RadioButton"),
                    Nodo(Rect(360, 740, 690, 820), texto = "Total", pulsable = true, clase = "android.widget.RadioButton"),
                    // Un botón de icono sin etiqueta.
                    Nodo(Rect(960, 120, 1040, 200), pulsable = true, clase = "android.widget.Button"),
                    // Un campo de contraseña: nunca enseña lo que lleva.
                    Nodo(Rect(32, 900, 1048, 1000), texto = "secreto", contrasena = true, editable = true, pista = "Clave"),
                    // Fuera de la pantalla y oculto: no salen.
                    Nodo(Rect(32, 2600, 1048, 2700), texto = "Abajo del todo"),
                    Nodo(Rect(32, 1100, 1048, 1200), texto = "Invisible", visible = false),
                    Nodo(Rect(32, 1300, 32, 1300), texto = "Sin tamaño"),
                ),
            ),
        ),
    )

    @Test
    fun resumeLoVisibleConNumerosTiposYPosiciones() {
        val r = Resumidor.resumir(pantallaInicio(), ancho, alto)
        val lineas = r.texto.lines()
        assertEquals("[1] texto «Inicio» (48,120)-(600,200) 552×80", lineas[0])
        assertEquals("[2] zona desplazable (0,220)-(1080,2200) 1080×1980 [desplazable]", lineas[1])
        assertEquals("[3] botón «Este mes · 1.234,56 €» (32,260)-(1048,700) 1016×440 [pulsable]", lineas[2])
        assertTrue(lineas[3], lineas[3].startsWith("[4] opción «Conjunta»") && lineas[3].endsWith("[pulsable, elegido]"))
        assertTrue(lineas[4], lineas[4].startsWith("[5] opción «Total»"))
        assertTrue(lineas[5], lineas[5].startsWith("[6] botón (960,120)") && "SIN ETIQUETA" in lineas[5])
        assertTrue(lineas[6], lineas[6].startsWith("[7] campo de contraseña (no se escribe) «Clave» (32,900)"))
        assertEquals(7, r.elementos.size)
        assertFalse("secreto" in r.texto)
        assertFalse("Abajo del todo" in r.texto)
        assertFalse("Invisible" in r.texto)
        assertFalse("Sin tamaño" in r.texto)
        // Los textos de dentro de la tarjeta no salen sueltos.
        assertEquals(1, Regex("Este mes").findAll(r.texto).count())
    }

    @Test
    fun guardaLoQueNecesitaElFiltro() {
        val r = Resumidor.resumir(pantallaInicio(), ancho, alto)
        val tarjeta = r.elemento(3)!!
        assertEquals(listOf("Este mes", "1.234,56 €"), tarjeta.textosDentro)
        // Las dos opciones del segmentado van en la misma fila.
        assertTrue(r.elemento(4)!!.radioEnFila)
        assertTrue(r.elemento(5)!!.radioEnFila)
    }

    @Test
    fun unaListaDeOpcionesNoEsUnSegmentado() {
        val raiz = Nodo(
            Rect(0, 0, ancho, alto),
            hijos = listOf(
                Nodo(Rect(0, 100, ancho, 200), texto = "Supermercado", pulsable = true, clase = "android.widget.RadioButton"),
                Nodo(Rect(0, 200, ancho, 300), texto = "Restaurantes", pulsable = true, clase = "android.widget.RadioButton"),
            ),
        )
        val r = Resumidor.resumir(raiz, ancho, alto)
        assertFalse(r.elementos[0].radioEnFila)
        assertFalse(r.elementos[1].radioEnFila)
    }

    @Test
    fun losTextosDeDentroDeUnPulsableSabenQuienLosEnvuelve() {
        val padre = Nodo(Rect(0, 0, 500, 500), pulsable = true, desplazable = true)
        val raiz = Nodo(Rect(0, 0, ancho, alto), hijos = listOf(padre.copy(hijos = listOf(Nodo(Rect(10, 10, 200, 60), texto = "Hola")))))
        val r = Resumidor.resumir(raiz, ancho, alto)
        // Un pulsable que también se desplaza no se come a sus hijos.
        val hola = r.elementos.first { it.tipo == "texto" && it.etiqueta == "Hola" }
        assertEquals(true, hola.pulsableArriba?.pulsable)
    }

    @Test
    fun escalaLasPosicionesALaCaptura() {
        val r = Resumidor.resumir(pantallaInicio(), ancho, alto, escala = 0.5)
        assertTrue(r.texto.lines()[0], r.texto.lines()[0] == "[1] texto «Inicio» (24,60)-(300,100) 276×40")
    }

    @Test
    fun recortaSiHayDemasiados() {
        val raiz = Nodo(Rect(0, 0, ancho, alto), hijos = (0 until 50).map { Nodo(Rect(0, it * 40, 500, it * 40 + 40), texto = "Fila $it") })
        val r = Resumidor.resumir(raiz, ancho, alto, maxElementos = 10)
        assertEquals(10, r.elementos.size)
        assertTrue(r.recortado)
        assertTrue(r.texto.endsWith("(… hay más elementos; se muestran los 10 primeros)"))
    }

    @Test
    fun recortaEtiquetasLargasYAvisaSinArbol() {
        val largo = "a".repeat(200)
        val r = Resumidor.resumir(Nodo(Rect(0, 0, ancho, alto), hijos = listOf(Nodo(Rect(0, 0, 100, 100), texto = largo))), ancho, alto)
        assertEquals(90, r.elementos.single().etiqueta.length)
        assertTrue(r.elementos.single().etiqueta.endsWith("…"))
        assertEquals("(no se pudo leer el árbol de accesibilidad)", Resumidor.resumir(null, ancho, alto).texto)
    }
}
