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
 * «Dos tintas» (ver docs/DISENO.md): papel, tinta y un color por persona. Azul lo de la persona 1, naranja lo de la
 * persona 2 y, donde se pisan las dos tintas, el ciruela de lo que es de los dos. La app se tiñe de la vista que se mira;
 * en el total, que es de todos, manda la tinta del texto. El verde y el rojo solo dicen lo que gana o pierde la cartera:
 * gastar no es un error y cobrar no es un premio, así que ingresos y gastos van en tinta con su signo.
 *
 * Contrastes (WCAG 2.1) sobre el papel:
 *   claro  — tinta 17,9 · gris 6,3 · azul 6,4 · naranja de texto 5,6 (el vivo, 2,5, solo en dibujos) · ciruela 9,7 ·
 *            gana 5,4 · pierde 5,8
 *   oscuro — tinta 16,6 · gris 8,4 · azul 7,6 · naranja 9,5 · ciruela 9,0 · gana 10,1 · pierde 8,3
 */

/** El fondo de cada modo: el papel. */
internal val PapelClaro = Color(0xFFFFFFFF)
internal val PapelOscuro = Color(0xFF101116)

private val TintaClara = Color(0xFF15171C)
private val TintaOscura = Color(0xFFEFF0F3)

/**
 * La tinta de una vista: la [viva], para dibujos y rellenos grandes, y la [deTexto], la misma o una más oscura que se lee
 * sobre el papel (el naranja vivo no llega), que también es la de los botones, con [encima] para lo que va sobre ella.
 */
@Immutable
data class Tinta(val viva: Color, val deTexto: Color, val encima: Color)

private val UNO_CLARO = Tinta(Color(0xFF2453D6), Color(0xFF2453D6), Color.White)
private val UNO_OSCURO = Tinta(Color(0xFF7EA2FF), Color(0xFF7EA2FF), Color(0xFF0B1533))
private val DOS_CLARO = Tinta(Color(0xFFF08A24), Color(0xFFA94E08), Color.White)
private val DOS_OSCURO = Tinta(Color(0xFFFFA24D), Color(0xFFFFA24D), Color(0xFF2E1600))
private val AMBOS_CLARO = Tinta(Color(0xFF6B2C64), Color(0xFF6B2C64), Color.White)
private val AMBOS_OSCURO = Tinta(Color(0xFFD7A3D0), Color(0xFFD7A3D0), Color(0xFF2F0F2B))

/** La tinta de [vista]: la de esa persona, la de los dos o, en el total, la del texto. */
internal fun tintaDe(vista: Vista, oscuro: Boolean): Tinta = when (vista) {
    Vista.P1 -> if (oscuro) UNO_OSCURO else UNO_CLARO
    Vista.P2 -> if (oscuro) DOS_OSCURO else DOS_CLARO
    Vista.CONJUNTA -> if (oscuro) AMBOS_OSCURO else AMBOS_CLARO
    Vista.TOTAL -> if (oscuro) Tinta(TintaOscura, TintaOscura, PapelOscuro) else Tinta(TintaClara, TintaClara, Color.White)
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
        esquema.copy(onSurfaceVariant = gris, secondary = gris, outline = Color(0xFFA9ADB8), outlineVariant = Color(0xFF7A808D))
    } else {
        esquema.copy(onSurfaceVariant = gris, secondary = gris, outline = Color(0xFF5C606B), outlineVariant = Color(0xFF7C828F))
    }
}

/** El gris de lo secundario con el contraste del móvil subido: 10,5 a 1 sobre el papel blanco y 13 a 1 sobre el negro. */
private val GrisClaroConContraste = Color(0xFF3B3F49)
private val GrisOscuroConContraste = Color(0xFFD3D6DE)

private fun esquemaClaro(t: Tinta) = lightColorScheme(
    primary = t.deTexto,
    onPrimary = t.encima,
    primaryContainer = t.viva.copy(alpha = 0.12f).compositeOver(PapelClaro),
    onPrimaryContainer = TintaClara,
    inversePrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF5C606B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECEEF2),
    onSecondaryContainer = TintaClara,
    tertiary = AMBOS_CLARO.deTexto,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF1E8F0),
    onTertiaryContainer = TintaClara,
    error = Color(0xFFC02A2A),
    onError = Color.White,
    errorContainer = Color(0xFFFBE9E8),
    onErrorContainer = Color(0xFF4A0B0B),
    background = PapelClaro,
    onBackground = TintaClara,
    surface = PapelClaro,
    onSurface = TintaClara,
    surfaceVariant = Color(0xFFECEEF2),
    onSurfaceVariant = Color(0xFF5C606B),
    surfaceTint = Color.Transparent,
    inverseSurface = TintaClara,
    inverseOnSurface = Color.White,
    outline = Color(0xFF858B97),
    outlineVariant = Color(0xFFC9CDD6),
    scrim = Color(0xFF0A0B0E),
    surfaceBright = PapelClaro,
    surfaceDim = Color(0xFFE4E6EB),
    surfaceContainerLowest = PapelClaro,
    surfaceContainerLow = PapelClaro,
    surfaceContainer = Color(0xFFF4F5F8),
    surfaceContainerHigh = PapelClaro,
    surfaceContainerHighest = Color(0xFFE4E6EB),
)

private fun esquemaOscuro(t: Tinta) = darkColorScheme(
    primary = t.deTexto,
    onPrimary = t.encima,
    primaryContainer = t.viva.copy(alpha = 0.18f).compositeOver(PapelOscuro),
    onPrimaryContainer = TintaOscura,
    inversePrimary = TintaClara,
    secondary = Color(0xFFA9ADB8),
    onSecondary = PapelOscuro,
    secondaryContainer = Color(0xFF242731),
    onSecondaryContainer = TintaOscura,
    tertiary = AMBOS_OSCURO.deTexto,
    onTertiary = AMBOS_OSCURO.encima,
    tertiaryContainer = Color(0xFF33222F),
    onTertiaryContainer = TintaOscura,
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0606),
    errorContainer = Color(0xFF3C1A1B),
    onErrorContainer = Color(0xFFFFDAD7),
    background = PapelOscuro,
    onBackground = TintaOscura,
    surface = PapelOscuro,
    onSurface = TintaOscura,
    surfaceVariant = Color(0xFF242731),
    onSurfaceVariant = Color(0xFFA9ADB8),
    surfaceTint = Color.Transparent,
    inverseSurface = TintaOscura,
    inverseOnSurface = TintaClara,
    outline = Color(0xFF767C89),
    outlineVariant = Color(0xFF3A3E4A),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2D37),
    surfaceDim = PapelOscuro,
    surfaceContainerLowest = PapelOscuro,
    surfaceContainerLow = Color(0xFF17191F),
    surfaceContainer = Color(0xFF1A1C23),
    surfaceContainerHigh = Color(0xFF17191F),
    surfaceContainerHighest = Color(0xFF2A2D37),
)

/**
 * Los colores con significado y los de los dibujos. Se leen con `Conjunta.colores`. Ninguno se usa solo: cada color va
 * con un signo, una flecha, un icono o una palabra que dice lo mismo.
 */
@Immutable
data class ColoresConjunta(
    /** La tinta de la vista que se mira, viva: líneas, áreas y barras. Para texto, `MaterialTheme.colorScheme.primary`. */
    val acento: Color,
    /** La tinta de cada persona y la de los dos, para el signo de los círculos ([es.carteraconjunta.app.ui.componentes.Circulos]). */
    val uno: Color,
    val dos: Color,
    val ambos: Color,
    /** Lo que gana la cartera. */
    val positivo: Color,
    val positivoSuave: Color,
    /** Lo que pierde la cartera, un error o borrar algo. */
    val negativo: Color,
    val negativoSuave: Color,
    /** Lo que espera algo de vosotros (un permiso que caduca, un movimiento por revisar): la tinta de los dos. */
    val atencion: Color,
    val atencionSuave: Color,
    /** El reparto de un total, de más a menos: la tinta de la vista cada vez más clara. */
    val series: List<Color>,
    /** La línea finísima entre filas y la columna de los importes. */
    val trazo: Color,
    /** La raya que abre una sección y el eje de un gráfico. */
    val raya: Color,
    /** Lo que falta en una barra y el círculo que no toca. */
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

    companion object {
        /** Cuánto queda de la tinta en cada porción de un reparto. */
        private val PASOS = listOf(1f, 0.74f, 0.54f, 0.38f, 0.26f, 0.17f)

        fun de(oscuro: Boolean, tinta: Tinta, contraste: Boolean = false): ColoresConjunta {
            val colores = deSiempre(oscuro, tinta)
            if (!contraste) return colores
            val gris = if (oscuro) GrisOscuroConContraste else GrisClaroConContraste
            return colores.copy(
                trazo = if (oscuro) Color(0xFF555B69) else Color(0xFFA3A8B4),
                hueco = if (oscuro) Color(0xFF5B6170) else Color(0xFFAEB3BE),
                aportado = gris,
                cuentas = gris,
                neutro = gris,
            )
        }

        private fun deSiempre(oscuro: Boolean, tinta: Tinta): ColoresConjunta {
            val papel = if (oscuro) PapelOscuro else PapelClaro
            val texto = if (oscuro) TintaOscura else TintaClara
            return ColoresConjunta(
                acento = tinta.viva,
                uno = (if (oscuro) UNO_OSCURO else UNO_CLARO).viva,
                dos = (if (oscuro) DOS_OSCURO else DOS_CLARO).viva,
                ambos = if (oscuro) Color(0xFF8E4A86) else Color(0xFF54274F),
                positivo = if (oscuro) Color(0xFF5FD39C) else Color(0xFF0C7A4D),
                positivoSuave = if (oscuro) Color(0xFF17302A) else Color(0xFFE5F3EC),
                negativo = if (oscuro) Color(0xFFFF8A80) else Color(0xFFC02A2A),
                negativoSuave = if (oscuro) Color(0xFF3C1A1B) else Color(0xFFFBE9E8),
                atencion = (if (oscuro) AMBOS_OSCURO else AMBOS_CLARO).deTexto,
                atencionSuave = if (oscuro) Color(0xFF2C1F2A) else Color(0xFFF4EDF3),
                series = PASOS.map { tinta.viva.copy(alpha = it).compositeOver(papel) },
                trazo = if (oscuro) Color(0xFF282B34) else Color(0xFFE1E4EA),
                raya = texto,
                hueco = if (oscuro) Color(0xFF363A45) else Color(0xFFD9DBE1),
                cuentas = if (oscuro) Color(0xFF8A909C) else Color(0xFF7C828F),
                cartera = tinta.viva,
                patrimonio = texto,
                aportado = if (oscuro) Color(0xFF8A909C) else Color(0xFF7C828F),
                neutro = if (oscuro) Color(0xFFA9ADB8) else Color(0xFF5C606B),
            )
        }
    }
}

internal val LocalColores = staticCompositionLocalOf { ColoresConjunta.de(oscuro = false, tintaDe(Vista.TOTAL, oscuro = false)) }

/** Acceso corto a los colores con significado: `Conjunta.colores.positivo`. */
object Conjunta {
    val colores: ColoresConjunta
        @Composable @ReadOnlyComposable get() = LocalColores.current
}
