package es.carteraconjunta.app.cartera

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.bancos.FormatoCuentas
import es.carteraconjunta.app.bancos.IconoCuenta
import es.carteraconjunta.app.bancos.LineaAviso
import es.carteraconjunta.app.bancos.bancoYCifras
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.CirculosDeFila
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Libro
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista

/**
 * Lo que tenéis en una vista: una fila por cuenta, otra con lo que vale la cartera y lo que lleva ganado, y debajo de la
 * raya lo que suma todo. Cada fila abre lo suyo: la cuenta, la cartera o el patrimonio. Con una sola cuenta y sin cartera
 * no hay nada que sumar. Si a una cuenta hay que renovarle el permiso, lo dice su fila.
 */
@Composable
internal fun LoQueTeneis(
    cuentas: List<CuentaE>,
    cifras: CifrasPanel,
    vista: Vista,
    alAbrirCuenta: (String) -> Unit,
    alAbrirCartera: (() -> Unit)?,
    alAbrirPatrimonio: () -> Unit,
) {
    val ahora = remember { System.currentTimeMillis() }
    val deLaVista = remember(cuentas, vista) {
        cuentas.filter { c -> Titular.entries.firstOrNull { it.id == c.owner }?.let(vista::incluye) ?: false }
    }
    val hayCartera = cifras.conCartera && (cifras.valor != Dinero.CERO || cifras.invertido != Dinero.CERO)
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        CabeceraSeccion(stringResource(R.string.tenencia_titulo), Modifier.padding(horizontal = Espacio.margen))
        Libro {
            if (deLaVista.isEmpty()) FilaLibro(stringResource(R.string.bancos_inicio_sin_cuentas_vista), importe = null)
            deLaVista.forEach { c ->
                val aviso = FormatoCuentas.aviso(c, ahora)
                FilaLibro(
                    titulo = FormatoCuentas.nombre(c),
                    detalle = bancoYCifras(c).takeIf { aviso == null },
                    importe = c.balanceCents?.let { Dinero(it).enPantalla() } ?: stringResource(R.string.bancos_inicio_sin_saldo),
                    // En la vista de uno solo ya se sabe de quién son: los círculos solo salen donde hay varias.
                    icono = if (vista == Vista.TOTAL) { { IconoCuenta(c) } } else null,
                    debajo = aviso?.let { { LineaAviso(it) } },
                    accion = stringResource(R.string.bancos_abrir_cuenta),
                    alTocar = { alAbrirCuenta(c.id) },
                )
            }
            if (hayCartera) {
                val gana = cifras.ganancia.centimos
                FilaLibro(
                    titulo = stringResource(R.string.cartera),
                    detalle = textoGanancia(cifras),
                    colorDetalle = when {
                        gana > 0 -> Conjunta.colores.positivo
                        gana < 0 -> Conjunta.colores.negativo
                        else -> Color.Unspecified
                    },
                    importe = cifras.valor.enPantalla(),
                    icono = if (vista == Vista.TOTAL) { { CirculosDeFila(vista) } } else null,
                    accion = stringResource(R.string.tenencia_abrir_cartera),
                    alTocar = alAbrirCartera,
                )
            }
            if (deLaVista.size + (if (hayCartera) 1 else 0) > 1) {
                FilaLibro(
                    titulo = stringResource(R.string.panel_patrimonio),
                    importe = cifras.patrimonio.enPantalla(),
                    total = true,
                    accion = stringResource(R.string.inicio_ver_patrimonio),
                    alTocar = alAbrirPatrimonio,
                )
            }
        }
    }
}

/** «Gana 5.044,28 €, un 21,3 %», «Pierde…» o «Ni gana ni pierde»: con los importes ocultos, solo el tanto por ciento. */
@Composable
private fun textoGanancia(cifras: CifrasPanel): String {
    val ganancia = cifras.ganancia
    if (ganancia.centimos == 0L) return stringResource(R.string.tenencia_ni_gana)
    val cuanto = Dinero(Math.abs(ganancia.centimos)).enPantalla()
    val porCiento = cifras.rentabilidad?.let { FormatoAnalisis.porcentaje(it.abs()) }
    return when {
        porCiento == null -> stringResource(if (ganancia.centimos > 0) R.string.tenencia_gana else R.string.tenencia_pierde, cuanto)
        else -> stringResource(if (ganancia.centimos > 0) R.string.tenencia_gana_con else R.string.tenencia_pierde_con, cuanto, porCiento)
    }
}
