package es.carteraconjunta.app.notificaciones

import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.core.notificaciones.ConceptoDeNotificacion
import es.carteraconjunta.core.notificaciones.Capturada
import es.carteraconjunta.core.Dinero
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.notificaciones.ConceptoPuesto
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Instant

internal object FormatoNotificaciones {
    /** `10 oct, 13:42` (`10 oct 2025, 13:42` si no es de este año), en hora de Madrid. */
    fun diaYHora(hora: Long): String {
        val momento = Instant.ofEpochMilli(hora).atZone(Fechas.MADRID)
        return Formato.fecha(momento.toLocalDate(), Fechas.deMadrid(Instant.now())) + ", " + "%02d:%02d".format(momento.hour, momento.minute)
    }

    /**
     * Lo leído de una notificación que espera su movimiento: el concepto que pondrá y su importe con signo
     * («Pago con tarjeta · Anthropic · -21,78 €»). En otra moneda, el importe con su código («-25,00 USD»).
     */
    fun espera(c: Capturada): String {
        val leida = c.leida() ?: return c.moneda
        val signo = if (leida.tipo.signo < 0) "-" else if (leida.tipo.signo > 0) "+" else ""
        val importe = if (c.moneda == "EUR") Dinero(c.centimos).formatear() else Dinero(c.centimos).formatear().removeSuffix("\u00A0€") + "\u00A0" + c.moneda
        return ConceptoDeNotificacion.de(leida) + " · " + signo + importe
    }
}

// ---- El detalle de un movimiento ----

/**
 * El concepto que puso una notificación en el movimiento [id] de [cuentaId], y cada cambio; null si no lo puso ninguna.
 * Viaja entre los móviles: el otro también lo enseña.
 */
@Composable
fun recordarConceptoPuesto(app: AppConjunta, cuentaId: String, id: String): ConceptoPuesto? {
    val flujo = remember(app, cuentaId, id) { app.ajustesCompartidos.valor(ConceptoPuesto.id(cuentaId, id)).map(ConceptoPuesto::deTexto) }
    return flujo.collectAsStateWithLifecycle(null).value
}

/**
 * La fila del detalle de un movimiento que dice de dónde salió su concepto: «Según la notificación de Trade Republic del
 * 10 oct, 13:42». Solo si el concepto del movimiento sigue siendo el que puso la notificación ([descripcion]): si luego
 * lo cambió el banco o el CSV, no pinta nada.
 *
 * Está hecha para ir como una fila más de la tarjeta del detalle (`movimientos/HojaDetalle.kt`), con el mismo relleno
 * que sus filas: detrás de la de la cuenta, con su separador delante.
 */
@Composable
fun FilaConceptoDeNotificacion(puesto: ConceptoPuesto, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = Espacio.l, vertical = Espacio.m).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(R.drawable.ic_avisos, MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.notificaciones_detalle_etiqueta),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.notificaciones_detalle_valor, nombreFuente(puesto.fuente), FormatoNotificaciones.diaYHora(puesto.hora)),
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

/**
 * Las notificaciones de este móvil que esperan su movimiento y se pueden poner a mano en el movimiento [id] de [cuentaId]
 * ([RepositorioNotificaciones.candidatas]), y cada cambio de lo guardado. Vacío si el movimiento tiene texto ([sinTexto]
 * false) o no es de la cuenta de Trade Republic de quien usa este móvil. Se mira fuera del hilo de la pantalla.
 */
@Composable
fun recordarEnEspera(app: AppConjunta, cuentaId: String, id: String, sinTexto: Boolean): List<Capturada> {
    val calculo = LocalCalculo.current
    val flujo = remember(app, cuentaId, id, sinTexto, calculo) {
        if (!sinTexto) {
            flowOf(emptyList())
        } else {
            app.notificaciones.capturas.map { app.notificaciones.candidatas(it, cuentaId, id) }.flowOn(calculo)
        }
    }
    return flujo.collectAsStateWithLifecycle(emptyList()).value
}

/** Si [puesto] es de dónde sale la [descripcion] que tiene ahora el movimiento. */
fun esDeEsteConcepto(puesto: ConceptoPuesto?, descripcion: String): Boolean = puesto != null && puesto.descripcion == descripcion.trim()

// ---- La pantalla de una cuenta de Trade Republic ----

/** Lo que dice la pantalla de una cuenta de Trade Republic de sus movimientos sin concepto. */
class SinConcepto(
    /** Movimientos de los últimos 30 días sin ningún texto. */
    val cuantos: Int,
    /** Si la cuenta es de quien usa este móvil: sus notificaciones llegan aquí. */
    val esMia: Boolean,
    val activadas: Boolean,
    /** Si toca proponer activarlas (una vez: hasta «Ahora no» o hasta activarlas). */
    val proponer: Boolean,
    /** El nombre del titular, si la cuenta es de la otra persona. */
    val otro: String?,
)

/**
 * Cuántos movimientos de los últimos 30 días de [cuenta] siguen sin concepto, y si proponer leer las notificaciones.
 * null si no es de Trade Republic, si no queda ninguno o mientras se cuenta: entonces no se pinta nada.
 */
@Composable
fun recordarSinConcepto(app: AppConjunta, cuenta: CuentaE): SinConcepto? {
    if (!Cuenta.esTradeRepublic(cuenta.bank)) return null
    val calculo = LocalCalculo.current
    val desde = remember { es.carteraconjunta.app.AppConjunta.hoyMadridFecha().minusDays(DIAS_CUENTA).toString() }
    val flujo = remember(app, cuenta.id, desde, calculo) {
        app.db.bancos().movimientosVivosDesde(cuenta.id, desde)
            .map { lista -> lista.count { RepositorioNotificaciones.sinTexto(it) && it.bankCode == null && it.mcc == null } }
            .flowOn(calculo)
    }
    val cuantos = flujo.collectAsStateWithLifecycle(null).value ?: return null
    val activadas = recordarActivadas()
    val cerrada by app.preferenciasNotificaciones.propuestaCerrada.collectAsStateWithLifecycle()
    if (cuantos == 0) return null
    val yo = app.preferencias.yo
    val esMia = yo != null && cuenta.owner == Titular.de(yo).id
    return SinConcepto(
        cuantos = cuantos,
        esMia = esMia,
        activadas = activadas,
        proponer = esMia && !activadas && !cerrada,
        otro = if (esMia) null else otraPersona(app, cuenta.owner),
    )
}

/**
 * El aviso de la pantalla de una cuenta de Trade Republic: cuántos movimientos de los últimos 30 días siguen sin concepto
 * y, si la cuenta es de quien usa este móvil y no lee las notificaciones, la propuesta de leerlas, una vez y sin
 * insistir: con «Ahora no» se queda en una línea con un botón pequeño. Va justo debajo de la cabecera de la cuenta (con
 * los avisos de su conexión), solo si [recordarSinConcepto] no es null.
 */
@Composable
fun AvisoSinConcepto(app: AppConjunta, estado: SinConcepto, modifier: Modifier = Modifier) {
    var dialogo by rememberSaveable { mutableStateOf(false) }
    val cuantos = pluralStringResource(R.plurals.notificaciones_cuenta_sin_concepto, estado.cuantos, estado.cuantos)
    Tarjeta(modifier, relleno = Espacio.l, separacion = Espacio.s) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(R.drawable.ic_avisos, MaterialTheme.colorScheme.primary, tamano = 36.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(cuantos, style = MaterialTheme.typography.titleSmall)
                val explicacion = when {
                    !estado.esMia -> estado.otro?.let { stringResource(R.string.notificaciones_cuenta_otro_movil, it) }
                    estado.activadas -> stringResource(R.string.notificaciones_cuenta_se_completan)
                    else -> stringResource(R.string.notificaciones_cuenta_sin_activar)
                }
                if (explicacion != null) {
                    Text(explicacion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (estado.esMia && !estado.activadas) {
            Row(
                Modifier.fillMaxWidth().padding(start = 36.dp + Espacio.m),
                horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (estado.proponer) {
                    BotonContorno(onClick = { dialogo = true }) { Text(stringResource(R.string.notificaciones_cuenta_activar)) }
                    BotonTexto(onClick = { app.preferenciasNotificaciones.cerrarPropuesta() }) {
                        Text(stringResource(R.string.notificaciones_cuenta_ahora_no))
                    }
                } else {
                    BotonTexto(onClick = { dialogo = true }) {
                        Icon(painterResource(R.drawable.ic_avisos), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.notificaciones_cuenta_activar), Modifier.padding(start = Espacio.s))
                    }
                }
            }
        }
    }
    if (dialogo) {
        DialogoActivar(
            alAbrir = {
                dialogo = false
                app.preferenciasNotificaciones.cerrarPropuesta()
            },
            alCancelar = { dialogo = false },
        )
    }
}

/** Qué lee la app, en corto, antes de abrir el ajuste del sistema. */
@Composable
private fun DialogoActivar(alAbrir: () -> Unit, alCancelar: () -> Unit) {
    val context = LocalContext.current
    DialogoConfirmar(
        titulo = stringResource(R.string.notificaciones_dialogo_titulo),
        texto = stringResource(R.string.notificaciones_dialogo_texto),
        confirmar = stringResource(R.string.notificaciones_dialogo_abrir),
        alConfirmar = {
            Notificaciones.abrirAjusteDelSistema(context)
            alAbrir()
        },
        cancelar = stringResource(R.string.notificaciones_dialogo_cancelar),
        alCancelar = alCancelar,
    )
}

private const val DIAS_CUENTA = 30L
