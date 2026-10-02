package es.carteraconjunta.core.sincronizacion

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Cliente bloqueante del servicio del buzón (carpeta `buzon/` del repositorio). Solo envía y recibe bloques ya
 * cifrados: no ve claves ni datos. No escribe logs y sus errores nunca llevan la dirección, que incluye el
 * identificador del buzón.
 */
class ClienteBuzon(
    private val http: OkHttpClient,
    baseUrl: String,
) : TransporteBuzon {
    private val base: HttpUrl = baseUrl.toHttpUrl()

    init {
        // Fuera de las pruebas, que usan un servidor en este mismo equipo, el buzón solo se usa por HTTPS.
        require(base.isHttps || base.host == "127.0.0.1" || base.host == "localhost") { "El buzón tiene que ir por HTTPS" }
    }

    override fun bajar(idBuzon: String, token: String, hueco: String, etag: String?): Bajada {
        val peticion = alHueco(idBuzon, token, hueco).get()
        if (etag != null) peticion.header("If-None-Match", "\"$etag\"")
        return ejecutar(peticion.build()) { r ->
            when (r.code) {
                200 -> {
                    val nueva = etiqueta(r) ?: throw ErrorBuzon.Servicio(r.code)
                    // Un byte de más como mucho: lo justo para saber que se pasa sin llegar a leerlo entero.
                    val cuerpo = r.peekBody(LimitesBuzon.MAXIMO_BLOQUE + 1L).bytes()
                    if (cuerpo.size > LimitesBuzon.MAXIMO_BLOQUE) throw ErrorBuzon.DemasiadoGrande(cuerpo.size.toLong())
                    Bajada.Nuevo(cuerpo, nueva)
                }
                304 -> Bajada.SinCambios
                404 -> Bajada.Vacio
                else -> throw fallo(r.code)
            }
        }
    }

    override fun subir(idBuzon: String, token: String, hueco: String, sobre: ByteArray): String {
        if (sobre.size > LimitesBuzon.MAXIMO_BLOQUE) throw ErrorBuzon.DemasiadoGrande(sobre.size.toLong())
        val peticion = alHueco(idBuzon, token, hueco).put(sobre.toRequestBody(TIPO_BINARIO)).build()
        return ejecutar(peticion) { r ->
            if (r.code != 200) throw fallo(r.code)
            etiqueta(r) ?: throw ErrorBuzon.Servicio(r.code)
        }
    }

    /** Borra el buzón entero. Borrar uno que no existe no es un error. */
    fun borrar(idBuzon: String, token: String) {
        val url = base.newBuilder().addPathSegment("v1").addPathSegment("buzones").addPathSegment(idBuzon).build()
        val peticion = Request.Builder().url(url).header("Authorization", "Bearer $token").delete().build()
        ejecutar(peticion) { r -> if (r.code != 204) throw fallo(r.code) }
    }

    private fun alHueco(idBuzon: String, token: String, hueco: String): Request.Builder {
        val url = base.newBuilder()
            .addPathSegment("v1")
            .addPathSegment("buzones")
            .addPathSegment(idBuzon)
            .addPathSegment(hueco)
            .build()
        return Request.Builder().url(url).header("Authorization", "Bearer $token")
    }

    private fun <T> ejecutar(peticion: Request, leer: (Response) -> T): T = try {
        http.newCall(peticion).execute().use(leer)
    } catch (e: IOException) {
        // El mensaje de OkHttp puede incluir la dirección con el identificador del buzón: solo se conserva el tipo.
        throw ErrorBuzon.Red(e.javaClass.simpleName.ifEmpty { "IOException" })
    }

    /** La etiqueta del bloque: de la cabecera propia del servicio y, si falta, de `ETag` sin comillas ni `W/`. */
    private fun etiqueta(r: Response): String? {
        val valor = r.header("X-Buzon-Etiqueta") ?: r.header("ETag")?.trim()?.removePrefix("W/")?.removeSurrounding("\"")
        return valor?.takeIf { ETIQUETA.matches(it) }
    }

    private fun fallo(codigo: Int): ErrorBuzon = when (codigo) {
        401 -> ErrorBuzon.NoAutorizado()
        413 -> ErrorBuzon.DemasiadoGrande(-1)
        507 -> ErrorBuzon.Lleno()
        else -> ErrorBuzon.Servicio(codigo)
    }

    override fun toString() = "ClienteBuzon"

    companion object {
        private val TIPO_BINARIO = "application/octet-stream".toMediaType()
        private val ETIQUETA = Regex("[0-9A-Za-z_-]{1,64}")

        /**
         * Tiempos generosos (el primer bloque puede ocupar varios megas y subir por datos móviles) pero con un tope
         * para la petición entera: una conexión que gotea no deja la pasada colgada. No sigue redirecciones: el buzón
         * no redirige, y así el token no acaba en otra dirección.
         */
        fun httpPorDefecto(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
