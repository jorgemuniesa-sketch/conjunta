package es.carteraconjunta.core.banco

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.Signature
import java.time.Duration
import java.time.Instant
import java.util.Base64

class FirmaJwtTest {
    private val ahora = Instant.parse("2026-10-02T08:00:00Z")

    private fun partes(token: String) = token.split('.').also { assertEquals(3, it.size) }

    private fun json(parte: String) = Json.parseToJsonElement(String(Base64.getUrlDecoder().decode(parte))).jsonObject

    private fun firmaValida(token: String): Boolean {
        val (c, p, f) = partes(token)
        return Signature.getInstance("SHA256withRSA").run {
            initVerify(Utiles.par.public)
            update("$c.$p".toByteArray())
            verify(Base64.getUrlDecoder().decode(f))
        }
    }

    @Test
    fun `la cabecera y el cuerpo son los de la referencia`() {
        val token = FirmaJwt.firmar(Utiles.APP_ID, Utiles.clave, ahora)
        val (c, p, _) = partes(token)
        val cabecera = json(c)
        assertEquals("JWT", cabecera["typ"]!!.jsonPrimitive.content)
        assertEquals("RS256", cabecera["alg"]!!.jsonPrimitive.content)
        assertEquals(Utiles.APP_ID, cabecera["kid"]!!.jsonPrimitive.content)
        val cuerpo = json(p)
        assertEquals("enablebanking.com", cuerpo["iss"]!!.jsonPrimitive.content)
        assertEquals("api.enablebanking.com", cuerpo["aud"]!!.jsonPrimitive.content)
        assertEquals(ahora.epochSecond, cuerpo["iat"]!!.jsonPrimitive.long)
        assertEquals(ahora.epochSecond + 3600, cuerpo["exp"]!!.jsonPrimitive.long)
        assertFalse("Base64 URL sin relleno", token.contains('=') || token.contains('+') || token.contains('/'))
    }

    @Test
    fun `la firma se verifica con la clave publica`() {
        val token = FirmaJwt.firmar(Utiles.APP_ID, Utiles.clave, ahora)
        assertTrue(firmaValida(token))
        val (c, p, f) = partes(token)
        val cambiado = json(p).toString().replace("\"iat\":${ahora.epochSecond}", "\"iat\":${ahora.epochSecond + 1}")
        val manipulado = c + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(cambiado.toByteArray()) + "." + f
        assertFalse(firmaValida(manipulado))
    }

    @Test
    fun `admite 24 horas y rechaza mas`() {
        val token = FirmaJwt.firmar(Utiles.APP_ID, Utiles.clave, ahora, Duration.ofHours(24))
        val cuerpo = json(partes(token)[1])
        assertEquals(86400, cuerpo["exp"]!!.jsonPrimitive.long - cuerpo["iat"]!!.jsonPrimitive.long)
        assertThrows(IllegalArgumentException::class.java) {
            FirmaJwt.firmar(Utiles.APP_ID, Utiles.clave, ahora, Duration.ofHours(24).plusSeconds(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            FirmaJwt.firmar(Utiles.APP_ID, Utiles.clave, ahora, Duration.ZERO)
        }
    }

    @Test
    fun `rechaza un ID de aplicacion que no es un UUID`() {
        assertThrows(IllegalArgumentException::class.java) { FirmaJwt.firmar("mi-app", Utiles.clave, ahora) }
    }
}
