package es.carteraconjunta.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Las fechas de negocio se guardan como `YYYY-MM-DD` (hora de Madrid) y se muestran como `dd/mm/aaaa`. */
object Fechas {
    private val CORTA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val ESCRITA = Regex("(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4})")

    fun corta(iso: String): String = LocalDate.parse(iso).format(CORTA)

    fun corta(fecha: LocalDate): String = fecha.format(CORTA)

    /** `2/10/2026`, `02-10-2026` o `02.10.2026`; null si no es una fecha válida. */
    fun parsearCorta(texto: String): LocalDate? {
        val m = ESCRITA.matchEntire(texto.trim()) ?: return null
        val (d, mes, a) = m.destructured
        return try {
            LocalDate.of(a.toInt(), mes.toInt(), d.toInt())
        } catch (e: DateTimeException) {
            null
        }
    }

    /** Zona de las fechas de negocio. */
    val MADRID: ZoneId = ZoneId.of("Europe/Madrid")

    /** El día que es en Madrid en [instante], esté donde esté el móvil y tenga la zona horaria que tenga. */
    fun deMadrid(instante: Instant): LocalDate = instante.atZone(MADRID).toLocalDate()

    /** Nombres de los días, 1 = lunes … 7 = domingo. */
    val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
}
