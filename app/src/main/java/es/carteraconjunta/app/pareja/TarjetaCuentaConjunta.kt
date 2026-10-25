package es.carteraconjunta.app.pareja

import es.carteraconjunta.app.ui.componentes.TextoImporte
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.movimientos.PresupuestoDelMes
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import es.carteraconjunta.core.pareja.CifrasPeriodo
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.ResumenConjunta

/**
 * La tarjeta de Inicio: lo que ha entrado y salido este mes en las cuentas conjuntas y la diferencia, en bruto (todo lo
 * que se mueve, también los traspasos), una barra con lo que ha salido frente a lo que ha entrado, de lo que entra qué
 * llega de vuestras cuentas y qué de fuera (por eso no sale lo mismo que «Este mes», que no cuenta los traspasos), la
 * diferencia del año y el saldo de hoy. Son las cifras del banco: no dice de quién es el dinero. Toda la tarjeta abre
 * la pantalla ([alAbrir]).
 *
 * La diferencia es lo que ha cambiado el saldo: va con su signo y en tinta, como todo cambio de un saldo (no es una
 * ganancia ni una pérdida), y se llama «Diferencia» para que no se confunda con lo que hay en la cuenta («Saldo hoy»).
 *
 * Con los importes ocultos se tapan las cifras y se queda el tanto por ciento de lo que ha salido, que no delata ninguna.
 *
 * Con [presupuesto] (en la vista conjunta, donde esta tarjeta va en lugar de «Este mes») lleva el del gasto total, como
 * «Este mes». Sin [conSaldo] no dice el saldo de hoy: ya lo dice la tarjeta de las cuentas.
 */
@Composable
internal fun TarjetaCuentaConjunta(
    resumen: ResumenConjunta,
    modifier: Modifier = Modifier,
    alAbrir: () -> Unit,
    presupuesto: ProgresoPresupuesto? = null,
    conSaldo: Boolean = true,
) {
    val mes = resumen.de(Periodo.ESTE_MES)
    val ano = resumen.de(Periodo.ESTE_ANO)
    Tarjeta(modifier, alTocar = alAbrir) {
        CabeceraSeccion(
            stringResource(R.string.pareja_titulo),
            icono = R.drawable.ic_inicio,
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
        if (presupuesto != null) {
            Separador()
            PresupuestoDelMes(presupuesto)
        }
        // Debajo, dos filas al pie: la diferencia del año (con su signo, como la del mes) y el saldo.
        val conAno = ano.conMovimiento
        val saldo = resumen.saldo?.takeIf { conSaldo }
        if (conAno || saldo != null) {
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                if (conAno) {
                    FilaDato(
                        stringResource(R.string.pareja_queda_ano, resumen.mes.year),
                        importeEnPantalla(conSigno(ano.queda)),
                    )
                }
                if (saldo != null) FilaDato(stringResource(R.string.pareja_saldo_hoy), saldo.enPantalla())
            }
        }
    }
}

/**
 * Las tres cifras del mes, cada una con su nombre, y debajo una barra con lo que ha salido frente a lo que ha entrado,
 * esa misma parte dicha en una frase y, si han entrado traspasos, de dónde viene lo que entra.
 */
@Composable
private fun EntraSaleQueda(mes: CifrasPeriodo) {
    val c = Conjunta.colores
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Cifra(stringResource(R.string.pareja_entra), mes.entra.enPantalla(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            Cifra(stringResource(R.string.pareja_sale), mes.sale.enPantalla(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            Cifra(stringResource(R.string.pareja_queda), importeEnPantalla(conSigno(mes.queda)), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        }
        BarraProporcion(mes.sale.centimos, mes.entra.centimos, c.negativo, alto = 8.dp)
        Text(
            when {
                mes.entra == Dinero.CERO -> stringResource(R.string.pareja_nada_entra_mes)
                mes.sale > mes.entra -> stringResource(R.string.pareja_salido_mas)
                else -> stringResource(R.string.pareja_salido_parte, Formato.porcentaje(porcentaje(mes.sale, mes.entra)))
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DesgloseEntra(mes)
    }
}

/** Una cifra con su nombre encima. Para un lector de pantalla, las dos cosas juntas: «Entra: 1.652,00 €». */
@Composable
private fun Cifra(etiqueta: String, valor: String, color: Color, modifier: Modifier) {
    val descripcion = stringResource(R.string.pareja_cifra_de, etiqueta, valor)
    Column(modifier.clearAndSetSemantics { contentDescription = descripcion }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        // Tres en una fila: con la letra grande no caben enteras y se encogen (TextoImporte), nunca se cortan con «…».
        TextoImporte(valor, estilo = MaterialTheme.typography.titleMedium, color = color, proporcion = 1f)
    }
}
