package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.ui.graficos.Escalas
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.inversiones.PuntoMercado
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/*
 * Cómo se escribe y se dibuja «Cómo va la bolsa»: el periodo con el que se abre, las fechas y la línea del periodo en
 * fracciones de pantalla. Funciones puras, sin Android, para probarlas con JUnit. Las cuentas son de core.
 */

internal object TextosMercado {

    /**
     * El periodo con el que se abre la tarjeta: el mes si se puede contar; si no, el más largo que haya que no sea
     * «todo»; si no, el que haya. null si no hay nada que contar.
     */
    fun periodoDeFabrica(mercado: Map<PeriodoMercado, MercadoDePeriodo>): PeriodoMercado? = when {
        mercado.isEmpty() -> null
        PeriodoMercado.MES in mercado -> PeriodoMercado.MES
        else -> PeriodoMercado.entries.lastOrNull { it != PeriodoMercado.TODO && it in mercado } ?: mercado.keys.first()
    }

    /**
     * El año de «Este año» si aún es el pasado: del 1 de enero al primer cierre de la bolsa, el último cierre ([hasta]) es de
     * diciembre y la cuenta es la del año que acaba de terminar, que se llama por su número. Si no, null.
     */
    fun anoPasado(hasta: LocalDate, hoy: LocalDate): Int? = hasta.year.takeIf { it < hoy.year }

    /** `2 oct`, o `2 oct 2026` [conAno]: como se ven las fechas en toda la app ([Fechas.corta]). */
    fun dia(fecha: LocalDate, conAno: Boolean = false): String = if (conAno) Fechas.corta(fecha) else Fechas.sinAno(fecha)

    /** `2 de octubre`, o `2 de octubre de 2026` [conAno]: para la voz, con el mes entero. */
    fun diaDicho(fecha: LocalDate, conAno: Boolean = false): String {
        val mes = Formato.mesLargo(YearMonth.from(fecha))
        return "${fecha.dayOfMonth} de " + if (conAno) mes else mes.removeSuffix(" de ${fecha.year}")
    }

    /**
     * Los dos extremos de un periodo, con el año en los dos si no es el mismo: `2 sept` y `2 oct`, `31 dic 2025` y
     * `2 oct 2026`. [dicho], con el mes entero, para la voz.
     */
    fun extremos(desde: LocalDate, hasta: LocalDate, dicho: Boolean = false): Pair<String, String> {
        val conAno = desde.year != hasta.year
        return if (dicho) diaDicho(desde, conAno) to diaDicho(hasta, conAno) else dia(desde, conAno) to dia(hasta, conAno)
    }

    /** `vie 2 oct`: el día de la semana y la fecha, en corto. */
    fun diaCorto(fecha: LocalDate): String = Fechas.DIAS[fecha.dayOfWeek.value - 1].take(3) + " " + Formato.fechaCorta(fecha)

    /** `1,46 %`: un tanto por ciento sin signo, para decirlo con palabras («sube un 1,46 %»). */
    fun porcentajeSinSigno(valor: BigDecimal): String =
        valor.abs().setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',') + Formato.POR_CIENTO

    /** `412,30 €`: un importe sin signo, para decirlo con palabras («gana 412,30 €»). */
    fun importeSinSigno(importe: Dinero): String = Dinero(Math.abs(importe.centimos)).formatear()
}

/**
 * La línea de un periodo lista para dibujar: cada punto en fracciones de 0 a 1 (x: el tiempo; y: 0 abajo), con el
 * punto de partida siempre a la vista. Los tantos por ciento son sobre el principio del periodo.
 */
internal data class TrazoMercado(
    val puntos: List<Pair<Float, Float>>,
    /** La altura del punto de partida (el 100 del índice), de 0 a 1. */
    val base: Float,
    /** Lo más alto a lo que ha llegado y su día. */
    val maximo: BigDecimal,
    val diaMaximo: LocalDate,
    /** Lo más bajo y su día. */
    val minimo: BigDecimal,
    val diaMinimo: LocalDate,
    /** Dónde acaba. */
    val final: BigDecimal,
) {
    companion object {
        /** Con menos puntos no hay línea que enseñar: dos son solo el principio y el final. */
        const val MINIMO_PUNTOS = 3

        private val CIEN = BigDecimal(100)

        fun de(serie: List<PuntoMercado>): TrazoMercado? {
            if (serie.size < MINIMO_PUNTOS) return null
            val alto = serie.maxBy { it.indice }
            val bajo = serie.minBy { it.indice }
            val techo = alto.indice.max(CIEN)
            val suelo = bajo.indice.min(CIEN)
            val rango = techo.subtract(suelo)
            // Solo las coordenadas pasan a fracciones de pantalla; las cifras siguen en BigDecimal.
            fun altura(indice: BigDecimal): Float =
                if (rango.signum() == 0) 0.5f else indice.subtract(suelo).toFloat() / rango.toFloat()
            val x = Escalas.posiciones(serie.map { it.fecha })
            return TrazoMercado(
                puntos = serie.mapIndexed { i, punto -> x[i] to altura(punto.indice) },
                base = altura(CIEN),
                maximo = alto.indice.subtract(CIEN),
                diaMaximo = alto.fecha,
                minimo = bajo.indice.subtract(CIEN),
                diaMinimo = bajo.fecha,
                final = serie.last().indice.subtract(CIEN),
            )
        }
    }
}
