package es.carteraconjunta.app.escritorio

/**
 * Cuándo pueden verse cifras en los widgets. La app pide huella o PIN al abrirla y al volver tras más de cinco minutos
 * fuera (`PoliticaBloqueo`); los widgets siguen la misma regla, para no ser una puerta trasera a lo que el bloqueo
 * protege: **enseñan cifras justo cuando abrir la app las enseñaría sin volver a pedir la huella**.
 *
 * - Con la app delante, si está desbloqueada.
 * - Tras salir de ella desbloqueada, durante [margenMs]. Pasado ese rato, los widgets tapan sus cifras hasta que se
 *   vuelva a desbloquear la app (tocar el widget la abre).
 * - Al arrancar el proceso no se sabe nada, así que van tapadas: si Android cierra la app, se tapan como se bloquea ella.
 *
 * Los tiempos son de un reloj monótono (`elapsedRealtime`): cambiar la hora del móvil no destapa nada. Sin Android: se
 * prueba con JUnit.
 */
internal class VentanaCifras(private val margenMs: Long = MARGEN_MS) {

    private var delante = false
    private var salida: Long? = null

    /** La app (su pantalla principal) se ha puesto delante. */
    @Synchronized
    fun alVolver() {
        delante = true
        salida = null
    }

    /** La app se ha ido de delante en [ahora], [desbloqueada] o no. */
    @Synchronized
    fun alSalir(ahora: Long, desbloqueada: Boolean) {
        delante = false
        salida = if (desbloqueada) ahora else null
    }

    /** Si los widgets pueden enseñar cifras en [ahora]. [desbloqueada] es el estado del bloqueo de la app en ese momento. */
    @Synchronized
    fun visibles(ahora: Long, desbloqueada: Boolean): Boolean {
        if (delante) return desbloqueada
        val desde = salida ?: return false
        return ahora >= desde && ahora - desde <= margenMs
    }

    /** Cuánto falta, desde [ahora], para que haya que tapar las cifras; null si no hay nada que tapar más adelante. */
    @Synchronized
    fun tapanEn(ahora: Long): Long? {
        if (delante) return null
        val desde = salida ?: return null
        return (desde + margenMs - ahora + 1).coerceAtLeast(0)
    }

    companion object {
        /** El mismo margen que `PoliticaBloqueo` de la app: cinco minutos. */
        const val MARGEN_MS = 5 * 60 * 1000L
    }
}
