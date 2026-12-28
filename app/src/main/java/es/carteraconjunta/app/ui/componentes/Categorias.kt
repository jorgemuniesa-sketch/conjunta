package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.ColoresConjunta
import es.carteraconjunta.core.modelo.Categoria

/**
 * El icono de cada categoría y el color de su ficha. Los colores van por familias (la casa, la comida, moverse, lo de cada
 * uno…): treinta distintos no se distinguirían, y el icono y el nombre ya dicen cuál es.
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

    /** El bloque de la ficha de [c]. */
    fun bloque(c: Categoria?): Color = when (c) {
        Categoria.VIVIENDA, Categoria.HOGAR, Categoria.SEGUROS -> ColoresConjunta.LILA
        Categoria.SUPERMERCADO, Categoria.MASCOTAS, Categoria.EFECTIVO -> ColoresConjunta.MELOCOTON
        Categoria.RESTAURANTES, Categoria.CUIDADO_PERSONAL, Categoria.REGALOS, Categoria.SALUD -> ColoresConjunta.ROSA
        Categoria.TRANSPORTE, Categoria.COCHE, Categoria.VIAJES -> ColoresConjunta.CIELO
        Categoria.SUMINISTROS, Categoria.TELEFONO, Categoria.SUSCRIPCIONES -> ColoresConjunta.LIMON
        Categoria.COMPRAS, Categoria.ROPA, Categoria.OCIO, Categoria.DEPORTE, Categoria.EDUCACION -> ColoresConjunta.LAGUNA
        Categoria.NOMINA, Categoria.AYUDAS, Categoria.INTERESES, Categoria.VENTAS, Categoria.OTROS_INGRESOS, Categoria.INVERSION -> ColoresConjunta.MENTA
        Categoria.IMPUESTOS, Categoria.COMISIONES, Categoria.BIZUM, Categoria.TRASPASO, Categoria.OTROS_GASTOS, null -> ColoresConjunta.ARENA
    }
}

/** La ficha de la categoría: su icono sobre su color. Acompaña al nombre, que va siempre escrito. */
@Composable
fun IconoCategoria(c: Categoria?, modifier: Modifier = Modifier, tamano: Dp = ANCHO_ICONO) =
    FichaIcono(VisualCategoria.icono(c), VisualCategoria.bloque(c), modifier, tamano)
