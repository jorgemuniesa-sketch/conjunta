package es.carteraconjunta.app.ui.graficos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.TotalesMes
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/*
 * Lógica de presentación de los gráficos, en funciones puras para probarla con JUnit. Los importes siguen en
 * céntimos (Long) o en Dinero; solo las fracciones de pantalla que se dibujan pasan a Float.
 */

/** Eje vertical en céntimos, con marcas redondas de [minimo] a [maximo] (los dos incluidos). */
data class Escala(val minimo: Long, val maximo: Long, val marcas: List<Long>) {
    /** Posición de [valor] de 0 (abajo) a 1 (arriba). */
    fun fraccion(valor: Long): Float =
        if (maximo == minimo) 0.5f else (valor - minimo).toFloat() / (maximo - minimo).toFloat()
}

object Escalas {
    private const val EURO = 100L

    /**
     * Escala que contiene todos los [valores] con unas [objetivo] divisiones de paso redondo (1, 2, 2,5 o 5 por una
     * potencia de diez, nunca menos de 1 €). Con [desdeCero], el cero queda siempre dentro.
     */
    fun de(valores: Collection<Long>, objetivo: Int = 4, desdeCero: Boolean = false): Escala {
        if (valores.isEmpty()) return Escala(0, EURO, listOf(0, EURO))
        var bajo = valores.min()
        var alto = valores.max()
        if (desdeCero) {
            bajo = minOf(bajo, 0)
            alto = maxOf(alto, 0)
        }
        if (bajo == alto) {
            val margen = maxOf(Math.abs(bajo) / 10, EURO)
            bajo = if (desdeCero && bajo == 0L) 0 else bajo - margen
            alto += margen
        }
        val paso = pasoRedondo((alto - bajo) / objetivo.coerceAtLeast(1))
        val inicio = Math.floorDiv(bajo, paso) * paso
        val fin = -Math.floorDiv(-alto, paso) * paso
        val marcas = generateSequence(inicio) { it + paso }.takeWhile { it <= fin }.toList()
        return Escala(inicio, fin, marcas)
    }

    /** El menor paso redondo (1, 2, 2,5, 5 o 10 por una potencia de diez) que no baja de [bruto]; como poco 1 €. */
    fun pasoRedondo(bruto: Long): Long {
        if (bruto <= EURO) return EURO
        var potencia = 1L
        while (potencia <= bruto / 10) potencia *= 10
        val candidatos = listOfNotNull(potencia, 2 * potencia, (potencia * 5 / 2).takeIf { potencia >= 10 }, 5 * potencia, 10 * potencia)
        return candidatos.sorted().first { it >= bruto }
    }

    /** Posición horizontal de cada fecha de 0 a 1, proporcional a los días. Con una sola fecha, en el centro. */
    fun posiciones(fechas: List<LocalDate>): List<Float> {
        if (fechas.isEmpty()) return emptyList()
        if (fechas.size == 1) return listOf(0.5f)
        val inicio = fechas.first().toEpochDay()
        val dias = (fechas.last().toEpochDay() - inicio).coerceAtLeast(1)
        return fechas.map { (it.toEpochDay() - inicio).toFloat() / dias }
    }

    /** Índice del punto más cercano a la posición [x] (de 0 a 1) en [posiciones], ordenadas de menor a mayor. */
    fun masCercano(posiciones: List<Float>, x: Float): Int {
        require(posiciones.isNotEmpty()) { "Sin puntos" }
        var mejor = 0
        posiciones.forEachIndexed { i, p -> if (Math.abs(p - x) < Math.abs(posiciones[mejor] - x)) mejor = i }
        return mejor
    }

    /**
     * El día al que lleva un ajuste de TalkBack (subir o bajar el control): el que pide [valor] o, si es el mismo en el que
     * ya se está ([desde]), el de al lado en ese sentido, para que con pocos días cada paso mueva uno. null si ya no hay más.
     */
    fun diaAjustado(valor: Float, desde: Int, ultimo: Int): Int? {
        if (ultimo < 1) return null
        val pedido = Math.round(valor)
        val dia = when {
            valor > desde -> maxOf(pedido, desde + 1)
            valor < desde -> minOf(pedido, desde - 1)
            else -> desde
        }.coerceIn(0, ultimo)
        return dia.takeIf { it != desde }
    }

    /** Cada valor entre el mayor en valor absoluto, de -1 a 1 (barras divergentes). Todo ceros: todo ceros. */
    fun divergentes(valores: List<Long>): List<Float> {
        val maximo = valores.maxOfOrNull { Math.abs(it) } ?: 0L
        return valores.map { if (maximo == 0L) 0f else it.toFloat() / maximo }
    }
}

/** Periodos del selector del gráfico de evolución. */
enum class Periodo(val etiqueta: String, val nombre: String) {
    MES("1M", "el último mes"),
    TRIMESTRE("3M", "los últimos 3 meses"),
    ANO("1A", "el último año"),
    TODO("Todo", "todo el historial");

    /** Primera fecha que entra en el periodo; null = sin límite. */
    fun desde(hoy: LocalDate): LocalDate? = when (this) {
        MES -> hoy.minusMonths(1)
        TRIMESTRE -> hoy.minusMonths(3)
        ANO -> hoy.minusYears(1)
        TODO -> null
    }

    /** Los elementos de [lista] (ordenada por fecha) que caen en el periodo. */
    fun <T> recortar(lista: List<T>, hoy: LocalDate, fecha: (T) -> LocalDate): List<T> {
        val inicio = desde(hoy) ?: return lista
        return lista.filter { !fecha(it).isBefore(inicio) }
    }
}

/** Variación de [inicio] a [fin]: importe y tanto por ciento con 2 decimales (null si se parte de cero). */
data class Variacion(val importe: Dinero, val porcentaje: BigDecimal?) {
    companion object {
        fun de(inicio: Dinero, fin: Dinero): Variacion {
            val cambio = fin - inicio
            val base = Math.abs(inicio.centimos)
            val porcentaje = if (base == 0L) null
            else BigDecimal.valueOf(cambio.centimos).multiply(CIEN).divide(BigDecimal.valueOf(base), 2, RoundingMode.HALF_UP)
            return Variacion(cambio, porcentaje)
        }

        private val CIEN = BigDecimal(100)
    }
}

/** Una parte de un reparto antes de agrupar: [clave] identifica la parte (ISIN, índice, categoría…). */
data class Parte(val clave: String, val etiqueta: String, val importe: Dinero)

/** Una porción del donut: [porcentaje] con un decimal (todas suman 100,0) y [fraccion] para dibujar. */
data class Porcion(val clave: String, val etiqueta: String, val importe: Dinero, val porcentaje: BigDecimal, val fraccion: Float)

object Reparto {
    const val OTROS = "otros"

    /**
     * Porciones de mayor a menor. Las partes de la misma clave se suman y las que no son positivas no se dibujan.
     * Si hay más de [maximo], las más pequeñas se juntan en una porción [OTROS] con la etiqueta [etiquetaOtros].
     * Los porcentajes se redondean por el método del mayor resto, para que sumen exactamente 100,0.
     */
    fun porciones(partes: List<Parte>, etiquetaOtros: String, maximo: Int = 6): List<Porcion> {
        val unidas = partes.groupBy { it.clave }
            .map { (clave, grupo) -> Parte(clave, grupo.first().etiqueta, Dinero(grupo.sumOf { it.importe.centimos })) }
            .filter { it.importe.centimos > 0 }
            .sortedWith(compareByDescending<Parte> { it.importe.centimos }.thenBy { it.etiqueta })
        val visibles = if (unidas.size <= maximo || maximo < 2) unidas else {
            val resto = unidas.drop(maximo - 1)
            unidas.take(maximo - 1) + Parte(OTROS, etiquetaOtros, Dinero(resto.sumOf { it.importe.centimos }))
        }
        val total = visibles.sumOf { it.importe.centimos }
        if (total == 0L) return emptyList()
        val decimas = repartirDecimas(visibles.map { it.importe.centimos }, total)
        return visibles.mapIndexed { i, p ->
            Porcion(p.clave, p.etiqueta, p.importe, BigDecimal.valueOf(decimas[i], 1), p.importe.centimos.toFloat() / total)
        }
    }

    /** Décimas de punto (de 1000) de cada importe sobre [total], que suman exactamente 1000. */
    private fun repartirDecimas(importes: List<Long>, total: Long): List<Long> {
        val exactas = importes.map { BigDecimal.valueOf(it).multiply(MIL).divide(BigDecimal.valueOf(total), 12, RoundingMode.DOWN) }
        val enteras = exactas.map { it.setScale(0, RoundingMode.DOWN).toLong() }.toMutableList()
        val faltan = 1000 - enteras.sum()
        exactas.indices.sortedByDescending { exactas[it] - BigDecimal.valueOf(enteras[it]) }
            .take(faltan.toInt().coerceAtLeast(0))
            .forEach { enteras[it] = enteras[it] + 1 }
        return enteras
    }

    private val MIL = BigDecimal(1000)
}

object Meses {
    /** Los [n] meses que acaban en [hasta], del más antiguo al más reciente. */
    fun ultimos(hasta: YearMonth, n: Int): List<YearMonth> = (n - 1 downTo 0).map { hasta.minusMonths(it.toLong()) }

    /** Media de [importes] redondeada al céntimo (mitades hacia arriba); cero si no hay ninguno. */
    fun media(importes: List<Dinero>): Dinero {
        if (importes.isEmpty()) return Dinero.CERO
        val suma = BigDecimal.valueOf(importes.sumOf { it.centimos })
        return Dinero(suma.divide(BigDecimal.valueOf(importes.size.toLong()), 0, RoundingMode.HALF_UP).longValueExact())
    }

    /** Ahorro entre ingresos, en tanto por ciento con un decimal; null sin ingresos. */
    fun tasaAhorro(ingresos: Dinero, ahorro: Dinero): BigDecimal? {
        if (ingresos.centimos <= 0) return null
        return BigDecimal.valueOf(ahorro.centimos).multiply(BigDecimal(100))
            .divide(BigDecimal.valueOf(ingresos.centimos), 1, RoundingMode.HALF_UP)
    }

    /** Un [TotalesMes] por cada mes de [meses]; los que no tienen movimientos, a cero. */
    fun alinear(totales: List<TotalesMes>, meses: List<YearMonth>): List<TotalesMes> {
        val porMes = totales.associateBy { it.mes }
        return meses.map { porMes[it] ?: TotalesMes(it, Dinero.CERO, Dinero.CERO, Dinero.CERO, emptyMap(), emptyMap()) }
    }
}
