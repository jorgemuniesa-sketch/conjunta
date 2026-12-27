package es.carteraconjunta.app.cartera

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.graficos.FilaDeLeyenda
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.GraficoLineas
import es.carteraconjunta.app.ui.graficos.LeyendaDeLinea
import es.carteraconjunta.app.ui.graficos.Linea
import es.carteraconjunta.app.ui.graficos.SinEncoger
import es.carteraconjunta.app.ui.graficos.recordarPeriodo
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.inversiones.Proyeccion
import java.time.LocalDate

/** El plazo y la rentabilidad con los que se abre la tarjeta: 10 años y, de las que se ofrecen, la del 5 %. */
private const val PLAZO_INICIAL = 10
private const val RENTABILIDAD_INICIAL = 2

/**
 * «¿Y si seguimos así?»: con lo que vale hoy la cartera de la vista y lo que aportan sus planes semanales activos, cuánto
 * habría dentro de unos años con una rentabilidad anual supuesta. Es una cuenta ([Proyeccion]), no una previsión ni
 * una recomendación, y la tarjeta lo dice con todas las letras. No sale si no hay nada con lo que hacer la cuenta.
 *
 * El plazo y la rentabilidad se eligen con dos [Segmentado]: son pocas opciones hermanas y caben en una línea. Debajo, la
 * cifra del año elegido (el último, si no se toca el gráfico), la leyenda con lo aportado y el valor, y el gráfico.
 */
@Composable
internal fun TarjetaProyeccion(valorHoy: Dinero, aportacionSemanal: Dinero, hoy: LocalDate) {
    if (valorHoy.centimos <= 0 && aportacionSemanal.centimos <= 0) return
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
            when {
                aportacionSemanal.centimos <= 0 -> stringResource(R.string.cartera_proyeccion_base_sin_planes, base.formatear())
                base.centimos <= 0 -> stringResource(R.string.cartera_proyeccion_base_sin_valor, aportacionSemanal.formatear())
                else -> stringResource(R.string.cartera_proyeccion_base, base.formatear(), aportacionSemanal.formatear())
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun Etiqueta(texto: String, modifier: Modifier = Modifier) {
    Text(texto, modifier, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
