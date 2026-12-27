package es.carteraconjunta.app.patrimonio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BarraComposicion
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Portada
import es.carteraconjunta.app.ui.graficos.textoCambio
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.app.ui.graficos.SerieEvolucion
import es.carteraconjunta.app.ui.graficos.TarjetaEvolucion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.patrimonio.Parte
import es.carteraconjunta.core.patrimonio.PatrimonioDeVista
import es.carteraconjunta.core.patrimonio.PuntoPatrimonio
import es.carteraconjunta.core.patrimonio.TipoParte
import java.math.BigDecimal
import java.math.RoundingMode

/** Cómo se mira el patrimonio: por tipo (efectivo y cartera) o por cuenta. */
private enum class Modo { POR_TIPO, POR_CUENTA }

/**
 * Una serie del desglose: lo que se pinta en el gráfico y en la lista. [valor] da lo de un día; [sinSaldo], si la cuenta
 * aún no tiene saldo leído y cuenta como cero.
 */
private class Serie(
    val nombre: String,
    val detalle: String?,
    val color: Color,
    val sinSaldo: Boolean,
    val valor: (PuntoPatrimonio) -> Dinero,
)

/**
 * La pantalla de vuestro patrimonio, dentro de Inicio: el selector de vista; lo de hoy, con lo que ha cambiado desde el
 * primer día del año del que se sabe todo; el modo (por tipo o por cuenta); la evolución semana a semana con una línea
 * por parte; y en qué está hoy, parte a parte.
 */
@Composable
internal fun ContenidoPatrimonio(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = alVolver)
    val estado by app.patrimonio.estado.collectAsStateWithLifecycle()
    val vista = vistaElegida(app)
    val nombre = { persona: Persona -> app.preferencias.nombre(persona) }
    val nombres = nombresVista(nombre)
    var modo by rememberSaveable { mutableStateOf(Modo.POR_TIPO) }

    Column(modifier.fillMaxSize()) {
        BotonVolver(stringResource(R.string.inicio), alVolver, Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.s))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacio.margen)
                .padding(top = Espacio.xs, bottom = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            TituloPantalla(stringResource(R.string.patrimonio_titulo), descripcion = stringResource(R.string.patrimonio_subtitulo))
            SelectorVista(vista, nombres, app.preferencias::elegirVista)
            val deVista = estado?.get(vista)
            when {
                // Mientras llega el primer cálculo no se pintan ceros: el esqueleto de lo que va a salir.
                deVista == null -> EsqueletoPatrimonio()
                deVista.partes.isEmpty() -> Tarjeta {
                    EstadoVacio(
                        stringResource(R.string.patrimonio_vacio_titulo),
                        stringResource(R.string.patrimonio_vacio_texto),
                    )
                }
                else -> {
                    Hoy(deVista, nombres.getValue(vista))
                    // Sin cartera (la vista conjunta) por tipo solo habría efectivo: se mira por cuenta.
                    val conCartera = deVista.partes.any { it.tipo == TipoParte.CARTERA }
                    if (conCartera) {
                        Segmentado(
                            opciones = listOf(stringResource(R.string.patrimonio_por_tipo), stringResource(R.string.patrimonio_por_cuenta)),
                            elegida = modo.ordinal,
                            alElegir = { modo = Modo.entries[it] },
                        )
                    }
                    val real = if (conCartera) modo else Modo.POR_CUENTA
                    val series = series(deVista, real, nombre)
                    Evolucion(deVista, series, nombres.getValue(vista))
                    EnQueEsta(deVista, series, real)
                    Text(
                        stringResource(R.string.patrimonio_como),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** El esqueleto de la pantalla mientras se calcula: la portada, el selector y la tarjeta del gráfico. */
@Composable
private fun EsqueletoPatrimonio() {
    Esqueleto {
        // La portada: la etiqueta, la cifra y la frase de debajo, al aire.
        Hueso(Modifier.fillMaxWidth(0.32f).height(14.dp))
        Hueso(Modifier.fillMaxWidth(0.62f).height(40.dp), MaterialTheme.shapes.medium)
        Hueso(Modifier.fillMaxWidth(0.8f).height(14.dp))
        Hueso(Modifier.fillMaxWidth().height(48.dp), CircleShape)
        Hueso(Modifier.fillMaxWidth().height(320.dp), MaterialTheme.shapes.large)
    }
}

/** Las series del desglose en [modo], cada una con su color de la paleta de gráficos. */
@Composable
private fun series(patrimonio: PatrimonioDeVista, modo: Modo, nombre: (Persona) -> String): List<Serie> {
    val c = Conjunta.colores
    return when (modo) {
        // Las mismas que en Inicio: «Cuentas» en salvia y «Cartera» en pino.
        Modo.POR_TIPO -> listOf(
            Serie(stringResource(R.string.diseno_parte_cuentas), stringResource(R.string.patrimonio_efectivo_ayuda), c.cuentas, false) { it.efectivo },
            Serie(stringResource(R.string.diseno_parte_cartera), stringResource(R.string.patrimonio_cartera_ayuda), c.cartera, false) { it.cartera },
        )
        Modo.POR_CUENTA -> patrimonio.partes.mapIndexed { i, parte ->
            // Colores de reparto, sin el pino (la cartera entera) ni el ámbar (lo aportado), que ya dicen otra cosa.
            val color = c.serie(COLORES_DE_PARTES[i % COLORES_DE_PARTES.size])
            when (parte.tipo) {
                TipoParte.EFECTIVO -> {
                    val cuenta = parte.cuenta!!
                    val titular = when (cuenta.titular) {
                        Titular.P1 -> nombre(Persona.P1)
                        Titular.P2 -> nombre(Persona.P2)
                        Titular.CONJUNTA -> stringResource(R.string.diseno_vista_conjunta)
                    }
                    Serie(
                        cuenta.alias?.takeIf { it.isNotBlank() } ?: cuenta.nombre,
                        stringResource(R.string.patrimonio_cuenta_detalle, cuenta.banco, titular),
                        color,
                        sinSaldo = cuenta.saldo == null,
                    ) { it.de(parte) }
                }
                TipoParte.CARTERA -> Serie(
                    stringResource(R.string.patrimonio_cartera_de, nombre(parte.persona!!)),
                    stringResource(R.string.patrimonio_cartera_detalle),
                    color,
                    false,
                ) { it.de(parte) }
            }
        }
    }
}

/**
 * Lo de hoy, como la portada de Inicio pero en el tamaño de una pantalla interior: el patrimonio, grande y al aire; lo
 * que ha cambiado desde el primer día que se sabe, en una frase en tinta (lleva dentro las nóminas y los gastos: no es
 * una ganancia). De qué está hecho lo dice la tarjeta «Hoy» de debajo, con los mismos nombres y colores que Inicio.
 */
@Composable
private fun Hoy(patrimonio: PatrimonioDeVista, nombreVista: String) {
    val hoy = patrimonio.hoy
    Portada(
        etiqueta = stringResource(R.string.patrimonio_de, nombreVista),
        cifra = hoy.total.enPantalla(),
        estilo = MaterialTheme.typography.displaySmall,
    ) {
        Text(
            if (patrimonio.conHistoria) {
                textoCambio(patrimonio.desde.total, hoy.total, patrimonio.desde.fecha, stringResource(R.string.diseno_cambio_cuentas))
            } else {
                stringResource(R.string.patrimonio_sin_historia)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** El gráfico de la evolución: el patrimonio entero, con área, y una línea por cada parte del desglose. */
@Composable
private fun Evolucion(patrimonio: PatrimonioDeVista, series: List<Serie>, nombreVista: String) {
    if (!patrimonio.conHistoria) return
    // El patrimonio entero en tinta, como en Inicio: no es ni las cuentas ni la cartera.
    val principal = Conjunta.colores.patrimonio
    val total = stringResource(R.string.patrimonio_total)
    // Con una sola parte (una vista con una sola cuenta) su línea sería la del patrimonio, pintada encima: no se repite.
    val partes = if (series.size > 1) series else emptyList()
    val deGrafico = remember(partes, principal, total) {
        listOf(SerieEvolucion(total, principal)) + partes.map { SerieEvolucion(it.nombre, it.color, conArea = false) }
    }
    val puntos = remember(patrimonio, partes) {
        patrimonio.evolucion.map { p -> PuntoEvolucion(p.fecha, listOf(p.total) + partes.map { it.valor(p) }) }
    }
    TarjetaEvolucion(
        titulo = stringResource(R.string.patrimonio_evolucion),
        subtitulo = stringResource(R.string.patrimonio_evolucion_ayuda) + " · " + nombreVista,
        series = deGrafico,
        puntos = puntos,
        hoy = patrimonio.hoy.fecha,
        clavePeriodo = Graficas.PATRIMONIO,
        // La de hoy ya está grande arriba; la leyenda dice la del día elegido.
        cifraGrande = false,
        detalleCambio = stringResource(R.string.diseno_cambio_cuentas),
    )
}

/**
 * En qué está hoy el patrimonio, parte a parte: una barra con todas las partes, del color de su línea en el gráfico, y
 * debajo cada una con su importe, lo que es del total y lo que ha cambiado.
 */
@Composable
private fun EnQueEsta(patrimonio: PatrimonioDeVista, series: List<Serie>, modo: Modo) {
    val total = patrimonio.hoy.total
    Tarjeta(separacion = Espacio.l) {
        CabeceraSeccion(
            stringResource(if (modo == Modo.POR_TIPO) R.string.patrimonio_hoy_por_tipo else R.string.patrimonio_hoy_por_cuenta),
            icono = if (modo == Modo.POR_TIPO) R.drawable.ic_cartera else R.drawable.ic_cuentas,
        )
        if (series.size > 1 && total.centimos > 0) {
            BarraComposicion(
                series.map { it.valor(patrimonio.hoy).centimos.coerceAtLeast(0).toFloat() / total.centimos to it.color },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            series.forEachIndexed { i, serie ->
                if (i > 0) Separador()
                FilaParte(serie, patrimonio, total)
            }
        }
    }
}

@Composable
private fun FilaParte(serie: Serie, patrimonio: PatrimonioDeVista, total: Dinero) {
    val hoy = serie.valor(patrimonio.hoy)
    val parte = Formato.porcentaje(parteDe(hoy, total))
    val descripcion = stringResource(R.string.patrimonio_fila, serie.nombre, hoy.enPantalla(), parte)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(serie.color).clearAndSetSemantics {})
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(serie.nombre, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detalle = if (serie.sinSaldo) stringResource(R.string.patrimonio_sin_saldo) else serie.detalle
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            if (patrimonio.conHistoria) {
                // En tinta: el saldo de una cuenta o el valor de la cartera cambian con lo que entra, sale o se aporta;
                // no es ganar ni perder.
                Text(
                    textoCambio(serie.valor(patrimonio.desde), hoy, patrimonio.desde.fecha),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.clearAndSetSemantics { contentDescription = descripcion }) {
            Text(hoy.enPantalla(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(parte, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Los colores de reparto de las partes «por cuenta»: los de la serie menos el pino (0) y el ámbar de lo aportado (2). */
private val COLORES_DE_PARTES = listOf(1, 3, 4, 5, 6, 7)

/** El tanto por ciento que es [parte] de [total], con un decimal; cero si no hay total. No es dinero: es una proporción. */
private fun parteDe(parte: Dinero, total: Dinero): BigDecimal =
    if (total.centimos <= 0) {
        BigDecimal.ZERO
    } else {
        BigDecimal(parte.centimos).multiply(BigDecimal(100)).divide(BigDecimal(total.centimos), 1, RoundingMode.HALF_UP)
    }
