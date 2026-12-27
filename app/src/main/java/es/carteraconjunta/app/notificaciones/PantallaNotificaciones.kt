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
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.alineadoConPrimeraLinea
import es.carteraconjunta.app.ui.componentes.Hace
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorBaldosa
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
 * qué lee y qué no, dónde se queda, qué hacer si el móvil dice «Ajuste restringido» y, discreta al final, la lista de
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
        titulo = stringResource(R.string.notificaciones_titulo),
        descripcion = stringResource(R.string.notificaciones_descripcion),
    ) {
        Tarjeta(separacion = Espacio.l) {
            Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                IconoCirculo(
                    if (activadas) R.drawable.ic_check_circulo else R.drawable.ic_bancos_tarjeta,
                    if (activadas) Conjunta.colores.positivo else Conjunta.colores.atencion,
                    tamano = 48.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(if (activadas) R.string.notificaciones_activadas else R.string.notificaciones_desactivadas),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    val ultima = capturas.ultima
                    Text(
                        when {
                            !activadas -> stringResource(R.string.notificaciones_apagadas)
                            ultima == null -> stringResource(R.string.notificaciones_ninguna)
                            else -> stringResource(R.string.notificaciones_ultima, textoHace(Hace.entre(ultima, ahora)), nombreFuente(capturas.ultimaFuente))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val esperan = capturas.entendidas.size
            val hechos = puestos ?: 0
            if (esperan > 0 || hechos > 0) {
                // Lo que ya ha hecho y lo que tiene pendiente, juntos en una baldosa.
                Column(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.m),
                    verticalArrangement = Arrangement.spacedBy(Espacio.s),
                ) {
                    if (hechos > 0) {
                        Punto(R.drawable.ic_check, Conjunta.colores.positivo, pluralStringResource(R.plurals.notificaciones_puestos, hechos, hechos))
                    }
                    if (esperan > 0) {
                        Punto(R.drawable.ic_calendario, MaterialTheme.colorScheme.onSurfaceVariant, pluralStringResource(R.plurals.notificaciones_esperan, esperan, esperan))
                        // Cuáles son, las últimas primero: así se ve qué se ha leído de cada pago mientras llega su movimiento.
                        capturas.entendidas.sortedByDescending { it.hora }.take(MAX_ESPERAN_A_LA_VISTA).forEach { c ->
                            Text(
                                FormatoNotificaciones.diaYHora(c.hora) + " · " + FormatoNotificaciones.espera(c),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 18.dp + Espacio.m),
                            )
                        }
                    }
                }
            }
            // Con el permiso dado, si Android ha parado el servicio o no llega nada desde hace días: el paso que lo arregla.
            if (activadas) es.carteraconjunta.app.avisos.AvisoLectorParado(app)
            if (activadas && tieneCuenta == false) {
                Punto(R.drawable.ic_info, Conjunta.colores.atencion, stringResource(R.string.notificaciones_sin_cuenta), pequena = true)
            }
            if (activadas) {
                BotonContorno(onClick = abrir, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.notificaciones_cambiar))
                }
                if (sinAjuste) BandaAviso(stringResource(R.string.notificaciones_sin_ajuste))
            }
        }

        // Desactivadas: cómo se activa, paso a paso, cada paso con el botón que lo hace.
        if (!activadas) {
            Tarjeta(separacion = Espacio.l) {
                CabeceraSeccion(stringResource(R.string.notificaciones_como), icono = R.drawable.ic_pasos)
                PasoActivar(1, stringResource(R.string.notificaciones_paso_1), null) {
                    Boton(onClick = abrir, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.notificaciones_activar))
                    }
                    if (sinAjuste) BandaAviso(stringResource(R.string.notificaciones_sin_ajuste))
                }
                PasoActivar(2, stringResource(R.string.notificaciones_restringido), stringResource(R.string.notificaciones_restringido_texto)) {
                    BotonContorno(
                        onClick = { Notificaciones.abrirInformacionDeLaApp(context) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.notificaciones_restringido_abrir)) }
                }
                PasoActivar(3, stringResource(R.string.notificaciones_paso_3), null)
            }
        }

        Tarjeta {
            CabeceraSeccion(stringResource(R.string.notificaciones_que_lee), icono = R.drawable.ic_info)
            Punto(R.drawable.ic_check, Conjunta.colores.positivo, stringResource(R.string.notificaciones_lee_cuales))
            Punto(R.drawable.ic_check, Conjunta.colores.positivo, stringResource(R.string.notificaciones_lee_que))
            Punto(R.drawable.ic_quitar, MaterialTheme.colorScheme.onSurfaceVariant, stringResource(R.string.notificaciones_no_otras))
            Punto(R.drawable.ic_quitar, MaterialTheme.colorScheme.onSurfaceVariant, stringResource(R.string.notificaciones_no_pin))
        }

        Tarjeta {
            CabeceraSeccion(stringResource(R.string.notificaciones_donde), icono = R.drawable.ic_candado)
            Punto(R.drawable.ic_check, Conjunta.colores.positivo, stringResource(R.string.notificaciones_donde_movil))
            Punto(R.drawable.ic_check, Conjunta.colores.positivo, stringResource(R.string.notificaciones_donde_otro))
            Punto(R.drawable.ic_check, Conjunta.colores.positivo, stringResource(R.string.notificaciones_donde_internet))
        }

        if (capturas.sinEntender.isNotEmpty()) {
            SinEntenderLista(capturas.sinEntender.sortedByDescending { it.hora }, alBorrar = { app.notificaciones.borrarSinEntender() })
        }
    }
}

/**
 * Un paso de cómo se activa: su número en una pastilla, lo que hay que hacer ([titulo], y su [detalle] si hace falta) y,
 * debajo, el botón que lo hace ([accion]).
 */
@Composable
private fun PasoActivar(numero: Int, titulo: String, detalle: String?, accion: (@Composable () -> Unit)? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        Box(
            Modifier
                .alineadoConPrimeraLinea(MaterialTheme.typography.titleSmall, 24.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(numero.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                if (detalle != null) {
                    Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            accion?.invoke()
        }
    }
}

/** Cuántas de las que esperan su movimiento se enseñan. */
private const val MAX_ESPERAN_A_LA_VISTA = 10

/** Una línea de una lista con su icono pequeño delante. Con [pequena], en letra de detalle. */
@Composable
private fun Punto(@DrawableRes icono: Int, color: Color, texto: String, pequena: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m), verticalAlignment = Alignment.Top) {
        Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.padding(top = 2.dp).size(18.dp))
        Text(
            texto,
            style = if (pequena) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

/** La lista discreta de las notificaciones que no se han entendido: su fecha, su texto, copiar y borrar la lista. */
@Composable
private fun SinEntenderLista(lista: List<SinEntender>, alBorrar: () -> Unit) {
    val context = LocalContext.current
    val copiada = stringResource(R.string.notificaciones_copiada)
    Column(Modifier.fillMaxWidth().padding(top = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Text(
            stringResource(R.string.notificaciones_sin_entender),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.notificaciones_sin_entender_texto),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            lista.forEachIndexed { i, s ->
                if (i > 0) Separador(Modifier.padding(horizontal = Espacio.relleno))
                Row(
                    Modifier.fillMaxWidth().padding(start = Espacio.relleno, end = Espacio.xs, top = Espacio.m, bottom = Espacio.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            FormatoNotificaciones.diaYHora(s.hora) + " · " + nombreFuente(s.fuente),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(s.texto, style = MaterialTheme.typography.bodySmall)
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
        }
        BotonTexto(
            onClick = alBorrar,
            modifier = Modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
        ) {
            Icon(painterResource(R.drawable.ic_papelera), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.notificaciones_borrar_lista), Modifier.padding(start = Espacio.s))
        }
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
