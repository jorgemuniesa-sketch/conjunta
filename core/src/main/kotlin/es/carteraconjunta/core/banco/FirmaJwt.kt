package es.carteraconjunta.core.banco

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.Signature
import java.time.Duration
import java.time.Instant
import java.util.Base64

/**
 * JWT RS256 con el que se firma cada petición a Enable Banking (referencia de la API, *JWT format and signature*):
 * cabecera `typ`/`alg`/`kid` (kid = ID de la aplicación) y cuerpo `iss`/`aud`/`iat`/`exp`.
 * La API no acepta tokens con más de 24 horas de vida.
 */
object FirmaJwt {
    val VALIDEZ_MAXIMA: Duration = Duration.ofHours(24)

    fun firmar(appId: String, clave: ClavePrivada, ahora: Instant, validez: Duration = Duration.ofHours(1)): String {
        require(ClavePrivada.esAppIdValido(appId)) { "El ID de la aplicación no es válido" }
        require(!validez.isNegative && !validez.isZero && validez <= VALIDEZ_MAXIMA) {
            "La validez del token debe estar entre 1 segundo y 24 horas"
        }
        val cabecera = buildJsonObject {
            put("typ", "JWT")
            put("alg", "RS256")
            put("kid", appId.trim().lowercase())
        }
        val iat = ahora.epochSecond
        val cuerpo = buildJsonObject {
            put("iss", "enablebanking.com")
            put("aud", "api.enablebanking.com")
            put("iat", iat)
            put("exp", iat + validez.seconds)
        }
        val firmable = base64Url(cabecera.toString().toByteArray()) + "." + base64Url(cuerpo.toString().toByteArray())
        val firma = Signature.getInstance("SHA256withRSA").run {
            initSign(clave.aJava())
            update(firmable.toByteArray(Charsets.US_ASCII))
            sign()
        }
        return firmable + "." + base64Url(firma)
    }

    private fun base64Url(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
