package es.carteraconjunta.app.escritorio

import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.inicio.AhorroPrevisto
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/*
 * Lo que enseñan los widgets de la pantalla de inicio del móvil, con las mismas reglas que la app: los totales del mes
 * de *Totales* (los traspasos no cuentan y lo invertido va aparte), los saldos tal como los da el banco y la cartera con
 * la valoración y «Cómo va la bolsa» de Inicio. Cifras en bruto, al céntimo. Nada de esto se guarda. Sin Android: se
 * prueba con JUnit.
 */

/** Lo que enseña el widget «Este mes» de una vista. Los importes van en positivo, como en `TotalesMes`. */
internal data class CifrasEsteMes(
    val vista: Vista,
    val mes: YearMonth,
    /** Salidas que no son traspasos ni inversión, en todo el mes: la cifra de «Este mes» de Inicio. */
    val gastado: Dinero,
    /** Entradas que no son traspasos ni vuelven de la cartera. */
    val ingresado: Dinero,
    /** Lo que ha pasado del efectivo a la cartera: va aparte, no es un gasto. */
    val invertido: Dinero,
    /** Lo gastado frente al mes pasado; null si la vista no tiene ningún movimiento el mes pasado. */
    val frenteAlPasado: FrenteAlMesPasado?,
    /**
     * El ahorro con lo que falta por entrar y los recibos que faltan, como «Este mes» de Inicio ([AhorroPrevisto], con la
     * previsión de «Próximos cargos»); null si no falta ningún ingreso.
     */
    val previsto: AhorroPrevisto? = null,
) {
    /** Lo ingresado menos lo gastado. Lo invertido no lo baja. */
    val ahorro: Dinero get() = ingresado - gastado
}

/**
 * Lo gastado este mes frente a lo gastado el mes pasado **a estas alturas**: del día 1 al mismo día del mes (o al último,
 * si el mes pasado era más corto). Así a día 9 no se compara con un mes entero.
 */
internal data class FrenteAlMesPasado(
    val mesPasado: YearMonth,
    /** El último día del mes pasado que entra en la comparación. */
    val hastaDia: Int,
    /** Lo gastado el mes pasado hasta [hastaDia]. */
    val aEstasAlturas: Dinero,
    /** Lo gastado en todo el mes pasado. */
    val total: Dinero,
    /** Lo gastado este mes (lo mismo que [CifrasEsteMes.gastado]). */
    val ahora: Dinero,
) {
    /** Lo que se lleva gastado de más (positivo) o de menos (negativo) frente a [aEstasAlturas]. */
    val diferencia: Dinero get() = ahora - aEstasAlturas

    /**
     * [diferencia] sobre [aEstasAlturas] en tanto por ciento entero, sin signo (HALF_UP); null si el mes pasado no se
     * había gastado nada a estas alturas, que no da para un tanto por ciento.
     */
    val porcentaje: Int?
        get() = if (aEstasAlturas.centimos <= 0) {
            null
        } else {
            BigDecimal.valueOf(Math.absExact(diferencia.centimos)).multiply(CIEN)
                .divide(BigDecimal.valueOf(aEstasAlturas.centimos), 0, RoundingMode.HALF_UP).toInt()
        }

    /** 1 si se lleva gastado más, -1 si menos y 0 si lo mismo al céntimo. */
    val sentido: Int get() = java.lang.Long.signum(diferencia.centimos)

    /** La barra: lo que va de este mes y, más tenue, dónde iba el mes pasado, sobre el mayor de los dos meses enteros. */
    val escala: Long get() = maxOf(total.centimos, ahora.centimos, 1L)

    /** Lo lleno de la barra con este mes, de 0 a 1000 (no es dinero: es un ancho). */
    val rellenoAhora: Int get() = milesimas(ahora)

    /** Lo lleno de la barra con el mes pasado a estas alturas, de 0 a 1000. */
    val rellenoPasado: Int get() = milesimas(aEstasAlturas)

    private fun milesimas(d: Dinero): Int = (BigDecimal.valueOf(d.centimos.coerceAtLeast(0)).multiply(MIL)
        .divide(BigDecimal.valueOf(escala), 0, RoundingMode.HALF_UP)).toInt().coerceIn(0, 1000)
}

/** Una cuenta en el widget «Cuentas». */
internal data class FilaCuenta(
    val id: String,
    /** El alias si lo tiene; si no, el nombre que da el banco. */
    val nombre: String,
    val banco: String,
    /** Las últimas cuatro cifras del IBAN, si se conocen. Nunca el IBAN entero. */
    val ultimas4: String?,
    /** null si aún no se ha leído el saldo. */
    val saldo: Dinero?,
    val titular: Titular,
)

/** Lo que enseña el widget «Cuentas» de una vista: el saldo de cada cuenta tal como lo da el banco y su suma. */
internal data class CifrasCuentas(
    val vista: Vista,
    val filas: List<FilaCuenta>,
    /** La suma de los saldos (una cuenta sin saldo cuenta como cero, como en Inicio). */
    val total: Dinero,
    /** Desde cuándo son frescos los saldos: la lectura más antigua de las cuentas que se siguen leyendo. */
    val leidoDesde: Instant?,
)

/** Un ETF en el widget «Cartera», con lo que ha hecho en la última sesión. */
internal data class FilaEtfDia(
    val isin: String,
    val nombre: String,
    /** Lo que ha subido o bajado su precio, en tanto por ciento con 2 decimales; null si no hay precio anterior. */
    val variacion: BigDecimal?,
    /** Lo que eso ha supuesto en euros para las participaciones de la vista. */
    val ganancia: Dinero,
)

/** Lo que enseña el widget «Cartera» de una vista. */
internal data class CifrasCartera(
    /** La vista de las cifras: la conjunta no tiene cartera, y con ella el widget enseña la total. */
    val vista: Vista,
    val valor: Dinero,
    /** La última sesión: del cierre anterior al último cierre ([dia]); null si aún no hay dos cierres. */
    val sesion: Sesion?,
    /** Los ETF que se han movido en la sesión, del que más ha movido en euros al que menos. */
    val etfs: List<FilaEtfDia>,
    /** Lo que valdrían 100 € desde hace un mes, un punto por cierre (en diezmilésimas); vacía si no hay línea. */
    val linea: List<Long>,
    /** Lo que ha rendido la cartera en el último mes («Cómo va la bolsa»), en tanto por ciento; null si no se sabe. */
    val rentabilidadMes: BigDecimal?,
) {
    /** La última sesión de la bolsa. */
    data class Sesion(val dia: LocalDate, val ganancia: Dinero, val rentabilidad: BigDecimal)
}

/** Las cuentas de los widgets, sobre lo que ya calculan `Totales`, la valoración y `Mercado`. */
internal object Escritorio {

    /**
     * El mes de [hoy] en [vista], con [movimientos] de, al menos, el mes pasado y el de [hoy]. Las cifras del mes son
     * las de `Totales.delMes`, como la tarjeta «Este mes» de Inicio; lo del mes pasado, las mismas cuentas con sus
     * movimientos hasta el mismo día. Con [prevision] (la de «Próximos cargos» de la vista), el ahorro previsto.
     */
    fun esteMes(
        vista: Vista,
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        hoy: LocalDate,
        prevision: PrevisionDelMes? = null,
    ): CifrasEsteMes {
        val mes = YearMonth.from(hoy)
        val pasado = mes.minusMonths(1)
        val esteMes = Totales.delMes(movimientos, cuentas, vista, mes)
        val delPasado = Totales.deLaVista(movimientos, cuentas, vista).filter { YearMonth.from(it.fecha) == pasado }
        val frente = if (delPasado.isEmpty()) {
            null
        } else {
            val hastaDia = minOf(hoy.dayOfMonth, pasado.lengthOfMonth())
            val total = Totales.delMes(delPasado, cuentas, vista, pasado).gastos
            val alturas = Totales.delMes(delPasado.filter { it.fecha.dayOfMonth <= hastaDia }, cuentas, vista, pasado).gastos
            FrenteAlMesPasado(pasado, hastaDia, alturas, total, esteMes.gastos)
        }
        return CifrasEsteMes(vista, mes, esteMes.gastos, esteMes.ingresos, esteMes.invertido, frente, AhorroPrevisto.de(esteMes, prevision))
    }

    /** Las cuentas de [vista] en el orden de la app, con su saldo tal cual. */
    fun cuentas(vista: Vista, cuentas: List<Cuenta>): CifrasCuentas {
        val deLaVista = cuentas.filter { vista.incluye(it.titular) }
        val filas = deLaVista.map { c ->
            FilaCuenta(
                id = c.id,
                nombre = c.alias?.takeIf { it.isNotBlank() } ?: c.nombre,
                banco = c.banco,
                ultimas4 = c.ibanUltimos4?.takeIf { it.isNotBlank() },
                saldo = c.saldo,
                titular = c.titular,
            )
        }
        val leido = deLaVista.filter { it.estado != EstadoCuenta.CADUCADA }.mapNotNull { it.ultimaLectura }.minOrNull()
        return CifrasCuentas(vista, filas, deLaVista.mapNotNull { it.saldo }.suma(), leido)
    }

    /**
     * La cartera de [vista]: [valor] es el de Inicio; [dia] y [mes], los periodos «día» y «mes» de
     * «Cómo va la bolsa» de esa vista (null si no se pueden contar). [nombres] da el nombre de cada ETF por su ISIN.
     */
    fun cartera(
        vista: Vista,
        valor: Dinero,
        dia: MercadoDePeriodo?,
        mes: MercadoDePeriodo?,
        nombres: Map<String, String>,
    ): CifrasCartera = CifrasCartera(
        vista = vista,
        valor = valor,
        sesion = dia?.let { CifrasCartera.Sesion(it.hasta, it.ganancia, it.rentabilidad) },
        etfs = dia?.etfs.orEmpty()
            .filter { it.variacion != null || it.ganancia.centimos != 0L }
            .map { FilaEtfDia(it.isin, nombres[it.isin] ?: it.isin, it.variacion, it.ganancia) },
        linea = mes?.serie.orEmpty().takeIf { it.size >= MINIMO_LINEA }
            ?.map { it.indice.movePointRight(4).setScale(0, RoundingMode.HALF_UP).toLong() }
            .orEmpty(),
        rentabilidadMes = mes?.rentabilidad,
    )

    /** Con menos cierres no hay línea que enseñar: dos son solo el principio y el final. */
    const val MINIMO_LINEA = 3

    // ---- Cómo se escriben ----

    /** Con signo si no es cero: `+1.235,40 €`, `-97,12 €`, `0,00 €`. */
    fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()

    /** Un tanto por ciento con dos decimales y su signo si no es cero: `+0,84 %`, `-1,20 %`, `0,00 %`. */
    fun porcentajeConSigno(valor: BigDecimal): String {
        val redondeado = valor.setScale(2, RoundingMode.HALF_UP)
        val signo = when (redondeado.signum()) {
            1 -> "+"
            -1 -> "-"
            else -> ""
        }
        return signo + redondeado.abs().toPlainString().replace('.', ',') + Formato.POR_CIENTO
    }

    /** Lo gastado como en la tarjeta «Este mes» de Inicio, con su signo: `−2.416,47 €` (y `0,00 €` sin gastos). */
    fun gasto(gastado: Dinero): String = conMenos(if (gastado.centimos > 0) "-" + gastado.formatear() else gastado.formatear())

    /**
     * Para pintar en un widget: el guion de delante de una cifra (`-97,12 €`, `· -1,20 %`) pasa a ser el signo menos de
     * verdad (U+2212), del ancho y a la altura del `+`. En la app lo hace la letra (Inter); en un widget, con la letra
     * del sistema, hay que ponerlo. Una fecha (`2026-10-09`) o un guion entre palabras se quedan como están.
     */
    fun conMenos(texto: String): String = GUION_DE_CIFRA.replace(texto, "\u2212")

    private val GUION_DE_CIFRA = Regex("""(?<![\p{L}\p{N}])-(?=\d)""")

    /** `Octubre`. */
    fun nombreMes(mes: YearMonth): String = Formato.mesLargo(mes).substringBefore(" de ").replaceFirstChar { it.uppercaseChar() }

    /** `septiembre`. */
    fun nombreMesMinuscula(mes: YearMonth): String = Formato.mesLargo(mes).substringBefore(" de ")
}

private val CIEN = BigDecimal(100)
private val MIL = BigDecimal(1000)
