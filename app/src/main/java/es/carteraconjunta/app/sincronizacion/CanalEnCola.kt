package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.core.sincronizacion.Canal
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** El [Canal] de una conexión ya hecha con el otro móvil, por Bluetooth o por la wifi: además, se puede cortar. */
interface CanalDeMovil : Canal {
    /** Lo más que se espera cada mensaje. */
    var esperaMs: Long

    fun cerrar()

    /** Espera, como mucho [ms], a que el otro lado cierre, para no cortar antes de que le llegue lo último enviado. */
    fun esperarCierre(ms: Long)
}

/**
 * [Canal] de mensajes enteros: lo que llega del transporte entra con [entregar] y [recibir] lo saca en orden.
 * Lo usa Nearby Connections (cada mensaje es un payload de bytes) y, en las pruebas, un par de colas en memoria.
 *
 * [recibir] espera como mucho [esperaMs]; [cerrar] (o que se corte la conexión) hace que deje de esperar con una
 * [IOException]. [maximo] es lo más que admite el transporte en un mensaje: si llega uno mayor, o más de [MAXIMO_EN_COLA]
 * sin que nadie los recoja, no es el otro móvil haciendo su parte y se corta, para no quedarse sin memoria.
 */
class CanalEnCola(
    private val enviarAlOtro: (ByteArray) -> Unit,
    private val maximo: Int,
    @Volatile override var esperaMs: Long,
) : CanalDeMovil {
    private val cola = LinkedBlockingQueue<ByteArray>()

    @Volatile
    private var cerrado = false

    fun entregar(datos: ByteArray) {
        if (cerrado) return
        if (datos.size > maximo || cola.size >= MAXIMO_EN_COLA) cerrar() else cola.put(datos)
    }

    override fun cerrar() {
        if (cerrado) return
        cerrado = true
        cola.put(CERRADO)
    }

    /**
     * Espera, como mucho [ms], a que el otro lado cierre. Sirve para no cortar la conexión antes de que le llegue el
     * último mensaje enviado: el transporte da por enviado un mensaje cuando lo pone en cola, no cuando llega. Lo que
     * llegue mientras (una confirmación que se ha cruzado) ya no lo va a leer nadie.
     */
    override fun esperarCierre(ms: Long) {
        val hasta = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms)
        while (true) {
            val datos = cola.poll(hasta - System.nanoTime(), TimeUnit.NANOSECONDS) ?: return
            if (datos === CERRADO) return cola.put(CERRADO)
        }
    }

    override fun enviar(datos: ByteArray) {
        if (datos.size > maximo) throw ErrorSincronizacion.MensajeDemasiadoGrande(datos.size.toLong(), maximo)
        // Si el otro ya cortó, no se envía nada y el siguiente recibir lo dice, después de entregar lo que llegó antes
        // (por ejemplo, su aviso de que el código no coincide).
        if (cerrado) return
        try {
            enviarAlOtro(datos)
        } catch (e: IOException) {
            if (!cerrado) throw e
        }
    }

    override fun recibir(): ByteArray {
        val datos = cola.poll(esperaMs, TimeUnit.MILLISECONDS) ?: throw IOException("tiempo agotado")
        if (datos === CERRADO) {
            cola.put(CERRADO)
            throw IOException("conexión cerrada")
        }
        return datos
    }

    companion object {
        private val CERRADO = ByteArray(0)

        /** Mensajes que caben sin recoger: de sobra para el historial entero, que se va leyendo mientras llega. */
        const val MAXIMO_EN_COLA = 1024

        /** Dos extremos unidos en memoria, para las pruebas. */
        fun par(maximo: Int, esperaMs: Long = 10_000): Pair<CanalEnCola, CanalEnCola> {
            lateinit var b: CanalEnCola
            val a = CanalEnCola({ b.entregar(it.copyOf()) }, maximo, esperaMs)
            b = CanalEnCola({ a.entregar(it.copyOf()) }, maximo, esperaMs)
            return a to b
        }
    }
}
