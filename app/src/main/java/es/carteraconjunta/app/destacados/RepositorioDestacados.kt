package es.carteraconjunta.app.destacados

import androidx.sqlite.db.SimpleSQLiteQuery
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.analisis.RepositorioAnalisis
import es.carteraconjunta.app.analisis.analisis
import es.carteraconjunta.app.cartera.cartera
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.analisis.Calendario
import es.carteraconjunta.core.analisis.Destacado
import es.carteraconjunta.core.analisis.Destacados
import es.carteraconjunta.core.analisis.GastoAcumulado
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.analisis.RitmoHabitual
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

/*
 * Lo que las tarjetas «Destacado» y «Próximos cargos» de Inicio cuentan de cada vista. Este paquete solo lee: el
 * análisis del mes y los presupuestos por sus repositorios, y los movimientos con una consulta propia.
 */

val AppConjunta.destacados: RepositorioDestacados
    get() = servicio("destacados.repo") {
        RepositorioDestacados(db, ambito, analisis, presupuestos.presupuestos, movimientos.cuentas, cartera.planes, recibosOcultos.claves) {
            AppConjunta.hoyMadridFecha()
        }
    }

/** Lo que Inicio cuenta de una vista en el mes en curso. */
data class InicioDeVista(
    val vista: Vista,
    /** Lo que falta por llegar este mes y los saldos previstos. */
    val prevision: PrevisionDelMes,
    /** Los hechos del mes, del más importante al menos. */
    val destacados: List<Destacado>,
    /** Las cuentas de la vista por su id, para decir de cuál se habla. */
    val cuentas: Map<String, Cuenta>,
    /**
     * Lo previsto en los próximos [Calendario.HORIZONTE_DIAS] días, con las mismas series que [prevision]; null solo
     * en datos hechos a mano para una prueba.
     */
    val calendario: Calendario? = null,
    /** Lo gastado cada día del mes y lo que se suele llevar gastado: el gráfico y la frase del mes. */
    val acumulado: GastoAcumulado? = null,
    val habitual: RitmoHabitual? = null,
)

class RepositorioDestacados(
    private val db: BaseDatos,
    ambito: CoroutineScope,
    private val analisis: RepositorioAnalisis,
    private val presupuestos: Flow<List<Presupuesto>>,
    private val cuentas: Flow<List<Cuenta>>,
    private val planes: Flow<List<Plan>>,
    /** Lo que alguien ha dicho que no es un recibo ([RecibosOcultos.claves]). */
    private val ocultos: Flow<Set<String>> = flowOf(emptySet()),
    private val hoy: () -> LocalDate,
) {
    /**
     * Lo de las cuatro vistas, vivo y compartido por las dos tarjetas y la pantalla de recibos: se vuelve a calcular al
     * cambiar movimientos, cuentas, presupuestos, planes o lo que no es un recibo, fuera del hilo de la pantalla. null
     * mientras llega lo primero. Con las cuatro a la vez, al cambiar de vista lo suyo ya está calculado.
     */
    val inicio: StateFlow<Map<Vista, InicioDeVista>?> =
        combine(db.invalidationTracker.createFlow(*TABLAS), ocultos) { _, ocultos -> ocultos }
            // Un fallo inesperado deja lo último calculado en vez de cortar el flujo para siempre.
            .mapNotNull { ocultos ->
                try {
                    calcular(ocultos)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
            .flowOn(Dispatchers.Default)
            .stateIn(ambito, SharingStarted.WhileSubscribed(SEGUIR_MS), null)

    /**
     * Lee y calcula lo de las cuatro vistas. Las cifras del mes son las del análisis ([RepositorioAnalisis.calcular]) y
     * el progreso de los presupuestos sale de su mismo resumen, como en Movimientos: coinciden al céntimo. Se leen los
     * movimientos de los dos años anteriores al mes en curso: los cargos de cada año se esperan por los de esos años.
     * La previsión del mes y el calendario de los próximos 60 días salen de la misma pasada. [ocultos] es lo que no es
     * un recibo; sin darlo, lo guardado.
     */
    suspend fun calcular(ocultos: Set<String>? = null): Map<Vista, InicioDeVista> {
        val dia = hoy()
        val mes = YearMonth.from(dia)
        val cuentas = this.cuentas.first()
        val planes = this.planes.first()
        val presupuestos = this.presupuestos.first()
        val noSonRecibos = ocultos ?: this.ocultos.first()
        val movimientos = withContext(Dispatchers.IO) { leerMovimientos(mes.minusMonths(ProximosCargos.MESES_DE_ANUALES).atDay(1), dia) }
        val leidas = cuentas.associate { c -> c.id to c.ultimaLectura?.let(Fechas::deMadrid) }
        return Vista.entries.associateWith { vista ->
            val (sinGasto, calendario) = ProximosCargos.conCalendario(movimientos, cuentas, vista, dia, planes, noSonRecibos)
            // El análisis con los recibos que faltan de esta misma previsión: su previsión de gasto no baja de lo gastado
            // más ellos, y «Este mes» la resta del ahorro previsto (`AhorroPrevisto`).
            val analisisDelMes = analisis.calcular(vista, mes, ProximosCargos.recibosQueFaltan(sinGasto))
            val prevision = sinGasto.copy(gastoPrevisto = analisisDelMes.acumulado.proyeccion?.estimada)
            InicioDeVista(
                vista = vista,
                prevision = prevision,
                destacados = Destacados.calcular(
                    analisisDelMes,
                    Totales.deLaVista(movimientos, cuentas, vista),
                    Presupuestos.progreso(presupuestos, analisisDelMes.resumen, vista, analisisDelMes.hoy),
                    prevision,
                    leidaHasta = leidas::get,
                ),
                cuentas = cuentas.filter { vista.incluye(it.titular) }.associateBy { it.id },
                calendario = calendario,
                acumulado = analisisDelMes.acumulado,
                habitual = analisisDelMes.habitual,
            )
        }
    }

    /**
     * Solo lo que falta por llegar en el mes de [dia] en cada vista: la `prevision` de [calcular], con las mismas
     * entradas (24 meses de movimientos, cuentas, planes y lo que no es un recibo) y la misma cuenta, sin destacados ni
     * calendario. Para los widgets, que no tienen Inicio abierto y cuentan con ella en el ahorro previsto
     * (`AhorroPrevisto`).
     */
    suspend fun previsiones(dia: LocalDate = hoy()): Map<Vista, PrevisionDelMes> {
        val mes = YearMonth.from(dia)
        val cuentas = this.cuentas.first()
        val planes = this.planes.first()
        val noSonRecibos = this.ocultos.first()
        val movimientos = withContext(Dispatchers.IO) { leerMovimientos(mes.minusMonths(ProximosCargos.MESES_DE_ANUALES).atDay(1), dia) }
        return Vista.entries.associateWith { vista ->
            val sinGasto = ProximosCargos.calcular(movimientos, cuentas, vista, dia, planes, noSonRecibos)
            sinGasto.copy(gastoPrevisto = analisis.calcular(vista, mes, ProximosCargos.recibosQueFaltan(sinGasto)).acumulado.proyeccion?.estimada)
        }
    }

    /**
     * Los recibos que faltan en el mes de [dia] en [vista], los de «Próximos cargos» (con las mismas entradas que
     * [calcular]), por categoría. El análisis y los presupuestos los piden para que su previsión de fin de mes no baje de
     * lo gastado más ellos. No usa el análisis: se puede pedir desde él.
     */
    suspend fun recibosQueFaltan(vista: Vista, dia: LocalDate): Map<Categoria, Dinero> {
        val mes = YearMonth.from(dia)
        val cuentas = this.cuentas.first()
        val planes = this.planes.first()
        val noSonRecibos = this.ocultos.first()
        val movimientos = withContext(Dispatchers.IO) { leerMovimientos(mes.minusMonths(ProximosCargos.MESES_DE_ANUALES).atDay(1), dia) }
        return ProximosCargos.recibosQueFaltan(ProximosCargos.calcular(movimientos, cuentas, vista, dia, planes, noSonRecibos))
    }

    /** Los movimientos vivos entre dos fechas, con el enlace de los traspasos y lo que dice el banco de cada uno. */
    private fun leerMovimientos(desde: LocalDate, hasta: LocalDate): List<Movimiento> {
        // category_source hace falta para las devoluciones puestas a mano, que restan del gasto (ver Totales).
        val sql = "SELECT account_id, id, date, amount_cents, description, counterparty, category, pair_id, mcc, bank_code, " +
            "category_source FROM movements WHERE borrado = 0 AND date BETWEEN ? AND ?"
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
                            origenCategoria = if (c.isNull(10)) null else OrigenCategoria.deId(c.getString(10)),
                            parId = if (c.isNull(7)) null else c.getString(7),
                            mcc = if (c.isNull(8)) null else c.getString(8),
                            codigoBanco = if (c.isNull(9)) null else c.getString(9),
                        ),
                    )
                }
            }
        }
    }

    private companion object {
        val TABLAS = arrayOf("movements", "accounts", "budgets", "plans")
        const val SEGUIR_MS = 5_000L
    }
}
