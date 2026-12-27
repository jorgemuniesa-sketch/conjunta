package es.carteraconjunta.app.cartera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.DiferenciaCuadre
import es.carteraconjunta.core.cartera.FormularioCuadre
import es.carteraconjunta.core.cartera.LineaCuadre
import es.carteraconjunta.core.cartera.Resultado
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Vista
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * Cuadrar con Trade Republic (ver *Cuadrar con Trade Republic* en docs/PLAN.md): la persona copia las participaciones
 * que pone el bróker en cada ETF y desde ese día la app cuenta con esas. Las cuentas son de core ([FormularioCuadre] y
 * [es.carteraconjunta.core.inversiones.Tenencia]); aquí solo se escribe y se enseña la diferencia.
 *
 * Es una tarea tranquila: nada se pone en rojo por escribir, cada ETF dice lo que calcula la app y, al escribir, lo
 * que se apartan las dos cifras con palabras. Solo se avisa en ámbar si la diferencia no la explica el cierre del día.
 */

/**
 * Lo que se enseña en la pestaña Cartera, bajo el resumen, sobre de dónde salen las participaciones de la vista: si
 * hay compras desde el último dato real se han contado con el cierre de su día y se ofrece cuadrarlas; si no, se dice
 * desde cuándo son las de Trade Republic.
 */
@Composable
internal fun EstadoDelCuadre(cartera: CarteraDeVista, alCuadrar: () -> Unit) {
    if (cartera.filas.isEmpty()) return
    val conCompras = cartera.filas.any { it.etf.conCompras }
    val cuadres = cartera.filas.map { it.etf.cuadre }
    val desde = cartera.datoReal
    val estado = when {
        cartera.porCuadrar -> EstadoCuadre.POR_CUADRAR
        conCompras -> EstadoCuadre.AL_DIA
        else -> EstadoCuadre.EXACTAS
    }
    TarjetaCuadre(
        estado = estado,
        detalle = when {
            cartera.porSplit -> stringResource(R.string.cartera_cuadre_split_ayuda)
            estado == EstadoCuadre.POR_CUADRAR -> stringResource(R.string.cartera_cuadre_con_compras_ayuda)
            estado == EstadoCuadre.AL_DIA && desde != null -> stringResource(R.string.cartera_cuadre_al_dia_ayuda, Fechas.corta(desde))
            estado == EstadoCuadre.AL_DIA -> stringResource(R.string.cartera_cuadre_con_compras_ayuda)
            cuadres.all { it != null } -> stringResource(R.string.cartera_cuadre_exactas_desde, Fechas.corta(cuadres.minOf { it!! }))
            else -> stringResource(R.string.cartera_cuadre_exactas_partida)
        },
        alCuadrar = alCuadrar,
    )
}

/**
 * De dónde salen las participaciones: hay que cuadrarlas (hace semanas del último cuadre, o un posible split), van al día
 * con las compras de los planes, o son ya las de Trade Republic.
 */
internal enum class EstadoCuadre { POR_CUADRAR, AL_DIA, EXACTAS }

/**
 * La tarjeta que dice de dónde salen las participaciones (de la pestaña o de un ETF) y lleva a cuadrarlas. Es algo que se
 * hace de vez en cuando, no cada día: una tarjeta tranquila, toda ella se toca, con un «Cuadrar ›» en el verde de lo que
 * se toca alineado con su texto. Por cuadrar lleva el icono de sincronizar; al día, el calendario; exactas (ya son las de
 * Trade Republic), la marca de hecho, en verde.
 */
@Composable
internal fun TarjetaCuadre(estado: EstadoCuadre, detalle: String, alCuadrar: () -> Unit) {
    val titulo = stringResource(
        when (estado) {
            EstadoCuadre.POR_CUADRAR -> R.string.cartera_cuadre_con_compras
            EstadoCuadre.AL_DIA -> R.string.cartera_cuadre_al_dia
            EstadoCuadre.EXACTAS -> R.string.cartera_cuadre_exactas
        },
    )
    Tarjeta(alTocar = alCuadrar) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            when (estado) {
                EstadoCuadre.POR_CUADRAR -> IconoCirculo(R.drawable.ic_sincronizar, MaterialTheme.colorScheme.primary)
                EstadoCuadre.AL_DIA -> IconoCirculo(R.drawable.ic_calendario, MaterialTheme.colorScheme.primary)
                EstadoCuadre.EXACTAS -> IconoCirculo(R.drawable.ic_check_circulo, Conjunta.colores.positivo)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    Modifier.padding(top = Espacio.s),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(stringResource(R.string.cartera_cuadrar), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Flecha(tinta = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/**
 * La pantalla de cuadrar, dentro de la pestaña Cartera. Se elige la persona, se escribe lo que pone Trade Republic en
 * cada ETF (lo que se deja en blanco no se toca) y se guarda como cuadre de hoy. Debajo, los cuadres anteriores, que se
 * pueden borrar.
 */
@Composable
internal fun PantallaCuadre(
    estado: EstadoCartera,
    personaInicial: Persona,
    nombre: (Persona) -> String,
    alGuardar: (List<Cuadre>) -> Unit,
    alBorrar: (Cuadre) -> Unit,
    alVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var persona by rememberSaveable { mutableStateOf(personaInicial) }
    // Lo escrito, por persona, ETF y campo: cambiar de persona no borra lo que ya se había escrito de la otra.
    val escrito = rememberSaveable(saver = SAVER_ESCRITO) { mutableStateMapOf() }
    var errores by rememberSaveable { mutableStateOf(emptyMap<String, String>()) }
    val posiciones = estado.paraCuadrar[persona].orEmpty()
    val suyas = posiciones.filter { it.participaciones.signum() != 0 || it.cuadre != null }
    val otras = posiciones - suyas.toSet()
    val anteriores = estado.cuadres.filter { it.persona == persona }

    PantallaInterior(
        volverA = stringResource(R.string.cartera),
        alVolver = alVolver,
        modifier = modifier,
        titulo = stringResource(R.string.cartera_cuadre_titulo),
        descripcion = stringResource(R.string.cartera_cuadre_ayuda),
    ) {
        if (posiciones.isEmpty()) {
            Tarjeta { EstadoVacio(stringResource(R.string.cartera_cuadre_sin_etf_titulo), stringResource(R.string.cartera_cuadre_sin_etf), compacto = true) }
            return@PantallaInterior
        }
        Segmentado(
            opciones = Persona.entries.map(nombre),
            elegida = Persona.entries.indexOf(persona),
            alElegir = {
                persona = Persona.entries[it]
                errores = emptyMap()
            },
            modifier = Modifier.padding(top = Espacio.xs),
        )
        Text(
            stringResource(R.string.cartera_cuadre_hoy, Fechas.corta(estado.hoy)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Cada ETF con la marca y el color que tiene en la cartera, para reconocerlo de un vistazo.
        val colores = Conjunta.colores
        val principal = MaterialTheme.colorScheme.primary
        val filas = estado.vistas[Vista.TOTAL]?.filas.orEmpty()
        val colorDe = { isin: String -> filas.firstOrNull { it.etf.isin == isin }?.let { colores.serie(it.color) } ?: principal }
        suyas.forEach { LineaDeCuadre(it, persona, escrito, errores, colorDe(it.fondo.isin)) }
        if (otras.isNotEmpty()) {
            Text(
                stringResource(R.string.cartera_cuadre_otros, nombre(persona)),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = Espacio.s).semantics { heading() },
            )
            otras.forEach { LineaDeCuadre(it, persona, escrito, errores, colorDe(it.fondo.isin)) }
        }

        errores[FormularioCuadre.CAMPO_LINEAS]?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Conjunta.colores.negativo)
        }
        Boton(
            onClick = {
                val lineas = posiciones.map { p ->
                    LineaCuadre(p.fondo.isin, escrito[clave(persona, p.fondo.isin, PARTES)].orEmpty(), escrito[clave(persona, p.fondo.isin, PRECIO)].orEmpty())
                }
                when (val r = FormularioCuadre.validar(persona, estado.hoy, lineas)) {
                    is Resultado.Valido -> alGuardar(r.valor)
                    is Resultado.Errores -> errores = r.porCampo
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = Espacio.xs).heightIn(min = 52.dp),
        ) { Text(stringResource(R.string.cartera_cuadre_guardar)) }

        if (anteriores.isNotEmpty()) CuadresAnteriores(anteriores, estado::nombreFondo, alBorrar)
    }
}

/** Un ETF: su marca, lo que calcula la app, lo que pone Trade Republic y, si se ha escrito, lo que se apartan. */
@Composable
private fun LineaDeCuadre(
    posicion: PosicionACuadrar,
    persona: Persona,
    escrito: SnapshotStateMap<String, String>,
    errores: Map<String, String>,
    color: Color,
) {
    val isin = posicion.fondo.isin
    val clavePartes = clave(persona, isin, PARTES)
    val clavePrecio = clave(persona, isin, PRECIO)
    val partes = escrito[clavePartes].orEmpty()
    val calculadas = textoParticipaciones(posicion.participaciones)
    Tarjeta(separacion = Espacio.m) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            MarcaEtf(posicion.fondo.ticker, color)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(posicion.fondo.nombre, style = MaterialTheme.typography.titleSmall)
                val cuadre = posicion.cuadre
                Text(
                    if (cuadre == null) {
                        stringResource(R.string.cartera_cuadre_calcula, calculadas)
                    } else {
                        stringResource(R.string.cartera_cuadre_calcula_cuadrado, calculadas, Fechas.corta(cuadre))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            CampoDeCuadre(
                etiqueta = stringResource(R.string.cartera_cuadre_campo),
                valor = partes,
                error = errores[FormularioCuadre.campoParticipaciones(isin)],
                modifier = Modifier.weight(1f),
            ) { escrito[clavePartes] = it.take(MAXIMO_LARGO) }
            // Si lo que pone Trade Republic es lo mismo, basta un toque: también eso es un cuadre. Centrado con la caja del
            // campo (que lleva 8 dp arriba para su etiqueta), no con su texto de ayuda.
            BotonTexto(onClick = { escrito[clavePartes] = calculadas }, modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cartera_cuadre_coincide))
            }
        }
        Decimales.parsear(partes)?.takeIf { it.signum() >= 0 }?.let { reales ->
            TextoDiferencia(FormularioCuadre.diferencia(posicion.participaciones.setScale(FormularioCuadre.DECIMALES, RoundingMode.HALF_UP), posicion.deCompras, reales))
        }
        // El precio medio es opcional y solo tiene sentido con las participaciones: sale al escribirlas.
        if (partes.isNotBlank() || escrito[clavePrecio].orEmpty().isNotBlank()) {
            CampoDeCuadre(
                etiqueta = stringResource(R.string.cartera_cuadre_precio),
                valor = escrito[clavePrecio].orEmpty(),
                error = errores[FormularioCuadre.campoPrecio(isin)],
                ayuda = stringResource(R.string.cartera_cuadre_precio_ayuda),
                modifier = Modifier.fillMaxWidth(),
            ) { escrito[clavePrecio] = it.take(MAXIMO_LARGO) }
        }
    }
}

/**
 * Lo que se apartan lo escrito y lo calculado, en una baldosa con su icono: la marca de visto si coinciden, la de
 * información si es poco y, en ámbar, si es más de lo que explica el cierre del día.
 */
@Composable
private fun TextoDiferencia(diferencia: DiferenciaCuadre) {
    val cuanto = Decimales.formatear(diferencia.participaciones.abs())
    val signo = diferencia.participaciones.signum()
    val texto = when (signo) {
        0 -> stringResource(R.string.cartera_cuadre_igual)
        1 -> stringResource(R.string.cartera_cuadre_mas, cuanto)
        else -> stringResource(R.string.cartera_cuadre_menos, cuanto)
    }
    val (icono, color) = when {
        diferencia.grande -> R.drawable.ic_info to Conjunta.colores.atencion
        signo == 0 -> R.drawable.ic_check_circulo to Conjunta.colores.positivo
        else -> R.drawable.ic_info to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.m),
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            if (diferencia.grande) {
                Text(stringResource(R.string.cartera_cuadre_grande), style = MaterialTheme.typography.bodySmall, color = Conjunta.colores.atencion)
            }
        }
    }
}

@Composable
private fun CampoDeCuadre(
    etiqueta: String,
    valor: String,
    error: String?,
    modifier: Modifier = Modifier,
    ayuda: String? = null,
    alCambiar: (String) -> Unit,
) {
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        singleLine = true,
        isError = error != null,
        supportingText = (error ?: ayuda)?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

/** Los cuadres ya hechos de la persona, del más reciente al más antiguo. Borrar uno devuelve la cuenta a como era sin él. */
@Composable
private fun CuadresAnteriores(cuadres: List<Cuadre>, nombreFondo: (String?) -> String, alBorrar: (Cuadre) -> Unit) {
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(stringResource(R.string.cartera_cuadre_anteriores), icono = R.drawable.ic_check_circulo)
        cuadres.forEachIndexed { i, cuadre ->
            if (i > 0) Separador()
            val fondo = nombreFondo(cuadre.isin)
            val fecha = Fechas.corta(cuadre.fecha)
            Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.cartera_cuadre_anterior, fecha, fondo), style = MaterialTheme.typography.titleSmall)
                    val partes = textoParticipaciones(cuadre.participaciones)
                    val precio = cuadre.precioMedio
                    Text(
                        if (precio == null) {
                            stringResource(R.string.cartera_cuadre_anterior_partes, partes)
                        } else {
                            stringResource(R.string.cartera_cuadre_anterior_precio, partes, precioEnEuros(precio.setScale(2, RoundingMode.HALF_UP)))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { alBorrar(cuadre) }) {
                    Icon(
                        painterResource(R.drawable.ic_papelera),
                        contentDescription = stringResource(R.string.cartera_cuadre_borrar, fecha, fondo),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** Las participaciones con seis decimales como mucho, a la española: las que da Trade Republic. */
private fun textoParticipaciones(participaciones: BigDecimal): String =
    Decimales.formatear(participaciones.setScale(FormularioCuadre.DECIMALES, RoundingMode.HALF_UP))

private const val PARTES = "n"
private const val PRECIO = "p"
private const val MAXIMO_LARGO = 18

private fun clave(persona: Persona, isin: String, campo: String) = "${persona.id}|$isin|$campo"

private val SAVER_ESCRITO = Saver<SnapshotStateMap<String, String>, HashMap<String, String>>(
    save = { HashMap(it) },
    restore = { guardado -> mutableStateMapOf<String, String>().apply { putAll(guardado) } },
)
