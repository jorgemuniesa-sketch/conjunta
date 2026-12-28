package es.carteraconjunta.app.sincronizacion

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import es.carteraconjunta.app.R

/*
 * Lo que se dice cuando algo no sale al buscar al otro móvil y el ajuste de Android que lo arregla.
 */

/** Un ajuste de Android que arregla un camino, con el texto de su botón. */
internal enum class Arreglo(@StringRes val texto: Int) {
    ACTIVAR_BLUETOOTH(R.string.sinc_activar_bluetooth),
    ABRIR_BLUETOOTH(R.string.sinc_abrir_bluetooth),
    UBICACION(R.string.sinc_abrir_ubicacion),
    PERMISOS(R.string.sinc_abrir_permisos),
    GOOGLE_PLAY(R.string.sinc_abrir_google_play),
    WIFI(R.string.sinc_abrir_wifi),
}

/** El ajuste que arregla [camino], o null si no hay uno (entonces basta con volver a probar, o con ir por el otro). */
internal fun arreglo(camino: Camino): Arreglo? = when (camino.motivo) {
    MotivoFallo.BLUETOOTH_APAGADO -> Arreglo.ACTIVAR_BLUETOOTH
    MotivoFallo.BLUETOOTH_ERROR -> Arreglo.ABRIR_BLUETOOTH
    MotivoFallo.UBICACION_APAGADA -> Arreglo.UBICACION
    MotivoFallo.SIN_PERMISO, MotivoFallo.NEARBY -> Arreglo.PERMISOS
    MotivoFallo.GOOGLE_PLAY -> Arreglo.GOOGLE_PLAY
    MotivoFallo.SIN_WIFI -> Arreglo.WIFI
    null, MotivoFallo.NO_ENCONTRADO, MotivoFallo.NO_CONECTA -> if (camino.ubicacionApagada) Arreglo.UBICACION else null
    else -> null
}

/** Cómo va el [camino] por [via], en una línea: buscando, o qué le falta. */
@Composable
internal fun textoCamino(via: Via, camino: Camino): String = stringResource(
    when (camino.motivo) {
        null -> if (camino.ubicacionApagada) R.string.sinc_camino_buscando_sin_ubicacion else R.string.sinc_camino_buscando
        MotivoFallo.BLUETOOTH_APAGADO -> R.string.sinc_camino_apagado
        MotivoFallo.BLUETOOTH_ERROR -> R.string.sinc_camino_no_responde
        MotivoFallo.UBICACION_APAGADA -> R.string.sinc_camino_pide_ubicacion
        MotivoFallo.SIN_PERMISO -> R.string.sinc_camino_sin_permiso
        MotivoFallo.GOOGLE_PLAY -> R.string.sinc_camino_google_play
        MotivoFallo.OTRA_APP -> R.string.sinc_camino_otra_app
        MotivoFallo.FALLO_GOOGLE -> R.string.sinc_camino_google
        MotivoFallo.SIN_WIFI -> R.string.sinc_camino_sin_wifi
        MotivoFallo.NO_CONECTA -> if (via == Via.WIFI) R.string.sinc_camino_no_conecta_wifi else R.string.sinc_camino_no_conecta
        MotivoFallo.NO_ENCONTRADO -> when {
            via == Via.WIFI -> R.string.sinc_camino_no_aparece_wifi
            camino.ubicacionApagada -> R.string.sinc_camino_no_aparece_sin_ubicacion
            else -> R.string.sinc_camino_no_aparece
        }
        else -> R.string.sinc_camino_no_empieza
    },
)

/** Abre el ajuste de Android de [arreglo]; si ese móvil no lo tiene, los ajustes generales. */
internal fun abrir(context: Context, arreglo: Arreglo) {
    val intent = when (arreglo) {
        Arreglo.ACTIVAR_BLUETOOTH, Arreglo.ABRIR_BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        Arreglo.UBICACION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        Arreglo.PERMISOS -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        Arreglo.WIFI -> Intent(Settings.ACTION_WIFI_SETTINGS)
        Arreglo.GOOGLE_PLAY -> Intent(Intent.ACTION_VIEW, "market://details?id=$SERVICIOS_GOOGLE".toUri())
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        val ajustes = if (arreglo == Arreglo.GOOGLE_PLAY) {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", SERVICIOS_GOOGLE, null))
        } else {
            Intent(Settings.ACTION_SETTINGS)
        }
        try {
            context.startActivity(ajustes.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            // Un móvil sin ajustes que abrir: el texto ya dice qué hacer.
        }
    }
}

private const val SERVICIOS_GOOGLE = "com.google.android.gms"

/** La frase de un fallo: qué ha pasado. */
@StringRes
internal fun tituloFallo(motivo: MotivoFallo): Int = when (motivo) {
    MotivoFallo.NO_ENCONTRADO -> R.string.sinc_fallo_no_encontrado_titulo
    MotivoFallo.NO_CONECTA -> R.string.sinc_fallo_no_conecta_titulo
    MotivoFallo.NO_COINCIDE -> R.string.sinc_fallo_no_coincide_titulo
    MotivoFallo.CANCELADO_OTRO -> R.string.sinc_fallo_cancelado_otro_titulo
    MotivoFallo.NO_EMPAREJADO -> R.string.sinc_fallo_no_emparejado_titulo
    MotivoFallo.VERSION -> R.string.sinc_fallo_version_titulo
    MotivoFallo.RELOJ -> R.string.sinc_fallo_reloj_titulo
    MotivoFallo.OCUPADO -> R.string.sinc_fallo_ocupado_titulo
    MotivoFallo.CONEXION -> R.string.sinc_fallo_conexion_titulo
    MotivoFallo.SIN_RESPUESTA -> R.string.sinc_fallo_sin_respuesta_titulo
    MotivoFallo.CLAVES_ILEGIBLES -> R.string.sinc_fallo_claves_titulo
    // Lo que le pasa a un camino solo llega a ser el fallo entero si no queda ninguno.
    else -> R.string.sinc_fallo_sin_camino_titulo
}

/** Debajo, qué hacer. */
@Composable
internal fun textoFallo(motivo: MotivoFallo, modo: Modo): String = when (motivo) {
    MotivoFallo.NO_ENCONTRADO -> stringResource(if (modo == Modo.EMPAREJAR) R.string.sinc_fallo_no_encontrado_emparejar else R.string.sinc_fallo_no_encontrado)
    else -> stringResource(
        when (motivo) {
            MotivoFallo.NO_CONECTA -> R.string.sinc_fallo_no_conecta
            MotivoFallo.NO_COINCIDE -> R.string.sinc_fallo_no_coincide
            MotivoFallo.CANCELADO_OTRO -> R.string.sinc_fallo_cancelado_otro
            MotivoFallo.NO_EMPAREJADO -> R.string.sinc_fallo_no_emparejado
            MotivoFallo.VERSION -> R.string.sinc_fallo_version
            MotivoFallo.RELOJ -> R.string.sinc_fallo_reloj
            MotivoFallo.OCUPADO -> R.string.sinc_fallo_ocupado
            MotivoFallo.CONEXION -> R.string.sinc_fallo_conexion
            MotivoFallo.SIN_RESPUESTA -> R.string.sinc_fallo_sin_respuesta
            MotivoFallo.CLAVES_ILEGIBLES -> R.string.sinc_fallo_claves
            else -> R.string.sinc_fallo_sin_camino
        },
    )
}

/**
 * Si, tras fallar así al sincronizar, lo que puede pasar es que uno de los dos haya cambiado de móvil: entonces no basta con
 * volver a probar, hay que emparejar el nuevo.
 */
internal fun puedeSerUnMovilNuevo(motivo: MotivoFallo, modo: Modo): Boolean =
    modo == Modo.SINCRONIZAR && motivo in setOf(MotivoFallo.NO_ENCONTRADO, MotivoFallo.NO_CONECTA, MotivoFallo.NO_EMPAREJADO, MotivoFallo.SIN_CAMINO)
