package es.carteraconjunta.app.capturas

import android.util.SizeF
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import es.carteraconjunta.app.escritorio.AspectoWidget
import es.carteraconjunta.app.escritorio.CalculoEscritorio
import es.carteraconjunta.app.escritorio.ContenidoWidget
import es.carteraconjunta.app.escritorio.MotivoVacio
import es.carteraconjunta.app.escritorio.PintorEscritorio
import es.carteraconjunta.app.escritorio.ServicioEscritorio
import es.carteraconjunta.app.escritorio.TipoWidget
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Los widgets de la pantalla de inicio sobre un fondo de escritorio, con los datos inventados de [DatosCapturas], en
 * varios tamaños (2 × 1, 2 × 2, 3 × 2, 4 × 2 y 4 × 3): con sus cifras, tapados por el bloqueo, con el ojo de Inicio y
 * sin nada todavía. Cómo se ejecutan, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasEscritorioTest : CapturasBase() {

    private class Pieza(val contenido: ContenidoWidget, val ancho: Float, val alto: Float, val ocultos: Boolean = false)

    private lateinit var calculo: CalculoEscritorio
    private lateinit var aspecto: AspectoWidget

    private fun conDatos() {
        configurar()
        sembrar()
        val servicio = ServicioEscritorio(app)
        app.bloqueo.alDesbloquear()
        servicio.ventana.alVolver()
        calculo = runBlocking { servicio.leer() }
        aspecto = servicio.aspecto()
    }

    private fun de(tipo: TipoWidget, ancho: Float, alto: Float, ocultos: Boolean = false, vista: Vista = Vista.TOTAL) =
        Pieza(calculo.contenido(tipo, vista), ancho, alto, ocultos)

    @Test
    fun widgets() {
        conDatos()
        val filas = listOf(
            "Este mes y Cuentas, 2 × 2" to listOf(de(TipoWidget.ESTE_MES, 170f, 180f), de(TipoWidget.CUENTAS, 170f, 180f)),
            "Cartera, 4 × 2" to listOf(de(TipoWidget.CARTERA, 352f, 180f)),
            "Este mes, 4 × 2" to listOf(de(TipoWidget.ESTE_MES, 352f, 180f)),
            "Cuentas, 3 × 2" to listOf(de(TipoWidget.CUENTAS, 260f, 180f)),
            "Cartera y Cuentas, 2 × 2" to listOf(de(TipoWidget.CARTERA, 170f, 180f), de(TipoWidget.CUENTAS, 170f, 270f)),
            "Cuentas, 4 × 3" to listOf(de(TipoWidget.CUENTAS, 352f, 270f)),
            "Cartera, 4 × 3" to listOf(de(TipoWidget.CARTERA, 352f, 290f)),
            "Este mes, 2 × 3 y 2 × 1" to listOf(de(TipoWidget.ESTE_MES, 170f, 270f), de(TipoWidget.ESTE_MES, 170f, 110f)),
        )
        escena({ Escritorio(filas) }) { foto("escritorio-widgets", alta = true) }
    }

    @Test
    fun tapados() {
        conDatos()
        val filas = listOf(
            "Con la app bloqueada" to listOf(
                Pieza(ContenidoWidget.Bloqueado(TipoWidget.ESTE_MES), 170f, 180f),
                Pieza(ContenidoWidget.Bloqueado(TipoWidget.CUENTAS), 170f, 180f),
            ),
            "" to listOf(Pieza(ContenidoWidget.Bloqueado(TipoWidget.CARTERA), 352f, 180f)),
            "Con el ojo de Inicio" to listOf(de(TipoWidget.ESTE_MES, 352f, 180f, ocultos = true)),
            "" to listOf(de(TipoWidget.CUENTAS, 260f, 180f, ocultos = true)),
            "" to listOf(de(TipoWidget.CARTERA, 352f, 180f, ocultos = true)),
            "Sin nada todavía" to listOf(
                Pieza(ContenidoWidget.Vacio(TipoWidget.ESTE_MES, MotivoVacio.SIN_ESTRENAR), 170f, 180f),
                Pieza(ContenidoWidget.Vacio(TipoWidget.CARTERA, MotivoVacio.SIN_CARTERA), 170f, 180f),
            ),
            "Con los bancos sin leer" to listOf(Pieza(ContenidoWidget.Vacio(TipoWidget.ESTE_MES, MotivoVacio.SIN_LEER), 170f, 180f)),
        )
        escena({ Escritorio(filas) }) { foto("escritorio-tapados", alta = true) }
    }

    /** Un fondo de escritorio con los widgets por filas, cada uno al tamaño que tendría. */
    @Composable
    private fun Escritorio(filas: List<Pair<String, List<Pieza>>>) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(Color(0xFF3B4A6B), Color(0xFF6B5B7B), Color(0xFF2E5D5A))))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            filas.forEach { (titulo, piezas) ->
                if (titulo.isNotEmpty()) Text(titulo, color = Color.White, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    piezas.forEach { p ->
                        val suAspecto = aspecto.copy(ocultos = p.ocultos)
                        AndroidView(
                            factory = { contexto ->
                                FrameLayout(contexto).apply {
                                    val remoto = PintorEscritorio.paraTamano(contexto, p.contenido, suAspecto, SizeF(p.ancho, p.alto))
                                    addView(remoto.apply(contexto, this), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                }
                            },
                            modifier = Modifier.size(p.ancho.dp, p.alto.dp),
                        )
                    }
                }
            }
        }
    }
}
