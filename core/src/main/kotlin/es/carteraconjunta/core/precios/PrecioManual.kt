package es.carteraconjunta.core.precios

import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Precio
import java.math.BigDecimal
import java.time.LocalDate

/** Precio metido a mano, por ejemplo cuando EODHD falla. */
object PrecioManual {

    /** Más decimales que estos no tienen sentido en el precio de un ETF. */
    const val DECIMALES_MAXIMOS = 6

    sealed interface Resultado {
        data class Valido(val precio: Precio) : Resultado
        data class Invalido(val motivo: String) : Resultado
    }

    /** Valida el texto que escribe el usuario (`98,25` o `98.25`) y construye el precio. */
    fun crear(isin: String, fecha: LocalDate, texto: String, hoy: LocalDate): Resultado {
        val valor = Decimales.parsear(texto) ?: return Resultado.Invalido("Escribid un número, por ejemplo 98,25.")
        return crear(isin, fecha, valor, hoy)
    }

    /** [hoy] es la fecha de Madrid: no se admiten precios de días futuros. */
    fun crear(isin: String, fecha: LocalDate, precio: BigDecimal, hoy: LocalDate): Resultado {
        if (isin.isBlank()) return Resultado.Invalido("Falta el fondo.")
        if (precio.signum() <= 0) return Resultado.Invalido("El precio tiene que ser mayor que cero.")
        val limpio = precio.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
        if (limpio.scale() > DECIMALES_MAXIMOS) {
            return Resultado.Invalido("El precio admite como mucho $DECIMALES_MAXIMOS decimales.")
        }
        if (fecha.isAfter(hoy)) return Resultado.Invalido("La fecha no puede ser posterior a hoy.")
        return Resultado.Valido(Precio(isin, fecha, limpio, FuentePrecio.MANUAL))
    }
}
