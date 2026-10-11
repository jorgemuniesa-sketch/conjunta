package es.carteraconjunta.app.avisos

import android.content.Context
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.Concepto
import es.carteraconjunta.core.avisos.AvisoInteligente
import es.carteraconjunta.core.avisos.AvisoInteligente.CargoRepetido
import es.carteraconjunta.core.avisos.AvisoInteligente.GastoFueraDeLoNormal
import es.carteraconjunta.core.avisos.AvisoInteligente.NominaRecibida
import es.carteraconjunta.core.avisos.AvisoInteligente.PresupuestoAlcanzado
import es.carteraconjunta.core.avisos.AvisoInteligente.ReciboMasCaro
import es.carteraconjunta.core.avisos.AvisoInteligente.SaldoEnNegativo
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Vista
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Las frases de los avisos inteligentes: cortas, con el importe, el comercio y la cuenta. Las cuentas van por su alias
 * o por su banco y su nombre, como en los demás avisos; los comercios, como se leen en una tarjeta ([Concepto.legible]).
 * Hablan de tú (lo que hace quien usa el móvil) y de vosotros solo en lo que es de los dos (la vista total y la
 * conjunta). Nada de comparar a uno con el otro.
 */
internal class TextosInteligentes(
    private val context: Context,
    cuentas: List<Cuenta>,
    private val yo: Persona?,
    private val nombre: (Persona) -> String,
) {
    private val porId = cuentas.associateBy { it.id }
    private val r = context.resources

    fun titulo(a: AvisoInteligente): String = when (a) {
        is GastoFueraDeLoNormal -> r.getString(R.string.avisos_int_titulo_fuera)
        is CargoRepetido -> r.getString(R.string.avisos_int_titulo_repetido)
        is ReciboMasCaro -> r.getString(R.string.avisos_int_titulo_recibo)
        is SaldoEnNegativo -> r.getString(
            when {
                a.empeora -> R.string.avisos_int_titulo_saldo_peor
                a.yaEnNegativo -> R.string.avisos_int_titulo_saldo_ya
                else -> R.string.avisos_int_titulo_saldo
            },
        )
        is PresupuestoAlcanzado -> when {
            a.umbral >= PresupuestoAlcanzado.SUPERADO && a.categoria == null -> r.getString(R.string.avisos_int_titulo_presupuesto_total_superado)
            a.umbral >= PresupuestoAlcanzado.SUPERADO -> r.getString(R.string.avisos_int_titulo_presupuesto_superado, a.categoria?.nombre)
            a.categoria == null -> r.getString(R.string.avisos_int_titulo_presupuesto_total, a.porcentaje)
            else -> r.getString(R.string.avisos_int_titulo_presupuesto, a.categoria?.nombre, a.porcentaje)
        }
        is NominaRecibida -> r.getString(R.string.avisos_int_titulo_nomina)
    }

    fun texto(a: AvisoInteligente): String = when (a) {
        is GastoFueraDeLoNormal -> {
            val donde = comercio(a.comercio) ?: a.categoria?.nombre ?: r.getString(R.string.avisos_int_sin_concepto)
            if (a.porComercio) {
                r.getString(R.string.avisos_int_fuera_comercio, a.importe.formatear(), donde, cuenta(a.cuentaId), a.habitual.formatear())
            } else {
                r.getString(R.string.avisos_int_fuera_categoria, a.importe.formatear(), donde, cuenta(a.cuentaId), a.categoria?.nombre.orEmpty(), a.habitual.formatear())
            }
        }
        is CargoRepetido -> r.getQuantityString(
            R.plurals.avisos_int_repetido, a.veces, comercio(a.comercio) ?: a.texto, a.veces, a.importe.formatear(), cuenta(a.cuentaId), dias(a.fechas),
        )
        is ReciboMasCaro -> {
            val quien = comercio(a.comercio) ?: a.categoria?.nombre.orEmpty()
            if (a.variable) {
                val porCiento = Analisis.porcentaje(a.subida, a.antes)?.setScale(0, RoundingMode.HALF_UP)?.toInt() ?: 0
                r.getString(R.string.avisos_int_recibo_variable, quien, a.importe.formatear(), cuenta(a.cuentaId), a.antes.formatear(), porCiento)
            } else {
                r.getString(R.string.avisos_int_recibo_fijo, quien, a.importe.formatear(), cuenta(a.cuentaId), a.antes.formatear(), a.subida.formatear())
            }
        }
        is SaldoEnNegativo -> {
            val c = cuenta(a.cuentaId)
            when {
                a.empeora && a.yaEnNegativo ->
                    r.getString(R.string.avisos_int_saldo_peor_ya, c, a.saldoHoy.formatear(), a.minimo.formatear(), a.antes?.formatear().orEmpty())
                a.empeora -> r.getString(R.string.avisos_int_saldo_peor, c, a.minimo.formatear(), fecha(a.dia), a.antes?.formatear().orEmpty())
                a.yaEnNegativo && a.minimo < a.saldoHoy && a.nomina != null ->
                    r.getString(R.string.avisos_int_saldo_ya_y_bajara_nomina, c, a.saldoHoy.formatear(), a.minimo.formatear(), fecha(a.nomina!!))
                a.yaEnNegativo && a.minimo < a.saldoHoy -> r.getString(R.string.avisos_int_saldo_ya_y_bajara, c, a.saldoHoy.formatear(), a.minimo.formatear())
                a.yaEnNegativo -> r.getString(R.string.avisos_int_saldo_ya, c, a.saldoHoy.formatear())
                a.nomina != null -> r.getString(R.string.avisos_int_saldo_nomina, c, a.minimo.formatear(), fecha(a.dia), fecha(a.nomina!!))
                else -> r.getString(R.string.avisos_int_saldo, c, a.minimo.formatear(), fecha(a.dia))
            }
        }
        is PresupuestoAlcanzado -> {
            val gastado = a.gastado.formatear()
            val limite = a.limite.formatear()
            val pasado = a.umbral >= PresupuestoAlcanzado.SUPERADO
            val otra = yo?.otra
            val deLaOtra = otra != null && a.vista == vistaDe(otra)
            when {
                a.vista == Vista.TOTAL -> r.getString(if (pasado) R.string.avisos_int_presupuesto_total_pasado else R.string.avisos_int_presupuesto_total, gastado, limite, a.exceso.formatear())
                a.vista == Vista.CONJUNTA -> r.getString(if (pasado) R.string.avisos_int_presupuesto_conjunta_pasado else R.string.avisos_int_presupuesto_conjunta, gastado, limite, a.exceso.formatear())
                deLaOtra && otra != null -> r.getString(
                    if (pasado) R.string.avisos_int_presupuesto_otra_pasado else R.string.avisos_int_presupuesto_otra, nombre(otra), gastado, limite, a.exceso.formatear(),
                )
                else -> r.getString(if (pasado) R.string.avisos_int_presupuesto_tuyo_pasado else R.string.avisos_int_presupuesto_tuyo, gastado, limite, a.exceso.formatear())
            }
        }
        is NominaRecibida -> {
            val de = comercio(a.comercio)
            if (de == null) {
                r.getString(R.string.avisos_int_nomina, a.importe.formatear(), cuenta(a.cuentaId))
            } else {
                r.getString(R.string.avisos_int_nomina_de, a.importe.formatear(), cuenta(a.cuentaId), de)
            }
        }
    }

    /** Una línea corta para la lista del aviso de «Y N avisos más». */
    fun linea(a: AvisoInteligente): String = when (a) {
        is GastoFueraDeLoNormal ->
            r.getString(R.string.avisos_int_linea_fuera, a.importe.formatear(), comercio(a.comercio) ?: a.categoria?.nombre ?: cuenta(a.cuentaId))
        is CargoRepetido -> r.getString(R.string.avisos_int_linea_repetido, a.importe.formatear(), comercio(a.comercio) ?: a.texto)
        is ReciboMasCaro -> r.getString(R.string.avisos_int_linea_recibo, comercio(a.comercio) ?: a.categoria?.nombre.orEmpty(), a.importe.formatear())
        is SaldoEnNegativo -> r.getString(R.string.avisos_int_linea_saldo, cuenta(a.cuentaId), a.minimo.formatear())
        is PresupuestoAlcanzado -> titulo(a)
        is NominaRecibida -> r.getString(R.string.avisos_int_linea_nomina, a.importe.formatear(), cuenta(a.cuentaId))
    }

    /** Alias si lo tiene; si no, banco y nombre de la cuenta, como los demás avisos. Nunca el saldo ni el IBAN. */
    private fun cuenta(id: String): String {
        val c = porId[id] ?: return r.getString(R.string.avisos_int_una_cuenta)
        return c.alias?.takeIf { it.isNotBlank() }?.trim() ?: "${c.banco} (${c.nombre})"
    }

    /** El comercio como se lee en una tarjeta; null si el banco no da texto. */
    private fun comercio(texto: String): String? = Concepto.legible(texto).takeIf { it.isNotBlank() }

    private fun fecha(dia: LocalDate): String = Fechas.corta(dia)

    /** `el 13/10/2026`, `el 13/10/2026 y el 14/10/2026` o `entre el 12/10/2026 y el 14/10/2026`. */
    private fun dias(fechas: List<LocalDate>): String {
        val distintas = fechas.distinct().sorted()
        return when (distintas.size) {
            1 -> r.getString(R.string.avisos_int_un_dia, fecha(distintas[0]))
            2 -> r.getString(R.string.avisos_int_dos_dias, fecha(distintas[0]), fecha(distintas[1]))
            else -> r.getString(R.string.avisos_int_entre_dias, fecha(distintas.first()), fecha(distintas.last()))
        }
    }

    private fun vistaDe(p: Persona): Vista = if (p == Persona.P1) Vista.P1 else Vista.P2

}
