package es.carteraconjunta.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Las fechas de negocio se guardan como `YYYY-MM-DD` (hora de Madrid) y se muestran como `dd/mm/aaaa`. */
object Fechas {
    private val CORTA = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun corta(iso: String): String = LocalDate.parse(iso).format(CORTA)
}
