package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.core.modelo.Categoria

/**
 * El icono de cada categoría. No llevan color: treinta colores distintos no se distinguen ni se recuerdan, y el color aquí
 * dice de quién es el dinero.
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
}

/** Con lo que se pinta una categoría en una barra: la tinta de la vista. Cuál es lo dicen su nombre y su icono. */
@Composable
@ReadOnlyComposable
fun colorCategoria(@Suppress("UNUSED_PARAMETER") c: Categoria?): Color = Conjunta.colores.acento

/** El icono de la categoría, en gris: acompaña al nombre y no compite con los importes. */
@Composable
fun IconoCategoria(c: Categoria?, modifier: Modifier = Modifier, tamano: Dp = 40.dp) =
    IconoCirculo(VisualCategoria.icono(c), MaterialTheme.colorScheme.onSurfaceVariant, modifier, tamano)
