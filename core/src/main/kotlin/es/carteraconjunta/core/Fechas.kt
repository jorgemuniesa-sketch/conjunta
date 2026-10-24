package es.carteraconjunta.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Las fechas de negocio se guardan como `YYYY-MM-DD` (hora de Madrid). Hay dos formas de escribirlas:
 *
 * - **La que se ve** ([corta]): `18 feb 2026`, igual en toda la app. Sin el año (`18 feb`) solo donde se dice cuándo
 *   pasó o pasará algo respecto a hoy y la fecha es de este año ([corta] con `hoy`).
 * - **La que se escribe** ([escrita]): `18/02/2026`, la de los campos de fecha de los formularios, el CSV de datos de
 *   partida y la exportación a CSV, que se leen con [parsearCorta].
 */
object Fechas {
    private val ESCRITA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val CON_BARRAS = Regex("(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4})")
    // El espacio que no se parte cuenta como espacio: es el que pone [sinAno] entre el día y el mes.
    private val CON_MES = Regex("(\\d{1,2})[\\s\u00A0]+(?:de[\\s\u00A0]+)?(\\p{L}+)\\.?[\\s\u00A0]+(?:de[\\s\u00A0]+)?(\\d{4})")

    /** Los meses como se ven en las fechas: `ene`, `feb`… `sept`… `dic`. */
    val MESES_CORTOS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sept", "oct", "nov", "dic")

    /** Los meses enteros, en minúscula: `enero` … `diciembre`. */
    val MESES = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )

    /** `18 feb 2026`: una fecha como se ve en la app. */
    fun corta(fecha: LocalDate): String = sinAno(fecha) + " " + fecha.year

    fun corta(iso: String): String = corta(LocalDate.parse(iso))

    /** `18 feb` si [fecha] es del año de [hoy]; si no, `18 feb 2025`. */
    fun corta(fecha: LocalDate, hoy: LocalDate): String = if (fecha.year == hoy.year) sinAno(fecha) else corta(fecha)

    /**
     * `18 feb`, sin el año: para los ejes y las etiquetas de un periodo que ya dice el año. Entre el día y el mes va un
     * espacio que no se parte (U+00A0), para que una frase no deje el «1» al final de una línea y el «oct» en la
     * siguiente; el año sí puede bajar.
     */
    fun sinAno(fecha: LocalDate): String = "${fecha.dayOfMonth}\u00A0${MESES_CORTOS[fecha.monthValue - 1]}"

    /** `18/02/2026`: la fecha para un campo de texto que la persona puede cambiar, o para un CSV. */
    fun escrita(fecha: LocalDate): String = fecha.format(ESCRITA)

    /**
     * Lo que alguien escribe en un campo de fecha: `2/10/2026`, `02-10-2026` o `02.10.2026`, y también una fecha copiada
     * de la app (`2 oct 2026`, `2 de octubre de 2026`). null si no es una fecha válida.
     */
    fun parsearCorta(texto: String): LocalDate? {
        val limpio = texto.trim()
        CON_BARRAS.matchEntire(limpio)?.let { m ->
            val (d, mes, a) = m.destructured
            return fecha(a.toInt(), mes.toInt(), d.toInt())
        }
        val m = CON_MES.matchEntire(limpio) ?: return null
        val (d, nombre, a) = m.destructured
        val mes = mes(nombre.lowercase()) ?: return null
        return fecha(a.toInt(), mes, d.toInt())
    }

    /** El número de un mes escrito entero o abreviado (`feb`, `sept`, `sep`, `septiembre`); null si no es un mes. */
    private fun mes(nombre: String): Int? {
        val i = MESES.indexOf(nombre).takeIf { it >= 0 }
            ?: MESES_CORTOS.indexOf(nombre).takeIf { it >= 0 }
            ?: MESES.indexOfFirst { nombre.length >= 3 && it.startsWith(nombre) }.takeIf { it >= 0 }
        return i?.plus(1)
    }

    private fun fecha(ano: Int, mes: Int, dia: Int): LocalDate? = try {
        LocalDate.of(ano, mes, dia)
    } catch (e: DateTimeException) {
        null
    }

    /** Zona de las fechas de negocio. */
    val MADRID: ZoneId = ZoneId.of("Europe/Madrid")

    /** El día que es en Madrid en [instante], esté donde esté el móvil y tenga la zona horaria que tenga. */
    fun deMadrid(instante: Instant): LocalDate = instante.atZone(MADRID).toLocalDate()

    /** Nombres de los días, 1 = lunes … 7 = domingo. */
    val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
}
