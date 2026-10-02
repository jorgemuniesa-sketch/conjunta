package es.carteraconjunta.core.seguridad

/**
 * Cuándo pedir huella o PIN: al abrir la app y al volver tras más de [margenMs] fuera.
 * Los tiempos llegan de un reloj monótono (`elapsedRealtime`), así que cambiar la hora del móvil no la desbloquea.
 */
class PoliticaBloqueo(private val margenMs: Long = 5 * 60 * 1000L) {

    private var desbloqueada = false
    private var salidaEn: Long? = null

    val bloqueada: Boolean get() = !desbloqueada

    fun alDesbloquear() {
        desbloqueada = true
        salidaEn = null
    }

    fun alSalir(ahora: Long) {
        if (desbloqueada) salidaEn = ahora
    }

    fun alVolver(ahora: Long) {
        val salida = salidaEn ?: return
        if (ahora - salida > margenMs || ahora < salida) desbloqueada = false
        salidaEn = null
    }
}
