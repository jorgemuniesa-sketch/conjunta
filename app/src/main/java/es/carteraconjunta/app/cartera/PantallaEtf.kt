package es.carteraconjunta.app.cartera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.GraficoLineas
import es.carteraconjunta.app.ui.graficos.Linea
import es.carteraconjunta.app.ui.graficos.Periodo
import es.carteraconjunta.app.ui.graficos.SelectorPeriodo
import es.carteraconjunta.app.ui.graficos.SinEncoger
import es.carteraconjunta.app.ui.graficos.recordarPeriodo
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.CosteAnual
import es.carteraconjunta.core.inversiones.MotivoEtf
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.pantallas.Disposicion
import es.carteraconjunta.core.pantallas.SeccionEtf
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * La pantalla de un ETF, dentro de la pestaña Cartera: quién es (su marca, ISIN, ticker, índice y TER), la posición total
 * en el panel de tinta y la de cada persona, el gráfico de su precio, sus compras, los planes que lo compran, lo que
 * cuesta al año y las acciones de siempre: precio a mano, editar y borrar. Cada persona elige en su móvil qué apartados
 * salen y en qué orden ([disposicion], la misma para todos los ETF); las acciones van siempre al final, y debajo el
 * acceso para elegirlo. [color] es el del ETF en la cartera, para su marca.
 */
@Composable
internal fun PantallaEtf(
    ficha: FichaEtf,
    hoy: LocalDate,
    nombre: (Persona) -> String,
    acciones: AccionesCartera,
    alVolver: () -> Unit,
    modifier: Modifier = Modifier,
    disposicion: Disposicion<SeccionEtf> = Disposicion.deFabrica(SeccionEtf.entries),
    personalizar: @Composable ColumnScope.() -> Unit = {},
    /** Por qué cada compra va a este ETF. */
    motivo: (Compra) -> MotivoEtf? = { null },
    color: Color = MaterialTheme.colorScheme.primary,
) {
    BackHandler(onBack = alVolver)
    val fondo = ficha.fondo
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.s, bottom = Espacio.xxl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreTarjetas),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            BotonVolver(stringResource(R.string.cartera), alVolver)
            Row(
                Modifier.padding(top = Espacio.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                MarcaEtf(fondo.ticker, color, tamano = 48.dp)
                Text(fondo.nombre, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            }
            // El ISIN va abajo del todo: es un dato para buscarlo, no para leerlo cada vez.
            Text(
                trozos(
                    fondo.ticker,
                    indiceDelEtf(fondo.indice),
                    fondo.ter?.let { stringResource(R.string.cartera_etf_ter, porcentajeCorto(it)) }
                        ?: stringResource(R.string.cartera_etf_sin_ter),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Sus apartados, en el orden que ha elegido la persona; las acciones van siempre al final.
        disposicion.visibles.forEach { seccion ->
            when (seccion) {
                SeccionEtf.POSICION -> PosicionEnElEtf(ficha, nombre, acciones.cuadrar)
                SeccionEtf.PRECIO -> PrecioDelEtf(ficha, hoy) { acciones.precioAMano(fondo) }
                SeccionEtf.COMPRAS -> ComprasDelEtf(ficha, nombre, acciones, motivo)
                SeccionEtf.PLANES -> PlanesDelEtf(ficha, hoy, nombre, acciones)
                SeccionEtf.COSTE -> CosteDelEtf(ficha)
            }
        }
        AccionesDelEtf(fondo, acciones)
        Text(
            stringResource(R.string.cartera_etf_isin, fondo.isin),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Espacio.xs),
        )
        personalizar()
    }
}

/** El índice que sigue el ETF, con el nombre corto de los gráficos de reparto. */
@Composable
private fun indiceDelEtf(indice: Indice): String = stringResource(
    when (indice) {
        Indice.SP500 -> R.string.diseno_indice_sp500
        Indice.WORLD -> R.string.diseno_indice_world
        Indice.EUROPE -> R.string.diseno_indice_europa
        Indice.EM -> R.string.diseno_indice_emergentes
        Indice.WORLD_EW -> R.string.diseno_indice_world_ew
        Indice.OTRO -> R.string.diseno_indice_otro
    },
)

/**
 * La posición total, en el panel de tinta, y debajo la de cada persona si la tienen las dos. Si hay compras desde el
 * último dato real, o ya se cuadraron con Trade Republic, se dice y se ofrece cuadrarlas ([alCuadrar], con la persona si
 * el ETF es de una sola).
 */
@Composable
private fun PosicionEnElEtf(ficha: FichaEtf, nombre: (Persona) -> String, alCuadrar: (Persona?) -> Unit) {
    val total = ficha.total
    if (total == null) {
        Tarjeta {
            EstadoVacio(
                stringResource(R.string.cartera_etf_sin_posicion_titulo),
                stringResource(R.string.cartera_etf_sin_posicion_texto),
                compacto = true,
            )
        }
        return
    }
    val suave = Color.White.copy(alpha = 0.8f)
    // Si es de una sola persona, la posición total es la suya: se dice de quién y no se repite debajo.
    val unica = ficha.porPersona.keys.singleOrNull()
    TarjetaDestacada {
        Text(
            stringResource(R.string.cartera_etf_posicion_de, unica?.let(nombre) ?: stringResource(R.string.diseno_vista_total)),
            style = MaterialTheme.typography.labelLarge,
            color = suave,
        )
        TextoImporte(total.valor.formatear(), estilo = MaterialTheme.typography.displaySmall, color = Color.White)
        // Vendido entero no queda ganancia de la que hablar, solo la de la venta.
        if (total.participaciones.signum() != 0 || total.invertido != Dinero.CERO) {
            ChipVariacion(total.ganancia, total.rentabilidad, sobreDestacado = true)
        }
        GanadoAlVender(total.realizada, Modifier.padding(top = Espacio.xs), sobreDestacado = true)
        Box(Modifier.padding(top = Espacio.m, bottom = Espacio.xs).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))
        // Tres cifras en una fila; si alguna es muy larga o la letra es grande, la última baja a otra línea entera.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            CifraPosicion(stringResource(R.string.cartera_participaciones), participacionesEnLista(total.participaciones))
            CifraPosicion(stringResource(R.string.panel_invertido), total.invertido.formatear())
            CifraPosicion(
                stringResource(R.string.cartera_etf_precio_medio),
                total.precioMedio?.let { precioRedondo(it) } ?: "—",
            )
        }
        if (total.sinPrecio) {
            Text(stringResource(R.string.cartera_etf_a_coste), style = MaterialTheme.typography.bodySmall, color = suave)
        } else {
            // El tanto por ciento de arriba no es la rentabilidad anual de Inicio: en qué se diferencian, plegado (es
            // siempre lo mismo).
            AyudaPlegada(stringResource(R.string.cartera_etf_rentabilidad_explicacion), color = suave)
        }
    }
    if (unica == null) {
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            CabeceraSeccion(
                stringResource(R.string.cartera_etf_de_cada_uno),
                Modifier.padding(start = Espacio.relleno, end = Espacio.relleno, top = Espacio.relleno, bottom = Espacio.xs),
                icono = R.drawable.ic_persona,
            )
            // Cada persona como una fila de ETF de la pestaña: el nombre y lo que vale; debajo, sus participaciones y lo que
            // gana, bajo su valor; y lo invertido con el precio medio.
            ficha.porPersona.entries.forEachIndexed { i, (persona, posicion) ->
                if (i > 0) SeparadorDeFila()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Espacio.relleno, vertical = 14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(Espacio.m),
                ) {
                    IconoCirculo(R.drawable.ic_persona, MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(nombre(persona), Modifier.weight(1f).padding(end = Espacio.s), style = MaterialTheme.typography.titleSmall)
                            Text(posicion.valor.formatear(), style = MaterialTheme.typography.titleSmall)
                        }
                        val gris = MaterialTheme.colorScheme.onSurfaceVariant
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                stringResource(R.string.cartera_etf_posicion_partes, participacionesEnLista(posicion.participaciones)),
                                Modifier.padding(end = Espacio.s),
                                style = MaterialTheme.typography.bodySmall,
                                color = gris,
                            )
                            GananciaDeFila(posicion.ganancia, posicion.rentabilidad)
                        }
                        Text(
                            trozos(
                                stringResource(R.string.cartera_etf_posicion_invertido, posicion.invertido.formatear()),
                                stringResource(
                                    R.string.cartera_etf_posicion_precio_medio,
                                    posicion.precioMedio?.let { precioRedondo(it) } ?: "—",
                                ),
                                when {
                                    posicion.realizada.centimos > 0 ->
                                        stringResource(R.string.cartera_etf_posicion_ganado, "+" + posicion.realizada.formatear())
                                    posicion.realizada.centimos < 0 ->
                                        stringResource(R.string.cartera_etf_posicion_perdido, posicion.realizada.formatear())
                                    else -> null
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = gris,
                        )
                    }
                }
            }
            Box(Modifier.height(Espacio.s))
        }
    }
    val cuadre = total.cuadre
    if (total.conCompras || cuadre != null) {
        val desde = total.datoReal
        val estado = when {
            total.porCuadrar -> EstadoCuadre.POR_CUADRAR
            total.conCompras || cuadre == null -> EstadoCuadre.AL_DIA
            else -> EstadoCuadre.EXACTAS
        }
        TarjetaCuadre(
            estado = estado,
            detalle = when {
                estado == EstadoCuadre.EXACTAS && cuadre != null -> stringResource(R.string.cartera_etf_cuadrado, Fechas.corta(cuadre))
                estado == EstadoCuadre.AL_DIA && desde != null -> stringResource(R.string.cartera_etf_al_dia, Fechas.corta(desde))
                else -> stringResource(R.string.cartera_etf_con_compras)
            },
            alCuadrar = { alCuadrar(unica) },
        )
    }
}

@Composable
private fun CifraPosicion(etiqueta: String, valor: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f))
        Text(valor, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = Color.White)
    }
}

/**
 * El precio del ETF: el último cierre y su fecha (o el del día que se toque en el gráfico), cuánto ha cambiado en el
 * periodo, el gráfico con los rangos 1M, 3M, 1A y Todo, y el aviso si le faltan cierres.
 */
@Composable
private fun PrecioDelEtf(ficha: FichaEtf, hoy: LocalDate, alPonerPrecio: () -> Unit) {
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.cartera_precio_grafico),
            icono = R.drawable.ic_grafico,
            subtitulo = stringResource(R.string.cartera_precio_grafico_ayuda),
        )
        val ultimo = ficha.precios.lastOrNull()
        if (ultimo == null) {
            EstadoVacio(
                stringResource(R.string.cartera_sin_precio),
                stringResource(R.string.cartera_sin_precio_texto),
                icono = R.drawable.ic_grafico,
                accion = stringResource(R.string.cartera_precio_a_mano) to alPonerPrecio,
                compacto = true,
            )
        } else {
            CierresDelEtf(ficha, ultimo, hoy)
        }
    }
}

/** Lo de dentro de la tarjeta del precio cuando hay algún cierre. Va dentro de la columna de la tarjeta. */
@Composable
private fun CierresDelEtf(ficha: FichaEtf, ultimo: Precio, hoy: LocalDate) {
    // El mismo periodo para todos los ETF, recordado en este móvil.
    val (periodo, elegirPeriodo) = recordarPeriodo(Graficas.ETF, Periodo.entries, Periodo.TRIMESTRE) { it.name }
    val visibles = remember(ficha.precios, periodo, hoy) { periodo.recortar(ficha.precios, hoy) { it.fecha } }
    var seleccion by remember(visibles) { mutableStateOf<Int?>(null) }
    val color = MaterialTheme.colorScheme.primary
    val titulo = stringResource(R.string.cartera_precio_grafico)
    val punto = seleccion?.let { visibles.getOrNull(it) } ?: ultimo
    // Lo de encima del gráfico no encoge al arrastrar: el gráfico no se mueve bajo el dedo.
    SinEncoger(visibles, Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Text(
                if (punto === ultimo) stringResource(R.string.cartera_ultimo_cierre, Formato.fecha(punto.fecha, hoy)) else Formato.fecha(punto.fecha, hoy),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                TextoImporte(precioRedondo(punto.precio), estilo = MaterialTheme.typography.headlineMedium)
                if (punto.fuente == FuentePrecio.MANUAL) {
                    Text(
                        stringResource(R.string.cartera_precio_puesto_a_mano),
                        style = MaterialTheme.typography.labelMedium,
                        color = Conjunta.colores.atencion,
                    )
                }
            }
            if (visibles.size >= 2) {
                val inicio = visibles.first()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                    verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val (cambio, porcentaje) = variacion(inicio, punto)
                    ChipVariacion(cambio, porcentaje)
                    Text(
                        stringResource(R.string.diseno_desde, Formato.fecha(inicio.fecha, hoy)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    if (visibles.size < 2) {
        EstadoVacio(
            stringResource(R.string.diseno_sin_datos_titulo),
            stringResource(R.string.cartera_precio_pocos_datos),
            icono = R.drawable.ic_grafico,
            compacto = true,
        )
    } else {
        val lineas = remember(visibles, color, titulo) {
            listOf(Linea(titulo, visibles.map { it.precio.setScale(2, RoundingMode.HALF_UP).unscaledValue().toLong() }, color))
        }
        GraficoLineas(
            fechas = visibles.map { it.fecha },
            lineas = lineas,
            seleccion = seleccion,
            alSeleccionar = { seleccion = if (seleccion == it) null else it },
            descripcion = stringResource(
                R.string.cartera_precio_grafico_resumen,
                ficha.fondo.nombre, periodo.nombre,
                precioRedondo(visibles.first().precio), Formato.fecha(visibles.first().fecha),
                precioRedondo(visibles.last().precio), Formato.fecha(visibles.last().fecha),
            ),
            altura = 200.dp,
        )
        // Las fechas del eje, sin año salvo si el periodo cruza de año.
        val (desdeEje, hastaEje) = Formato.extremos(visibles.first().fecha, visibles.last().fecha)
        Row(Modifier.fillMaxWidth()) {
            Text(desdeEje, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(hastaEje, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    SelectorPeriodo(periodo, elegirPeriodo)
    if (ficha.estadoPrecio.antiguo) {
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Icon(
                painterResource(R.drawable.ic_info),
                contentDescription = null,
                tint = Conjunta.colores.atencion,
                modifier = Modifier.padding(top = 1.dp).size(16.dp),
            )
            Text(
                stringResource(R.string.cartera_precio_antiguo),
                style = MaterialTheme.typography.bodySmall,
                color = Conjunta.colores.atencion,
            )
        }
    }
}

/** Lo que cambia el precio de [inicio] a [fin]: en euros (al céntimo) y en tanto por ciento con 2 decimales. */
private fun variacion(inicio: Precio, fin: Precio): Pair<Dinero, BigDecimal?> {
    val cambio = fin.precio - inicio.precio
    val porcentaje = if (inicio.precio.signum() <= 0) null
    else cambio.multiply(BigDecimal(100)).divide(inicio.precio, 2, RoundingMode.HALF_UP)
    return Dinero.deEuros(cambio) to porcentaje
}

/** Las compras deducidas de este ETF: fecha, de quién, importe, participaciones, precio y por qué van a él. */
@Composable
private fun ComprasDelEtf(ficha: FichaEtf, nombre: (Persona) -> String, acciones: AccionesCartera, motivo: (Compra) -> MotivoEtf?) {
    Tarjeta(separacion = Espacio.m) {
        CabeceraSeccion(stringResource(R.string.cartera_etf_compras), icono = R.drawable.ic_cat_inversion)
        AyudaPlegada(stringResource(R.string.cartera_etf_compras_ayuda), etiqueta = stringResource(R.string.cartera_etf_compras_ayuda_etiqueta))
        if (ficha.compras.isEmpty()) {
            Text(
                stringResource(R.string.cartera_etf_sin_compras),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            ListaCompras(ficha.compras, nombre, nombreFondo = null, alAsignar = acciones.asignarCompra, visibles = COMPRAS_EN_ETF, motivo = motivo)
        }
    }
}

private const val COMPRAS_EN_ETF = 5

/** Los planes semanales que compran este ETF, con su estado hoy. Tocar uno lo edita; «Añadir» crea uno de este ETF. */
@Composable
private fun PlanesDelEtf(ficha: FichaEtf, hoy: LocalDate, nombre: (Persona) -> String, acciones: AccionesCartera) {
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(
            stringResource(R.string.cartera_etf_planes),
            icono = R.drawable.ic_calendario,
            accion = {
                // El texto acaba en el borde del contenido, como «Añadir» en «Vuestros ETF»: el botón lleva 12 dp de relleno.
                BotonAnadir(
                    stringResource(R.string.anadir),
                    { acciones.anadirPlan(ficha.fondo.isin) },
                    stringResource(R.string.cartera_plan_anadir),
                    Modifier.offset(x = Espacio.m),
                )
            },
        )
        if (ficha.planes.isEmpty()) {
            Text(
                stringResource(R.string.cartera_etf_sin_planes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ficha.planes.forEachIndexed { i, plan ->
            if (i > 0) Separador()
            FilaGestion(
                titulo = "${nombre(plan.persona)} · ${estadoDelPlan(plan, hoy)}",
                detalle = cuandoPlan(plan),
                alTocar = { acciones.editarPlan(plan) },
            )
        }
    }
}

@Composable
private fun estadoDelPlan(plan: Plan, hoy: LocalDate): String = stringResource(
    when {
        plan.activoEn(hoy) -> R.string.cartera_plan_activo
        hoy.isBefore(plan.inicio) -> R.string.cartera_plan_por_empezar
        else -> R.string.cartera_plan_terminado
    },
)

/** Lo que cuesta al año la posición: su TER por lo que vale. Va descontado del precio: no es un cargo aparte. */
@Composable
private fun CosteDelEtf(ficha: FichaEtf) {
    val ter = ficha.fondo.ter
    Tarjeta {
        CabeceraSeccion(stringResource(R.string.cartera_coste_titulo), icono = R.drawable.ic_etiqueta)
        val coste = ficha.costeAlAno
        val total = ficha.total
        when {
            ter == null -> Text(stringResource(R.string.cartera_coste_etf_sin_ter), style = MaterialTheme.typography.bodyMedium)
            coste != null && total != null -> Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    TextoImporte(coste.formatear(), estilo = MaterialTheme.typography.headlineMedium)
                    Text(
                        stringResource(R.string.cartera_coste_al_ano_minuscula),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                }
                Text(
                    stringResource(R.string.cartera_coste_etf_detalle, porcentajeCorto(ter), total.valor.formatear()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> Text(
                stringResource(
                    R.string.cartera_coste_etf_por_mil,
                    porcentajeCorto(ter),
                    CosteAnual.deEtf(MIL_EUROS, ter)?.formatear().orEmpty(),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        // La explicación es siempre la misma: plegada detrás de su (i), como en la tarjeta del coste de la cartera.
        AyudaPlegada(stringResource(R.string.cartera_coste_explicacion), etiqueta = stringResource(R.string.cartera_coste_ayuda))
    }
}

private val MIL_EUROS = Dinero(100_000)

/** Lo que se puede hacer con el ETF, en una tarjeta de acciones: poner un precio a mano, editar sus datos y borrarlo. */
@Composable
private fun AccionesDelEtf(fondo: Fondo, acciones: AccionesCartera) {
    val sangria = Espacio.relleno + 36.dp + Espacio.m
    Tarjeta(relleno = 0.dp, separacion = 0.dp, modifier = Modifier.padding(top = Espacio.s)) {
        Box(Modifier.height(Espacio.xs))
        FilaAccion(stringResource(R.string.cartera_precio_a_mano), R.drawable.ic_grafico, { acciones.precioAMano(fondo) })
        SeparadorDeFila(sangria)
        FilaAccion(stringResource(R.string.cartera_editar), R.drawable.ic_editar, { acciones.editarFondo(fondo) })
        SeparadorDeFila(sangria)
        FilaAccion(stringResource(R.string.borrar), R.drawable.ic_papelera, { acciones.borrarFondo(fondo) }, peligro = true)
        Box(Modifier.height(Espacio.xs))
    }
}
