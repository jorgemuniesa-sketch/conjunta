package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Meses
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.DesgloseDelMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/**
 * De dónde sale una cifra del mes: a donde llevan las cifras de «Este mes» de Inicio, las del resumen del análisis y
 * los destacados de gasto. Arriba la cifra, en una frase, y lo que hay que saber de ella; después sus partes (por categoría,
 * por cuenta y por ETF, o cómo sale el ahorro y lo que no cuenta) y, al final, los movimientos que la componen, por días.
 * Las listas suman exactamente la cifra, con las reglas de *Totales*.
 *
 * Tocar una categoría llama a [alVerCategoria]; tocar una cifra que forma parte de otra (los ingresos o los gastos del
 * ahorro, lo invertido y los traspasos que no cuentan en él), a [alVerCifra]; tocar un movimiento abre su detalle. Se
 * lee y se calcula fuera del hilo de la pantalla, y sigue vivo.
 */
@Composable
internal fun PantallaCifra(
    app: AppConjunta,
    modifier: Modifier,
    vista: Vista,
    cifra: CifraDelMes,
    mes: YearMonth,
    volverA: String,
    alCambiarVista: (Vista) -> Unit,
    alVolver: () -> Unit,
    alVerCifra: (CifraDelMes) -> Unit,
    alVerCategoria: (Categoria) -> Unit,
) {
    val titulo = tituloDe(cifra)
    ConDetalle(app, volverA = titulo, modifier = modifier) { alTocar ->
        val repo = app.movimientos
        val notas = app.notas
        val calculo = LocalCalculo.current
        val flujo = remember(repo, notas, vista, cifra, mes, calculo) {
            combine(repo.movimientosDelMes(mes), repo.cuentas, repo.etfsDelMes(mes), repo.nombresDeEtf, notas.anotaciones) { movs, cuentas, etfs, nombres, anotaciones ->
                calcularCifra(cifra, movs, cuentas, vista, mes, etfs, nombres, anotaciones)
            }.flowOn(calculo)
        }
        val leido by flujo.collectAsStateWithLifecycle(null)
        // Lo calculado para otra vista, otro mes u otra cifra no se enseña como si fuera de esta.
        val datos = leido?.takeIf { it.vista == vista && it.mes == mes && it.cifra == cifra }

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
                if (datos == null) {
                    item(key = "cargando") { Cargando() }
                } else {
                    contenidoDe(datos, alVerCifra, alVerCategoria, alTocar)
                }
            }
        }
    }
}

/** Lo de debajo de la cabecera, según la cifra. */
private fun LazyListScope.contenidoDe(
    datos: CifraEnVista,
    alVerCifra: (CifraDelMes) -> Unit,
    alVerCategoria: (Categoria) -> Unit,
    alTocar: (Movimiento) -> Unit,
) {
    val d = datos.desglose
    val t = d.totales
    when (datos.cifra) {
        CifraDelMes.INGRESOS -> {
            item(key = "total") {
                FraseDeCifra(
                    fraseDe(datos, t.ingresos),
                    notas = listOfNotNull(d.devueltoComoIngreso.siHay()?.let { stringResource(R.string.movimientos_cifra_incluye_devuelto, it.formatear()) }),
                    ayuda = stringResource(R.string.movimientos_cifra_ayuda_ingresos),
                    bloque = Conjunta.colores.menta,
                )
            }
            item(key = "categorias") {
                RepartoPorCategoria(
                    titulo = stringResource(R.string.movimientos_cifra_ingresos_por_categoria),
                    porCategoria = t.ingresosPorCategoria,
                    alAbrir = alVerCategoria,
                    modifier = Modifier.padding(top = Espacio.l),
                    aLaVista = Categoria.entries.size,
                )
            }
            listaDeDias(datos, datos.porDia, R.string.movimientos_cifra_los_movimientos, alTocar)
        }
        CifraDelMes.GASTOS -> {
            item(key = "total") {
                FraseDeCifra(
                    fraseDe(datos, t.gastos),
                    notas = listOfNotNull(
                        d.devueltoDeGastos.siHay()?.let { stringResource(R.string.movimientos_cifra_devuelto_restado, it.formatear()) },
                        d.devueltoComoIngreso.siHay()?.let { stringResource(R.string.movimientos_cifra_devuelto_a_ingresos, it.formatear()) },
                    ),
                    ayuda = stringResource(R.string.movimientos_cifra_ayuda_gastos),
                )
            }
            item(key = "categorias") {
                RepartoPorCategoria(
                    titulo = stringResource(R.string.movimientos_gastos_por_categoria),
                    porCategoria = t.gastosPorCategoria,
                    alAbrir = alVerCategoria,
                    modifier = Modifier.padding(top = Espacio.l),
                    aLaVista = Categoria.entries.size,
                    bizumSinGasto = t.bizumSinGasto,
                )
            }
            listaDeDias(datos, datos.porDia, R.string.movimientos_cifra_los_movimientos, alTocar)
        }
        CifraDelMes.AHORRO -> {
            item(key = "como-sale") { ComoSaleElAhorro(d, datos.vista, alVerCifra) }
            if (d.invertido.isNotEmpty() || d.traspasos.isNotEmpty() || d.vuelveDeLaCartera.isNotEmpty()) {
                item(key = "no-cuenta") { Column(Modifier.padding(top = Espacio.l)) { NoEsGasto(datos, alVerCifra) } }
            }
            listaDeDias(datos, datos.porDia, R.string.movimientos_cifra_que_cuentan, alTocar)
        }
        CifraDelMes.INVERTIDO -> {
            item(key = "total") { FraseDeCifra(fraseDe(datos, t.invertido), ayuda = stringResource(R.string.movimientos_cifra_ayuda_invertido), bloque = Conjunta.colores.menta) }
            if (datos.porCuenta.isNotEmpty()) item(key = "por-cuenta") { InvertidoPorCuenta(datos) }
            if (datos.porEtf.any { it.clave != null }) item(key = "por-etf") { InvertidoPorEtf(datos) }
            listaDeDias(datos, datos.porDia, R.string.movimientos_cifra_los_movimientos, alTocar)
            if (datos.vueltaPorDia.isNotEmpty()) {
                item(key = "vuelve") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TituloBloque(stringResource(R.string.movimientos_cifra_vuelve))
                        TextoSuave(stringResource(R.string.movimientos_cifra_vuelve_detalle, d.vuelto.formatear()))
                    }
                }
                items(datos.vueltaPorDia, key = { "vuelve-" + it.first }) { (fecha, movimientos) ->
                    DiaDeMovimientos(fecha, movimientos, datos.cuentasPorId, datos.anotaciones, alTocar, datos.sabido())
                }
            }
        }
        CifraDelMes.TRASPASOS -> {
            item(key = "total") {
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                    FraseDeCifra(stringResource(R.string.cifra_traspasos, mesEnFrase(datos.mes), cuantosMovimientos(datos.cantidad)))
                    // Lo que entra y lo que sale: el dinero solo cambia de cuenta.
                    Cifras(
                        listOf(
                            Cifra(stringResource(R.string.movimientos_cifra_entran), "+" + d.traspasosEntran.formatear()),
                            Cifra(stringResource(R.string.movimientos_cifra_salen), conSigno(-d.traspasosSalen)),
                        ),
                    )
                    AyudaPlegada(stringResource(R.string.movimientos_cifra_ayuda_traspasos), etiqueta = stringResource(R.string.movimientos_cifra_que_cuenta))
                }
            }
            listaDeDias(datos, datos.porDia, R.string.movimientos_cifra_los_movimientos, alTocar)
        }
    }
}

/** Los movimientos por días, con su título; si no hay ninguno, ya lo dice la frase de arriba. */
private fun LazyListScope.listaDeDias(
    datos: CifraEnVista,
    porDia: List<Pair<LocalDate, List<Movimiento>>>,
    titulo: Int,
    alTocar: (Movimiento) -> Unit,
) {
    if (porDia.isEmpty()) return
    item(key = "titulo-lista") { TituloBloque(stringResource(titulo)) }
    items(porDia, key = { it.first.toString() }, contentType = { "dia" }) { (fecha, movimientos) ->
        DiaDeMovimientos(fecha, movimientos, datos.cuentasPorId, datos.anotaciones, alTocar, datos.sabido())
    }
}

/** Lo que ya dice el título: en lo invertido y en los traspasos, todos son de lo mismo. */
private fun CifraEnVista.sabido() = LoSabido(
    categoria = when (cifra) {
        CifraDelMes.INVERTIDO -> Categoria.INVERSION
        CifraDelMes.TRASPASOS -> Categoria.TRASPASO
        else -> null
    },
    unaCuenta = unaSolaCuenta(cuentasPorId.values, vista),
)

/** «En diciembre se han gastado **509,05 €**, en 12 movimientos.», o que no ha habido nada. */
@Composable
private fun fraseDe(datos: CifraEnVista, importe: Dinero): String {
    val mes = mesEnFrase(datos.mes)
    if (datos.cantidad == 0) {
        return stringResource(
            when (datos.cifra) {
                CifraDelMes.INGRESOS -> R.string.cifra_sin_ingresos
                CifraDelMes.INVERTIDO -> R.string.cifra_nada_invertido
                else -> R.string.cifra_nada_gastado
            },
            mes,
        )
    }
    // Se ha gastado, pero lo recibido por Bizum lo cubre: «se han gastado 0,00 €» no sería verdad.
    if (datos.cifra == CifraDelMes.GASTOS && importe == Dinero.CERO && datos.desglose.totales.gastosDeCategorias.centimos > 0) {
        return stringResource(R.string.mes_cerrado_cubierto, mes)
    }
    val frase = when (datos.cifra) {
        CifraDelMes.INGRESOS -> R.string.cifra_de_ingresos
        CifraDelMes.INVERTIDO -> R.string.cifra_se_ha_invertido
        else -> R.string.cifra_se_ha_gastado
    }
    return stringResource(frase, mes, importe.formatear(), cuantosMovimientos(datos.cantidad))
}

/**
 * Ingresos menos gastos, igual a ahorro, como una suma en un papel: cada sumando se toca para ver de dónde sale, y encima, en
 * una frase, qué quiere decir el resultado.
 */
@Composable
private fun ComoSaleElAhorro(d: DesgloseDelMes, vista: Vista, alVerCifra: (CifraDelMes) -> Unit) {
    val t = d.totales
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
        FraseDeCifra(
            fraseAhorro(d.mes, t.ingresos, t.ahorro),
            notas = if (vista == Vista.CONJUNTA) listOf(stringResource(R.string.movimientos_cifra_ahorro_conjunta)) else emptyList(),
        )
        Seccion(stringResource(R.string.movimientos_cifra_como_sale), Modifier.padding(top = Espacio.m)) {
            FilaLibro(
                stringResource(R.string.movimientos_ingresos),
                "+" + t.ingresos.formatear(),
                accion = stringResource(R.string.movimientos_cifra_abrir_ingresos),
                alTocar = { alVerCifra(CifraDelMes.INGRESOS) },
            )
            FilaLibro(
                stringResource(R.string.movimientos_gastos),
                conSigno(-t.gastos),
                accion = stringResource(R.string.movimientos_cifra_abrir_gastos),
                alTocar = { alVerCifra(CifraDelMes.GASTOS) },
            )
            FilaLibro(stringResource(R.string.movimientos_ahorro), conSigno(t.ahorro), total = true)
        }
    }
}

/**
 * Lo que mueve dinero sin ser ingreso ni gasto: lo invertido, los traspasos y lo que vuelve de la cartera. No baja el
 * ahorro; lo invertido sale de él, y su fila dice de qué cuenta y cuántas compras (decidido por el dueño el 25 de
 * octubre de 2026: el título decía «No cuenta en el ahorro» y parecía que lo invertido no era ahorro).
 */
@Composable
private fun NoEsGasto(datos: CifraEnVista, alVerCifra: (CifraDelMes) -> Unit) {
    val d = datos.desglose
    Seccion(stringResource(R.string.movimientos_cifra_no_cuenta), subtitulo = stringResource(R.string.movimientos_cifra_no_cuenta_ayuda)) {
        if (d.invertido.isNotEmpty()) {
            FilaLibro(
                stringResource(R.string.movimientos_invertido),
                d.totales.invertido.formatear(),
                detalle = stringResource(R.string.movimientos_cifra_invertido_detalle, deDondeSaleLoInvertido(d.invertido, datos.cuentasPorId)),
                apagado = true,
                accion = stringResource(R.string.movimientos_cifra_abrir_invertido),
                alTocar = { alVerCifra(CifraDelMes.INVERTIDO) },
            )
        }
        if (d.vuelveDeLaCartera.isNotEmpty()) {
            FilaLibro(
                stringResource(R.string.movimientos_cifra_vuelve),
                "+" + d.vuelto.formatear(),
                detalle = stringResource(R.string.movimientos_cifra_vuelve_corto),
                apagado = true,
                accion = stringResource(R.string.movimientos_cifra_abrir_invertido),
                alTocar = { alVerCifra(CifraDelMes.INVERTIDO) },
            )
        }
        if (d.traspasos.isNotEmpty()) {
            FilaLibro(
                stringResource(R.string.movimientos_cifra_traspasos),
                null,
                detalle = stringResource(R.string.movimientos_cifra_traspasos_detalle, "+" + d.traspasosEntran.formatear(), conSigno(-d.traspasosSalen)),
                accion = stringResource(R.string.movimientos_cifra_abrir_traspasos),
                alTocar = { alVerCifra(CifraDelMes.TRASPASOS) },
            )
        }
    }
}

/** De qué cuenta sale lo invertido (o de cuántas) y cuántas compras son: «Trade Republic de Ana · 4 compras». */
@Composable
private fun deDondeSaleLoInvertido(invertido: List<Movimiento>, cuentas: Map<String, Cuenta>): String {
    val deCuentas = invertido.map { it.cuentaId }.distinct()
    val origen = deCuentas.singleOrNull()?.let { id -> cuentas[id]?.let(::nombreCuenta) }
        ?: pluralStringResource(R.plurals.movimientos_cifra_de_cuentas, deCuentas.size, deCuentas.size)
    return origen + " · " + pluralStringResource(R.plurals.movimientos_cifra_compras, invertido.size, invertido.size)
}

@Composable
private fun InvertidoPorCuenta(datos: CifraEnVista) {
    Seccion(stringResource(R.string.movimientos_cifra_por_cuenta)) {
        datos.porCuenta.forEach { parte ->
            val cuenta: Cuenta? = datos.cuentasPorId[parte.clave]
            FilaLibro(
                cuenta?.let(::nombreCuenta) ?: parte.clave,
                parte.importe.formatear(),
                detalle = listOfNotNull(cuenta?.banco, pluralStringResource(R.plurals.movimientos_cantidad, parte.movimientos, parte.movimientos)).joinToString(" · "),
            )
        }
    }
}

@Composable
private fun InvertidoPorEtf(datos: CifraEnVista) {
    Seccion(stringResource(R.string.movimientos_cifra_por_etf)) {
        datos.porEtf.forEach { parte ->
            val isin = parte.clave
            FilaLibro(
                if (isin == null) stringResource(R.string.movimientos_cifra_sin_etf) else datos.nombresEtf[isin] ?: isin,
                parte.importe.formatear(),
                detalle = listOfNotNull(
                    isin?.takeIf { datos.nombresEtf.containsKey(it) },
                    pluralStringResource(R.plurals.movimientos_cantidad, parte.movimientos, parte.movimientos),
                ).joinToString(" · "),
            )
        }
    }
}

/** El nombre de la pantalla de cada cifra. */
@Composable
internal fun tituloDe(cifra: CifraDelMes): String = stringResource(
    when (cifra) {
        CifraDelMes.INGRESOS -> R.string.movimientos_ingresos
        CifraDelMes.GASTOS -> R.string.movimientos_gastos
        CifraDelMes.AHORRO -> R.string.movimientos_ahorro
        CifraDelMes.INVERTIDO -> R.string.movimientos_invertido
        CifraDelMes.TRASPASOS -> R.string.movimientos_cifra_traspasos
    },
)

/** Lo que dice a un lector de pantalla tocar una cifra. */
@Composable
internal fun accionDe(cifra: CifraDelMes): String = stringResource(
    when (cifra) {
        CifraDelMes.INGRESOS -> R.string.movimientos_cifra_abrir_ingresos
        CifraDelMes.GASTOS -> R.string.movimientos_cifra_abrir_gastos
        CifraDelMes.AHORRO -> R.string.movimientos_cifra_abrir_ahorro
        CifraDelMes.INVERTIDO -> R.string.movimientos_cifra_abrir_invertido
        CifraDelMes.TRASPASOS -> R.string.movimientos_cifra_abrir_traspasos
    },
)

/**
 * El ahorro en una frase sin jerga: lo que ha quedado de lo que ha entrado, o cuánto ha salido de más. El tanto por ciento
 * solo si dice algo (con muy pocos ingresos se dispara).
 */
@Composable
internal fun fraseAhorro(mes: YearMonth, ingresos: Dinero, ahorro: Dinero): String {
    val cuando = mesEnFrase(mes)
    val tasa = Meses.tasaAhorro(ingresos, ahorro)?.takeIf { it.abs() <= BigDecimal(100) }
    return when {
        ahorro.esNegativo -> stringResource(R.string.movimientos_cifra_ahorro_negativo, cuando, (-ahorro).formatear())
        ahorro.centimos > 0 && tasa != null -> stringResource(R.string.movimientos_cifra_ahorro_positivo, cuando, ahorro.formatear(), Formato.porcentaje(tasa))
        ahorro.centimos > 0 -> stringResource(R.string.movimientos_cifra_ahorro_positivo_sin_tasa, cuando, ahorro.formatear())
        else -> stringResource(R.string.movimientos_cifra_ahorro_cero, cuando)
    }
}

private fun Dinero.siHay(): Dinero? = takeIf { it.centimos != 0L }
