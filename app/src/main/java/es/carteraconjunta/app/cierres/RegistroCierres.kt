package es.carteraconjunta.app.cierres

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Process
import es.carteraconjunta.core.cierres.InformeCierre
import java.io.File
import kotlin.system.exitProcess

/** El último cierre inesperado guardado: cuándo fue (ms), su informe y si ya se avisó de él al volver a abrir la app. */
class UltimoCierre(val hora: Long, val informe: String, val avisado: Boolean)

/**
 * El registro local del último cierre inesperado. [instalar] pone un manejador de los errores que nadie recoge: guarda
 * el informe ([InformeCierre]: versión, hora y traza con clases y métodos, sin datos de los movimientos) en un archivo
 * privado de `noBackupFilesDir` y deja seguir al manejador de antes, que cierra la app como siempre. Solo se guarda el
 * último; nada sale del móvil salvo que la persona lo copie y lo mande ella.
 */
object RegistroCierres {

    private const val ARCHIVO = "ultimo-cierre.txt"
    private const val AVISADO = "ultimo-cierre.avisado"
    private const val FALLO = "ultimo-fallo.txt"

    /** Pone el manejador, encadenado con el que hubiera. Llamarlo otra vez no apila otro. */
    fun instalar(context: Context) {
        val app = context.applicationContext
        val actual = Thread.getDefaultUncaughtExceptionHandler()
        val anterior = (actual as? Manejador)?.anterior ?: actual
        Thread.setDefaultUncaughtExceptionHandler(Manejador(carpeta(app), descripcionApp(app), anterior))
    }

    /** El último cierre guardado, o null. Lee un archivo pequeño: mejor fuera del hilo de la pantalla. */
    fun leer(context: Context): UltimoCierre? {
        val archivo = File(carpeta(context), ARCHIVO)
        val texto = runCatching { archivo.takeIf { it.isFile }?.readText() }.getOrNull() ?: return null
        val hora = texto.substringBefore('\n').toLongOrNull() ?: return null
        return UltimoCierre(hora, texto.substringAfter('\n'), File(carpeta(context), AVISADO).isFile)
    }

    /** Ya se ha avisado de este cierre: no se vuelve a avisar al abrir la app (sigue en Ajustes hasta borrarlo). */
    fun marcarAvisado(context: Context) {
        runCatching { File(carpeta(context), AVISADO).writeText("1") }
    }

    fun borrar(context: Context) {
        runCatching {
            File(carpeta(context), ARCHIVO).delete()
            File(carpeta(context), AVISADO).delete()
        }
    }

    /**
     * Guarda el informe de un fallo en segundo plano que no ha cerrado la app (lo recoge el ámbito de `AppConjunta`), en
     * lugar del anterior. Mismo informe que el de un cierre, sin datos de los movimientos; no se avisa al abrir la app,
     * solo se ve en Ajustes. Lo que pase al guardarlo no sale de aquí.
     */
    fun guardarFallo(context: Context, error: Throwable) {
        try {
            val app = context.applicationContext ?: context
            val hora = System.currentTimeMillis()
            escribir(carpeta(app), FALLO, "$hora\n" + InformeCierre.de(error, descripcionApp(app), sistema(), hora, Thread.currentThread().name))
        } catch (_: Throwable) {
        }
    }

    /** El último fallo en segundo plano guardado ([guardarFallo]), o null. Mejor fuera del hilo de la pantalla. */
    fun leerFallo(context: Context): UltimoCierre? {
        val texto = runCatching { File(carpeta(context), FALLO).takeIf { it.isFile }?.readText() }.getOrNull() ?: return null
        val hora = texto.substringBefore('\n').toLongOrNull() ?: return null
        return UltimoCierre(hora, texto.substringAfter('\n'), avisado = true)
    }

    fun borrarFallo(context: Context) {
        runCatching { File(carpeta(context), FALLO).delete() }
    }

    /** Copia el informe al portapapeles, para pegarlo en un correo o un mensaje. */
    fun copiar(context: Context, cierre: UltimoCierre) {
        val portapapeles = context.getSystemService(ClipboardManager::class.java) ?: return
        portapapeles.setPrimaryClip(ClipData.newPlainText("Informe del cierre", cierre.informe))
    }

    /** Guarda [informe], de la [hora] (ms), en lugar del anterior: primero en un temporal, para no dejarlo a medias. */
    internal fun guardar(carpeta: File, informe: String, hora: Long) {
        File(carpeta, AVISADO).delete()
        escribir(carpeta, ARCHIVO, "$hora\n$informe")
    }

    /** Escribe [texto] en [nombre], en lugar de lo que hubiera: primero en un temporal, para no dejarlo a medias. */
    @Synchronized
    private fun escribir(carpeta: File, nombre: String, texto: String) {
        carpeta.mkdirs()
        val temporal = File(carpeta, "$nombre.tmp")
        temporal.writeText(texto)
        if (!temporal.renameTo(File(carpeta, nombre))) {
            File(carpeta, nombre).writeText(texto)
            temporal.delete()
        }
    }

    private fun carpeta(context: Context) = File(context.noBackupFilesDir, "cierres")

    /** «Cartera conjunta 1.0.127 (127)». */
    private fun descripcionApp(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "Cartera conjunta ${info.versionName} (${info.longVersionCode})"
    }.getOrDefault("Cartera conjunta")

    /** «Android 14 (API 34) · Google Pixel 7». */
    internal fun sistema(): String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"

    internal class Manejador(
        private val carpeta: File,
        private val app: String,
        val anterior: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(hilo: Thread, error: Throwable) {
            // Lo que pase al guardar no puede impedir que la app se cierre como siempre.
            try {
                val hora = System.currentTimeMillis()
                guardar(carpeta, InformeCierre.de(error, app, sistema(), hora, hilo.name), hora)
            } catch (_: Throwable) {
            }
            if (anterior != null) {
                anterior.uncaughtException(hilo, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }
}
