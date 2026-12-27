package es.carteraconjunta.app.bancos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.movimientos.CabeceraDia
import es.carteraconjunta.app.movimientos.TituloBloque
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento as Animacion
import es.carteraconjunta.app.ui.PersonalizarAlFinal
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.Dato
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.recordarDisposicion
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.GraficoLineas
import es.carteraconjunta.app.ui.graficos.Linea
import es.carteraconjunta.app.ui.graficos.SinEncoger
import es.carteraconjunta.app.ui.graficos.textoCambio
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.SaldoDia
import es.carteraconjunta.core.banco.CuadreCuenta
import es.carteraconjunta.core.banco.CuadreSaldo
import es.carteraconjunta.core.banco.SaldoReconstruido
import es.carteraconjunta.core.banco.SerieSaldo
import es.carteraconjunta.app.movimientos.NombreVisible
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
        CabeceraInterior(volverA, alVolver, FormatoCuentas.nombre(cuenta), Modifier.padding(horizontal = Espacio.margen))
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, bottom = Espacio.xxl),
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
                        SaldoYEvolucion(cuenta, detalle?.serie, ahora, enCurso, puedeLeer, alLeerAhora, avisoLectura, cuadre as? CuadreCuenta.Descuadre)
                    }
                    SeccionCuenta.MES -> item(key = "mes") { TarjetaMes(detalle, Modifier.padding(top = Espacio.l)) }
                    SeccionCuenta.MOVIMIENTOS -> {
                        item(key = "movimientos") {
                            TituloBloque(stringResource(R.string.bancos_cuenta_movimientos))
                        }
                        val movimientos = ultimos
                        when {
                            movimientos == null -> item(key = "cargando") { EsqueletoMovimientos() }
                            movimientos.cantidad == 0 -> item(key = "sin-movimientos") {
                                EstadoVacio(
                                    stringResource(R.string.bancos_cuenta_sin_movimientos_titulo),
                                    stringResource(R.string.bancos_cuenta_sin_movimientos),
                                    compacto = true,
                                )
                            }
                            else -> items(movimientos.porDia, key = { "dia-" + it.first }) { (fecha, delDia) -> DiaDeMovimientos(fecha, delDia) }
                        }
                        if (movimientos?.hayMas == true) {
                            item(key = "ver-mas") {
                                BotonContorno(
                                    onClick = { cuantos += MOVIMIENTOS_POR_PAGINA },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.bancos_cuenta_ver_mas))
                                }
                            }
                        }
                    }
                    SeccionCuenta.CONEXION -> item(key = "conexion") { TarjetaConexion(cuenta, ahora, nombre, Modifier.padding(top = Espacio.l)) }
                    SeccionCuenta.AJUSTES -> item(key = "ajustes") { Box(Modifier.padding(top = Espacio.l)) { TarjetaAjustes(cuenta, nombre, alEditarAlias, alCambiarTitular, alCambiarSoloInversion) } }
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

/** De qué banco es, con las últimas cifras, y de quién. El nombre va en la cabecera. */
@Composable
private fun CabeceraCuenta(cuenta: CuentaE, nombre: (Persona) -> String) {
    val titular = Titular.entries.firstOrNull { it.id == cuenta.owner }?.let { nombreTitular(it, nombre) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconoCuenta(cuenta, tamano = 28.dp)
        Text(
            listOfNotNull(bancoYCifras(cuenta), titular).joinToString(" · "),
            Modifier.padding(start = 10.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Arriba del todo cuando toca renovar el permiso o la lectura falla: qué pasa y el botón que lo arregla. */
@Composable
private fun AvisoRenovar(aviso: AvisoCuenta, alReconectar: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        BandaAviso(
            stringResource(
                when (aviso) {
                    is AvisoCuenta.PorCaducar -> R.string.bancos_aviso_por_caducar_texto
                    AvisoCuenta.Caducada -> R.string.bancos_aviso_caducada_texto
                    AvisoCuenta.Error -> R.string.bancos_estado_error
                },
            ),
            titulo = textoAviso(aviso),
        )
        Boton(onClick = alReconectar, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.bancos_reconectar)) }
    }
}

/**
 * El saldo en el panel de tinta, con su fecha, lo que ha cambiado en el periodo del gráfico, cuándo se leyó y el botón
 * para leerla ahora; debajo, lo que se está haciendo o cómo fue la última lectura; y la tarjeta con cómo ha ido en los
 * últimos 90 días. Tocar el gráfico cambia el saldo del panel por el de ese día. [serie] es null mientras se calcula.
 */
@Composable
private fun SaldoYEvolucion(
    cuenta: CuentaE,
    serie: SerieSaldo?,
    ahora: Long,
    enCurso: EnCurso?,
    puedeLeer: Boolean,
    alLeerAhora: () -> Unit,
    avisoLectura: AvisoLectura?,
    descuadre: CuadreCuenta.Descuadre?,
) {
    val dias = serie?.dias.orEmpty()
    var seleccion by remember(dias) { mutableStateOf<Int?>(null) }
    val elegido = seleccion?.let(dias::getOrNull)
    val saldo = saldoDe(cuenta)
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        PanelSaldo(cuenta, dias, elegido, ahora, puedeLeer, alLeerAhora)
        if (enCurso != null || avisoLectura != null) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                LineaEnCurso(enCurso)
                avisoLectura?.let { LineaAvisoLectura(it) }
            }
        }
        if (saldo != null) {
            TarjetaEvolucionSaldo(cuenta, serie, seleccion, { seleccion = if (seleccion == it) null else it }, descuadre)
        } else {
            descuadre?.let { AvisoDescuadre(it) }
        }
    }
}

/** El saldo, la cifra protagonista de la pantalla, con lo que ha cambiado, cuándo se leyó y el botón para leerla ahora. */
@Composable
private fun PanelSaldo(cuenta: CuentaE, dias: List<SaldoDia>, elegido: SaldoDia?, ahora: Long, puedeLeer: Boolean, alLeerAhora: () -> Unit) {
    val saldo = saldoDe(cuenta)
    val fechaSaldo = fechaSaldoDe(cuenta)
    val ocultos = LocalImportesOcultos.current
    val tinta = MaterialTheme.colorScheme.onSurface
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            when {
                saldo == null -> stringResource(R.string.bancos_cuenta_saldo)
                elegido != null -> Formato.fecha(elegido.fecha)
                fechaSaldo != null -> stringResource(R.string.bancos_cuenta_ultimo_saldo_el, Formato.fecha(fechaSaldo))
                else -> stringResource(R.string.bancos_cuenta_ultimo_saldo)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = gris,
        )
        if (saldo == null) {
            Text(stringResource(R.string.bancos_sin_saldo), style = MaterialTheme.typography.headlineSmall, color = tinta)
        } else {
            // La cifra y su variación no encogen mientras se elige otro día: el gráfico de debajo no se mueve bajo el dedo.
            SinEncoger(dias, Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    // El saldo funde al cambiar de verdad (llega una lectura nueva), pero no mientras se mueve el dedo por el
                    // gráfico: con un fundido por cada día que se cruzaba, se veían varias cifras a medio aparecer, una encima de
                    // otra, y la cabecera parecía borrosa.
                    AnimatedContent(
                        targetState = (elegido?.saldo ?: saldo).enPantalla() to (elegido != null),
                        transitionSpec = {
                            // Sin animar el tamaño: con el recorte de serie, una cifra más ancha que la de antes salía
                            // cortada unos fotogramas mientras la caja crecía.
                            if (initialState.second || targetState.second) {
                                (EnterTransition.None togetherWith ExitTransition.None) using null
                            } else {
                                fadeIn(tween(Animacion.MEDIO, easing = Animacion.Llegada)) togetherWith fadeOut(tween(Animacion.CORTO)) using
                                    SizeTransform(clip = false)
                            }
                        },
                        contentKey = { it.first },
                        label = "saldo",
                    ) { (texto, _) -> TextoImporte(texto, estilo = MaterialTheme.typography.displayMedium, color = tinta) }
                    if (dias.size >= 2 && !ocultos) {
                        // Lo que ha cambiado el saldo no es ganar ni perder (lleva dentro la nómina y los gastos): una
                        // frase, sin verde ni rojo ni tanto por ciento (DISENO.md, «Ganancias y cambios»).
                        Text(
                            textoCambio(dias.first().saldo, (elegido ?: dias.last()).saldo, dias.first().fecha),
                            style = MaterialTheme.typography.bodySmall,
                            color = gris,
                        )
                    }
                }
            }
        }
        Row(Modifier.padding(top = Espacio.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Text(
                cuenta.lastSync?.let { stringResource(R.string.bancos_cuenta_leida, FormatoCuentas.hace(it, ahora)) }
                    ?: stringResource(R.string.bancos_nunca_leida),
                style = MaterialTheme.typography.bodySmall,
                color = gris,
                modifier = Modifier.weight(1f),
            )
            BotonContorno(alLeerAhora, Modifier.heightIn(min = 48.dp), enabled = puedeLeer) { Text(stringResource(R.string.bancos_cuenta_leer_ahora)) }
        }
    }
}

/**
 * Cómo ha ido el saldo: el gráfico de los últimos 90 días (o desde el primer movimiento guardado), las fechas de sus
 * extremos, lo más bajo y lo más alto y, si el saldo del banco no cuadra con los movimientos, el aviso.
 */
@Composable
private fun TarjetaEvolucionSaldo(
    cuenta: CuentaE,
    serie: SerieSaldo?,
    seleccion: Int?,
    alSeleccionar: (Int) -> Unit,
    descuadre: CuadreCuenta.Descuadre?,
) {
    val ocultos = LocalImportesOcultos.current
    // Con los importes ocultos el gráfico los enseñaría en su eje: no se pinta.
    if (ocultos && descuadre == null) return
    Tarjeta {
        if (!ocultos) {
            when {
                // Mientras se calcula no se dice que no hay datos: todavía no se sabe.
                serie == null -> EsqueletoGrafico()
                serie.dias.size < 2 -> Text(
                    stringResource(R.string.bancos_cuenta_sin_grafico),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    GraficoSaldo(FormatoCuentas.nombre(cuenta), serie, seleccion, alSeleccionar)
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
            }
        }
        descuadre?.let { AvisoDescuadre(it) }
    }
}

/** El esqueleto del gráfico mientras se calcula el saldo de cada día: la forma de lo que va a llegar. */
@Composable
private fun EsqueletoGrafico() {
    Esqueleto(separacion = Espacio.m) {
        Hueso(Modifier.fillMaxWidth().height(180.dp), MaterialTheme.shapes.medium)
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Hueso(Modifier.weight(1f).height(64.dp), MaterialTheme.shapes.medium)
            Hueso(Modifier.weight(1f).height(64.dp), MaterialTheme.shapes.medium)
        }
    }
}

/** El esqueleto de los movimientos mientras llegan: el día y una tarjeta con sus filas. */
@Composable
private fun EsqueletoMovimientos() {
    Esqueleto(separacion = Espacio.s) {
        Hueso(Modifier.fillMaxWidth(0.3f).height(14.dp))
        Tarjeta(separacion = Espacio.l) { repeat(3) { HuesoDeFila() } }
    }
}

/**
 * El saldo del banco y los movimientos guardados no cuadran: falta o sobra algún movimiento entre dos lecturas. En
 * ámbar, debajo del gráfico: no es un error de la app, pero el saldo de cada día y los totales pueden no ser los de
 * verdad.
 */
@Composable
private fun AvisoDescuadre(d: CuadreCuenta.Descuadre) {
    val importe = Dinero(kotlin.math.abs(d.diferencia.centimos)).enPantalla()
    val hoy = remember { AppConjunta.hoyMadridFecha() }
    BandaAviso(
        titulo = stringResource(R.string.bancos_cuadre_titulo),
        texto = stringResource(
            if (d.diferencia.centimos > 0) R.string.bancos_cuadre_falta_ingreso else R.string.bancos_cuadre_falta_gasto,
            Formato.fecha(d.desde, hoy), Formato.fecha(d.hasta, hoy), importe,
        ),
    )
}

@Composable
private fun GraficoSaldo(nombre: String, serie: SerieSaldo, seleccion: Int?, alSeleccionar: (Int) -> Unit) {
    val dias = serie.dias
    val color = MaterialTheme.colorScheme.primary
    val etiqueta = stringResource(R.string.bancos_cuenta_saldo)
    val fechas = remember(dias) { dias.map(SaldoDia::fecha) }
    val lineas = remember(dias, color, etiqueta) { listOf(Linea(etiqueta, dias.map { it.saldo.centimos }, color)) }
    val saldos = dias.map(SaldoDia::saldo)
    // Si el saldo cruza el cero, el cero se marca: es la raya entre tener y deber.
    val referencias = remember(saldos) { if (saldos.any { it.esNegativo }) listOf(0L) else emptyList() }
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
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
            referencias = referencias,
        )
        // Las fechas del eje, sin año salvo si el periodo cruza de año.
        val (desdeEje, hastaEje) = Formato.extremos(dias.first().fecha, dias.last().fecha)
        Row(Modifier.fillMaxWidth()) {
            Text(desdeEje, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(hastaEje, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    // El eje solo da importes redondos: el saldo más bajo y el más alto del periodo, con su día, van debajo.
    val minimo = dias.minBy { it.saldo }
    val maximo = dias.maxBy { it.saldo }
    val hoy = remember { AppConjunta.hoyMadridFecha() }
    Cifras(
        listOf(
            Cifra(stringResource(R.string.bancos_cuenta_minimo), minimo.saldo.formatear(), nota = Formato.fecha(minimo.fecha, hoy)),
            Cifra(stringResource(R.string.bancos_cuenta_maximo), maximo.saldo.formatear(), nota = Formato.fecha(maximo.fecha, hoy)),
        ),
    )
}

/** Cómo fue *Leer ahora*, si no fue bien o no se lee en este móvil: un fallo en ámbar, lo demás como información. */
@Composable
private fun LineaAvisoLectura(aviso: AvisoLectura) {
    BandaAviso(
        texto = if (aviso.ok) {
            aviso.texto.replaceFirstChar(Char::uppercaseChar) + "."
        } else {
            stringResource(R.string.bancos_cuenta_no_leida, aviso.texto.replaceFirstChar(Char::lowercaseChar))
        },
        gravedad = if (aviso.ok) Gravedad.INFORMACION else Gravedad.ATENCION,
    )
}

/** Lo que ha entrado y salido de la cuenta en el mes en curso. [detalle] es null mientras se calcula. */
@Composable
private fun TarjetaMes(detalle: DetalleCuenta?, modifier: Modifier = Modifier) {
    Tarjeta(modifier, separacion = 0.dp) {
        CabeceraSeccion(
            stringResource(R.string.bancos_cuenta_este_mes),
            subtitulo = detalle?.let { Formato.mesLargo(it.mes).replaceFirstChar(Char::uppercaseChar) },
        )
        if (detalle == null) {
            // Mientras llegan las cifras no se pintan ceros, que parecerían un mes sin movimientos.
            Esqueleto(separacion = Espacio.s) {
                Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    Hueso(Modifier.weight(1f).height(72.dp), MaterialTheme.shapes.medium)
                    Hueso(Modifier.weight(1f).height(72.dp), MaterialTheme.shapes.medium)
                }
                Hueso(Modifier.fillMaxWidth().height(16.dp))
            }
            return@Tarjeta
        }
        val mes = detalle.delMes
        Cifras(
            listOf(
                Cifra(stringResource(R.string.bancos_cuenta_ha_entrado), importeEnPantalla(conSigno(mes.entradas))),
                Cifra(stringResource(R.string.bancos_cuenta_ha_salido), importeEnPantalla(conSigno(-mes.salidas))),
                Cifra(stringResource(R.string.bancos_cuenta_diferencia), importeEnPantalla(conSigno(mes.diferencia))),
            ),
        )
    }
}

/** Los movimientos de un día, como en la pestaña Movimientos. */
@Composable
private fun DiaDeMovimientos(fecha: LocalDate, movimientos: List<Movimiento>) {
    Column {
        CabeceraDia(fecha)
        Tarjeta(relleno = 0.dp, separacion = 0.dp) { movimientos.forEach { FilaMovimiento(it) } }
    }
}

@Composable
private fun FilaMovimiento(m: Movimiento) = FilaLibro(
    // Sin concepto (Trade Republic), lo que diga el banco del tipo de operación y de comercio: «Pago con tarjeta · Restaurantes».
    titulo = NombreVisible.de(m) ?: stringResource(R.string.bancos_cuenta_sin_concepto),
    importe = importeEnPantalla(conSigno(m.importe)),
    detalle = when (m.categoria) {
        Categoria.TRASPASO -> stringResource(R.string.bancos_cuenta_traspaso)
        else -> m.categoria?.nombre ?: stringResource(R.string.bancos_cuenta_sin_categoria)
    },
    // Un traspaso o una inversión no son un gasto ni un ingreso: el dinero solo cambia de sitio.
    apagado = Totales.cambiaDeSitio(m),
    icono = { IconoCategoria(m.categoria) },
)

/** Hasta cuándo deja leer el banco, cuándo se leyó por última vez y quién la conectó. */
@Composable
private fun TarjetaConexion(cuenta: CuentaE, ahora: Long, nombre: (Persona) -> String, modifier: Modifier = Modifier) {
    val conectadaPor = Persona.entries.firstOrNull { it.id == cuenta.connectedBy }?.let(nombre) ?: cuenta.connectedBy
    Seccion(stringResource(R.string.bancos_cuenta_conexion), modifier) {
        EstadoPermiso(cuenta, ahora)
        Dato(
            stringResource(R.string.bancos_cuenta_ultima_lectura),
            cuenta.lastSync?.let { FormatoCuentas.hace(it, ahora) } ?: stringResource(R.string.bancos_nunca_leida),
        )
        Dato(stringResource(R.string.bancos_cuenta_conectada_por), conectadaPor)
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
    Tarjeta(separacion = Espacio.l) {
        Column {
            CabeceraSeccion(stringResource(R.string.bancos_cuenta_ajustes))
            Dato(
                stringResource(R.string.bancos_cuenta_nombre),
                alias ?: FormatoCuentas.nombreDelBanco(cuenta),
                Modifier.aSangre(),
                // Con alias se dice también cómo la llama el banco; sin él, que el nombre es el del banco.
                detalle = if (alias != null) stringResource(R.string.bancos_cuenta_nombre_banco, FormatoCuentas.nombreDelBanco(cuenta)) else stringResource(R.string.bancos_cuenta_sin_alias),
                accion = stringResource(R.string.bancos_cambiar_alias),
                alTocar = alEditarAlias,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Text(stringResource(R.string.bancos_titular), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
            val titulares = Titular.entries
            Segmentado(
                opciones = titulares.map { nombreTitular(it, nombre) },
                elegida = titulares.indexOfFirst { it.id == cuenta.owner },
                alElegir = { alCambiarTitular(titulares[it]) },
            )
            Text(
                stringResource(R.string.bancos_cuenta_titular_ayuda),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Text(stringResource(R.string.bancos_cuenta_uso), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
            // Sin elegir nada, con la cuenta también se paga (ver `Cuenta.paraInvertir`).
            val paraInvertir = Cuenta.paraInvertir(cuenta.investOnly)
            Segmentado(
                opciones = listOf(stringResource(R.string.bancos_cuenta_uso_invertir), stringResource(R.string.bancos_cuenta_uso_pagar)),
                elegida = if (paraInvertir) 0 else 1,
                alElegir = { alCambiarSoloInversion(it == 0) },
            )
            Text(
                stringResource(if (paraInvertir) R.string.bancos_cuenta_uso_invertir_ayuda else R.string.bancos_cuenta_uso_pagar_ayuda),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Lo que entra y lo que sale va en tinta: lo dice el signo. El verde y el rojo son solo de la cartera. */
@Composable
private fun colorImporte(@Suppress("UNUSED_PARAMETER") importe: Dinero): Color? = null

/** `+1.234,56 €` si entra dinero, `-12,00 €` si sale, `0,00 €` si nada. */
private fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()
