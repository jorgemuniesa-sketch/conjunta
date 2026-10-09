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

/** Lo que se sabe de una dirección tras preguntar al servicio que hay en ella ([TransporteBuzon.probar]). */
sealed class PruebaBuzon {
    /** Es un buzón de Cartera conjunta en marcha. */
    data object EsElBuzon : PruebaBuzon()

    /** Responde, pero no es un buzón de esta app: otra web, una página de error o nada en esa dirección. [codigo] es el HTTP. */
    data class NoEsElBuzon(val codigo: Int) : PruebaBuzon()

    /**
     * No se ha podido hablar con esa dirección: no existe, no hay conexión, tarda demasiado o la conexión segura falla.
     * [tipo] es solo el nombre de la clase del error (`UnknownHostException`, `SocketTimeoutException`…).
     */
    data class SinRespuesta(val tipo: String) : PruebaBuzon()
}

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

    /**
     * Pregunta al servicio, en su raíz, si es un buzón de Cartera conjunta. No lleva el token ni el identificador del
     * buzón: no revela nada y vale antes de emparejar. Espera como mucho [ESPERA_PRUEBA_S] segundos y nunca lanza.
     *
     * Lo reconoce por la cabecera `X-Buzon-Servicio` y, en un servicio desplegado antes de que la raíz la llevara, por
     * el principio de su texto. Una redirección no se sigue: el buzón no redirige.
     */
    override fun probar(): PruebaBuzon {
        val llamada = http.newCall(Request.Builder().url(base).get().build())
        llamada.timeout().timeout(ESPERA_PRUEBA_S, TimeUnit.SECONDS)
        return try {
            llamada.execute().use { r ->
                when {
                    r.code != 200 -> PruebaBuzon.NoEsElBuzon(r.code)
                    r.header(CABECERA_SERVICIO) == NOMBRE_SERVICIO -> PruebaBuzon.EsElBuzon
                    r.peekBody(TEXTO_RAIZ.length * 4L).string().startsWith(TEXTO_RAIZ) -> PruebaBuzon.EsElBuzon
                    else -> PruebaBuzon.NoEsElBuzon(r.code)
                }
            }
        } catch (e: IOException) {
            PruebaBuzon.SinRespuesta(e.javaClass.simpleName.ifEmpty { "IOException" })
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

        /** Cabecera con la que el servicio dice qué es, y su valor (ver `buzon/src/servicio.mjs`). */
        const val CABECERA_SERVICIO = "X-Buzon-Servicio"
        const val NOMBRE_SERVICIO = "cartera-conjunta"

        /** Principio del texto de la raíz del servicio, también en las versiones que aún no llevaban la cabecera. */
        const val TEXTO_RAIZ = "Buzón de Cartera conjunta"

        /** Lo más que se espera a la prueba de una dirección: la persona está mirando. */
        const val ESPERA_PRUEBA_S = 15L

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
