package es.carteraconjunta.app.bancos

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import es.carteraconjunta.app.ui.Movimiento as Animacion
import es.carteraconjunta.app.ui.PersonalizarAlFinal
import es.carteraconjunta.app.ui.recordarDisposicion
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.GraficoLineas
import es.carteraconjunta.app.ui.graficos.Linea
import es.carteraconjunta.app.ui.graficos.SinEncoger
import es.carteraconjunta.app.ui.graficos.Variacion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.SaldoDia
import es.carteraconjunta.core.banco.CuadreCuenta
import es.carteraconjunta.core.banco.CuadreSaldo
import es.carteraconjunta.core.banco.SaldoReconstruido
import es.carteraconjunta.core.banco.SerieSaldo
import es.carteraconjunta.app.movimientos.NombreVisible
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
        BotonVolver(volverA, alVolver, Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.s))
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.xs, bottom = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreTarjetas),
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
                    SeccionCuenta.MES -> item(key = "mes") { TarjetaMes(detalle) }
                    SeccionCuenta.MOVIMIENTOS -> {
                        item(key = "movimientos") {
                            // Un título de bloque sobre el lienzo: en el margen, como el nombre de la cuenta, sin icono.
                            CabeceraSeccion(stringResource(R.string.bancos_cuenta_movimientos), Modifier.padding(top = Espacio.s))
                        }
                        val movimientos = ultimos
                        when {
                            movimientos == null -> item(key = "cargando") { EsqueletoMovimientos() }
                            movimientos.cantidad == 0 -> item(key = "sin-movimientos") {
                                Tarjeta {
                                    EstadoVacio(
                                        stringResource(R.string.bancos_cuenta_sin_movimientos_titulo),
                                        stringResource(R.string.bancos_cuenta_sin_movimientos),
                                        compacto = true,
                                    )
                                }
                            }
                            else -> items(movimientos.porDia, key = { "dia-" + it.first }) { (fecha, delDia) -> DiaDeMovimientos(fecha, delDia, hoy) }
                        }
                        if (movimientos?.hayMas == true) {
                            item(key = "ver-mas") {
                                OutlinedButton(
                                    onClick = { cuantos += MOVIMIENTOS_POR_PAGINA },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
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
                // En tinta, como todo título: sin color propio heredaría el de lo que la envuelve (negro sobre el lienzo oscuro).
                color = MaterialTheme.colorScheme.onSurface,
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

/** Arriba del todo cuando toca renovar el permiso o la lectura falla: en ámbar, qué pasa, y el botón que lo arregla. */
@Composable
private fun AvisoRenovar(aviso: AvisoCuenta, alReconectar: () -> Unit) {
    val c = Conjunta.colores
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(c.atencionSuave)
            .padding(Espacio.relleno),
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Row(
            Modifier.semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCirculo(R.drawable.ic_error_circulo, c.atencion, tamano = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(textoAviso(aviso), style = MaterialTheme.typography.titleSmall, color = c.atencion, modifier = Modifier.semantics { heading() })
                Text(
                    stringResource(
                        when (aviso) {
                            is AvisoCuenta.PorCaducar -> R.string.bancos_aviso_por_caducar_texto
                            AvisoCuenta.Caducada -> R.string.bancos_aviso_caducada_texto
                            AvisoCuenta.Error -> R.string.bancos_estado_error
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Button(
            onClick = alReconectar,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.atencion, contentColor = MaterialTheme.colorScheme.surface),
        ) {
            Icon(painterResource(R.drawable.ic_refrescar), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.bancos_reconectar), Modifier.padding(start = Espacio.s))
        }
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

/** El panel de tinta del saldo: la cifra protagonista de la pantalla. */
@Composable
private fun PanelSaldo(cuenta: CuentaE, dias: List<SaldoDia>, elegido: SaldoDia?, ahora: Long, puedeLeer: Boolean, alLeerAhora: () -> Unit) {
    val saldo = saldoDe(cuenta)
    val fechaSaldo = fechaSaldoDe(cuenta)
    val ocultos = LocalImportesOcultos.current
    val blanco = Color.White
    TarjetaDestacada {
        Text(
            when {
                saldo == null -> stringResource(R.string.bancos_cuenta_saldo)
                elegido != null -> Formato.fecha(elegido.fecha)
                fechaSaldo != null -> stringResource(R.string.bancos_cuenta_ultimo_saldo_el, Formato.fecha(fechaSaldo))
                else -> stringResource(R.string.bancos_cuenta_ultimo_saldo)
            },
            style = MaterialTheme.typography.labelLarge,
            color = blanco.copy(alpha = 0.8f),
        )
        if (saldo == null) {
            Text(stringResource(R.string.bancos_sin_saldo), style = MaterialTheme.typography.headlineSmall, color = blanco)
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
                    ) { (texto, _) -> TextoImporte(texto, estilo = MaterialTheme.typography.displaySmall, color = blanco) }
                    if (dias.size >= 2 && !ocultos) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                            verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            val v = Variacion.de(dias.first().saldo, (elegido ?: dias.last()).saldo)
                            ChipVariacion(v.importe, v.porcentaje, sobreDestacado = true)
                            Text(
                                stringResource(R.string.bancos_cuenta_desde, Formato.fecha(dias.first().fecha)),
                                style = MaterialTheme.typography.bodySmall,
                                color = blanco.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(top = Espacio.xs).fillMaxWidth().height(1.dp).background(blanco.copy(alpha = 0.14f)))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Text(
                cuenta.lastSync?.let { stringResource(R.string.bancos_cuenta_leida, FormatoCuentas.hace(it, ahora)) }
                    ?: stringResource(R.string.bancos_nunca_leida),
                style = MaterialTheme.typography.bodySmall,
                color = blanco.copy(alpha = 0.8f),
                modifier = Modifier.weight(1f),
            )
            BotonEnPanel(stringResource(R.string.bancos_cuenta_leer_ahora), R.drawable.ic_refrescar, puedeLeer, alLeerAhora)
        }
    }
}

/**
 * Un botón sobre el panel de tinta: una pastilla blanca translúcida con icono y texto. Mide 36 dp a la vista y 48 para
 * el dedo; apagado, a media luz.
 */
@Composable
private fun BotonEnPanel(texto: String, @DrawableRes icono: Int, activo: Boolean, alPulsar: () -> Unit) {
    Surface(
        onClick = alPulsar,
        enabled = activo,
        shape = CircleShape,
        color = Color.White.copy(alpha = if (activo) 0.16f else 0.08f),
        contentColor = Color.White.copy(alpha = if (activo) 1f else 0.5f),
    ) {
        Row(
            Modifier.heightIn(min = 36.dp).padding(start = Espacio.m, end = Espacio.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(16.dp))
            Text(texto, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Cómo ha ido el saldo: el gráfico de los últimos 90 días (o desde el primer movimiento guardado), las fechas de sus
 * extremos, lo más bajo y lo más alto en dos baldosas y, si el saldo del banco no cuadra con los movimientos, el aviso.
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
            CabeceraSeccion(stringResource(R.string.bancos_cuenta_evolucion), icono = R.drawable.ic_grafico)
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
        Row(Modifier.fillMaxWidth()) {
            Text(Formato.fecha(dias.first().fecha), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Formato.fecha(dias.last().fecha), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    // El eje solo da importes redondos: el saldo más bajo y el más alto del periodo, con su día, van debajo.
    val minimo = dias.minBy { it.saldo }
    val maximo = dias.maxBy { it.saldo }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Extremo(stringResource(R.string.bancos_cuenta_minimo), minimo, R.drawable.ic_flecha_bajada, Modifier.weight(1f))
        Extremo(stringResource(R.string.bancos_cuenta_maximo), maximo, R.drawable.ic_flecha_subida, Modifier.weight(1f))
    }
}

/** El saldo más bajo o el más alto del periodo, con el día en que fue, en su baldosa. */
@Composable
private fun Extremo(etiqueta: String, dia: SaldoDia, @DrawableRes icono: Int, modifier: Modifier) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(MaterialTheme.shapes.medium)
            .background(colorBaldosa())
            .padding(horizontal = Espacio.m, vertical = Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Icon(painterResource(icono), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            dia.saldo.formatear(),
            style = MaterialTheme.typography.titleMedium,
            color = if (dia.saldo.esNegativo) Conjunta.colores.negativo else MaterialTheme.colorScheme.onSurface,
        )
        Text(Formato.fecha(dia.fecha, remember { AppConjunta.hoyMadridFecha() }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Baldosa(stringResource(R.string.bancos_cuenta_ha_entrado), importeEnPantalla(conSigno(mes.entradas)), c.positivo, R.drawable.ic_flecha_subida, Modifier.weight(1f))
            Baldosa(stringResource(R.string.bancos_cuenta_ha_salido), importeEnPantalla(conSigno(-mes.salidas)), c.negativo, R.drawable.ic_flecha_bajada, Modifier.weight(1f))
        }
        FilaDato(
            stringResource(R.string.bancos_cuenta_diferencia),
            importeEnPantalla(conSigno(mes.diferencia)),
            color = colorImporte(mes.diferencia) ?: Color.Unspecified,
            destacada = true,
        )
    }
}

/** Una cifra en su baldosa: la flecha y la etiqueta arriba y el importe, con su signo y su color, debajo. */
@Composable
private fun Baldosa(etiqueta: String, valor: String, color: Color, @DrawableRes icono: Int, modifier: Modifier) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(MaterialTheme.shapes.medium)
            .background(colorBaldosa())
            .padding(horizontal = Espacio.m, vertical = 14.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextoImporte(valor, estilo = MaterialTheme.typography.headlineSmall, color = color)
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
            modifier = Modifier.semantics { heading() },
        )
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            movimientos.forEachIndexed { i, m ->
                if (i > 0) Separador(Modifier.padding(start = SANGRIA_MOVIMIENTO, end = Espacio.relleno))
                FilaMovimiento(m)
            }
        }
    }
}

/** Donde empieza el texto de un movimiento (relleno, icono de 40 dp y su separación): ahí empieza la raya. */
private val SANGRIA_MOVIMIENTO = Espacio.relleno + 40.dp + Espacio.m

@Composable
private fun FilaMovimiento(m: Movimiento) {
    val esTraspaso = m.categoria == Categoria.TRASPASO
    // Sin concepto (Trade Republic), lo que diga el banco del tipo de operación y de comercio: «Pago con tarjeta · Restaurantes».
    val concepto = NombreVisible.de(m) ?: stringResource(R.string.bancos_cuenta_sin_concepto)
    val categoria = when {
        esTraspaso -> stringResource(R.string.bancos_cuenta_traspaso)
        else -> m.categoria?.nombre ?: stringResource(R.string.bancos_cuenta_sin_categoria)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.m)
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
        Separador()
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
    Tarjeta(separacion = Espacio.l) {
        CabeceraSeccion(stringResource(R.string.bancos_cuenta_ajustes), icono = R.drawable.ic_ajustes)
        // El nombre y, a su lado, el botón para cambiarlo; la explicación debajo, a todo lo ancho, sin apretarse con él.
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.bancos_cuenta_nombre), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    alias ?: FormatoCuentas.nombreDelBanco(cuenta),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // El texto del botón acaba donde acaba el contenido de la tarjeta, sin separar el nombre de su etiqueta.
                TextButton(onClick = alEditarAlias, modifier = Modifier.accionDeCabecera()) {
                    Icon(painterResource(R.drawable.ic_editar), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.bancos_cambiar_alias), Modifier.padding(start = Espacio.s))
                }
            }
            Text(
                // Con alias se dice también cómo la llama el banco; sin él, que el nombre es el del banco.
                if (alias != null) stringResource(R.string.bancos_cuenta_nombre_banco, FormatoCuentas.nombreDelBanco(cuenta)) else stringResource(R.string.bancos_cuenta_sin_alias),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Separador()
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
        Separador()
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

/** Verde si entra dinero, coral si sale; null (color normal) si es cero. El signo va siempre en el texto. */
@Composable
private fun colorImporte(importe: Dinero): Color? = when {
    importe.centimos > 0 -> Conjunta.colores.positivo
    importe.centimos < 0 -> Conjunta.colores.negativo
    else -> null
}

/** `+1.234,56 €` si entra dinero, `-12,00 €` si sale, `0,00 €` si nada. */
private fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()
