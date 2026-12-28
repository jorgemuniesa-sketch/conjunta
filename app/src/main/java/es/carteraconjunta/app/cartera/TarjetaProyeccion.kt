package es.carteraconjunta.app.cartera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BotonPequeno
import es.carteraconjunta.app.ui.componentes.BotonRedondo
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.graficos.FilaDeLeyenda
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.GraficoLineas
import es.carteraconjunta.app.ui.graficos.LeyendaDeLinea
import es.carteraconjunta.app.ui.graficos.Linea
import es.carteraconjunta.app.ui.graficos.SinEncoger
import es.carteraconjunta.app.ui.graficos.recordarPeriodo
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.AportacionSemanal
import es.carteraconjunta.core.inversiones.Proyeccion
import es.carteraconjunta.core.suma
import java.time.LocalDate

/** El plazo y la rentabilidad con los que se abre la tarjeta: 10 años y, de las que se ofrecen, la del 5 %. */
private const val PLAZO_INICIAL = 10
private const val RENTABILIDAD_INICIAL = 2

/** Lo que sube o baja lo de cada semana con cada toque, y hasta dónde llega. */
private const val PASO_SEMANAL = 1_000L
private const val MAXIMO_SEMANAL = 500_000L

/**
 * «¿Y si seguimos así?»: la calculadora de interés compuesto. Con lo que vale hoy la cartera de la vista y lo que se pone
 * cada semana, cuánto habría dentro de unos años con una rentabilidad anual supuesta. Lo de cada semana sale de los datos
 * ([AportacionSemanal]: los planes o, sin ellos, lo que se viene invirtiendo) y cambia cuando cambian; con los botones se
 * prueban otras cantidades, que no se guardan. Es una cuenta ([Proyeccion]), no una previsión ni
 * una recomendación, y la tarjeta lo dice con todas las letras. No sale si no hay nada con lo que hacer la cuenta.
 *
 * El plazo y la rentabilidad se eligen con dos [Segmentado]: son pocas opciones hermanas y caben en una línea. Debajo, la
 * cifra del año elegido (el último, si no se toca el gráfico), la leyenda con lo aportado y el valor, y el gráfico.
 */
@Composable
internal fun TarjetaProyeccion(valorHoy: Dinero, aportaciones: Map<Persona, AportacionSemanal>, nombre: (Persona) -> String, hoy: LocalDate) {
    val deLosDatos = aportaciones.values.map { it.importe }.suma()
    if (valorHoy.centimos <= 0 && deLosDatos.centimos <= 0) return
    // Lo probado con los botones, mientras lo de los datos no cambie: con otro plan u otra vista se vuelve a lo de verdad.
    var probando by rememberSaveable(deLosDatos.centimos) { mutableStateOf<Long?>(null) }
    val aportacionSemanal = probando?.let(::Dinero) ?: deLosDatos
    // El plazo es el periodo de esta gráfica: se recuerda en este móvil.
    val (plazo, elegirPlazo) = recordarPeriodo(Graficas.PROYECCION, Proyeccion.PLAZOS, PLAZO_INICIAL)
    var elegida by rememberSaveable { mutableIntStateOf(RENTABILIDAD_INICIAL) }
    val rentabilidad = Proyeccion.RENTABILIDADES[elegida]
    val textoRentabilidad = stringResource(R.string.cartera_proyeccion_porcentaje, rentabilidad.toPlainString())
    val base = if (valorHoy.centimos > 0) valorHoy else Dinero.CERO
    val puntos = remember(base, aportacionSemanal, plazo, rentabilidad) { Proyeccion.calcular(base, aportacionSemanal, plazo, rentabilidad) }
    var seleccion by remember(puntos) { mutableStateOf<Int?>(null) }
    val punto = puntos[seleccion ?: puntos.lastIndex]
    val colorValor = MaterialTheme.colorScheme.primary
    val colorAportado = Conjunta.colores.serie(2)
    val textoValor = stringResource(R.string.diseno_valor)
    val textoAportado = stringResource(R.string.diseno_aportado)
    val lineas = remember(puntos, colorValor, colorAportado, textoValor, textoAportado) {
        listOf(
            Linea(textoValor, puntos.map { it.valor.centimos }, colorValor),
            Linea(textoAportado, puntos.map { it.aportado.centimos }, colorAportado, conArea = false, discontinua = true),
        )
    }
    val fechas = remember(puntos, hoy) { puntos.map { hoy.plusYears(it.anos.toLong()) } }
    val final = puntos.last()
    // Lo que oye quien recorre el gráfico con el lector de pantalla: a cuántos años, no una fecha de un día concreto.
    val enCuantos = puntos.map { if (it.anos == 0) stringResource(R.string.cartera_proyeccion_hoy) else pluralStringResource(R.plurals.cartera_proyeccion_anos, it.anos, it.anos) }

    Tarjeta(separacion = Espacio.l) {
        CabeceraSeccion(
            stringResource(R.string.cartera_proyeccion_titulo),
            subtitulo = stringResource(R.string.cartera_proyeccion_subtitulo),
        )
        Text(
            if (base.centimos > 0) {
                stringResource(R.string.cartera_proyeccion_base, base.formatear())
            } else {
                stringResource(R.string.cartera_proyeccion_base_sin_valor)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        CadaSemana(
            importe = aportacionSemanal,
            deDonde = when {
                probando != null -> stringResource(R.string.cartera_proyeccion_probando, deLosDatos.formatear())
                else -> deDondeSale(aportaciones, nombre)
            },
            alCambiar = { nuevo -> probando = nuevo.takeIf { it != deLosDatos.centimos } },
            alVolver = { probando = null }.takeIf { probando != null },
            volver = stringResource(R.string.cartera_proyeccion_volver, deLosDatos.formatear()),
        )

        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Etiqueta(stringResource(R.string.cartera_proyeccion_plazo))
            Segmentado(
                opciones = Proyeccion.PLAZOS.map { it.toString() },
                elegida = Proyeccion.PLAZOS.indexOf(plazo),
                alElegir = { elegirPlazo(Proyeccion.PLAZOS[it]) },
                descripciones = Proyeccion.PLAZOS.map { pluralStringResource(R.plurals.cartera_proyeccion_anos, it, it) },
            )
            Etiqueta(stringResource(R.string.cartera_proyeccion_rentabilidad), Modifier.padding(top = Espacio.xs))
            Segmentado(
                opciones = Proyeccion.RENTABILIDADES.map { stringResource(R.string.cartera_proyeccion_porcentaje, it.toPlainString()) },
                elegida = elegida,
                alElegir = { elegida = it },
            )
        }

        // Lo de encima del gráfico (la frase del año elegido y la leyenda) no encoge al arrastrar: sin esto el gráfico subía y
        // bajaba bajo el dedo.
        SinEncoger(puntos, Modifier.fillMaxWidth()) {
            Frase(
                when {
                    punto.anos == 0 -> stringResource(R.string.cartera_proyeccion_frase_hoy, punto.valor.formatear())
                    punto.rendimiento.centimos == 0L ->
                        pluralStringResource(R.plurals.cartera_proyeccion_frase_sin, punto.anos, punto.anos, FormatoAnalisis.eurosRedondos(punto.valor))
                    else -> pluralStringResource(
                        R.plurals.cartera_proyeccion_frase, punto.anos, punto.anos,
                        FormatoAnalisis.eurosRedondos(punto.valor), FormatoAnalisis.eurosRedondos(punto.rendimiento),
                    )
                },
                estilo = MaterialTheme.typography.headlineSmall,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            // El valor ya lo dice la frase. En euros redondos: los céntimos de dentro de diez años no los sabe nadie.
            FilaDeLeyenda {
                LeyendaDeLinea(textoValor, colorValor)
                LeyendaDeLinea(textoAportado, colorAportado, discontinua = true, valor = FormatoAnalisis.eurosRedondos(punto.aportado))
            }
            GraficoLineas(
                fechas = fechas,
                lineas = lineas,
                seleccion = seleccion,
                alSeleccionar = { seleccion = it },
                alSoltar = { seleccion = null },
                descripcion = stringResource(
                    R.string.cartera_proyeccion_grafico,
                    pluralStringResource(R.plurals.cartera_proyeccion_anos, plazo, plazo),
                    textoRentabilidad,
                    final.aportado.formatear(),
                    final.valor.formatear(),
                ),
                altura = 180.dp,
                leerDia = { enCuantos[it] },
            )
            Row(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.cartera_proyeccion_hoy),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(fechas.last().year.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // El aviso va a la vista y con letra normal: es lo más importante de la sección.
        BandaAviso(stringResource(R.string.cartera_proyeccion_aviso), gravedad = Gravedad.INFORMACION)
    }
}

/**
 * Lo que se pone cada semana, entre un botón de menos y otro de más: van de 10 en 10 €, y de una cantidad con picos se pasa
 * a la decena de al lado. Debajo, lo que es al mes y de dónde sale.
 */
@Composable
private fun CadaSemana(importe: Dinero, deDonde: String, alCambiar: (Long) -> Unit, alVolver: (() -> Unit)?, volver: String) {
    val haptico = LocalHapticFeedback.current
    val cambiar = { nuevo: Long ->
        haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
        alCambiar(nuevo.coerceIn(0L, MAXIMO_SEMANAL))
    }
    val alMes = stringResource(R.string.cartera_proyeccion_al_mes, FormatoAnalisis.eurosRedondos(AportacionSemanal.alMes(importe)))
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Etiqueta(stringResource(R.string.cartera_proyeccion_cada_semana))
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(colorBaldosa()).padding(Espacio.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
        ) {
            BotonRedondo(R.drawable.ic_menos, stringResource(R.string.cartera_proyeccion_menos), activo = importe.centimos > 0, fondo = colorTarjeta()) {
                cambiar(Math.floorDiv(importe.centimos - 1, PASO_SEMANAL) * PASO_SEMANAL)
            }
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(importe.formatear(), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(
                    alMes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            BotonRedondo(R.drawable.ic_anadir, stringResource(R.string.cartera_proyeccion_mas), activo = importe.centimos < MAXIMO_SEMANAL, fondo = colorTarjeta()) {
                cambiar((Math.floorDiv(importe.centimos, PASO_SEMANAL) + 1) * PASO_SEMANAL)
            }
        }
        Text(deDonde, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (alVolver != null) BotonPequeno(volver, onClick = alVolver)
    }
}

/** De dónde sale lo de cada semana: los planes de cada uno, lo que se viene invirtiendo o nada todavía. */
@Composable
private fun deDondeSale(aportaciones: Map<Persona, AportacionSemanal>, nombre: (Persona) -> String): String {
    val conAlgo = aportaciones.toSortedMap().filterValues { it.importe.centimos > 0 }
    if (conAlgo.isEmpty()) return stringResource(R.string.cartera_proyeccion_sin_datos)
    val cadaUno = conAlgo.entries.joinToString(" · ") { (persona, a) -> nombre(persona) + "\u00A0" + a.importe.formatear() }
    val delTodo = conAlgo.values.map { it.de }.toSet()
    return when {
        delTodo == setOf(AportacionSemanal.Origen.PLANES) -> stringResource(R.string.cartera_proyeccion_de_planes, cadaUno)
        delTodo == setOf(AportacionSemanal.Origen.COMPRAS) -> stringResource(R.string.cartera_proyeccion_de_compras, cadaUno, AportacionSemanal.SEMANAS)
        else -> stringResource(R.string.cartera_proyeccion_de_todo, cadaUno, AportacionSemanal.SEMANAS)
    }
}

@Composable
private fun Etiqueta(texto: String, modifier: Modifier = Modifier) {
    Text(texto, modifier, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
