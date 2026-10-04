package es.carteraconjunta.app.cartera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.MarcaEstimado
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.DiferenciaCuadre
import es.carteraconjunta.core.cartera.FormularioCuadre
import es.carteraconjunta.core.cartera.LineaCuadre
import es.carteraconjunta.core.cartera.Resultado
import es.carteraconjunta.core.modelo.Cuadre
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * Cuadrar con Trade Republic (ver *Cuadrar con Trade Republic* en docs/PLAN.md): la persona copia las participaciones
 * que pone el bróker en cada ETF y la app deja de estimarlas. Las cuentas son de core ([FormularioCuadre] y
 * [es.carteraconjunta.core.inversiones.Tenencia]); aquí solo se escribe y se enseña la diferencia.
 */

/**
 * Lo que se enseña en la pestaña Cartera, bajo el resumen, sobre de dónde salen las participaciones de la vista: si
 * hay compras deducidas son una estimación y se ofrece cuadrarlas; si no, se dice desde cuándo son las de verdad.
 */
@Composable
internal fun EstadoDelCuadre(cartera: CarteraDeVista, alCuadrar: () -> Unit) {
    if (cartera.filas.isEmpty()) return
    val estimada = cartera.filas.any { it.etf.estimada }
    val cuadres = cartera.filas.map { it.etf.cuadre }
    Tarjeta(relleno = Espacio.m, separacion = Espacio.s) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            if (estimada) {
                IconoCirculo(R.drawable.ic_info, Conjunta.colores.estimado, tamano = 36.dp)
            } else {
                IconoCirculo(R.drawable.ic_check_circulo, Conjunta.colores.positivo, tamano = 36.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (estimada) R.string.cartera_cuadre_estimadas else R.string.cartera_cuadre_exactas),
                    style = MaterialTheme.typography.titleSmall,
                )
                val detalle = when {
                    estimada -> stringResource(R.string.cartera_cuadre_estimadas_ayuda)
                    cuadres.all { it != null } -> stringResource(R.string.cartera_cuadre_exactas_desde, Fechas.corta(cuadres.minOf { it!! }))
                    else -> stringResource(R.string.cartera_cuadre_exactas_partida)
                }
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (estimada) {
                FilledTonalButton(onClick = alCuadrar) { Text(stringResource(R.string.cartera_cuadrar)) }
            } else {
                TextButton(onClick = alCuadrar) { Text(stringResource(R.string.cartera_cuadrar)) }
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
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalAlignment = Alignment.CenterVertically) {
            Persona.entries.forEach { p ->
                ChipOpcion(nombre(p), persona == p, { persona = p; errores = emptyMap() })
            }
        }
        Text(
            stringResource(R.string.cartera_cuadre_hoy, Fechas.corta(estado.hoy)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        suyas.forEach { LineaDeCuadre(it, persona, escrito, errores) }
        if (otras.isNotEmpty()) {
            Text(
                stringResource(R.string.cartera_cuadre_otros, nombre(persona)),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = Espacio.s).semantics { heading() },
            )
            otras.forEach { LineaDeCuadre(it, persona, escrito, errores) }
        }

        errores[FormularioCuadre.CAMPO_LINEAS]?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = {
                val lineas = posiciones.map { p ->
                    LineaCuadre(p.fondo.isin, escrito[clave(persona, p.fondo.isin, PARTES)].orEmpty(), escrito[clave(persona, p.fondo.isin, PRECIO)].orEmpty())
                }
                when (val r = FormularioCuadre.validar(persona, estado.hoy, lineas)) {
                    is Resultado.Valido -> alGuardar(r.valor)
                    is Resultado.Errores -> errores = r.porCampo
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.cartera_cuadre_guardar)) }

        if (anteriores.isNotEmpty()) CuadresAnteriores(anteriores, estado::nombreFondo, alBorrar)
    }
}

/** Un ETF: lo que calcula la app, lo que pone Trade Republic y, si se ha escrito, lo que se apartan. */
@Composable
private fun LineaDeCuadre(
    posicion: PosicionACuadrar,
    persona: Persona,
    escrito: SnapshotStateMap<String, String>,
    errores: Map<String, String>,
) {
    val isin = posicion.fondo.isin
    val clavePartes = clave(persona, isin, PARTES)
    val clavePrecio = clave(persona, isin, PRECIO)
    val partes = escrito[clavePartes].orEmpty()
    val calculadas = textoParticipaciones(posicion.participaciones)
    Tarjeta(separacion = Espacio.s) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Text(posicion.fondo.nombre, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (posicion.estimada) MarcaEstimado()
        }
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
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            CampoDeCuadre(
                etiqueta = stringResource(R.string.cartera_cuadre_campo),
                valor = partes,
                error = errores[FormularioCuadre.campoParticipaciones(isin)],
                modifier = Modifier.weight(1f),
            ) { escrito[clavePartes] = it.take(MAXIMO_LARGO) }
            // Si lo que pone Trade Republic es lo mismo, basta un toque: también eso es un cuadre, y deja de ser estimado.
            TextButton(onClick = { escrito[clavePartes] = calculadas }, modifier = Modifier.padding(top = Espacio.xs)) {
                Text(stringResource(R.string.cartera_cuadre_coincide))
            }
        }
        Decimales.parsear(partes)?.takeIf { it.signum() >= 0 }?.let { reales ->
            TextoDiferencia(FormularioCuadre.diferencia(posicion.participaciones.setScale(FormularioCuadre.DECIMALES, RoundingMode.HALF_UP), posicion.estimadas, reales))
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

@Composable
private fun TextoDiferencia(diferencia: DiferenciaCuadre) {
    val cuanto = Decimales.formatear(diferencia.participaciones.abs())
    val texto = when (diferencia.participaciones.signum()) {
        0 -> stringResource(R.string.cartera_cuadre_igual)
        1 -> stringResource(R.string.cartera_cuadre_mas, cuanto)
        else -> stringResource(R.string.cartera_cuadre_menos, cuanto)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (diferencia.grande) {
            Text(stringResource(R.string.cartera_cuadre_grande), style = MaterialTheme.typography.bodySmall, color = Conjunta.colores.estimado)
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.cartera_cuadre_anterior, fecha, fondo), style = MaterialTheme.typography.bodyMedium)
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
