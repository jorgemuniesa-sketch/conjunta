package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.Isin
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.LocalDate

/** Una fila del CSV de Trade Republic (tabla `tr_trades`). Importes con signo, como vienen en el CSV. */
data class OperacionCsv(
    val transactionId: String,
    val persona: Persona,
    val fecha: LocalDate,
    /**
     * `datetime` tal cual viene en el archivo. No entra en ningún cálculo: `tr_trades` no lo guarda, así que las filas
     * de un CSV anterior vuelven sin hora (ver [CsvTradeRepublic.ORDEN]).
     */
    val momento: String,
    /** `category`: TRADING, CASH, CORPORATE_ACTION… */
    val categoria: String,
    /** `type`: BUY, SELL, DIVIDEND, CARD_TRANSACTION… */
    val tipo: String,
    /** `symbol` si es un ISIN válido. */
    val isin: String?,
    val nombre: String?,
    val participaciones: BigDecimal?,
    val precio: BigDecimal?,
    val importe: Dinero,
    val comision: Dinero,
    val impuesto: Dinero,
    val descripcion: String?,
    val contraparte: String?,
) {
    /** Lo que entra o sale de la cuenta de efectivo: importe + comisión + impuesto (estos dos, negativos si se cobran). */
    val efectivo: Dinero get() = importe + comision + impuesto
    /**
     * Una operación que compra participaciones: una compra (`TRADING`/`BUY`) y también, aunque Trade Republic las apunte
     * con otro tipo, la ejecución de un plan, un redondeo o un Saveback que traen participaciones de un ISIN. Antes solo
     * contaban `TRADING`/`BUY`, y un CSV con los planes apuntados como `SAVINGS_PLAN` se quedaba sin ellos.
     */
    val esCompra: Boolean get() = !esVenta && (tipo == "BUY" || TIPOS_COMPRA.any { tipo.contains(it) })
    val esVenta: Boolean get() = tipo == "SELL" || tipo.contains("SELL")

    private companion object {
        val TIPOS_COMPRA = listOf("BUY", "SAVINGS", "SAVING_PLAN", "SPARPLAN", "ROUND_UP", "ROUNDUP", "SAVEBACK")
    }
}

/** Concepto y contraparte de una fila del CSV, para completar el movimiento de Trade Republic de igual fecha e importe. */
data class FilaEfectivo(val fecha: LocalDate, val importe: Dinero, val descripcion: String, val contraparte: String?)

data class LecturaCsv(
    /** Filas válidas, sin repetir `transaction_id`. */
    val operaciones: List<OperacionCsv>,
    /** Filas con el mismo `transaction_id` que otra del mismo archivo. */
    val repetidas: Int,
    /** Filas sin fecha o importe legibles, o sin categoría o tipo. */
    val ignoradas: Int,
)

data class ImportacionCsv(
    /** Filas que no estaban importadas antes: las que se guardan en `tr_trades`. */
    val nuevas: List<OperacionCsv>,
    /** Filas ya importadas (en este archivo o en otro anterior). */
    val repetidas: Int,
    val ignoradas: Int,
    /** Nuevo punto de partida de la persona, calculado con todas las operaciones (anteriores y nuevas). */
    val participaciones: List<Participaciones>,
    /** Fecha de la última operación: las compras deducidas hasta ese día dejan de contar. */
    val asOf: LocalDate?,
    /** Todas las operaciones de la persona, las de antes y las nuevas. */
    val todas: List<OperacionCsv> = emptyList(),
    val efectivo: List<FilaEfectivo>,
    val primeraFecha: LocalDate?,
    val ultimaFecha: LocalDate?,
)

/**
 * Lector del CSV de Trade Republic (opcional, ver *CSV de Trade Republic* en docs/PLAN.md). El formato no es
 * público: se sigue el de las exportaciones que lee Portfolio Performance (cabecera en inglés, punto decimal y
 * fechas ISO), con coma o punto y coma de separador. Las columnas se buscan por su nombre. Los mensajes de error
 * nunca incluyen datos de las filas.
 */
object CsvTradeRepublic {

    private val OBLIGATORIAS = listOf("category", "type", "amount")

    /** Decimales del precio medio (HALF_UP), como las participaciones. */
    const val DECIMALES_PRECIO_MEDIO = 6

    /**
     * Orden en que se aplican las operaciones para calcular participaciones y precio medio: por fecha y, dentro del
     * mismo día, las compras antes que las ventas y después el `transaction_id`. Solo usa datos que se guardan en
     * `tr_trades`, para que el resultado dependa del conjunto de filas y no de en cuántos archivos ni en qué orden
     * llegaron.
     *
     * La hora de la fila no entra: `tr_trades` no la guarda, y con ella las filas de un CSV anterior (sin hora)
     * se ordenaban distinto que las del archivo que se está importando (con hora), así que un segundo CSV cambiaba
     * el precio medio de lo ya importado. Las compras van primero porque así una venta del mismo día nunca se
     * encuentra sin participaciones que vender: las participaciones que quedan son siempre compras menos ventas.
     */
    val ORDEN: Comparator<OperacionCsv> = compareBy({ it.fecha }, { if (it.esCompra) 0 else 1 }, { it.transactionId })

    fun leer(texto: String, persona: Persona): LecturaCsv {
        val limpio = texto.removePrefix("﻿")
        val filas = Csv.filas(limpio, Csv.detectarSeparador(limpio))
        require(filas.isNotEmpty()) { "El CSV está vacío" }
        val cabecera = filas.first().map { it.trim().lowercase() }
        val columna = cabecera.withIndex().associate { (i, nombre) -> nombre to i }
        OBLIGATORIAS.forEach { require(it in columna) { "El CSV no parece de Trade Republic: falta la columna $it" } }
        require("date" in columna || "datetime" in columna) { "El CSV no parece de Trade Republic: falta la columna date" }

        val operaciones = mutableListOf<OperacionCsv>()
        val vistos = mutableSetOf<String>()
        val apariciones = mutableMapOf<String, Int>()
        var repetidas = 0
        var ignoradas = 0
        for (fila in filas.drop(1)) {
            fun valor(nombre: String): String? = columna[nombre]?.let { fila.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }
            fun numero(nombre: String): BigDecimal? = valor(nombre)?.let { Decimales.parsear(it) }

            val fecha = fecha(valor("date"), valor("datetime"))
            val importe = numero("amount")
            val categoria = valor("category")
            val tipo = valor("type")
            if (fecha == null || importe == null || categoria == null || tipo == null) {
                ignoradas++
                continue
            }
            val id = valor("transaction_id") ?: idSustituto(fila, apariciones)
            if (!vistos.add(id)) {
                repetidas++
                continue
            }
            val simbolo = valor("symbol")?.let { Isin.normalizar(it) }
            operaciones += OperacionCsv(
                transactionId = id,
                persona = persona,
                fecha = fecha,
                momento = valor("datetime") ?: fecha.toString(),
                categoria = categoria.uppercase(),
                tipo = tipo.uppercase(),
                isin = simbolo?.takeIf { Isin.esValido(it) && valor("asset_class")?.uppercase() != "CRYPTO" },
                nombre = valor("name"),
                participaciones = numero("shares"),
                precio = numero("price"),
                importe = Dinero.deEuros(importe),
                comision = numero("fee")?.let { Dinero.deEuros(it) } ?: Dinero.CERO,
                impuesto = numero("tax")?.let { Dinero.deEuros(it) } ?: Dinero.CERO,
                descripcion = valor("description") ?: valor("payment_reference"),
                contraparte = valor("counterparty_name"),
            )
        }
        return LecturaCsv(operaciones, repetidas, ignoradas)
    }

    /**
     * Lee el CSV y lo une con lo ya importado de esa persona sin duplicar: importar el mismo archivo dos veces
     * no añade filas y deja las mismas participaciones.
     */
    fun importar(texto: String, persona: Persona, anteriores: Iterable<OperacionCsv>): ImportacionCsv {
        val lectura = leer(texto, persona)
        val previas = anteriores.filter { it.persona == persona }
        val idsPrevios = previas.map { it.transactionId }.toSet()
        val nuevas = lectura.operaciones.filter { it.transactionId !in idsPrevios }
        val todas = previas + nuevas
        return ImportacionCsv(
            nuevas = nuevas,
            repetidas = lectura.repetidas + (lectura.operaciones.size - nuevas.size),
            ignoradas = lectura.ignoradas,
            participaciones = participaciones(persona, todas),
            asOf = todas.maxOfOrNull { it.fecha },
            todas = todas,
            efectivo = filasEfectivo(lectura.operaciones),
            primeraFecha = lectura.operaciones.minOfOrNull { it.fecha },
            ultimaFecha = lectura.operaciones.maxOfOrNull { it.fecha },
        )
    }

    /**
     * Participaciones de partida por ETF: compras menos ventas, en el orden de [ORDEN]. El resultado solo depende
     * del conjunto de operaciones, no del orden de la lista. El coste de lo que queda incluye las
     * comisiones de las compras; una venta se lleva la parte proporcional del coste (precio medio). `as_of` es la
     * fecha de la última operación de la persona, la misma para todos sus ETF. Se devuelven también los ETF que han
     * quedado a cero, con precio medio 0, para que el punto de partida conserve su fecha.
     */
    fun participaciones(persona: Persona, operaciones: Iterable<OperacionCsv>): List<Participaciones> {
        val suyas = operaciones.filter { it.persona == persona }.distinctBy { it.transactionId }
        val asOf = suyas.maxOfOrNull { it.fecha } ?: return emptyList()
        val porIsin = suyas
            .filter { (it.esCompra || it.esVenta) && it.isin != null && it.participaciones != null }
            .sortedWith(ORDEN)
            .groupBy { it.isin!! }
            .toSortedMap()
        return porIsin.map { (isin, ops) ->
            var cantidad = BigDecimal.ZERO
            var coste = BigDecimal.ZERO
            for (op in ops) {
                val n = op.participaciones!!.abs()
                if (op.esCompra) {
                    cantidad += n
                    coste += op.importe.aEuros().abs() + op.comision.aEuros().abs()
                } else if (n >= cantidad) {
                    cantidad = BigDecimal.ZERO
                    coste = BigDecimal.ZERO
                } else {
                    coste -= coste.multiply(n).divide(cantidad, 10, RoundingMode.HALF_UP)
                    cantidad -= n
                }
            }
            val precioMedio = if (cantidad.signum() == 0) BigDecimal.ZERO
            else coste.divide(cantidad, DECIMALES_PRECIO_MEDIO, RoundingMode.HALF_UP)
            Participaciones(persona, isin, cantidad.stripTrailingZeros(), precioMedio, asOf, OrigenParticipaciones.CSV)
        }
    }

    /**
     * Lo que cambian las participaciones de cada ETF con las operaciones: compras menos ventas, sin más. Sirve cuando el
     * CSV no empieza en la primera compra (ver [PropuestaCsv]): entonces no son todas las que hay, solo lo que cambió.
     */
    fun cambioDeParticipaciones(persona: Persona, operaciones: Iterable<OperacionCsv>): Map<String, BigDecimal> =
        operaciones.filter { it.persona == persona && (it.esCompra || it.esVenta) && it.isin != null && it.participaciones != null }
            .distinctBy { it.transactionId }
            .groupBy { it.isin!! }
            .mapValues { (_, ops) -> ops.fold(BigDecimal.ZERO) { s, op -> if (op.esCompra) s + op.participaciones!!.abs() else s - op.participaciones!!.abs() } }
            .toSortedMap()

    /** Una fila por operación que mueve efectivo. Concepto: la descripción o, si no hay, la contraparte, el nombre o el tipo. */
    fun filasEfectivo(operaciones: Iterable<OperacionCsv>): List<FilaEfectivo> =
        operaciones.filter { it.efectivo != Dinero.CERO }.map { op ->
            val concepto = op.descripcion ?: op.contraparte ?: op.nombre ?: op.tipo
            FilaEfectivo(op.fecha, op.efectivo, concepto, op.contraparte ?: op.nombre)
        }

    /**
     * Completa el concepto y la contraparte vacíos de los movimientos de Trade Republic con las filas del CSV de
     * la misma fecha e importe, una fila para cada movimiento. Nunca cambia lo que ya dio el banco. Hay que
     * pasarle solo los movimientos de la cuenta de Trade Republic de la persona del CSV. Repetirlo no cambia nada:
     * primero se apartan las filas que ya completaron un movimiento en una pasada anterior.
     */
    fun completarMovimientos(movimientos: List<Movimiento>, filas: Iterable<FilaEfectivo>): List<Movimiento> {
        val resultado = movimientos.toMutableList()
        val usados = mutableSetOf<Int>()
        fun buscar(fila: FilaEfectivo, condicion: (Movimiento) -> Boolean): Int? = resultado.indices.firstOrNull { i ->
            val m = resultado[i]
            i !in usados && m.fecha == fila.fecha && m.importe == fila.importe && condicion(m)
        }?.also { usados += it }

        val pendientes = filas.filter { fila -> buscar(fila) { it.descripcion == fila.descripcion } == null }
        for (fila in pendientes) {
            val i = buscar(fila) { it.descripcion.isBlank() } ?: continue
            val m = resultado[i]
            resultado[i] = m.copy(descripcion = fila.descripcion, contraparte = m.contraparte ?: fila.contraparte)
        }
        return resultado
    }

    private fun fecha(date: String?, datetime: String?): LocalDate? =
        (date ?: datetime?.take(10))?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** Para una fila sin `transaction_id`: hash de su contenido y del número de vez que aparece igual en el archivo. */
    private fun idSustituto(fila: List<String>, apariciones: MutableMap<String, Int>): String {
        val contenido = fila.joinToString("\u001F") { it.trim() }
        val n = apariciones.merge(contenido, 1, Int::plus)!!
        val hash = MessageDigest.getInstance("SHA-256").digest("$contenido\u001F$n".toByteArray())
        return "sin-id-" + hash.take(12).joinToString("") { "%02x".format(it) }
    }
}
