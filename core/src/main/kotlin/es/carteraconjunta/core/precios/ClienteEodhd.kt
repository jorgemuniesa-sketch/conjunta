package es.carteraconjunta.core.precios

import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Precio
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.TreeMap

/**
 * Cliente bloqueante de la API de fin de día de EODHD (`GET /api/eod/{TICKER}.XETRA`).
 * Cada petición cuenta como una llamada del cupo diario, sea cual sea el tramo de fechas, y también
 * cuando responde con error. No escribe logs.
 *
 * La clave va en la URL porque así lo exige EODHD; nunca aparece en los mensajes de error.
 */
class ClienteEodhd(
    private val http: OkHttpClient,
    private val token: String,
    baseUrl: String = URL_BASE,
) {
    private val base: HttpUrl = baseUrl.toHttpUrl()

    init {
        require(token.isNotBlank()) { "Falta la clave de EODHD" }
    }

    /**
     * Cierres (`close`, sin ajustar por dividendos) del fondo en Xetra entre [desde] y [hasta], ambos
     * incluidos, ordenados por fecha y como mucho uno por día. Los días sin cierre válido se omiten.
     *
     * @throws ErrorEodhd si la petición falla; el mensaje nunca contiene la clave.
     */
    fun cierres(fondo: Fondo, desde: LocalDate, hasta: LocalDate): List<Precio> {
        require(!hasta.isBefore(desde)) { "El tramo de fechas termina antes de empezar" }
        val ticker = fondo.ticker.trim().uppercase()
        if (!TICKER.matches(ticker)) throw ErrorEodhd.FondoNoEncontrado(fondo.ticker)

        val url = base.newBuilder()
            .addPathSegment("eod")
            .addPathSegment("$ticker.$BOLSA")
            .addQueryParameter("api_token", token)
            .addQueryParameter("fmt", "json")
            .addQueryParameter("period", "d")
            .addQueryParameter("order", "a")
            .addQueryParameter("from", desde.toString())
            .addQueryParameter("to", hasta.toString())
            .build()
        val peticion = Request.Builder().url(url).header("Accept", "application/json").get().build()

        val (codigo, cuerpo) = try {
            http.newCall(peticion).execute().use { r ->
                r.code to if (r.code == 200) r.peekBody(TAMANO_MAXIMO).string() else ""
            }
        } catch (e: IOException) {
            // El mensaje de OkHttp puede incluir la URL con la clave: solo se conserva el tipo.
            throw ErrorEodhd.ErrorRed(e.javaClass.simpleName.ifEmpty { "IOException" })
        } catch (e: RuntimeException) {
            throw ErrorEodhd.ErrorRed(e.javaClass.simpleName.ifEmpty { "RuntimeException" })
        }

        return when (codigo) {
            200 -> parsear(fondo.isin, cuerpo, desde, hasta)
            401 -> throw ErrorEodhd.TokenInvalido()
            402, 429 -> throw ErrorEodhd.LimiteSuperado(codigo)
            403 -> throw ErrorEodhd.SinAcceso(ticker)
            404 -> throw ErrorEodhd.FondoNoEncontrado(ticker)
            in 500..599 -> throw ErrorEodhd.ErrorRed("HTTP $codigo")
            else -> throw ErrorEodhd.RespuestaInvalida("HTTP $codigo")
        }
    }

    companion object {
        const val URL_BASE = "https://eodhd.com/api/"
        const val BOLSA = "XETRA"

        /** Un año de cierres ocupa unos 30 KB; más de esto no es una respuesta normal. */
        private const val TAMANO_MAXIMO = 2L * 1024 * 1024

        private val TICKER = Regex("[A-Z0-9]{1,12}")
        private val json = Json { ignoreUnknownKeys = true }

        internal fun parsear(isin: String, cuerpo: String, desde: LocalDate, hasta: LocalDate): List<Precio> {
            val raiz = try {
                json.parseToJsonElement(cuerpo)
            } catch (_: SerializationException) {
                throw ErrorEodhd.RespuestaInvalida("no es JSON")
            }
            val filas = raiz as? JsonArray ?: throw ErrorEodhd.RespuestaInvalida("no es una lista")
            val porFecha = TreeMap<LocalDate, BigDecimal>()
            for (fila in filas) {
                val objeto = fila as? JsonObject ?: throw ErrorEodhd.RespuestaInvalida("fila no válida")
                val fecha = fecha(objeto) ?: throw ErrorEodhd.RespuestaInvalida("fecha no válida")
                val cierre = cierre(objeto) ?: continue
                if (fecha.isBefore(desde) || fecha.isAfter(hasta)) continue
                porFecha[fecha] = cierre
            }
            return porFecha.map { (fecha, cierre) -> Precio(isin, fecha, cierre, FuentePrecio.EODHD) }
        }

        private fun fecha(objeto: JsonObject): LocalDate? {
            val texto = (objeto["date"] as? JsonPrimitive)?.contentOrNull ?: return null
            return try {
                LocalDate.parse(texto)
            } catch (_: DateTimeParseException) {
                null
            }
        }

        /** El literal JSON se convierte directamente a BigDecimal, sin pasar por Double. */
        private fun cierre(objeto: JsonObject): BigDecimal? {
            val texto = (objeto["close"] as? JsonPrimitive)?.contentOrNull ?: return null
            val valor = texto.toBigDecimalOrNull() ?: return null
            return valor.takeIf { it.signum() > 0 }
        }
    }
}
