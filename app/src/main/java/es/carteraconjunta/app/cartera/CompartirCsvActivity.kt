package es.carteraconjunta.app.cartera

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.MainActivity
import kotlinx.coroutines.launch

/**
 * Recibe el extracto en PDF o el CSV que Trade Republic (o un correo, o los archivos del móvil) comparte con la app: lo lee, lo
 * deja en [importacionCsv] y abre la app, que pide el desbloqueo como siempre y después pregunta de quién es. No enseña nada ni
 * guarda nada: aunque otra app mandara un archivo sin que nadie lo pida, sin contestar a esa pregunta no pasa nada.
 *
 * Solo lee archivos que da otra app (`content://`): ni una ruta del móvil ni nada propio.
 */
class CompartirCsvActivity : ComponentActivity() {

    private val app get() = application as AppConjunta

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = archivosDe(intent)
        // Se lee aquí: el permiso para leer los archivos dura lo que dura esta actividad.
        lifecycleScope.launch {
            // Uno que no se puede leer llega sin datos, para decirlo.
            val archivos = leerArchivos(this@CompartirCsvActivity, uris).ifEmpty { listOf(ArchivoElegido("", null)) }
            app.importacionCsv.peticion.value = PeticionCsv.Recibido(archivos)
            startActivity(
                Intent(this@CompartirCsvActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
            finish()
        }
    }

    private fun archivosDe(intent: Intent?): List<Uri> {
        val uris = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            else -> emptyList()
        }
        return uris.filter { uri ->
            val propia = uri.authority.orEmpty().substringAfterLast('@').startsWith(packageName)
            uri.scheme == ContentResolver.SCHEME_CONTENT && !propia
        }
    }
}
