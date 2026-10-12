package es.carteraconjunta.app.bancos

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.PersonalizarAlFinal
import es.carteraconjunta.app.ui.recordarDisposicion
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.GraficoLineas
import es.carteraconjunta.app.ui.graficos.Linea
import es.carteraconjunta.app.ui.graficos.Variacion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.SaldoDia
import es.carteraconjunta.core.banco.CuadreCuenta
import es.carteraconjunta.core.banco.CuadreSaldo
import es.carteraconjunta.core.banco.SaldoReconstruido
import es.carteraconjunta.core.banco.SerieSaldo
import es.carteraconjunta.core.categorias.Concepto
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import es.carteraconjunta.core.pantallas.SeccionCuenta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * La pantalla de una cuenta: su saldo y cómo ha ido en los últimos 90 días, lo que ha entrado y salido este mes, sus
 * últimos movimientos, el estado de su conexión con el banco y sus ajustes (alias y titular). [volverA] es el nombre
 * de la pantalla a la que se vuelve. Cada persona elige en su móvil qué apartados salen y en qué orden
 * ([SeccionCuenta]). [enCurso] es lo que se está haciendo ahora con los bancos, si se hace algo, y
 * [puedeLeer] es false mientras hay una lectura en marcha o esperando red (la de todas o la de esta cuenta sola), y
 * [avisoLectura] dice cómo fue *Leer ahora* si no fue bien. Debajo del saldo, si el saldo del banco y los movimientos
 * guardados no cuadran, un aviso con la diferencia y entre qué días. [aMedias] es el banco de la conexión
 * empezada en este móvil que aún no ha vuelto del navegador, si la hay: al reconectar se vuelve aquí, y aquí se ofrece
 * pegar la dirección de vuelta.
 */
@Composable
internal fun PantallaCuenta(
    app: AppConjunta,
    cuenta: CuentaE,
    volverA: String,
    alVolver: () -> Unit,
    enCurso: EnCurso?,
    puedeLeer: Boolean,
    aMedias: String?,
    alPegarVuelta: () -> Unit,
    alDescartarAMedias: () -> Unit,
    alLeerAhora: () -> Unit,
    avisoLectura: AvisoLectura?,
    alReconectar: () -> Unit,
    alEditarAlias: () -> Unit,
    alCambiarTitular: (Titular) -> Unit,
    alCambiarSoloInversion: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = alVolver)
    val repo = app.bancos.repo
    val calculo = LocalCalculo.current
    val hoy = remember { AppConjunta.hoyMadridFecha() }
    val ahora = ahoraVivo()
    val saldo = saldoDe(cuenta)
    val fechaSaldo = fechaSaldoDe(cuenta)
    // Qué apartados salen y en qué orden: lo elige cada persona en su móvil. Lo que no sale no se calcula.
    val disposicion = recordarDisposicion(app, PantallaPersonalizable.CUENTA)
    val conDetalle = disposicion.estaVisible(SeccionCuenta.SALDO) || disposicion.estaVisible(SeccionCuenta.MES)
    val conUltimos = disposicion.estaVisible(SeccionCuenta.MOVIMIENTOS)
    // El saldo de cada día y las cifras del mes se calculan fuera del hilo de la pantalla; null mientras llegan.
    val flujoDetalle = remember<Flow<DetalleCuenta?>>(repo, cuenta.id, saldo, fechaSaldo, hoy, calculo, conDetalle) {
        if (conDetalle) detalleDeCuenta(repo, cuenta.id, saldo, fechaSaldo, hoy).flowOn(calculo) else flowOf(null)
    }
    val detalle by flujoDetalle.collectAsStateWithLifecycle(null)
    var cuantos by rememberSaveable(cuenta.id) { mutableIntStateOf(MOVIMIENTOS_POR_PAGINA) }
    // Al pedir más se sigue viendo lo que había hasta que llegan.
    val flujoUltimos = remember<Flow<UltimosMovimientos?>>(repo, cuenta.id, cuantos, calculo, conUltimos) {
        if (conUltimos) ultimosDeCuenta(repo, cuenta.id, cuantos).flowOn(calculo) else flowOf(null)
    }
    val ultimos by flujoUltimos.collectAsStateWithLifecycle(null)
    val aviso = FormatoCuentas.aviso(cuenta, ahora)
    // Si el saldo del banco y los movimientos guardados no cuadran (ver CuadreSaldo); null mientras se calcula.
    val flujoCuadre = remember(repo, cuenta.id, calculo) { repo.saldosLeidos(cuenta.id).map(CuadreSaldo::comprobar).flowOn(calculo) }
    val cuadre by flujoCuadre.collectAsStateWithLifecycle(null)
    val nombre = app.preferencias::nombre
    // En Trade Republic, cuántos movimientos siguen sin concepto y, si toca, la propuesta de leer sus notificaciones.
    val sinConcepto = es.carteraconjunta.app.notificaciones.recordarSinConcepto(app, cuenta)

    Column(modifier.fillMaxSize()) {
        BotonVolver(volverA, alVolver, Modifier.padding(horizontal = Espacio.l))
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = Espacio.l, end = Espacio.l, bottom = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            item(key = "cabecera") { CabeceraCuenta(cuenta, nombre) }
            if (aMedias != null) item(key = "a-medias") { ConexionAMedias(aMedias, alPegarVuelta, alDescartarAMedias) }
            if (aviso != null) item(key = "aviso") { AvisoRenovar(aviso, alReconectar) }
            if (sinConcepto != null) item(key = "sin-concepto") { es.carteraconjunta.app.notificaciones.AvisoSinConcepto(app, sinConcepto) }
            // Sus apartados, en el orden elegido; el nombre y los avisos de la conexión van siempre arriba.
            disposicion.visibles.forEach { seccion ->
                when (seccion) {
                    SeccionCuenta.SALDO -> item(key = "saldo") {
                        TarjetaSaldo(cuenta, detalle?.serie, ahora, enCurso, puedeLeer, alLeerAhora, avisoLectura, cuadre as? CuadreCuenta.Descuadre)
                    }
                    SeccionCuenta.MES -> item(key = "mes") { TarjetaMes(detalle) }
                    SeccionCuenta.MOVIMIENTOS -> {
                        item(key = "movimientos") {
                            CabeceraSeccion(stringResource(R.string.bancos_cuenta_movimientos), Modifier.padding(top = Espacio.s), icono = R.drawable.ic_movimientos)
                        }
                        val movimientos = ultimos
                        when {
                            movimientos == null -> item(key = "cargando") { Cargando() }
                            movimientos.cantidad == 0 -> item(key = "sin-movimientos") {
                                Text(
                                    stringResource(R.string.bancos_cuenta_sin_movimientos),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            else -> items(movimientos.porDia, key = { "dia-" + it.first }) { (fecha, delDia) -> DiaDeMovimientos(fecha, delDia, hoy) }
                        }
                        if (movimientos?.hayMas == true) {
                            item(key = "ver-mas") {
                                OutlinedButton(onClick = { cuantos += MOVIMIENTOS_POR_PAGINA }, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.bancos_cuenta_ver_mas))
                                }
                            }
                        }
                    }
                    SeccionCuenta.CONEXION -> item(key = "conexion") { TarjetaConexion(cuenta, ahora, nombre, Modifier.padding(top = Espacio.s)) }
                    SeccionCuenta.AJUSTES -> item(key = "ajustes") { TarjetaAjustes(cuenta, nombre, alEditarAlias, alCambiarTitular, alCambiarSoloInversion) }
                }
            }
            item(key = "personalizar") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PersonalizarAlFinal(app, PantallaPersonalizable.CUENTA, texto = stringResource(R.string.personalizar_esta_pantalla))
                }
            }
        }
    }
}

/** El icono, el nombre o alias y, debajo, el banco con las últimas cifras y de quién es. */
@Composable
private fun CabeceraCuenta(cuenta: CuentaE, nombre: (Persona) -> String) {
    val titular = Titular.entries.firstOrNull { it.id == cuenta.owner }?.let { nombreTitular(it, nombre) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        IconoCuenta(cuenta, tamano = 48.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                FormatoCuentas.nombre(cuenta),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                listOfNotNull(bancoYCifras(cuenta), titular).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Arriba del todo cuando toca renovar el permiso o la lectura falla: qué pasa, y el botón que lo arregla. */
@Composable
private fun AvisoRenovar(aviso: AvisoCuenta, alReconectar: () -> Unit) {
    val color = MaterialTheme.colorScheme.error
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(color.copy(alpha = if (esOscuro()) 0.16f else 0.08f))
            .padding(Espacio.l),
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Icon(painterResource(R.drawable.ic_error_circulo), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Text(textoAviso(aviso), style = MaterialTheme.typography.titleSmall, color = color, modifier = Modifier.semantics { heading() })
        }
        Text(
            stringResource(
                when (aviso) {
                    is AvisoCuenta.PorCaducar -> R.string.bancos_aviso_por_caducar_texto
                    AvisoCuenta.Caducada -> R.string.bancos_aviso_caducada_texto
                    AvisoCuenta.Error -> R.string.bancos_estado_error
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = alReconectar, modifier = Modifier.padding(top = Espacio.xs)) {
            Icon(painterResource(R.drawable.ic_refrescar), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.bancos_reconectar), Modifier.padding(start = Espacio.s))
        }
    }
}

/**
 * El saldo, grande, con su fecha, y debajo cómo ha ido en los últimos 90 días. Tocar el gráfico enseña el saldo de ese
 * día. Arriba, cuándo se leyó la cuenta por última vez y el botón para leerla ahora. [serie] es null mientras se calcula.
 */
@Composable
private fun TarjetaSaldo(
    cuenta: CuentaE,
    serie: SerieSaldo?,
    ahora: Long,
    enCurso: EnCurso?,
    puedeLeer: Boolean,
    alLeerAhora: () -> Unit,
    avisoLectura: AvisoLectura?,
    descuadre: CuadreCuenta.Descuadre?,
) {
    val saldo = saldoDe(cuenta)
    val fechaSaldo = fechaSaldoDe(cuenta)
    val ocultos = LocalImportesOcultos.current
    val dias = serie?.dias.orEmpty()
    var seleccion by remember(dias) { mutableStateOf<Int?>(null) }
    val elegido = seleccion?.let(dias::getOrNull)

    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.bancos_cuenta_saldo),
            icono = R.drawable.ic_cuentas,
            subtitulo = cuenta.lastSync?.let { stringResource(R.string.bancos_cuenta_leida, FormatoCuentas.hace(it, ahora)) }
                ?: stringResource(R.string.bancos_nunca_leida),
            accion = {
                TextButton(onClick = alLeerAhora, enabled = puedeLeer) {
                    Icon(painterResource(R.drawable.ic_refrescar), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.bancos_cuenta_leer_ahora), Modifier.padding(start = Espacio.s))
                }
            },
        )
        if (saldo == null) {
            Text(stringResource(R.string.bancos_sin_saldo), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LineaEnCurso(enCurso)
            avisoLectura?.let { LineaAvisoLectura(it) }
            return@Tarjeta
        }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Text(
                when {
                    elegido != null -> Formato.fecha(elegido.fecha)
                    fechaSaldo != null -> stringResource(R.string.bancos_cuenta_ultimo_saldo_el, Formato.fecha(fechaSaldo))
                    else -> stringResource(R.string.bancos_cuenta_ultimo_saldo)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                (elegido?.saldo ?: saldo).enPantalla(),
                style = MaterialTheme.typography.displaySmall,
                color = if ((elegido?.saldo ?: saldo).esNegativo) Conjunta.colores.negativo else Color.Unspecified,
            )
            if (dias.size >= 2 && !ocultos) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                    verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val v = Variacion.de(dias.first().saldo, (elegido ?: dias.last()).saldo)
                    ChipVariacion(v.importe, v.porcentaje)
                    Text(
                        stringResource(R.string.bancos_cuenta_desde, Formato.fecha(dias.first().fecha)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        LineaEnCurso(enCurso)
        avisoLectura?.let { LineaAvisoLectura(it) }
        when {
            // Mientras se calcula no se dice que no hay datos: todavía no se sabe.
            serie == null -> Cargando()
            // Con los importes ocultos el gráfico los enseñaría en su eje: no se pinta.
            ocultos -> Unit
            dias.size < 2 -> Text(
                stringResource(R.string.bancos_cuenta_sin_grafico),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> GraficoSaldo(FormatoCuentas.nombre(cuenta), serie, seleccion) { seleccion = if (seleccion == it) null else it }
        }
        descuadre?.let { AvisoDescuadre(it) }
    }
}

/**
 * El saldo del banco y los movimientos guardados no cuadran: falta o sobra algún movimiento entre dos lecturas. En
 * ámbar y pequeño, debajo del gráfico: no es un error de la app, pero el saldo de cada día y los totales pueden no ser
 * los de verdad.
 */
@Composable
private fun AvisoDescuadre(d: CuadreCuenta.Descuadre) {
    val color = Conjunta.colores.estimado
    val importe = Dinero(kotlin.math.abs(d.diferencia.centimos)).enPantalla()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(Conjunta.colores.estimadoSuave)
            .padding(Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.bancos_cuadre_titulo), style = MaterialTheme.typography.labelLarge, color = color)
        }
        Text(
            stringResource(
                if (d.diferencia.centimos > 0) R.string.bancos_cuadre_falta_ingreso else R.string.bancos_cuadre_falta_gasto,
                Formato.fechaCorta(d.desde), Formato.fechaCorta(d.hasta), importe,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GraficoSaldo(nombre: String, serie: SerieSaldo, seleccion: Int?, alSeleccionar: (Int) -> Unit) {
    val dias = serie.dias
    val color = MaterialTheme.colorScheme.primary
    val etiqueta = stringResource(R.string.bancos_cuenta_saldo)
    val fechas = remember(dias) { dias.map(SaldoDia::fecha) }
    val lineas = remember(dias, color, etiqueta) { listOf(Linea(etiqueta, dias.map { it.saldo.centimos }, color)) }
    val saldos = dias.map(SaldoDia::saldo)
    GraficoLineas(
        fechas = fechas,
        lineas = lineas,
        seleccion = seleccion,
        alSeleccionar = alSeleccionar,
        descripcion = stringResource(
            R.string.bancos_cuenta_grafico_resumen,
            nombre,
            saldos.first().formatear(), Formato.fecha(dias.first().fecha),
            saldos.last().formatear(), Formato.fecha(dias.last().fecha),
            saldos.max().formatear(), saldos.min().formatear(),
        ),
        altura = 180.dp,
    )
    Row(Modifier.fillMaxWidth()) {
        Text(Formato.fecha(dias.first().fecha), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Formato.fecha(dias.last().fecha), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // El eje solo da importes redondos: el saldo más bajo y el más alto del periodo, con su día, van debajo.
    val minimo = dias.minBy { it.saldo }
    val maximo = dias.maxBy { it.saldo }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
        Extremo(stringResource(R.string.bancos_cuenta_minimo), minimo, Modifier.weight(1f))
        Extremo(stringResource(R.string.bancos_cuenta_maximo), maximo, Modifier.weight(1f))
    }
    Text(
        if (serie.completa) {
            pluralStringResource(R.plurals.bancos_cuenta_grafico_nota, SaldoReconstruido.DIAS, SaldoReconstruido.DIAS)
        } else {
            stringResource(R.string.bancos_cuenta_grafico_nota_corto)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** El saldo más bajo o el más alto del periodo, con el día en que fue. */
@Composable
private fun Extremo(etiqueta: String, dia: SaldoDia, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(dia.saldo.formatear(), style = MaterialTheme.typography.titleSmall)
        Text(Formato.fechaCorta(dia.fecha), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Cómo fue *Leer ahora*, si no fue bien o no se lee en este móvil: en rojo un fallo, en gris lo demás. */
@Composable
private fun LineaAvisoLectura(aviso: AvisoLectura) {
    val color = if (aviso.ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Icon(
            painterResource(if (aviso.ok) R.drawable.ic_info else R.drawable.ic_error_circulo),
            contentDescription = null,
            tint = color,
            modifier = Modifier.padding(top = 1.dp).size(16.dp),
        )
        Text(
            if (aviso.ok) {
                aviso.texto.replaceFirstChar(Char::uppercaseChar) + "."
            } else {
                stringResource(R.string.bancos_cuenta_no_leida, aviso.texto.replaceFirstChar(Char::lowercaseChar))
            },
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
    }
}

/** Lo que ha entrado y salido de la cuenta en el mes en curso. [detalle] es null mientras se calcula. */
@Composable
private fun TarjetaMes(detalle: DetalleCuenta?) {
    val c = Conjunta.colores
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.bancos_cuenta_este_mes),
            icono = R.drawable.ic_calendario,
            subtitulo = detalle?.let { Formato.mesLargo(it.mes).replaceFirstChar(Char::uppercaseChar) },
        )
        if (detalle == null) {
            // Mientras llegan las cifras no se pintan ceros, que parecerían un mes sin movimientos.
            Cargando()
            return@Tarjeta
        }
        val mes = detalle.delMes
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Baldosa(stringResource(R.string.bancos_cuenta_ha_entrado), importeEnPantalla(conSigno(mes.entradas)), c.positivo, R.drawable.ic_flecha_subida, Modifier.weight(1f))
            Baldosa(stringResource(R.string.bancos_cuenta_ha_salido), importeEnPantalla(conSigno(-mes.salidas)), c.negativo, R.drawable.ic_flecha_bajada, Modifier.weight(1f))
        }
        FilaDato(
            stringResource(R.string.bancos_cuenta_diferencia),
            importeEnPantalla(conSigno(mes.diferencia)),
            color = colorImporte(mes.diferencia) ?: Color.Unspecified,
        )
    }
}

/** Una cifra en su baldosa de color suave, como las del mes en Inicio. */
@Composable
private fun Baldosa(etiqueta: String, valor: String, color: Color, @DrawableRes icono: Int, modifier: Modifier) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(color.copy(alpha = if (esOscuro()) 0.14f else 0.08f))
            .padding(Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(valor, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Los movimientos de un día en su tarjeta, con el día encima, como en la pestaña Movimientos. */
@Composable
private fun DiaDeMovimientos(fecha: LocalDate, movimientos: List<Movimiento>, hoy: LocalDate) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Text(
            // Sin año si es de este; con él si no, que «2 de enero» a secas se confunde.
            Formato.dia(fecha) + (if (fecha.year == hoy.year) "" else " de ${fecha.year}"),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Espacio.xs),
        )
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            movimientos.forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                FilaMovimiento(m)
            }
        }
    }
}

@Composable
private fun FilaMovimiento(m: Movimiento) {
    val esTraspaso = m.categoria == Categoria.TRASPASO
    // Sin concepto (Trade Republic), lo que diga el banco del tipo de operación y de comercio: «Pago con tarjeta · Restaurantes».
    val concepto = Concepto.de(m) ?: stringResource(R.string.bancos_cuenta_sin_concepto)
    val categoria = when {
        esTraspaso -> stringResource(R.string.bancos_cuenta_traspaso)
        else -> m.categoria?.nombre ?: stringResource(R.string.bancos_cuenta_sin_categoria)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.l, vertical = Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(m.categoria)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(concepto, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(categoria, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            importeEnPantalla(conSigno(m.importe)),
            style = MaterialTheme.typography.titleSmall,
            // Un traspaso o una inversión no son un gasto ni un ingreso: el dinero solo cambia de sitio.
            color = if (Totales.cambiaDeSitio(m)) MaterialTheme.colorScheme.onSurfaceVariant else colorImporte(m.importe) ?: Color.Unspecified,
        )
    }
}

/** Hasta cuándo deja leer el banco, cuándo se leyó por última vez y quién la conectó. */
@Composable
private fun TarjetaConexion(cuenta: CuentaE, ahora: Long, nombre: (Persona) -> String, modifier: Modifier = Modifier) {
    val conectadaPor = Persona.entries.firstOrNull { it.id == cuenta.connectedBy }?.let(nombre) ?: cuenta.connectedBy
    Tarjeta(modifier) {
        CabeceraSeccion(stringResource(R.string.bancos_cuenta_conexion), icono = R.drawable.ic_enlace)
        EstadoPermiso(cuenta, ahora)
        FilaDato(
            stringResource(R.string.bancos_cuenta_ultima_lectura),
            cuenta.lastSync?.let { FormatoCuentas.hace(it, ahora) } ?: stringResource(R.string.bancos_nunca_leida),
        )
        FilaDato(stringResource(R.string.bancos_cuenta_conectada_por), conectadaPor)
    }
}

/** El alias, el titular y si la cuenta es solo para invertir: lo que elige una persona de la cuenta. */
@Composable
private fun TarjetaAjustes(
    cuenta: CuentaE,
    nombre: (Persona) -> String,
    alEditarAlias: () -> Unit,
    alCambiarTitular: (Titular) -> Unit,
    alCambiarSoloInversion: (Boolean) -> Unit,
) {
    val alias = cuenta.alias?.takeIf { it.isNotBlank() }
    Tarjeta {
        CabeceraSeccion(stringResource(R.string.bancos_cuenta_ajustes), icono = R.drawable.ic_ajustes)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.bancos_cuenta_nombre), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(alias ?: FormatoCuentas.nombreDelBanco(cuenta), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    // Con alias se dice también cómo la llama el banco; sin él, que el nombre es el del banco.
                    if (alias != null) stringResource(R.string.bancos_cuenta_nombre_banco, FormatoCuentas.nombreDelBanco(cuenta)) else stringResource(R.string.bancos_cuenta_sin_alias),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = alEditarAlias) {
                Icon(painterResource(R.drawable.ic_editar), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.bancos_cambiar_alias), Modifier.padding(start = Espacio.s))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Text(stringResource(R.string.bancos_titular), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Titular.entries.forEach { t ->
                ChipOpcion(nombreTitular(t, nombre), cuenta.owner == t.id, { alCambiarTitular(t) })
            }
        }
        Text(
            stringResource(R.string.bancos_cuenta_titular_ayuda),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Text(stringResource(R.string.bancos_cuenta_uso), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Sin elegir nada, con la cuenta también se paga (ver `Cuenta.paraInvertir`).
        val paraInvertir = Cuenta.paraInvertir(cuenta.investOnly)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            ChipOpcion(stringResource(R.string.bancos_cuenta_uso_invertir), paraInvertir, { alCambiarSoloInversion(true) })
            ChipOpcion(stringResource(R.string.bancos_cuenta_uso_pagar), !paraInvertir, { alCambiarSoloInversion(false) })
        }
        Text(
            stringResource(if (paraInvertir) R.string.bancos_cuenta_uso_invertir_ayuda else R.string.bancos_cuenta_uso_pagar_ayuda),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Verde si entra dinero, coral si sale; null (color normal) si es cero. El signo va siempre en el texto. */
@Composable
private fun colorImporte(importe: Dinero): Color? = when {
    importe.centimos > 0 -> Conjunta.colores.positivo
    importe.centimos < 0 -> Conjunta.colores.negativo
    else -> null
}

/** `+1.234,56 €` si entra dinero, `-12,00 €` si sale, `0,00 €` si nada. */
private fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()
