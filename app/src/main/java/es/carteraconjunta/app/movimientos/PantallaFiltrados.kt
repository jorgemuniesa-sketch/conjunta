package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import java.time.LocalDate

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
        val periodo = filtro.mes?.let(::nombreMes) ?: stringResource(R.string.movimientos_filtrados_ano, filtro.desde.year)
        val nombreVista = nombresVista { app.preferencias.nombre(it) }.getValue(vista)

        Column(modifier.fillMaxSize().padding(top = Espacio.s)) {
            BotonVolver(volverA, alVolver, Modifier.padding(horizontal = Espacio.margen))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.s, bottom = Espacio.xl),
                verticalArrangement = Arrangement.spacedBy(Espacio.l),
            ) {
                item(key = "cabecera") {
                    CabeceraDeLista(titulo, stringResource(R.string.movimientos_filtrados_periodo, periodo, nombreVista)) {
                        IconoCategoria(filtrados?.categoria ?: filtro.categoria, tamano = 48.dp)
                    }
                }
                if (filtrados == null) {
                    item(key = "cargando") { Cargando() }
                } else {
                    item(key = "total") { TotalFiltrados(filtrados) }
                    if (filtrados.cantidad == 0) {
                        item(key = "vacio") {
                            Tarjeta {
                                EstadoVacio(
                                    stringResource(R.string.movimientos_filtrados_vacio_titulo),
                                    stringResource(R.string.movimientos_filtrados_vacio),
                                    icono = R.drawable.ic_movimientos,
                                    compacto = true,
                                )
                            }
                        }
                    }
                    items(filtrados.porDia, key = { it.first.toString() }, contentType = { "dia" }) { (fecha, movimientos) ->
                        DiaDeMovimientos(fecha, movimientos, filtrados.cuentasPorId, filtrados.anotaciones, alTocar)
                    }
                }
            }
        }
    }
}

/**
 * El total, grande y solo, con cuántos movimientos son: lo gastado con lo devuelto ya restado, la cifra del análisis.
 * Debajo, si se devolvió algo, de dónde sale («120 € gastado − 30 € devuelto»); si además entró otra cosa, aparte; y de
 * Bizum, lo recibido que sobra, que resta del mes y no es una entrada.
 */
@Composable
private fun TotalFiltrados(f: Filtrados) {
    val soloEntradas = f.gastado == Dinero.CERO && f.entradas != Dinero.CERO
    CifraProtagonista(
        pluralStringResource(R.plurals.movimientos_cantidad, f.cantidad, f.cantidad),
        if (soloEntradas) "+" + f.entradas.formatear() else conSigno(-f.gastos),
        if (soloEntradas) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface,
    ) {
        if (f.devuelto != Dinero.CERO) {
            TextoSuave(stringResource(R.string.movimientos_filtrados_devuelto, f.gastado.formatear(), f.devuelto.formatear()))
        }
        if (!soloEntradas && f.entradas != Dinero.CERO) {
            TextoSuave(stringResource(R.string.movimientos_filtrados_entradas, "+" + f.entradas.formatear()))
        }
        // El Bizum recibido que sobra no es una entrada: resta de los gastos del mes, como dice el análisis.
        if (f.bizumQueResta != Dinero.CERO) {
            val texto = if (f.filtro.mes != null) R.string.movimientos_filtrados_bizum_mes else R.string.movimientos_filtrados_bizum_ano
            TextoSuave(stringResource(texto, f.bizumQueResta.formatear()))
        }
    }
}
