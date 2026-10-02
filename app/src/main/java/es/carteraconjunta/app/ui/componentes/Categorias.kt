package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.R
import es.carteraconjunta.core.modelo.Categoria

/** Icono y color de cada categoría, en claro y en oscuro. Sin categoría: gris con puntos suspensivos. */
object VisualCategoria {

    @DrawableRes
    fun icono(c: Categoria?): Int = when (c) {
        Categoria.NOMINA -> R.drawable.ic_cat_nomina
        Categoria.INTERESES -> R.drawable.ic_cat_intereses
        Categoria.SUPERMERCADO -> R.drawable.ic_cat_supermercado
        Categoria.RESTAURANTES -> R.drawable.ic_cat_restaurantes
        Categoria.TRANSPORTE -> R.drawable.ic_cat_transporte
        Categoria.HOGAR -> R.drawable.ic_inicio
        Categoria.TELEFONO -> R.drawable.ic_cat_telefono
        Categoria.SUSCRIPCIONES -> R.drawable.ic_cat_suscripciones
        Categoria.COMPRAS -> R.drawable.ic_cat_compras
        Categoria.SALUD -> R.drawable.ic_cat_salud
        Categoria.SEGUROS -> R.drawable.ic_cat_seguros
        Categoria.IMPUESTOS -> R.drawable.ic_cat_impuestos
        Categoria.EFECTIVO -> R.drawable.ic_cat_efectivo
        Categoria.BIZUM -> R.drawable.ic_cat_bizum
        Categoria.INVERSION -> R.drawable.ic_cat_inversion
        Categoria.TRASPASO -> R.drawable.ic_cat_traspaso
        Categoria.OTROS_INGRESOS -> R.drawable.ic_cat_otros_ingresos
        Categoria.OTROS_GASTOS, null -> R.drawable.ic_cat_otros_gastos
    }

    /** Color de la categoría: tonos medios en claro y claros en oscuro, legibles sobre el fondo de cada modo. */
    fun color(c: Categoria?, oscuro: Boolean): Color {
        val (claro, enOscuro) = when (c) {
            Categoria.NOMINA -> 0xFF17784A to 0xFF6FD8A0
            Categoria.INTERESES -> 0xFF0F7C78 to 0xFF5FD3C8
            Categoria.SUPERMERCADO -> 0xFFB45F0E to 0xFFF5A55A
            Categoria.RESTAURANTES -> 0xFFC2452D to 0xFFFF8E7A
            Categoria.TRANSPORTE -> 0xFF2F6FC4 to 0xFF82B4F2
            Categoria.HOGAR -> 0xFF86601C to 0xFFE3B86A
            Categoria.TELEFONO -> 0xFF5056C4 to 0xFFA3A8F5
            Categoria.SUSCRIPCIONES -> 0xFF8A4FC2 to 0xFFC9A3F2
            Categoria.COMPRAS -> 0xFFC2457E to 0xFFF28CBC
            Categoria.SALUD -> 0xFFC23B4E to 0xFFF58D9B
            Categoria.SEGUROS -> 0xFF4A6A8A to 0xFF9DB7D1
            Categoria.IMPUESTOS -> 0xFF6D5E50 to 0xFFC2B3A3
            Categoria.EFECTIVO -> 0xFF5E7A22 to 0xFFB7CB6E
            Categoria.BIZUM -> 0xFF1A7FA3 to 0xFF6CC6E6
            Categoria.INVERSION -> 0xFF1F5B4A to 0xFF8FD3BC
            Categoria.TRASPASO -> 0xFF5B6B79 to 0xFFA9B6C2
            Categoria.OTROS_INGRESOS -> 0xFF2E7D55 to 0xFF8ED6A8
            Categoria.OTROS_GASTOS, null -> 0xFF6F7975 to 0xFFA9B3AE
        }
        return Color(if (oscuro) enOscuro else claro)
    }
}

@Composable
@ReadOnlyComposable
fun colorCategoria(c: Categoria?): Color = VisualCategoria.color(c, esOscuro())

/** El icono de la categoría en su círculo de color. */
@Composable
fun IconoCategoria(c: Categoria?, modifier: Modifier = Modifier, tamano: Dp = 40.dp) =
    IconoCirculo(VisualCategoria.icono(c), colorCategoria(c), modifier, tamano)
