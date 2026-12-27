package es.carteraconjunta.app.sincronizacion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Permisos que Nearby Connections pide en tiempo de ejecución en cada versión de Android (ver el manifiesto). */
fun permisosNearby(sdk: Int): List<String> = buildList {
    // La ubicación, en todas las versiones: los servicios de Google la exigen para buscar por Bluetooth también en
    // Android 13 o posterior (sin ella, Nearby no empieza: 8034). Desde Android 12 la aproximada va con la precisa.
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (sdk >= 31) {
        add("android.permission.BLUETOOTH_SCAN")
        add("android.permission.BLUETOOTH_ADVERTISE")
        add("android.permission.BLUETOOTH_CONNECT")
    }
    if (sdk >= 33) add("android.permission.NEARBY_WIFI_DEVICES")
}

/**
 * Los que hacen falta para la wifi de casa: desde Android 17, la red local. Se piden a la vez que los de [permisosNearby].
 * Si el móvil no lo da, emparejar y sincronizar por Bluetooth siguen funcionando.
 */
fun permisosOpcionales(sdk: Int): List<String> = if (sdk >= 37) listOf(SincronizacionWifi.PERMISO_RED_LOCAL) else emptyList()

/**
 * Si [permiso] es uno que este móvil concede en tiempo de ejecución a esta app: que la app lo declara para esta versión
 * de Android y que Android lo conoce como peligroso. Uno que no cumple eso no se puede conceder nunca (Android ni
 * siquiera lo pregunta), así que pedirlo dejaría a la persona en un bucle de «falta el permiso» con todo concedido.
 */
private fun seConcedeEnEsteMovil(context: Context, permiso: String): Boolean = try {
    val pm = context.packageManager
    val declarados = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
    permiso in declarados &&
        pm.getPermissionInfo(permiso, 0).protection == android.content.pm.PermissionInfo.PROTECTION_DANGEROUS
} catch (e: PackageManager.NameNotFoundException) {
    false
} catch (e: RuntimeException) {
    false
}

private fun falta(context: Context, permiso: String): Boolean =
    seConcedeEnEsteMovil(context, permiso) &&
        ContextCompat.checkSelfPermission(context, permiso) != PackageManager.PERMISSION_GRANTED

/** Lo que falta para poder buscar el otro móvil por [via]. */
private fun permisosQueFaltan(context: Context, via: Via): List<String> = when (via) {
    // Por la wifi no hacen falta ni el Bluetooth ni la ubicación: solo, desde Android 17, la red local.
    Via.WIFI -> permisosOpcionales(Build.VERSION.SDK_INT).filter { falta(context, it) }
    Via.NEARBY -> sinPrecisaSiHayAproximada(permisosNearby(Build.VERSION.SDK_INT).filter { falta(context, it) })
}

/** Los caminos por los que Android no deja buscar todavía. Con que quede uno, se busca. */
internal fun caminosSinPermiso(context: Context): Set<Via> = Via.entries.filterTo(HashSet()) { permisosQueFaltan(context, it).isNotEmpty() }

/**
 * Si la persona eligió «ubicación aproximada», Android no vuelve a ofrecer la precisa al pedirla: exigirla dejaría un
 * bucle de «falta el permiso». Con la aproximada concedida, la precisa no se cuenta como que falta.
 */
internal fun sinPrecisaSiHayAproximada(faltan: List<String>): List<String> =
    if (Manifest.permission.ACCESS_COARSE_LOCATION !in faltan) faltan - Manifest.permission.ACCESS_FINE_LOCATION else faltan

/** Lo que se pide a Android antes de buscar: lo que falta para cualquiera de los dos caminos. */
internal fun permisosAPedir(context: Context): List<String> = Via.entries.flatMap { permisosQueFaltan(context, it) }.distinct()
