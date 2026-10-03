package es.carteraconjunta.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.ModoTema

/**
 * Tema de la app: paleta propia en claro y oscuro (ver [EsquemaClaro]), tipografía con jerarquía y cifras de ancho
 * fijo para que los importes se alineen, y formas redondeadas. [materialYou] usa los colores del sistema en Android 12+,
 * pero los colores de ganancia, pérdida y estimado son siempre los de la app.
 *
 * [modo] dice si va en claro, en oscuro o como el móvil. Sin decirlo es el que la persona eligió en Ajustes >
 * Apariencia (`Preferencias.tema`), y cambia en cuanto ella lo cambia.
 */
@Composable
fun TemaConjunta(materialYou: Boolean = false, modo: ModoTema? = null, content: @Composable () -> Unit) {
    val oscuro = esTemaOscuro(modo ?: modoElegido())
    val context = LocalContext.current
    val esquema = when {
        materialYou && android.os.Build.VERSION.SDK_INT >= 31 ->
            if (oscuro) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        oscuro -> EsquemaOscuro
        else -> EsquemaClaro
    }
    CompositionLocalProvider(LocalColores provides if (oscuro) ColoresConjunta.OSCUROS else ColoresConjunta.CLAROS) {
        MaterialTheme(colorScheme = esquema, typography = Tipografia, shapes = Formas, content = content)
    }
}

/** true si con [modo] la app se pinta en oscuro: el del sistema sigue al móvil. */
@Composable
fun esTemaOscuro(modo: ModoTema): Boolean = when (modo) {
    ModoTema.SISTEMA -> isSystemInDarkTheme()
    ModoTema.CLARO -> false
    ModoTema.OSCURO -> true
}

/** El tema elegido en este móvil. Fuera de la app (una vista previa) no hay preferencias: el del sistema. */
@Composable
private fun modoElegido(): ModoTema {
    val app = LocalContext.current.applicationContext as? AppConjunta ?: return ModoTema.SISTEMA
    return app.preferencias.tema.collectAsStateWithLifecycle().value
}

/** Cifras tabulares: todas las cifras miden lo mismo y las columnas de importes no bailan. */
private fun TextStyle.cifras(peso: FontWeight? = fontWeight) = copy(fontFeatureSettings = "tnum", fontWeight = peso)

private val base = Typography()

internal val Tipografia = Typography(
    displayLarge = base.displayLarge.cifras(),
    displayMedium = base.displayMedium.cifras(FontWeight.SemiBold),
    displaySmall = base.displaySmall.cifras(FontWeight.SemiBold).copy(letterSpacing = (-0.5).sp),
    headlineLarge = base.headlineLarge.cifras(FontWeight.SemiBold),
    headlineMedium = base.headlineMedium.cifras(FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.cifras(FontWeight.SemiBold),
    titleLarge = base.titleLarge.cifras(FontWeight.SemiBold),
    titleMedium = base.titleMedium.cifras(FontWeight.SemiBold),
    titleSmall = base.titleSmall.cifras(FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.cifras(),
    bodyMedium = base.bodyMedium.cifras(),
    bodySmall = base.bodySmall.cifras(),
    labelLarge = base.labelLarge.cifras(FontWeight.SemiBold),
    labelMedium = base.labelMedium.cifras(),
    labelSmall = base.labelSmall.cifras(),
)

internal val Formas = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Espaciados de la app: todo se separa con estos valores. */
object Espacio {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}
