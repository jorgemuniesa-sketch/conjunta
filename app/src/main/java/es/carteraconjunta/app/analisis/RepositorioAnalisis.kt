package es.carteraconjunta.app.analisis

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.sqlite.db.SimpleSQLiteQuery
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.AnalisisMes
import es.carteraconjunta.core.analisis.ResumenMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.ConcurrentHashMap

/*
 * Análisis del gasto mensual (core.analisis) leído de Room. Este paquete solo lee: consultas propias sobre
 * movements y accounts, sin tocar los DAO de otros módulos.
 */

val AppConjunta.analisis: RepositorioAnalisis
    get() = servicio("analisis.repo") { RepositorioAnalisis(db, ambito) { AppConjunta.hoyMadridFecha() } }

/** El análisis de [mes] en [vista], vivo: se recalcula al cambiar movimientos o cuentas. null mientras carga. */
@Composable
fun recordarAnalisis(app: AppConjunta, vista: Vista, mes: YearMonth): State<AnalisisMes?> {
    val flujo = remember(app, vista, mes) { app.analisis.analisis(vista, mes) }
    return flujo.collectAsStateWithLifecycle()
}

class RepositorioAnalisis(
    private val db: BaseDatos,
    private val ambito: CoroutineScope,
    private val hoy: () -> LocalDate,
) {
    private val vivos = ConcurrentHashMap<Pair<Vista, YearMonth>, StateFlow<AnalisisMes?>>()

    /** Un flujo por vista y mes, compartido por todas las tarjetas que lo pintan. */
    fun analisis(vista: Vista, mes: YearMonth): StateFlow<AnalisisMes?> = vivos.getOrPut(vista to mes) {
        db.invalidationTracker.createFlow(TABLA_MOVIMIENTOS, TABLA_CUENTAS)
            // Un fallo inesperado deja el último análisis en vez de cortar el flujo para siempre.
            .mapNotNull { runCatching { calcular(vista, mes) }.getOrNull() }
            .flowOn(Dispatchers.IO)
            .stateIn(ambito, SharingStarted.WhileSubscribed(SEGUIR_MS), null)
    }

    /** Lee lo necesario (los 12 meses hasta [mes] y los 12 hasta hoy) y lo analiza. */
    suspend fun calcular(vista: Vista, mes: YearMonth): AnalisisMes = withContext(Dispatchers.IO) {
        val hoy = hoy()
        Analisis.calcular(movimientosDeLaVentana(mes, hoy), cuentas(), vista, mes, hoy)
    }

    /**
     * Solo el resumen de [mes] en [vista] (totales y medias de los meses previos), con [dia] como hoy: lee y calcula
     * como [calcular], así que es el mismo resumen que pinta el análisis. Lo usan los presupuestos para que su
     * previsión de fin de mes sea la de esa pantalla.
     */
    suspend fun resumen(vista: Vista, mes: YearMonth, dia: LocalDate): ResumenMes = withContext(Dispatchers.IO) {
        Analisis.resumen(movimientosDeLaVentana(mes, dia), cuentas(), vista, mes)
    }

    /** Los movimientos de los 12 meses hasta [mes] y de los 12 hasta [hoy]. */
    private fun movimientosDeLaVentana(mes: YearMonth, hoy: LocalDate): List<Movimiento> {
        val desdeMes = mes.minusMonths(VENTANA_MESES).atDay(1)
        val desdeHoy = hoy.minusMonths(VENTANA_MESES).withDayOfMonth(1)
        val desde = if (desdeMes.isBefore(desdeHoy)) desdeMes else desdeHoy
        val hasta = if (hoy.isAfter(mes.atEndOfMonth())) hoy else mes.atEndOfMonth()
        return movimientos(desde, hasta)
    }

    private fun cuentas(): List<Cuenta> =
        db.query(SimpleSQLiteQuery("SELECT id, owner FROM accounts WHERE borrado = 0")).use { c ->
            buildList {
                while (c.moveToNext()) {
                    if (c.isNull(0) || c.isNull(1)) continue
                    val titular = Titular.entries.firstOrNull { it.id == c.getString(1) } ?: continue
                    add(cuenta(c.getString(0), titular))
                }
            }
        }

    private fun movimientos(desde: LocalDate, hasta: LocalDate): List<Movimiento> {
        val sql = "SELECT account_id, id, date, amount_cents, description, counterparty, category " +
            "FROM movements WHERE borrado = 0 AND date BETWEEN ? AND ?"
        return db.query(SimpleSQLiteQuery(sql, arrayOf(desde.toString(), hasta.toString()))).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val fecha = runCatching { LocalDate.parse(c.getString(2)) }.getOrNull() ?: continue
                    add(
                        Movimiento(
                            cuentaId = c.getString(0),
                            id = c.getString(1),
                            fecha = fecha,
                            importe = Dinero(c.getLong(3)),
                            descripcion = c.getString(4) ?: "",
                            contraparte = if (c.isNull(5)) null else c.getString(5),
                            origen = OrigenMovimiento.BANCO,
                            categoria = if (c.isNull(6)) null else Categoria.entries.firstOrNull { it.id == c.getString(6) },
                            origenCategoria = null,
                            parId = null,
                        ),
                    )
                }
            }
        }
    }

    companion object {
        const val TABLA_MOVIMIENTOS = "movements"
        const val TABLA_CUENTAS = "accounts"

        /** Meses hacia atrás que se leen: la evolución anual y los recurrentes los necesitan. */
        const val VENTANA_MESES = 12L

        private const val SEGUIR_MS = 5_000L

        /** El análisis solo necesita el id y el titular de cada cuenta. */
        private fun cuenta(id: String, titular: Titular) = Cuenta(
            id = id, banco = "", pais = "", nombre = "", ibanUltimos4 = null, moneda = "EUR", titular = titular,
            conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
            estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = id,
        )
    }
}
