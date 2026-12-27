package es.carteraconjunta.app.objetivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.movimientos.AccionCabecera
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Dato
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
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
    Column(modifier.fillMaxSize()) {
        CabeceraInterior(stringResource(R.string.inicio), alVolver, stringResource(R.string.inicio_tarjeta_objetivos), Modifier.padding(horizontal = Espacio.margen)) {
            if (listo != null && listo.progresos.isNotEmpty()) AccionCabecera(stringResource(R.string.objetivos_anadir), R.drawable.ic_anadir) { editando = NUEVO }
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(desplazamiento)
                .padding(horizontal = Espacio.margen)
                // «Editar» pide 48 dp y se sale por arriba de su título: con menos aire, lo recortaba el borde de la lista.
                .padding(top = Espacio.s, bottom = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            when {
                // Mientras llega el primer cálculo no se dice que no hay objetivos: todavía no se sabe.
                listo == null -> Esqueleto {
                    repeat(2) { Hueso(Modifier.fillMaxWidth().height(200.dp)) }
                }
                listo.progresos.isEmpty() -> EstadoVacio(
                    stringResource(R.string.objetivos_vacio_titulo),
                    stringResource(R.string.objetivos_vacio_texto),
                    accion = stringResource(R.string.objetivos_crear) to { editando = NUEVO },
                )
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
                        )
                    }
                }
            }
        }
    }
}

/**
 * Un objetivo en la lista: su nombre, lo que hay de lo que se quiere en una frase, la barra y su ficha: de quién es y qué
 * cuenta, lo que falta, la fecha con lo que hay que apartar al mes y, si se puede decir, a dónde lleva el ritmo. «Editar»
 * lo abre.
 */
@Composable
private fun TarjetaObjetivo(progreso: ProgresoObjetivo, cuentas: List<Cuenta>, nombres: Map<Vista, String>, alEditar: () -> Unit) {
    val objetivo = progreso.objetivo
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
        CabeceraSeccion(objetivo.nombre, accion = { AccionCabecera(stringResource(R.string.objetivos_editar_corto), alPulsar = alEditar) })
        if (progreso.sinCuenta) {
            BandaAviso(stringResource(R.string.objetivos_sin_cuenta))
            return@Column
        }
        Frase(
            if (progreso.cumplido) {
                stringResource(R.string.objetivos_frase_cumplido, progreso.hay.enPantalla())
            } else {
                stringResource(
                    R.string.objetivos_frase,
                    importeEnPantalla(FormatoAnalisis.eurosRedondos(progreso.hay)),
                    importeEnPantalla(FormatoAnalisis.eurosRedondos(objetivo.importe)),
                    stringResource(R.string.objetivos_porcentaje, progreso.porcentaje),
                )
            },
            estilo = MaterialTheme.typography.headlineMedium,
        )
        BarraObjetivo(progreso)
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            if (progreso.cumplido) {
                val deSobra = progreso.hay - objetivo.importe
                if (deSobra.centimos > 0) Dato(stringResource(R.string.objetivos_dato_de_sobra), deSobra.enPantalla())
            } else {
                Dato(stringResource(R.string.objetivos_dato_falta), progreso.falta.enPantalla())
            }
            progreso.plazo?.let { plazo ->
                val fecha = Fechas.corta(plazo.fecha)
                Dato(
                    stringResource(R.string.objetivos_dato_fecha),
                    if (plazo.vencido) stringResource(R.string.objetivos_fecha_pasada, fecha) else fecha,
                    detalle = if (plazo.vencido || progreso.cumplido) {
                        null
                    } else {
                        pluralStringResource(R.plurals.objetivos_quedan_meses, plazo.meses, plazo.meses).replaceFirstChar(Char::uppercaseChar)
                    },
                )
                plazo.alMes?.let { alMes -> Dato(stringResource(R.string.objetivos_dato_al_mes), stringResource(R.string.objetivos_al_mes, alMes.enPantalla())) }
            }
            Dato(stringResource(R.string.objetivos_dato_cuenta), stringResource(R.string.objetivos_de_quien_y_que, nombres.getValue(objetivo.vista), textoQueCuenta(objetivo, cuentas)))
        }
        textoRitmo(progreso)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
