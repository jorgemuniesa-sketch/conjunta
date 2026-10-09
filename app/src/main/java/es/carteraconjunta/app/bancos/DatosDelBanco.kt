package es.carteraconjunta.app.bancos

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.core.categorias.SegunElBanco
import es.carteraconjunta.core.categorias.TipoOperacion
import es.carteraconjunta.core.modelo.Movimiento

/*
 * Lo que el banco dice de un movimiento además de su texto: el tipo de operación (`bank_transaction_code`) y, si es un
 * pago con tarjeta, el tipo de comercio (MCC). Muchos bancos no lo dan; Trade Republic, que no da concepto, puede darlo.
 */

/** Si el banco ha dado algo de [m] que [DatosDelBanco] pueda enseñar. */
fun hayDatosDelBanco(m: Movimiento): Boolean = m.mcc != null || m.codigoBanco != null

/**
 * Lo que dice el banco de [movimiento], en una fila: «Pago con tarjeta · Restaurantes (MCC 5812)», «Retirada de
 * efectivo», «Compra de valores»… con un icono del tipo de operación. No pinta nada si el banco no ha dado ninguno de
 * los dos datos ([hayDatosDelBanco]).
 *
 * Está hecha para ir como una fila más de la tarjeta del detalle de un movimiento (`movimientos/HojaDetalle.kt`), con
 * el mismo relleno que sus filas (`Dato`): detrás de la de la cuenta, con su separador delante,
 * `if (hayDatosDelBanco(m)) { Separador(); DatosDelBanco(m) }`.
 */
@Composable
fun DatosDelBanco(movimiento: Movimiento, modifier: Modifier = Modifier) {
    val texto = textoDatosDelBanco(movimiento) ?: return
    Row(
        modifier.fillMaxWidth().padding(horizontal = Espacio.l, vertical = Espacio.m).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(iconoOperacion(SegunElBanco.operacion(movimiento)), MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.bancos_datos_titulo),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(texto, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/**
 * «Pago con tarjeta · Restaurantes (MCC 5812)»: el tipo de operación (o la descripción del banco) y el tipo de comercio
 * con su código. Si no se entiende nada, el código tal cual («Código del banco 017/02»). null si el banco no dio nada.
 */
@Composable
internal fun textoDatosDelBanco(m: Movimiento): String? {
    if (!hayDatosDelBanco(m)) return null
    val operacion = SegunElBanco.nombreOperacion(m)
    val comercio = m.mcc?.let { mcc ->
        SegunElBanco.tipoDeComercio(m)?.let { stringResource(R.string.bancos_datos_comercio, it.descripcion.replaceFirstChar(Char::uppercaseChar), mcc) }
            ?: stringResource(R.string.bancos_datos_mcc, mcc)
    }
    val partes = listOfNotNull(operacion, comercio)
    if (partes.isNotEmpty()) return partes.joinToString(" · ")
    val codigo = SegunElBanco.codigo(m) ?: return null
    return stringResource(R.string.bancos_datos_codigo, listOfNotNull(codigo.codigo, codigo.subcodigo).joinToString("/"))
}

@DrawableRes
private fun iconoOperacion(operacion: TipoOperacion?): Int = when (operacion) {
    TipoOperacion.PAGO_TARJETA -> R.drawable.ic_bancos_tarjeta
    TipoOperacion.RETIRADA_EFECTIVO -> R.drawable.ic_cat_efectivo
    TipoOperacion.TRANSFERENCIA -> R.drawable.ic_cat_traspaso
    TipoOperacion.RECIBO -> R.drawable.ic_calendario
    TipoOperacion.BIZUM -> R.drawable.ic_cat_bizum
    TipoOperacion.NOMINA -> R.drawable.ic_cat_nomina
    TipoOperacion.INTERESES, TipoOperacion.DIVIDENDOS -> R.drawable.ic_cat_intereses
    TipoOperacion.VALORES -> R.drawable.ic_cat_inversion
    TipoOperacion.COMISION -> R.drawable.ic_cat_otros_gastos
    TipoOperacion.IMPUESTOS -> R.drawable.ic_cat_impuestos
    null -> R.drawable.ic_cuentas
}
