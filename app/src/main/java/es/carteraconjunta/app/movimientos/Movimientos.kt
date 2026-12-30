package es.carteraconjunta.app.movimientos

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.ReglaE
import es.carteraconjunta.core.modelo.Movimiento
import kotlinx.coroutines.flow.Flow

/*
 * Puntos de enganche del módulo de movimientos (fases 8 y 10: categorías, traspasos y resumen mensual).
 * Este paquete es del agente "app-movimientos".
 */

val AppConjunta.movimientos: RepositorioMovimientos
    get() = servicio("movimientos.repo") { RepositorioMovimientos(db, { preferencias.origen }, ::ahora) }

/** Consultas y cambios de categoría de movimientos y de category_rules. */
@Dao
interface MovimientosDao {

    // ---- Movimientos (solo se escriben category, category_source y pair_id) ----

    @Query("SELECT * FROM movements WHERE borrado = 0")
    suspend fun movimientos(): List<MovimientoE>

    /** Movimientos vivos entre dos fechas `YYYY-MM-DD`, ambas incluidas, del más reciente al más antiguo. */
    @Query("SELECT * FROM movements WHERE borrado = 0 AND date BETWEEN :desde AND :hasta ORDER BY date DESC, account_id, id")
    fun delPeriodo(desde: String, hasta: String): Flow<List<MovimientoE>>

    @Query("SELECT EXISTS(SELECT 1 FROM movements WHERE borrado = 0)")
    fun hayMovimientos(): Flow<Boolean>

    /** La fecha del primer movimiento vivo de cada cuenta viva: desde ella hay datos de esa cuenta. */
    @Query(
        "SELECT account_id AS cuenta, MIN(date) AS fecha FROM movements WHERE borrado = 0 " +
            "AND account_id IN (SELECT id FROM accounts WHERE borrado = 0) GROUP BY account_id",
    )
    fun primerosMovimientos(): Flow<List<PrimerMovimiento>>

    @Query("SELECT * FROM movements WHERE account_id = :cuentaId AND id = :id")
    suspend fun buscarMovimiento(cuentaId: String, id: String): MovimientoE?

    /**
     * Cambio hecho por una persona: sella la categoría aparte (`categoria_en`, `categoria_origen`) y no la fila, que es
     * lo del banco. Al juntar los móviles gana a lo automático del otro (ver `Union.APARTE`); igual [quitarManual].
     */
    @Query(
        "UPDATE movements SET category = :categoria, category_source = :origenCategoria, pair_id = :parId, " +
            "categoria_en = :ahora, categoria_origen = :origen WHERE account_id = :cuentaId AND id = :id",
    )
    suspend fun ponerCategoria(
        cuentaId: String,
        id: String,
        categoria: String?,
        origenCategoria: String?,
        parId: String?,
        ahora: Long,
        origen: String,
    ): Int

    /**
     * Lo que decide el recálculo, sin tocar nunca un cambio manual (por si llegó mientras se calculaba). No sella nada: ni
     * la fila, que es lo del banco, ni la categoría aparte, que es lo puesto a mano. Cada móvil recalcula lo mismo con los
     * mismos datos tras recibirlos (`alCambiarMovimientos`), así que no hace falta que viaje; con el sello de la fila, la
     * copia vieja de un móvil que solo recategorizó ganaba a la relectura del banco del otro y se perdían sus datos.
     */
    @Query(
        "UPDATE movements SET category = :categoria, category_source = :origenCategoria, pair_id = :parId " +
            "WHERE account_id = :cuentaId AND id = :id AND (category_source IS NULL OR category_source != 'manual')",
    )
    suspend fun ponerCategoriaAutomatica(
        cuentaId: String,
        id: String,
        categoria: String?,
        origenCategoria: String?,
        parId: String?,
    ): Int

    @Query(
        "UPDATE movements SET category = NULL, category_source = NULL, pair_id = NULL, categoria_en = :ahora, " +
            "categoria_origen = :origen WHERE account_id = :cuentaId AND id = :id AND category_source = 'manual'",
    )
    suspend fun quitarManual(cuentaId: String, id: String, ahora: Long, origen: String): Int

    /** Todas las categorías recalculadas en una sola transacción: rápido aunque sean miles. */
    @Transaction
    suspend fun ponerCategoriasAutomaticas(cambios: List<Movimiento>) {
        cambios.forEach { m ->
            ponerCategoriaAutomatica(m.cuentaId, m.id, m.categoria?.id, m.origenCategoria?.id, m.parId)
        }
    }

    // ---- Lo que se lee de otros módulos ----

    @Query("SELECT * FROM accounts WHERE borrado = 0")
    suspend fun cuentas(): List<CuentaE>

    @Query("SELECT * FROM accounts WHERE borrado = 0 ORDER BY owner, bank, name")
    fun cuentasVivas(): Flow<List<CuentaE>>

    @Query("SELECT * FROM plans WHERE borrado = 0")
    suspend fun planes(): List<PlanE>

    /** La compra de ETF deducida de un movimiento de Trade Republic de esa persona, si la hay. */
    @Query("SELECT * FROM purchases WHERE person = :persona AND movement_id = :movimiento AND borrado = 0")
    suspend fun compra(persona: String, movimiento: String): CompraE?

    @Query("SELECT * FROM funds WHERE isin = :isin AND borrado = 0")
    suspend fun fondo(isin: String): FondoE?

    /** Las compras de ETF deducidas entre dos fechas `YYYY-MM-DD`, ambas incluidas: el ETF de cada inversión del mes. */
    @Query("SELECT * FROM purchases WHERE borrado = 0 AND date BETWEEN :desde AND :hasta")
    fun comprasEntre(desde: String, hasta: String): Flow<List<CompraE>>

    @Query("SELECT * FROM funds WHERE borrado = 0")
    fun fondosVivos(): Flow<List<FondoE>>

    // ---- Palabras clave ----

    @Query("SELECT * FROM category_rules WHERE borrado = 0")
    suspend fun reglas(): List<ReglaE>

    @Query("SELECT * FROM category_rules WHERE borrado = 0 ORDER BY priority DESC, keyword")
    fun reglasVivas(): Flow<List<ReglaE>>

    @Query("SELECT * FROM category_rules WHERE id = :id")
    suspend fun buscarRegla(id: String): ReglaE?

    /** Ids de todas las reglas, también las borradas. */
    @Query("SELECT id FROM category_rules")
    suspend fun idsReglas(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertarSiFaltan(reglas: List<ReglaE>): List<Long>

    @Upsert
    suspend fun guardarRegla(regla: ReglaE)

    /** Todas las reglas, también las borradas. */
    @Query("SELECT * FROM category_rules")
    suspend fun todasLasReglas(): List<ReglaE>

    @Upsert
    suspend fun guardarReglas(reglas: List<ReglaE>)

    /** Inserta las reglas cuyo id no está (ni vivo ni borrado). Devuelve cuántas insertó. */
    @Transaction
    suspend fun sembrar(reglas: List<ReglaE>): Int {
        val hay = idsReglas().toHashSet()
        val faltan = reglas.filter { it.id !in hay }
        if (faltan.isEmpty()) return 0
        return insertarSiFaltan(faltan).count { it != -1L }
    }
}

/** El primer movimiento de una cuenta ([MovimientosDao.primerosMovimientos]). */
data class PrimerMovimiento(
    @ColumnInfo(name = "cuenta") val cuenta: String,
    @ColumnInfo(name = "fecha") val fecha: String,
)

/** Recategoriza todos los movimientos con core.categorias. Lo llama AppConjunta.alCambiarMovimientos. */
object Categorizacion {
    suspend fun recalcular(app: AppConjunta) {
        // Antes, los conceptos que ponen las notificaciones de Trade Republic: así ya cuentan para la categoría.
        es.carteraconjunta.app.notificaciones.Notificaciones.ponerConceptos(app)
        // Y los del CSV de Trade Republic ya importado, en lo que el banco ha apuntado después.
        es.carteraconjunta.app.cartera.Inversiones.completarConCsv(app)
        app.movimientos.recalcular()
    }
}

/**
 * Pestaña Movimientos: lista por mes y vista, cambio de categoría, palabras clave y resumen mensual. Al entrar abre lo
 * que haya pedido Inicio ([IrAMovimientos]: una cifra de «Este mes» o un destacado), y desde ahí se vuelve a Inicio con
 * [alVolverAInicio] si se da (lo que hace la barra de abajo al tocar Inicio) o, si no, con el botón atrás del móvil,
 * que lleva a la pestaña de entrada.
 */
@Composable
fun PantallaMovimientos(app: AppConjunta, modifier: Modifier = Modifier, alVolverAInicio: (() -> Unit)? = null) {
    ContenidoMovimientos(app, modifier, alVolverAInicio)
}
