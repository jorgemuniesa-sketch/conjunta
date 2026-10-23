package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Una lectura del saldo contable de una cuenta: el día del saldo, el saldo y lo que los movimientos guardados no
 * explican ([sinExplicar]: el saldo menos todo lo que suman los movimientos guardados de la cuenta hasta ese día,
 * contado al leerlo). [hora] es cuándo se leyó (ms), para quedarse con la última del día cuando los dos móviles leen la
 * misma cuenta el mismo día; null en las apuntadas antes de guardarla.
 */
data class SaldoLeido(val fecha: LocalDate, val saldo: Dinero, val sinExplicar: Dinero, val hora: Long? = null)

/** Cómo cuadran el saldo del banco y los movimientos guardados de una cuenta. */
sealed interface CuadreCuenta {
    /** Aún no hay dos días seguidos con lo mismo sin explicar: no se puede decir. */
    data object SinDatos : CuadreCuenta

    /** Cuadra desde [desde] (la lectura más antigua que se guarda). */
    data class Cuadra(val desde: LocalDate) : CuadreCuenta

    /**
     * No cuadra: entre [desde] y [hasta] el saldo del banco ha cambiado [diferencia] más de lo que suman los movimientos
     * que han llegado. Positiva: el banco tiene más (falta un ingreso o sobra un gasto); negativa, al revés.
     */
    data class Descuadre(val diferencia: Dinero, val desde: LocalDate, val hasta: LocalDate) : CuadreCuenta
}

/**
 * Si el saldo que da el banco y los movimientos guardados de una cuenta cuadran (ver *Saldo que cuadra* en
 * docs/PLAN.md). El banco solo da el saldo de ahora, así que se apunta en cada lectura y se compara con las anteriores.
 *
 * La cuenta es la de [SaldoReconstruido] puesta al revés: el saldo de un día es el de antes más lo que se movió en
 * medio. Si todo está, el saldo menos la suma de todos los movimientos guardados hasta su día ([SaldoLeido.sinExplicar])
 * es siempre lo mismo (lo que había antes del primer movimiento guardado). Si un día cambia y se queda así, entre la
 * lectura de antes y la de después falta un movimiento (o sobra uno) por esa diferencia.
 *
 * Contarlo así, al leer, hace que no importe la hora: un movimiento que el banco apunta después de la lectura con la
 * fecha de ese día no está ni en el saldo ni en lo guardado, y cuando llega está en los dos.
 *
 * - Solo valen los saldos contables ([SALDOS_CONTABLES]): uno con lo pendiente o con el descubierto disponible no se
 *   puede cuadrar con lo contabilizado. Tampoco una lectura incompleta: le faltan movimientos.
 * - Se guarda una lectura por día (la última) de los últimos [DIAS] días. Cada móvil apunta las suyas en su propia
 *   lista y se cuenta la unión de las dos ([unir]): si los dos leen antes de sincronizarse, no se pierde ninguna.
 * - Un valor solo cuenta si se repite en dos días seguidos de lecturas: un saldo leído justo cuando el banco apuntaba
 *   un movimiento no da un aviso falso. La referencia es el más antiguo así; lo de ahora, el más reciente.
 */
object CuadreSaldo {

    /** Saldo contable del momento y saldo contable al cierre (ISO 20022). */
    val SALDOS_CONTABLES = setOf("ITBD", "CLBD")

    /** Días de lecturas que se guardan. */
    const val DIAS = 90L

    /** Lo que no explican los movimientos: [saldo] menos lo que suman [importes] (los de la cuenta hasta su día). */
    fun sinExplicar(saldo: Dinero, sumaHastaElDia: Dinero): Dinero = saldo - sumaHastaElDia

    /**
     * [historial] con [nueva]: sustituye a la del mismo día, y se quedan solo las de los [DIAS] días anteriores a la
     * más reciente. Ordenado por fecha.
     */
    fun anotar(historial: List<SaldoLeido>, nueva: SaldoLeido): List<SaldoLeido> {
        val todas = (historial.filter { it.fecha != nueva.fecha } + nueva).sortedBy { it.fecha }
        val ultima = todas.last().fecha
        return todas.filter { !it.fecha.isBefore(ultima.minusDays(DIAS)) }
    }

    /**
     * La unión de las [listas] (la de cada móvil): una lectura por día, la última que se hizo (sin hora, la de más
     * saldo sin explicar y más saldo, para que salga lo mismo en los dos móviles), y solo las de los [DIAS] días
     * anteriores a la más reciente. Ordenada por fecha; no depende del orden de las listas.
     */
    fun unir(listas: Collection<List<SaldoLeido>>): List<SaldoLeido> {
        val porDia = listas.flatten().groupBy { it.fecha }.map { (_, delDia) ->
            delDia.maxWith(compareBy<SaldoLeido>({ it.hora ?: Long.MIN_VALUE }, { it.sinExplicar.centimos }, { it.saldo.centimos }))
        }.sortedBy { it.fecha }
        val ultima = porDia.lastOrNull()?.fecha ?: return emptyList()
        return porDia.filter { !it.fecha.isBefore(ultima.minusDays(DIAS)) }
    }

    fun comprobar(historial: List<SaldoLeido>): CuadreCuenta {
        val h = historial.sortedBy { it.fecha }
        // Tramos de lecturas seguidas con lo mismo sin explicar.
        val tramos = mutableListOf<MutableList<SaldoLeido>>()
        for (s in h) {
            val ultimo = tramos.lastOrNull()
            if (ultimo != null && ultimo.last().sinExplicar == s.sinExplicar) ultimo += s else tramos += mutableListOf(s)
        }
        val firmes = tramos.filter { it.size >= 2 }
        val referencia = firmes.firstOrNull() ?: return CuadreCuenta.SinDatos
        val ahora = firmes.last()
        if (ahora.first().sinExplicar == referencia.first().sinExplicar) return CuadreCuenta.Cuadra(h.first().fecha)
        // La última lectura de antes del tramo de ahora con otro valor: el movimiento que falta es de después.
        val antes = h.last { it.fecha.isBefore(ahora.first().fecha) }
        return CuadreCuenta.Descuadre(ahora.first().sinExplicar - referencia.first().sinExplicar, antes.fecha, ahora.first().fecha)
    }

    /** Para guardarlo: una lectura por línea, `fecha;saldo;sin explicar` en céntimos y, si se sabe, `;hora` en ms. */
    fun aTexto(historial: List<SaldoLeido>): String =
        historial.joinToString("\n") { s ->
            "${s.fecha};${s.saldo.centimos};${s.sinExplicar.centimos}" + (s.hora?.let { ";$it" } ?: "")
        }

    /** Lo guardado con [aTexto] (también lo de antes, sin hora). Una línea que no se entiende se salta. */
    fun deTexto(texto: String?): List<SaldoLeido> = texto.orEmpty().lines().mapNotNull { linea ->
        val partes = linea.split(';')
        if (partes.size != 3 && partes.size != 4) return@mapNotNull null
        try {
            SaldoLeido(
                LocalDate.parse(partes[0]), Dinero(partes[1].toLong()), Dinero(partes[2].toLong()),
                partes.getOrNull(3)?.toLong(),
            )
        } catch (e: DateTimeParseException) {
            null
        } catch (e: NumberFormatException) {
            null
        }
    }.sortedBy { it.fecha }
}
