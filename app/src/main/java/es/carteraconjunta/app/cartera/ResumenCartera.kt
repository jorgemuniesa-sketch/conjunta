package es.carteraconjunta.app.cartera

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BarraComposicion
import es.carteraconjunta.app.ui.componentes.BarraProgreso
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Portada
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Graficas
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

/**
 * La cifra protagonista de la pestaña, al aire como el patrimonio de Inicio ([Portada]): lo que vale la cartera de la
 * vista con su variación, y debajo lo invertido, lo que cuesta al año y de qué día son los cierres.
 */
@Composable
internal fun ResumenCartera(cartera: CarteraDeVista, nombreVista: String) {
    val cifras = cartera.cifras
    Portada(
        etiqueta = stringResource(R.string.cartera_resumen_de, nombreVista),
        cifra = cifras.valor.formatear(),
        modifier = Modifier.padding(top = Espacio.xs),
    ) {
        // Con todo vendido no queda ganancia de la que hablar, solo la de las ventas.
        if (cifras.invertido != Dinero.CERO || cifras.valor != Dinero.CERO || cifras.realizada == Dinero.CERO) {
            ChipVariacion(cifras.ganancia, cifras.rentabilidad)
        }
        // La ganancia del chip es la de lo que queda; lo ganado al vender, aparte y solo si se ha vendido.
        GanadoAlVender(cifras.realizada, Modifier.padding(top = Espacio.xs))
        FlowRow(
            Modifier.padding(top = Espacio.s),
            horizontalArrangement = Arrangement.spacedBy(Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.s),
        ) {
            DatoDePortada(stringResource(R.string.panel_invertido), cifras.invertido.formatear())
            if (cartera.coste.terMedio != null) {
                DatoDePortada(stringResource(R.string.cartera_coste_al_ano), cartera.coste.alAno.formatear())
            }
        }
        cifras.fechaPrecios?.let {
            Text(
                stringResource(R.string.cartera_resumen_cierres, Fechas.corta(it)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (cifras.preciosAtrasados.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Icon(
                    painterResource(R.drawable.ic_info),
                    contentDescription = null,
                    tint = Conjunta.colores.atencion,
                    modifier = Modifier.padding(top = 1.dp).size(16.dp),
                )
                Text(stringResource(R.string.cartera_resumen_atrasados), style = MaterialTheme.typography.bodySmall, color = Conjunta.colores.atencion)
            }
        }
    }
}

/**
 * «Aportado y valor» de la vista con las fotos diarias: lo que valía la cartera cada día y, en discontinua, lo que valía
 * el primer día del periodo más lo aportado después ([es.carteraconjunta.core.inversiones.EvolucionCartera]). Es la misma
 * base que «Cómo va la bolsa»: la frase, la leyenda y la línea dicen lo aportado en el periodo, y la distancia entre las
 * líneas es lo que ha hecho la bolsa. Si los datos empiezan dentro del periodo, la frase dice desde cuándo cuenta. No sale
 * hasta que hay fotos de dos días.
 */
@Composable
internal fun AportadoYValor(puntos: List<PuntoEvolucion>, hoy: LocalDate) {
    if (puntos.size < 2) return
    // Los colores de cada cosa (DISENO.md, «Un nombre y un color por cosa»): la cartera en pino, lo aportado en ámbar.
    val valor = Conjunta.colores.cartera
    val aportado = Conjunta.colores.aportado
    val textoValor = stringResource(R.string.diseno_valor)
    val textoAportado = stringResource(R.string.diseno_aportado)
    val series = remember(valor, aportado, textoValor, textoAportado) {
        listOf(
            SerieEvolucion(textoValor, valor),
            SerieEvolucion(textoAportado, aportado, conArea = false, discontinua = true, deLoAportado = true),
        )
    }
    TarjetaEvolucion(
        titulo = stringResource(R.string.diseno_aportado_vs_valor),
        subtitulo = stringResource(R.string.diseno_aportado_vs_valor_ayuda),
        series = series,
        puntos = puntos,
        hoy = hoy,
        clavePeriodo = Graficas.CARTERA,
        // El valor de hoy ya es la cifra grande de la pestaña (el resumen) y lo dice la leyenda: no se repite en grande.
        cifraGrande = false,
        diceDesdeCuando = true,
    )
}

/**
 * Los ETF de la vista, cada uno en una fila que abre su pantalla (o, si aún no está dado de alta, su alta): su marca, lo
 * que vale la posición, lo que pesa en la cartera y lo que gana o pierde. Arriba, de un vistazo, de qué está hecha la
 * cartera en una barra con el color de cada ETF. Debajo, las compras sin ETF (a coste) y los ETF dados de alta que aún
 * no tienen posición.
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
    val colores = Conjunta.colores
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        CabeceraSeccion(
            if (vista == Vista.TOTAL) stringResource(R.string.cartera_etf_vuestros) else stringResource(R.string.cartera_etf_de, nombreVista),
            modifier = Modifier.padding(start = Espacio.relleno, end = Espacio.s, top = Espacio.m),
            icono = R.drawable.ic_cat_inversion,
            accion = { BotonAnadir(stringResource(R.string.anadir), alAnadir, stringResource(R.string.cartera_etf_anadir)) },
        )
        // De qué está hecha: la barra no lleva cifras, las dicen las filas de debajo con su mismo color.
        if (cartera.filas.size > 1) {
            BarraComposicion(
                cartera.filas.map { it.peso.toFloat() / 100f to colores.serie(it.color) },
                Modifier.padding(start = Espacio.relleno, end = Espacio.relleno, top = Espacio.xs, bottom = Espacio.xs),
            )
        }
        val haySinAsignar = cartera.cifras.sinAsignar != Dinero.CERO
        cartera.filas.forEachIndexed { i, fila ->
            if (i > 0) SeparadorDeFila()
            FilaDeEtf(fila, alAbrir = fila.fondo?.let { { alAbrir(it.isin) } } ?: { alDarDeAlta(fila.etf.isin) })
        }
        if (haySinAsignar) {
            if (cartera.filas.isNotEmpty()) SeparadorDeFila()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Espacio.relleno, vertical = Espacio.m),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                IconoCirculo(R.drawable.ic_cat_inversion, colores.atencion)
                Text(stringResource(R.string.panel_sin_asignar), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(cartera.cifras.sinAsignar.formatear(), style = MaterialTheme.typography.titleSmall)
            }
        }
        if (cartera.sinPosicion.isNotEmpty()) {
            if (cartera.filas.isNotEmpty() || haySinAsignar) Separador(Modifier.padding(horizontal = Espacio.relleno))
            Text(
                stringResource(R.string.cartera_etf_sin_participaciones),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Espacio.relleno, end = Espacio.relleno, top = Espacio.m).semantics { heading() },
            )
            cartera.sinPosicion.forEach { fondo -> FilaSinPosicion(fondo, precios[fondo.isin]) { alAbrir(fondo.isin) } }
        }
        Spacer(Modifier.height(Espacio.s))
    }
}

/**
 * Una fila de un ETF con posición: su marca, el nombre y lo que vale; debajo, lo que pesa en la cartera y lo que gana o
 * pierde. Sin [alAbrir] (el ETF ya no está en la lista) no se puede tocar.
 */
@Composable
private fun FilaDeEtf(fila: FilaCartera, alAbrir: (() -> Unit)?) {
    val colores = Conjunta.colores
    val etf = fila.etf
    val abrir = stringResource(if (fila.fondo == null) R.string.cartera_etf_dar_de_alta else R.string.cartera_etf_abrir, etf.nombre)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (alAbrir != null) Modifier.clickable(onClickLabel = abrir, role = Role.Button, onClick = alAbrir) else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.relleno, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        MarcaEtf(fila.fondo?.ticker, colores.serie(fila.color))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    etf.nombre,
                    Modifier.weight(1f).padding(end = Espacio.s),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(etf.valor.formatear(), style = MaterialTheme.typography.titleSmall)
            }
            // Lo que pesa a la izquierda y lo que gana a la derecha, bajo su valor; si no caben juntos (letra grande), la
            // ganancia baja a su propia línea en vez de partir el texto de al lado.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    // Uno que dicen los conceptos y aún no está en Cartera: su ISIN, y que falta darlo de alta. El ticker
                    // de los demás ya lo lleva su marca.
                    listOfNotNull(
                        if (fila.fondo == null) stringResource(R.string.cartera_etf_sin_alta, etf.isin) else null,
                        stringResource(R.string.cartera_etf_peso, Formato.porcentaje(fila.peso)),
                    ).joinToString(" · "),
                    Modifier.padding(end = Espacio.s),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GananciaDeFila(etf.ganancia, etf.rentabilidad)
            }
            if (etf.sinPrecio || etf.precioAtrasado) {
                Text(
                    listOfNotNull(
                        stringResource(R.string.panel_a_coste).takeIf { etf.sinPrecio },
                        stringResource(R.string.panel_precio_atrasado).takeIf { etf.precioAtrasado },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = colores.atencion,
                )
            }
        }
    }
}

/** Un ETF dado de alta sin posición en la vista: su marca, su ticker y su último precio, y también abre su pantalla. */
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
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        MarcaEtf(fondo.ticker, MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(fondo.nombre, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${fondo.ticker} · $textoPrecio",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Flecha()
    }
}

@Composable
internal fun Flecha(modifier: Modifier = Modifier, tinta: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Icon(
        painterResource(R.drawable.ic_chevron_derecha),
        contentDescription = null,
        tint = tinta,
        modifier = modifier.size(16.dp),
    )
}

/**
 * Botón de añadir: un «+» y el texto. Si el texto no dice qué se añade («Añadir» a secas en una cabecera), lo dice
 * [descripcion] a quien no ve la pantalla.
 */
@Composable
internal fun BotonAnadir(texto: String, alPulsar: () -> Unit, descripcion: String? = null, modifier: Modifier = Modifier) {
    BotonTexto(onClick = alPulsar, modifier = modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(R.drawable.ic_anadir), contentDescription = descripcion, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.xs))
    }
}

/**
 * Lo que cuesta al año tener la cartera de la vista: el TER de cada ETF por lo que vale su posición, el total y el TER
 * medio. Es una cuenta: el TER ya va descontado del precio, no es un cargo. Cada ETF lleva su marca ([marcas]: ticker y
 * color por ISIN) y una barra con lo que pone de ese total.
 */
@Composable
internal fun CosteDeLaCartera(coste: CosteCartera, nombreFondo: (String) -> String, marcas: Map<String, Pair<String?, Color>> = emptyMap()) {
    if (coste.etfs.isEmpty()) return
    Tarjeta {
        CabeceraSeccion(stringResource(R.string.cartera_coste_titulo), icono = R.drawable.ic_etiqueta)
        val terMedio = coste.terMedio
        if (terMedio != null) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                // Sin «al año» al lado: ya lo dice el título de la tarjeta, «Lo que cuesta al año».
                TextoImporte(coste.alAno.formatear(), estilo = MaterialTheme.typography.headlineMedium)
                Text(
                    stringResource(R.string.cartera_coste_ter_medio, porcentajeCorto(terMedio)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val total = coste.alAno.centimos.coerceAtLeast(1)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(colorBaldosa())
                    .padding(Espacio.m),
                verticalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                coste.etfs.forEach { etf ->
                    val ter = etf.ter
                    val alAno = etf.alAno
                    if (ter != null && alAno != null) {
                        val (ticker, color) = marcas[etf.isin] ?: (null to MaterialTheme.colorScheme.primary)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                                if (ticker != null) MarcaEtf(ticker, color, tamano = 28.dp)
                                // El nombre en tinta y su TER en la secundaria: se lee primero de qué ETF es.
                                val gris = MaterialTheme.colorScheme.onSurfaceVariant
                                Text(
                                    buildAnnotatedString {
                                        append(nombreFondo(etf.isin))
                                        withStyle(SpanStyle(color = gris)) { append(" · " + porcentajeCorto(ter).replace(' ', '\u00A0')) }
                                    },
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(alAno.formatear(), style = MaterialTheme.typography.titleSmall)
                            }
                            // Lo que pone este ETF del total al año: la barra es decorativa, la cifra va escrita encima.
                            BarraProgreso(alAno.centimos.toFloat() / total, color, Modifier.clearAndSetSemantics {}, alto = 4.dp)
                        }
                    }
                }
            }
        }
        if (coste.sinTer.isNotEmpty()) {
            Text(
                stringResource(R.string.cartera_coste_sin_ter, coste.sinTer.joinToString(", ") { nombreFondo(it) }),
                style = MaterialTheme.typography.bodySmall,
                color = Conjunta.colores.atencion,
            )
        }
        // La misma explicación siempre: plegada detrás de su (i).
        AyudaPlegada(stringResource(R.string.cartera_coste_explicacion), etiqueta = stringResource(R.string.cartera_coste_ayuda))
    }
}
