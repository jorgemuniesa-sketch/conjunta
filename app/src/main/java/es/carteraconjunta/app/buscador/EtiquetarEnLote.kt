package es.carteraconjunta.app.buscador

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import es.carteraconjunta.app.movimientos.Puesta
import es.carteraconjunta.app.movimientos.SelectorEtiquetas
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.modelo.Movimiento

/**
 * Las etiquetas de unos resultados, para la hoja de etiquetar en lote: las que lleva alguno de los [resultados], con
 * en cuántos está cada una, de la que más llevan a la que menos (y, a igualdad, por orden alfabético).
 */
internal fun puestasEn(resultados: List<Movimiento>, anotaciones: Anotaciones): List<Puesta> {
    val cuantos = LinkedHashMap<String, Int>()
    for (m in resultados) anotaciones.de(m)?.etiquetas?.forEach { cuantos.merge(it, 1, Int::plus) }
    return cuantos.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { Etiquetas.clave(it.key) })
        .map { (etiqueta, n) -> Puesta(etiqueta, cuantos = n, todos = n == resultados.size) }
}

/**
 * La hoja para poner una etiqueta a los [cantidad] movimientos de unos resultados a la vez, la misma que la de un
 * movimiento: se escribe o se elige una de las usadas hace poco y se pone en los que aún no la llevan ([alPoner]). Debajo,
 * las que ya llevan algunos ([puestas]), que se les quitan a todos con un toque ([alQuitar], con su clave). Lo uno y lo
 * otro cierra la hoja y se puede deshacer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HojaEtiquetarLote(
    cantidad: Int,
    puestas: List<Puesta>,
    anotaciones: Anotaciones,
    alPoner: (String) -> Unit,
    alQuitar: (String) -> Unit,
    alCerrar: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = alCerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SelectorEtiquetas(
            titulo = pluralStringResource(R.plurals.buscador_etiquetar_titulo, cantidad, cantidad),
            alVolver = null,
            puestas = puestas,
            tituloPuestas = stringResource(R.string.buscador_etiquetas_en_estos),
            sinPuestas = null,
            yaLaLleva = stringResource(R.string.buscador_etiquetar_ya_todos),
            ayuda = stringResource(R.string.buscador_etiquetar_ayuda),
            anotaciones = anotaciones,
            alPoner = alPoner,
            alQuitar = alQuitar,
            listo = null,
        )
    }
}

/**
 * Las etiquetas por las que se está filtrando, en una fila sobre los resultados, elegidas: se ven aunque «Más filtros»
 * esté cerrado (al llegar desde una etiqueta) y tocar una deja de filtrar por ella ([alQuitar], con su clave).
 */
@Composable
internal fun EtiquetasElegidas(filtro: Filtro, anotaciones: Anotaciones?, alQuitar: (String) -> Unit) {
    FilaDeslizable {
        filtro.etiquetas.forEach { clave ->
            ChipOpcion("#" + (anotaciones?.forma(clave) ?: clave), elegida = true, alElegir = { alQuitar(clave) })
        }
    }
}
