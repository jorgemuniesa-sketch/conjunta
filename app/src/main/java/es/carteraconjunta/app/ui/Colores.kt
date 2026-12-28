package es.carteraconjunta.app.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import es.carteraconjunta.core.modelo.Vista

/*
 * «Bloques» (ver docs/DISENO.md): un fondo tranquilo, tarjetas redondas y bloques de color vivo para lo que importa. Cada uno
 * tiene el suyo: cielo la persona 1, melocotón la persona 2, limón lo de la cuenta conjunta y lila el total. Los bloques son
 * los mismos de día y de noche, siempre con texto [Noche] encima; lo que cambia es el fondo. La menta es dinero que entra o
 * que crece; el rosa pide que se mire algo, y el rojo es un problema o una pérdida.
 *
 * El pastel de un bloque no se lee sobre blanco: de día, el texto y las líneas van en una versión más honda del mismo color
 * ([Tinta]). `ContrasteTest` comprueba que todo lo que se lee llega a 4,5 a 1.
 */

/** Lo que se escribe encima de un bloque de color, en los dos temas. */
val Noche = Color(0xFF1B1626)

/** El fondo de la app en cada modo. */
internal val PapelClaro = Color(0xFFF2EFF7)
internal val PapelOscuro = Color(0xFF16131C)

/** Una tarjeta, que descansa sobre el fondo, y lo que va dentro de ella un punto por encima. */
private val TarjetaClara = Color(0xFFFFFFFF)
private val TarjetaOscura = Color(0xFF231F2D)
private val AltoClaro = Color(0xFFEBE6F3)
private val AltoOscuro = Color(0xFF322C3F)

private val TintaOscura = Color(0xFFF8F5FC)
private val GrisClaro = Color(0xFF625B73)
private val GrisOscuro = Color(0xFFB0A8C0)

private val Lila = Color(0xFFCBB8FF)
private val Cielo = Color(0xFF9FD0FF)
private val Melocoton = Color(0xFFFFB492)
private val Limon = Color(0xFFF5DF76)
private val Menta = Color(0xFFA9EBC4)
private val Rosa = Color(0xFFFFC7DE)
private val Arena = Color(0xFFDDD3C2)
private val Laguna = Color(0xFF9FE3E0)

/**
 * El color de una vista: el [bloque], para las superficies de color y lo elegido, con [Noche] encima; el [vivo], para líneas y
 * barras sobre una tarjeta, y el [deTexto], para lo que se lee y se toca. De noche son el mismo; de día, cada uno más hondo.
 * [encima] es lo que se lee sobre [deTexto].
 */
@Immutable
data class Tinta(val bloque: Color, val vivo: Color, val deTexto: Color, val encima: Color)

private fun deNoche(color: Color) = Tinta(color, color, color, Noche)

/** El color de [vista]: el de esa persona, el de la conjunta o el del total. */
internal fun tintaDe(vista: Vista, oscuro: Boolean): Tinta = when (vista) {
    Vista.P1 -> if (oscuro) deNoche(Cielo) else Tinta(Cielo, Color(0xFF3E97EC), Color(0xFF1A5C9E), Color.White)
    Vista.P2 -> if (oscuro) deNoche(Melocoton) else Tinta(Melocoton, Color(0xFFF27C4B), Color(0xFF9C3F15), Color.White)
    Vista.CONJUNTA -> if (oscuro) deNoche(Limon) else Tinta(Limon, Color(0xFFDDB116), Color(0xFF6D5400), Color.White)
    Vista.TOTAL -> if (oscuro) deNoche(Lila) else Tinta(Lila, Color(0xFF8E6BF1), Color(0xFF6039C4), Color.White)
}

/**
 * El esquema de Material con la [tinta] de la vista: lo que se puede tocar va en ella. Con [contraste], el de quien ha pedido más
 * contraste en su móvil: los grises se acercan a la tinta y los bordes se ven.
 */
internal fun esquemaDe(oscuro: Boolean, tinta: Tinta, contraste: Boolean = false): ColorScheme {
    val esquema = if (oscuro) esquemaOscuro(tinta) else esquemaClaro(tinta)
    if (!contraste) return esquema
    val gris = if (oscuro) GrisOscuroConContraste else GrisClaroConContraste
    return if (oscuro) {
        esquema.copy(onSurfaceVariant = gris, secondary = gris, outline = Color(0xFFB6AEC6), outlineVariant = Color(0xFF8A829A))
    } else {
        esquema.copy(onSurfaceVariant = gris, secondary = gris, outline = Color(0xFF5B546B), outlineVariant = Color(0xFF7D768D))
    }
}

/** El gris de lo secundario con el contraste del móvil subido: más de 9 a 1 sobre el fondo. */
private val GrisClaroConContraste = Color(0xFF3D374C)
private val GrisOscuroConContraste = Color(0xFFDCD5E8)

private fun esquemaClaro(t: Tinta) = lightColorScheme(
    primary = t.deTexto,
    onPrimary = t.encima,
    primaryContainer = t.bloque,
    onPrimaryContainer = Noche,
    inversePrimary = t.bloque,
    secondary = GrisClaro,
    onSecondary = Color.White,
    secondaryContainer = AltoClaro,
    onSecondaryContainer = Noche,
    tertiary = Color(0xFF1B7A4C),
    onTertiary = Color.White,
    tertiaryContainer = Menta,
    onTertiaryContainer = Noche,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFE1DE),
    onErrorContainer = Color(0xFF4A0B0B),
    background = PapelClaro,
    onBackground = Noche,
    surface = PapelClaro,
    onSurface = Noche,
    surfaceVariant = AltoClaro,
    onSurfaceVariant = GrisClaro,
    surfaceTint = Color.Transparent,
    inverseSurface = Noche,
    inverseOnSurface = Color.White,
    outline = Color(0xFF857D97),
    outlineVariant = Color(0xFFD3CBE0),
    scrim = Color(0xFF0E0B14),
    surfaceBright = TarjetaClara,
    surfaceDim = AltoClaro,
    surfaceContainerLowest = TarjetaClara,
    surfaceContainerLow = TarjetaClara,
    surfaceContainer = AltoClaro,
    surfaceContainerHigh = TarjetaClara,
    surfaceContainerHighest = AltoClaro,
)

private fun esquemaOscuro(t: Tinta) = darkColorScheme(
    primary = t.deTexto,
    onPrimary = t.encima,
    primaryContainer = t.bloque,
    onPrimaryContainer = Noche,
    inversePrimary = Color(0xFF6039C4),
    secondary = GrisOscuro,
    onSecondary = Noche,
    secondaryContainer = AltoOscuro,
    onSecondaryContainer = TintaOscura,
    tertiary = Menta,
    onTertiary = Noche,
    tertiaryContainer = Color(0xFF21402F),
    onTertiaryContainer = TintaOscura,
    error = Color(0xFFFF9A94),
    onError = Color(0xFF3B0606),
    errorContainer = Color(0xFF4A2327),
    onErrorContainer = Color(0xFFFFDAD7),
    background = PapelOscuro,
    onBackground = TintaOscura,
    surface = PapelOscuro,
    onSurface = TintaOscura,
    surfaceVariant = AltoOscuro,
    onSurfaceVariant = GrisOscuro,
    surfaceTint = Color.Transparent,
    inverseSurface = TintaOscura,
    inverseOnSurface = Noche,
    outline = Color(0xFF857D97),
    outlineVariant = Color(0xFF4A4259),
    scrim = Color(0xFF000000),
    surfaceBright = AltoOscuro,
    surfaceDim = PapelOscuro,
    surfaceContainerLowest = PapelOscuro,
    surfaceContainerLow = TarjetaOscura,
    surfaceContainer = AltoOscuro,
    surfaceContainerHigh = TarjetaOscura,
    surfaceContainerHighest = AltoOscuro,
)

/**
 * Los colores con significado y los de los dibujos. Se leen con `Conjunta.colores`. Ninguno se usa solo: cada color va
 * con un signo, una flecha, un icono o una palabra que dice lo mismo.
 */
@Immutable
data class ColoresConjunta(
    /** El bloque de color de la vista que se mira, con [Noche] encima: la portada, lo elegido, el botón principal. */
    val bloque: Color,
    /** El color de la vista en líneas, áreas y barras sobre una tarjeta. Para texto, `MaterialTheme.colorScheme.primary`. */
    val acento: Color,
    /** El bloque de cada persona, el de la cuenta conjunta y el del total. */
    val uno: Color,
    val dos: Color,
    val conjunta: Color,
    val total: Color,
    /** Donde se pisan los dos círculos de la marca. */
    val ambos: Color,
    /** Dinero que entra o que crece. [menta] es su bloque; este, para texto. */
    val positivo: Color,
    val positivoSuave: Color,
    val menta: Color,
    /** Lo que pierde la cartera, un error o borrar algo. */
    val negativo: Color,
    val negativoSuave: Color,
    /** Lo que espera algo de vosotros: un permiso que caduca, un movimiento por revisar. */
    val atencion: Color,
    val atencionSuave: Color,
    /** El reparto de un total en partes, cada una con su bloque. */
    val series: List<Color>,
    /** La línea finísima que separa, cuando hace falta. */
    val trazo: Color,
    /** El eje de un gráfico y la marca de una barra. */
    val raya: Color,
    /** Lo que falta en una barra. */
    val hueco: Color,
    /** Lo que hay en las cuentas, frente a la [cartera], en los dibujos. */
    val cuentas: Color,
    val cartera: Color,
    val patrimonio: Color,
    /** Lo aportado, frente a lo que vale, en los gráficos: siempre gris y a trazos. */
    val aportado: Color,
    /** Lo que no es ni ganancia ni pérdida: traspasos, inversión, lo neutro. */
    val neutro: Color,
) {
    fun serie(indice: Int): Color = series[indice % series.size]

    /** El bloque de [vista]. */
    fun de(vista: Vista): Color = when (vista) {
        Vista.P1 -> uno
        Vista.P2 -> dos
        Vista.CONJUNTA -> conjunta
        Vista.TOTAL -> total
    }

    companion object {
        fun de(oscuro: Boolean, tinta: Tinta, contraste: Boolean = false): ColoresConjunta {
            val colores = deSiempre(oscuro, tinta)
            if (!contraste) return colores
            val gris = if (oscuro) GrisOscuroConContraste else GrisClaroConContraste
            return colores.copy(
                trazo = if (oscuro) Color(0xFF6A627A) else Color(0xFFA79FB6),
                hueco = if (oscuro) Color(0xFF5E566E) else Color(0xFFBDB5CB),
                aportado = gris,
                neutro = gris,
            )
        }

        private fun deSiempre(oscuro: Boolean, tinta: Tinta): ColoresConjunta {
            val texto = if (oscuro) TintaOscura else Noche
            return ColoresConjunta(
                bloque = tinta.bloque,
                acento = tinta.vivo,
                uno = Cielo,
                dos = Melocoton,
                conjunta = Limon,
                total = Lila,
                ambos = Color(0xFFFFDBE6),
                positivo = if (oscuro) Menta else Color(0xFF14693F),
                positivoSuave = if (oscuro) Color(0xFF21402F) else Color(0xFFDDF7E8),
                menta = Menta,
                negativo = if (oscuro) Color(0xFFFF9A94) else Color(0xFFB3261E),
                negativoSuave = if (oscuro) Color(0xFF4A2327) else Color(0xFFFFE1DE),
                atencion = if (oscuro) Color(0xFFFFA9CC) else Color(0xFF9E1F5C),
                atencionSuave = if (oscuro) Color(0xFF45263A) else Color(0xFFFFE3EF),
                series = SERIES,
                trazo = if (oscuro) Color(0xFF342E41) else AltoClaro,
                raya = texto,
                hueco = if (oscuro) Color(0xFF3B3449) else Color(0xFFE2DBEC),
                cuentas = if (oscuro) Lila else Color(0xFF8E6BF1),
                cartera = if (oscuro) Menta else Color(0xFF2FAE6E),
                patrimonio = tinta.vivo,
                aportado = if (oscuro) Color(0xFF9A92AA) else Color(0xFF7B738C),
                neutro = if (oscuro) GrisOscuro else GrisClaro,
            )
        }

        private val SERIES = listOf(Lila, Melocoton, Cielo, Limon, Rosa, Menta, Laguna, Arena)

        /** Los bloques de las categorías, por familias (ver [es.carteraconjunta.app.ui.componentes.VisualCategoria]). */
        internal val LILA = Lila
        internal val CIELO = Cielo
        internal val MELOCOTON = Melocoton
        internal val LIMON = Limon
        internal val MENTA = Menta
        internal val ROSA = Rosa
        internal val ARENA = Arena
        internal val LAGUNA = Laguna
    }
}

/** [this] apagado sobre [fondo]: un bloque que ya ha pasado o que no toca. */
internal fun Color.apagadoSobre(fondo: Color, cuanto: Float = 0.35f): Color = copy(alpha = cuanto).compositeOver(fondo)

internal val LocalColores = staticCompositionLocalOf { ColoresConjunta.de(oscuro = false, tintaDe(Vista.TOTAL, oscuro = false)) }

/** Acceso corto a los colores con significado: `Conjunta.colores.positivo`. */
object Conjunta {
    val colores: ColoresConjunta
        @Composable @ReadOnlyComposable get() = LocalColores.current
}
