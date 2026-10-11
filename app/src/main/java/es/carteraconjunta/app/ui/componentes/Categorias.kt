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

/**
 * Icono y color de cada categoría, en claro y en oscuro. Sin categoría: gris con puntos suspensivos.
 *
 * Los colores van por familias para que se distingan en el donut del análisis: la comida en naranjas y rojos, la casa
 * en marrones y amarillo, moverse en azules y cian, comprar en rosas y violetas, el tiempo libre en magentas y verde
 * lima, y lo de los bancos en grises. Los ingresos, en verdes, con las ayudas en azul y las ventas en dorado.
 */
object VisualCategoria {

    @DrawableRes
    fun icono(c: Categoria?): Int = when (c) {
        Categoria.SUPERMERCADO -> R.drawable.ic_cat_supermercado
        Categoria.RESTAURANTES -> R.drawable.ic_cat_restaurantes
        Categoria.VIVIENDA -> R.drawable.ic_cat_vivienda
        Categoria.SUMINISTROS -> R.drawable.ic_cat_suministros
        Categoria.HOGAR -> R.drawable.ic_cat_hogar
        Categoria.TELEFONO -> R.drawable.ic_cat_telefono
        Categoria.SEGUROS -> R.drawable.ic_cat_seguros
        Categoria.TRANSPORTE -> R.drawable.ic_cat_transporte
        Categoria.COCHE -> R.drawable.ic_cat_coche
        Categoria.VIAJES -> R.drawable.ic_cat_viajes
        Categoria.COMPRAS -> R.drawable.ic_cat_compras
        Categoria.ROPA -> R.drawable.ic_cat_ropa
        Categoria.CUIDADO_PERSONAL -> R.drawable.ic_cat_cuidado_personal
        Categoria.OCIO -> R.drawable.ic_cat_ocio
        Categoria.DEPORTE -> R.drawable.ic_cat_deporte
        Categoria.SUSCRIPCIONES -> R.drawable.ic_cat_suscripciones
        Categoria.REGALOS -> R.drawable.ic_cat_regalos
        Categoria.SALUD -> R.drawable.ic_cat_salud
        Categoria.EDUCACION -> R.drawable.ic_cat_educacion
        Categoria.MASCOTAS -> R.drawable.ic_cat_mascotas
        Categoria.IMPUESTOS -> R.drawable.ic_cat_impuestos
        Categoria.COMISIONES -> R.drawable.ic_cat_comisiones
        Categoria.EFECTIVO -> R.drawable.ic_cat_efectivo
        Categoria.BIZUM -> R.drawable.ic_cat_bizum
        Categoria.NOMINA -> R.drawable.ic_cat_nomina
        Categoria.AYUDAS -> R.drawable.ic_cat_ayudas
        Categoria.INTERESES -> R.drawable.ic_cat_intereses
        Categoria.VENTAS -> R.drawable.ic_cat_ventas
        Categoria.INVERSION -> R.drawable.ic_cat_inversion
        Categoria.TRASPASO -> R.drawable.ic_cat_traspaso
        Categoria.OTROS_INGRESOS -> R.drawable.ic_cat_otros_ingresos
        Categoria.OTROS_GASTOS, null -> R.drawable.ic_cat_otros_gastos
    }

    /** Color de la categoría: tonos medios en claro y claros en oscuro, legibles sobre el fondo de cada modo. */
    fun color(c: Categoria?, oscuro: Boolean): Color {
        val (claro, enOscuro) = when (c) {
            Categoria.SUPERMERCADO -> 0xFFB45F0E to 0xFFF5A55A
            Categoria.RESTAURANTES -> 0xFFC2452D to 0xFFFF8E7A
            Categoria.VIVIENDA -> 0xFF86601C to 0xFFE3B86A
            Categoria.SUMINISTROS -> 0xFF9A7400 to 0xFFF2CE4E
            Categoria.HOGAR -> 0xFF8F4F3A to 0xFFE0A28C
            Categoria.TELEFONO -> 0xFF5056C4 to 0xFFA3A8F5
            Categoria.SEGUROS -> 0xFF4A6A8A to 0xFF9DB7D1
            Categoria.TRANSPORTE -> 0xFF2F6FC4 to 0xFF82B4F2
            Categoria.COCHE -> 0xFF24477A to 0xFF8FAEDB
            Categoria.VIAJES -> 0xFF087F8C to 0xFF5CD0DB
            Categoria.COMPRAS -> 0xFFC2457E to 0xFFF28CBC
            Categoria.ROPA -> 0xFF6A45B8 to 0xFFB9A6F5
            Categoria.CUIDADO_PERSONAL -> 0xFFB83E9E to 0xFFF09BDA
            Categoria.OCIO -> 0xFF8E2F9E to 0xFFD99BEA
            Categoria.DEPORTE -> 0xFF3F8A1F to 0xFF98D67A
            Categoria.SUSCRIPCIONES -> 0xFF8A4FC2 to 0xFFC9A3F2
            Categoria.REGALOS -> 0xFFAF2F5F to 0xFFF28FAE
            Categoria.SALUD -> 0xFFC23B4E to 0xFFF58D9B
            Categoria.EDUCACION -> 0xFF0F7563 to 0xFF6CD3BE
            Categoria.MASCOTAS -> 0xFF7A6A12 to 0xFFD5C46A
            Categoria.IMPUESTOS -> 0xFF6D5E50 to 0xFFC2B3A3
            Categoria.COMISIONES -> 0xFF5D5A80 to 0xFFB1AED6
            Categoria.EFECTIVO -> 0xFF5E7A22 to 0xFFB7CB6E
            Categoria.BIZUM -> 0xFF1A7FA3 to 0xFF6CC6E6
            Categoria.NOMINA -> 0xFF17784A to 0xFF6FD8A0
            Categoria.AYUDAS -> 0xFF2E6DA4 to 0xFF8AB8E8
            Categoria.INTERESES -> 0xFF0F7C78 to 0xFF5FD3C8
            Categoria.VENTAS -> 0xFF9A6A00 to 0xFFEDC060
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
