package es.carteraconjunta.core.cierres

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * El informe del último cierre inesperado de la app, para que la persona lo copie y lo mande si quiere: nunca sale solo
 * del móvil. Lleva la versión de la app y de Android, la hora y la traza del error con solo los nombres de las clases y
 * los métodos, sin archivos ni números de línea. De cada mensaje, solo la primera línea, corta y sin lo que vaya entre
 * comillas ni cifras largas: así no se cuela el texto ni el importe de un movimiento (un `NumberFormatException` dice
 * qué texto no pudo leer; uno de JSON, el JSON entero).
 *
 * Sin efectos secundarios: lo guarda la app (`cierres/RegistroCierres.kt`).
 */
object InformeCierre {

    /** Cuántas líneas de la traza de cada error se guardan. */
    const val MARCOS = 40

    /** Cuántas causas encadenadas se siguen. */
    const val CAUSAS = 6

    /** Lo más largo que se guarda de un mensaje. */
    const val LARGO_MENSAJE = 160

    /** Lo más largo del informe entero. */
    const val LARGO_MAXIMO = 24_000

    private val MADRID: ZoneId = ZoneId.of("Europe/Madrid")
    private val HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    // Lo que va entre comillas de cualquier tipo, y las cifras de cuatro o más dígitos (importes, IBAN, teléfonos).
    private val ENTRE_COMILLAS = Regex("\"[^\"]*\"|'[^']*'|«[^»]*»|“[^”]*”|‘[^’]*’")
    private val CIFRAS_LARGAS = Regex("\\d{4,}")

    /**
     * El informe de [error], ocurrido a la [hora] (ms) en el hilo [hilo]. [app] es «Cartera conjunta 1.0.127» y
     * [sistema], «Android 14 (API 34)».
     */
    fun de(error: Throwable, app: String, sistema: String, hora: Long, hilo: String): String {
        val texto = StringBuilder()
        texto.append(app).append('\n')
        texto.append(sistema).append('\n')
        texto.append(Instant.ofEpochMilli(hora).atZone(MADRID).format(HORA)).append(" (hora de Madrid)\n")
        texto.append("Hilo: ").append(limpiarNombre(hilo)).append('\n')
        val vistos = HashSet<Throwable>()
        var actual: Throwable? = error
        var nivel = 0
        while (actual != null && nivel <= CAUSAS && vistos.add(actual)) {
            texto.append('\n')
            if (nivel > 0) texto.append("Causa: ")
            texto.append(cabecera(actual)).append('\n')
            val marcos = actual.stackTrace
            marcos.take(MARCOS).forEach { m -> texto.append("  en ").append(m.className).append('.').append(m.methodName).append('\n') }
            if (marcos.size > MARCOS) texto.append("  … ").append(marcos.size - MARCOS).append(" más\n")
            actual = actual.cause
            nivel++
        }
        return if (texto.length <= LARGO_MAXIMO) texto.toString() else texto.substring(0, LARGO_MAXIMO) + "\n…"
    }

    /** `java.lang.IllegalStateException: mensaje limpio`, o solo la clase si no hay mensaje. */
    fun cabecera(error: Throwable): String {
        val mensaje = limpiarMensaje(error.message)
        return if (mensaje == null) error.javaClass.name else "${error.javaClass.name}: $mensaje"
    }

    /**
     * La primera línea de [mensaje], sin lo que va entre comillas, con las cifras de cuatro o más dígitos tapadas y como
     * mucho [LARGO_MENSAJE] caracteres. null si no queda nada.
     */
    fun limpiarMensaje(mensaje: String?): String? {
        val linea = mensaje?.lineSequence()?.firstOrNull()?.trim().orEmpty()
        val limpio = linea.replace(ENTRE_COMILLAS, "«…»").replace(CIFRAS_LARGAS, "#").trim()
        if (limpio.isEmpty()) return null
        return if (limpio.length <= LARGO_MENSAJE) limpio else limpio.take(LARGO_MENSAJE).trimEnd() + "…"
    }

    /** El nombre de un hilo, sin más de 40 caracteres ni cifras largas. */
    private fun limpiarNombre(hilo: String): String = hilo.replace(CIFRAS_LARGAS, "#").take(40)
}
