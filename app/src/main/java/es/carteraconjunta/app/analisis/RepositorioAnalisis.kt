package es.carteraconjunta.app.analisis

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.sqlite.db.SimpleSQLiteQuery
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.destacados.destacados
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.AnalisisMes
import es.carteraconjunta.core.analisis.ResumenAnual
import es.carteraconjunta.core.analisis.ResumenMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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
    get() = servicio("analisis.repo") {
        // Los recibos que faltan, los de «Próximos cargos»: se piden al llamar, cuando los dos repositorios ya existen.
        RepositorioAnalisis(db, ambito, recibos = { vista, dia -> destacados.recibosQueFaltan(vista, dia) }) { AppConjunta.hoyMadridFecha() }
    }

/** El análisis de [mes] en [vista], vivo: se recalcula al cambiar movimientos o cuentas. null mientras carga. */
@Composable
fun recordarAnalisis(app: AppConjunta, vista: Vista, mes: YearMonth): State<AnalisisMes?> {
    val flujo = remember(app, vista, mes) { app.analisis.analisis(vista, mes) }
    return flujo.collectAsStateWithLifecycle()
}

class RepositorioAnalisis(
    private val db: BaseDatos,
    private val ambito: CoroutineScope,
    /**
     * Los recibos que faltan en el mes de un día en una vista, los de «Próximos cargos», por categoría: la previsión de
     * fin de mes no baja de lo gastado más ellos (`Prevision.proyectar`). Sin darlos, ninguno.
     */
    private val recibos: suspend (Vista, LocalDate) -> Map<Categoria, Dinero> = { _, _ -> emptyMap() },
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

    /**
     * Lee lo necesario (los 12 meses hasta [mes] y los 12 hasta hoy) y lo analiza. [recibosQueFaltan], los de «Próximos
     * cargos» si quien llama ya los tiene; sin darlos, se piden si [mes] es el de hoy.
     */
    suspend fun calcular(vista: Vista, mes: YearMonth, recibosQueFaltan: Map<Categoria, Dinero>? = null): AnalisisMes = withContext(Dispatchers.IO) {
        val hoy = hoy()
        val recibos = recibosQueFaltan ?: recibosDe(vista, mes, hoy)
        // El primer mes completo, con el primer movimiento guardado de cada cuenta, no con el primero de la ventana.
        Analisis.calcular(movimientosDeLaVentana(mes, hoy), cuentas(), vista, mes, hoy, primerasFechas(), recibos)
    }

    /**
     * Los recibos que faltan en [mes] si es el de [dia]; ninguno en otro mes o si no se pueden leer (entonces la previsión
     * es la de siempre, sin mínimo).
     */
    private suspend fun recibosDe(vista: Vista, mes: YearMonth, dia: LocalDate): Map<Categoria, Dinero> {
        if (mes != YearMonth.from(dia)) return emptyMap()
        return try {
            recibos(vista, dia)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }
    }

    /**
     * Solo el resumen de [mes] en [vista] (totales y medias de los meses previos), con [dia] como hoy: lee y calcula
     * como [calcular], así que es el mismo resumen que pinta el análisis. Lo usan los presupuestos para que su
     * previsión de fin de mes sea la de esa pantalla.
     */
    suspend fun resumen(vista: Vista, mes: YearMonth, dia: LocalDate): ResumenMes = withContext(Dispatchers.IO) {
        Analisis.resumen(movimientosDeLaVentana(mes, dia), cuentas(), vista, mes, primerasFechas(), recibosDe(vista, mes, dia))
    }

    /**
     * El resumen de [ano] en [vista], vivo: se recalcula al cambiar movimientos o cuentas. Lee solo los movimientos de
     * ese año, y aparte desde cuándo hay datos en la vista, para que las medias no cuenten meses de antes de usar la app.
     */
    fun resumenAnual(vista: Vista, ano: Int): Flow<ResumenAnual> =
        db.invalidationTracker.createFlow(TABLA_MOVIMIENTOS, TABLA_CUENTAS)
            .mapNotNull { runCatching { calcularAno(vista, ano) }.getOrNull() }
            .flowOn(Dispatchers.IO)

    suspend fun calcularAno(vista: Vista, ano: Int): ResumenAnual = withContext(Dispatchers.IO) {
        val cuentas = cuentas()
        val delAno = movimientos(LocalDate.of(ano, 1, 1), LocalDate.of(ano, 12, 31))
        val enLaVista = cuentas.filter { vista.incluye(it.titular) }.mapTo(HashSet()) { it.id }
        // El primer mes completo, con el primer movimiento guardado de cada cuenta (ver Analisis.primerMes).
        val primerMes = Analisis.primerMesCompleto(primerasFechas().filterKeys { it in enLaVista })
        ResumenAnual.calcular(delAno, cuentas, vista, ano, hoy(), primerMes)
    }

    /** Los años que se pueden elegir en el resumen del año: del primero con movimientos al actual, del más reciente al más antiguo. */
    fun anos(): Flow<List<Int>> =
        db.invalidationTracker.createFlow(TABLA_MOVIMIENTOS, TABLA_CUENTAS)
            .map { ResumenAnual.anos(primerasFechas().values.minOrNull(), hoy()) }
            .flowOn(Dispatchers.IO)

    /** La fecha del primer movimiento vivo de cada cuenta viva. */
    private fun primerasFechas(): Map<String, LocalDate> {
        val sql = "SELECT account_id, MIN(date) FROM movements WHERE borrado = 0 " +
            "AND account_id IN (SELECT id FROM accounts WHERE borrado = 0) GROUP BY account_id"
        return db.query(SimpleSQLiteQuery(sql)).use { c ->
            buildMap {
                while (c.moveToNext()) {
                    if (c.isNull(0) || c.isNull(1)) continue
                    val fecha = runCatching { LocalDate.parse(c.getString(1)) }.getOrNull() ?: continue
                    put(c.getString(0), fecha)
                }
            }
        }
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
        // pair_id y category_source hacen falta para las devoluciones (también las puestas a mano en una categoría de
        // gasto), que restan del gasto (ver Totales): sin ellos, el análisis las contaría como ingresos y Movimientos no.
        val sql = "SELECT account_id, id, date, amount_cents, description, counterparty, category, pair_id, category_source " +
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
                            categoria = if (c.isNull(6)) null else Categoria.deId(c.getString(6)),
                            origenCategoria = if (c.isNull(8)) null else OrigenCategoria.deId(c.getString(8)),
                            parId = if (c.isNull(7)) null else c.getString(7),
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
