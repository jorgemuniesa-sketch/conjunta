package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Movimiento
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Traspasos entre vuestras cuentas (regla 2 de *Categorías*): una salida en una cuenta y una entrada
 * en otra, del mismo importe y a [DIAS_HABILES_MAXIMOS] días o menos sin contar sábados ni domingos, porque una
 * transferencia que no es inmediata no se mueve en fin de semana: la que sale un viernes puede llegar el martes. Si el
 * banco dice que el dinero va a esa otra cuenta (su IBAN), el plazo es de [DIAS_HABILES_CONFIRMADO] días.
 *
 * El margen de medio céntimo del plan, con importes en céntimos enteros, es la igualdad exacta.
 * El emparejado depende solo del conjunto de movimientos, nunca de cómo se emparejaron antes, para que
 * los dos móviles lleguen al mismo resultado aunque reciban los movimientos en distinto orden.
 */
object Traspasos {
    /** Días de lunes a viernes que puede tardar la otra pata. */
    const val DIAS_HABILES_MAXIMOS = 3

    /** Lo más que pueden separarse las dos patas en días naturales: [DIAS_HABILES_MAXIMOS] y un fin de semana. */
    const val DIAS_MAXIMOS = 5L

    /**
     * Días de lunes a viernes que puede tardar la otra pata si el banco dice que el dinero va a esa cuenta: una
     * transferencia que se retrasa, o una lectura que llega tarde, sigue siendo el mismo traspaso.
     */
    const val DIAS_HABILES_CONFIRMADO = 10

    /** Lo más que pueden separarse las dos patas en días naturales con la cuenta confirmada: dos semanas y un par de festivos. */
    const val DIAS_MAXIMOS_CONFIRMADO = 16L

    data class Par(val salida: Movimiento, val entrada: Movimiento, val parId: String)

    /**
     * Empareja salidas con entradas. Si hay varios candidatos gana el más cercano en fecha (en días naturales) y, a
     * igual distancia, el que el banco confirma ([confirmado]) y después el orden por cuenta e id; cada movimiento queda
     * como mucho en un par. Se supone que
     * todos los movimientos son de cuentas vuestras. [puedenSerPar] descarta parejas que no pueden serlo aunque cuadren
     * en importe y fecha (ver `Categorizador`: una transferencia interna de un banco solo va a otra cuenta del mismo).
     * Con [confirmado] (el banco dice que el dinero va de una a otra) el plazo es [DIAS_HABILES_CONFIRMADO].
     */
    fun emparejar(
        movimientos: List<Movimiento>,
        puedenSerPar: (salida: Movimiento, entrada: Movimiento) -> Boolean = { _, _ -> true },
        confirmado: (salida: Movimiento, entrada: Movimiento) -> Boolean = { _, _ -> false },
    ): List<Par> {
        val entradasPorImporte = movimientos.filter { it.importe.centimos > 0 }.groupBy { it.importe.centimos }
        val candidatos = movimientos.filter { it.importe.centimos < 0 }.flatMap { salida ->
            entradasPorImporte[-salida.importe.centimos].orEmpty()
                .filter { it.cuentaId != salida.cuentaId }
                .map { entrada -> entrada to confirmado(salida, entrada) }
                .filter { (entrada, seguro) -> enPlazo(salida, entrada, seguro) }
                .filter { (entrada, _) -> puedenSerPar(salida, entrada) }
                .map { (entrada, seguro) -> Candidato(salida, entrada, abs(ChronoUnit.DAYS.between(salida.fecha, entrada.fecha)), seguro) }
        }.sortedWith(
            compareBy<Candidato> { it.dias }
                .thenBy { !it.confirmado }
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
        pares += repartidos(movimientos, usados, puedenSerPar)
        return pares
    }

    /** Lo más en cuántas cuentas se reparte un traspaso: una salida que llega a [MAXIMO_REPARTO] cuentas, o al revés. */
    const val MAXIMO_REPARTO = 3

    /**
     * Desde qué importe, en céntimos, se busca un traspaso repartido: 100 €. Un pago pequeño que casualmente suma lo
     * mismo que dos entradas sueltas (unos intereses, una devolución) no es un traspaso.
     */
    const val MINIMO_REPARTO = 10_000L

    /** Cuántos candidatos, los más cercanos en fecha, se prueban para repartir un movimiento: acota las combinaciones. */
    private const val CANDIDATOS_REPARTO = 30

    /**
     * Traspasos repartidos, con lo que no se ha emparejado uno a uno: una salida que llega a varias cuentas vuestras a la
     * vez (2.000 € de la conjunta: 1.000 € a cada Trade Republic) o varias salidas de cuentas distintas que llegan a una.
     * Las patas de cada lado van a cuentas distintas, ninguna es la del otro lado, cada una cumple el plazo de un traspaso
     * y [puedenSerPar], y entre todas suman exactamente el importe del otro lado. Primero las de dos patas, después las de
     * tres; de varias que cuadren gana la de patas más cercanas en fecha. Todas las patas llevan el mismo `pair_id`.
     */
    private fun repartidos(
        movimientos: List<Movimiento>,
        usados: MutableSet<Pair<String, String>>,
        puedenSerPar: (Movimiento, Movimiento) -> Boolean,
    ): List<Par> {
        val orden = compareBy<Movimiento>({ it.fecha }, { it.cuentaId }, { it.id })
        // Cada lado se ordena una sola vez, y de los días cercanos se mira primero la fecha: con años de movimientos,
        // filtrarlos y ordenarlos todos por cada importe grande era casi todo el tiempo de recategorizar.
        val salidas = movimientos.filter { it.importe.centimos < 0 }.sortedWith(orden)
        val entradas = movimientos.filter { it.importe.centimos > 0 }.sortedWith(orden)
        fun cercanos(uno: Movimiento, lado: List<Movimiento>): List<Movimiento> {
            fun desde(fecha: LocalDate) = lado.binarySearch { if (it.fecha < fecha) -1 else 1 }.let { -it - 1 }
            return lado.subList(desde(uno.fecha.minusDays(DIAS_MAXIMOS)), desde(uno.fecha.plusDays(DIAS_MAXIMOS + 1)))
        }
        val pares = ArrayList<Par>()
        // Primero una salida que se reparte en varias entradas; después una entrada que junta varias salidas.
        for (porSalida in listOf(true, false)) {
            for (uno in if (porSalida) salidas else entradas) {
                if (clave(uno) in usados) continue
                val total = abs(uno.importe.centimos)
                if (total < MINIMO_REPARTO) continue
                val otros = cercanos(uno, if (porSalida) entradas else salidas)
                    .filter { o ->
                        clave(o) !in usados && o.cuentaId != uno.cuentaId && abs(o.importe.centimos) < total &&
                            diasHabiles(uno.fecha, o.fecha) <= DIAS_HABILES_MAXIMOS &&
                            (if (porSalida) puedenSerPar(uno, o) else puedenSerPar(o, uno))
                    }
                    .sortedWith(compareBy<Movimiento> { abs(ChronoUnit.DAYS.between(uno.fecha, it.fecha)) }.then(orden))
                    .take(CANDIDATOS_REPARTO)
                val patas = combinacion(otros, total, uno) ?: continue
                usados += clave(uno)
                patas.forEach { usados += clave(it) }
                val id = parIdDe(listOf(uno) + patas)
                pares += patas.map { if (porSalida) Par(uno, it, id) else Par(it, uno, id) }
            }
        }
        return pares
    }

    /**
     * La combinación de dos o tres movimientos de [otros], de cuentas distintas, que suma exactamente [total], con las
     * patas más cercanas en fecha a [uno]; null si no hay ninguna. [otros] ya va en orden.
     */
    private fun combinacion(otros: List<Movimiento>, total: Long, uno: Movimiento): List<Movimiento>? {
        fun dias(m: Movimiento) = abs(ChronoUnit.DAYS.between(uno.fecha, m.fecha))
        fun cuadra(patas: List<Movimiento>) =
            patas.sumOf { abs(it.importe.centimos) } == total && patas.map { it.cuentaId }.toSet().size == patas.size
        var mejor: List<Movimiento>? = null
        var mejorDias = Long.MAX_VALUE
        fun probar(patas: List<Movimiento>) {
            if (!cuadra(patas)) return
            val d = patas.maxOf(::dias)
            if (d < mejorDias) {
                mejor = patas
                mejorDias = d
            }
        }
        for (i in otros.indices) for (j in i + 1 until otros.size) probar(listOf(otros[i], otros[j]))
        if (mejor != null || MAXIMO_REPARTO < 3) return mejor
        for (i in otros.indices) for (j in i + 1 until otros.size) for (k in j + 1 until otros.size) {
            probar(listOf(otros[i], otros[j], otros[k]))
        }
        return mejor
    }

    /** Si la otra pata llega a tiempo: [DIAS_HABILES_MAXIMOS] o, si el banco confirma la cuenta, [DIAS_HABILES_CONFIRMADO]. */
    private fun enPlazo(salida: Movimiento, entrada: Movimiento, confirmado: Boolean): Boolean =
        if (confirmado) {
            diasHabiles(salida.fecha, entrada.fecha, DIAS_MAXIMOS_CONFIRMADO) <= DIAS_HABILES_CONFIRMADO
        } else {
            diasHabiles(salida.fecha, entrada.fecha) <= DIAS_HABILES_MAXIMOS
        }

    /**
     * Identificador de un traspaso al que aún le falta su otra pata (el banco dice que va a otra cuenta de la app, pero
     * no ha llegado): hash de esa sola pata, igual en los dos móviles. Al llegar la otra, el par lleva el de [parId].
     */
    fun parIdSinPareja(m: Movimiento): String = parIdDe(listOf(m))

    /** Identificador de un traspaso repartido, igual en los dos móviles: hash de todas sus patas, en orden de cuenta e id. */
    fun parIdDe(patas: List<Movimiento>): String {
        val texto = patas.sortedWith(compareBy({ it.cuentaId }, { it.id })).joinToString("\u0001") { "${it.cuentaId}\u0000${it.id}" }
        val hash = MessageDigest.getInstance("SHA-256").digest(texto.toByteArray(Charsets.UTF_8))
        return "traspaso-" + hash.take(16).joinToString("") { "%02x".format(it) }
    }

    /**
     * Los días de lunes a viernes que hay que esperar para ir de una fecha a la otra, en el orden que sea: del viernes
     * al lunes va uno, y del sábado al domingo, ninguno. Con más de [naturales] días naturales ([DIAS_MAXIMOS] si no se
     * dice) no se cuenta: es más de lo que admite un traspaso.
     */
    fun diasHabiles(una: LocalDate, otra: LocalDate, naturales: Long = DIAS_MAXIMOS): Int {
        val desde = minOf(una, otra)
        val hasta = maxOf(una, otra)
        if (ChronoUnit.DAYS.between(desde, hasta) > naturales) return Int.MAX_VALUE
        return generateSequence(desde.plusDays(1)) { it.plusDays(1) }
            .takeWhile { !it.isAfter(hasta) }
            .count { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }
    }

    /** Identificador del par, igual en los dos móviles: hash de las dos patas (salida y entrada). */
    fun parId(salida: Movimiento, entrada: Movimiento): String {
        val texto = "${salida.cuentaId}\u0000${salida.id}\u0000${entrada.cuentaId}\u0000${entrada.id}"
        val hash = MessageDigest.getInstance("SHA-256").digest(texto.toByteArray(Charsets.UTF_8))
        return "traspaso-" + hash.take(16).joinToString("") { "%02x".format(it) }
    }

    internal fun clave(m: Movimiento) = m.cuentaId to m.id

    private data class Candidato(val salida: Movimiento, val entrada: Movimiento, val dias: Long, val confirmado: Boolean)
}
