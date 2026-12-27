package es.carteraconjunta.app.cartera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado
import java.time.LocalDate

/*
 * «Cómo va la bolsa»: lo que han hecho los ETF de la cartera de la vista, sin contar lo aportado (ver *Cómo va la
 * bolsa* en docs/PLAN.md). Las cuentas son de core ([es.carteraconjunta.core.inversiones.Mercado]) y llegan ya hechas
 * en el estado de cada pestaña; aquí solo se pintan.
 */

/**
 * «Cómo va la bolsa» en la pestaña Cartera: todos los periodos a la vez, uno por fila, con lo que ha hecho la bolsa con la
 * cartera en euros y en tanto por ciento. Tocar uno lo despliega: lo que valía al empezar, lo que se aportó y cada ETF. Sin
 * nada que contar ([CarteraDeVista.mercado] vacío) no pinta nada.
 */
@Composable
internal fun ComoVaLaBolsa(cartera: CarteraDeVista, nombreVista: String, modifier: Modifier = Modifier, hoy: LocalDate = AppConjunta.hoyMadridFecha()) {
    val mercado = cartera.mercado
    if (mercado.isEmpty()) return
    var abierto by rememberSaveable { mutableStateOf<String?>(null) }
    Seccion(stringResource(R.string.mercado_titulo), modifier, subtitulo = subtituloMercado(nombreVista)) {
        PeriodoMercado.entries.forEach { periodo ->
            val datos = mercado[periodo] ?: return@forEach
            val esEste = abierto == periodo.name
            val estado = stringResource(if (esEste) R.string.cartera_seccion_abierta else R.string.cartera_seccion_plegada)
            FilaLibro(
                titulo = nombrePeriodo(periodo, datos, hoy),
                importe = Panel.conSigno(datos.ganancia),
                modifier = Modifier.semantics { stateDescription = estado },
                detalle = desdeCuando(datos),
                nota = Panel.porcentaje(datos.rentabilidad),
                colorNota = colorDeSigno(datos.rentabilidad.signum()),
                accion = stringResource(if (esEste) R.string.cartera_plegar else R.string.cartera_ver),
                alTocar = { abierto = if (esEste) null else periodo.name },
                desplegada = esEste,
            )
            AnimatedVisibility(
                esEste,
                enter = expandVertically(tween(Movimiento.MEDIO, easing = Movimiento.Llegada)) + fadeIn(tween(Movimiento.MEDIO, delayMillis = 40)),
                exit = shrinkVertically(tween(Movimiento.MEDIO, easing = Movimiento.Estandar)) + fadeOut(tween(Movimiento.CORTO)),
            ) { DetalleDelPeriodo(datos, cartera) }
        }
    }
}

/** Lo que hay dentro de un periodo: cada ETF con lo que ha supuesto y, debajo, lo que hay que saber para que cuadre. */
@Composable
private fun DetalleDelPeriodo(datos: MercadoDePeriodo, cartera: CarteraDeVista) {
    val filas = cartera.filas.associateBy { it.etf.isin }
    Column(Modifier.fillMaxWidth().background(colorBaldosa())) {
        datos.etfs.forEach { etf ->
            // Un ETF que tuvo participaciones en el periodo y ya no tiene no está entre las filas de la cartera.
            val nombre = filas[etf.isin]?.etf?.nombre ?: cartera.sinPosicion.firstOrNull { it.isin == etf.isin }?.nombre ?: etf.isin
            val cambio = Panel.porcentaje(etf.variacion)
            FilaLibro(
                titulo = nombreCorto(nombre),
                importe = Panel.conSigno(etf.ganancia),
                detalle = stringResource(if (datos.recortado) R.string.mercado_etf_precio_periodo else R.string.mercado_etf_precio, cambio),
                colorDetalle = colorDeSigno(etf.variacion?.signum() ?: 0),
            )
        }
        Column(Modifier.padding(horizontal = Espacio.margen, vertical = Espacio.m), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            val (desde, hasta) = TextosMercado.extremos(datos.desde, datos.hasta)
            if (datos.recortado) Detalle(stringResource(R.string.mercado_recortado, desde))
            val valia = if (datos.periodo == PeriodoMercado.DIA) R.string.mercado_valor_anterior else R.string.mercado_valor_inicial
            Detalle(stringResource(valia, datos.valorInicial.formatear()))
            // Lo aportado de vuestro bolsillo, o lo que ha vuelto con las ventas si pasa de lo comprado, y aparte lo que
            // regaló Trade Republic: con todo eso, el valor de hoy es el inicial más lo aportado más la ganancia.
            val vuestro = datos.aportadoVuestro
            if (vuestro.centimos > 0) Detalle(stringResource(R.string.mercado_aportado, vuestro.formatear()))
            if (vuestro.centimos < 0) Detalle(stringResource(R.string.mercado_sacado, (-vuestro).formatear()))
            if (datos.regalado.centimos > 0) Detalle(stringResource(R.string.mercado_saveback, datos.regalado.formatear()))
            Detalle(stringResource(R.string.mercado_cierres, hasta))
            // Cómo se cuentan los porcentajes: la misma explicación siempre, plegada detrás de su (i).
            AyudaPlegada(stringResource(R.string.mercado_nota))
        }
    }
}

/**
 * La sección de Inicio: de un vistazo, el último día, el mes y el año. [alAbrir] lleva a la pestaña Cartera. Sin nada que
 * contar no pinta nada.
 */
@Composable
internal fun TarjetaMercado(
    mercado: Map<PeriodoMercado, MercadoDePeriodo>,
    nombreVista: String,
    modifier: Modifier = Modifier,
    alAbrir: (() -> Unit)? = null,
    hoy: LocalDate = AppConjunta.hoyMadridFecha(),
) {
    val celdas = PERIODOS_DE_INICIO.mapNotNull { mercado[it] }
    if (celdas.isEmpty()) return
    Tarjeta(modifier, separacion = 0.dp) {
        CabeceraSeccion(stringResource(R.string.mercado_titulo), subtitulo = subtituloMercado(nombreVista))
        val abrir = stringResource(R.string.tenencia_abrir_cartera)
        Cifras(
            celdas.map { datos ->
                Cifra(
                    etiqueta = anoPasado(datos, hoy) ?: stringResource(
                        when (datos.periodo) {
                            PeriodoMercado.DIA -> R.string.mercado_inicio_dia
                            PeriodoMercado.MES -> R.string.mercado_inicio_mes
                            else -> R.string.mercado_inicio_ano
                        },
                    ),
                    valor = Panel.porcentaje(datos.rentabilidad),
                    nota = importeEnPantalla(Panel.conSigno(datos.ganancia)),
                    color = colorDeSigno(datos.rentabilidad.signum()),
                    accion = abrir,
                    alTocar = alAbrir,
                )
            },
        )
    }
}

/** De quién son los ETF de los que se habla, lo mismo en Inicio y en Cartera: en el total son los dos. */
@Composable
private fun subtituloMercado(nombreVista: String): String =
    if (nombreVista == stringResource(R.string.diseno_vista_total)) {
        stringResource(R.string.mercado_subtitulo_vuestros)
    } else {
        stringResource(R.string.mercado_subtitulo_de, nombreVista)
    }

/** Lo que Inicio enseña de un vistazo, por su orden. */
private val PERIODOS_DE_INICIO = listOf(PeriodoMercado.DIA, PeriodoMercado.MES, PeriodoMercado.ANO_EN_CURSO)

@Composable
private fun nombrePeriodo(periodo: PeriodoMercado, datos: MercadoDePeriodo, hoy: LocalDate): String = anoPasado(datos, hoy) ?: stringResource(
    when (periodo) {
        PeriodoMercado.DIA -> R.string.mercado_periodo_dia
        PeriodoMercado.SEMANA -> R.string.mercado_periodo_semana
        PeriodoMercado.MES -> R.string.mercado_periodo_mes
        PeriodoMercado.TRES_MESES -> R.string.mercado_periodo_tres_meses
        PeriodoMercado.ANO_EN_CURSO -> R.string.mercado_periodo_ano
        PeriodoMercado.DOCE_MESES -> R.string.mercado_periodo_doce_meses
        PeriodoMercado.TODO -> R.string.mercado_periodo_todo
    },
)

/** «2026» si [datos] es «Este año» y el año ya ha cambiado (ver [TextosMercado.anoPasado]); si no, null. */
private fun anoPasado(datos: MercadoDePeriodo, hoy: LocalDate): String? =
    if (datos.periodo == PeriodoMercado.ANO_EN_CURSO) TextosMercado.anoPasado(datos.hasta, hoy)?.toString() else null

@Composable
private fun Detalle(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** «desde el 25 nov» o, del último día, cuál es: «viernes 25 dic». */
@Composable
private fun desdeCuando(datos: MercadoDePeriodo): String =
    if (datos.periodo == PeriodoMercado.DIA) TextosMercado.diaCorto(datos.hasta) else stringResource(R.string.mercado_inicio_desde, Formato.fecha(datos.desde, datos.hasta))

/** Verde si sube, rojo si baja y, si no se mueve, el color del texto: el cero no es ni lo uno ni lo otro. */
@Composable
private fun colorDeSigno(signo: Int): Color = when {
    signo > 0 -> Conjunta.colores.positivo
    signo < 0 -> Conjunta.colores.negativo
    else -> MaterialTheme.colorScheme.onSurface
}

