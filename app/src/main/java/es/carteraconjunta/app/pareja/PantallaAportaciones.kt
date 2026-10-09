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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorCategoria
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.pareja.CifrasMes
import es.carteraconjunta.core.pareja.CifrasPeriodo
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.ResumenPareja
import java.time.YearMonth

/**
 * La pantalla de la cuenta conjunta, dentro de Inicio: el periodo; lo que entra, lo que sale y lo que queda; de dónde
 * viene lo que entra; las barras de cada mes; en qué se va (los gastos por categoría); las entradas una a una (las que
 * no se sabe de quién son, arriba, para decirlo con un toque) y cómo se reconocen. Son las cuentas de vuestro dinero
 * común: no se compara a las dos personas ni se habla de quién pone más. Los importes se pintan con `enPantalla`.
 */
@Composable
internal fun ContenidoConjunta(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = alVolver)
    val repo = app.pareja
    val resumen by repo.resumen.collectAsStateWithLifecycle()
    val ajustes by repo.acuerdos.ajustes.collectAsStateWithLifecycle()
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
                !listo.hayMovimiento -> {
                    Tarjeta {
                        EstadoVacio(
                            stringResource(R.string.pareja_sin_movimiento_titulo),
                            stringResource(R.string.pareja_sin_movimiento_texto),
                            icono = R.drawable.ic_pareja,
                        )
                    }
                    // Lo que ha entrado de otra cuenta conjunta no cuenta: se deja a mano por si era una aportación.
                    EntradasAparte(listo.de(Periodo.DOCE_MESES).aparte) { elegida = it }
                    ComoSeReconocen(repo.acuerdos, ajustes, nombre)
                }
                else -> {
                    val cifras = listo.de(periodo)
                    SelectorPeriodo(periodo) { periodo = it }
                    ResumenPeriodo(cifras, listo.mes)
                    DeDondeViene(cifras, nombre)
                    // El eje del gráfico lleva importes: con los importes ocultos no se pinta.
                    if (!LocalImportesOcultos.current) MesAMes(listo, periodo)
                    EnQueSeVa(cifras)
                    ListaAportaciones(cifras, nombre, alElegir = { elegida = it }, alAsignar = repo.acuerdos::asignar)
                    ComoSeReconocen(repo.acuerdos, ajustes, nombre)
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
                if (entrada.aMano || asignacion != entrada.actual) repo.acuerdos.asignar(entrada.clave, asignacion)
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

/**
 * Lo que queda del periodo, grande y solo, y debajo lo que ha entrado y lo que ha salido. Si ha salido dinero hacia
 * otras cuentas sin ser un gasto (un traspaso, una inversión), se dice aparte: no resta de lo que queda, pero explica
 * por qué el saldo no ha crecido tanto.
 */
@Composable
private fun ResumenPeriodo(cifras: CifrasPeriodo, mes: YearMonth) {
    val c = Conjunta.colores
    val queda = cifras.queda
    val etiqueta = when (cifras.periodo) {
        Periodo.ESTE_MES -> stringResource(R.string.pareja_queda_mes, Formato.mesLargo(mes))
        Periodo.ESTE_ANO -> stringResource(R.string.pareja_queda_ano, mes.year)
        Periodo.DOCE_MESES -> stringResource(R.string.pareja_queda_doce)
    }
    Tarjeta {
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Text(etiqueta, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                importeEnPantalla(conSigno(queda)),
                style = MaterialTheme.typography.headlineMedium,
                color = colorDeSigno(queda),
                maxLines = 1,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Baldosa(stringResource(R.string.pareja_entra), cifras.entra.enPantalla(), c.positivo, R.drawable.ic_flecha_subida, Modifier.weight(1f))
            Baldosa(stringResource(R.string.pareja_sale), cifras.gastos.enPantalla(), c.negativo, R.drawable.ic_flecha_bajada, Modifier.weight(1f))
        }
        if (cifras.aOtrasCuentas.centimos > 0) {
            Nota(stringResource(R.string.pareja_a_otras_cuentas, cifras.aOtrasCuentas.enPantalla()))
        }
    }
}

/**
 * De dónde viene lo que entra: una barra partida con lo de cada persona, lo que no se sabe de quién es y las demás
 * entradas, y una fila por cada una con su importe. Es el origen del dinero de la casa, no una comparación: no lleva
 * tantos por ciento y lo que está a cero no sale.
 */
@Composable
private fun DeDondeViene(cifras: CifrasPeriodo, nombre: (Persona) -> String) {
    val origenes = buildList {
        Persona.entries.forEach { persona -> add(Origen(nombre(persona), null, colorDe(persona), cifras.de(persona))) }
        add(Origen(stringResource(R.string.pareja_sin_identificar), stringResource(R.string.pareja_sin_identificar_ayuda), colorSinIdentificar(), cifras.sinIdentificar))
        add(Origen(stringResource(R.string.pareja_otras_entradas), stringResource(R.string.pareja_otras_entradas_ayuda), colorOtrasEntradas(), cifras.otrasEntradas))
    }.filter { it.importe.centimos > 0 }
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.pareja_de_donde),
            icono = R.drawable.ic_pareja,
            subtitulo = stringResource(R.string.pareja_de_donde_ayuda),
        )
        if (origenes.isEmpty()) {
            Text(
                stringResource(R.string.pareja_nada_entra),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            BarraPartida(tramos = origenes.map { it.importe.centimos to it.color }, descripcion = null)
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                origenes.forEach { FilaOrigen(it) }
            }
        }
    }
}

/** Una de las partes de lo que entra. [ayuda] dice qué es, si el nombre no basta. */
private data class Origen(val etiqueta: String, val ayuda: String?, val color: Color, val importe: Dinero)

@Composable
private fun FilaOrigen(origen: Origen) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Punto(origen.color)
        Column(Modifier.weight(1f)) {
            Text(origen.etiqueta, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            if (origen.ayuda != null) {
                Text(origen.ayuda, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(origen.importe.enPantalla(), style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

/**
 * Barras por mes con lo que entra (verde) y lo que sale (coral). En «Este mes» se pintan también los cinco meses
 * anteriores, con el mes en curso elegido. Tocar un mes enseña sus cifras debajo; tocarlo otra vez las quita.
 */
@Composable
private fun MesAMes(resumen: ResumenPareja, periodo: Periodo) {
    val meses = remember(resumen, periodo) { resumen.grafico(periodo) }
    var seleccion by rememberSaveable(periodo) { mutableStateOf(if (periodo == Periodo.ESTE_MES) meses.lastIndex else null) }
    val descripcion = stringResource(R.string.pareja_grafico_descripcion, meses.map { textoDelMes(it) }.joinToString("; "))
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.pareja_mes_a_mes),
            icono = R.drawable.ic_grafico,
            subtitulo = stringResource(R.string.pareja_mes_a_mes_ayuda),
        )
        LeyendaIngresosGastos(stringResource(R.string.pareja_entra), stringResource(R.string.pareja_sale))
        BarrasMensuales(
            meses = meses.map { it.mes },
            ingresos = meses.map { it.entra.centimos },
            gastos = meses.map { it.gastos.centimos },
            seleccion = seleccion,
            alSeleccionar = { seleccion = if (seleccion == it) null else it },
            descripcion = descripcion,
        )
        seleccion?.let(meses::getOrNull)?.let { delMes ->
            Text(
                textoDelMes(delMes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** `Septiembre de 2026: entra 1.650,00 €, sale 1.360,20 €, queda +289,80 €`. */
@Composable
private fun textoDelMes(cifras: CifrasMes): String = stringResource(
    R.string.pareja_grafico_mes,
    Formato.mesLargo(cifras.mes).replaceFirstChar { it.uppercaseChar() },
    cifras.entra.formatear(),
    cifras.gastos.formatear(),
    conSigno(cifras.queda),
)

/** Cuántas categorías de gasto se enseñan antes de «Ver las N». */
private const val CATEGORIAS_VISIBLES = 5

/**
 * En qué se va el dinero de la conjunta: sus gastos por categoría, de mayor a menor, cada uno con su parte de lo
 * gastado y una barra frente a la categoría de más gasto.
 */
@Composable
private fun EnQueSeVa(cifras: CifrasPeriodo) {
    val categorias = cifras.gastosPorCategoria.toList()
    var todas by rememberSaveable(cifras.periodo) { mutableStateOf(false) }
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.pareja_gastos_titulo),
            icono = R.drawable.ic_cartera,
            subtitulo = stringResource(R.string.pareja_gastos_ayuda),
        )
        if (categorias.isEmpty()) {
            Text(
                stringResource(R.string.pareja_sin_gastos),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val mayor = categorias.first().second
            val visibles = if (todas) categorias else categorias.take(CATEGORIAS_VISIBLES)
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                visibles.forEach { (categoria, importe) -> FilaCategoria(categoria, importe, mayor, cifras.gastos) }
            }
            if (categorias.size > CATEGORIAS_VISIBLES) {
                TextButton(onClick = { todas = !todas }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (todas) stringResource(R.string.pareja_ver_menos) else stringResource(R.string.pareja_ver_todas, categorias.size))
                }
            }
        }
    }
}

/** Una categoría de gasto: su icono, su nombre con la barra debajo, el importe y lo que supone de lo gastado. */
@Composable
private fun FilaCategoria(categoria: Categoria, importe: Dinero, mayor: Dinero, gastos: Dinero) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(categoria, tamano = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(categoria.nombre, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text(importe.enPantalla(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                BarraProporcion(importe.centimos, mayor.centimos, colorCategoria(categoria), Modifier.weight(1f))
                Text(
                    Formato.porcentaje(porcentaje(importe, gastos)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Una línea para leer bien las cifras, con su icono. */
@Composable
private fun Nota(texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Icon(
            painterResource(R.drawable.ic_info),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 1.dp).size(16.dp),
        )
        Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
