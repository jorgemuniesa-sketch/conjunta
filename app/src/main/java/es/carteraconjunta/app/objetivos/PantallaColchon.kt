package es.carteraconjunta.app.objetivos

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.destacados.cadaCuanto
import es.carteraconjunta.app.destacados.fechaCorta
import es.carteraconjunta.app.destacados.nombreDeRecibo
import es.carteraconjunta.app.movimientos.nombreCuenta
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.colchon.Colchon
import es.carteraconjunta.core.colchon.Colchones
import es.carteraconjunta.core.colchon.CosteDeVivir
import es.carteraconjunta.core.colchon.GastosAnuales
import java.time.LocalDate

/**
 * La pantalla de «Vuestro colchón», dentro de Inicio: los meses cubiertos con su meta (que se elige aquí), lo que cuesta
 * vivir un mes y de dónde sale, lo que hay en cada cuenta y los gastos anuales e irregulares. Se ve en la vista de toda
 * la app, que se puede cambiar sin salir.
 */
@Composable
internal fun PantallaDeColchon(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier) {
    BackHandler(onBack = alVolver)
    val vista = vistaElegida(app)
    val estado by recordarColchon(app)
    val meta by app.colchon.meta.collectAsStateWithLifecycle(null)
    val colchon = estado?.get(vista)
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l, vertical = Espacio.s),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            BotonVolver(stringResource(R.string.inicio), alVolver)
            Text(
                stringResource(R.string.inicio_tarjeta_colchon),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.colchon_ayuda),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, app.preferencias::elegirVista)
        if (colchon == null) {
            Cargando()
            return@Column
        }
        Cabecera(colchon)
        Meta(colchon, meta ?: colchon.meta) { app.colchon.elegirMeta(it) }
        colchon.coste?.let { CosteDeUnMes(it) }
        Liquido(colchon)
        Anuales(colchon.anuales, colchon.hoy)
        Text(
            stringResource(R.string.colchon_nota),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Espacio.xs, vertical = Espacio.s),
        )
    }
}

/** Arriba, en el verde de la marca: los meses cubiertos, grandes, con la barra hacia la meta; o que aún no se sabe. */
@Composable
private fun Cabecera(colchon: Colchon) {
    val meses = colchon.mesesCubiertos
    TarjetaDestacada {
        Text(stringResource(R.string.colchon_meses_cubiertos), style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.85f))
        if (meses == null) {
            Text(stringResource(R.string.colchon_aun_no_titulo), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                pluralStringResource(R.plurals.colchon_aun_no_texto, colchon.mesesQueFaltan, colchon.mesesQueFaltan),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.9f),
            )
            return@TarjetaDestacada
        }
        Text(textoMeses(meses), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.colchon_cubiertos), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
        Column(Modifier.padding(top = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            BarraColchon(fraccionDeMeta(meses, colchon.meta), Color.White, Color.White.copy(alpha = 0.22f))
            Text(textoMeta(colchon), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
}

/** La meta: 3, 6 o 12 meses, la misma en los dos móviles, y lo que haría falta para ella. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Meta(colchon: Colchon, elegida: Int, alElegir: (Int) -> Unit) {
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(stringResource(R.string.colchon_meta), icono = R.drawable.ic_objetivo_meta, subtitulo = stringResource(R.string.colchon_meta_ayuda))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Colchones.METAS.forEach { meses ->
                ChipOpcion(pluralStringResource(R.plurals.colchon_meta_opcion, meses, meses), meses == elegida, { alElegir(meses) })
            }
        }
        colchon.coste?.let { coste ->
            val haceFalta = Dinero(Math.multiplyExact(coste.total.centimos, elegida.toLong()))
            Text(
                pluralStringResource(R.plurals.colchon_hacen_falta, elegida, elegida, haceFalta.formatear()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Lo que cuesta vivir un mes: la cifra, grande, y sus dos partes (los recibos y el día a día), con el gasto de cada mes
 * que cuenta en barras: recibos y día a día lado a lado. Tocar un mes dice sus cifras.
 */
@Composable
private fun CosteDeUnMes(coste: CosteDeVivir) {
    val c = Conjunta.colores
    val colores = c.serie(0) to c.serie(1)
    var elegido by rememberSaveable(coste.meses.size) { mutableIntStateOf(coste.meses.lastIndex) }
    Tarjeta(separacion = Espacio.m) {
        CabeceraSeccion(
            stringResource(R.string.colchon_coste_titulo),
            icono = R.drawable.ic_calendario,
            subtitulo = pluralStringResource(R.plurals.colchon_coste_ayuda, coste.meses.size, coste.meses.size),
        )
        Text(coste.total.formatear(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Parte(
            R.drawable.ic_calendario,
            colores.first,
            stringResource(R.string.colchon_recibos),
            pluralStringResource(R.plurals.colchon_recibos_detalle, coste.cuantosRecibos, coste.cuantosRecibos),
            coste.recibos,
        )
        Parte(R.drawable.ic_cat_supermercado, colores.second, stringResource(R.string.colchon_variable), stringResource(R.string.colchon_variable_detalle), coste.variable)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        LeyendaIngresosGastos(stringResource(R.string.colchon_leyenda_recibos), stringResource(R.string.colchon_leyenda_variable), colores)
        val descripcion = coste.meses.map { m ->
            stringResource(R.string.colchon_grafico_mes, Formato.mesLargo(m.mes), m.recibos.formatear(), m.variable.formatear())
        }.joinToString("; ")
        BarrasMensuales(
            meses = coste.meses.map { it.mes },
            ingresos = coste.meses.map { it.recibos.centimos },
            gastos = coste.meses.map { it.variable.centimos },
            seleccion = elegido,
            alSeleccionar = { elegido = it },
            descripcion = stringResource(R.string.colchon_grafico, descripcion),
            altura = 160.dp,
            colores = colores,
        )
        coste.meses.getOrNull(elegido)?.let { m ->
            Text(
                stringResource(R.string.colchon_grafico_mes, Formato.mesLargo(m.mes).replaceFirstChar { it.uppercaseChar() }, m.recibos.formatear(), m.variable.formatear()),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(stringResource(R.string.colchon_mediana_nota), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Una parte de lo que cuesta vivir: su marca de color, qué es, una línea pequeña y su importe. */
@Composable
private fun Parte(@DrawableRes icono: Int, color: Color, nombre: String, detalle: String, importe: Dinero) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        IconoCirculo(icono, color, tamano = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nombre, style = MaterialTheme.typography.bodyLarge)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(importe.formatear(), style = MaterialTheme.typography.titleSmall)
    }
}

/** Lo que hay en las cuentas de la vista: la suma y cada cuenta con su saldo. La cartera no cuenta. */
@Composable
private fun Liquido(colchon: Colchon) {
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(stringResource(R.string.colchon_liquido_titulo), icono = R.drawable.ic_cuentas, subtitulo = stringResource(R.string.colchon_liquido_ayuda))
        Text(colchon.liquido.formatear(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        if (colchon.cuentas.isEmpty()) {
            Text(stringResource(R.string.colchon_sin_cuentas), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        colchon.cuentas.forEach { cuenta ->
            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(nombreCuenta(cuenta), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(cuenta.banco, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(cuenta.saldo?.formatear().orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (colchon.cuentasSinSaldo > 0) {
            Text(
                pluralStringResource(R.plurals.colchon_sin_saldo, colchon.cuentasSinSaldo, colchon.cuentasSinSaldo),
                style = MaterialTheme.typography.bodySmall,
                color = Conjunta.colores.estimado,
            )
        }
    }
}

/**
 * Los gastos anuales e irregulares: lo que suman al año, lo que toca apartar al mes y el próximo; debajo, cada recibo
 * con cada cuánto, cuándo toca y lo que cuesta. Solo informa: no aparta nada.
 */
@Composable
private fun Anuales(anuales: GastosAnuales, hoy: LocalDate) {
    Tarjeta(separacion = Espacio.m) {
        CabeceraSeccion(stringResource(R.string.colchon_anuales_titulo), icono = R.drawable.ic_calendario, subtitulo = stringResource(R.string.colchon_anuales_ayuda))
        val proximo = anuales.proximo
        if (proximo == null) {
            Text(stringResource(R.string.colchon_anuales_vacio), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Tarjeta
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
            Cifra(stringResource(R.string.colchon_anuales_al_ano), anuales.alAno.formatear(), Modifier.weight(1f))
            Cifra(stringResource(R.string.colchon_anuales_apartar), anuales.alMes.formatear(), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        anuales.recibos.forEachIndexed { i, recibo ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 52.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            FilaAnual(recibo, hoy, primero = i == 0)
        }
    }
}

@Composable
private fun Cifra(etiqueta: String, valor: String, modifier: Modifier, color: Color = Color.Unspecified) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.titleLarge, color = color, maxLines = 1)
    }
}

/** Un recibo anual o de cada varios meses: icono, nombre, cada cuánto y cuándo toca; a la derecha, su importe y al año. */
@Composable
private fun FilaAnual(recibo: Recibo, hoy: LocalDate, primero: Boolean) {
    val cuando = if (recibo.retrasado) {
        stringResource(R.string.recibos_tocaba, fechaCorta(recibo.siguiente, hoy))
    } else {
        stringResource(R.string.recibos_proximo, cadaCuanto(recibo.cadaMeses), fechaCorta(recibo.siguiente, hoy))
    }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(recibo.categoria)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (primero) {
                Text(
                    stringResource(R.string.colchon_anuales_proximo),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(nombreDeRecibo(recibo), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                cuando,
                style = MaterialTheme.typography.bodySmall,
                color = if (recibo.retrasado) Conjunta.colores.estimado else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(recibo.importe.formatear(), style = MaterialTheme.typography.titleSmall)
            if (recibo.cadaMeses < 12) {
                Text(
                    stringResource(R.string.colchon_al_ano, recibo.alAno.formatear()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
