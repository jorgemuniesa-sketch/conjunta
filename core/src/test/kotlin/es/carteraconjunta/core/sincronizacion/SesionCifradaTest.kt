package es.carteraconjunta.core.sincronizacion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class SesionCifradaTest {

    private val idA = "movil-a"
    private val idB = "movil-b"
    private val clave = ClaveEmparejamiento.de(ByteArray(32) { it.toByte() })
    private val otraClave = ClaveEmparejamiento.de(ByteArray(32) { (it + 1).toByte() })

    private fun claves(id: String, k: ClaveEmparejamiento = clave): (String) -> ClaveEmparejamiento? = { if (it == id) k else null }

    // Mensajes de A a B en el transporte: 0 saludo, 1 respuesta, 2 en adelante cifrados. De B a A: 0 reto, 1 listo.

    @Test
    fun hablanEnLosDosSentidos() {
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c ->
                val s = SesionCifrada.conectar(c, idA, claves(idB))
                s.enviar("uno".toByteArray())
                s.enviar("dos".toByteArray())
                String(s.recibir())
            },
            { c ->
                val s = SesionCifrada.aceptar(c, idB, claves(idA))
                val recibidos = listOf(String(s.recibir()), String(s.recibir()))
                s.enviar("vuelta".toByteArray())
                recibidos
            },
        )
        assertEquals("vuelta", ra.getOrThrow())
        assertEquals(listOf("uno", "dos"), rb.getOrThrow())
    }

    @Test
    fun unTerceroNoVeNadaEnClaro() {
        val secreto = "sesion-de-banco-inventada-1234"
        val canales = CanalEnMemoria.par()
        enParalelo(
            canales,
            { c -> SesionCifrada.conectar(c, idA, claves(idB)).enviar(secreto.toByteArray()) },
            { c -> SesionCifrada.aceptar(c, idB, claves(idA)).recibir() },
        ).second.getOrThrow()
        val todo = (canales.first.enviados + canales.second.enviados).joinToString("") { String(it, Charsets.ISO_8859_1) }
        assertFalse(todo.contains(secreto))
        assertFalse(todo.contains(clave.aBase64()))
    }

    @Test
    fun movilNoEmparejadoSeRechazaEnLosDosLados() {
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c -> SesionCifrada.conectar(c, idA, claves(idB)) },
            { c -> SesionCifrada.aceptar(c, idB, claves("otro-movil")) },
        )
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.OtroMovilDesconocido)
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.OtroMovilDesconocido)
    }

    @Test
    fun sinLaClaveCorrectaNoSePuedeHablar() {
        // Un tercero que conoce el id de A pero no la clave de emparejamiento.
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c -> SesionCifrada.conectar(c, idA, claves(idB, otraClave)) },
            { c -> SesionCifrada.aceptar(c, idB, claves(idA)) },
        )
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.AutenticacionFallida)
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.AutenticacionFallida)
    }

    @Test
    fun unaRespuestaManipuladaSeRechaza() {
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(deAaB = { i, d -> listOf(if (i == 1) d.reversedArray() else d) }),
            { c -> SesionCifrada.conectar(c, idA, claves(idB)) },
            { c -> SesionCifrada.aceptar(c, idB, claves(idA)) },
        )
        assertTrue(rb.isFailure)
        assertTrue(ra.isFailure)
    }

    @Test
    fun unMensajeManipuladoSeRechaza() {
        val (_, rb) = enParalelo(
            CanalEnMemoria.par(deAaB = { i, d -> listOf(if (i == 2) d.also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() } else d) }),
            { c -> SesionCifrada.conectar(c, idA, claves(idB)).enviar("importe 100".toByteArray()) },
            { c -> SesionCifrada.aceptar(c, idB, claves(idA)).recibir() },
        )
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.MensajeManipulado)
    }

    @Test
    fun unMensajeRepetidoSeRechazaYLaSesionQuedaRota() {
        val (_, rb) = enParalelo(
            CanalEnMemoria.par(deAaB = { i, d -> if (i == 2) listOf(d, d.copyOf()) else listOf(d) }),
            { c -> SesionCifrada.conectar(c, idA, claves(idB)).enviar("una vez".toByteArray()) },
            { c ->
                val s = SesionCifrada.aceptar(c, idB, claves(idA))
                val primero = String(s.recibir())
                val segundo = runCatching { s.recibir() }.exceptionOrNull()
                val despues = runCatching { s.enviar("x".toByteArray()) }.exceptionOrNull()
                Triple(primero, segundo, despues)
            },
        )
        val (primero, segundo, despues) = rb.getOrThrow()
        assertEquals("una vez", primero)
        assertTrue(segundo is ErrorSincronizacion.MensajeManipulado)
        assertTrue(despues is ErrorSincronizacion.MensajeManipulado)
    }

    @Test
    fun mensajesReordenadosSeRechazan() {
        var guardado: ByteArray? = null
        val (_, rb) = enParalelo(
            CanalEnMemoria.par(
                deAaB = { i, d ->
                    when (i) {
                        2 -> { guardado = d; emptyList() }
                        3 -> listOf(d, guardado!!)
                        else -> listOf(d)
                    }
                },
            ),
            { c -> SesionCifrada.conectar(c, idA, claves(idB)).run { enviar("1".toByteArray()); enviar("2".toByteArray()) } },
            { c -> SesionCifrada.aceptar(c, idB, claves(idA)).recibir() },
        )
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.MensajeManipulado)
    }

    @Test
    fun repetirElSaludoDeOtraSesionNoSirve() {
        // Se graba una sesión buena y luego un atacante repite los mensajes de A ante B.
        val grabacion = CanalEnMemoria.par()
        enParalelo(
            grabacion,
            { c -> SesionCifrada.conectar(c, idA, claves(idB)).enviar("hola".toByteArray()) },
            { c -> SesionCifrada.aceptar(c, idB, claves(idA)).recibir() },
        ).second.getOrThrow()
        val deA = grabacion.first.enviados
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c ->
                c.enviar(deA[0])
                c.recibir()
                c.enviar(deA[1])
                c.recibir()
            },
            { c -> SesionCifrada.aceptar(c, idB, claves(idA)) },
        )
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.AutenticacionFallida)
        assertTrue(ra.isSuccess) // El atacante solo recibe el rechazo.
    }

    @Test
    fun versionDistintaSeRechaza() {
        val (ra, rb) = enParalelo(
            CanalEnMemoria.par(),
            { c -> Saludo(c, idA, claves(idB), SecureRandom(), VERSION_PROTOCOLO + 1, Limites.MAXIMO_MENSAJE).comoIniciador() },
            { c -> SesionCifrada.aceptar(c, idB, claves(idA)) },
        )
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.VersionDistinta)
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.VersionDistinta)
    }

    @Test
    fun mensajeDemasiadoGrandeNoSeEnvia() {
        val (ra, _) = enParalelo(
            CanalEnMemoria.par(),
            { c ->
                val s = SesionCifrada.conectar(c, idA, claves(idB), maximoMensaje = Limites.MINIMO_MENSAJE)
                runCatching { s.enviar(ByteArray(Limites.MINIMO_MENSAJE + 1)) }.exceptionOrNull()
            },
            { c -> SesionCifrada.aceptar(c, idB, claves(idA), maximoMensaje = Limites.MINIMO_MENSAJE) },
        )
        assertTrue(ra.getOrThrow() is ErrorSincronizacion.MensajeDemasiadoGrande)
    }

    @Test
    fun canalDeFlujosEnmarcaYLimita() {
        val salida = java.io.ByteArrayOutputStream()
        CanalDeFlujos(java.io.ByteArrayInputStream(ByteArray(0)), salida).run {
            enviar(byteArrayOf(1, 2, 3))
            enviar(ByteArray(0))
        }
        val lector = CanalDeFlujos(java.io.ByteArrayInputStream(salida.toByteArray()), java.io.ByteArrayOutputStream())
        assertArrayEquals(byteArrayOf(1, 2, 3), lector.recibir())
        assertArrayEquals(ByteArray(0), lector.recibir())

        val enorme = java.io.ByteArrayInputStream(byteArrayOf(0x7F, 0, 0, 0))
        val error = runCatching { CanalDeFlujos(enorme, java.io.ByteArrayOutputStream(), maximo = 1024).recibir() }.exceptionOrNull()
        assertTrue(error is ErrorSincronizacion.MensajeDemasiadoGrande)
    }
}
