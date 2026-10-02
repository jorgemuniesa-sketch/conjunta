package es.carteraconjunta.core.sincronizacion

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Transporte de mensajes enteros entre los dos móviles. Lo pone la app: Nearby Connections o un socket en la wifi de casa.
 *
 * Cada [enviar] llega al otro lado como un único [recibir], en el mismo orden. El canal no tiene por qué ser seguro:
 * la confidencialidad y la autenticación las ponen [Emparejamiento] y [SesionCifrada] encima.
 * Los fallos del transporte (conexión cortada, tiempo agotado) salen como [IOException]; para abortar algo que espera
 * en [recibir], la app cierra el transporte.
 */
interface Canal {
    fun enviar(datos: ByteArray)

    fun recibir(): ByteArray
}

/** Límites de tamaño del protocolo. */
object Limites {
    /** Lo más que ocupa un mensaje de la sincronización ya descifrado. Los cambios viajan en lotes por debajo de esto. */
    const val MAXIMO_MENSAJE = 256 * 1024

    /** Lo mínimo que se admite como [MAXIMO_MENSAJE] configurable: tiene que caber el apartado de secretos. */
    const val MINIMO_MENSAJE = 16 * 1024

    /** Bytes que añade el cifrado a cada mensaje: contador (8) y etiqueta de AES-GCM (16). */
    const val SOBRECARGA_CIFRADO = 24

    /** Lo más que ocupa una trama en el transporte con el [MAXIMO_MENSAJE] por defecto. */
    const val MAXIMO_TRAMA = MAXIMO_MENSAJE + SOBRECARGA_CIFRADO

    /** Mensajes en claro: emparejamiento y saludo. */
    const val MAXIMO_PLANO = 4 * 1024

    /** Registros que se aceptan en una sincronización, para no agotar la memoria. */
    const val MAXIMO_REGISTROS = 500_000
}

/**
 * [Canal] sobre flujos de bytes (un socket TCP o un flujo de Nearby): cada mensaje va precedido de su longitud
 * en 4 bytes. Una longitud por encima de [maximo] se rechaza antes de reservar memoria.
 */
class CanalDeFlujos(
    entrada: InputStream,
    salida: OutputStream,
    private val maximo: Int = Limites.MAXIMO_TRAMA,
) : Canal {
    private val entrada = DataInputStream(BufferedInputStream(entrada))
    private val salida = DataOutputStream(BufferedOutputStream(salida))

    override fun enviar(datos: ByteArray) {
        if (datos.size > maximo) throw ErrorSincronizacion.MensajeDemasiadoGrande(datos.size.toLong(), maximo)
        salida.writeInt(datos.size)
        salida.write(datos)
        salida.flush()
    }

    override fun recibir(): ByteArray {
        val longitud = entrada.readInt()
        if (longitud < 0 || longitud > maximo) {
            throw ErrorSincronizacion.MensajeDemasiadoGrande(longitud.toLong() and 0xFFFFFFFFL, maximo)
        }
        return ByteArray(longitud).also { entrada.readFully(it) }
    }
}
