package es.carteraconjunta.app.destacados

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.movimientos.AccionCabecera
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.FichaDia
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.analisis.Calendario
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.analisis.SaldoPrevisto
import es.carteraconjunta.core.modelo.Cuenta
import java.time.LocalDate
import java.time.YearMonth

/** Cuántos cargos enseña la tarjeta antes de «y N más». */
internal const val CARGOS_A_LA_VISTA = 4

/**
 * La tarjeta «Próximos cargos» con lo ya calculado de una vista: cuántos cargos quedan y cuánto suman, los más
 * próximos (día, concepto e importe), los ingresos que faltan y el saldo previsto a fin de mes, con el aviso si alguna
 * cuenta se quedaría en negativo. Tocar un cargo abre su recibo ([alVerRecibo]). En los últimos días del mes, debajo, lo de
 * primeros del que viene ([Calendario.alEmpezarElMesQueViene]). Sin nada que contar ([PrevisionDelMes.hayQueContar]) ni nada
 * que llegue entonces, no pinta nada.
 */
@Composable
internal fun ProximosCargosDeVista(
    datos: InicioDeVista,
    modifier: Modifier = Modifier,
    alVerCalendario: (() -> Unit)? = null,
    alVerRecibo: ((Recibo) -> Unit)? = null,
) {
    val prevision = datos.prevision
    val luego = remember(datos.calendario) { datos.calendario?.alEmpezarElMesQueViene.orEmpty() }
    if (!prevision.hayQueContar && luego.isEmpty()) return
    var entera by rememberSaveable(datos.vista) { mutableStateOf(false) }
    val cargos = prevision.cargos
    // En una vista con varias cuentas, cada cargo dice de cuál sale.
    val conCuenta = datos.cuentas.size > 1
    val calendario: (@Composable () -> Unit)? = alVerCalendario?.let { { AccionCabecera(stringResource(R.string.proximos_calendario), alPulsar = it) } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
        if (!prevision.hayQueContar) {
            // De este mes no queda nada: lo próximo es lo del que viene, con el nombre de siempre.
            AlEmpezarElMes(stringResource(R.string.proximos_titulo), luego, datos, calendario, alVerRecibo)
            return@Column
        }
        Seccion(
            stringResource(R.string.proximos_titulo),
            subtitulo = stringResource(R.string.proximos_hasta, Formato.fechaCorta(prevision.mes.atEndOfMonth())),
            accion = calendario,
        ) {
            if (cargos.isEmpty()) FilaLibro(stringResource(R.string.proximos_sin_cargos), importe = null)
            (if (entera) cargos else cargos.take(CARGOS_A_LA_VISTA)).forEach { cargo ->
                val recibo = remember(cargo, prevision.recibos) { reciboDe(cargo, prevision.recibos) }
                FilaCargo(cargo, datos.cuentas[cargo.cuentaId].takeIf { conCuenta }, if (recibo == null || alVerRecibo == null) null else ({ alVerRecibo(recibo) }))
            }
            if (cargos.size > CARGOS_A_LA_VISTA) {
                val resto = cargos.size - CARGOS_A_LA_VISTA
                BotonTexto(onClick = { entera = !entera }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(if (entera) stringResource(R.string.proximos_ver_menos) else pluralStringResource(R.plurals.proximos_y_mas, resto, resto))
                }
            }
            Cierre(prevision, datos.calendario)
        }
        prevision.enNegativo.forEach { AvisoNegativo(it, datos.cuentas[it.cuentaId]) }
        if (luego.isNotEmpty()) {
            AlEmpezarElMes(stringResource(R.string.proximos_primeros_de, nombreDelMes(luego.first().fecha)), luego, datos, null, alVerRecibo)
        }
    }
}

/** Los cargos y los ingresos de primeros del mes que viene, por día, en su propia sección: no son de las cifras de este mes. */
@Composable
private fun AlEmpezarElMes(
    titulo: String,
    previstos: List<Previsto>,
    datos: InicioDeVista,
    calendario: (@Composable () -> Unit)?,
    alVerRecibo: ((Recibo) -> Unit)?,
) {
    var entera by rememberSaveable(datos.vista) { mutableStateOf(false) }
    val hasta = YearMonth.from(previstos.first().fecha).atDay(Calendario.HASTA_EL_DIA)
    Seccion(titulo, subtitulo = stringResource(R.string.proximos_hasta, Formato.fechaCorta(hasta)), accion = calendario) {
        (if (entera) previstos else previstos.take(CARGOS_A_LA_VISTA)).forEach { previsto ->
            val recibo = remember(previsto, datos.prevision.recibos) { reciboDe(previsto, datos.prevision.recibos).takeIf { !previsto.entra } }
            FilaCargo(previsto, datos.cuentas[previsto.cuentaId].takeIf { datos.cuentas.size > 1 }, if (recibo == null || alVerRecibo == null) null else ({ alVerRecibo(recibo) }))
        }
        if (previstos.size > CARGOS_A_LA_VISTA) {
            val resto = previstos.size - CARGOS_A_LA_VISTA
            BotonTexto(onClick = { entera = !entera }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(if (entera) stringResource(R.string.proximos_ver_menos) else pluralStringResource(R.plurals.proximos_y_mas, resto, resto))
            }
        }
    }
}

private fun nombreDelMes(fecha: LocalDate): String = Formato.mesLargo(YearMonth.from(fecha)).substringBefore(" de ").lowercase()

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
    FilaLibro(
        etiqueta,
        aproximado(resumen.minimo.enPantalla(), resumen.aproximado),
        detalle = detalle,
        colorImporte = if (resumen.enNegativo) Conjunta.colores.negativo else Color.Unspecified,
    )
}

/** Debajo de los cargos: lo que suman, los ingresos que faltan, lo demás que mueve el saldo, y el saldo previsto como total. */
@Composable
private fun Cierre(prevision: PrevisionDelMes, calendario: Calendario?) {
    val saldo = prevision.saldoFinDeMes
    val hayOtros = prevision.otros.isNotEmpty() && prevision.netoOtros.centimos != 0L
    if (prevision.cargos.size > 1) {
        FilaLibro(
            pluralStringResource(R.plurals.proximos_quedan, prevision.cargos.size, prevision.cargos.size),
            aproximado(importeEnPantalla(FormatoDestacados.conSigno(-prevision.totalCargos)), prevision.aproximado),
        )
    }
    if (prevision.ingresos.isNotEmpty()) {
        val unico = prevision.ingresos.singleOrNull()
        FilaLibro(
            stringResource(R.string.proximos_ingresos),
            aproximado(importeEnPantalla("+" + prevision.totalIngresos.formatear()), prevision.ingresos.any { it.variable }),
            detalle = if (unico != null) {
                if (YearMonth.from(unico.fecha) == YearMonth.from(prevision.hoy)) {
                    stringResource(R.string.proximos_ingreso_dia, concepto(unico), unico.fecha.dayOfMonth)
                } else {
                    stringResource(R.string.proximos_ingreso_fecha, concepto(unico), Fechas.corta(unico.fecha))
                }
            } else {
                pluralStringResource(R.plurals.proximos_ingresos_cuantos, prevision.ingresos.size, prevision.ingresos.size)
            },
        )
    }
    if (hayOtros) {
        val clases = prevision.otros.map { it.clase }.toSet()
        FilaLibro(
            stringResource(
                when (clases) {
                    setOf(ClasePrevisto.INVERSION) -> R.string.proximos_inversion
                    setOf(ClasePrevisto.TRASPASO) -> R.string.proximos_traspasos
                    else -> R.string.proximos_otros
                },
            ),
            importeEnPantalla(FormatoDestacados.conSigno(prevision.netoOtros)),
            detalle = pluralStringResource(R.plurals.proximos_otros_cuantos, prevision.otros.size, prevision.otros.size),
            apagado = true,
        )
    }
    // Lo más bajo hasta la nómina va antes del saldo a fin de mes: así la fila que importa cierra la lista. Si es lo de hoy, no
    // va a bajar: sería otra vez el «Hoy, …» de debajo.
    val hastaLaNomina = calendario?.let(ResumenCalendario::de)
    if (calendario != null && hastaLaNomina != null && (saldo == null || hastaLaNomina.enNegativo || hastaLaNomina.diaMinimo != calendario.hoy)) {
        HastaLaNomina(calendario, hastaLaNomina)
    }
    if (saldo != null) {
        FilaLibro(
            stringResource(R.string.proximos_saldo_previsto),
            aproximado(saldo.enPantalla(), prevision.aproximado || prevision.ingresos.any { it.variable }),
            detalle = prevision.saldoHoy?.let { stringResource(R.string.proximos_saldo_hoy, it.enPantalla()) },
            total = true,
            colorImporte = if (saldo.esNegativo) Conjunta.colores.negativo else Color.Unspecified,
        )
    }
}

/** Las cuentas que el pie de «Próximos cargos» de [datos] avisa de que se quedarían en negativo (si la tarjeta sale). */
internal fun enNegativoEnProximos(datos: InicioDeVista): Set<String> =
    if (datos.prevision.hayQueContar) datos.prevision.enNegativo.map { it.cuentaId }.toSet() else emptySet()

/** Un cargo (o un ingreso) que falta: su día, el concepto como se lee, de qué cuenta y cada cuánto, y el importe con su signo. */
@Composable
private fun FilaCargo(cargo: Previsto, cuenta: Cuenta?, alTocar: (() -> Unit)?) {
    val c = Conjunta.colores
    val notas = listOfNotNull(
        cuenta?.let { nombreDeCuenta(it) } ?: cargo.categoria?.nombre,
        when (cargo.cadaMeses) {
            0, 1 -> null
            12 -> stringResource(R.string.proximos_cada_ano)
            else -> pluralStringResource(R.plurals.proximos_cada_meses, cargo.cadaMeses, cargo.cadaMeses)
        },
        stringResource(R.string.proximos_con_retraso).takeIf { cargo.atrasado },
    )
    FilaLibro(
        titulo = concepto(cargo),
        importe = aproximado(importeEnPantalla(FormatoDestacados.conSigno(cargo.efecto)), cargo.variable),
        detalle = notas.joinToString(" · ").ifEmpty { null },
        colorDetalle = if (cargo.atrasado) c.atencion else Color.Unspecified,
        icono = {
            if (cargo.atrasado) {
                FichaDia(cargo.fecha.dayOfMonth, FormatoDestacados.diaCorto(cargo.fecha), bloque = c.atencionSuave, tinta = c.atencion)
            } else {
                FichaDia(cargo.fecha.dayOfMonth, FormatoDestacados.diaCorto(cargo.fecha))
            }
        },
        accion = stringResource(R.string.proximos_ver_recibo),
        alTocar = alTocar,
    )
}

/** El aviso más importante: una cuenta que acabaría algún día en negativo, o que ya lo está. */
@Composable
private fun AvisoNegativo(saldo: SaldoPrevisto, cuenta: Cuenta?) {
    val nombre = nombreDeCuenta(cuenta)
    BandaAviso(
        if (saldo.yaEnNegativo) {
            stringResource(R.string.proximos_ya_negativo, nombre, saldo.hoy.enFrase())
        } else {
            stringResource(R.string.proximos_negativo, nombre, (saldo.primerDiaEnNegativo ?: saldo.diaMinimo).dayOfMonth, saldo.minimo.enFrase())
        },
        gravedad = es.carteraconjunta.app.ui.componentes.Gravedad.NEGATIVO,
    )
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

/** Lo mismo dentro de una frase, donde se dice con palabras: «unos 10.289 €». */
@Composable
@ReadOnlyComposable
internal fun unos(cifra: String, loEs: Boolean): String = if (loEs) stringResource(R.string.proximos_aproximado_descripcion, cifra) else cifra
