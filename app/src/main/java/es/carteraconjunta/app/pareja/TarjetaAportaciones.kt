package es.carteraconjunta.app.pareja

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.pareja.CifrasPeriodo
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.ResumenPareja

/**
 * La tarjeta de Inicio: lo que ha entrado, salido y quedado este mes en la cuenta común, una barra con lo que se ha ido
 * de lo que ha entrado, lo que queda en el año y, si hay entradas que no se sabe de quién son, cuántas. Habla de vuestro
 * dinero común: no compara a las dos personas. Toda la tarjeta abre la pantalla ([alAbrir]).
 *
 * Con los importes ocultos se tapan las cifras y se queda el tanto por ciento de lo que ha salido, que no delata ninguna.
 */
@Composable
internal fun TarjetaAportaciones(resumen: ResumenPareja, modifier: Modifier = Modifier, alAbrir: () -> Unit) {
    val mes = resumen.de(Periodo.ESTE_MES)
    val ano = resumen.de(Periodo.ESTE_ANO)
    Tarjeta(modifier, alTocar = alAbrir) {
        CabeceraSeccion(
            stringResource(R.string.pareja_titulo),
            icono = R.drawable.ic_pareja,
            subtitulo = Formato.mesLargo(resumen.mes).replaceFirstChar { it.uppercaseChar() },
            accion = {
                Icon(
                    painterResource(R.drawable.ic_chevron_derecha),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            },
        )
        if (!mes.conMovimiento) {
            Text(
                stringResource(R.string.pareja_mes_sin_movimiento),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            EntraSaleQueda(mes)
        }
        if (ano.conMovimiento) {
            val queda = ano.queda
            val cual = resumen.mes.year
            Text(
                when {
                    queda.centimos > 0 -> stringResource(R.string.pareja_ano_queda, cual, queda.enPantalla())
                    queda.centimos < 0 -> stringResource(R.string.pareja_ano_sale_mas, cual, (-queda).enPantalla())
                    else -> stringResource(R.string.pareja_ano_igual, cual)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        val pendientes = ano.pendientes.size
        if (pendientes > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = colorSinIdentificar(), modifier = Modifier.size(16.dp))
                Text(
                    pluralStringResource(R.plurals.pareja_pendientes_ano, pendientes, pendientes, ano.sinIdentificar.enPantalla()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Las tres cifras del mes, cada una con su nombre, y debajo una barra con lo que ha salido frente a lo que ha entrado y
 * esa misma parte dicha en una frase.
 */
@Composable
private fun EntraSaleQueda(mes: CifrasPeriodo) {
    val c = Conjunta.colores
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Cifra(stringResource(R.string.pareja_entra), mes.entra.enPantalla(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            Cifra(stringResource(R.string.pareja_sale), mes.gastos.enPantalla(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            Cifra(stringResource(R.string.pareja_queda), importeEnPantalla(conSigno(mes.queda)), colorDeSigno(mes.queda), Modifier.weight(1f))
        }
        BarraProporcion(mes.gastos.centimos, mes.entra.centimos, c.negativo, alto = 8.dp)
        Text(
            when {
                mes.entra == Dinero.CERO -> stringResource(R.string.pareja_nada_entra_mes)
                mes.gastos > mes.entra -> stringResource(R.string.pareja_salido_mas)
                else -> stringResource(R.string.pareja_salido_parte, Formato.porcentaje(porcentaje(mes.gastos, mes.entra)))
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Una cifra con su nombre encima. Para un lector de pantalla, las dos cosas juntas: «Entra: 1.652,00 €». */
@Composable
private fun Cifra(etiqueta: String, valor: String, color: Color, modifier: Modifier) {
    val descripcion = stringResource(R.string.pareja_cifra_de, etiqueta, valor)
    Column(modifier.clearAndSetSemantics { contentDescription = descripcion }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(valor, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
