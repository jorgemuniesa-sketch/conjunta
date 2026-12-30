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
 * Recibe el CSV que Trade Republic (o un correo, o los archivos del móvil) comparte con la app: lo lee, lo deja en
 * [importacionCsv] y abre la app, que pide el desbloqueo como siempre y después pregunta de quién es. No enseña nada ni
 * guarda nada: aunque otra app mandara un archivo sin que nadie lo pida, sin contestar a esa pregunta no pasa nada.
 *
 * Solo lee archivos que da otra app (`content://`): ni una ruta del móvil ni nada propio.
 */
class CompartirCsvActivity : ComponentActivity() {

    private val app get() = application as AppConjunta

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = archivoDe(intent)
        // Se lee aquí: el permiso para leer el archivo dura lo que dura esta actividad.
        lifecycleScope.launch {
            val (nombre, texto) = if (uri == null) "" to null else leerCsv(this@CompartirCsvActivity, uri)
            app.importacionCsv.peticion.value = PeticionCsv.Recibido(nombre, texto)
            startActivity(
                Intent(this@CompartirCsvActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
            finish()
        }
    }

    private fun archivoDe(intent: Intent?): Uri? {
        val uri = when (intent?.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            Intent.ACTION_VIEW -> intent.data
            else -> null
        } ?: return null
        val propia = uri.authority.orEmpty().substringAfterLast('@').startsWith(packageName)
        return uri.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT && !propia }
    }
}
