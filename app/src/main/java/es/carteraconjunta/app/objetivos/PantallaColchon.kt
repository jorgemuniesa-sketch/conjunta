package es.carteraconjunta.app.objetivos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.Noche
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BloqueDePortada
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FichaIcono
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaDe
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.colchon.Colchon
import es.carteraconjunta.core.colchon.Colchones
import es.carteraconjunta.core.colchon.CosteDeVivir
import es.carteraconjunta.core.colchon.GastosAnuales
import es.carteraconjunta.core.modelo.Vista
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
    PantallaInterior(stringResource(R.string.inicio), alVolver, modifier, titulo = stringResource(R.string.inicio_tarjeta_colchon), separacion = Espacio.entreSecciones) {
        SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, app.preferencias::elegirVista)
        if (colchon == null) {
            // Mientras se calcula, la forma de lo que va a llegar: la frase, la barra y las filas del coste.
            Esqueleto {
                Hueso(Modifier.fillMaxWidth().height(64.dp))
                Hueso(Modifier.fillMaxWidth().height(24.dp))
                repeat(4) { HuesoDeFila() }
            }
            return@PantallaInterior
        }
        Cabecera(colchon, vista, nombresVista { app.preferencias.nombre(it) }.getValue(vista), meta ?: colchon.meta) { app.colchon.elegirMeta(it) }
        colchon.coste?.let { CosteDeUnMes(it) }
        Liquido(colchon, conCirculos = vista == Vista.TOTAL)
        Anuales(colchon.anuales, colchon.hoy)
        Text(
            stringResource(R.string.colchon_nota),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Lo primero: los meses que se vivirían con lo que hay, en una frase, con la barra hacia la meta (3, 6 o 12 meses, la misma
 * en los dos móviles) y lo que falta para ella; o, si aún no se sabe lo que cuesta vivir un mes, por qué. En una vista sin
 * gastos (una cuenta que solo invierte) no hay nada que cubrir, y tampoco una meta que elegir ahí.
 */
@Composable
private fun Cabecera(colchon: Colchon, vista: Vista, nombre: String, elegida: Int, alElegir: (Int) -> Unit) {
    val meses = colchon.mesesCubiertos
    BloqueDePortada(vista) {
        when {
            meses == null && colchon.coste != null -> Frase(stringResource(R.string.colchon_sin_gastos))
            meses == null -> {
                Frase(stringResource(R.string.colchon_aun_no_titulo))
                Text(pluralStringResource(R.plurals.colchon_aun_no_texto, colchon.mesesQueFaltan, colchon.mesesQueFaltan), style = MaterialTheme.typography.bodyLarge)
            }
            else -> {
                Frase(
                    when (vista) {
                        Vista.TOTAL -> stringResource(R.string.colchon_frase_total, textoMeses(meses))
                        Vista.CONJUNTA -> stringResource(R.string.colchon_frase_conjunta, textoMeses(meses))
                        else -> stringResource(R.string.colchon_frase_persona, nombre, textoMeses(meses))
                    },
                )
                BarraMeta(fraccionDeMeta(meses, colchon.meta), colchon.meta)
                Text(textoMeta(colchon), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
    if (meses == null && colchon.coste != null) return
    Tarjeta {
        val metas = Colchones.METAS
        Text(stringResource(R.string.colchon_meta_ayuda), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Segmentado(
            opciones = metas.map { pluralStringResource(R.plurals.colchon_meta_opcion, it, it) },
            elegida = metas.indexOf(elegida),
            alElegir = { alElegir(metas[it]) },
        )
    }
}

/**
 * La barra hacia la meta, con un trozo por cada mes: se cuentan los meses de un vistazo. Crece al aparecer. Decorativa: lo
 * que dice va escrito debajo.
 */
@Composable
private fun BarraMeta(fraccion: Float, meta: Int) {
    val avance = remember { Animatable(0f) }
    LaunchedEffect(fraccion) { avance.animateTo(fraccion, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    val pista = Noche.copy(alpha = 0.16f)
    Canvas(Modifier.fillMaxWidth().height(20.dp).clearAndSetSemantics {}) {
        val cortes = meta.takeIf { it in 2..24 } ?: 1
        val aire = 4.dp.toPx()
        val ancho = (size.width - aire * (cortes - 1)) / cortes
        val redondo = CornerRadius(minOf(size.height, ancho) / 2)
        for (i in 0 until cortes) {
            val x = i * (ancho + aire)
            drawRoundRect(pista, Offset(x, 0f), Size(ancho, size.height), redondo)
            val suyo = (avance.value * cortes - i).coerceIn(0f, 1f)
            if (suyo > 0f) clipRect(left = x, right = x + ancho * suyo) { drawRoundRect(Noche, Offset(x, 0f), Size(ancho, size.height), redondo) }
        }
    }
}

/**
 * Lo que cuesta vivir un mes, como una suma (los recibos más el día a día), y el gasto de cada mes que cuenta en barras: la
 * barra entera es el mes y lo oscuro, los recibos. Tocar un mes dice sus cifras.
 */
@Composable
private fun CosteDeUnMes(coste: CosteDeVivir) {
    var elegido by rememberSaveable(coste.meses.size) { mutableIntStateOf(coste.meses.lastIndex) }
    Seccion(
        stringResource(R.string.colchon_coste_titulo),
        subtitulo = pluralStringResource(R.plurals.colchon_coste_ayuda, coste.meses.size, coste.meses.size),
    ) {
        FilaLibro(
            stringResource(R.string.colchon_recibos),
            coste.recibos.formatear(),
            detalle = pluralStringResource(R.plurals.colchon_recibos_detalle, coste.cuantosRecibos, coste.cuantosRecibos),
        )
        FilaLibro(stringResource(R.string.colchon_variable), coste.variable.formatear(), detalle = stringResource(R.string.colchon_variable_detalle))
        FilaLibro(stringResource(R.string.colchon_total_mes), coste.total.formatear(), total = true)
        Column(Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.l), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            LeyendaIngresosGastos(stringResource(R.string.colchon_leyenda_todo), stringResource(R.string.colchon_leyenda_recibos))
            val descripcion = coste.meses.map { m ->
                stringResource(R.string.colchon_grafico_mes, Formato.mesLargo(m.mes), m.recibos.formatear(), m.variable.formatear())
            }.joinToString("; ")
            BarrasMensuales(
                meses = coste.meses.map { it.mes },
                ingresos = coste.meses.map { (it.recibos + it.variable).centimos },
                gastos = coste.meses.map { it.recibos.centimos },
                seleccion = elegido,
                alSeleccionar = { elegido = it },
                descripcion = stringResource(R.string.colchon_grafico, descripcion),
                altura = 160.dp,
            )
            coste.meses.getOrNull(elegido)?.let { m ->
                Text(
                    stringResource(R.string.colchon_grafico_mes, Formato.mesLargo(m.mes).replaceFirstChar { it.uppercaseChar() }, m.recibos.formatear(), m.variable.formatear()),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(stringResource(R.string.colchon_mediana_nota), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Lo que hay en las cuentas de la vista: cada cuenta con su saldo y la suma, y con [conCirculos], de quién es. La cartera no cuenta. */
@Composable
private fun Liquido(colchon: Colchon, conCirculos: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        Seccion(stringResource(R.string.colchon_liquido_titulo), subtitulo = stringResource(R.string.colchon_liquido_ayuda)) {
            if (colchon.cuentas.isEmpty()) FilaLibro(stringResource(R.string.colchon_sin_cuentas), importe = null)
            colchon.cuentas.forEach { cuenta ->
                FilaLibro(
                    nombreCuenta(cuenta),
                    cuenta.saldo?.formatear().orEmpty(),
                    detalle = cuenta.banco,
                    icono = { FichaIcono(R.drawable.ic_cuentas, Conjunta.colores.de(vistaDe(cuenta.titular))) },
                )
            }
            if (colchon.cuentas.size > 1) FilaLibro(stringResource(R.string.cartera_total), colchon.liquido.formatear(), total = true)
        }
        if (colchon.cuentasSinSaldo > 0) {
            BandaAviso(pluralStringResource(R.plurals.colchon_sin_saldo, colchon.cuentasSinSaldo, colchon.cuentasSinSaldo))
        }
    }
}

/**
 * Los gastos anuales e irregulares: lo que suman al año y lo que toca apartar al mes; debajo, cada recibo con cada cuánto,
 * cuándo toca y lo que cuesta, el próximo primero. Solo informa: no aparta nada.
 */
@Composable
private fun Anuales(anuales: GastosAnuales, hoy: LocalDate) {
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        CabeceraSeccion(stringResource(R.string.colchon_anuales_titulo), Modifier.padding(horizontal = Espacio.margen), subtitulo = stringResource(R.string.colchon_anuales_ayuda))
        if (anuales.proximo == null) {
            Box(Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.m)) {
                EstadoVacio(stringResource(R.string.colchon_anuales_vacio_titulo), stringResource(R.string.colchon_anuales_vacio), compacto = true)
            }
            return@Tarjeta
        }
        Box(Modifier.padding(horizontal = Espacio.margen)) {
            Cifras(
                listOf(
                    Cifra(stringResource(R.string.colchon_anuales_apartar), anuales.alMes.formatear()),
                    Cifra(stringResource(R.string.colchon_anuales_al_ano), anuales.alAno.formatear()),
                ),
            )
        }
        anuales.recibos.forEach { recibo -> FilaAnual(recibo, hoy) }
    }
}

/** Un recibo anual o de cada varios meses: nombre, cada cuánto y cuándo toca; a la derecha, su importe y al año. */
@Composable
private fun FilaAnual(recibo: Recibo, hoy: LocalDate) = FilaLibro(
    titulo = nombreDeRecibo(recibo),
    importe = recibo.importe.formatear(),
    detalle = if (recibo.retrasado) {
        stringResource(R.string.recibos_tocaba, fechaCorta(recibo.siguiente, hoy))
    } else {
        stringResource(R.string.recibos_proximo, cadaCuanto(recibo.cadaMeses), fechaCorta(recibo.siguiente, hoy))
    },
    colorDetalle = if (recibo.retrasado) Conjunta.colores.atencion else Color.Unspecified,
    nota = if (recibo.cadaMeses < 12) stringResource(R.string.colchon_al_ano, recibo.alAno.formatear()) else null,
    icono = { IconoCategoria(recibo.categoria) },
)
