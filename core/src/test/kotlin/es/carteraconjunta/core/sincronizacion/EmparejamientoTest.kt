package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class EmparejamientoTest {

    private val idA = "movil-a"
    private val idB = "movil-b"

    @Test
    fun losDosVenElMismoCodigoYAcabanConLaMismaClave() {
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c -> Emparejamiento(c, Rol.INICIADOR, idA).let { e -> e.codigo() to e.confirmar() } },
            { c -> Emparejamiento(c, Rol.RESPONDEDOR, idB).let { e -> e.codigo() to e.confirmar() } },
        )
        val (codigoA, empA) = ra.getOrThrow()
        val (codigoB, empB) = rb.getOrThrow()
        assertEquals(codigoA, codigoB)
        assertEquals(6, codigoA.digitos.length)
        assertEquals(idB, empA.idOtro)
        assertEquals(idA, empB.idOtro)
        assertEquals(empA.clave, empB.clave)
        assertEquals(empA.clave.aBase64(), empB.clave.aBase64())
    }

    @Test
    fun cadaEmparejamientoDaUnaClaveYUnCodigoNuevos() {
        fun una() = enParalelo(
            CanalEnMemoria.par(),
            { c -> Emparejamiento(c, Rol.INICIADOR, idA).let { e -> e.codigo() to e.confirmar() } },
            { c -> Emparejamiento(c, Rol.RESPONDEDOR, idB).let { e -> e.codigo() to e.confirmar() } },
        ).first.getOrThrow()
        val primera = una()
        val segunda = una()
        assertNotEquals(primera.second.clave, segunda.second.clave)
    }

    @Test
    fun laClaveNoApareceEnToString() {
        val (ra, _) = enParalelo(
            CanalEnMemoria.par(),
            { c -> Emparejamiento(c, Rol.INICIADOR, idA).let { e -> e.codigo(); e.confirmar() } },
            { c -> Emparejamiento(c, Rol.RESPONDEDOR, idB).let { e -> e.codigo(); e.confirmar() } },
        )
        val emparejado = ra.getOrThrow()
        val base64 = emparejado.clave.aBase64()
        assertFalse(emparejado.toString().contains(base64))
        assertFalse(emparejado.clave.toString().contains(base64))
        assertEquals(emparejado.clave, ClaveEmparejamiento.deBase64(base64))
    }

    @Test
    fun conUnAtacanteEnMedioLosCodigosNoCoinciden() {
        // El atacante hace dos emparejamientos: uno con A (haciéndose pasar por B) y otro con B (por A).
        val (aConM, mConA) = CanalEnMemoria.par()
        val (mConB, bConM) = CanalEnMemoria.par()
        val hilos = Executors.newFixedThreadPool(4)
        try {
            val a = hilos.submit<CodigoSas> { Emparejamiento(aConM, Rol.INICIADOR, idA).codigo() }
            val m1 = hilos.submit<CodigoSas> { Emparejamiento(mConA, Rol.RESPONDEDOR, idB).codigo() }
            val m2 = hilos.submit<CodigoSas> { Emparejamiento(mConB, Rol.INICIADOR, idA).codigo() }
            val b = hilos.submit<CodigoSas> { Emparejamiento(bConM, Rol.RESPONDEDOR, idB).codigo() }
            val codigoA = a.get(30, TimeUnit.SECONDS)
            val codigoB = b.get(30, TimeUnit.SECONDS)
            // El atacante ve lo mismo que cada uno, pero A y B ven códigos distintos: las personas lo notan.
            assertEquals(codigoA, m1.get(30, TimeUnit.SECONDS))
            assertEquals(codigoB, m2.get(30, TimeUnit.SECONDS))
            assertNotEquals(codigoA, codigoB)
        } finally {
            hilos.shutdownNow()
        }
    }

    @Test
    fun cambiarLaClaveTrasElCompromisoSeDetecta() {
        // El atacante sustituye la revelación de A (su segundo mensaje) por otra con una clave suya.
        val falsa = Cripto.generarParEc(java.security.SecureRandom()).public.encoded
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(deAaB = { i, d -> listOf(if (i == 1) cambiarCampo(d, "pk", falsa) else d) }),
            { c -> Emparejamiento(c, Rol.INICIADOR, idA).let { e -> e.codigo(); e.confirmar() } },
            { c -> Emparejamiento(c, Rol.RESPONDEDOR, idB).codigo() },
        )
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.MensajeManipulado)
        // A recibe el aviso y no se queda con nada.
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.Cancelado)
    }

    @Test
    fun siUnoCancelaNingunoSeEmpareja() {
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c -> Emparejamiento(c, Rol.INICIADOR, idA).let { e -> e.codigo(); e.confirmar() } },
            { c -> Emparejamiento(c, Rol.RESPONDEDOR, idB).let { e -> e.codigo(); e.cancelar(); "cancelado" } },
        )
        assertEquals("cancelado", rb.getOrThrow())
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.Cancelado)
    }

    @Test
    fun trasCancelarNoSePuedeConfirmar() {
        val (_, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c -> Emparejamiento(c, Rol.INICIADOR, idA).let { e -> e.codigo(); e.cancelar() } },
            { c -> Emparejamiento(c, Rol.RESPONDEDOR, idB).let { e -> e.codigo(); e.cancelar(); runCatching { e.confirmar() } } },
        )
        assertTrue(rb.getOrThrow().exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun unaConfirmacionFalsaSeRechaza() {
        // El atacante cambia el MAC de la confirmación de A (su tercer mensaje).
        val (_, rb) = enParalelo(
            CanalEnMemoria.par(deAaB = { i, d -> listOf(if (i == 2) cambiarCampo(d, "mac", ByteArray(32)) else d) }),
            { c -> Emparejamiento(c, Rol.INICIADOR, idA).let { e -> e.codigo(); e.confirmar() } },
            { c -> Emparejamiento(c, Rol.RESPONDEDOR, idB).let { e -> e.codigo(); e.confirmar() } },
        )
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.AutenticacionFallida)
    }

    @Test
    fun versionDistintaSeRechazaEnLosDosLados() {
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c -> Emparejamiento(c, Rol.INICIADOR, idA, java.security.SecureRandom(), VERSION_PROTOCOLO + 1).codigo() },
            { c -> Emparejamiento(c, Rol.RESPONDEDOR, idB).codigo() },
        )
        val errorB = rb.exceptionOrNull() as ErrorSincronizacion.VersionDistinta
        assertEquals(VERSION_PROTOCOLO, errorB.local)
        assertEquals(VERSION_PROTOCOLO + 1, errorB.remota)
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.VersionDistinta)
    }

    @Test
    fun laClaveSirveParaAbrirUnaSesion() {
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c -> Emparejamiento(c, Rol.INICIADOR, idA).let { e -> e.codigo(); e.confirmar() } },
            { c -> Emparejamiento(c, Rol.RESPONDEDOR, idB).let { e -> e.codigo(); e.confirmar() } },
        )
        val empA = ra.getOrThrow()
        val empB = rb.getOrThrow()
        val (sa, sb) = enParalelo(
            CanalEnMemoria.par(),
            { c -> SesionCifrada.conectar(c, idA, { if (it == empA.idOtro) empA.clave else null }).also { it.enviar("hola".toByteArray()) } },
            { c -> SesionCifrada.aceptar(c, idB, { if (it == empB.idOtro) empB.clave else null }).recibir() },
        )
        assertEquals(idB, sa.getOrThrow().idOtro)
        assertEquals("hola", String(sb.getOrThrow()))
    }

    private fun cambiarCampo(datos: ByteArray, campo: String, valor: ByteArray): ByteArray {
        val objeto = Json.parseToJsonElement(String(datos)).jsonObject
        val nuevo = JsonObject(objeto + (campo to JsonPrimitive(Base64.getEncoder().encodeToString(valor))))
        return nuevo.toString().toByteArray()
    }
}
