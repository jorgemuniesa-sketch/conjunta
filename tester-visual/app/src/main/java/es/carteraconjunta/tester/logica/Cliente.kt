package es.carteraconjunta.tester.logica

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * El cliente de la API de Mensajes. Solo habla con api.anthropic.com por HTTPS (un interceptor corta cualquier otra
 * dirección), reintenta la sobrecarga y los errores temporales con esperas razonables y nunca escribe la clave en
 * ningún sitio: solo va en la cabecera de cada petición.
 */
class ClienteAnthropic(
    private val clave: () -> String?,
    private val http: OkHttpClient = predeterminado(),
    private val esperar: suspend (Long) -> Unit = { delay(it) },
    /** Para avisar en pantalla de que se está esperando un reintento. */
    private val alReintentar: (String) -> Unit = {},
) : Modelo {

    override suspend fun enviar(peticion: JsonObject): Respuesta {
        var intento = 0
        while (true) {
            intento++
            val (codigo, cuerpo, retryAfter) = try {
                llamar(peticion.toString())
            } catch (e: IOException) {
                if (intento > 2) throw ErrorApi(0, null, "Sin conexión con api.anthropic.com: ${e.javaClass.simpleName}.", false)
                alReintentar("Sin conexión; se vuelve a intentar en ${5 * intento} s…")
                esperar(5_000L * intento)
                continue
            }
            if (codigo in 200..299) return Lector.leer(cuerpo)
            val error = Errores.desde(codigo, cuerpo, retryAfter)
            val segundos = Errores.espera(error, intento) ?: throw error
            alReintentar("${error.mensajeUsuario} Se vuelve a intentar en $segundos s…")
            esperar(segundos * 1000)
        }
    }

    private suspend fun llamar(json: String): Triple<Int, String, String?> {
        val clave = clave()?.takeIf { it.isNotBlank() }
            ?: throw ErrorApi(0, null, "No hay clave de Anthropic guardada.", false)
        val peticion = Request.Builder()
            .url(Api.URL)
            .header("Authorization", "Bearer $clave")
            .header("anthropic-version", Api.VERSION)
            .header("content-type", "application/json")
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()
        val llamada = http.newCall(peticion)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { llamada.cancel() }
            llamada.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val resultado = try {
                            Triple(it.code, it.body.string(), it.header("retry-after"))
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                            return
                        }
                        if (cont.isActive) cont.resume(resultado)
                    }
                }
            })
        }
    }

    companion object {
        /** Solo deja salir peticiones HTTPS a api.anthropic.com. */
        val soloAnthropic = Interceptor { cadena ->
            val url = cadena.request().url
            if (url.host != Api.HOST || !url.isHttps) throw IOException("Dirección no permitida")
            cadena.proceed(cadena.request())
        }

        fun predeterminado(): OkHttpClient = OkHttpClient.Builder()
            .addInterceptor(soloAnthropic)
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            // Con esfuerzo alto, una respuesta puede tardar varios minutos.
            .readTimeout(10, TimeUnit.MINUTES)
            .callTimeout(11, TimeUnit.MINUTES)
            .followRedirects(false)
            .build()
    }
}
