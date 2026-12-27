package es.carteraconjunta.app.notificaciones

import android.content.ClipDescription
import android.os.Build
import android.os.PersistableBundle
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.AlVolverALaPantalla
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.width
import androidx.annotation.StringRes
import es.carteraconjunta.app.ui.componentes.lineaDeLibro
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.FilaMenu
import es.carteraconjunta.app.ui.componentes.Dato
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Frase
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.Hace
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.app.ui.componentes.textoHace
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.notificaciones.ConceptoPuesto
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.SinEntender
import kotlinx.coroutines.flow.map

/**
 * Si este móvil deja leer las notificaciones, mirado otra vez cada vez que se vuelve a la app (el permiso se da fuera,
 * en los ajustes del sistema).
 */
@Composable
fun recordarActivadas(): Boolean {
    val context = LocalContext.current
    var vueltas by remember { mutableIntStateOf(0) }
    AlVolverALaPantalla {
        vueltas++
    }
    return remember(vueltas) { Notificaciones.activadas(context) }
}

/**
 * La línea de estado de la fila «Notificaciones de Trade Republic» del menú de Ajustes: «Activadas · última leída hace
 * 2 h» o «Desactivadas». Va en *Conexiones*, detrás de *Precios*, y abre [PantallaNotificaciones].
 */
@Composable
fun estadoEnAjustes(app: AppConjunta): String {
    val activadas = recordarActivadas()
    val capturas by app.notificaciones.capturas.collectAsStateWithLifecycle()
    val ahora by horaDeAhora()
    val ultima = capturas.ultima
    return when {
        !activadas -> stringResource(R.string.notificaciones_desactivadas)
        ultima == null -> stringResource(R.string.notificaciones_activadas)
        else -> stringResource(R.string.notificaciones_activadas) + " · " + textoHace(Hace.entre(ultima, ahora))
    }
}

/**
 * Ajustes → *Notificaciones de Trade Republic*: si están activadas y la última leída, el botón al ajuste del sistema,
 * qué lee y qué no, dónde se queda, qué hacer si el móvil dice «Ajuste restringido» y, al final, la lista de
 * las que no se han entendido, con su texto para pasar su formato, que se puede copiar y borrar.
 */
@Composable
fun PantallaNotificaciones(app: AppConjunta, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activadas = recordarActivadas()
    val capturas by app.notificaciones.capturas.collectAsStateWithLifecycle()
    val puestos by remember(app) { app.ajustesCompartidos.conPrefijo(ConceptoPuesto.PREFIJO).map { it.size } }
        .collectAsStateWithLifecycle(null)
    val cuentas by remember(app) { app.db.bancos().cuentas() }.collectAsStateWithLifecycle(null)
    val ahora by horaDeAhora()
    var sinAjuste by remember { mutableStateOf(false) }
    val yo = app.preferencias.yo
    val tieneCuenta = cuentas?.any { Cuenta.esTradeRepublic(it.bank) && yo != null && it.owner == Titular.de(yo).id }

    val abrir = { sinAjuste = !Notificaciones.abrirAjusteDelSistema(context) }

    PantallaInterior(
        volverA,
        alVolver,
        modifier,
        titulo = stringResource(R.string.notificaciones_cabecera),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Frase(stringResource(if (activadas) R.string.notificaciones_frase_activadas else R.string.notificaciones_frase_apagadas))
                Text(
                    stringResource(R.string.notificaciones_descripcion),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Con el permiso dado, si Android ha parado el servicio o no llega nada desde hace días: el paso que lo arregla.
            if (activadas) es.carteraconjunta.app.avisos.AvisoLectorParado(app)
        }

        if (activadas) {
            Seccion(stringResource(R.string.notificaciones_como_va)) {
                val ultima = capturas.ultima
                Dato(
                    stringResource(R.string.notificaciones_ultima),
                    if (ultima == null) stringResource(R.string.notificaciones_ninguna) else textoHace(Hace.entre(ultima, ahora)).replaceFirstChar { it.uppercase() },
                    detalle = if (ultima == null) null else nombreFuente(capturas.ultimaFuente),
                )
                val hechos = puestos ?: 0
                if (hechos > 0) Dato(stringResource(R.string.notificaciones_hechos), pluralStringResource(R.plurals.notificaciones_puestos, hechos, hechos))
                val esperan = capturas.entendidas.size
                if (esperan > 0) {
                    Dato(stringResource(R.string.notificaciones_en_espera), pluralStringResource(R.plurals.notificaciones_esperan, esperan, esperan), extra = {
                        // Cuáles son, las últimas primero: así se ve qué se ha leído de cada pago mientras llega su movimiento.
                        capturas.entendidas.sortedByDescending { it.hora }.take(MAX_ESPERAN_A_LA_VISTA).forEach { c ->
                            Text(
                                FormatoNotificaciones.diaYHora(c.hora) + " · " + FormatoNotificaciones.espera(c),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (tieneCuenta == false) {
                            Text(stringResource(R.string.notificaciones_sin_cuenta), style = MaterialTheme.typography.bodySmall, color = Conjunta.colores.atencion)
                        }
                    })
                } else if (tieneCuenta == false) {
                    Dato(stringResource(R.string.notificaciones_en_espera), null, extra = {
                        Text(stringResource(R.string.notificaciones_sin_cuenta), style = MaterialTheme.typography.bodyMedium, color = Conjunta.colores.atencion)
                    })
                }
                FilaMenu(EntradaMenu(stringResource(R.string.notificaciones_cambiar), null, R.drawable.ic_bancos_tarjeta, alAbrir = abrir))
            }
            if (sinAjuste) BandaAviso(stringResource(R.string.notificaciones_sin_ajuste))
        } else {
            // Desactivadas: cómo se activa, paso a paso, cada paso con el botón que lo hace.
            Seccion(stringResource(R.string.notificaciones_como)) {
                PasoActivar(1, stringResource(R.string.notificaciones_paso_1), null) {
                    Boton(onClick = abrir, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.notificaciones_activar))
                    }
                    if (sinAjuste) Text(stringResource(R.string.notificaciones_sin_ajuste), style = MaterialTheme.typography.bodyMedium, color = Conjunta.colores.atencion)
                }
                PasoActivar(2, stringResource(R.string.notificaciones_restringido), stringResource(R.string.notificaciones_restringido_texto)) {
                    BotonContorno(onClick = { Notificaciones.abrirInformacionDeLaApp(context) }) {
                        Text(stringResource(R.string.notificaciones_restringido_abrir))
                    }
                }
            }
        }

        Seccion(stringResource(R.string.notificaciones_que_lee)) {
            Lectura(R.string.notificaciones_lee, R.string.notificaciones_lee_cuales)
            Lectura(R.string.notificaciones_guarda, R.string.notificaciones_lee_que)
            Lectura(R.string.notificaciones_no_lee, R.string.notificaciones_no_otras)
            Lectura(R.string.notificaciones_donde, R.string.notificaciones_donde_movil)
        }

        if (capturas.sinEntender.isNotEmpty()) {
            SinEntenderLista(capturas.sinEntender.sortedByDescending { it.hora }, alBorrar = { app.notificaciones.borrarSinEntender() })
        }
    }
}

/** Una línea de lo que lee y lo que no: qué es, en gris, y al lado, en letra corrida. */
@Composable
private fun Lectura(@StringRes que: Int, @StringRes texto: Int) {
    Dato(stringResource(que), null, extra = { Text(stringResource(texto), style = MaterialTheme.typography.bodyMedium) })
}

/**
 * Un paso de cómo se activa, en su fila: su número en la columna de la izquierda, lo que hay que hacer ([titulo], y su
 * [detalle] si hace falta) y, debajo, el botón que lo hace ([accion]).
 */
@Composable
private fun PasoActivar(numero: Int, titulo: String, detalle: String?, accion: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().lineaDeLibro(columna = false).padding(horizontal = Espacio.margen, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Text(numero.toString(), Modifier.width(20.dp), style = MaterialTheme.typography.headlineMedium)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                if (detalle != null) {
                    Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            accion()
        }
    }
}

/** Cuántas de las que esperan su movimiento se enseñan. */
private const val MAX_ESPERAN_A_LA_VISTA = 10

/** La lista discreta de las notificaciones que no se han entendido: su fecha, su texto, copiar y borrar la lista. */
@Composable
private fun SinEntenderLista(lista: List<SinEntender>, alBorrar: () -> Unit) {
    val context = LocalContext.current
    val copiada = stringResource(R.string.notificaciones_copiada)
    Seccion(stringResource(R.string.notificaciones_sin_entender), subtitulo = stringResource(R.string.notificaciones_sin_entender_texto)) {
        lista.forEach { s ->
            Row(
                Modifier.fillMaxWidth().lineaDeLibro(columna = false).padding(start = Espacio.margen, end = Espacio.margen - 8.dp, top = Espacio.s, bottom = Espacio.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    // Tal cual, salvo el espacio de antes del €, que no se parte: «3,00» y el símbolo solo en la línea siguiente.
                    Text(s.texto.replace(" €", "\u00A0€"), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        FormatoNotificaciones.diaYHora(s.hora) + " · " + nombreFuente(s.fuente),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val descripcion = stringResource(R.string.notificaciones_copiar_descripcion)
                BotonTexto(
                    onClick = {
                        copiar(context, s.texto)
                        Toast.makeText(context, copiada, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = descripcion },
                ) { Text(stringResource(R.string.notificaciones_copiar)) }
            }
        }
        BotonTexto(
            onClick = alBorrar,
            modifier = Modifier.padding(horizontal = Espacio.margen - 8.dp, vertical = Espacio.xs).heightIn(min = 48.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
        ) { Text(stringResource(R.string.notificaciones_borrar_lista)) }
    }
}

private fun copiar(context: Context, texto: String) {
    val portapapeles = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val copia = ClipData.newPlainText("notificacion", texto)
    // Lleva un comercio y un importe: que Android no lo enseñe en el aviso de «copiado».
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        copia.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    portapapeles.setPrimaryClip(copia)
}

/** «Trade Republic» o «Google Wallet». */
@Composable
internal fun nombreFuente(id: String?): String = when (FuenteNotificacion.deId(id)) {
    FuenteNotificacion.GOOGLE_WALLET -> stringResource(R.string.notificaciones_fuente_wallet)
    else -> stringResource(R.string.notificaciones_fuente_tr)
}

/** El nombre de la otra persona, para decir de qué móvil llegan los conceptos de su cuenta. */
internal fun otraPersona(app: AppConjunta, titular: String): String? =
    Persona.entries.firstOrNull { Titular.de(it).id == titular }?.let(app.preferencias::nombre)
