package es.carteraconjunta.core.sincronizacion

import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Extremo de un canal en memoria entre dos hilos. Lo que se envía pasa por [alterar], que puede cambiar, duplicar o
 * quitar mensajes (un atacante en el medio) y además queda en [enviados] tal como sale (lo que vería un tercero).
 */
class CanalEnMemoria private constructor(
    private val entrada: LinkedBlockingQueue<ByteArray>,
    private val salida: LinkedBlockingQueue<ByteArray>,
    private val alterar: (indice: Int, datos: ByteArray) -> List<ByteArray>,
) : Canal {
    val enviados = mutableListOf<ByteArray>()
    private var indice = 0

    override fun enviar(datos: ByteArray) {
        for (d in alterar(indice++, datos.copyOf())) {
            synchronized(enviados) { enviados += d }
            salida.put(d)
        }
    }

    override fun recibir(): ByteArray {
        val datos = entrada.poll(10, TimeUnit.SECONDS) ?: throw IOException("tiempo agotado")
        if (datos === CERRADO) {
            entrada.put(CERRADO)
            throw IOException("canal cerrado")
        }
        return datos
    }

    /** Como cerrar el transporte: el otro lado deja de esperar. */
    fun cerrar() {
        salida.put(CERRADO)
    }

    companion object {
        private val CERRADO = ByteArray(0)
        private val TAL_CUAL: (Int, ByteArray) -> List<ByteArray> = { _, d -> listOf(d) }

        /** Dos extremos conectados. [deAaB] y [deBaA] alteran lo que va en cada sentido. */
        fun par(
            deAaB: (Int, ByteArray) -> List<ByteArray> = TAL_CUAL,
            deBaA: (Int, ByteArray) -> List<ByteArray> = TAL_CUAL,
        ): Pair<CanalEnMemoria, CanalEnMemoria> {
            val aB = LinkedBlockingQueue<ByteArray>()
            val bA = LinkedBlockingQueue<ByteArray>()
            return CanalEnMemoria(bA, aB, deAaB) to CanalEnMemoria(aB, bA, deBaA)
        }
    }
}

/**
 * Ejecuta [a] y [b] en dos hilos, cada uno con su extremo del canal. Si uno falla, cierra su extremo para que el
 * otro no se quede esperando. Devuelve los dos resultados (o sus excepciones).
 */
fun <A, B> enParalelo(
    canales: Pair<CanalEnMemoria, CanalEnMemoria>,
    a: (Canal) -> A,
    b: (Canal) -> B,
): Pair<Result<A>, Result<B>> {
    val hilos = Executors.newFixedThreadPool(2)
    try {
        fun <T> lanzar(canal: CanalEnMemoria, f: (Canal) -> T) = hilos.submit(
            Callable {
                try {
                    f(canal)
                } catch (e: Throwable) {
                    canal.cerrar()
                    throw e
                }
            },
        )
        val fa = lanzar(canales.first, a)
        val fb = lanzar(canales.second, b)
        return esperar(fa) to esperar(fb)
    } finally {
        hilos.shutdownNow()
    }
}

private fun <T> esperar(f: java.util.concurrent.Future<T>): Result<T> = try {
    Result.success(f.get(30, TimeUnit.SECONDS))
} catch (e: ExecutionException) {
    Result.failure(e.cause ?: e)
}
