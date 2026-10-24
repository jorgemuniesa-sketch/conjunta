package es.carteraconjunta.app.objetivos

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.destacados.cadaCuanto
import es.carteraconjunta.app.destacados.fechaCorta
import es.carteraconjunta.app.destacados.nombreDeRecibo
import es.carteraconjunta.app.movimientos.nombreCuenta
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.colorBaldosa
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
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.s, bottom = Espacio.xxl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreTarjetas),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            BotonVolver(stringResource(R.string.inicio), alVolver)
            TituloPantalla(stringResource(R.string.inicio_tarjeta_colchon), descripcion = stringResource(R.string.colchon_ayuda))
        }
        SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, app.preferencias::elegirVista)
        if (colchon == null) {
            // Mientras se calcula, la forma de lo que va a llegar: el panel, la meta y la tarjeta del coste.
            Esqueleto {
                Hueso(Modifier.fillMaxWidth().height(216.dp), MaterialTheme.shapes.extraLarge)
                Hueso(Modifier.fillMaxWidth().height(132.dp), MaterialTheme.shapes.large)
                Hueso(Modifier.fillMaxWidth().height(320.dp), MaterialTheme.shapes.large)
            }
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
        )
    }
}

/**
 * Arriba, en el panel de tinta: los meses cubiertos, lo más grande de la pantalla, con la barra hacia la meta y lo que
 * falta para ella; o, si aún no se sabe lo que cuesta vivir un mes, por qué.
 */
@Composable
private fun Cabecera(colchon: Colchon) {
    val meses = colchon.mesesCubiertos
    val blanco = Color.White
    TarjetaDestacada {
        Text(stringResource(R.string.colchon_meses_cubiertos), style = MaterialTheme.typography.labelLarge, color = blanco.copy(alpha = 0.8f))
        if (meses == null) {
            Text(stringResource(R.string.colchon_aun_no_titulo), style = MaterialTheme.typography.headlineMedium, color = blanco)
            Text(
                pluralStringResource(R.plurals.colchon_aun_no_texto, colchon.mesesQueFaltan, colchon.mesesQueFaltan),
                style = MaterialTheme.typography.bodyMedium,
                color = blanco.copy(alpha = 0.85f),
            )
            return@TarjetaDestacada
        }
        // El número manda; «meses», a la mitad, sobre la misma línea: se lee primero cuánto.
        val texto = textoMeses(meses)
        val corte = texto.indexOf(' ')
        Text(
            buildAnnotatedString {
                append(texto)
                if (corte > 0) addStyle(SpanStyle(fontSize = 0.5.em), corte, texto.length)
            },
            style = MaterialTheme.typography.displayMedium,
            color = blanco,
            modifier = Modifier.semantics { heading() },
        )
        // «Meses cubiertos» ya lo dice la etiqueta, y con qué, la frase de arriba de la pantalla: aquí no se repite.
        Column(Modifier.padding(top = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            BarraMeta(fraccionDeMeta(meses, colchon.meta), colchon.meta)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                if (colchon.metaCumplida) {
                    Icon(painterResource(R.drawable.ic_check_circulo), contentDescription = null, tint = blanco, modifier = Modifier.size(16.dp))
                }
                Text(textoMeta(colchon), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = blanco)
            }
        }
    }
}

/**
 * La barra hacia la meta sobre el panel de tinta, con una muesca por cada mes de la meta: se cuentan los meses de un
 * vistazo. Crece al aparecer, como las barras de progreso de la app. Decorativa: lo que dice va escrito debajo.
 */
@Composable
private fun BarraMeta(fraccion: Float, meta: Int) {
    val avance = remember { Animatable(0f) }
    LaunchedEffect(fraccion) { avance.animateTo(fraccion, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    val pista = Color.White.copy(alpha = 0.18f)
    val lleno = Color.White
    val muesca = Conjunta.colores.destacadoFin.copy(alpha = 0.55f)
    Canvas(Modifier.fillMaxWidth().height(10.dp).clearAndSetSemantics {}) {
        val radio = CornerRadius(size.height / 2)
        drawRoundRect(pista, cornerRadius = radio)
        if (avance.value > 0f) {
            drawRoundRect(lleno, size = Size((size.width * avance.value).coerceAtLeast(size.height), size.height), cornerRadius = radio)
        }
        // Una raya fina entre mes y mes, del verde del panel: parten la barra sin ensuciarla.
        if (meta in 2..24) {
            for (i in 1 until meta) {
                val x = size.width * i / meta
                drawLine(muesca, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.5.dp.toPx())
            }
        }
    }
}

/** La meta: 3, 6 o 12 meses, la misma en los dos móviles, y lo que haría falta para ella. */
@Composable
private fun Meta(colchon: Colchon, elegida: Int, alElegir: (Int) -> Unit) {
    Tarjeta {
        CabeceraSeccion(stringResource(R.string.colchon_meta), icono = R.drawable.ic_objetivo_meta, subtitulo = stringResource(R.string.colchon_meta_ayuda))
        val metas = Colchones.METAS
        Segmentado(
            opciones = metas.map { pluralStringResource(R.plurals.colchon_meta_opcion, it, it) },
            elegida = metas.indexOf(elegida),
            alElegir = { alElegir(metas[it]) },
        )
        colchon.coste?.let { coste ->
            val haceFalta = Dinero(Math.multiplyExact(coste.total.centimos, elegida.toLong()))
            Text(
                pluralStringResource(R.plurals.colchon_hacen_falta, elegida, elegida, haceFalta.formatear()),
                style = MaterialTheme.typography.bodyMedium,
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
    Tarjeta(separacion = Espacio.l) {
        CabeceraSeccion(
            stringResource(R.string.colchon_coste_titulo),
            icono = R.drawable.ic_calendario,
            subtitulo = pluralStringResource(R.plurals.colchon_coste_ayuda, coste.meses.size, coste.meses.size),
        )
        TextoImporte(coste.total.formatear(), estilo = MaterialTheme.typography.headlineMedium)
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Parte(
                R.drawable.ic_calendario,
                colores.first,
                stringResource(R.string.colchon_recibos),
                pluralStringResource(R.plurals.colchon_recibos_detalle, coste.cuantosRecibos, coste.cuantosRecibos),
                coste.recibos,
            )
            Parte(R.drawable.ic_cat_supermercado, colores.second, stringResource(R.string.colchon_variable), stringResource(R.string.colchon_variable_detalle), coste.variable)
        }
        Separador()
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
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.m),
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
        IconoCirculo(icono, color, tamano = 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nombre, style = MaterialTheme.typography.titleSmall)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(importe.formatear(), style = MaterialTheme.typography.titleSmall)
    }
}

/** Lo que hay en las cuentas de la vista: la suma y cada cuenta con su saldo. La cartera no cuenta. */
@Composable
private fun Liquido(colchon: Colchon) {
    Tarjeta {
        CabeceraSeccion(stringResource(R.string.colchon_liquido_titulo), icono = R.drawable.ic_cuentas, subtitulo = stringResource(R.string.colchon_liquido_ayuda))
        TextoImporte(colchon.liquido.formatear(), estilo = MaterialTheme.typography.headlineMedium)
        if (colchon.cuentas.isEmpty()) {
            Text(stringResource(R.string.colchon_sin_cuentas), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column {
            colchon.cuentas.forEachIndexed { i, cuenta ->
                if (i > 0) Separador()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = Espacio.s).semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = Espacio.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(nombreCuenta(cuenta), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(cuenta.banco, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(cuenta.saldo?.formatear().orEmpty(), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        if (colchon.cuentasSinSaldo > 0) {
            BandaAviso(pluralStringResource(R.plurals.colchon_sin_saldo, colchon.cuentasSinSaldo, colchon.cuentasSinSaldo))
        }
    }
}

/**
 * Los gastos anuales e irregulares: lo que suman al año y lo que toca apartar al mes, en dos baldosas; debajo, cada
 * recibo con cada cuánto, cuándo toca y lo que cuesta, el próximo primero. Solo informa: no aparta nada.
 */
@Composable
private fun Anuales(anuales: GastosAnuales, hoy: LocalDate) {
    Tarjeta(separacion = Espacio.l) {
        CabeceraSeccion(stringResource(R.string.colchon_anuales_titulo), icono = R.drawable.ic_calendario, subtitulo = stringResource(R.string.colchon_anuales_ayuda))
        val proximo = anuales.proximo
        if (proximo == null) {
            EstadoVacio(stringResource(R.string.colchon_anuales_vacio_titulo), stringResource(R.string.colchon_anuales_vacio), compacto = true)
            return@Tarjeta
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Cifra(stringResource(R.string.colchon_anuales_al_ano), anuales.alAno.formatear(), Modifier.weight(1f))
            // En tinta, como «Al año» a su lado: no es una ganancia ni algo que se toca.
            Cifra(stringResource(R.string.colchon_anuales_apartar), anuales.alMes.formatear(), Modifier.weight(1f), MaterialTheme.colorScheme.onSurface)
        }
        Column {
            anuales.recibos.forEachIndexed { i, recibo ->
                if (i > 0) Separador(Modifier.padding(start = 40.dp + Espacio.m))
                FilaAnual(recibo, hoy, primero = i == 0)
            }
        }
    }
}

/** Una cifra en su baldosa: la etiqueta arriba y el importe grande debajo. */
@Composable
private fun Cifra(etiqueta: String, valor: String, modifier: Modifier, color: Color = Color.Unspecified) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(MaterialTheme.shapes.medium)
            .background(colorBaldosa())
            .padding(horizontal = Espacio.m, vertical = 14.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoImporte(valor, estilo = MaterialTheme.typography.headlineSmall, color = color)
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
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = Espacio.s).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(recibo.categoria)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (primero) {
                Text(
                    stringResource(R.string.colchon_anuales_proximo),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(nombreDeRecibo(recibo), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                cuando,
                style = MaterialTheme.typography.bodySmall,
                color = if (recibo.retrasado) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant,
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
