package es.carteraconjunta.app.cartera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.GraficoLineas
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

    Tarjeta(separacion = Espacio.l) {
        CabeceraSeccion(
            stringResource(R.string.cartera_proyeccion_titulo),
            icono = R.drawable.ic_grafico,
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

        // Lo de encima del gráfico (la cifra del año elegido y la leyenda) no encoge al arrastrar: «Hoy» no lleva la frase
        // del rendimiento, y sin esto el gráfico subía y bajaba bajo el dedo al pasar por él.
        SinEncoger(puntos, Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Etiqueta(
                    if (punto.anos == 0) {
                        stringResource(R.string.cartera_proyeccion_hoy)
                    } else {
                        pluralStringResource(R.plurals.cartera_proyeccion_dentro_de, punto.anos, punto.anos, textoRentabilidad)
                    },
                )
                TextoImporte(punto.valor.formatear(), estilo = MaterialTheme.typography.headlineMedium)
                // Hoy aún no hay nada que comparar: la frase es para los años que vienen.
                if (punto.anos > 0) {
                    Text(
                        if (punto.rendimiento.centimos == 0L) {
                            stringResource(R.string.cartera_proyeccion_sin_rendimiento)
                        } else {
                            stringResource(R.string.cartera_proyeccion_rendimiento, Panel.conSigno(punto.rendimiento))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            SinEncoger(puntos, Modifier.fillMaxWidth()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.l), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    Leyenda(colorValor, textoValor, punto.valor.formatear())
                    Leyenda(colorAportado, textoAportado, punto.aportado.formatear(), discontinua = true)
                }
            }
            GraficoLineas(
                fechas = fechas,
                lineas = lineas,
                seleccion = seleccion,
                alSeleccionar = { seleccion = if (seleccion == it) null else it },
                descripcion = stringResource(
                    R.string.cartera_proyeccion_grafico,
                    pluralStringResource(R.plurals.cartera_proyeccion_anos, plazo, plazo),
                    textoRentabilidad,
                    final.aportado.formatear(),
                    final.valor.formatear(),
                ),
                altura = 180.dp,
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

        // El aviso va a la vista y con letra normal: es lo más importante de la tarjeta.
        Row(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(Conjunta.colores.atencionSuave)
                .padding(Espacio.m),
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            Icon(
                painterResource(R.drawable.ic_info),
                contentDescription = null,
                tint = Conjunta.colores.atencion,
                modifier = Modifier.padding(top = 2.dp).size(18.dp),
            )
            Text(
                stringResource(R.string.cartera_proyeccion_aviso),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun Etiqueta(texto: String, modifier: Modifier = Modifier) {
    Text(texto, modifier, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Una serie del gráfico en la leyenda: su marca (un punto, o una raya corta si va discontinua), su nombre y su cifra. */
@Composable
private fun Leyenda(color: Color, nombre: String, valor: String, discontinua: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (discontinua) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(2) { Box(Modifier.size(width = 5.dp, height = 3.dp).clip(CircleShape).background(color)) }
            }
        } else {
            Box(Modifier.size(width = 12.dp, height = 3.dp).clip(CircleShape).background(color))
        }
        Text(nombre, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.labelLarge)
    }
}
