package es.carteraconjunta.app.pareja

import es.carteraconjunta.app.movimientos.AccionCabecera
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Raya
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.movimientos.PresupuestoDelMes
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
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
    Tarjeta(modifier, separacion = Espacio.l) {
        Column {
            CabeceraSeccion(stringResource(R.string.pareja_titulo), accion = { AccionCabecera(stringResource(R.string.pareja_ver), alPulsar = alAbrir) })
            if (mes.conMovimiento) {
                Cifras(
                    listOf(
                        Cifra(stringResource(R.string.pareja_entra), mes.entra.enPantalla()),
                        Cifra(stringResource(R.string.pareja_sale), mes.sale.enPantalla()),
                        Cifra(stringResource(R.string.pareja_queda), importeEnPantalla(conSigno(mes.queda))),
                    ),
                )
            }
        }
        if (mes.conMovimiento) {
            DesgloseEntra(mes)
        } else {
            Text(
                stringResource(R.string.pareja_mes_sin_movimiento),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // La diferencia del año (con su signo, como la del mes) y el saldo.
        val conAno = ano.conMovimiento
        val saldo = resumen.saldo?.takeIf { conSaldo }
        if (presupuesto != null || conAno || saldo != null) {
            Column {
                Raya()
                if (presupuesto != null) PresupuestoDelMes(presupuesto)
                if (conAno) FilaLibro(stringResource(R.string.pareja_queda_ano, resumen.mes.year), importeEnPantalla(conSigno(ano.queda)), Modifier.aSangre())
                if (saldo != null) FilaLibro(stringResource(R.string.pareja_saldo_hoy), saldo.enPantalla(), Modifier.aSangre())
            }
        }
    }
}
