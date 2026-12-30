package es.carteraconjunta.app.capturas

import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * El icono de la app tal como lo pinta Android desde sus recursos: con las formas que le dan los móviles y a los tamaños en
 * que se ve, el de un solo color, el del arranque, la marca de la barra de estado y el logo de dentro. Cómo se ejecutan, en
 * [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasIconoTest : CapturasBase() {

    @Test
    fun icono() {
        val icono = app.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        escena({
            Column(
                Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF24344F), Color(0xFF6B5B7B), Color(0xFF2E5D5A)))).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Capas(icono, 160.dp, RoundedCornerShape(percent = 27))
                    Capas(icono, 160.dp, CircleShape)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Capas(icono, 60.dp, RoundedCornerShape(percent = 27))
                    Capas(icono, 60.dp, CircleShape)
                    Capas(icono, 40.dp, RoundedCornerShape(percent = 27))
                    UnColor(icono, 60.dp, Color(0xFF2B3A57), Color(0xFFC9D8FF))
                    UnColor(icono, 60.dp, Color(0xFFDDE5C8), Color(0xFF3B4A21))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dibujo(app.getDrawable(R.drawable.ic_marca)!!, 24.dp, Color.White)
                    Dibujo(app.getDrawable(R.drawable.ic_marca)!!, 72.dp, Color.White)
                    Dibujo(app.getDrawable(R.drawable.arranque_marca)!!, 150.dp, fondo = Color(0xFF6B35E8), forma = CircleShape)
                }
                LogoConjunta(180.dp)
            }
        }) { foto("icono") }
    }

    /** El fondo y el frente, ampliados como los pone el móvil: de los 108 se ven los 72 del centro. */
    @Composable
    private fun Capas(icono: AdaptiveIconDrawable, lado: Dp, forma: Shape) = Canvas(Modifier.size(lado).clip(forma)) {
        val sobra = (size.width * 0.25f).toInt()
        drawIntoCanvas { lienzo ->
            listOf(icono.background, icono.foreground).forEach {
                it.setBounds(-sobra, -sobra, size.width.toInt() + sobra, size.height.toInt() + sobra)
                it.draw(lienzo.nativeCanvas)
            }
        }
    }

    @Composable
    private fun UnColor(icono: AdaptiveIconDrawable, lado: Dp, fondo: Color, tinta: Color) = Canvas(Modifier.size(lado).clip(CircleShape).background(fondo)) {
        val sobra = (size.width * 0.25f).toInt()
        drawIntoCanvas { lienzo ->
            icono.monochrome!!.mutate().apply {
                setTint(tinta.toArgb())
                setBounds(-sobra, -sobra, size.width.toInt() + sobra, size.height.toInt() + sobra)
                draw(lienzo.nativeCanvas)
            }
        }
    }

    @Composable
    private fun Dibujo(dibujo: Drawable, lado: Dp, tinta: Color? = null, fondo: Color = Color.Transparent, forma: Shape = RoundedCornerShape(0.dp)) =
        Canvas(Modifier.size(lado).clip(forma).background(fondo)) {
            drawIntoCanvas { lienzo ->
                dibujo.mutate().apply {
                    if (tinta != null) setTint(tinta.toArgb())
                    setBounds(0, 0, size.width.toInt(), size.height.toInt())
                    draw(lienzo.nativeCanvas)
                }
            }
        }
}
