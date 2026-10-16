package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.semantics.Role
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.analisis.GrupoPorRevisar
import es.carteraconjunta.core.analisis.PorRevisar
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/*
 * La bandeja «Por revisar»: lo que la app no ha sabido clasificar en los últimos 90 días, agrupado por comercio. Elegir
 * la categoría de un grupo crea su regla y todos sus movimientos salen de la bandeja; dejarlo como está también lo saca.
 */

/** Lo que hay por revisar en una vista, con la vista para la que se calculó. */
internal class Bandeja(val vista: Vista, val grupos: List<GrupoPorRevisar>) {
    /** Cuántos movimientos hay por revisar. */
    val cantidad: Int = grupos.sumOf { it.cantidad }
}

/**
 * La bandeja de la vista, viva: se vuelve a calcular al cambiar los movimientos o las cuentas, fuera del hilo de la
 * pantalla. null mientras llega la primera lectura.
 */
@Composable
internal fun recordarBandeja(app: AppConjunta, vista: Vista): Bandeja? {
    val repo = app.movimientos
    val calculo = LocalCalculo.current
    val hoy = AppConjunta.hoyMadridFecha()
    val flujo = remember(repo, vista, hoy, calculo) {
        combine(repo.recientes(hoy), repo.cuentas) { movimientos, cuentas -> Bandeja(vista, PorRevisar.bandeja(movimientos, cuentas, vista, hoy)) }
            .flowOn(calculo)
    }
    val leida by flujo.collectAsStateWithLifecycle(null)
    return leida
}

/**
 * La fila discreta de la lista del mes que lleva a la bandeja, en gris: no es un aviso, todo ya cuenta donde toca y lo
 * único que se puede hacer es decir de qué es lo que la app no sabe. Quien la pinta la quita cuando no hay nada.
 */
@Composable
internal fun FilaPorRevisar(cantidad: Int, alAbrir: () -> Unit) {
    Tarjeta(alTocar = alAbrir, relleno = Espacio.l) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(R.drawable.ic_etiqueta, MaterialTheme.colorScheme.onSurfaceVariant, tamano = 36.dp)
            Text(
                pluralStringResource(R.plurals.movimientos_por_revisar, cantidad, cantidad),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * La pantalla de la bandeja: los comercios por revisar de la vista, de mayor a menor importe. Tocar uno abre la pantalla
 * de la regla, con su palabra clave ya propuesta. [bandeja] es lo ya calculado para la fila de la lista.
 */
@Composable
internal fun PantallaPorRevisar(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    bandeja: Bandeja?,
    alCambiarVista: (Vista) -> Unit,
    alVolver: () -> Unit,
) {
    var regla by rememberSaveable(stateSaver = GuardaBorrador) { mutableStateOf<BorradorRegla?>(null) }
    val estados = rememberSaveableStateHolder()
    val titulo = stringResource(R.string.movimientos_por_revisar_titulo)
    val borrador = regla
    if (borrador != null) {
        PantallaRegla(app, borrador, titulo, modifier, alCerrar = { regla = null })
        return
    }
    BackHandler(onBack = alVolver)
    estados.SaveableStateProvider("bandeja") {
        Column(modifier.fillMaxSize().padding(top = Espacio.s)) {
            Column(Modifier.padding(horizontal = Espacio.margen)) {
                BotonVolver(stringResource(R.string.movimientos_volver), alVolver)
                SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, alCambiarVista)
            }
            // Lo calculado para otra vista no se enseña como si fuera de esta: mientras llega, «Cargando».
            val deLaVista = bandeja?.takeIf { it.vista == vista }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.l, bottom = Espacio.xl),
            ) {
                item(key = "titulo") {
                    TituloPantalla(titulo, Modifier.padding(bottom = Espacio.l), descripcion = stringResource(R.string.movimientos_por_revisar_ayuda))
                }
                when {
                    deLaVista == null -> item(key = "cargando") { Cargando() }
                    deLaVista.grupos.isEmpty() -> item(key = "vacio") {
                        EstadoVacio(
                            stringResource(R.string.movimientos_por_revisar_vacio_titulo),
                            stringResource(R.string.movimientos_por_revisar_vacio_texto),
                            icono = R.drawable.ic_check_circulo,
                        )
                    }
                    else -> itemsIndexed(deLaVista.grupos, key = { _, g -> g.categoria.id + "\u0000" + g.clave }) { i, grupo ->
                        FilaGrupo(grupo, Modifier.tramoDeTarjeta(primera = i == 0, ultima = i == deLaVista.grupos.lastIndex)) {
                            regla = BorradorRegla(comercio = grupo.nombre, palabra = grupo.palabra, categoria = null, dejarEn = grupo.categoria)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Un comercio por revisar, como una fila de la lista: su icono, el nombre (en dos líneas si hace falta), cuántos
 * movimientos y de cuándo el último, y a la derecha lo que suma. Lleva a crear su regla.
 */
@Composable
private fun FilaGrupo(grupo: GrupoPorRevisar, modifier: Modifier = Modifier, alTocar: () -> Unit) {
    val importe = if (grupo.esGasto) -grupo.total else grupo.total
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = alTocar)
            .heightIn(min = 64.dp)
            .padding(start = Espacio.relleno, end = Espacio.l, top = Espacio.m, bottom = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(grupo.categoria, tamano = 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(NombreVisible.de(grupo.nombre), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(
                    R.plurals.movimientos_por_revisar_grupo,
                    grupo.cantidad,
                    grupo.cantidad,
                    Formato.fecha(grupo.movimientos.first().fecha, AppConjunta.hoyMadridFecha()),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextoImporte(conSigno(importe), estilo = MaterialTheme.typography.titleSmall, color = colorImporte(importe) ?: MaterialTheme.colorScheme.onSurface, proporcion = 1f)
        Icon(
            painterResource(R.drawable.ic_chevron_derecha),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}
