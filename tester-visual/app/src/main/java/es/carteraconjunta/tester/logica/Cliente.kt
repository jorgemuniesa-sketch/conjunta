package es.carteraconjunta.tester.logica

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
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
 *
 * Si la petición lleva `"stream": true` (las respuestas largas del final), lee los eventos según llegan: la conexión
 * no se queda callada (llegan `ping`) y el tiempo total puede pasar de los 11 minutos de una petición normal.
 */
class ClienteAnthropic(
    private val clave: () -> String?,
    private val http: OkHttpClient = predeterminado(),
    private val esperar: suspend (Long) -> Unit = { delay(it) },
    /** Para avisar en pantalla de que se está esperando un reintento. */
    private val alReintentar: (String) -> Unit = {},
) : Modelo {

    private val httpLargo: OkHttpClient by lazy { http.newBuilder().callTimeout(45, TimeUnit.MINUTES).build() }

    /** Lo que vuelve de una llamada: o la respuesta ya leída, o el código y el cuerpo de un error. */
    private sealed interface Vuelta {
        data class Bien(val respuesta: Respuesta) : Vuelta
        data class Mal(val codigo: Int, val cuerpo: String, val retryAfter: String?) : Vuelta
    }

    override suspend fun enviar(peticion: JsonObject): Respuesta {
        val enStreaming = (peticion["stream"] as? JsonPrimitive)?.booleanOrNull == true
        var intento = 0
        while (true) {
            intento++
            val error = try {
                when (val v = llamar(peticion.toString(), enStreaming)) {
                    is Vuelta.Bien -> return v.respuesta
                    is Vuelta.Mal -> Errores.desde(v.codigo, v.cuerpo, v.retryAfter)
                }
            } catch (e: ErrorApi) {
                // Un error a mitad del flujo (p. ej. sobrecarga): se trata igual que el de una respuesta normal.
                e
            } catch (e: IOException) {
                if (intento > 2) throw ErrorApi(0, null, "Sin conexión con api.anthropic.com: ${e.javaClass.simpleName}.", false)
                alReintentar("Sin conexión; se vuelve a intentar en ${5 * intento} s…")
                esperar(5_000L * intento)
                continue
            }
            val segundos = Errores.espera(error, intento) ?: throw error
            alReintentar("${error.mensajeUsuario} Se vuelve a intentar en $segundos s…")
            esperar(segundos * 1000)
        }
    }

    private suspend fun llamar(json: String, enStreaming: Boolean): Vuelta {
        val clave = clave()?.takeIf { it.isNotBlank() }
            ?: throw ErrorApi(0, null, "No hay clave de Anthropic guardada.", false)
        val peticion = Request.Builder()
            .url(Api.URL)
            .header("Authorization", "Bearer $clave")
            .header("anthropic-version", Api.VERSION)
            .header("content-type", "application/json")
            .apply { if (enStreaming) header("accept", "text/event-stream") }
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()
        val llamada = (if (enStreaming) httpLargo else http).newCall(peticion)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { llamada.cancel() }
            llamada.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    val vuelta = try {
                        response.use { leer(it, enStreaming) }
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                        return
                    }
                    if (cont.isActive) cont.resume(vuelta)
                }
            })
        }
    }

    private fun leer(r: Response, enStreaming: Boolean): Vuelta {
        if (r.code !in 200..299) return Vuelta.Mal(r.code, r.body.string(), r.header("retry-after"))
        if (!enStreaming) return Vuelta.Bien(Lector.leer(r.body.string()))
        val acumulador = AcumuladorSse()
        val fuente = r.body.source()
        while (true) {
            val linea = fuente.readUtf8Line() ?: break
            acumulador.linea(linea)
        }
        return Vuelta.Bien(acumulador.respuesta())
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
            // Sin streaming, con esfuerzo alto una respuesta puede tardar varios minutos en empezar a llegar; con
            // streaming, entre evento y evento llega al menos un `ping`.
            .readTimeout(10, TimeUnit.MINUTES)
            .callTimeout(11, TimeUnit.MINUTES)
            .followRedirects(false)
            .build()
    }
}
