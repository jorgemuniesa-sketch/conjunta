package es.carteraconjunta.app.objetivos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.movimientos.AccionCabecera
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.Objetivos
import es.carteraconjunta.core.objetivos.ProgresoObjetivo

/** Cuántos objetivos caben en la tarjeta de Inicio; de los demás se dice solo cuántos son. */
internal const val OBJETIVOS_EN_INICIO = 2

/**
 * La tarjeta de Inicio: los objetivos de [vista] (en el total, todos), dos como mucho, cada uno con su barra, lo que
 * hay de lo que se quiere y lo que falta. Sin objetivos en la vista, una línea que invita a crear el primero.
 */
@Composable
internal fun ObjetivosEnInicio(app: AppConjunta, vista: Vista, modifier: Modifier, alAbrir: () -> Unit) {
    // Sin objetivos en esta vista no sale nada: para crear el primero está «Objetivos de ahorro», en el menú de Inicio.
    val listo = recordarObjetivos(app).value ?: return
    val deLaVista = remember(listo, vista) { Objetivos.deLaVista(listo.progresos, vista) }
    if (deLaVista.isEmpty()) return
    val visibles = deLaVista.take(OBJETIVOS_EN_INICIO)
    val resto = deLaVista.size - visibles.size
    Seccion(
        stringResource(R.string.inicio_tarjeta_objetivos),
        modifier,
        accion = { AccionCabecera(stringResource(R.string.objetivos_ver), alPulsar = alAbrir) },
    ) {
        visibles.forEach { FilaObjetivo(it, alAbrir) }
        if (resto > 0) FilaLibro(pluralStringResource(R.plurals.objetivos_y_mas, resto, resto), importe = null, alTocar = alAbrir)
    }
}

/** Un objetivo en Inicio: su nombre, lo que falta, la barra y, a la derecha, lo que hay y el tanto por ciento. */
@Composable
private fun FilaObjetivo(progreso: ProgresoObjetivo, alAbrir: () -> Unit) {
    val objetivo = progreso.objetivo
    FilaLibro(
        titulo = objetivo.nombre,
        importe = if (progreso.sinCuenta) null else progreso.hay.enPantalla(),
        detalle = when {
            progreso.sinCuenta -> stringResource(R.string.objetivos_sin_cuenta)
            progreso.cumplido -> stringResource(R.string.objetivos_conseguido_corto)
            else -> stringResource(R.string.objetivos_falta_de, progreso.falta.enPantalla(), objetivo.importe.enPantalla())
        },
        nota = if (progreso.sinCuenta) null else stringResource(R.string.objetivos_porcentaje, progreso.porcentaje),
        debajo = if (progreso.sinCuenta) null else { { Box(Modifier.clearAndSetSemantics {}.padding(top = 7.dp, bottom = 5.dp)) { BarraObjetivo(progreso, alto = 6.dp) } } },
        alTocar = alAbrir,
    )
}

