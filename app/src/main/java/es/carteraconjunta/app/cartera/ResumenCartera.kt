package es.carteraconjunta.app.cartera

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.app.ui.graficos.SerieEvolucion
import es.carteraconjunta.app.ui.graficos.TarjetaEvolucion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.inversiones.CosteCartera
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate

/*
 * Lo que se ve de un vistazo en la pestaña Cartera: el resumen de la vista, sus ETF como filas que se tocan y lo que
 * cuesta al año. Solo presentación: las cifras llegan calculadas en [CarteraDeVista].
 */

/** Tarjeta verde con el valor de la cartera de la vista, la ganancia, lo invertido y lo que cuesta al año. */
@Composable
internal fun ResumenCartera(cartera: CarteraDeVista, nombreVista: String) {
    val cifras = cartera.cifras
    val suave = Color.White.copy(alpha = 0.85f)
    TarjetaDestacada {
        Text(stringResource(R.string.cartera_resumen_de, nombreVista), style = MaterialTheme.typography.labelLarge, color = suave)
        Text(cifras.valor.formatear(), style = MaterialTheme.typography.displaySmall, color = Color.White)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
            verticalArrangement = Arrangement.spacedBy(Espacio.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            ChipVariacion(cifras.ganancia, cifras.rentabilidad, sobreDestacado = true)
        }
        Row(Modifier.fillMaxWidth().padding(top = Espacio.s), horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
            CifraDestacada(stringResource(R.string.panel_invertido), cifras.invertido.formatear(), Modifier.weight(1f))
            if (cartera.coste.terMedio != null) {
                CifraDestacada(stringResource(R.string.cartera_coste_al_ano), cartera.coste.alAno.formatear(), Modifier.weight(1f))
            }
        }
        cifras.fechaPrecios?.let {
            Text(stringResource(R.string.cartera_resumen_cierres, Fechas.corta(it)), style = MaterialTheme.typography.bodySmall, color = suave)
        }
        if (cifras.preciosAtrasados.isNotEmpty()) {
            Text(stringResource(R.string.cartera_resumen_atrasados), style = MaterialTheme.typography.bodySmall, color = suave)
        }
    }
}

@Composable
private fun CifraDestacada(etiqueta: String, valor: String, modifier: Modifier) {
    Column(modifier) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
        Text(valor, style = MaterialTheme.typography.titleMedium, color = Color.White)
    }
}

/**
 * «Aportado y valor» de la vista con las fotos diarias: lo que valía la cartera cada día y lo aportado hasta entonces.
 * No sale hasta que hay fotos de dos días.
 */
@Composable
internal fun AportadoYValor(puntos: List<PuntoEvolucion>, hoy: LocalDate) {
    if (puntos.size < 2) return
    val valor = MaterialTheme.colorScheme.primary
    val aportado = Conjunta.colores.serie(2)
    val textoValor = stringResource(R.string.diseno_valor)
    val textoAportado = stringResource(R.string.diseno_aportado)
    val series = remember(valor, aportado, textoValor, textoAportado) {
        listOf(SerieEvolucion(textoValor, valor), SerieEvolucion(textoAportado, aportado, conArea = false, discontinua = true))
    }
    TarjetaEvolucion(
        titulo = stringResource(R.string.diseno_aportado_vs_valor),
        subtitulo = stringResource(R.string.diseno_aportado_vs_valor_ayuda),
        series = series,
        puntos = puntos,
        hoy = hoy,
    )
}

/**
 * Los ETF de la vista, cada uno en una fila que abre su pantalla (o, si aún no está dado de alta, su alta): lo que vale
 * la posición, lo que pesa en la cartera y lo que gana o pierde. Debajo, las compras sin ETF (a coste) y los ETF dados de
 * alta que aún no tienen posición.
 */
@Composable
internal fun TusEtf(
    vista: Vista,
    nombreVista: String,
    cartera: CarteraDeVista,
    precios: Map<String, EstadoPrecio>,
    alAbrir: (String) -> Unit,
    alAnadir: () -> Unit,
    /** Tocar un ETF que dicen los conceptos y aún no está en Cartera abre su alta, con su ISIN. */
    alDarDeAlta: (String) -> Unit = {},
) {
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        CabeceraSeccion(
            if (vista == Vista.TOTAL) stringResource(R.string.cartera_etf_vuestros) else stringResource(R.string.cartera_etf_de, nombreVista),
            modifier = Modifier.padding(start = Espacio.l, end = Espacio.s, top = Espacio.s),
            icono = R.drawable.ic_cat_inversion,
            accion = { BotonAnadir(stringResource(R.string.anadir), alAnadir, stringResource(R.string.cartera_etf_anadir)) },
        )
        val separador = Modifier.padding(horizontal = Espacio.l)
        val haySinAsignar = cartera.cifras.sinAsignar != Dinero.CERO
        cartera.filas.forEachIndexed { i, fila ->
            if (i > 0) Separador(separador)
            FilaDeEtf(fila, alAbrir = fila.fondo?.let { { alAbrir(it.isin) } } ?: { alDarDeAlta(fila.etf.isin) })
        }
        if (haySinAsignar) {
            if (cartera.filas.isNotEmpty()) Separador(separador)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Espacio.l, vertical = Espacio.m),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.s),
            ) {
                Punto(Conjunta.colores.estimado)
                Text(stringResource(R.string.panel_sin_asignar), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(cartera.cifras.sinAsignar.formatear(), style = MaterialTheme.typography.titleSmall)
            }
        }
        if (cartera.sinPosicion.isNotEmpty()) {
            if (cartera.filas.isNotEmpty() || haySinAsignar) Separador(separador)
            Text(
                stringResource(R.string.cartera_etf_sin_participaciones),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Espacio.l, end = Espacio.l, top = Espacio.m),
            )
            cartera.sinPosicion.forEach { fondo -> FilaSinPosicion(fondo, precios[fondo.isin]) { alAbrir(fondo.isin) } }
        }
        Spacer(Modifier.height(Espacio.s))
    }
}

/** Una fila de un ETF con posición. Sin [alAbrir] (el ETF ya no está en la lista) no se puede tocar. */
@Composable
private fun FilaDeEtf(fila: FilaCartera, alAbrir: (() -> Unit)?) {
    val colores = Conjunta.colores
    val etf = fila.etf
    val color = colores.serie(fila.color)
    val abrir = stringResource(if (fila.fondo == null) R.string.cartera_etf_dar_de_alta else R.string.cartera_etf_abrir, etf.nombre)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (alAbrir != null) Modifier.clickable(onClickLabel = abrir, role = Role.Button, onClick = alAbrir) else Modifier)
            .padding(start = Espacio.l, end = Espacio.m, top = Espacio.m, bottom = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Punto(color)
                Text(etf.nombre, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(etf.valor.formatear(), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                listOfNotNull(
                    // Uno que dicen los conceptos y aún no está en Cartera: su ISIN, y que falta darlo de alta.
                    fila.fondo?.ticker ?: stringResource(R.string.cartera_etf_sin_alta, etf.isin),
                    stringResource(R.string.cartera_etf_peso, Formato.porcentaje(fila.peso)),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = SANGRIA),
            )
            BarraDePeso(fila.peso.toFloat() / 100f, color, Modifier.padding(start = SANGRIA))
            FlowRow(
                Modifier.padding(start = SANGRIA),
                horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ChipVariacion(etf.ganancia, etf.rentabilidad)
                if (etf.sinPrecio) {
                    Text(stringResource(R.string.panel_a_coste), style = MaterialTheme.typography.labelMedium, color = colores.estimado)
                }
                if (etf.precioAtrasado) {
                    Text(stringResource(R.string.panel_precio_atrasado), style = MaterialTheme.typography.labelMedium, color = colores.estimado)
                }
            }
        }
        if (alAbrir != null) Flecha()
    }
}

/** Un ETF dado de alta sin posición en la vista: su ticker y su último precio, y también abre su pantalla. */
@Composable
private fun FilaSinPosicion(fondo: Fondo, precio: EstadoPrecio?, alAbrir: () -> Unit) {
    val ultimo = precio?.ultimo
    val textoPrecio = if (ultimo == null) {
        stringResource(R.string.cartera_sin_precio)
    } else {
        stringResource(R.string.cartera_ultimo_precio, precioEnEuros(ultimo.precio), Fechas.corta(ultimo.fecha))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.cartera_etf_abrir, fondo.nombre), role = Role.Button, onClick = alAbrir)
            .heightIn(min = 56.dp)
            .padding(start = Espacio.l, end = Espacio.m, top = Espacio.s, bottom = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Punto(MaterialTheme.colorScheme.outlineVariant)
                Text(fondo.nombre, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                "${fondo.ticker} · $textoPrecio",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = SANGRIA),
            )
        }
        Flecha()
    }
}

/** Lo que entra el nombre de un ETF respecto a su punto de color: el texto de debajo se alinea con él. */
private val SANGRIA = 18.dp

@Composable
private fun Punto(color: Color) = Box(Modifier.size(10.dp).clip(CircleShape).background(color))

@Composable
internal fun Flecha(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.ic_chevron_derecha),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(20.dp),
    )
}

/** Barra fina con lo que pesa un ETF en la cartera, de 0 a 1, en su color. El porcentaje va escrito encima. */
@Composable
private fun BarraDePeso(fraccion: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxWidth(fraccion.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(color))
    }
}

/**
 * Botón de añadir: un «+» y el texto. Si el texto no dice qué se añade («Añadir» a secas en una cabecera), lo dice
 * [descripcion] a quien no ve la pantalla.
 */
@Composable
internal fun BotonAnadir(texto: String, alPulsar: () -> Unit, descripcion: String? = null) {
    TextButton(onClick = alPulsar) {
        Icon(painterResource(R.drawable.ic_anadir), contentDescription = descripcion, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.xs))
    }
}

/**
 * Lo que cuesta al año tener la cartera de la vista: el TER de cada ETF por lo que vale su posición, el total y el TER
 * medio. Es una cuenta: el TER ya va descontado del precio, no es un cargo.
 */
@Composable
internal fun CosteDeLaCartera(coste: CosteCartera, nombreFondo: (String) -> String) {
    if (coste.etfs.isEmpty()) return
    Tarjeta {
        CabeceraSeccion(stringResource(R.string.cartera_coste_titulo), icono = R.drawable.ic_etiqueta)
        val terMedio = coste.terMedio
        if (terMedio != null) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    Text(coste.alAno.formatear(), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(R.string.cartera_coste_al_ano_minuscula),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
                Text(
                    stringResource(R.string.cartera_coste_ter_medio, porcentajeCorto(terMedio)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Separador()
            coste.etfs.forEach { etf ->
                val ter = etf.ter
                val alAno = etf.alAno
                if (ter != null && alAno != null) {
                    FilaDato(
                        "${nombreFondo(etf.isin)} · ${porcentajeCorto(ter)}",
                        alAno.formatear(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (coste.sinTer.isNotEmpty()) {
            Text(
                stringResource(R.string.cartera_coste_sin_ter, coste.sinTer.joinToString(", ") { nombreFondo(it) }),
                style = MaterialTheme.typography.bodySmall,
                color = Conjunta.colores.estimado,
            )
        }
        Text(
            stringResource(R.string.cartera_coste_explicacion),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
