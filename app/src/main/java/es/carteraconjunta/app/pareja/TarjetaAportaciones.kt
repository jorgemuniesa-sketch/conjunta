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
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.pareja.CifrasPeriodo
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.ResumenPareja

/**
 * La tarjeta de Inicio: lo que ha puesto cada uno este mes, en cifras y en una barra partida, y cómo van en el año
 * frente al reparto acordado, dicho en una frase. Toda la tarjeta abre la pantalla ([alAbrir]).
 */
@Composable
internal fun TarjetaAportaciones(
    resumen: ResumenPareja,
    nombre: (Persona) -> String,
    modifier: Modifier = Modifier,
    alAbrir: () -> Unit,
) {
    val mes = resumen.de(Periodo.ESTE_MES)
    val ano = resumen.de(Periodo.ESTE_ANO)
    Tarjeta(modifier, alTocar = alAbrir) {
        CabeceraSeccion(
            stringResource(R.string.pareja_titulo),
            icono = R.drawable.ic_pareja,
            subtitulo = stringResource(R.string.pareja_tarjeta_mes, Formato.mesLargo(resumen.mes)),
            accion = {
                Icon(
                    painterResource(R.drawable.ic_chevron_derecha),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            },
        )
        if (mes.total == Dinero.CERO) {
            Text(
                stringResource(R.string.pareja_mes_sin_aportaciones),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LoDeCadaUno(mes, nombre)
        }
        fraseDelAno(ano, nombre)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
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
 * Las dos cifras del mes, cada una en su lado, y debajo la barra partida con lo de cada uno (y lo sin identificar, si
 * lo hay). Para un lector de pantalla cada cifra va con su nombre («Ana: 850,00 €») y la barra, que repite lo mismo,
 * no se lee.
 */
@Composable
private fun LoDeCadaUno(mes: CifrasPeriodo, nombre: (Persona) -> String) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            CifraDe(nombre(Persona.P1), colorDe(Persona.P1), mes.de(Persona.P1), Alignment.Start, Modifier.weight(1f))
            CifraDe(nombre(Persona.P2), colorDe(Persona.P2), mes.de(Persona.P2), Alignment.End, Modifier.weight(1f))
        }
        BarraPartida(
            tramos = listOf(
                mes.de(Persona.P1).centimos to colorDe(Persona.P1),
                mes.de(Persona.P2).centimos to colorDe(Persona.P2),
                mes.sinIdentificar.centimos to colorSinIdentificar(),
            ),
            descripcion = null,
        )
    }
}

@Composable
private fun CifraDe(nombre: String, color: Color, importe: Dinero, lado: Alignment.Horizontal, modifier: Modifier) {
    val descripcion = stringResource(R.string.pareja_cifra_de, nombre, importe.enPantalla())
    Column(
        modifier.clearAndSetSemantics { contentDescription = descripcion },
        horizontalAlignment = lado,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        NombreConPunto(nombre, color)
        Text(importe.enPantalla(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Cómo van en el año, en una frase neutra: son cuentas, no un marcador. null si lo único que hay está sin identificar:
 * entonces no se puede decir nada del equilibrio.
 */
@Composable
private fun fraseDelAno(ano: CifrasPeriodo, nombre: (Persona) -> String): String? {
    val equilibrio = ano.equilibrio
    val delante = equilibrio.delante
    return when {
        ano.total == Dinero.CERO -> stringResource(R.string.pareja_ano_sin_aportaciones)
        ano.identificado == Dinero.CERO -> null
        delante == null -> stringResource(R.string.pareja_ano_a_la_par)
        equilibrio.reparto.aPartesIguales -> stringResource(R.string.pareja_ano_delante, nombre(delante), equilibrio.deMas.enPantalla())
        else -> stringResource(R.string.pareja_ano_delante_reparto, nombre(delante), equilibrio.deMas.enPantalla())
    }
}
