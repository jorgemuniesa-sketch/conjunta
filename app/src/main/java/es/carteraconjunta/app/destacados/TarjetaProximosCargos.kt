package es.carteraconjunta.app.destacados

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.pulsable
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.analisis.Calendario
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.SaldoPrevisto
import es.carteraconjunta.core.modelo.Cuenta
import java.time.YearMonth

/** Cuántos cargos enseña la tarjeta antes de «y N más». */
internal const val CARGOS_A_LA_VISTA = 4

/**
 * La tarjeta «Próximos cargos» con lo ya calculado de una vista: cuántos cargos quedan y cuánto suman, los más
 * próximos (día, concepto e importe), los ingresos que faltan y el saldo previsto a fin de mes, con el aviso si alguna
 * cuenta se quedaría en negativo. Sin nada que contar ([PrevisionDelMes.hayQueContar]), no pinta nada.
 */
@Composable
internal fun ProximosCargosDeVista(
    datos: InicioDeVista,
    modifier: Modifier = Modifier,
    alVerRecibos: (() -> Unit)? = null,
    alVerCalendario: (() -> Unit)? = null,
) {
    val prevision = datos.prevision
    if (!prevision.hayQueContar) return
    var entera by rememberSaveable(datos.vista) { mutableStateOf(false) }
    val cargos = prevision.cargos
    // En una vista con varias cuentas, cada cargo dice de cuál sale.
    val conCuenta = datos.cuentas.size > 1
    Tarjeta(modifier.animateContentSize(), separacion = Espacio.m) {
        CabeceraSeccion(
            stringResource(R.string.proximos_titulo),
            icono = R.drawable.ic_calendario,
            subtitulo = stringResource(R.string.proximos_hasta, Formato.fechaCorta(prevision.mes.atEndOfMonth())),
        )
        if (cargos.isEmpty()) {
            Text(
                stringResource(R.string.proximos_sin_cargos),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(
                    pluralStringResource(R.plurals.proximos_quedan, cargos.size, cargos.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Importe(prevision.totalCargos, prevision.aproximado, MaterialTheme.typography.headlineMedium, grande = true)
            }
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                (if (entera) cargos else cargos.take(CARGOS_A_LA_VISTA)).forEach { cargo ->
                    FilaCargo(cargo, datos.cuentas[cargo.cuentaId].takeIf { conCuenta })
                }
            }
            if (cargos.size > CARGOS_A_LA_VISTA) {
                val resto = cargos.size - CARGOS_A_LA_VISTA
                BotonTexto(onClick = { entera = !entera }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (entera) stringResource(R.string.proximos_ver_menos) else pluralStringResource(R.plurals.proximos_y_mas, resto, resto))
                }
            }
        }
        Cierre(prevision, datos.cuentas, datos.calendario)
        if (alVerCalendario != null || alVerRecibos != null) {
            // Las dos salidas de la tarjeta, como dos baldosas que se tocan: se ven de un vistazo y no ocupan dos filas
            // de botones sueltos.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                if (alVerCalendario != null) {
                    Atajo(stringResource(R.string.calendario_ver), R.drawable.ic_calendario, alVerCalendario, Modifier.weight(1f))
                }
                if (alVerRecibos != null) {
                    Atajo(stringResource(R.string.proximos_ver_recibos), R.drawable.ic_cat_comisiones, alVerRecibos, Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Al pie de la tarjeta, la entrada al calendario o a la pantalla con todos los recibos y suscripciones: una baldosa con
 * su icono en el verde de la marca y lo que abre, que se hunde un poco al tocarla.
 */
@Composable
private fun Atajo(texto: String, @DrawableRes icono: Int, alPulsar: () -> Unit, modifier: Modifier = Modifier) {
    val interaccion = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxHeight()
            .pulsable(interaccion, 0.97f)
            .clip(MaterialTheme.shapes.medium)
            .background(colorBaldosa())
            .clickable(interaccion, ripple(), role = Role.Button, onClick = alPulsar)
            .heightIn(min = 48.dp)
            .padding(horizontal = Espacio.m, vertical = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Icon(painterResource(icono), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Lo más bajo que se prevé hasta la próxima nómina (o en los 60 días, si no hay nómina), con el calendario: en rojo
 * si se quedaría en negativo, con el primer día. Sin saldo leído, nada.
 */
@Composable
private fun HastaLaNomina(calendario: Calendario, resumen: ResumenCalendario) {
    val hoy = calendario.hoy
    val etiqueta = when (resumen) {
        is ResumenCalendario.Llega -> stringResource(R.string.proximos_hasta_nomina, delDia(resumen.nomina, hoy))
        is ResumenCalendario.NoLlega -> stringResource(R.string.proximos_hasta_nomina, delDia(resumen.nomina, hoy))
        else -> stringResource(R.string.proximos_en_60_dias)
    }
    val detalle = when (resumen) {
        is ResumenCalendario.NoLlega -> stringResource(R.string.proximos_en_negativo_desde, elDia(resumen.primerDia, hoy))
        is ResumenCalendario.SinNominaEnNegativo -> stringResource(R.string.proximos_en_negativo_desde, elDia(resumen.primerDia, hoy))
        else -> stringResource(R.string.proximos_lo_mas_bajo, elDia(resumen.diaMinimo, hoy))
    }
    FilaCifra(
        etiqueta,
        detalle = detalle,
        valor = aproximado(resumen.minimo.enPantalla(), resumen.aproximado),
        color = if (resumen.enNegativo) Conjunta.colores.negativo else Color.Unspecified,
    )
}

/** Debajo de la lista: los ingresos que faltan, lo demás que mueve el saldo, el saldo previsto y el aviso. */
@Composable
private fun Cierre(prevision: PrevisionDelMes, cuentas: Map<String, Cuenta>, calendario: Calendario?) {
    val saldo = prevision.saldoFinDeMes
    val hayOtros = prevision.otros.isNotEmpty() && prevision.netoOtros.centimos != 0L
    val hastaLaNomina = calendario?.let(ResumenCalendario::de)
    if (prevision.ingresos.isEmpty() && !hayOtros && saldo == null && hastaLaNomina == null) return
    Separador()
    if (prevision.ingresos.isNotEmpty()) {
        val unico = prevision.ingresos.singleOrNull()
        FilaCifra(
            stringResource(R.string.proximos_ingresos),
            detalle = if (unico != null) {
                if (YearMonth.from(unico.fecha) == YearMonth.from(prevision.hoy)) {
                    stringResource(R.string.proximos_ingreso_dia, concepto(unico), unico.fecha.dayOfMonth)
                } else {
                    stringResource(R.string.proximos_ingreso_fecha, concepto(unico), Fechas.corta(unico.fecha))
                }
            } else {
                pluralStringResource(R.plurals.proximos_ingresos_cuantos, prevision.ingresos.size, prevision.ingresos.size)
            },
            valor = aproximado(importeEnPantalla("+" + prevision.totalIngresos.formatear()), prevision.ingresos.any { it.variable }),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    if (hayOtros) {
        val clases = prevision.otros.map { it.clase }.toSet()
        FilaCifra(
            stringResource(
                when (clases) {
                    setOf(ClasePrevisto.INVERSION) -> R.string.proximos_inversion
                    setOf(ClasePrevisto.TRASPASO) -> R.string.proximos_traspasos
                    else -> R.string.proximos_otros
                },
            ),
            detalle = pluralStringResource(R.plurals.proximos_otros_cuantos, prevision.otros.size, prevision.otros.size),
            valor = importeEnPantalla(FormatoDestacados.conSigno(prevision.netoOtros)),
        )
    }
    // Lo más bajo hasta la nómina va antes del saldo a fin de mes: así la fila que importa (la destacada) cierra la lista.
    if (calendario != null && hastaLaNomina != null) HastaLaNomina(calendario, hastaLaNomina)
    if (saldo != null) {
        FilaCifra(
            stringResource(R.string.proximos_saldo_previsto),
            detalle = prevision.saldoHoy?.let { stringResource(R.string.proximos_saldo_hoy, it.enPantalla()) },
            valor = aproximado(saldo.enPantalla(), prevision.aproximado || prevision.ingresos.any { it.variable }),
            color = if (saldo.esNegativo) Conjunta.colores.negativo else Color.Unspecified,
            destacada = true,
        )
    }
    prevision.enNegativo.forEach { AvisoNegativo(it, cuentas[it.cuentaId]) }
}

/** Las cuentas que el pie de «Próximos cargos» de [datos] avisa de que se quedarían en negativo (si la tarjeta sale). */
internal fun enNegativoEnProximos(datos: InicioDeVista): Set<String> =
    if (datos.prevision.hayQueContar) datos.prevision.enNegativo.map { it.cuentaId }.toSet() else emptySet()

/** Un cargo que falta: el día en su recuadro, el concepto como se lee y el importe. */
@Composable
private fun FilaCargo(cargo: Previsto, cuenta: Cuenta?) {
    val notas = listOfNotNull(
        cuenta?.let { nombreDeCuenta(it) },
        when (cargo.cadaMeses) {
            0, 1 -> null
            12 -> stringResource(R.string.proximos_cada_ano)
            else -> pluralStringResource(R.plurals.proximos_cada_meses, cargo.cadaMeses, cargo.cadaMeses)
        },
        stringResource(R.string.proximos_con_retraso).takeIf { cargo.atrasado },
    )
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Dia(cargo)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(concepto(cargo), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (notas.isNotEmpty()) {
                Text(
                    notas.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (cargo.atrasado) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Importe(cargo.importe, cargo.variable, MaterialTheme.typography.titleSmall)
    }
}

/** El día del mes y el de la semana en un recuadro: en ámbar si ya ha pasado. */
@Composable
private fun Dia(cargo: Previsto) {
    val color = if (cargo.atrasado) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurface
    val leido = stringResource(R.string.proximos_dia, FormatoDestacados.diaDeLaSemana(cargo.fecha), cargo.fecha.dayOfMonth)
    Column(
        Modifier
            // Al menos 44 dp, pero crece con la letra: con una altura fija, al 130 % el mes se salía de su baldosa.
            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (cargo.atrasado) color.copy(alpha = if (esOscuro()) 0.22f else 0.12f) else colorBaldosa())
            .padding(horizontal = Espacio.xs, vertical = Espacio.xs)
            .clearAndSetSemantics { contentDescription = leido },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(cargo.fecha.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall, color = color)
        Text(
            FormatoDestacados.diaCorto(cargo.fecha),
            style = MaterialTheme.typography.labelSmall,
            color = if (cargo.atrasado) color else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Un importe, con `≈` delante si es una aproximación; se lee «unos 72,00 €». [grande] es la cifra de la tarjeta: con
 * los céntimos pequeños, como las demás cifras grandes de la app.
 */
@Composable
private fun Importe(importe: Dinero, aproximado: Boolean, estilo: androidx.compose.ui.text.TextStyle, grande: Boolean = false) {
    val cifra = importe.enPantalla()
    val leido = if (aproximado) stringResource(R.string.proximos_aproximado_descripcion, cifra) else cifra
    if (grande) {
        TextoImporte(aproximado(cifra, aproximado), Modifier.semantics { contentDescription = leido }, estilo = estilo)
    } else {
        Text(aproximado(cifra, aproximado), Modifier.semantics { contentDescription = leido }, style = estilo, maxLines = 1)
    }
}

/** Etiqueta con su detalle debajo y la cifra a la derecha. */
@Composable
private fun FilaCifra(etiqueta: String, detalle: String?, valor: String, color: Color = Color.Unspecified, destacada: Boolean = false) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = Espacio.m)) {
            Text(
                etiqueta,
                style = if (destacada) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                color = if (destacada) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (detalle != null) {
                Text(
                    detalle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(valor, style = if (destacada) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, color = color, maxLines = 1)
    }
}

/** El aviso más importante de la tarjeta: una cuenta que acabaría algún día en negativo, o que ya lo está. */
@Composable
private fun AvisoNegativo(saldo: SaldoPrevisto, cuenta: Cuenta?) {
    val c = Conjunta.colores
    val nombre = nombreDeCuenta(cuenta)
    val texto = if (saldo.yaEnNegativo) {
        stringResource(R.string.proximos_ya_negativo, nombre, saldo.hoy.enFrase())
    } else {
        stringResource(R.string.proximos_negativo, nombre, (saldo.primerDiaEnNegativo ?: saldo.diaMinimo).dayOfMonth, saldo.minimo.enFrase())
    }
    Surface(color = c.negativoSuave, contentColor = c.negativo, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(Espacio.m).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            Icon(
                painterResource(R.drawable.ic_error_circulo),
                contentDescription = stringResource(R.string.destacados_gravedad_alerta),
                modifier = Modifier.size(22.dp),
            )
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** El concepto de [previsto] como se lee, o lo que se dice de uno que llega sin concepto. */
@Composable
@ReadOnlyComposable
private fun concepto(previsto: Previsto): String = FormatoDestacados.concepto(previsto.nombre)
    ?: stringResource(if (previsto.entra) R.string.proximos_ingreso_sin_concepto else R.string.proximos_cargo_sin_concepto)

/** [cifra] con `≈` delante si [loEs]. */
@Composable
@ReadOnlyComposable
internal fun aproximado(cifra: String, loEs: Boolean): String = if (loEs) stringResource(R.string.proximos_aproximado, cifra) else cifra
