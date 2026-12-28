package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.VisualCategoria
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/** Guarda lo que se pidió ver (o que no hay nada pedido) entre recreaciones de la pantalla. */
internal val GuardaFiltroLista: Saver<FiltroLista?, Any> = listSaver<FiltroLista?, String>(
    save = { f ->
        if (f == null) {
            emptyList()
        } else {
            listOf(f.desde.toString(), f.hasta.toString(), f.categoria?.id.orEmpty(), if (f.comercio == null) "" else "1", f.comercio.orEmpty(), f.nombre)
        }
    },
    restore = { t ->
        runCatching {
            FiltroLista(
                desde = LocalDate.parse(t[0]),
                hasta = LocalDate.parse(t[1]),
                categoria = Categoria.deId(t[2]),
                comercio = t[4].takeIf { t[3].isNotEmpty() },
                nombre = t[5],
            )
        }.getOrNull()
    },
)

/**
 * Los movimientos de una categoría o de un comercio en un mes o en un año, con su total: a donde lleva el análisis al
 * tocar una categoría o un comercio. Tocar un movimiento abre su detalle. Se lee y se calcula fuera del hilo de la
 * pantalla, y sigue vivo: si un movimiento cambia de categoría desde aquí, sale de la lista. También se llega desde
 * Inicio (un destacado de una categoría) y desde la pantalla de los gastos o los ingresos del mes.
 */
@Composable
internal fun PantallaFiltrados(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    filtro: FiltroLista,
    volverA: String,
    alCambiarVista: (Vista) -> Unit,
    alVolver: () -> Unit,
    conAtras: Boolean = true,
) {
    val titulo = filtro.categoria?.nombre ?: filtro.nombre.ifBlank { stringResource(R.string.movimientos_sin_concepto) }.let(NombreVisible::de)
    ConDetalle(app, volverA = titulo, modifier = modifier) { alTocar ->
        // Sin [conAtras], el botón atrás del móvil lo atiende quien está por encima (la vuelta a Inicio).
        BackHandler(enabled = conAtras, onBack = alVolver)
        val repo = app.movimientos
        val notas = app.notas
        val calculo = LocalCalculo.current
        val flujo = remember(repo, notas, vista, filtro, calculo) {
            combine(repo.movimientosEntre(filtro.desde, filtro.hasta), repo.cuentas, notas.anotaciones) { movimientos, cuentas, anotaciones ->
                filtrar(movimientos, cuentas, vista, filtro, anotaciones)
            }.flowOn(calculo)
        }
        val leido by flujo.collectAsStateWithLifecycle(null)
        // Lo calculado para otra vista u otro filtro no se enseña como si fuera de este.
        val filtrados = leido?.takeIf { it.vista == vista && it.filtro == filtro }

        Column(modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = Espacio.margen)) {
                CabeceraInterior(volverA, alVolver, titulo)
                SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, alCambiarVista)
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.s, bottom = Espacio.xl),
                verticalArrangement = Arrangement.spacedBy(Espacio.l),
            ) {
                if (filtrados == null) {
                    item(key = "cargando") { Cargando() }
                } else {
                    if (filtrados.cantidad > 0) item(key = "total") { TotalFiltrados(filtrados) }
                    if (filtrados.cantidad == 0) {
                        item(key = "vacio") {
                            EstadoVacio(
                                stringResource(R.string.movimientos_filtrados_vacio_titulo),
                                stringResource(R.string.movimientos_filtrados_vacio),
                                compacto = true,
                            )
                        }
                    }
                    val sabido = LoSabido(categoria = filtro.categoria, unaCuenta = unaSolaCuenta(filtrados.cuentasPorId.values, vista))
                    items(filtrados.porDia, key = { it.first.toString() }, contentType = { "dia" }) { (fecha, movimientos) ->
                        DiaDeMovimientos(fecha, movimientos, filtrados.cuentasPorId, filtrados.anotaciones, alTocar, sabido)
                    }
                }
            }
        }
    }
}

/**
 * El total en una frase, con cuántos movimientos son: lo gastado con lo devuelto ya restado, la cifra del análisis.
 * Debajo, si se devolvió algo, de dónde sale («120 € gastado − 30 € devuelto»); si además entró otra cosa, aparte; y de
 * Bizum, lo recibido que sobra, que resta del mes y no es una entrada.
 */
@Composable
private fun TotalFiltrados(f: Filtrados) {
    val soloEntradas = f.gastado == Dinero.CERO && f.entradas != Dinero.CERO
    val cuando = f.filtro.mes?.let { mesEnFrase(it) } ?: f.filtro.desde.year.toString()
    val delMes = f.filtro.mes != null
    FraseDeCifra(
        stringResource(
            if (soloEntradas) R.string.cifra_de_ingresos else R.string.cifra_se_ha_gastado,
            cuando,
            (if (soloEntradas) f.entradas else f.gastos).formatear(),
            cuantosMovimientos(f.cantidad),
        ),
        notas = listOfNotNull(
            if (f.devuelto != Dinero.CERO) stringResource(R.string.movimientos_filtrados_devuelto, f.gastado.formatear(), f.devuelto.formatear()) else null,
            if (!soloEntradas && f.entradas != Dinero.CERO) stringResource(R.string.movimientos_filtrados_entradas, "+" + f.entradas.formatear()) else null,
            // El Bizum recibido que sobra no es una entrada: resta de los gastos del mes, como dice el análisis.
            if (f.bizumQueResta != Dinero.CERO) {
                stringResource(if (delMes) R.string.movimientos_filtrados_bizum_mes else R.string.movimientos_filtrados_bizum_ano, f.bizumQueResta.formatear())
            } else {
                null
            },
        ),
        bloque = f.categoria?.let { VisualCategoria.bloque(it) } ?: Conjunta.colores.bloque,
        icono = f.categoria?.let { VisualCategoria.icono(it) },
    )
}
