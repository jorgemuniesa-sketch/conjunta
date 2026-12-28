package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.BarraProgreso
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.lineaDeLibro
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.suma

/**
 * En qué se va (o de dónde viene) un total: una fila por categoría, de más a menos, con su importe, qué parte es y una
 * barra. Con [alAbrir], tocar una abre sus movimientos; [nota] dice algo más de una categoría. A partir de [aLaVista] las demás van tras un «Ver las 11».
 *
 * Con [deMedia] (lo que se gasta en cada una un mes cualquiera), cada barra lleva una muesca en su media, y si ya se ha
 * pasado lo dice. Si lo recibido por Bizum resta del total sin salir de ninguna categoría ([bizumSinGasto]), la lista
 * acaba con «Bizum recibido» en negativo, para que cuadre con el total. Sin nada que repartir no pinta nada.
 */
@Composable
internal fun RepartoPorCategoria(
    titulo: String,
    porCategoria: Map<Categoria, Dinero>,
    alAbrir: ((Categoria) -> Unit)?,
    modifier: Modifier = Modifier,
    subtitulo: String? = null,
    deMedia: Map<Categoria, Dinero> = emptyMap(),
    aLaVista: Int = CATEGORIAS_A_LA_VISTA,
    bizumSinGasto: Dinero = Dinero.CERO,
    nota: @Composable (Categoria) -> String? = { null },
) {
    val filas = remember(porCategoria) { porCategoria.filterValues { it.centimos > 0 }.entries.sortedByDescending { it.value } }
    if (filas.isEmpty()) return
    val total = remember(filas) { filas.map { it.value }.suma() }
    // Las barras se comparan entre sí y con sus medias: la más larga de todas ocupa el ancho.
    val maximo = remember(filas, deMedia) { (filas.map { it.value } + filas.mapNotNull { deMedia[it.key] }).max() }
    var todas by rememberSaveable { mutableStateOf(false) }
    // Una sola escondida ocuparía lo mismo que el botón que la enseña.
    val visibles = if (todas || filas.size <= aLaVista + 1) filas else filas.take(aLaVista)
    val c = Conjunta.colores
    val verMovimientos = stringResource(R.string.movimientos_ver_categoria)
    Seccion(titulo, modifier, subtitulo = subtitulo) {
        visibles.forEach { (categoria, importe) ->
            val media = deMedia[categoria]?.takeIf { it.centimos > 0 }
            val deMas = media?.let { importe - it }?.takeIf { it > DE_MAS }
            val parte = FormatoAnalisis.porcentaje(java.math.BigDecimal(importe.centimos * 100).divide(java.math.BigDecimal(total.centimos), 1, java.math.RoundingMode.HALF_UP))
            FilaLibro(
                titulo = categoria.nombre,
                importe = importe.enPantalla(),
                detalle = when {
                    deMas != null -> stringResource(R.string.reparto_de_mas, FormatoAnalisis.eurosRedondos(deMas))
                    media != null -> stringResource(R.string.reparto_media, FormatoAnalisis.eurosRedondos(media))
                    else -> nota(categoria)
                },
                colorDetalle = if (deMas != null) c.atencion else Color.Unspecified,
                nota = parte,
                icono = { IconoCategoria(categoria) },
                debajo = {
                    // Lo que dice la barra ya lo dice el tanto por ciento, y con ella TalkBack no decía que la fila es un botón.
                    Box(Modifier.clearAndSetSemantics {}.padding(top = 7.dp, bottom = 5.dp)) {
                        BarraProgreso(FormatoAnalisis.fraccion(importe, maximo), c.acento, marca = media?.let { FormatoAnalisis.fraccion(it, maximo) })
                    }
                },
                accion = verMovimientos,
                alTocar = alAbrir?.let { { it(categoria) } },
            )
        }
        if (filas.size > aLaVista + 1) {
            BotonTexto({ todas = !todas }, Modifier.fillMaxWidth().lineaDeLibro(columna = false).heightIn(min = 52.dp)) {
                Text(if (todas) stringResource(R.string.reparto_ver_menos) else stringResource(R.string.reparto_ver_todas, filas.size), style = MaterialTheme.typography.labelLarge)
            }
        }
        if (bizumSinGasto.centimos > 0) {
            FilaLibro(
                titulo = stringResource(R.string.movimientos_bizum_recibido),
                importe = (-bizumSinGasto).enPantalla(),
                apagado = true,
                accion = verMovimientos,
                alTocar = alAbrir?.let { { it(Categoria.BIZUM) } },
            )
        }
    }
}

private const val CATEGORIAS_A_LA_VISTA = 6

/** Hasta aquí por encima de la media sigue siendo un mes como los demás. */
private val DE_MAS = Dinero(1_000)
