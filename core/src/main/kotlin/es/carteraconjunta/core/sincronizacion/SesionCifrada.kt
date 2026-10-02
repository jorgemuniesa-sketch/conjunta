package es.carteraconjunta.core.sincronizacion

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Canal cifrado y autenticado entre dos móviles ya emparejados. Se abre con [conectar] (quien inicia la conexión)
 * o [aceptar] (quien la recibe); los dos se autentican mutuamente con la clave de emparejamiento (ver [Saludo]).
 *
 * Cada mensaje va cifrado con AES-GCM y una clave distinta por sentido. El nonce de 12 bytes es un contador que
 * empieza en 0 y sube de uno en uno; el contador viaja delante del texto cifrado y va también en los datos
 * autenticados, junto con el identificador de la sesión. El receptor solo acepta exactamente el siguiente contador,
 * así que un mensaje repetido, reordenado, de otra sesión o alterado se rechaza con
 * [ErrorSincronizacion.MensajeManipulado], y desde ese momento la sesión queda inservible.
 *
 * No es segura para usarla desde varios hilos a la vez.
 */
class SesionCifrada internal constructor(
    private val canal: Canal,
    /** Identificador del otro móvil, ya autenticado. */
    val idOtro: String,
    claveEnvio: ByteArray,
    claveRecepcion: ByteArray,
    private val idSesion: ByteArray,
    private val maximoMensaje: Int,
) : Canal {
    private val claveEnvio = SecretKeySpec(claveEnvio, "AES")
    private val claveRecepcion = SecretKeySpec(claveRecepcion, "AES")
    private var contadorEnvio = 0L
    private var contadorRecepcion = 0L
    private var rota = false

    override fun enviar(datos: ByteArray) {
        comprobarSana()
        if (datos.size > maximoMensaje) throw ErrorSincronizacion.MensajeDemasiadoGrande(datos.size.toLong(), maximoMensaje)
        check(contadorEnvio < Long.MAX_VALUE) { "Contador agotado" }
        val cabecera = ByteBuffer.allocate(CABECERA).putLong(contadorEnvio).array()
        val cifrador = Cipher.getInstance(TRANSFORMACION)
        cifrador.init(Cipher.ENCRYPT_MODE, claveEnvio, GCMParameterSpec(TAG_BITS, nonce(contadorEnvio)))
        cifrador.updateAAD(datosAutenticados(cabecera))
        val trama = cabecera + cifrador.doFinal(datos)
        contadorEnvio++
        canal.enviar(trama)
    }

    override fun recibir(): ByteArray {
        comprobarSana()
        return abrir(canal.recibir())
    }

    /** Descifra una trama ya recibida. Cualquier fallo deja la sesión rota. */
    internal fun abrir(trama: ByteArray): ByteArray {
        comprobarSana()
        try {
            if (trama.size > maximoMensaje + Limites.SOBRECARGA_CIFRADO) {
                throw ErrorSincronizacion.MensajeDemasiadoGrande(trama.size.toLong(), maximoMensaje + Limites.SOBRECARGA_CIFRADO)
            }
            if (trama.size < Limites.SOBRECARGA_CIFRADO) throw ErrorSincronizacion.MensajeManipulado("trama demasiado corta")
            val contador = ByteBuffer.wrap(trama, 0, CABECERA).long
            if (contador < contadorRecepcion) throw ErrorSincronizacion.MensajeManipulado("mensaje repetido")
            if (contador > contadorRecepcion) throw ErrorSincronizacion.MensajeManipulado("mensaje fuera de orden o perdido")
            val descifrador = Cipher.getInstance(TRANSFORMACION)
            descifrador.init(Cipher.DECRYPT_MODE, claveRecepcion, GCMParameterSpec(TAG_BITS, nonce(contador)))
            descifrador.updateAAD(datosAutenticados(trama.copyOf(CABECERA)))
            val plano = try {
                descifrador.doFinal(trama, CABECERA, trama.size - CABECERA)
            } catch (e: GeneralSecurityException) {
                throw ErrorSincronizacion.MensajeManipulado("la etiqueta de autenticación no cuadra")
            }
            contadorRecepcion++
            return plano
        } catch (e: ErrorSincronizacion) {
            rota = true
            throw e
        }
    }

    private fun comprobarSana() {
        if (rota) throw ErrorSincronizacion.MensajeManipulado("la sesión se cortó por un mensaje anterior")
    }

    // Nonce = 4 bytes a cero + contador de 8 bytes. Nunca se repite con la misma clave porque cada sentido tiene la suya.
    private fun nonce(contador: Long) = ByteBuffer.allocate(NONCE).putInt(0).putLong(contador).array()

    private fun datosAutenticados(cabecera: ByteArray) =
        Cripto.enmarcar(Cripto.texto("cartera-conjunta datos v1"), idSesion, cabecera)

    override fun toString() = "SesionCifrada(idOtro=$idOtro)"

    companion object {
        private const val TRANSFORMACION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val NONCE = 12
        private const val CABECERA = 8

        /**
         * Abre la sesión como quien inicia la conexión. [claveDe] da la clave de emparejamiento de un móvil por su
         * identificador, o null si no está emparejado. [maximoMensaje] es el tamaño máximo de un mensaje descifrado;
         * la trama en el transporte ocupa hasta [Limites.SOBRECARGA_CIFRADO] bytes más.
         */
        fun conectar(
            canal: Canal,
            idPropio: String,
            claveDe: (String) -> ClaveEmparejamiento?,
            maximoMensaje: Int = Limites.MAXIMO_MENSAJE,
            aleatorio: SecureRandom = SecureRandom(),
        ): SesionCifrada = Saludo(canal, idPropio, claveDe, aleatorio, VERSION_PROTOCOLO, maximoMensaje).comoIniciador()

        /** Abre la sesión como quien acepta la conexión. Ver [conectar]. */
        fun aceptar(
            canal: Canal,
            idPropio: String,
            claveDe: (String) -> ClaveEmparejamiento?,
            maximoMensaje: Int = Limites.MAXIMO_MENSAJE,
            aleatorio: SecureRandom = SecureRandom(),
        ): SesionCifrada = Saludo(canal, idPropio, claveDe, aleatorio, VERSION_PROTOCOLO, maximoMensaje).comoRespondedor()
    }
}
