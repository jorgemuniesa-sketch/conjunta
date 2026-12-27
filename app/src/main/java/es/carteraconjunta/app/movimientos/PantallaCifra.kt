package es.carteraconjunta.app.movimientos

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * De dónde sale una cifra del mes: a donde llevan las cifras de «Este mes» de Inicio, las del resumen del análisis y
 * los destacados de gasto. Arriba la cifra, grande, y lo que hay que saber de ella; después sus partes (por categoría,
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
        val nombreVista = nombresVista { app.preferencias.nombre(it) }.getValue(vista)
        // El ahorro negativo antes de cobrar va en tinta, como en «Este mes» de Inicio.
        val antesDeCobrar = cifra == CifraDelMes.AHORRO && ahorroAntesDeCobrar(app, vista, datos?.desglose?.totales)

        Column(modifier.fillMaxSize().padding(top = Espacio.s)) {
            BotonVolver(volverA, alVolver, Modifier.padding(horizontal = Espacio.margen))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.s, bottom = Espacio.xl),
                verticalArrangement = Arrangement.spacedBy(Espacio.l),
            ) {
                item(key = "cabecera") {
                    CabeceraDeLista(titulo, stringResource(R.string.movimientos_filtrados_periodo, nombreMes(mes), nombreVista)) {
                        IconoCirculo(iconoDe(cifra), if (antesDeCobrar) MaterialTheme.colorScheme.onSurface else colorDe(cifra, datos?.desglose), tamano = 48.dp)
                    }
                }
                if (datos == null) {
                    item(key = "cargando") { Cargando() }
                } else {
                    contenidoDe(datos, antesDeCobrar, alVerCifra, alVerCategoria, alTocar)
                }
            }
        }
    }
}

/** Lo de debajo de la cabecera, según la cifra. */
private fun LazyListScope.contenidoDe(
    datos: CifraEnVista,
    antesDeCobrar: Boolean,
    alVerCifra: (CifraDelMes) -> Unit,
    alVerCategoria: (Categoria) -> Unit,
    alTocar: (Movimiento) -> Unit,
) {
    val d = datos.desglose
    val t = d.totales
    when (datos.cifra) {
        CifraDelMes.INGRESOS -> {
            item(key = "total") {
                TotalCifra(
                    datos.cantidad,
                    "+" + t.ingresos.formatear(),
                    MaterialTheme.colorScheme.onSurface,
                    listOfNotNull(
                        d.devueltoComoIngreso.siHay()?.let { stringResource(R.string.movimientos_cifra_incluye_devuelto, it.formatear()) },
                        stringResource(R.string.movimientos_cifra_ayuda_ingresos),
                    ),
                )
            }
            item(key = "categorias") {
                RepartoPorCategoria(
                    titulo = stringResource(R.string.movimientos_cifra_ingresos_por_categoria),
                    tituloCentro = stringResource(R.string.movimientos_ingresos),
                    total = t.ingresos,
                    porCategoria = t.ingresosPorCategoria,
                    alAbrir = alVerCategoria,
                    maximo = Categoria.entries.size,
                )
            }
            listaDeDias(datos, datos.porDia, R.string.movimientos_cifra_los_movimientos, alTocar)
        }
        CifraDelMes.GASTOS -> {
            item(key = "total") {
                TotalCifra(
                    datos.cantidad,
                    conSigno(-t.gastos),
                    MaterialTheme.colorScheme.onSurface,
                    listOfNotNull(
                        d.devueltoDeGastos.siHay()?.let { stringResource(R.string.movimientos_cifra_devuelto_restado, it.formatear()) },
                        d.devueltoComoIngreso.siHay()?.let { stringResource(R.string.movimientos_cifra_devuelto_a_ingresos, it.formatear()) },
                        stringResource(R.string.movimientos_cifra_ayuda_gastos),
                    ),
                )
            }
            item(key = "categorias") {
                RepartoPorCategoria(
                    titulo = stringResource(R.string.movimientos_gastos_por_categoria),
                    tituloCentro = stringResource(R.string.movimientos_gastos),
                    total = t.gastos,
                    porCategoria = t.gastosPorCategoria,
                    alAbrir = alVerCategoria,
                    maximo = Categoria.entries.size,
                    bizumSinGasto = t.bizumSinGasto,
                )
            }
            listaDeDias(datos, datos.porDia, R.string.movimientos_cifra_los_movimientos, alTocar)
        }
        CifraDelMes.AHORRO -> {
            item(key = "como-sale") { ComoSaleElAhorro(d, antesDeCobrar, alVerCifra) }
            if (d.invertido.isNotEmpty() || d.traspasos.isNotEmpty() || d.vuelveDeLaCartera.isNotEmpty()) {
                item(key = "no-cuenta") { NoEsGasto(datos, alVerCifra) }
            }
            listaDeDias(datos, datos.porDia, R.string.movimientos_cifra_que_cuentan, alTocar)
        }
        CifraDelMes.INVERTIDO -> {
            item(key = "total") {
                // En tinta, como los traspasos y la baldosa de «Este mes»: el dinero solo cambia de sitio. Antes iba en el
                // azul de las series, un color que en el resto de la app no dice «invertido».
                TotalCifra(
                    datos.cantidad,
                    t.invertido.formatear(),
                    MaterialTheme.colorScheme.onSurface,
                    listOf(stringResource(R.string.movimientos_cifra_ayuda_invertido)),
                )
            }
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
                    DiaDeMovimientos(fecha, movimientos, datos.cuentasPorId, datos.anotaciones, alTocar)
                }
            }
        }
        CifraDelMes.TRASPASOS -> {
            item(key = "total") {
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                    Text(
                        pluralStringResource(R.plurals.movimientos_cantidad, datos.cantidad, datos.cantidad),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Lo que entra y lo que sale, sin color: el dinero solo cambia de cuenta.
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        CifraNeutra(stringResource(R.string.movimientos_cifra_entran), "+" + d.traspasosEntran.formatear(), Modifier.weight(1f).fillMaxHeight())
                        CifraNeutra(stringResource(R.string.movimientos_cifra_salen), conSigno(-d.traspasosSalen), Modifier.weight(1f).fillMaxHeight())
                    }
                    TextoSuave(stringResource(R.string.movimientos_cifra_ayuda_traspasos))
                }
            }
            listaDeDias(datos, datos.porDia, R.string.movimientos_cifra_los_movimientos, alTocar)
        }
    }
}

/** Los movimientos por días, con su título; si no hay ninguno, lo dice. */
private fun LazyListScope.listaDeDias(
    datos: CifraEnVista,
    porDia: List<Pair<LocalDate, List<Movimiento>>>,
    titulo: Int,
    alTocar: (Movimiento) -> Unit,
) {
    if (porDia.isEmpty()) {
        item(key = "vacio") { TextoSuave(stringResource(R.string.movimientos_cifra_vacio)) }
        return
    }
    item(key = "titulo-lista") { TituloBloque(stringResource(titulo)) }
    items(porDia, key = { it.first.toString() }, contentType = { "dia" }) { (fecha, movimientos) ->
        DiaDeMovimientos(fecha, movimientos, datos.cuentasPorId, datos.anotaciones, alTocar)
    }
}

/** Una de las dos cifras de los traspasos, en su baldosa sobre el lienzo, sin color: el dinero solo cambia de cuenta. */
@Composable
private fun CifraNeutra(etiqueta: String, valor: String, modifier: Modifier) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(colorTarjeta())
            .border(1.dp, Conjunta.colores.trazo, MaterialTheme.shapes.medium)
            .padding(horizontal = Espacio.l, vertical = 14.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoImporte(valor, estilo = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** La cifra, grande y sola sobre el lienzo, con cuántos movimientos la componen y lo que hay que saber de ella. */
@Composable
private fun TotalCifra(cantidad: Int, valor: String, color: Color, notas: List<String>) {
    CifraProtagonista(pluralStringResource(R.plurals.movimientos_cantidad, cantidad, cantidad), valor, color) {
        notas.forEach { TextoSuave(it) }
    }
}

/**
 * Ingresos menos gastos, igual a ahorro: cada sumando se toca para ver de dónde sale, y debajo, en una frase, qué
 * quiere decir el resultado.
 */
@Composable
private fun ComoSaleElAhorro(d: DesgloseDelMes, antesDeCobrar: Boolean, alVerCifra: (CifraDelMes) -> Unit) {
    val t = d.totales
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(stringResource(R.string.movimientos_cifra_como_sale))
        FilaParte(
            R.drawable.ic_flecha_subida,
            MaterialTheme.colorScheme.onSurface,
            stringResource(R.string.movimientos_ingresos),
            null,
            "+" + t.ingresos.formatear(),
            MaterialTheme.colorScheme.onSurface,
            stringResource(R.string.movimientos_cifra_abrir_ingresos),
        ) { alVerCifra(CifraDelMes.INGRESOS) }
        FilaParte(
            R.drawable.ic_flecha_bajada,
            MaterialTheme.colorScheme.onSurface,
            stringResource(R.string.movimientos_gastos),
            null,
            conSigno(-t.gastos),
            MaterialTheme.colorScheme.onSurface,
            stringResource(R.string.movimientos_cifra_abrir_gastos),
        ) { alVerCifra(CifraDelMes.GASTOS) }
        Separador(Modifier.padding(vertical = Espacio.xs))
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.movimientos_ahorro), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextoImporte(
                conSigno(t.ahorro),
                estilo = MaterialTheme.typography.headlineSmall,
                color = if (antesDeCobrar) MaterialTheme.colorScheme.onSurface else colorAhorro(t.ahorro),
            )
        }
        TextoSuave(fraseAhorro(t.ingresos, t.ahorro))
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
    val neutro = MaterialTheme.colorScheme.onSurfaceVariant
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(stringResource(R.string.movimientos_cifra_no_cuenta))
        TextoSuave(stringResource(R.string.movimientos_cifra_no_cuenta_ayuda))
        if (d.invertido.isNotEmpty()) {
            FilaParte(
                R.drawable.ic_cat_inversion,
                Conjunta.colores.neutro,
                stringResource(R.string.movimientos_invertido),
                stringResource(R.string.movimientos_cifra_invertido_detalle, deDondeSaleLoInvertido(d.invertido, datos.cuentasPorId)),
                d.totales.invertido.formatear(),
                neutro,
                stringResource(R.string.movimientos_cifra_abrir_invertido),
            ) { alVerCifra(CifraDelMes.INVERTIDO) }
        }
        if (d.vuelveDeLaCartera.isNotEmpty()) {
            FilaParte(
                R.drawable.ic_cat_inversion,
                Conjunta.colores.neutro,
                stringResource(R.string.movimientos_cifra_vuelve),
                stringResource(R.string.movimientos_cifra_vuelve_corto),
                "+" + d.vuelto.formatear(),
                neutro,
                stringResource(R.string.movimientos_cifra_abrir_invertido),
            ) { alVerCifra(CifraDelMes.INVERTIDO) }
        }
        if (d.traspasos.isNotEmpty()) {
            FilaParte(
                R.drawable.ic_cat_traspaso,
                neutro,
                stringResource(R.string.movimientos_cifra_traspasos),
                stringResource(R.string.movimientos_cifra_traspasos_detalle, "+" + d.traspasosEntran.formatear(), conSigno(-d.traspasosSalen)),
                null,
                neutro,
                stringResource(R.string.movimientos_cifra_abrir_traspasos),
            ) { alVerCifra(CifraDelMes.TRASPASOS) }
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
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(stringResource(R.string.movimientos_cifra_por_cuenta))
        datos.porCuenta.forEach { parte ->
            val cuenta: Cuenta? = datos.cuentasPorId[parte.clave]
            FilaParte(
                R.drawable.ic_cuentas,
                Conjunta.colores.neutro,
                cuenta?.let(::nombreCuenta) ?: parte.clave,
                listOfNotNull(cuenta?.banco, pluralStringResource(R.plurals.movimientos_cantidad, parte.movimientos, parte.movimientos)).joinToString(" · "),
                parte.importe.formatear(),
                MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun InvertidoPorEtf(datos: CifraEnVista) {
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(stringResource(R.string.movimientos_cifra_por_etf))
        datos.porEtf.forEach { parte ->
            val isin = parte.clave
            FilaParte(
                R.drawable.ic_cartera,
                if (isin == null) MaterialTheme.colorScheme.onSurfaceVariant else Conjunta.colores.neutro,
                if (isin == null) stringResource(R.string.movimientos_cifra_sin_etf) else datos.nombresEtf[isin] ?: isin,
                listOfNotNull(
                    isin?.takeIf { datos.nombresEtf.containsKey(it) },
                    pluralStringResource(R.plurals.movimientos_cantidad, parte.movimientos, parte.movimientos),
                ).joinToString(" · "),
                parte.importe.formatear(),
                MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * Una parte de una cifra: icono, nombre, una línea pequeña y su importe. Con [alTocar] se toca entera (con su
 * [etiquetaAccion] para los lectores de pantalla) y lleva un chevron; mide al menos 48 dp de alto.
 */
@Composable
private fun FilaParte(
    @DrawableRes icono: Int,
    colorIcono: Color,
    nombre: String,
    detalle: String?,
    importe: String?,
    colorImporte: Color,
    etiquetaAccion: String? = null,
    alTocar: (() -> Unit)? = null,
) {
    val base = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
    val tocable = if (alTocar == null) base else base.clickable(onClickLabel = etiquetaAccion, role = Role.Button, onClick = alTocar)
    Row(
        tocable.heightIn(min = 56.dp).padding(vertical = Espacio.xs).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(icono, colorIcono, tamano = 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nombre, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!detalle.isNullOrBlank()) {
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (importe != null) Text(importe, style = MaterialTheme.typography.titleSmall, color = colorImporte)
        if (alTocar != null) {
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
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

@DrawableRes
private fun iconoDe(cifra: CifraDelMes): Int = when (cifra) {
    CifraDelMes.INGRESOS -> R.drawable.ic_flecha_subida
    CifraDelMes.GASTOS -> R.drawable.ic_flecha_bajada
    CifraDelMes.AHORRO -> R.drawable.ic_cat_efectivo
    CifraDelMes.INVERTIDO -> R.drawable.ic_cat_inversion
    CifraDelMes.TRASPASOS -> R.drawable.ic_cat_traspaso
}

@Composable
private fun colorDe(cifra: CifraDelMes, d: DesgloseDelMes?): Color = when (cifra) {
    CifraDelMes.INGRESOS -> MaterialTheme.colorScheme.onSurface
    CifraDelMes.GASTOS -> MaterialTheme.colorScheme.onSurface
    CifraDelMes.AHORRO -> colorAhorro(d?.totales?.ahorro ?: Dinero.CERO)
    CifraDelMes.INVERTIDO -> Conjunta.colores.neutro
    CifraDelMes.TRASPASOS -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** El ahorro también va en tinta, con su signo. */
@Composable
internal fun colorAhorro(@Suppress("UNUSED_PARAMETER") ahorro: Dinero): Color = MaterialTheme.colorScheme.onSurface

/**
 * Qué quiere decir el ahorro, en una frase sin jerga: lo que ha quedado de lo que ha entrado, o cuánto ha salido de más.
 * El tanto por ciento solo si dice algo (con muy pocos ingresos se dispara).
 */
@Composable
internal fun fraseAhorro(ingresos: Dinero, ahorro: Dinero): String {
    val tasa = Meses.tasaAhorro(ingresos, ahorro)?.takeIf { it.abs() <= BigDecimal(100) }
    return when {
        ahorro.esNegativo -> stringResource(R.string.movimientos_cifra_ahorro_negativo, (-ahorro).formatear())
        ahorro.centimos > 0 && tasa != null -> stringResource(R.string.movimientos_cifra_ahorro_positivo, Formato.porcentaje(tasa))
        ahorro.centimos > 0 -> stringResource(R.string.movimientos_cifra_ahorro_positivo_sin_tasa, ahorro.formatear())
        else -> stringResource(R.string.movimientos_cifra_ahorro_cero)
    }
}

private fun Dinero.siHay(): Dinero? = takeIf { it.centimos != 0L }
