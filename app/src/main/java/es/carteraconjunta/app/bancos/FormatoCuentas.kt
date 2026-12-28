package es.carteraconjunta.app.bancos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Dato
import es.carteraconjunta.app.ui.componentes.FichaIcono
import es.carteraconjunta.app.ui.componentes.alineadoConPrimeraLinea
import es.carteraconjunta.app.ui.componentes.vistaDe
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.ReglasEstado
import es.carteraconjunta.core.banco.NombreCuenta
import es.carteraconjunta.core.banco.TiempoDicho
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Titular
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.delay

/*
 * Cómo se dice lo de una cuenta en la tarjeta de Inicio, en la lista de cuentas y en la pantalla de una cuenta: su
 * nombre, su banco, el plazo de su permiso y lo que hay que avisar de ella.
 */

/** Lo que hay que avisar de una cuenta. Sin aviso, todo va bien. */
internal sealed interface AvisoCuenta {
    /** Al permiso le quedan [dias] días (1 como poco): toca renovarlo. */
    data class PorCaducar(val dias: Int) : AvisoCuenta

    /** El permiso ha caducado o el banco lo ha revocado: la cuenta ya no se lee. */
    data object Caducada : AvisoCuenta

    /** La última lectura falló por la clave o la aplicación de Enable Banking. */
    data object Error : AvisoCuenta

    /** El permiso parece bueno, pero nadie la lee desde [desde]. */
    data class SinLeer(val desde: LocalDate) : AvisoCuenta
}

/** Fechas y plazos de las cuentas, en hora de Madrid. */
internal object FormatoCuentas {
    private const val DIA_MS = 24L * 60 * 60 * 1000

    fun fecha(ms: Long): String = Fechas.corta(Instant.ofEpochMilli(ms).atZone(AppConjunta.MADRID).toLocalDate())

    /** Días que le quedan al permiso, redondeando hacia arriba; 0 si ya caducó. */
    fun diasRestantes(hasta: Long, ahora: Long): Int =
        if (hasta <= ahora) 0 else ((hasta - ahora + DIA_MS - 1) / DIA_MS).toInt()

    /** A partir de cuántos días se avisa de renovar (el aviso de la fase 11 salta a los 14). */
    const val DIAS_AVISO = 14

    /**
     * Lo que hay que avisar de [cuenta] a la hora [ahora], o null si no hay nada: lo del permiso ([avisoDelPermiso]) y, si
     * está bien o solo está por caducar, que lleva días sin leerse.
     */
    fun aviso(cuenta: CuentaE, ahora: Long): AvisoCuenta? {
        val delPermiso = avisoDelPermiso(cuenta, ahora)
        if (delPermiso == AvisoCuenta.Caducada || delPermiso == AvisoCuenta.Error) return delPermiso
        val sinLeer = cuenta.lastSync?.takeIf { ReglasEstado.diasSinLeer(it, ahora) != null }
        return sinLeer?.let { AvisoCuenta.SinLeer(Fechas.deMadrid(Instant.ofEpochMilli(it))) } ?: delPermiso
    }

    /**
     * El permiso caducado (lo diga el estado de la cuenta o su fecha), una lectura que falló por la clave, o un permiso al
     * que le quedan [DIAS_AVISO] días o menos.
     */
    fun avisoDelPermiso(cuenta: CuentaE, ahora: Long): AvisoCuenta? {
        val dias = cuenta.consentUntil?.let { diasRestantes(it, ahora) }
        return when {
            cuenta.status == EstadoCuenta.CADUCADA.id -> AvisoCuenta.Caducada
            cuenta.status == EstadoCuenta.ERROR.id -> AvisoCuenta.Error
            dias == 0 -> AvisoCuenta.Caducada
            dias != null && dias <= DIAS_AVISO -> AvisoCuenta.PorCaducar(dias)
            else -> null
        }
    }

    /** El alias que le pusisteis o, si no tiene, el nombre que le da el banco. */
    fun nombre(cuenta: CuentaE): String = cuenta.alias?.takeIf { it.isNotBlank() } ?: nombreDelBanco(cuenta)

    /** El nombre que le da el banco, sin códigos del tipo de cuenta («checking_account»): ver [NombreCuenta]. */
    fun nombreDelBanco(cuenta: CuentaE): String = NombreCuenta.legible(cuenta.name, cuenta.bank)

    /** Trade Republic es un bróker: lleva otro icono. */
    fun esBroker(cuenta: CuentaE): Boolean = cuenta.bank.contains("Trade Republic", ignoreCase = true)

    /** `hace 35 minutos`, `ayer a las 20:10`… ([TiempoDicho]). */
    fun hace(ms: Long, ahora: Long): String = TiempoDicho.hace(Instant.ofEpochMilli(ms), Instant.ofEpochMilli(ahora))
}

/**
 * La hora de ahora para pintar plazos y «hace cuánto». Se refresca sola cada minuto, para que «hace 35 minutos» no se
 * quede viejo con la pantalla abierta. Es la del móvil, no la que sella los cambios.
 */
@Composable
internal fun ahoraVivo(): Long {
    val ahora by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(MINUTO_MS)
            value = System.currentTimeMillis()
        }
    }
    return ahora
}

private const val MINUTO_MS = 60_000L

/** `Ibercaja ···7740`, o solo el banco si no se conocen las últimas cifras. Nunca el IBAN entero. */
@Composable
internal fun bancoYCifras(cuenta: CuentaE): String =
    cuenta.ibanLast4?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.bancos_iban, cuenta.bank, it) } ?: cuenta.bank

/** La ficha de una cuenta, del color de quien es: el banco y el nombre van escritos al lado. */
@Composable
internal fun IconoCuenta(cuenta: CuentaE, modifier: Modifier = Modifier) {
    FichaIcono(if (FormatoCuentas.esBroker(cuenta)) R.drawable.ic_cat_efectivo else R.drawable.ic_cuentas, Conjunta.colores.de(vistaDe(Titular.deId(cuenta.owner))), modifier)
}

/** Nombre que se enseña de un titular. */
@Composable
internal fun nombreTitular(t: Titular, nombre: (Persona) -> String): String = when (t) {
    Titular.P1 -> nombre(Persona.P1)
    Titular.P2 -> nombre(Persona.P2)
    Titular.CONJUNTA -> stringResource(R.string.bancos_conjunta)
}

/** El aviso en una línea, para la fila de una cuenta. */
@Composable
internal fun textoAviso(aviso: AvisoCuenta): String = when (aviso) {
    is AvisoCuenta.PorCaducar -> pluralStringResource(R.plurals.bancos_aviso_por_caducar, aviso.dias, aviso.dias)
    AvisoCuenta.Caducada -> stringResource(R.string.bancos_aviso_caducada)
    AvisoCuenta.Error -> stringResource(R.string.bancos_aviso_error)
    is AvisoCuenta.SinLeer -> stringResource(R.string.bancos_aviso_sin_leer, diaSinLeer(aviso.desde))
}

/** El aviso de una cuenta en su fila: un icono y una línea en rosa, que dicen lo que pasa sin depender del color. */
@Composable
internal fun LineaAviso(aviso: AvisoCuenta, modifier: Modifier = Modifier) {
    val color = Conjunta.colores.atencion
    Row(modifier, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Icon(
            painterResource(R.drawable.ic_error_circulo),
            contentDescription = null,
            tint = color,
            modifier = Modifier.alineadoConPrimeraLinea(MaterialTheme.typography.bodySmall, 14.dp).size(14.dp),
        )
        Text(textoAviso(aviso), style = MaterialTheme.typography.bodySmall, color = color, maxLines = 2)
    }
}

/**
 * El plazo del permiso del banco en una fila: con su marca si va bien; si hay que renovarlo, en rosa, con el
 * icono de aviso y la frase que lo dice.
 */
@Composable
internal fun EstadoPermiso(cuenta: CuentaE, ahora: Long, modifier: Modifier = Modifier) {
    val aviso = FormatoCuentas.avisoDelPermiso(cuenta, ahora)
    val renovar = aviso != null
    val hasta = cuenta.consentUntil
    val vigente = hasta?.takeIf { aviso != AvisoCuenta.Caducada }
    val texto = when {
        aviso == AvisoCuenta.Caducada -> stringResource(R.string.bancos_permiso_caducado)
        vigente != null -> stringResource(R.string.bancos_permiso_hasta, FormatoCuentas.fecha(vigente))
        else -> stringResource(R.string.bancos_permiso_sin_fecha)
    }
    Dato(
        stringResource(R.string.bancos_permiso),
        texto,
        modifier,
        detalle = vigente?.let { FormatoCuentas.diasRestantes(it, ahora) }?.let { pluralStringResource(R.plurals.bancos_permiso_quedan, it, it) },
        extra = if (renovar) {
            { Text(stringResource(R.string.bancos_permiso_renovar), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Conjunta.colores.atencion) }
        } else {
            null
        },
    )
}
