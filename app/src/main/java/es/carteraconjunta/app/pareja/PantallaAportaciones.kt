package es.carteraconjunta.app.pareja

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.pareja.CifrasMes
import es.carteraconjunta.core.pareja.CifrasPeriodo
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.ResumenPareja
import java.time.YearMonth

/**
 * La pantalla de la cuenta conjunta, dentro de Inicio: el periodo, lo que ha puesto cada uno y los gastos, el equilibrio
 * frente al reparto acordado, las barras por mes, la lista de aportaciones (las sin identificar, arriba, para decir de
 * quién son) y cómo se reconocen. Los importes se ocultan si están ocultos en Inicio.
 */
@Composable
internal fun ContenidoConjunta(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = alVolver)
    val repo = app.pareja
    val resumen by repo.resumen.collectAsStateWithLifecycle()
    val ajustes by repo.preferencias.ajustes.collectAsStateWithLifecycle()
    var periodo by rememberSaveable { mutableStateOf(Periodo.ESTE_MES) }
    var elegida by remember { mutableStateOf<EntradaElegida?>(null) }
    val nombre = { persona: Persona -> app.preferencias.nombre(persona) }

    Column(modifier.fillMaxSize()) {
        BotonVolver(stringResource(R.string.inicio), alVolver, Modifier.padding(horizontal = Espacio.l))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l).padding(bottom = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text(
                    stringResource(R.string.pareja_titulo),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.pareja_subtitulo),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val listo = resumen
            when {
                // Mientras llega el primer cálculo no se dice que no hay cuenta ni se pintan ceros.
                listo == null -> Cargando()
                !listo.hayConjunta -> Tarjeta {
                    EstadoVacio(
                        stringResource(R.string.pareja_sin_conjunta_titulo),
                        stringResource(R.string.pareja_sin_conjunta_texto),
                        icono = R.drawable.ic_pareja,
                    )
                }
                !listo.hayAportaciones -> {
                    Tarjeta {
                        EstadoVacio(
                            stringResource(R.string.pareja_sin_aportaciones_titulo),
                            stringResource(R.string.pareja_sin_aportaciones_texto),
                            icono = R.drawable.ic_pareja,
                        )
                    }
                    // Lo que ha entrado y no cuenta (intereses, abonos…), por si alguna sí era una aportación.
                    EntradasAparte(listo.de(Periodo.DOCE_MESES).aparte) { elegida = it }
                    ComoSeReconocen(repo.preferencias, ajustes, nombre)
                }
                else -> {
                    val cifras = listo.de(periodo)
                    SelectorPeriodo(periodo) { periodo = it }
                    ResumenPeriodo(cifras, listo.mes, nombre)
                    TarjetaEquilibrio(cifras, nombre)
                    // El eje del gráfico lleva importes: con los importes ocultos no se pinta.
                    if (!LocalImportesOcultos.current) MesAMes(listo, periodo, nombre)
                    ListaAportaciones(cifras, nombre, alElegir = { elegida = it }, alAsignar = repo.preferencias::asignar)
                    ComoSeReconocen(repo.preferencias, ajustes, nombre)
                }
            }
        }
    }

    elegida?.let { entrada ->
        DialogoDeQuien(
            entrada = entrada,
            nombre = nombre,
            alElegir = { asignacion ->
                // Elegir lo que ya decía la regla no lo convierte en una asignación a mano.
                if (entrada.aMano || asignacion != entrada.actual) repo.preferencias.asignar(entrada.clave, asignacion)
                elegida = null
            },
            alCerrar = { elegida = null },
        )
    }
}

@Composable
private fun SelectorPeriodo(actual: Periodo, alElegir: (Periodo) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Periodo.entries.forEach { periodo ->
            val texto = stringResource(
                when (periodo) {
                    Periodo.ESTE_MES -> R.string.pareja_periodo_mes
                    Periodo.ESTE_ANO -> R.string.pareja_periodo_ano
                    Periodo.DOCE_MESES -> R.string.pareja_periodo_doce
                },
            )
            ChipOpcion(texto, actual == periodo, { alElegir(periodo) })
        }
    }
}

/** El total aportado del periodo, grande y solo; debajo lo de cada uno, los gastos de la conjunta y lo que queda. */
@Composable
private fun ResumenPeriodo(cifras: CifrasPeriodo, mes: YearMonth, nombre: (Persona) -> String) {
    val c = Conjunta.colores
    Tarjeta {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Text(
                when (cifras.periodo) {
                    Periodo.ESTE_MES -> stringResource(R.string.pareja_aportado_mes, Formato.mesLargo(mes))
                    Periodo.ESTE_ANO -> stringResource(R.string.pareja_aportado_ano, mes.year)
                    Periodo.DOCE_MESES -> stringResource(R.string.pareja_aportado_doce)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(cifras.total.enPantalla(), style = MaterialTheme.typography.headlineMedium)
        }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Persona.entries.forEach { persona -> FilaParte(nombre(persona), colorDe(persona), cifras.de(persona), cifras.total) }
            if (cifras.sinIdentificar != Dinero.CERO) {
                FilaParte(stringResource(R.string.pareja_sin_identificar), colorSinIdentificar(), cifras.sinIdentificar, cifras.total)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            FilaDato(stringResource(R.string.pareja_gastos), cifras.gastos.enPantalla())
            val diferencia = cifras.diferencia
            FilaDato(
                stringResource(R.string.pareja_diferencia),
                importeEnPantalla((if (diferencia.centimos > 0) "+" else "") + diferencia.formatear()),
                color = if (diferencia.esNegativo) c.negativo else c.positivo,
            )
        }
    }
}

/** Una parte del total: de quién es (con su color), qué tanto por ciento supone y cuánto es. */
@Composable
private fun FilaParte(etiqueta: String, color: Color, importe: Dinero, total: Dinero) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Punto(color)
        Text(etiqueta, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            Formato.porcentaje(porcentaje(importe, total)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(importe.enPantalla(), style = MaterialTheme.typography.titleMedium)
    }
}

/**
 * Cómo van frente al reparto acordado, en una frase neutra, con una barra que enseña la parte de cada uno y una raya
 * donde cae lo acordado. Solo cuentan las aportaciones identificadas.
 */
@Composable
private fun TarjetaEquilibrio(cifras: CifrasPeriodo, nombre: (Persona) -> String) {
    val equilibrio = cifras.equilibrio
    val reparto = equilibrio.reparto
    val p1 = nombre(Persona.P1)
    val p2 = nombre(Persona.P2)
    val delante = equilibrio.delante
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.pareja_equilibrio),
            icono = R.drawable.ic_pareja,
            subtitulo = stringResource(R.string.pareja_reparto_acordado, p1, reparto.de(Persona.P1), p2, reparto.de(Persona.P2)),
        )
        if (cifras.identificado == Dinero.CERO) {
            Text(
                stringResource(R.string.pareja_equilibrio_sin_datos),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                when {
                    delante == null -> stringResource(R.string.pareja_a_la_par)
                    reparto.aPartesIguales -> stringResource(R.string.pareja_delante, nombre(delante), equilibrio.deMas.enPantalla())
                    else -> stringResource(R.string.pareja_delante_reparto, nombre(delante), equilibrio.deMas.enPantalla())
                },
                style = MaterialTheme.typography.titleMedium,
            )
            val parteP1 = Formato.porcentaje(porcentaje(cifras.de(Persona.P1), cifras.identificado))
            val parteP2 = Formato.porcentaje(porcentaje(cifras.de(Persona.P2), cifras.identificado))
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                BarraPartida(
                    tramos = listOf(
                        cifras.de(Persona.P1).centimos to colorDe(Persona.P1),
                        cifras.de(Persona.P2).centimos to colorDe(Persona.P2),
                    ),
                    descripcion = stringResource(
                        R.string.pareja_barra_equilibrio, p1, parteP1, p2, parteP2, reparto.de(Persona.P1), reparto.de(Persona.P2),
                    ),
                    marca = reparto.de(Persona.P1) / 100f,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                    Text(
                        stringResource(R.string.pareja_parte, p1, parteP1),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorDe(Persona.P1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.pareja_parte, p2, parteP2),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorDe(Persona.P2),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Text(
                listOfNotNull(
                    equilibrio.detras?.let { stringResource(R.string.pareja_falta, nombre(it), equilibrio.falta.enPantalla()) },
                    stringResource(R.string.pareja_raya),
                ).joinToString(" "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (cifras.sinIdentificar != Dinero.CERO) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = colorSinIdentificar(), modifier = Modifier.size(16.dp))
                Text(
                    stringResource(R.string.pareja_equilibrio_pendiente, cifras.sinIdentificar.enPantalla()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Barras por mes con lo de cada persona, en su color. En «Este mes» se pintan también los cinco meses anteriores, con
 * el mes en curso elegido. Tocar un mes enseña sus cifras debajo; tocarlo otra vez las quita.
 */
@Composable
private fun MesAMes(resumen: ResumenPareja, periodo: Periodo, nombre: (Persona) -> String) {
    val cifras = remember(resumen, periodo) { resumen.grafico(periodo) }
    var seleccion by rememberSaveable(periodo) { mutableStateOf(if (periodo == Periodo.ESTE_MES) cifras.lastIndex else null) }
    val p1 = nombre(Persona.P1)
    val p2 = nombre(Persona.P2)
    val colores = colorDe(Persona.P1) to colorDe(Persona.P2)
    val descripcion = stringResource(R.string.pareja_grafico_descripcion, cifras.map { textoDelMes(it, p1, p2) }.joinToString("; "))
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.pareja_mes_a_mes),
            icono = R.drawable.ic_grafico,
            subtitulo = stringResource(R.string.pareja_mes_a_mes_ayuda),
        )
        LeyendaIngresosGastos(p1, p2, colores)
        BarrasMensuales(
            meses = cifras.map { it.mes },
            ingresos = cifras.map { it.de(Persona.P1).centimos },
            gastos = cifras.map { it.de(Persona.P2).centimos },
            seleccion = seleccion,
            alSeleccionar = { seleccion = if (seleccion == it) null else it },
            descripcion = descripcion,
            colores = colores,
        )
        seleccion?.let(cifras::getOrNull)?.let { delMes ->
            Text(
                textoDelMes(delMes, p1, p2),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** `Septiembre de 2026: Ana 850,00 €, Luis 800,00 €`. */
@Composable
private fun textoDelMes(cifras: CifrasMes, p1: String, p2: String): String = stringResource(
    R.string.pareja_grafico_mes,
    Formato.mesLargo(cifras.mes).replaceFirstChar { it.uppercaseChar() },
    p1,
    cifras.de(Persona.P1).formatear(),
    p2,
    cifras.de(Persona.P2).formatear(),
)
