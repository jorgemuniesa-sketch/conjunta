package es.carteraconjunta.core.cartera

import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Validación de lo que se escribe en las pantallas de la cartera. Cada formulario devuelve
 * el objeto listo para guardar o los errores por campo, con mensajes para mostrar tal cual.
 */
sealed interface Resultado<out T> {
    data class Valido<T>(val valor: T) : Resultado<T>
    data class Errores(val porCampo: Map<String, String>) : Resultado<Nothing>
}

private class Recogedor {
    val errores = linkedMapOf<String, String>()
    fun error(campo: String, mensaje: String): Nothing? { errores.putIfAbsent(campo, mensaje); return null }
}

private val TICKER = Regex("[A-Z0-9]{1,12}")

object FormularioFondo {
    fun validar(isin: String, ticker: String, nombre: String, indice: Indice, ter: String): Resultado<Fondo> {
        val r = Recogedor()
        val isinOk = Isin.normalizar(isin).takeIf { Isin.esValido(it) }
            ?: r.error("isin", "ISIN no válido: son 12 caracteres y el último es de control")
        val tickerOk = ticker.trim().uppercase().removeSuffix(".XETRA").takeIf { TICKER.matches(it) }
            ?: r.error("ticker", "Ticker de Xetra no válido, por ejemplo EUNL")
        val nombreOk = nombre.trim().takeIf { it.isNotEmpty() && it.length <= 80 }
            ?: r.error("nombre", "Escribid un nombre")
        val terOk: BigDecimal? = if (ter.isBlank()) null else Decimales.parsear(ter)
            ?.takeIf { it.signum() >= 0 && it < BigDecimal(5) }
            ?: r.error("ter", "TER no válido: un porcentaje como 0,20")
        if (r.errores.isNotEmpty()) return Resultado.Errores(r.errores)
        return Resultado.Valido(Fondo(isinOk!!, tickerOk!!, nombreOk!!, indice, terOk))
    }
}

object FormularioPlan {
    /** Texto de la opción de un plan sin día fijo en el selector de día. */
    const val CUALQUIER_DIA = "cualquier día"

    /** Opciones del selector de día: los siete días y, al final, [CUALQUIER_DIA]. */
    val OPCIONES_DIA: List<String> = Fechas.DIAS + CUALQUIER_DIA

    /** Posición en [OPCIONES_DIA] del día de un plan (1..7 o [Plan.CUALQUIER_DIA]). */
    fun indiceDia(diaSemana: Int): Int = if (diaSemana in 1..7) diaSemana - 1 else Fechas.DIAS.size

    /** Día del plan elegido en la posición [indice] de [OPCIONES_DIA]. */
    fun diaDeIndice(indice: Int): Int = if (indice in Fechas.DIAS.indices) indice + 1 else Plan.CUALQUIER_DIA

    /** Nombre del día del plan: «lunes» … «domingo», o «cualquier día». */
    fun nombreDia(diaSemana: Int): String = OPCIONES_DIA[indiceDia(diaSemana)]

    /** Cuándo se ejecuta, para una frase: «los lunes» o «una vez por semana». */
    fun cuando(diaSemana: Int): String = if (diaSemana in 1..7) "los ${Fechas.DIAS[diaSemana - 1]}" else "una vez por semana"

    fun validar(
        id: String,
        persona: Persona,
        isin: String?,
        importe: String,
        diaSemana: Int,
        inicio: String,
        fin: String,
        origen: OrigenPlan = OrigenPlan.MANUAL,
    ): Resultado<Plan> {
        val r = Recogedor()
        if (isin == null) r.error("isin", "Elegid el ETF")
        val importeOk = Decimales.parsear(importe)?.takeIf { it.signum() > 0 && it.scale() <= 2 }?.let(Dinero::deEuros)
            ?: r.error("importe", "Importe no válido, por ejemplo 50 o 25,50")
        if (diaSemana !in Plan.CUALQUIER_DIA..7) r.error("dia", "Elegid el día")
        val inicioOk = Fechas.parsearCorta(inicio) ?: r.error("inicio", "Fecha no válida (dd/mm/aaaa)")
        val finOk = if (fin.isBlank()) null else Fechas.parsearCorta(fin) ?: r.error("fin", "Fecha no válida (dd/mm/aaaa)")
        if (inicioOk != null && finOk != null && finOk.isBefore(inicioOk)) r.error("fin", "Termina antes de empezar")
        if (r.errores.isNotEmpty()) return Resultado.Errores(r.errores)
        return Resultado.Valido(Plan(id, persona, isin, importeOk!!, diaSemana, inicioOk!!, finOk, origen))
    }
}

object FormularioParticipaciones {
    fun validar(persona: Persona, isin: String?, participaciones: String, precioMedio: String, aFecha: String): Resultado<Participaciones> {
        val r = Recogedor()
        if (isin == null) r.error("isin", "Elegid el ETF")
        val partOk = Decimales.parsear(participaciones)?.takeIf { it.signum() > 0 }
            ?: r.error("participaciones", "Número de participaciones no válido")
        val precioOk = Decimales.parsear(precioMedio)?.takeIf { it.signum() > 0 }
            ?: r.error("precio", "Precio medio no válido")
        val fechaOk = Fechas.parsearCorta(aFecha) ?: r.error("fecha", "Fecha no válida (dd/mm/aaaa)")
        if (r.errores.isNotEmpty()) return Resultado.Errores(r.errores)
        return Resultado.Valido(Participaciones(persona, isin!!, partOk!!, precioOk!!, fechaOk!!, OrigenParticipaciones.MANUAL))
    }
}

/** Lo que se ha escrito para un ETF en la pantalla de cuadrar. Con las participaciones en blanco, ese ETF no se cuadra. */
data class LineaCuadre(val isin: String, val participaciones: String, val precioMedio: String = "")

/** Lo que se aparta lo que dice Trade Republic de lo que calculaba la app. */
data class DiferenciaCuadre(
    /** Las de verdad menos las calculadas: positivo si en Trade Republic hay más. */
    val participaciones: BigDecimal,
    /**
     * Es más de lo que explica haber estimado cada compra con el cierre del día: puede faltar una compra o una venta
     * que la app no ha visto.
     */
    val grande: Boolean,
)

/**
 * Cuadrar con Trade Republic (ver *Cuadrar con Trade Republic* en docs/PLAN.md): las participaciones de verdad de una
 * persona en cada ETF, copiadas del bróker un día.
 */
object FormularioCuadre {

    /** Trade Republic da las participaciones con seis decimales como mucho. */
    const val DECIMALES = 6

    /** Los errores de una línea van con el ISIN detrás: `participaciones:IE00…` y `precio:IE00…`. */
    fun campoParticipaciones(isin: String) = "participaciones:$isin"
    fun campoPrecio(isin: String) = "precio:$isin"

    /** Si no se ha rellenado ninguna línea. */
    const val CAMPO_LINEAS = "lineas"

    private val MAXIMO = BigDecimal(1_000_000_000)

    /**
     * Los cuadres del día [fecha] de las líneas rellenas. Las participaciones pueden ser cero (se vendió todo); el
     * precio medio es opcional y solo vale con participaciones. Hace falta rellenar alguna línea.
     */
    fun validar(persona: Persona, fecha: LocalDate, lineas: List<LineaCuadre>): Resultado<List<Cuadre>> {
        val r = Recogedor()
        val cuadres = ArrayList<Cuadre>()
        for (linea in lineas) {
            if (linea.participaciones.isBlank()) {
                if (linea.precioMedio.isNotBlank()) r.error(campoParticipaciones(linea.isin), "Escribid también las participaciones")
                continue
            }
            val partes = Decimales.parsear(linea.participaciones)
                ?.takeIf { it.signum() >= 0 && it < MAXIMO && it.stripTrailingZeros().scale() <= DECIMALES }
                ?: r.error(campoParticipaciones(linea.isin), "Número de participaciones no válido, por ejemplo 147,1016")
            val precio = if (linea.precioMedio.isBlank()) null else Decimales.parsear(linea.precioMedio)
                ?.takeIf { it.signum() > 0 && it < MAXIMO && partes != null && partes.signum() > 0 }
                ?: r.error(campoPrecio(linea.isin), "Precio medio no válido, por ejemplo 98,45")
            if (partes != null) cuadres += Cuadre(persona, linea.isin, fecha, partes, precio)
        }
        if (r.errores.isEmpty() && cuadres.isEmpty()) r.error(CAMPO_LINEAS, "Escribid las participaciones de algún ETF")
        if (r.errores.isNotEmpty()) return Resultado.Errores(r.errores)
        return Resultado.Valido(cuadres)
    }

    /**
     * Lo que se apartan las [reales] de las [calculadas] por la app, de las que [estimadas] venían de compras
     * deducidas. Estimar una compra con el cierre del día se aparta poco: es mucha diferencia si pasa del 5 % de las
     * estimadas (o de una milésima de participación, si no había ninguna estimada).
     */
    fun diferencia(calculadas: BigDecimal, estimadas: BigDecimal, reales: BigDecimal): DiferenciaCuadre {
        val diferencia = reales - calculadas
        val margen = (estimadas.abs() * MARGEN_ESTIMADAS).max(MARGEN_MINIMO)
        return DiferenciaCuadre(diferencia, diferencia.abs() > margen)
    }

    private val MARGEN_ESTIMADAS = BigDecimal("0.05")
    private val MARGEN_MINIMO = BigDecimal("0.001")
}
