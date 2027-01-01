package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.NormalizarMovimientos
import es.carteraconjunta.core.cartera.Isin
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.pdf.PaginaPdf
import es.carteraconjunta.core.pdf.Palabra
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Lo leído de un extracto de cuenta en PDF. */
data class LecturaExtracto(
    val operaciones: List<OperacionCsv>,
    /** Filas de la tabla a las que no se les ve el día o si entran o salen. */
    val ignoradas: Int,
    /** Si empezando en el saldo inicial y sumando las filas se llega al final: entonces no falta ninguna. null si el PDF no los dice. */
    val cuadra: Boolean?,
)

/**
 * Lector del extracto de cuenta de Trade Republic en PDF (ver *Extracto en PDF* en docs/PLAN.md): la otra forma de saber de
 * qué es cada pago, para quien no puede sacar el CSV. Lleva una fila por movimiento con el día, el tipo («Transacción con
 * tarjeta»), la descripción (el comercio, a quién va una transferencia, el ISIN y las participaciones de una compra), lo que
 * entra o sale y el saldo.
 *
 * Cada fila tiene una sola línea con dos importes, el suyo y el saldo; de ella salen las demás celdas, que pueden ocupar
 * varias líneas y van centradas en ella. Si entra o sale se sabe por el saldo, que sube o baja justo ese importe; donde no se
 * ve (una fila perdida), por la columna en la que está. Función pura: nunca guarda ni enseña el texto del archivo.
 */
object ExtractoTradeRepublic {

    /** Con qué empiezan los identificadores de estas filas en `tr_trades`. */
    const val PREFIJO = "pdf-"

    /** Si una fila de `tr_trades` salió de un extracto en PDF y no de un CSV. */
    fun esDeExtracto(op: OperacionCsv): Boolean = op.transactionId.startsWith(PREFIJO)

    /**
     * Las [operaciones] de una persona sin las de los extractos que ya vienen en un CSV, que lleva más datos: el mismo pago
     * no puede poner nombre a dos movimientos. Son el mismo si mueven lo mismo y los separan [MISMO_PAGO] días o menos (el
     * CSV dice el día del pago y el extracto puede decir el del apunte); cada fila del CSV quita una sola.
     */
    fun sinRepetir(operaciones: List<OperacionCsv>): List<OperacionCsv> {
        val (extracto, csv) = operaciones.partition(::esDeExtracto)
        if (extracto.isEmpty() || csv.isEmpty()) return operaciones
        val libres = csv.sortedWith(compareBy({ it.fecha }, { it.transactionId })).groupByTo(HashMap()) { it.efectivo.centimos }
        return csv + extracto.sortedWith(compareBy({ it.fecha }, { it.transactionId })).filter { op ->
            fun dias(otra: OperacionCsv) = abs(ChronoUnit.DAYS.between(op.fecha, otra.fecha))
            val suyas = libres[op.efectivo.centimos]
            val misma = suyas?.minByOrNull(::dias)?.takeIf { dias(it) <= MISMO_PAGO }
            if (misma != null) suyas.remove(misma)
            misma == null
        }
    }

    /**
     * Un PDF que no es el extracto, o que viene de otra forma: el motivo lleva cuántas páginas y palabras tiene, que no son
     * datos de nadie y dicen por dónde mirar si vuelve a pasar.
     */
    private fun noVale(motivo: String, paginas: List<PaginaPdf>): Nothing {
        val importes = paginas.sumOf { p -> p.lineas.sumOf { importes(it).size } }
        throw IllegalArgumentException("$motivo (${paginas.size} pág., ${paginas.sumOf { p -> p.lineas.sumOf { it.size } }} palabras, $importes importes)")
    }

    /** Lo que empieza cada tabla de movimientos y dónde está cada columna. */
    private class Columnas(val tipo: Double, val descripcion: Double, val entrada: Double?, val salida: Double?, val saldo: Double?)

    /** Una fila a medio leer. */
    private class Fila(val fecha: String, val tipo: String, val descripcion: String, val centimos: Long, val saldo: Long, val dondeImporte: Double, val columnas: Columnas)

    /** @throws IllegalArgumentException si el PDF no es el extracto de cuenta de Trade Republic (mensaje sin datos). */
    fun leer(paginas: List<PaginaPdf>, persona: Persona): LecturaExtracto {
        val filas = mutableListOf<Fila>()
        var columnas: Columnas? = null
        var resumen: List<Long>? = null
        var acabada = false
        for (p in paginas) {
            val cabecera = cabecera(p)
            if (cabecera != null) { columnas = cabecera.first; acabada = false }
            val desde = cabecera?.second ?: Double.NEGATIVE_INFINITY
            if (filas.isEmpty()) resumen = resumen ?: resumenDe(if (cabecera == null) p.lineas else p.lineas.filter { it.first().y < desde })
            // La tabla sigue en la página siguiente aunque no repita los títulos, hasta que empieza otra cosa.
            if (columnas == null || acabada) continue
            val fin = p.lineas.firstOrNull { it.first().y > desde && acaba(it) }?.first()?.y
            acabada = fin != null
            filas += filasDe(p, columnas, desde, fin ?: Double.MAX_VALUE)
        }
        if (columnas == null) noVale("no parece el extracto de cuenta de Trade Republic", paginas)
        if (filas.isEmpty()) noVale("no tiene ningún movimiento que se pueda leer", paginas)
        return conSigno(filas, persona, resumen)
    }

    // --- La tabla ---

    /** La cabecera de la tabla en la página (FECHA, TIPO y DESCRIPCIÓN en la misma línea) y hasta dónde baja. */
    private fun cabecera(p: PaginaPdf): Pair<Columnas, Double>? {
        for (linea in p.lineas) {
            val fecha = linea.firstOrNull { normal(it) in FECHA } ?: continue
            val tipo = linea.firstOrNull { it.x0 > fecha.x0 && normal(it) in TIPO } ?: continue
            val descripcion = linea.firstOrNull { it.x0 > tipo.x0 && normal(it) in DESCRIPCION } ?: continue
            // ENTRADA, SALIDA y BALANCE pueden ir en esa línea o partidas entre la de encima y la de debajo.
            val cerca = p.lineas.flatten().filter { abs(it.y - fecha.y) < 2.5 * fecha.alto && it.x0 > descripcion.x1 }
            fun donde(palabras: Set<String>) = cerca.filter { normal(it) in palabras }.minByOrNull { it.x0 }?.x0
            val saldo = donde(SALDO)
            val columnas = Columnas(
                tipo = (tipo.x0 - MARGEN), descripcion = (descripcion.x0 - MARGEN),
                entrada = donde(ENTRADA), salida = donde(SALIDA), saldo = saldo,
            )
            // Solo las palabras del título: la primera fila puede ir muy pegada.
            return columnas to (cerca.filter { normal(it) in CABECERA }.maxOfOrNull { it.y } ?: fecha.y).coerceAtLeast(fecha.y) + fecha.alto * 0.3
        }
        return null
    }

    /** Si la línea es el título de lo que va detrás de los movimientos: el resumen, las notas o los fondos monetarios. */
    private fun acaba(linea: List<Palabra>): Boolean = Texto.normalizar(linea.joinToString(" ") { it.texto }).let { t -> DETRAS.any(t::startsWith) }

    private class Importe(val centimos: Long, val x0: Double, val x1: Double)

    private fun filasDe(p: PaginaPdf, c: Columnas, desde: Double, hasta: Double): List<Fila> {
        val lineas = p.lineas.filter { it.first().y > desde && it.first().y < hasta }
        // La línea de cada fila: acaba en dos importes, el suyo y el saldo.
        val principales = lineas.mapNotNull { linea -> importes(linea).takeLast(2).takeIf { it.size == 2 && it[0].x0 > c.descripcion }?.let { linea.first().y to it } }
        if (principales.isEmpty()) return emptyList()
        val izquierdaDeImportes = principales.minOf { it.second[0].x0 } - 0.5
        val ultima = principales.last().first
        val palabras = lineas.flatten().filter { it.y < ultima + MAX_LINEAS * it.alto }
        val fechas = palabras.filter { it.x0 < c.tipo }
        val tipos = palabras.filter { it.x0 >= c.tipo && it.x0 < c.descripcion }
        val textos = palabras.filter { it.x0 >= c.descripcion && it.x1 <= izquierdaDeImportes + MARGEN }
        val ys = principales.map { it.first }
        // Las celdas van centradas en su línea o empiezan en ella, todas igual: lo que mejor cuadre en las tres columnas.
        val columnas = listOf(fechas, tipos, textos)
        val (porFecha, porTipo, porTexto) = listOf(0.5, 0.0).map { ancla -> columnas.map { repartir(it, ys, ancla) } }
            .minBy { reparto -> reparto.sumOf { it.second } }.map { it.first }
        return principales.mapIndexed { i, (_, importes) ->
            Fila(
                porFecha[i], porTipo[i], porTexto[i], abs(importes[0].centimos), importes[1].centimos,
                (importes[0].x0 + importes[0].x1) / 2, c,
            )
        }
    }

    /**
     * El texto de la celda de cada fila en una columna, y lo mal que encaja. [ys] es la altura de la línea de los importes
     * de cada fila; las líneas de una celda van seguidas, y esa altura es la de la mitad de la celda ([ancla] 0,5) o la de
     * su primera línea (0). Entre todas las formas de repartir las líneas en orden se queda con la que mejor encaja; lo que
     * no es de ninguna fila (el pie de la página) se deja fuera.
     */
    private fun repartir(palabras: List<Palabra>, ys: List<Double>, ancla: Double): Pair<List<String>, Double> {
        val lineas = enLineas(palabras)
        val n = lineas.size
        val m = ys.size
        if (n == 0) return List(m) { "" } to 0.0
        val alto = lineas.map { it.first().alto }.sorted()[n / 2]
        fun y(k: Int) = lineas[k].first().y
        val fuera = FUERA * alto
        // coste[i][k]: lo mejor con las filas desde la i y las líneas desde la k; cuantas[i][k], cuántas se lleva la fila i (-1: se salta la línea).
        val coste = Array(m + 1) { DoubleArray(n + 1) { Double.MAX_VALUE } }
        val cuantas = Array(m + 1) { IntArray(n + 1) }
        for (k in 0..n) coste[m][k] = (n - k) * fuera
        for (i in m - 1 downTo 0) for (k in n downTo 0) {
            // Ninguna: la celda se queda vacía.
            var mejor = coste[i + 1][k] + VACIA * alto
            var con = 0
            if (k < n && coste[i][k + 1] + fuera < mejor) { mejor = coste[i][k + 1] + fuera; con = -1 }
            var j = k
            while (j < n && j - k < MAX_LINEAS && (j == k || y(j) - y(j - 1) <= SEGUIDAS * alto)) {
                val este = coste[i + 1][j + 1] + abs(y(k) + (y(j) - y(k)) * ancla - ys[i])
                if (este < mejor) { mejor = este; con = j - k + 1 }
                j++
            }
            coste[i][k] = mejor
            cuantas[i][k] = con
        }
        val salida = MutableList(m) { "" }
        var i = 0
        var k = 0
        while (i < m) {
            val con = cuantas[i][k]
            if (con < 0) { k++; continue }
            salida[i] = lineas.subList(k, k + con).joinToString(" ") { l -> l.joinToString(" ") { it.texto } }
            k += con
            i++
        }
        return salida to coste[0][0]
    }

    /** Las palabras de una columna en líneas: dentro de una celda todas las de una línea están a la misma altura. */
    private fun enLineas(palabras: List<Palabra>): List<List<Palabra>> {
        val salida = ArrayList<MutableList<Palabra>>()
        for (w in palabras.sortedBy { it.y }) {
            val ultima = salida.lastOrNull()
            if (ultima != null && w.y - ultima.first().y <= 0.3 * w.alto) ultima += w else salida += mutableListOf(w)
        }
        return salida.map { l -> l.sortedBy { it.x0 } }
    }

    // --- Los importes ---

    /** Los importes en euros de una línea, con su signo si lo llevan: «1.234,56 €», «€1,234.56», «12,30 EUR». */
    private fun importes(linea: List<Palabra>): List<Importe> {
        val salida = mutableListOf<Importe>()
        linea.forEachIndexed { i, w ->
            val moneda = EUROS.any { it in w.texto } || linea.getOrNull(i + 1)?.texto in EUROS || (i > 0 && linea[i - 1].texto in EUROS)
            if (!moneda) return@forEachIndexed
            centimos(w.texto)?.let { salida += Importe(it, w.x0, w.x1) }
        }
        return salida
    }

    /** Los céntimos de una cifra con dos decimales; null si no lo es. */
    internal fun centimos(texto: String): Long? {
        val t = EUROS.fold(texto) { s, e -> s.replace(e, "") }.trim().replace('\u2212', '-')
        val m = CIFRA.matchEntire(t) ?: return null
        val entero = m.groupValues[2].filter(Char::isDigit).toLongOrNull() ?: return null
        val valor = entero * 100 + m.groupValues[3].toLong()
        return if (m.groupValues[1] == "-") -valor else valor
    }

    /** «Cuenta corriente 1.000,00 € 1.610,92 € 722,01 € 1.888,91 €»: el saldo de antes, lo que entra, lo que sale y el final. */
    private fun resumenDe(lineas: List<List<Palabra>>): List<Long>? = lineas.firstNotNullOfOrNull { l -> importes(l).map { it.centimos }.takeIf { it.size == 4 } }

    // --- De la tabla a las operaciones ---

    private fun conSigno(filas: List<Fila>, persona: Persona, resumen: List<Long>?): LecturaExtracto {
        // Por el saldo: la fila de antes en un extracto de más antiguo a más nuevo, la de después en uno al revés.
        fun porSaldo(previo: Long?, f: Fila): Int? = when {
            previo == null || f.centimos == 0L -> null
            previo + f.centimos == f.saldo -> 1
            previo - f.centimos == f.saldo -> -1
            else -> null
        }
        val inicial = resumen?.first()
        val deAntiguo = filas.indices.map { i -> porSaldo(if (i == 0) inicial else filas[i - 1].saldo, filas[i]) }
        val deNuevo = filas.indices.map { i -> porSaldo(if (i == filas.lastIndex) inicial else filas[i + 1].saldo, filas[i]) }
        val alReves = deNuevo.count { it != null } > deAntiguo.count { it != null }
        val signos = if (alReves) deNuevo else deAntiguo
        // Dónde caen los que entran y los que salen, para los que no se saben por el saldo.
        fun media(signo: Int) = filas.indices.filter { signos[it] == signo }.map { filas[it].dondeImporte }.takeIf { it.isNotEmpty() }?.average()
        val entran = media(1)
        val salen = media(-1)

        val operaciones = mutableListOf<OperacionCsv>()
        val veces = HashMap<String, Int>()
        var ignoradas = 0
        filas.forEachIndexed { i, f ->
            val fecha = fecha(f.fecha)
            val signo = signos[i] ?: porColumna(f, entran, salen)
            if (fecha == null || signo == null || f.centimos == 0L) {
                ignoradas++
                return@forEachIndexed
            }
            operaciones += operacion(persona, fecha, f.tipo, f.descripcion, Dinero(signo * f.centimos), veces)
        }
        val cuadra = resumen?.let { (antes, entra, sale, final) ->
            val bien = ignoradas == 0 && antes + operaciones.sumOf { it.importe.centimos } == final
            // Lo que entra y lo que sale también, si no hay dos errores que se tapen.
            bien && operaciones.sumOf { maxOf(0L, it.importe.centimos) } == entra && operaciones.sumOf { maxOf(0L, -it.importe.centimos) } == sale
        }
        return LecturaExtracto(operaciones, ignoradas, cuadra)
    }

    private fun porColumna(f: Fila, entran: Double?, salen: Double?): Int? {
        val e = entran ?: f.columnas.entrada ?: return null
        val s = salen ?: f.columnas.salida ?: return null
        if (e == s) return null
        return if (abs(f.dondeImporte - e) < abs(f.dondeImporte - s)) 1 else -1
    }

    /** «01 oct 2026», «01 sept 2026», «Oct 1, 2026», «01.10.2026». */
    internal fun fecha(texto: String): LocalDate? {
        val t = Texto.normalizar(texto)
        val (dia, mes, ano) = CON_MES.find(t)?.destructured?.let { (d, m, a) -> Triple(d, mesDe(m), a) }
            ?: MES_DELANTE.find(t)?.destructured?.let { (m, d, a) -> Triple(d, mesDe(m), a) }
            ?: CON_NUMEROS.find(t)?.destructured?.let { (d, m, a) -> Triple(d, m.toInt(), a) }
            ?: return null
        return mes?.let { runCatching { LocalDate.of(ano.toInt(), it, dia.toInt()) }.getOrNull() }
    }

    private fun mesDe(nombre: String): Int? = MESES.indexOfFirst { formas -> formas.any { nombre.startsWith(it) } }.takeIf { it >= 0 }?.plus(1)

    private fun operacion(persona: Persona, fecha: LocalDate, tipo: String, descripcion: String, importe: Dinero, veces: HashMap<String, Int>): OperacionCsv {
        val normalTipo = Texto.normalizar(tipo)
        val texto = descripcion.replace(ESPACIOS, " ").trim()
        val normalTexto = Texto.normalizar(texto)
        val clase = claseDe(normalTipo, normalTexto, importe)
        val isin = ISIN.findAll(texto).map { it.value }.firstOrNull(Isin::esValido)
        val deValores = clase == "BUY" || clase == "SELL"
        val cuantas = if (deValores) CANTIDAD.find(texto)?.groupValues?.get(1)?.let { ConceptoInversion.numero(it) }?.takeIf { it.signum() > 0 } else null
        // Lo que solo dice cuentas («Ingreso aceptado: ES… a DE…») o nada («PayOut to transit») no es un texto para una lista.
        val cuentas = if (clase == "TRANSFER") CUENTA.findAll(texto).mapNotNull { NormalizarMovimientos.iban(it.value) }.toList() else emptyList()
        val sinNombre = clase == "TRANSFER" && (SIN_NOMBRE.any(normalTexto::startsWith) || "to transit" in normalTexto || normalTexto.isEmpty())
        // De quién es la cuenta: la de fuera va delante en lo que entra. En lo que sale solo se sabe si no hay más que una.
        val cuenta = cuentas.firstOrNull().takeIf { importe > Dinero.CERO || cuentas.size == 1 }
        val escrito = when {
            !sinNombre -> texto
            importe > Dinero.CERO -> if (cuenta != null) "Incoming transfer from ${cuenta.replace(" ", "")}" else "Transferencia recibida"
            else -> if (cuenta != null) "Outgoing transfer for ${cuenta.replace(" ", "")}" else "Transferencia enviada"
        }
        return OperacionCsv(
            transactionId = identificador(persona, fecha, importe, texto, veces),
            persona = persona,
            fecha = fecha,
            momento = fecha.toString(),
            categoria = CATEGORIA,
            tipo = "EXTRACTO_$clase",
            isin = isin.takeIf { deValores || clase == "DIVIDEND" },
            nombre = isin?.takeIf { deValores }?.let { nombreDelValor(texto, it) },
            participaciones = cuantas,
            precio = cuantas?.let { importe.aEuros().abs().divide(it, DECIMALES_PRECIO, RoundingMode.HALF_UP).stripTrailingZeros() },
            importe = importe,
            comision = Dinero.CERO,
            impuesto = Dinero.CERO,
            descripcion = escrito.ifEmpty { tipo.replace(ESPACIOS, " ").trim() }.ifEmpty { null },
            contraparte = null,
            cuentaContraparte = cuenta,
        )
    }

    /** Qué operación es, con las palabras que entiende [ConceptoDeCsv]. */
    private fun claseDe(tipo: String, texto: String, importe: Dinero): String {
        fun dice(vararg palabras: String) = palabras.any { it in tipo }
        return when {
            dice("bizum") || "bizum" in texto -> "BIZUM"
            dice("comercio", "trade", "trading", "handel") -> when {
                "sell" in texto || "venta" in texto || "verkauf" in texto -> "SELL"
                importe > Dinero.CERO -> "OTHER"
                else -> "BUY"
            }
            dice("comision", "gebuhr") || tipo == "fee" || tipo == "fees" -> "FEE"
            dice("efectivo", "cajero", "withdrawal", "atm", "bargeld") -> "WITHDRAWAL"
            dice("tarjeta", "card", "karte") -> "CARD"
            dice("interes", "interest", "zins") -> "INTEREST"
            "saveback" in texto -> "SAVEBACK"
            dice("rendimiento", "earning", "ertrag", "dividend") -> "DIVIDEND"
            dice("transferencia", "transfer", "uberweisung") -> "TRANSFER"
            else -> "OTHER"
        }
    }

    /** El nombre del ETF, sin el de la sociedad que lo lleva («iShares III Public Limited Company - iShares Core MSCI World…»). */
    private fun nombreDelValor(texto: String, isin: String): String? =
        texto.substringAfter(isin).substringBefore(", quantity").substringBefore(", cantidad").replace(REFERENCIA, "")
            .trim(' ', ',', '·').substringAfterLast(" - ").trim().take(MAX_NOMBRE).trim().ifEmpty { null }

    /**
     * El mismo para la misma fila aunque venga en dos extractos que se pisan: cada uno trae los días enteros, así que la
     * segunda vez del mismo día, importe y texto es la segunda en los dos.
     */
    private fun identificador(persona: Persona, fecha: LocalDate, importe: Dinero, texto: String, veces: HashMap<String, Int>): String {
        val contenido = listOf(persona.id, fecha.toString(), importe.centimos.toString(), texto).joinToString("\u001F")
        val n = veces.merge(contenido, 1, Int::plus)!!
        return PREFIJO + MessageDigest.getInstance("SHA-256").digest("$contenido\u001F$n".toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    }

    private fun normal(w: Palabra): String = Texto.normalizar(w.texto)

    /** `category` de estas filas en `tr_trades`. */
    private const val CATEGORIA = "EXTRACTO"
    private const val MAX_NOMBRE = 60
    private const val MISMO_PAGO = 3L
    private const val DECIMALES_PRECIO = 4

    /** Cuánto puede empezar una celda por delante de su título. */
    private const val MARGEN = 1.5

    /** En altos de letra: lo que cuesta dejar una línea fuera, dejar una celda vacía y lo que separa dos líneas de una celda. */
    private const val FUERA = 2.5
    private const val VACIA = 3.0
    private const val SEGUIDAS = 1.9
    private const val MAX_LINEAS = 12

    private val FECHA = setOf("fecha", "date", "datum")
    private val TIPO = setOf("tipo", "type", "typ")
    private val DESCRIPCION = setOf("descripcion", "description", "beschreibung")
    private val ENTRADA = setOf("entrada", "in", "zahlungseingang")
    private val SALIDA = setOf("salida", "out", "zahlungsausgang")
    private val SALDO = setOf("balance", "saldo")
    private val SIN_NOMBRE = listOf("ingreso aceptado", "deposit accepted", "einzahlung akzeptiert")
    private val DETRAS = listOf(
        "resumen del balance", "resumen del saldo", "cuentas colectivas", "notas sobre", "fondos del mercado", "transacciones de fondos",
        "balance overview", "cash overview", "trust accounts", "notes", "disclaimer", "money market", "barmittelubersicht",
        "treuhandkonten", "hinweise zum", "haftungsausschluss", "geldmarktfonds", "transaktionsubersicht", "datum zahlungsart",
    )
    private val CABECERA = FECHA + TIPO + DESCRIPCION + ENTRADA + SALIDA + SALDO + setOf("de", "dinero", "money")
    private val EUROS = setOf("€", "EUR")
    private val CIFRA = Regex("([-+]?)(\\d{1,3}(?:[.,'\\u00A0\\u202F ]\\d{3})+|\\d+)[.,](\\d{2})")
    private val ESPACIOS = Regex("\\s+")
    private val ISIN = Regex("(?<![A-Z0-9])[A-Z]{2}[A-Z0-9]{9}[0-9](?![A-Z0-9])")
    private val CUENTA = Regex("(?<![A-Za-z0-9])[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}(?![A-Za-z0-9])")
    private val CANTIDAD = Regex("(?i)\\b(?:quantity|cantidad|menge)\\s*:?\\s*([0-9][0-9.,]*[0-9]|[0-9])")

    /** «8006180120240503 KW»: la referencia que llevaban las compras de 2024, y el año de su fecha. */
    private val REFERENCIA = Regex("\\s(?:20\\d{2}\\s+)?\\d{10,}.*$")
    private val CON_MES = Regex("(\\d{1,2})\\.?\\s*(?:de\\s+)?([a-z]{3,})\\.?\\s*(?:de\\s+)?(\\d{4})")
    private val MES_DELANTE = Regex("([a-z]{3,})\\.?\\s*(\\d{1,2}),?\\s*(\\d{4})")
    private val CON_NUMEROS = Regex("(\\d{1,2})[./-](\\d{1,2})[./-](\\d{4})")
    private val MESES = listOf(
        listOf("ene", "jan"), listOf("feb"), listOf("mar", "mrz"), listOf("abr", "apr"), listOf("may", "mai"), listOf("jun"),
        listOf("jul"), listOf("ago", "aug"), listOf("sep"), listOf("oct", "okt"), listOf("nov"), listOf("dic", "dec", "dez"),
    )
}
