package es.carteraconjunta.app.presupuestos

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.analisis.RepositorioAnalisis
import es.carteraconjunta.app.analisis.analisis
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.PresupuestoE
import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** Repositorio de presupuestos de la app, uno por proceso. */
val AppConjunta.presupuestos: RepositorioPresupuestos
    get() = servicio("presupuestos.repo") {
        RepositorioPresupuestos(db, { preferencias.origen }, ::ahora, movimientos, analisis)
    }

/**
 * Presupuestos mensuales (`budgets`). Cada escritura sella `actualizado_en` y `origen`, y borrar es marcar, así que
 * viajan al otro móvil como las demás tablas. Lo gastado y la previsión de fin de mes salen del resumen del análisis
 * ([RepositorioAnalisis.resumen]), para que las dos pantallas den las mismas cifras.
 */
class RepositorioPresupuestos(
    private val db: BaseDatos,
    private val origen: () -> String,
    private val ahora: () -> Long,
    private val movimientos: RepositorioMovimientos,
    private val analisis: RepositorioAnalisis,
) {
    private val dao get() = db.presupuestos()

    /** Todos los tramos vivos de todas las vistas. */
    val presupuestos: Flow<List<Presupuesto>> = dao.vivos().map { filas -> filas.mapNotNull(::aPresupuesto) }

    /** Los presupuestos que valen en [mes] para [vista], el del total primero. */
    fun vigentes(vista: Vista, mes: YearMonth): Flow<List<Presupuesto>> =
        presupuestos.map { Presupuestos.vigentes(it, vista, mes) }

    /**
     * Cómo va cada presupuesto de [vista] en [mes]; se recalcula al cambiar movimientos, cuentas o presupuestos. Si
     * el resumen del análisis no se pudiera leer, vale el del mes solo: sin meses previos, la previsión sigue el
     * ritmo del mes.
     */
    fun progreso(vista: Vista, mes: YearMonth, hoy: () -> LocalDate = { AppConjunta.hoyMadridFecha() }): Flow<List<ProgresoPresupuesto>> =
        combine(presupuestos, movimientos.movimientosDelMes(mes), movimientos.cuentas) { lista, movs, cuentas ->
            val dia = hoy()
            val resumen = try {
                analisis.resumen(vista, mes, dia)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Analisis.resumen(movs, cuentas, vista, mes)
            }
            Presupuestos.progreso(lista, resumen, vista, dia)
        }

    /**
     * Guarda el presupuesto de [categoria] (null = gasto total o, con [diaADia], el del día a día) en [vista] a partir
     * de [desde]. Los tramos que empezaban después dejan de valer. Devuelve false si el importe no es positivo.
     */
    suspend fun guardar(vista: Vista, categoria: Categoria?, importe: Dinero, desde: YearMonth, diaADia: Boolean = false): Boolean {
        if (importe.centimos <= 0 || importe > MAXIMO) return false
        dao.guardarDesde(
            PresupuestoE(
                id = Presupuestos.id(vista, categoria, desde, diaADia),
                scope = scope(vista),
                category = Presupuestos.clave(categoria, diaADia),
                amountCents = importe.centimos,
                desde = desde.toString(),
                actualizadoEn = ahora(),
                origen = origen(),
            ),
        )
        return true
    }

    /** Quita el presupuesto de [categoria] (o el del día a día) en [vista]: todos sus tramos, con marca. */
    suspend fun borrar(vista: Vista, categoria: Categoria?, diaADia: Boolean = false): Int =
        dao.borrar(scope(vista), Presupuestos.clave(categoria, diaADia), ahora(), origen())

    companion object {
        /** Tope de un presupuesto mensual: un millón de euros. */
        val MAXIMO = Dinero(100_000_000)

        private val IMPORTE = Regex("""\d{1,9}([.,]\d{1,2})?""")

        fun scope(vista: Vista): String = vista.name.lowercase()

        /** `350`, `350,5` o `350.50` en euros; null si no es un importe positivo con hasta dos decimales. */
        fun leerImporte(texto: String): Dinero? {
            val limpio = texto.trim().removeSuffix("€").trim()
            if (!IMPORTE.matches(limpio)) return null
            val dinero = Dinero.deEuros(BigDecimal(limpio.replace(',', '.')))
            return dinero.takeIf { it.centimos > 0 && it <= MAXIMO }
        }

        /** Para el campo de texto del editor: `350` o `350,50`, sin separador de miles ni símbolo. */
        fun textoImporte(importe: Dinero): String {
            val euros = importe.centimos / 100
            val centimos = importe.centimos % 100
            return if (centimos == 0L) "$euros" else "$euros,${centimos.toString().padStart(2, '0')}"
        }

        /** Conversión desde Room. Indulgente: una fila rara (de otra versión) se salta en vez de tumbar la app. */
        internal fun aPresupuesto(e: PresupuestoE): Presupuesto? {
            val vista = Vista.entries.firstOrNull { scope(it) == e.scope } ?: return null
            val diaADia = e.category == Presupuestos.DIA_A_DIA
            val categoria = if (e.category == Presupuestos.TODOS || diaADia) {
                null
            } else {
                Categoria.deId(e.category) ?: return null
            }
            val desde = runCatching { YearMonth.parse(e.desde) }.getOrNull() ?: return null
            return Presupuesto(e.id, vista, categoria, Dinero(e.amountCents), desde, diaADia)
        }
    }
}
