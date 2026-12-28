package es.carteraconjunta.app.ui

import android.app.UiModeManager
import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.ModoTema
import es.carteraconjunta.core.modelo.Vista

/**
 * Tema de la app (ver docs/DISENO.md), «Bloques»: un fondo tranquilo, tarjetas redondas y el color de la vista que se mira.
 * Dos letras: Gabarito para títulos y cifras, y Figtree para leer.
 *
 * [modo] dice si va en claro, en oscuro o como el móvil; sin decirlo es el que la persona eligió en Ajustes > Apariencia
 * (`Preferencias.tema`). [vista] es la que tiñe la app; sin decirla, la elegida (`Preferencias.vista`). Las dos cambian en
 * cuanto la persona las cambia. Si en el móvil se ha pedido más contraste, los grises y las líneas lo siguen.
 */
@Composable
fun TemaConjunta(modo: ModoTema? = null, vista: Vista? = null, content: @Composable () -> Unit) {
    val oscuro = esTemaOscuro(modo ?: modoElegido())
    val tinta = tintaDe(vista ?: vistaQueTine(), oscuro)
    val contraste = masContraste()
    val colores = remember(oscuro, tinta, contraste) { ColoresConjunta.de(oscuro, tinta, contraste) }
    val esquema = remember(oscuro, tinta, contraste) { esquemaDe(oscuro, tinta, contraste) }
    CompositionLocalProvider(LocalColores provides colores) {
        MaterialTheme(colorScheme = esquema, typography = Tipografia, shapes = Formas) {
            // El texto, en la tinta del modo también donde no hay una Surface debajo (el bloqueo, una prueba suelta).
            CompositionLocalProvider(LocalContentColor provides esquema.onBackground, content = content)
        }
    }
}

/** Si en el móvil se ha pedido más contraste (Android 14 o posterior, en Accesibilidad). Se entera si se cambia con la app abierta. */
@Composable
private fun masContraste(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
    val context = LocalContext.current
    val gestor = remember(context) { context.getSystemService(UiModeManager::class.java) } ?: return false
    var pedido by remember(gestor) { mutableFloatStateOf(runCatching { gestor.contrast }.getOrDefault(0f)) }
    DisposableEffect(gestor) {
        val oyente = UiModeManager.ContrastChangeListener { pedido = it }
        runCatching { gestor.addContrastChangeListener(context.mainExecutor, oyente) }
        onDispose { runCatching { gestor.removeContrastChangeListener(oyente) } }
    }
    // De -1 a 1: 0 es el de siempre; 0,5, el medio, y 1, el alto.
    return pedido >= CONTRASTE_MEDIO
}

private const val CONTRASTE_MEDIO = 0.5f

/** La vista elegida en este móvil. Fuera de la app (una vista previa) no hay preferencias: el total. */
@Composable
private fun vistaQueTine(): Vista {
    val app = LocalContext.current.applicationContext as? AppConjunta ?: return Vista.TOTAL
    return app.preferencias.vista.collectAsStateWithLifecycle().value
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

/** Figtree (OFL, `res/font/figtree_*`), la letra de leer: clara, amable y firme en pequeño. */
val LetraTexto = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

/** Gabarito (OFL, `res/font/gabarito_*`), la de los títulos y las cifras: redonda y con unos números que se reconocen de lejos. */
val LetraCifras = FontFamily(
    Font(R.font.gabarito_medium, FontWeight.Medium),
    Font(R.font.gabarito_semibold, FontWeight.SemiBold),
    Font(R.font.gabarito_bold, FontWeight.Bold),
)

/** Sin el relleno de fuente de Android: así el texto se alinea con la rejilla de 4 dp y no con la caja de la fuente. */
private val SinRelleno = PlatformTextStyle(includeFontPadding = false)
private val Recortada = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private fun estilo(familia: FontFamily, tamano: TextUnit, alto: TextUnit, peso: FontWeight, espaciado: TextUnit, cifras: String) = TextStyle(
    fontFamily = familia,
    fontWeight = peso,
    fontSize = tamano,
    lineHeight = alto,
    letterSpacing = espaciado,
    fontFeatureSettings = cifras,
    platformStyle = SinRelleno,
    lineHeightStyle = Recortada,
)

private fun texto(tamano: TextUnit, alto: TextUnit, peso: FontWeight) = estilo(LetraTexto, tamano, alto, peso, 0.sp, "tnum")

private fun cifras(tamano: TextUnit, alto: TextUnit, peso: FontWeight, espaciado: TextUnit) = estilo(LetraCifras, tamano, alto, peso, espaciado, "pnum")

/** La escala de la app. Los tamaños van en `sp`: crecen con la letra del móvil. Lo que se aprieta la letra va en `em`: si una cifra se encoge para caber, se encoge con ella. Nada baja de 13. Ver docs/DISENO.md. */
internal val Tipografia = Typography(
    // La cifra de una portada: la más grande de su pantalla.
    displayLarge = cifras(68.sp, 72.sp, FontWeight.Bold, (-0.03).em),
    displayMedium = cifras(48.sp, 52.sp, FontWeight.Bold, (-0.028).em),
    displaySmall = cifras(36.sp, 40.sp, FontWeight.Bold, (-0.024).em),
    // Una frase, con lo que importa en negrita.
    headlineLarge = cifras(27.sp, 33.sp, FontWeight.Medium, (-0.01).em),
    headlineMedium = cifras(23.sp, 29.sp, FontWeight.Medium, (-0.008).em),
    // La cifra de una ficha.
    headlineSmall = cifras(25.sp, 30.sp, FontWeight.SemiBold, (-0.018).em),
    // El título de una pantalla.
    titleLarge = cifras(26.sp, 31.sp, FontWeight.SemiBold, (-0.01).em),
    // El título de una tarjeta.
    titleMedium = cifras(21.sp, 26.sp, FontWeight.SemiBold, (-0.005).em),
    // El nombre de una fila.
    titleSmall = texto(16.sp, 21.sp, FontWeight.SemiBold),
    bodyLarge = texto(16.sp, 23.sp, FontWeight.Normal),
    bodyMedium = texto(15.sp, 21.sp, FontWeight.Normal),
    bodySmall = texto(14.sp, 19.sp, FontWeight.Normal),
    labelLarge = texto(15.sp, 20.sp, FontWeight.SemiBold),
    labelMedium = texto(14.sp, 18.sp, FontWeight.Medium),
    labelSmall = texto(13.sp, 17.sp, FontWeight.Medium),
)

/** El importe de una fila: en la letra de las cifras, con todas del mismo ancho para que la columna no baile. */
internal val EstiloImporte = estilo(LetraCifras, 18.sp, 22.sp, FontWeight.SemiBold, (-0.01).em, "tnum")

/** Todo es redondo: cuanto más grande lo que se dibuja, más grande su esquina. */
internal val Formas = Shapes(
    extraSmall = RoundedCornerShape(18.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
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
    val margen = 18.dp

    /** El margen de dentro de una tarjeta, el mismo que el de la pantalla. Los gráficos lo cruzan hasta el borde de la suya. */
    val relleno = margen

    /** Entre una tarjeta y la siguiente. */
    val entreSecciones = 12.dp

    /** Lo que falta debajo del selector de vista fijo, que ya lleva [xs], para quedar a [entreSecciones] de la primera tarjeta. */
    val bajoSelector = 8.dp

    /** Lo que se deja al final de una pantalla para que la barra flotante no tape lo último. */
    val bajoLaBarra = 112.dp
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
