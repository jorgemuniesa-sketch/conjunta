package es.carteraconjunta.app.objetivos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.accionDeCabecera
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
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
    val estado by recordarObjetivos(app)
    val listo = estado
    if (listo == null) {
        // Aún no se sabe si hay objetivos: ni se invita a crear el primero ni se pinta nada a cero.
        Tarjeta(modifier, separacion = Espacio.s) {
            CabeceraSeccion(stringResource(R.string.inicio_tarjeta_objetivos), icono = R.drawable.ic_objetivo_meta)
            Cargando()
        }
        return
    }
    val deLaVista = remember(listo, vista) { Objetivos.deLaVista(listo.progresos, vista) }
    if (deLaVista.isEmpty()) {
        Invitacion(
            hayEnOtrasVistas = listo.progresos.isNotEmpty(),
            modifier = modifier,
            alAbrir = alAbrir,
            alCrear = {
                app.objetivos.pedirNuevo()
                alAbrir()
            },
        )
        return
    }
    val visibles = deLaVista.take(OBJETIVOS_EN_INICIO)
    val resto = deLaVista.size - visibles.size
    Tarjeta(modifier, alTocar = alAbrir, separacion = Espacio.m) {
        CabeceraSeccion(
            stringResource(R.string.inicio_tarjeta_objetivos),
            // Con su icono, como todas las tarjetas (ver docs/DISENO.md, *Cabeceras*). «Ver todos» dice que la tarjeta
            // enseña solo una parte; su texto acaba donde acaban las cifras de debajo.
            icono = R.drawable.ic_objetivo_meta,
            accion = { BotonTexto(onClick = alAbrir, modifier = Modifier.accionDeCabecera()) { Text(stringResource(R.string.objetivos_ver)) } },
        )
        visibles.forEachIndexed { i, progreso ->
            if (i > 0) Separador()
            FilaObjetivo(progreso)
        }
        if (resto > 0) {
            Text(
                pluralStringResource(R.plurals.objetivos_y_mas, resto, resto),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Un objetivo en Inicio: nombre, tanto por ciento o la marca de conseguido, la barra, «X de Y» y lo que falta. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaObjetivo(progreso: ProgresoObjetivo) {
    val objetivo = progreso.objetivo
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(dibujo(objetivo.icono), colorDelProgreso(progreso), tamano = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Text(
                    objetivo.nombre,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (progreso.cumplido) {
                    MarcaConseguido()
                } else if (!progreso.sinCuenta) {
                    Text(
                        stringResource(R.string.objetivos_porcentaje, progreso.porcentaje),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            BarraObjetivo(progreso)
            if (progreso.sinCuenta) {
                Text(
                    stringResource(R.string.objetivos_sin_cuenta),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                // Si no caben en una línea, lo que falta baja a la siguiente en vez de cortarse.
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        stringResource(R.string.objetivos_de, progreso.hay.enPantalla(), objetivo.importe.enPantalla()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (!progreso.cumplido) {
                        Text(
                            stringResource(R.string.objetivos_faltan, progreso.falta.enPantalla()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Sin objetivos en la vista: una línea y un botón, no una tarjeta vacía. El botón abre la pantalla ya con el
 * formulario del objetivo nuevo; tocar el resto abre la lista.
 */
@Composable
private fun Invitacion(hayEnOtrasVistas: Boolean, modifier: Modifier, alAbrir: () -> Unit, alCrear: () -> Unit) {
    // Como una fila de lista: el icono a 20 dp del borde, igual que el texto de las demás tarjetas.
    Tarjeta(modifier, alTocar = alAbrir, relleno = 0.dp) {
        Row(
            Modifier.padding(start = Espacio.relleno, end = Espacio.s, top = Espacio.l, bottom = Espacio.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCirculo(R.drawable.ic_objetivo_meta, MaterialTheme.colorScheme.primary, tamano = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.inicio_tarjeta_objetivos),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(if (hayEnOtrasVistas) R.string.objetivos_invitacion_vista else R.string.objetivos_invitacion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // En pantalla basta «Crear»; a quien usa un lector de pantalla se le dice qué se crea.
            val crear = stringResource(R.string.objetivos_crear)
            BotonTexto(onClick = alCrear, modifier = Modifier.semantics { contentDescription = crear }) {
                Text(stringResource(R.string.objetivos_crear_corto))
            }
        }
    }
}
