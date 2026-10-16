package es.carteraconjunta.app.destacados

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.analisis.Concepto
import es.carteraconjunta.core.modelo.Cuenta
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/** Formatos de las tarjetas «Destacado» y «Próximos cargos». No dependen de Compose y se prueban sin Android. */
internal object FormatoDestacados {

    /** Espacio que no deja partir la línea: entre una cifra y su símbolo. */
    const val ESPACIO_FIJO = Dinero.ESPACIO_FIJO

    /** El concepto de un movimiento como se lee ([Concepto.legible]); null si no trae ninguno. */
    fun concepto(nombre: String): String? = Concepto.legible(nombre).takeIf { it.isNotEmpty() }

    /** Un tanto por ciento sin signo ni decimales, para decirlo en una frase: `36.1` → 36, `-21.6` → 22. */
    fun enteros(porcentaje: BigDecimal): Int = porcentaje.abs().setScale(0, RoundingMode.HALF_UP).toInt()

    /** El importe en positivo: en la frase ya se dice si es de más o de menos. */
    fun sinSigno(importe: Dinero): Dinero = if (importe.esNegativo) -importe else importe

    /** `+850,00 €` si entra, `-200,00 €` si sale. */
    fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()

    /** `Septiembre`: el nombre del mes, sin el año, para empezar una frase. */
    fun mes(mes: YearMonth): String = Formato.mesLargo(mes).substringBefore(" de ").replaceFirstChar { it.uppercaseChar() }

    /** `lun`, `mar`, `mié`… */
    fun diaCorto(fecha: LocalDate): String = diaDeLaSemana(fecha).take(3)

    /** `lunes`, `martes`… */
    fun diaDeLaSemana(fecha: LocalDate): String = Fechas.DIAS[fecha.dayOfWeek.value - 1]

    /** Cómo se llama una cuenta en la app: su alias, o su nombre en el banco, o el banco; null si no hay nada. */
    fun cuenta(cuenta: Cuenta?): String? = cuenta?.let { c -> listOf(c.alias, c.nombre, c.banco).firstOrNull { !it.isNullOrBlank() } }
}

/** El nombre de [cuenta] como se pinta en la app; si no se sabe cuál es, «La cuenta». */
@Composable
@ReadOnlyComposable
internal fun nombreDeCuenta(cuenta: Cuenta?): String = FormatoDestacados.cuenta(cuenta) ?: stringResource(R.string.destacados_la_cuenta)
