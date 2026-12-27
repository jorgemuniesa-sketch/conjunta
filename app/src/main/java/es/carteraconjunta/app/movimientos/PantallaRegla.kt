package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo que se sabe al empezar una regla desde un comercio: de dónde sale y qué se propone. */
internal data class BorradorRegla(
    /** El texto del banco del que sale la regla, para enseñarlo. */
    val comercio: String,
    /** La palabra clave que se propone; se puede cambiar. */
    val palabra: String,
    /** La categoría ya elegida, si la hay. */
    val categoria: Categoria?,
    /**
     * En «Por revisar»: la categoría en la que el comercio se puede dejar como está (otros gastos u otros ingresos, o
     * compras en una compra supuesta).
     */
    val dejarEn: Categoria?,
    /**
     * Una regla por la cuenta de fuera de la app a la que va (o de la que viene) el dinero: [palabra] es esa cuenta
     * (`Categorizador.esPalabraDeCuenta`) y no se escribe; [comercio], la cuenta como la da el banco.
     */
    val porCuenta: Boolean = false,
)

/** Guarda el borrador (o que no hay ninguno) entre recreaciones de la pantalla. */
internal val GuardaBorrador: Saver<BorradorRegla?, Any> = listSaver<BorradorRegla?, String>(
    save = { b ->
        if (b == null) emptyList() else listOf(b.comercio, b.palabra, b.categoria?.id.orEmpty(), b.dejarEn?.id.orEmpty(), b.porCuenta.toString())
    },
    restore = { t ->
        if (t.size != 5) null else BorradorRegla(t[0], t[1], categoriaDeId(t[2]), categoriaDeId(t[3]), t[4].toBoolean())
    },
)

private fun categoriaDeId(id: String): Categoria? = Categoria.deId(id)

/** Una simulación ya hecha, con la palabra y la categoría para las que se hizo. [simulacion] es null si la palabra queda vacía. */
private class Simulada(val texto: String, val categoria: Categoria, val simulacion: Simulacion?)

/** Lo que se espera desde la última tecla antes de volver a contar. */
private const val ESPERA_AL_ESCRIBIR_MS = 250L

/** Cuántos de los movimientos que cambian se enseñan. */
private const val MUESTRA = 5

/**
 * Crear una regla con un comercio: la palabra clave que se propone (se puede cambiar), la categoría y, antes de guardar,
 * cuántos movimientos cambian y cuáles. Lo que cambia se cuenta con el mismo categorizador que lo aplicará, fuera del
 * hilo de la pantalla. Abajo, siempre a la vista, el recuento y el botón de guardar.
 */
@Composable
internal fun PantallaRegla(app: AppConjunta, borrador: BorradorRegla, volverA: String, modifier: Modifier = Modifier, alCerrar: () -> Unit) {
    BackHandler(onBack = alCerrar)
    val repo = app.movimientos
    val calculo = LocalCalculo.current
    val contexto = LocalContext.current
    val foco = LocalFocusManager.current
    var texto by rememberSaveable { mutableStateOf(borrador.palabra) }
    var categoriaId by rememberSaveable { mutableStateOf(borrador.categoria?.id) }
    val categoria = categoriaId?.let(::categoriaDeId)

    // null hasta que hay categoría y llega la primera cuenta. Cada cambio cancela la que estuviera en marcha.
    val simulada by produceState<Simulada?>(null, texto, categoria, calculo) {
        if (categoria == null) {
            value = null
            return@produceState
        }
        val anterior = value
        if (anterior != null && anterior.texto != texto) delay(ESPERA_AL_ESCRIBIR_MS)
        value = withContext(calculo) { Simulada(texto, categoria, repo.simular(categoria, texto)) }
    }
    val alDia = simulada?.takeIf { it.texto == texto && it.categoria == categoria }
    val simulacion = alDia?.simulacion

    val textoGuardada = stringResource(R.string.movimientos_regla_guardada)
    val textoDejado = stringResource(R.string.movimientos_regla_dejado)
    fun guardar(en: Categoria, aviso: String) {
        val palabra = texto
        app.ambito.launch {
            repo.ponerPalabra(en, palabra)
            app.alCambiarMovimientos()
        }
        Toast.makeText(contexto, aviso, Toast.LENGTH_SHORT).show()
        alCerrar()
    }

    Column(modifier.fillMaxSize().padding(top = Espacio.s)) {
        BotonVolver(volverA, alCerrar, Modifier.padding(horizontal = Espacio.margen))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Espacio.margen).padding(top = Espacio.s, bottom = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            TituloPantalla(
                stringResource(R.string.movimientos_regla_titulo),
                descripcion = stringResource(if (borrador.porCuenta) R.string.movimientos_regla_cuenta_ayuda else R.string.movimientos_regla_ayuda),
            )
            // Una regla por cuenta no tiene palabra que escribir: es la cuenta, tal cual la da el banco.
            if (borrador.porCuenta) {
                Tarjeta {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.movimientos_regla_cuenta),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(borrador.comercio, style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.movimientos_detalle_fuera),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else Tarjeta {
                if (borrador.comercio.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.movimientos_regla_comercio),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(borrador.comercio, style = MaterialTheme.typography.titleSmall)
                    }
                }
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it.take(RepositorioMovimientos.LARGO_MAXIMO) },
                    label = { Text(stringResource(R.string.movimientos_palabra)) },
                    supportingText = { Text(stringResource(R.string.movimientos_regla_palabra_ayuda)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { foco.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                CabeceraSeccion(stringResource(R.string.movimientos_elegir_categoria))
                RejillaCategorias(
                    if (borrador.porCuenta) RepositorioMovimientos.CATEGORIAS_POR_CUENTA else RepositorioMovimientos.CATEGORIAS_DE_REGLA,
                    categoria,
                    { categoriaId = it.id },
                    primeroLosIngresos = borrador.dejarEn == Categoria.OTROS_INGRESOS,
                )
            }

            borrador.dejarEn?.let { otros ->
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    BotonContorno(
                        onClick = { guardar(otros, textoDejado) },
                        enabled = texto.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(
                            stringResource(
                                when (otros) {
                                    Categoria.OTROS_INGRESOS -> R.string.movimientos_regla_dejar_ingresos
                                    Categoria.COMPRAS -> R.string.movimientos_regla_dejar_compras
                                    else -> R.string.movimientos_regla_dejar_gastos
                                },
                            ),
                        )
                    }
                    TextoSuave(
                        stringResource(if (otros == Categoria.COMPRAS) R.string.movimientos_regla_dejar_compras_ayuda else R.string.movimientos_regla_dejar_ayuda),
                    )
                }
            }

            if (simulacion != null && !simulacion.yaEsta) Cambios(simulacion)
        }

        // El recuento y el botón, siempre a la vista: nadie guarda sin haber visto cuántos movimientos cambian.
        Separador()
        Row(
            Modifier.fillMaxWidth().background(colorTarjeta()).padding(horizontal = Espacio.margen, vertical = Espacio.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            val (titulo, detalle) = recuento(texto, categoria, alDia)
            Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                if (detalle != null) {
                    Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Boton(
                onClick = { categoria?.let { guardar(it, textoGuardada) } },
                enabled = simulacion != null && !simulacion.yaEsta,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.guardar), Modifier.padding(start = Espacio.s))
            }
        }
    }
}

/** Lo que dice la barra de abajo: qué falta para guardar o cuántos movimientos cambian. */
@Composable
private fun recuento(texto: String, categoria: Categoria?, alDia: Simulada?): Pair<String, String?> {
    val simulacion = alDia?.simulacion
    return when {
        texto.isBlank() -> stringResource(R.string.movimientos_regla_escribe) to null
        categoria == null -> stringResource(R.string.movimientos_regla_elige) to stringResource(R.string.movimientos_regla_elige_ayuda)
        alDia == null -> stringResource(R.string.movimientos_regla_calculando) to null
        simulacion == null -> stringResource(R.string.movimientos_regla_escribe) to null
        simulacion.yaEsta && Categorizador.esPalabraDeCuenta(simulacion.palabra) ->
            stringResource(R.string.movimientos_regla_cuenta_ya_esta, categoria.nombre) to null
        simulacion.yaEsta -> stringResource(R.string.movimientos_regla_ya_esta, simulacion.palabra, categoria.nombre) to null
        simulacion.cambios.isEmpty() ->
            stringResource(R.string.movimientos_regla_ninguno) to stringResource(R.string.movimientos_regla_ninguno_ayuda)
        else -> pluralStringResource(R.plurals.movimientos_regla_cambia, simulacion.cambios.size, simulacion.cambios.size) to
            stringResource(R.string.movimientos_regla_pasan, categoria.nombre)
    }
}

/** Los movimientos que cambian, los primeros con su fecha y su importe, o por qué no cambia ninguno. */
@Composable
private fun Cambios(simulacion: Simulacion) {
    Tarjeta(separacion = Espacio.s) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCategoria(simulacion.categoria, tamano = 40.dp)
            CabeceraSeccion(
                if (simulacion.cambios.isEmpty()) {
                    stringResource(R.string.movimientos_regla_ninguno)
                } else {
                    pluralStringResource(R.plurals.movimientos_regla_cambian, simulacion.cambios.size, simulacion.cambios.size, simulacion.categoria.nombre)
                },
            )
        }
        simulacion.enOtra?.let { otra ->
            TextoSuave(
                if (Categorizador.esPalabraDeCuenta(simulacion.palabra)) {
                    stringResource(
                        R.string.movimientos_regla_cuenta_en_otra, Categorizador.finalDeCuenta(simulacion.palabra), otra.nombre, simulacion.categoria.nombre,
                    )
                } else {
                    stringResource(R.string.movimientos_regla_en_otra, simulacion.palabra, otra.nombre, simulacion.categoria.nombre)
                },
            )
        }
        if (simulacion.cambios.isEmpty()) {
            TextoSuave(stringResource(R.string.movimientos_regla_ninguno_explicacion))
        } else {
            simulacion.cambios.take(MUESTRA).forEach { m -> FilaCambio(m) }
            val resto = simulacion.cambios.size - MUESTRA
            if (resto > 0) TextoSuave(pluralStringResource(R.plurals.movimientos_regla_y_mas, resto, resto))
        }
    }
}

@Composable
private fun FilaCambio(m: Movimiento) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(conceptoDe(m), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Fechas.corta(m.fecha), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextoImporte(
            conSigno(m.importe),
            Modifier.padding(start = Espacio.m),
            estilo = MaterialTheme.typography.titleSmall,
            color = colorImporte(m.importe) ?: MaterialTheme.colorScheme.onSurface,
            proporcion = 1f,
        )
    }
}
