package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Movimiento
import java.security.MessageDigest
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Traspasos entre vuestras cuentas (regla 2 de *Categorías*): una salida en una cuenta y una entrada
 * en otra, del mismo importe y a [DIAS_MAXIMOS] días o menos.
 *
 * El margen de medio céntimo del plan, con importes en céntimos enteros, es la igualdad exacta.
 * El emparejado depende solo del conjunto de movimientos, nunca de cómo se emparejaron antes, para que
 * los dos móviles lleguen al mismo resultado aunque reciban los movimientos en distinto orden.
 */
object Traspasos {
    const val DIAS_MAXIMOS = 3L

    data class Par(val salida: Movimiento, val entrada: Movimiento, val parId: String)

    /**
     * Empareja salidas con entradas. Si hay varios candidatos gana el más cercano en fecha y, a igual
     * distancia, el orden por cuenta e id; cada movimiento queda como mucho en un par. Se supone que
     * todos los movimientos son de cuentas vuestras.
     */
    fun emparejar(movimientos: List<Movimiento>): List<Par> {
        val entradasPorImporte = movimientos.filter { it.importe.centimos > 0 }.groupBy { it.importe.centimos }
        val candidatos = movimientos.filter { it.importe.centimos < 0 }.flatMap { salida ->
            entradasPorImporte[-salida.importe.centimos].orEmpty()
                .filter { it.cuentaId != salida.cuentaId }
                .map { entrada -> Candidato(salida, entrada, abs(ChronoUnit.DAYS.between(salida.fecha, entrada.fecha))) }
                .filter { it.dias <= DIAS_MAXIMOS }
        }.sortedWith(
            compareBy<Candidato> { it.dias }
                .thenBy { it.salida.fecha }
                .thenBy { it.salida.cuentaId }
                .thenBy { it.salida.id }
                .thenBy { it.entrada.cuentaId }
                .thenBy { it.entrada.id },
        )

        val usados = HashSet<Pair<String, String>>()
        val pares = ArrayList<Par>()
        for (c in candidatos) {
            val claveSalida = clave(c.salida)
            val claveEntrada = clave(c.entrada)
            if (claveSalida in usados || claveEntrada in usados) continue
            usados += claveSalida
            usados += claveEntrada
            pares += Par(c.salida, c.entrada, parId(c.salida, c.entrada))
        }
        return pares
    }

    /** Identificador del par, igual en los dos móviles: hash de las dos patas (salida y entrada). */
    fun parId(salida: Movimiento, entrada: Movimiento): String {
        val texto = "${salida.cuentaId}\u0000${salida.id}\u0000${entrada.cuentaId}\u0000${entrada.id}"
        val hash = MessageDigest.getInstance("SHA-256").digest(texto.toByteArray(Charsets.UTF_8))
        return "traspaso-" + hash.take(16).joinToString("") { "%02x".format(it) }
    }

    internal fun clave(m: Movimiento) = m.cuentaId to m.id

    private data class Candidato(val salida: Movimiento, val entrada: Movimiento, val dias: Long)
}
