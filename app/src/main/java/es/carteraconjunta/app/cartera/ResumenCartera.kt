package es.carteraconjunta.app.cartera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.FilaMenu
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.ParteDeTira
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.Tira
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.componentes.lineaDeLibro
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.app.ui.graficos.SerieEvolucion
import es.carteraconjunta.app.ui.graficos.TarjetaEvolucion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.inversiones.RentabilidadCartera
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Vista
import java.math.BigDecimal
import java.time.LocalDate

/*
 * Lo que se ve de un vistazo en la pestaña Cartera: el resumen de la vista, sus ETF como filas que se tocan y lo que
 * cuesta al año. Solo presentación: las cifras llegan calculadas en [CarteraDeVista].
 */

/**
 * Lo primero de la pestaña: la cartera de la vista en una frase (lo que vale y lo que ha ganado), su dibujo (lo que valía
 * cada día frente a lo aportado) y debajo lo invertido, lo que rinde al año ([rentabilidad]; null mientras se calcula o si no
 * se puede: lo dice [rentabilidadSabida]), lo que cuesta al año y, si se ha vendido algo, lo que se ganó.
 */
@Composable
internal fun ResumenCartera(
    cartera: CarteraDeVista,
    vista: Vista,
    nombreVista: String,
    hoy: LocalDate,
    rentabilidad: RentabilidadCartera? = null,
    /** Ya se ha hecho la cuenta de lo que rinde: si no ha salido, es que aún no se puede saber y no se dice nada. */
    rentabilidadSabida: Boolean = false,
) {
    val cifras = cartera.cifras
    Tarjeta(separacion = Espacio.l) {
        val sujeto = if (vista == Vista.TOTAL) stringResource(R.string.cartera_frase_sujeto) else stringResource(R.string.cartera_frase_sujeto_de, nombreVista)
        // Con qué precios se cuenta va con el gráfico; si algo hace dudar de la cifra, en su color y pegado a la frase.
        val precios = cifras.fechaPrecios?.let { Fechas.corta(it, hoy) }
        val conPrecios = precios?.let { stringResource(R.string.cartera_resumen_cierres, it) }
        val duda = when {
            cartera.porSplit -> stringResource(R.string.cartera_resumen_split)
            cifras.preciosAtrasados.isNotEmpty() && precios != null -> stringResource(R.string.cartera_resumen_atrasados_desde, precios)
            else -> null
        }
        val conGrafico = cartera.evolucion.size >= 2
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Frase(fraseDeGanancia(sujeto, cifras.valor, cifras.ganancia, cifras.rentabilidad, vendida = cifras.invertido == Dinero.CERO && cifras.valor == Dinero.CERO))
            if (duda != null) {
                Text(duda, style = MaterialTheme.typography.bodyMedium, color = Conjunta.colores.atencion)
            } else if (!conGrafico && conPrecios != null) {
                Text(conPrecios, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AportadoYValor(cartera.evolucion, hoy, pie = conPrecios.takeIf { duda == null })
        val ter = cartera.coste.terMedio
        Cifras(
            listOfNotNull(
                Cifra(stringResource(R.string.panel_invertido), cifras.invertido.formatear()),
                if (rentabilidad != null || !rentabilidadSabida) rindeAlAno(rentabilidad) else null,
                Cifra(stringResource(R.string.cartera_coste_al_ano), cartera.coste.alAno.formatear(), nota = ter?.let { stringResource(R.string.cartera_coste_nota, porcentajeCorto(it)) })
                    .takeIf { ter != null },
            ),
        )
        // Con algún ETF sin su comisión puesta, lo que cuesta al año es solo lo de los demás: se dice cuál falta.
        val sinComision = cartera.coste.sinTer.map { isin -> cartera.filas.firstOrNull { it.etf.isin == isin }?.etf?.nombre ?: isin }
        if (ter != null && sinComision.isNotEmpty()) {
            Text(
                stringResource(R.string.cartera_coste_sin_ter, sinComision.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        GanadoAlVender(cifras.realizada)
        if (rentabilidad != null) AyudaPlegada(stringResource(R.string.cartera_rinde_explicacion), etiqueta = stringResource(R.string.cartera_rinde_ayuda))
    }
}

/**
 * Lo que rinde la cartera al año contando cuándo entró cada euro (TIR). Con menos de un año de datos no se anualiza, que da
 * cifras disparatadas: es lo que lleva en total. Mientras se calcula, una raya: así no se mueve lo de al lado al llegar.
 */
@Composable
private fun rindeAlAno(rentabilidad: RentabilidadCartera?): Cifra {
    val anual = rentabilidad?.anual
    val cuanto = anual ?: rentabilidad?.periodo
    return Cifra(
        stringResource(if (rentabilidad == null || anual != null) R.string.cartera_rinde_al_ano else R.string.cartera_rinde_en_total),
        cuanto?.let(FormatoAnalisis::porcentajeConSigno) ?: stringResource(R.string.cartera_rinde_sin_saber),
        nota = if (rentabilidad != null && anual == null) stringResource(R.string.cartera_rinde_menos_de_un_ano) else null,
        color = when (cuanto?.signum()) {
            1 -> Conjunta.colores.positivo
            -1 -> Conjunta.colores.negativo
            else -> Color.Unspecified
        },
    )
}

/**
 * «Vuestros ETF valen **28.659 €** y han ganado **5.045 €**, un **21,4 %**.». En euros redondos: al céntimo están en la
 * lista de debajo. [vendida]: ya no queda nada.
 */
@Composable
internal fun fraseDeGanancia(sujeto: String, valor: Dinero, ganancia: Dinero, rentabilidad: BigDecimal?, vendida: Boolean = false): String {
    val vale = importeEnPantalla(FormatoAnalisis.eurosRedondos(valor))
    val cuanto = importeEnPantalla(FormatoAnalisis.eurosRedondos(Dinero(Math.abs(ganancia.centimos))))
    val porCiento = rentabilidad?.let { FormatoAnalisis.porcentaje(it.abs()) }
    return when {
        vendida -> stringResource(R.string.cartera_frase_vendida, sujeto)
        ganancia.centimos == 0L -> stringResource(R.string.cartera_frase_igual, sujeto, vale)
        porCiento == null -> stringResource(if (ganancia.centimos > 0) R.string.cartera_frase_gana_sin else R.string.cartera_frase_pierde_sin, sujeto, vale, cuanto)
        else -> stringResource(if (ganancia.centimos > 0) R.string.cartera_frase_gana else R.string.cartera_frase_pierde, sujeto, vale, cuanto, porCiento)
    }
}

/**
 * «Aportado y valor» de la vista con las fotos diarias: lo que valía la cartera cada día y, en discontinua, lo que valía
 * el primer día del periodo más lo aportado después ([es.carteraconjunta.core.inversiones.EvolucionCartera]). Es la misma
 * base que «Cómo va la bolsa»: la frase y la línea dicen lo aportado en el periodo, y la distancia entre las líneas es lo
 * que ha hecho la bolsa. Si los datos empiezan dentro del periodo, la frase dice desde cuándo cuenta. [pie] es con qué
 * precios se cuenta. No sale hasta que hay fotos de dos días.
 */
@Composable
internal fun AportadoYValor(puntos: List<PuntoEvolucion>, hoy: LocalDate, pie: String? = null) {
    if (puntos.size < 2) return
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
        series = series,
        puntos = puntos,
        hoy = hoy,
        clavePeriodo = Graficas.CARTERA,
        pie = pie,
        diceDesdeCuando = true,
    )
}

/**
 * Los ETF de la vista como un libro de cuentas: encima, de qué está hecha la cartera en una tira; después, cada ETF en su
 * fila (lo que pesa, lo que vale y lo que ha ganado), que abre su pantalla o, si aún no está dado de alta, su alta; y al
 * final la suma. Debajo, los que están dados de alta y no tienen posición.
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
    val cifras = cartera.cifras
    Column {
        Seccion(
            if (vista == Vista.TOTAL) stringResource(R.string.cartera_etf_vuestros) else stringResource(R.string.cartera_etf_de, nombreVista),
            accion = { BotonAnadir(stringResource(R.string.anadir), alAnadir, stringResource(R.string.cartera_etf_anadir), Modifier.offset(x = 8.dp)) },
        ) {
            // Lo que pesa cada uno lo dice la tira; con muchos no caben los nombres debajo de cada trozo y lo dicen las filas.
            if (cartera.filas.size in 2..ETF_EN_LA_TIRA) {
                Box(Modifier.lineaDeLibro(columna = false).padding(horizontal = Espacio.margen)) {
                    Tira(cartera.filas.map { ParteDeTira(it.fondo?.ticker ?: it.etf.nombre, Formato.porcentaje(it.peso), it.peso.toFloat() / 100f) })
                }
            }
            val haySinAsignar = cifras.sinAsignar != Dinero.CERO
            cartera.filas.forEach { fila -> FilaDeEtf(fila, conPeso = cartera.filas.size > ETF_EN_LA_TIRA, alAbrir = fila.fondo?.let { { alAbrir(it.isin) } } ?: { alDarDeAlta(fila.etf.isin) }) }
            if (haySinAsignar) {
                FilaLibro(stringResource(R.string.panel_sin_asignar), cifras.sinAsignar.formatear(), detalle = stringResource(R.string.panel_a_coste), colorDetalle = Conjunta.colores.atencion)
            }
            if (cartera.filas.size + (if (haySinAsignar) 1 else 0) > 1) {
                FilaLibro(
                    stringResource(R.string.cartera_total),
                    cifras.valor.formatear(),
                    nota = notaDeGanancia(cifras.ganancia, cifras.rentabilidad),
                    colorNota = colorDeGanancia(cifras.ganancia),
                    total = true,
                )
            }
        }
        if (cartera.sinPosicion.isNotEmpty()) {
            Seccion(stringResource(R.string.cartera_etf_sin_participaciones), Modifier.padding(top = Espacio.xl)) {
                cartera.sinPosicion.forEach { fondo -> FilaSinPosicion(fondo, precios[fondo.isin]) { alAbrir(fondo.isin) } }
            }
        }
    }
}

/** Los ETF que caben con su nombre en la tira. */
private const val ETF_EN_LA_TIRA = 4

/** «+3.446,16 €» y, debajo, «+26,3 %»: lo que ha ganado una posición, en la columna de los importes. */
internal fun notaDeGanancia(ganancia: Dinero, rentabilidad: BigDecimal?): String =
    listOfNotNull(Panel.conSigno(ganancia), rentabilidad?.let { FormatoAnalisis.porcentajeConSigno(it) }).joinToString("\n")

/** Verde si gana, rojo si pierde: los únicos dos colores que dicen eso en la app. */
@Composable
internal fun colorDeGanancia(ganancia: Dinero): Color = when {
    ganancia.centimos > 0 -> Conjunta.colores.positivo
    ganancia.centimos < 0 -> Conjunta.colores.negativo
    else -> Color.Unspecified
}

/**
 * Un ETF con posición: su nombre, su ticker y, con [conPeso], lo que pesa; y en la columna lo que vale con lo que gana o
 * pierde debajo. Sin [alAbrir] (el ETF ya no está en la lista) no se puede tocar.
 */
@Composable
private fun FilaDeEtf(fila: FilaCartera, conPeso: Boolean, alAbrir: (() -> Unit)?) {
    val etf = fila.etf
    val falta = etf.sinPrecio || etf.precioAtrasado
    FilaLibro(
        titulo = nombreCorto(etf.nombre),
        importe = etf.valor.formatear(),
        // Uno que dicen los conceptos y aún no está en Cartera: su ISIN, y que falta darlo de alta.
        detalle = listOfNotNull(
            fila.fondo?.ticker ?: stringResource(R.string.cartera_etf_sin_alta, etf.isin),
            stringResource(R.string.cartera_etf_peso, Formato.porcentaje(fila.peso)).takeIf { conPeso },
        ).joinToString(" · "),
        // Sin precio no se sabe lo que gana: un «0,00 €» diría que nada.
        nota = if (etf.sinPrecio) null else notaDeGanancia(etf.ganancia, etf.rentabilidad),
        colorNota = colorDeGanancia(etf.ganancia),
        debajo = if (falta) {
            {
                Text(
                    listOfNotNull(
                        stringResource(R.string.panel_a_coste).takeIf { etf.sinPrecio },
                        stringResource(R.string.panel_precio_atrasado).takeIf { etf.precioAtrasado },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Conjunta.colores.atencion,
                )
            }
        } else {
            null
        },
        accion = stringResource(if (fila.fondo == null) R.string.cartera_etf_dar_de_alta else R.string.cartera_etf_abrir, nombreCorto(etf.nombre)),
        alTocar = alAbrir,
    )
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
    FilaMenu(EntradaMenu(nombreCorto(fondo.nombre), "${fondo.ticker} · $textoPrecio", R.drawable.ic_cartera, alAbrir = alAbrir))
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

