package es.carteraconjunta.app.objetivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.MarcaEstimado
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.ProgresoObjetivo

/** En [PantallaDeObjetivos], lo que se está editando cuando es un objetivo nuevo (no tiene id todavía). */
private const val NUEVO = ""

/**
 * La pantalla de objetivos, dentro de Inicio: la lista con el progreso de cada uno y, al tocar uno o «Añadir», su
 * formulario en el mismo sitio. Atrás desde el formulario vuelve a la lista, y desde la lista, a Inicio.
 */
@Composable
internal fun PantallaDeObjetivos(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier) {
    val repo = app.objetivos
    val estado by recordarObjetivos(app)
    // null: la lista. NUEVO: el formulario de uno nuevo. Otro texto: el id del que se edita.
    var editando by rememberSaveable { mutableStateOf(if (repo.tomarPeticionDeNuevo()) NUEVO else null) }
    // La lista conserva su sitio mientras se edita un objetivo.
    val desplazamiento = rememberScrollState()

    val id = editando
    val listo = estado
    if (id != null && listo != null) {
        val anterior = listo.progresos.firstOrNull { it.objetivo.id == id }?.objetivo
        if (id == NUEVO || anterior != null) {
            EditorObjetivo(app, listo, anterior, alCerrar = { editando = null }, modifier = modifier)
            return
        }
        // El objetivo que se editaba ya no está (lo ha borrado el otro móvil): se vuelve a la lista.
        LaunchedEffect(id) { editando = null }
    }

    BackHandler(onBack = alVolver)
    Column(
        modifier.fillMaxSize().verticalScroll(desplazamiento).padding(horizontal = Espacio.l, vertical = Espacio.s),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            BotonVolver(stringResource(R.string.inicio), alVolver)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.inicio_tarjeta_objetivos),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (listo != null && listo.progresos.isNotEmpty()) {
                    FilledTonalButton(onClick = { editando = NUEVO }) {
                        Icon(painterResource(R.drawable.ic_anadir), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.objetivos_anadir), Modifier.padding(start = Espacio.s))
                    }
                }
            }
            Text(
                stringResource(R.string.objetivos_ayuda),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when {
            // Mientras llega el primer cálculo no se dice que no hay objetivos: todavía no se sabe.
            listo == null -> Cargando()
            listo.progresos.isEmpty() -> Tarjeta {
                EstadoVacio(
                    stringResource(R.string.objetivos_vacio_titulo),
                    stringResource(R.string.objetivos_vacio_texto),
                    icono = R.drawable.ic_objetivo_meta,
                    accion = stringResource(R.string.objetivos_crear) to { editando = NUEVO },
                )
            }
            else -> {
                val nombres = nombresVista { app.preferencias.nombre(it) }
                listo.progresos.forEach { progreso ->
                    TarjetaObjetivo(progreso, listo.cuentas, nombres, alEditar = { editando = progreso.objetivo.id })
                }
                if (listo.progresos.any { it.ritmo != null }) {
                    Text(
                        stringResource(R.string.objetivos_nota_estimacion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Espacio.xs),
                    )
                }
            }
        }
    }
}

/**
 * Un objetivo en la lista: de quién es y qué cuenta, lo que hay (grande y solo) de lo que se quiere, la barra, lo que
 * falta, la fecha con lo que hay que apartar al mes y, si se puede decir, a dónde lleva el ritmo. Tocarla lo edita.
 */
@Composable
private fun TarjetaObjetivo(progreso: ProgresoObjetivo, cuentas: List<Cuenta>, nombres: Map<Vista, String>, alEditar: () -> Unit) {
    val objetivo = progreso.objetivo
    val color = colorDelProgreso(progreso)
    Tarjeta(alTocar = alEditar, separacion = Espacio.m) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(dibujo(objetivo.icono), color, tamano = 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(objetivo.nombre, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.objetivos_de_quien_y_que, nombres.getValue(objetivo.vista), textoQueCuenta(objetivo, cuentas)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                painterResource(R.drawable.ic_editar),
                contentDescription = stringResource(R.string.objetivos_editar),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }

        if (progreso.sinCuenta) {
            Text(
                stringResource(R.string.objetivos_sin_cuenta),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            return@Tarjeta
        }

        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(progreso.hay.enPantalla(), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(R.string.objetivos_de_importe, objetivo.importe.enPantalla()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (progreso.cumplido) {
                    MarcaConseguido()
                } else {
                    Text(stringResource(R.string.objetivos_porcentaje, progreso.porcentaje), style = MaterialTheme.typography.titleLarge, color = color)
                }
            }
            BarraObjetivo(progreso, alto = 10.dp)
            if (progreso.estimado) MarcaEstimado()
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (progreso.cumplido) {
                val deSobra = progreso.hay - objetivo.importe
                if (deSobra.centimos > 0) {
                    FilaDato(stringResource(R.string.objetivos_dato_de_sobra), deSobra.enPantalla(), color = Conjunta.colores.positivo)
                }
            } else {
                FilaDato(stringResource(R.string.objetivos_dato_falta), progreso.falta.enPantalla())
            }
            progreso.plazo?.let { plazo ->
                val fecha = Fechas.corta(plazo.fecha)
                FilaDato(
                    stringResource(R.string.objetivos_dato_fecha),
                    when {
                        plazo.vencido -> stringResource(R.string.objetivos_fecha_pasada, fecha)
                        progreso.cumplido -> fecha
                        else -> stringResource(
                            R.string.objetivos_fecha_y_meses,
                            fecha,
                            pluralStringResource(R.plurals.objetivos_quedan_meses, plazo.meses, plazo.meses),
                        )
                    },
                    color = if (plazo.vencido && !progreso.cumplido) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                plazo.alMes?.let { alMes ->
                    FilaDato(
                        stringResource(R.string.objetivos_dato_al_mes),
                        stringResource(R.string.objetivos_al_mes, alMes.enPantalla()),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        textoRitmo(progreso)?.let { NotaDeRitmo(it) }
    }
}

/** La frase del ritmo, aparte del resto: es una cuenta con lo pasado y no una cifra del objetivo. */
@Composable
private fun NotaDeRitmo(texto: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Espacio.m), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Icon(
                painterResource(R.drawable.ic_grafico),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
