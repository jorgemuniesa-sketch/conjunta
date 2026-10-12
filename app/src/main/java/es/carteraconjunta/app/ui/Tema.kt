package es.carteraconjunta.app.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.ModoTema

/**
 * Tema de la app (ver docs/DISENO.md): la paleta «Pino y salvia» en claro y oscuro ([EsquemaClaro], [EsquemaOscuro]),
 * una sola familia de letra en dos cortes (Inter Display para las cifras grandes y los títulos, Inter para todo lo
 * demás, siempre con cifras de ancho fijo) y formas redondeadas por jerarquía. [materialYou] usa los colores del sistema en Android 12+, pero
 * los colores con significado (`Conjunta.colores`) son siempre los de la app.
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

/**
 * Inter (OFL, `res/font/inter_*`) en su tamaño óptico de texto: la letra de la interfaz. Neutra, muy legible a tamaño
 * pequeño y con cifras de ancho fijo (`tnum`), para que las columnas de importes no bailen.
 */
val LetraTexto = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/**
 * Inter Display (OFL, `res/font/inter_display_semibold`): el corte de Inter para tamaños grandes, más ceñido y con más
 * contraste. Solo para las cifras grandes (`display*`, `headline*`) y los títulos de pantalla (`titleLarge`), siempre en
 * seminegrita: un solo peso para todo lo grande, para que la jerarquía la diga el tamaño.
 */
val LetraCifras = FontFamily(
    Font(R.font.inter_display_semibold, FontWeight.SemiBold),
)

/** Sin el relleno de fuente de Android: así el texto se alinea con la rejilla de 4 dp y no con la caja de la fuente. */
private val SinRelleno = PlatformTextStyle(includeFontPadding = false)
private val Recortada = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private fun texto(tamano: TextUnit, alto: TextUnit, peso: FontWeight, espaciado: TextUnit = 0.sp) = TextStyle(
    fontFamily = LetraTexto,
    fontWeight = peso,
    fontSize = tamano,
    lineHeight = alto,
    letterSpacing = espaciado,
    fontFeatureSettings = "tnum",
    platformStyle = SinRelleno,
    lineHeightStyle = Recortada,
)

private fun cifras(tamano: TextUnit, alto: TextUnit, peso: FontWeight, espaciado: TextUnit) = TextStyle(
    fontFamily = LetraCifras,
    fontWeight = peso,
    fontSize = tamano,
    lineHeight = alto,
    letterSpacing = espaciado,
    fontFeatureSettings = "tnum",
    platformStyle = SinRelleno,
    lineHeightStyle = Recortada,
)

/**
 * La escala de la app. Los tamaños van en `sp`: crecen con la letra del móvil. Ver la tabla en docs/DISENO.md.
 */
internal val Tipografia = Typography(
    // La cifra protagonista de una pantalla: el patrimonio de Inicio. El espaciado, algo menos de −0,02 em: Inter
    // Display ya viene ceñida y con cifras de ancho fijo más cierre las pega.
    displayLarge = cifras(48.sp, 56.sp, FontWeight.SemiBold, (-1.0).sp),
    displayMedium = cifras(40.sp, 48.sp, FontWeight.SemiBold, (-0.8).sp),
    // La cifra principal de un panel o de una pantalla interior.
    displaySmall = cifras(34.sp, 40.sp, FontWeight.SemiBold, (-0.6).sp),
    headlineLarge = cifras(30.sp, 36.sp, FontWeight.SemiBold, (-0.5).sp),
    headlineMedium = cifras(26.sp, 32.sp, FontWeight.SemiBold, (-0.4).sp),
    headlineSmall = cifras(22.sp, 28.sp, FontWeight.SemiBold, (-0.3).sp),
    // El título de una pestaña o de una pantalla interior.
    titleLarge = cifras(22.sp, 28.sp, FontWeight.SemiBold, (-0.3).sp),
    // El título de una tarjeta: el único texto en seminegrita de una tarjeta, junto a su cifra.
    titleMedium = texto(16.sp, 22.sp, FontWeight.SemiBold, (-0.15).sp),
    // El nombre de una fila y su cifra: en medio peso, para que una lista no sea un bloque de negritas.
    titleSmall = texto(14.sp, 20.sp, FontWeight.Medium, (-0.1).sp),
    bodyLarge = texto(16.sp, 24.sp, FontWeight.Normal, (-0.15).sp),
    bodyMedium = texto(14.sp, 20.sp, FontWeight.Normal, (-0.1).sp),
    bodySmall = texto(12.5.sp, 18.sp, FontWeight.Normal, 0.sp),
    labelLarge = texto(14.sp, 20.sp, FontWeight.Medium, (-0.1).sp),
    labelMedium = texto(12.5.sp, 16.sp, FontWeight.Medium, 0.sp),
    labelSmall = texto(11.5.sp, 16.sp, FontWeight.Medium, 0.1.sp),
)

/**
 * Radios por jerarquía: cuanto más grande y más afuera, más redondo. Lo de dentro de una tarjeta lleva un radio menor
 * que la tarjeta (radio de fuera − relleno), para que las curvas vayan paralelas.
 */
internal val Formas = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Espaciados de la app, en una rejilla de 4 dp: todo se separa con estos valores. */
object Espacio {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** El margen de los lados de cada pantalla. */
    val margen = 16.dp

    /** El relleno de una tarjeta. */
    val relleno = 20.dp

    /** Entre una tarjeta y la siguiente en una pantalla. */
    val entreTarjetas = 16.dp
}

/**
 * Duraciones y curvas de la app (ver *Movimiento* en docs/DISENO.md). Todo lo que se mueve usa estas: así la app entera
 * respira al mismo ritmo.
 */
object Movimiento {
    /** Un cambio de color, un ripple, un chip que se marca. */
    const val CORTO = 120

    /** Un fundido entre dos contenidos, una tarjeta que se despliega. */
    const val MEDIO = 220

    /** Entrar o salir de una pantalla interior. */
    const val LARGO = 340

    /** Un gráfico que se dibuja al aparecer. */
    const val GRAFICO = 900

    /** Para lo que llega: arranca rápido y se posa despacio. */
    val Llegada: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Para lo que se va: arranca despacio y se acelera. */
    val Salida: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    /** Para lo que cambia de sitio sin salir de la pantalla. */
    val Estandar: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
