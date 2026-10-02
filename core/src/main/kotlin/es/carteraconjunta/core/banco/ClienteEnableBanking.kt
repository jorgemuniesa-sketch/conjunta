package es.carteraconjunta.core.banco

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Cliente bloqueante de la API de Enable Banking (https://enablebanking.com/docs/api/reference/).
 * Una instancia por clave (la de la persona que conectó el banco). Solo lee: no usa nada de pagos.
 * No escribe logs: los errores salen como [ErrorBanco], sin secretos.
 */
class ClienteEnableBanking(
    private val appId: String,
    private val clave: ClavePrivada,
    baseUrl: String = BASE_URL,
    private val http: OkHttpClient = httpPorDefecto(),
    private val reloj: Clock = Clock.systemUTC(),
) {
    private val base: HttpUrl = baseUrl.toHttpUrl()
    private var token: String? = null
    private var tokenHasta: Instant = Instant.MIN

    /** Peticiones hechas por este cliente, para no pasar de 50 por tarea. */
    var peticiones: Int = 0
        private set

    /** `GET /aspsps?country=…&psu_type=personal`. */
    fun bancos(pais: String): List<Banco> {
        val url = url("aspsps") { addQueryParameter("country", pais.uppercase()); addQueryParameter("psu_type", "personal") }
        return get(url, AspspsJson.serializer()).aspsps.map { a ->
            Banco(
                nombre = a.name,
                pais = a.country,
                permisoMaximo = a.maximumConsentValidity?.let { Duration.ofSeconds(it) },
                cabecerasPsuRequeridas = a.requiredPsuHeaders,
                beta = a.beta,
                bic = a.bic,
            )
        }
    }

    /**
     * Busca un banco por nombre en cada país por orden (por ejemplo Trade Republic: primero ES y, si no está, DE).
     * Gana el nombre exacto; si no lo hay, el primero que lo contenga, sin mayúsculas.
     */
    fun buscarBanco(nombre: String, paises: List<String>): Banco? {
        for (pais in paises) {
            val lista = bancos(pais)
            lista.firstOrNull { it.nombre.equals(nombre, ignoreCase = true) }?.let { return it }
            lista.firstOrNull { it.nombre.contains(nombre, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    /**
     * `POST /auth`. El permiso se pide por lo máximo que admite el banco (menos un margen por si el reloj
     * del móvil va adelantado), o por [validoHasta] si se indica. Guarda [Autorizacion.state] para la vuelta.
     */
    fun iniciarAutorizacion(
        banco: Banco,
        redirectUrl: String,
        validoHasta: Instant? = null,
        state: String = nuevoState(),
        idioma: String? = "es",
    ): Autorizacion {
        val ahora = reloj.instant()
        val maximo = banco.permisoMaximo?.let { ahora.plus(it).minus(MARGEN_PERMISO) }
        val hasta = when {
            validoHasta != null && maximo != null -> minOf(validoHasta, maximo)
            validoHasta != null -> validoHasta
            maximo != null -> maximo
            // Sin dato del banco: 90 días, lo habitual en PSD2.
            else -> ahora.plus(Duration.ofDays(90))
        }
        val cuerpo = InicioAutorizacionJson(
            access = AccesoJson(validUntil = hasta.toString(), balances = true, transactions = true),
            aspsp = BancoRefJson(banco.nombre, banco.pais),
            state = state,
            redirectUrl = redirectUrl,
            psuType = "personal",
            language = idioma,
        )
        val r = post(url("auth"), JSON.encodeToString(InicioAutorizacionJson.serializer(), cuerpo), RespuestaAutorizacionJson.serializer())
        return Autorizacion(url = r.url, state = state, validoHasta = hasta)
    }

    /** `POST /sessions` con el `code` de la vuelta del banco. Devuelve la sesión con sus cuentas. */
    fun crearSesion(code: String): SesionBanco {
        val r = post(url("sessions"), JSON.encodeToString(CodigoJson.serializer(), CodigoJson(code)), SesionJson.serializer())
        return SesionBanco(
            sessionId = r.sessionId,
            banco = r.aspsp.name,
            pais = r.aspsp.country,
            validaHasta = instante(r.access.validUntil),
            cuentas = r.accounts.map {
                CuentaBanco(
                    uid = it.uid,
                    hashIdentificacion = it.identificationHash,
                    iban = it.accountId?.iban,
                    nombre = it.name,
                    detalles = it.details,
                    producto = it.product,
                    moneda = it.currency,
                )
            },
        )
    }

    /** `GET /sessions/{id}`: sirve para saber si el banco revocó o caducó el permiso antes de tiempo. */
    fun infoSesion(sessionId: String): InfoSesion {
        val r = get(url("sessions", sessionId), EstadoSesionJson.serializer())
        return InfoSesion(
            estado = EstadoSesion.deTexto(r.status),
            validaHasta = instante(r.access.validUntil),
            hashesCuentas = r.accountsData.associate { it.uid to it.identificationHash },
        )
    }

    /** `DELETE /sessions/{id}`: cierra la sesión y, si el banco lo permite, el permiso. */
    fun borrarSesion(sessionId: String) {
        ejecutar(peticion(url("sessions", sessionId), emptyMap()).delete().build())
    }

    /** `GET /accounts/{uid}/balances` y elige uno con [SeleccionSaldo]. null si el banco no da ninguno utilizable. */
    fun saldo(uid: String, moneda: String? = null, psu: Map<String, String> = emptyMap()): SaldoCuenta? =
        SeleccionSaldo.elegir(get(url("accounts", uid, "balances"), SaldosJson.serializer(), psu).balances, moneda)

    /**
     * `GET /accounts/{uid}/transactions` paginando con `continuation_key` hasta que no venga.
     * Una página puede llegar vacía y con clave: entonces se sigue (FAQ de Enable Banking).
     * Se corta en [maxPaginas] para no pasar del límite de peticiones por tarea.
     *
     * Trade Republic devuelve a veces la MISMA página una y otra vez con una clave nueva: se para en cuanto llega una
     * página ya vista (o una clave repetida), y se da la lectura por completa. Sin esto cada movimiento salía 30 veces.
     */
    fun transacciones(
        uid: String,
        desde: LocalDate?,
        hasta: LocalDate?,
        psu: Map<String, String> = emptyMap(),
        estrategia: Estrategia = Estrategia.DEFAULT,
        maxPaginas: Int = MAX_PAGINAS,
    ): LecturaTransacciones {
        require(maxPaginas >= 1)
        val todas = mutableListOf<TransaccionBanco>()
        val paginasVistas = HashSet<List<TransaccionBanco>>()
        val clavesVistas = HashSet<String>()
        var clave: String? = null
        var paginas = 0
        do {
            val url = url("accounts", uid, "transactions") {
                desde?.let { addQueryParameter("date_from", it.toString()) }
                if (estrategia != Estrategia.LONGEST) hasta?.let { addQueryParameter("date_to", it.toString()) }
                if (estrategia != Estrategia.DEFAULT) addQueryParameter("strategy", estrategia.id)
                clave?.let { addQueryParameter("continuation_key", it) }
            }
            val pagina = get(url, TransaccionesJson.serializer(), psu)
            paginas++
            if (pagina.transactions.isNotEmpty() && !paginasVistas.add(pagina.transactions)) {
                clave = null
                break
            }
            todas += pagina.transactions
            clave = pagina.continuationKey?.takeIf { it.isNotEmpty() && clavesVistas.add(it) }
        } while (clave != null && paginas < maxPaginas)
        return LecturaTransacciones(todas, paginas, completa = clave == null)
    }

    // --- HTTP ---

    private fun url(vararg segmentos: String, extra: HttpUrl.Builder.() -> Unit = {}): HttpUrl =
        base.newBuilder().apply { segmentos.forEach { addPathSegment(it) }; extra() }.build()

    private fun <T> get(url: HttpUrl, serializador: KSerializer<T>, psu: Map<String, String> = emptyMap()): T =
        leer(ejecutar(peticion(url, psu).get().build()), serializador)

    private fun <T> post(url: HttpUrl, json: String, serializador: KSerializer<T>): T =
        leer(ejecutar(peticion(url, emptyMap()).post(json.toRequestBody(TIPO_JSON)).build()), serializador)

    private fun peticion(url: HttpUrl, psu: Map<String, String>): Request.Builder = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer ${jwt()}")
        .header("Accept", "application/json")
        .apply { psu.forEach { (k, v) -> header(k, v) } }

    private fun ejecutar(peticion: Request): String {
        peticiones++
        try {
            http.newCall(peticion).execute().use { r ->
                // Una respuesta desmesurada no se lee entera: ni la de un banco ni la de un intermediario roto.
                val fuente = r.body.source()
                if (fuente.request(MAXIMO_RESPUESTA + 1)) throw ErrorBanco.RespuestaNoValida("tamaño")
                val cuerpo = fuente.buffer.readUtf8()
                if (r.isSuccessful) return cuerpo
                val error = try {
                    JSON.decodeFromString(ErrorJson.serializer(), cuerpo)
                } catch (e: SerializationException) {
                    null
                } catch (e: IllegalArgumentException) {
                    null
                }
                throw ErrorBanco.deRespuesta(r.code, error?.error?.take(64))
            }
        } catch (e: IOException) {
            throw ErrorBanco.ErrorRed(e.javaClass.simpleName)
        }
    }

    private fun <T> leer(cuerpo: String, serializador: KSerializer<T>): T = try {
        JSON.decodeFromString(serializador, cuerpo)
    } catch (e: SerializationException) {
        throw ErrorBanco.RespuestaNoValida(serializador.descriptor.serialName.substringAfterLast('.'))
    } catch (e: IllegalArgumentException) {
        throw ErrorBanco.RespuestaNoValida(serializador.descriptor.serialName.substringAfterLast('.'))
    }

    /** Un token por hora como mucho; se renueva 5 minutos antes de caducar. */
    @Synchronized
    private fun jwt(): String {
        val ahora = reloj.instant()
        val actual = token
        if (actual != null && ahora.isBefore(tokenHasta.minus(Duration.ofMinutes(5)))) return actual
        return FirmaJwt.firmar(appId, clave, ahora, VALIDEZ_TOKEN).also {
            token = it
            tokenHasta = ahora.plus(VALIDEZ_TOKEN)
        }
    }

    override fun toString() = "ClienteEnableBanking(oculto)"

    companion object {

        /** Tamaño máximo de una respuesta de Enable Banking (una página de movimientos ocupa mucho menos). */

        const val MAXIMO_RESPUESTA = 8L * 1024 * 1024

        const val BASE_URL = "https://api.enablebanking.com"

        /** Margen por debajo de 50 peticiones por tarea, dejando sitio a saldos y precios. */
        const val MAX_PAGINAS = 30
        private val VALIDEZ_TOKEN: Duration = Duration.ofHours(1)
        private val MARGEN_PERMISO: Duration = Duration.ofMinutes(10)
        private val TIPO_JSON = "application/json".toMediaType()
        internal val JSON = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

        fun httpPorDefecto(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            // Enable Banking espera al banco antes de responder: puede tardar.
            .readTimeout(90, TimeUnit.SECONDS)
            .build()

        /** `state` aleatorio de 32 bytes en Base64 URL. */
        fun nuevoState(): String {
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        internal fun instante(texto: String): Instant = try {
            OffsetDateTime.parse(texto).toInstant()
        } catch (e: DateTimeParseException) {
            throw ErrorBanco.RespuestaNoValida("fecha")
        }
    }
}
