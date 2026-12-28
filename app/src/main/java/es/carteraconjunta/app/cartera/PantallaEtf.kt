package es.carteraconjunta.app.cartera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FichaPersona
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.FilaMenu
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Pastilla
import es.carteraconjunta.app.ui.componentes.Portada
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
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
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.Disposicion
import es.carteraconjunta.core.pantallas.SeccionEtf
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * La pantalla de un ETF, dentro de la pestaña Cartera: quién es (ticker, índice, TER e ISIN), la posición total
 * y la de cada persona, el gráfico de su precio, sus compras, los planes que lo compran, lo que
 * cuesta al año y las acciones de siempre: precio a mano, editar y borrar. Cada persona elige en su móvil qué apartados
 * salen y en qué orden ([disposicion], la misma para todos los ETF); las acciones van siempre al final, y debajo el
 * acceso para elegirlo.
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
    Column(modifier.fillMaxSize()) {
    CabeceraInterior(stringResource(R.string.cartera), alVolver, nombreCorto(fondo.nombre), Modifier.padding(horizontal = Espacio.margen))
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(bottom = Espacio.xxl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
    ) {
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

        // Sus apartados, en el orden que ha elegido la persona; las acciones van siempre al final.
        disposicion.visibles.forEach { seccion ->
            when (seccion) {
                SeccionEtf.POSICION -> PosicionEnElEtf(ficha, nombre, acciones.cuadrar) { acciones.anadirPartida(fondo.isin) }
                SeccionEtf.PRECIO -> PrecioDelEtf(ficha, hoy) { acciones.precioAMano(fondo) }
                SeccionEtf.COMPRAS -> ComprasDelEtf(ficha, nombre, acciones, motivo)
                SeccionEtf.PLANES -> PlanesDelEtf(ficha, hoy, nombre, acciones)
                SeccionEtf.COSTE -> CosteDelEtf(ficha)
            }
        }
        AccionesDelEtf(fondo, acciones)
        Text(
            // Con el nombre entero, si arriba va sin el «UCITS ETF» de todos.
            listOfNotNull(fondo.nombre.takeIf { it != nombreCorto(it) }, stringResource(R.string.cartera_etf_isin, fondo.isin)).joinToString("\n"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        personalizar()
    }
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
 * Lo que vale la posición, sus cifras y, si el ETF lo tienen los dos, la de cada persona. Si hay compras desde el último
 * dato real, o ya se cuadraron con Trade Republic, se dice y se ofrece cuadrarlas ([alCuadrar], con la persona si el ETF es
 * de una sola). Sin participaciones de nadie, lo que toca es añadirlas ([alAnadir]).
 */
@Composable
private fun PosicionEnElEtf(ficha: FichaEtf, nombre: (Persona) -> String, alCuadrar: (Persona?) -> Unit, alAnadir: () -> Unit) {
    val total = ficha.total
    if (total == null) {
        EstadoVacio(
            stringResource(R.string.cartera_etf_sin_posicion_titulo),
            stringResource(R.string.cartera_etf_sin_posicion_texto),
            accion = stringResource(R.string.cartera_partida_anadir) to alAnadir,
            compacto = true,
        )
        return
    }
    // Si es de una sola persona, la posición total es la suya: se dice de quién y no se repite debajo.
    val unica = ficha.porPersona.keys.singleOrNull()
    val vendida = total.participaciones.signum() == 0 && total.invertido == Dinero.CERO
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones)) {
        Portada(
            etiqueta = unica?.let { stringResource(R.string.cartera_etf_portada_de, nombre(it)) } ?: stringResource(R.string.cartera_etf_portada),
            cifra = total.valor.formatear(),
            vista = when (unica) {
                Persona.P1 -> Vista.P1
                Persona.P2 -> Vista.P2
                null -> Vista.TOTAL
            },
        ) {
            when {
                vendida -> Pastilla(stringResource(R.string.cartera_frase_vendida))
                // Sin ningún precio no se sabe si gana o pierde: «ni gana ni pierde» parecería que sí.
                total.sinPrecio -> Pastilla(stringResource(R.string.cartera_etf_a_coste))
                else -> PastillaDeGanancia(total.ganancia, total.rentabilidad)
            }
        }
        if (total.porSplit) BandaAviso(stringResource(R.string.cartera_etf_split))
        Cifras(
            listOf(
                Cifra(stringResource(R.string.cartera_participaciones), participacionesEnLista(total.participaciones)),
                Cifra(stringResource(R.string.panel_invertido), total.invertido.formatear()),
                Cifra(stringResource(R.string.cartera_etf_precio_medio), total.precioMedio?.let { precioRedondo(it) } ?: "—"),
            ),
        )
        GanadoAlVender(total.realizada)
    }
    if (unica == null) {
        Seccion(stringResource(R.string.cartera_etf_de_cada_uno)) {
            ficha.porPersona.entries.forEach { (persona, posicion) ->
                FilaLibro(
                    titulo = nombre(persona),
                    importe = posicion.valor.formatear(),
                    detalle = trozos(
                        posicion.precioMedio?.let { stringResource(R.string.cartera_etf_posicion_a, participacionesEnLista(posicion.participaciones), precioRedondo(it)) }
                            ?: stringResource(R.string.cartera_etf_posicion_partes, participacionesEnLista(posicion.participaciones)),
                        when {
                            posicion.realizada.centimos > 0 -> stringResource(R.string.cartera_etf_posicion_ganado, "+" + posicion.realizada.formatear())
                            posicion.realizada.centimos < 0 -> stringResource(R.string.cartera_etf_posicion_perdido, posicion.realizada.formatear())
                            else -> null
                        },
                        // Con la letra grande no cabe en una línea: se parte antes del precio, no entre la cifra y su «€».
                    ).replace("part.\u00A0a\u00A0", "part. a\u00A0"),
                    nota = notaDeGanancia(posicion.ganancia, posicion.rentabilidad),
                    colorNota = colorDeGanancia(posicion.ganancia),
                    icono = { FichaPersona(persona, nombre(persona)) },
                )
            }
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
                total.porSplit -> stringResource(R.string.cartera_cuadre_split_ayuda)
                estado == EstadoCuadre.EXACTAS && cuadre != null -> stringResource(R.string.cartera_etf_cuadrado, Fechas.corta(cuadre))
                estado == EstadoCuadre.AL_DIA && desde != null -> stringResource(R.string.cartera_etf_al_dia, Fechas.corta(desde))
                else -> stringResource(R.string.cartera_etf_con_compras)
            },
            alCuadrar = { alCuadrar(unica) },
        )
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
            subtitulo = stringResource(R.string.cartera_precio_grafico_ayuda),
        )
        val ultimo = ficha.precios.lastOrNull()
        if (ultimo == null) {
            EstadoVacio(
                stringResource(R.string.cartera_sin_precio),
                stringResource(R.string.cartera_sin_precio_texto),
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
    val color = Conjunta.colores.acento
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
            alSeleccionar = { seleccion = it },
            alSoltar = { seleccion = null },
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
    Column {
        Seccion(stringResource(R.string.cartera_etf_compras)) {
            if (ficha.compras.isEmpty()) {
                FilaLibro(stringResource(R.string.cartera_etf_sin_compras), importe = null)
            } else {
                ListaCompras(ficha.compras, nombre, nombreFondo = null, alAsignar = acciones.asignarCompra, visibles = COMPRAS_EN_ETF, motivo = motivo)
            }
        }
        AyudaPlegada(stringResource(R.string.cartera_etf_compras_ayuda), etiqueta = stringResource(R.string.cartera_etf_compras_ayuda_etiqueta))
    }
}

private const val COMPRAS_EN_ETF = 5

/** Los planes semanales que compran este ETF, con su estado hoy. Tocar uno lo edita; «Añadir» crea uno de este ETF. */
@Composable
private fun PlanesDelEtf(ficha: FichaEtf, hoy: LocalDate, nombre: (Persona) -> String, acciones: AccionesCartera) {
    Seccion(
        stringResource(R.string.cartera_etf_planes),
        accion = {
            BotonAnadir(
                stringResource(R.string.anadir),
                { acciones.anadirPlan(ficha.fondo.isin) },
                stringResource(R.string.cartera_plan_anadir),
                Modifier.offset(x = 8.dp),
            )
        },
    ) {
        if (ficha.planes.isEmpty()) FilaLibro(stringResource(R.string.cartera_etf_sin_planes), importe = null)
        ficha.planes.forEach { plan ->
            FilaMenu(
                EntradaMenu("${nombre(plan.persona)} · ${estadoDelPlan(plan, hoy)}", cuandoPlan(plan)) { acciones.editarPlan(plan) },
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
    val coste = ficha.costeAlAno
    Column {
        Seccion(stringResource(R.string.cartera_coste_titulo)) {
            when {
                ter == null -> FilaLibro(stringResource(R.string.cartera_coste_etf_sin_ter), importe = null)
                coste != null -> FilaLibro(stringResource(R.string.cartera_coste_etf_fila), coste.formatear(), detalle = stringResource(R.string.cartera_coste_etf_fila_detalle, porcentajeCorto(ter)))
                else -> FilaLibro(
                    stringResource(R.string.cartera_coste_etf_fila),
                    CosteAnual.deEtf(MIL_EUROS, ter)?.formatear().orEmpty(),
                    detalle = stringResource(R.string.cartera_coste_etf_por_mil_corto, porcentajeCorto(ter)),
                )
            }
        }
        // La explicación es siempre la misma: plegada detrás de su (i).
        AyudaPlegada(stringResource(R.string.cartera_coste_explicacion), etiqueta = stringResource(R.string.cartera_coste_ayuda))
    }
}

private val MIL_EUROS = Dinero(100_000)

/** Lo que se puede hacer con el ETF: poner un precio a mano, editar sus datos y borrarlo. */
@Composable
private fun AccionesDelEtf(fondo: Fondo, acciones: AccionesCartera) {
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        FilaMenu(EntradaMenu(stringResource(R.string.cartera_precio_a_mano), null) { acciones.precioAMano(fondo) })
        FilaMenu(EntradaMenu(stringResource(R.string.cartera_editar), null) { acciones.editarFondo(fondo) })
        // En rojo, como todo lo que borra.
        CompositionLocalProvider(LocalContentColor provides Conjunta.colores.negativo) {
            FilaMenu(EntradaMenu(stringResource(R.string.borrar), null) { acciones.borrarFondo(fondo) })
        }
    }
}
