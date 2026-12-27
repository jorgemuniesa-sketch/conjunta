package es.carteraconjunta.app.objetivos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.alineadoConPrimeraLinea
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.IconoCirculo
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
        modifier
            .fillMaxSize()
            .verticalScroll(desplazamiento)
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.s, bottom = Espacio.xxl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            // Arriba, la vuelta y, al otro lado, la acción de la pantalla: el título queda entero debajo.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BotonVolver(stringResource(R.string.inicio), alVolver)
                Spacer(Modifier.weight(1f))
                if (listo != null && listo.progresos.isNotEmpty()) {
                    BotonContorno(onClick = { editando = NUEVO }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(painterResource(R.drawable.ic_anadir), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.objetivos_anadir), Modifier.padding(start = Espacio.s))
                    }
                }
            }
            TituloPantalla(stringResource(R.string.inicio_tarjeta_objetivos), descripcion = stringResource(R.string.objetivos_ayuda))
        }
        when {
            // Mientras llega el primer cálculo no se dice que no hay objetivos: todavía no se sabe.
            listo == null -> Esqueleto {
                repeat(2) { Hueso(Modifier.fillMaxWidth().height(232.dp), MaterialTheme.shapes.large) }
            }
            listo.progresos.isEmpty() -> Tarjeta {
                EstadoVacio(
                    stringResource(R.string.objetivos_vacio_titulo),
                    stringResource(R.string.objetivos_vacio_texto),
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
                    )
                }
            }
        }
    }
}

/**
 * Un objetivo en la lista: su dibujo, el nombre y de quién es y qué cuenta; lo que hay (grande, con los céntimos
 * pequeños) de lo que se quiere y el tanto por ciento; la barra; y en baldosa lo que falta, la fecha con lo que hay que
 * apartar al mes y, si se puede decir, a dónde lleva el ritmo. Tocarla lo edita.
 */
@Composable
private fun TarjetaObjetivo(progreso: ProgresoObjetivo, cuentas: List<Cuenta>, nombres: Map<Vista, String>, alEditar: () -> Unit) {
    val objetivo = progreso.objetivo
    val color = colorDelProgreso(progreso)
    Tarjeta(alTocar = alEditar, separacion = Espacio.l) {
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
            BandaAviso(stringResource(R.string.objetivos_sin_cuenta))
            return@Tarjeta
        }

        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(end = Espacio.s), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextoImporte(progreso.hay.enPantalla(), estilo = MaterialTheme.typography.headlineMedium)
                    Text(
                        stringResource(R.string.objetivos_de_importe, objetivo.importe.enPantalla()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (progreso.cumplido) {
                    MarcaConseguido(Modifier.padding(bottom = 2.dp))
                } else {
                    // En su color pero en la letra de las filas: la cifra grande de la tarjeta es lo que hay.
                    Text(
                        stringResource(R.string.objetivos_porcentaje, progreso.porcentaje),
                        Modifier.padding(bottom = 2.dp),
                        style = MaterialTheme.typography.titleMedium,
                        color = color,
                    )
                }
            }
            BarraObjetivo(progreso, alto = 10.dp)
        }

        Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.m),
            verticalArrangement = Arrangement.spacedBy(Espacio.s),
        ) {
            if (progreso.cumplido) {
                val deSobra = progreso.hay - objetivo.importe
                if (deSobra.centimos > 0) {
                    FilaDato(stringResource(R.string.objetivos_dato_de_sobra), deSobra.enPantalla(), color = MaterialTheme.colorScheme.onSurface)
                }
            } else {
                FilaDato(stringResource(R.string.objetivos_dato_falta), progreso.falta.enPantalla())
            }
            progreso.plazo?.let { plazo ->
                val fecha = Fechas.corta(plazo.fecha)
                // La fecha y, debajo y en pequeño, cuánto queda: mejor que una sola línea que se parte por cualquier sitio.
                DatoObjetivo(
                    stringResource(R.string.objetivos_dato_fecha),
                    if (plazo.vencido) stringResource(R.string.objetivos_fecha_pasada, fecha) else fecha,
                    color = if (plazo.vencido && !progreso.cumplido) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurface,
                    debajo = if (plazo.vencido || progreso.cumplido) {
                        null
                    } else {
                        pluralStringResource(R.plurals.objetivos_quedan_meses, plazo.meses, plazo.meses).replaceFirstChar(Char::uppercaseChar)
                    },
                )
                plazo.alMes?.let { alMes ->
                    DatoObjetivo(
                        stringResource(R.string.objetivos_dato_al_mes),
                        stringResource(R.string.objetivos_al_mes, alMes.enPantalla()),
                        // En tinta: el pino es para lo que se toca y el verde para lo que se gana; esto es lo que hay que ahorrar.
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            textoRitmo(progreso)?.let { NotaDeRitmo(it) }
        }
    }
}

/**
 * Una fila etiqueta–valor de la baldosa de un objetivo, como [FilaDato] pero para valores que pueden ser largos: la
 * etiqueta y el valor se reparten la fila, el valor va siempre pegado a la derecha (como las demás cifras) y se parte en
 * dos líneas si no cabe. Con [debajo], una línea pequeña bajo el valor (cuánto queda hasta la fecha).
 */
@Composable
private fun DatoObjetivo(etiqueta: String, valor: String, color: Color, debajo: String? = null) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Text(
            etiqueta,
            Modifier.weight(1f).padding(end = Espacio.m),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(
                valor,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = color,
                textAlign = TextAlign.End,
            )
            if (debajo != null) {
                Text(debajo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
            }
        }
    }
}

/** La frase del ritmo, aparte de las cifras: es una cuenta con lo pasado y no una cifra del objetivo. */
@Composable
private fun NotaDeRitmo(texto: String) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Separador()
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Icon(
                painterResource(R.drawable.ic_grafico),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alineadoConPrimeraLinea(MaterialTheme.typography.bodySmall, 16.dp).size(16.dp),
            )
            Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
