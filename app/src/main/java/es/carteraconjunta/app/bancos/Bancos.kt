package es.carteraconjunta.app.bancos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.datos.db.MovimientoE
import kotlinx.coroutines.flow.Flow

/*
 * Puntos de enganche del módulo de bancos (fases 5 y 6). Este paquete es del agente "app-bancos":
 * puede cambiar estos archivos y añadir los que necesite aquí. Sus pantallas se abren desde Inicio o Ajustes con
 * [PantallaCuentasInterior] (en `CuentasEnInicio.kt`), y en Inicio salen en «Lo que hay» (`cartera/LoQueTeneis.kt`).
 */

/** Consultas de cuentas, movimientos (lo que viene del banco) y sync_runs de bancos. */
@Dao
interface BancosDao {
    @Query("SELECT * FROM accounts WHERE borrado = 0 ORDER BY bank COLLATE NOCASE, id")
    fun cuentas(): Flow<List<CuentaE>>

    @Query("SELECT * FROM accounts WHERE borrado = 0 ORDER BY bank COLLATE NOCASE, id")
    suspend fun leerCuentas(): List<CuentaE>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun cuenta(id: String): CuentaE?

    @Query("SELECT * FROM accounts WHERE identification_hash = :hash")
    suspend fun cuentaPorHash(hash: String): CuentaE?

    @Upsert
    suspend fun guardarCuenta(cuenta: CuentaE)

    @Query("SELECT * FROM movements WHERE account_id = :cuentaId AND id IN (:ids)")
    suspend fun movimientos(cuentaId: String, ids: List<String>): List<MovimientoE>

    @Query("SELECT * FROM movements WHERE account_id = :cuentaId ORDER BY date, id")
    suspend fun movimientosDeCuenta(cuentaId: String): List<MovimientoE>

    /**
     * Movimientos vivos de la cuenta que vinieron del banco, con fecha entre [desde] y [hasta] (`YYYY-MM-DD`, las dos
     * incluidas): los que una lectura completa de esa ventana puede dar de baja si el banco ya no los devuelve.
     */
    @Query(
        "SELECT * FROM movements WHERE account_id = :cuentaId AND borrado = 0 AND source = 'banco' " +
            "AND date BETWEEN :desde AND :hasta",
    )
    suspend fun movimientosDelBancoEntre(cuentaId: String, desde: String, hasta: String): List<MovimientoE>

    @Upsert
    suspend fun guardarMovimientos(movimientos: List<MovimientoE>)

    /** Lo que suman, en céntimos, los movimientos vivos de la cuenta con fecha hasta [hasta] (`YYYY-MM-DD`) incluida. */
    @Query("SELECT COALESCE(SUM(amount_cents), 0) FROM movements WHERE account_id = :cuentaId AND borrado = 0 AND date <= :hasta")
    suspend fun sumaHasta(cuentaId: String, hasta: String): Long

    // ---- Lo que pinta la pantalla de una cuenta ----

    /** Movimientos vivos de la cuenta desde [desde] (`YYYY-MM-DD`, incluido), del más reciente al más antiguo. */
    @Query("SELECT * FROM movements WHERE account_id = :cuentaId AND borrado = 0 AND date >= :desde ORDER BY date DESC, id")
    fun movimientosVivosDesde(cuentaId: String, desde: String): Flow<List<MovimientoE>>

    /** Los [limite] movimientos vivos más recientes de la cuenta. */
    @Query("SELECT * FROM movements WHERE account_id = :cuentaId AND borrado = 0 ORDER BY date DESC, id LIMIT :limite")
    fun ultimosMovimientos(cuentaId: String, limite: Int): Flow<List<MovimientoE>>

    /** Fecha del movimiento vivo más antiguo de la cuenta; null si no tiene ninguno. */
    @Query("SELECT MIN(date) FROM movements WHERE account_id = :cuentaId AND borrado = 0")
    fun primerMovimiento(cuentaId: String): Flow<String?>

    @Insert
    suspend fun registrar(ejecucion: EjecucionE)

    /** Última lectura de bancos (`sync_runs.kind` = [TIPO_EJECUCION]). */
    @Query("SELECT * FROM sync_runs WHERE kind = 'bancos' ORDER BY started_at DESC, id DESC LIMIT 1")
    suspend fun ultimaEjecucion(): EjecucionE?

    @Query("SELECT * FROM sync_runs WHERE kind = 'bancos' ORDER BY started_at DESC, id DESC LIMIT 1")
    fun ultimaEjecucionFlow(): Flow<EjecucionE?>

    /** Las lecturas de bancos (de todas las cuentas y de una sola) desde [desde], en milisegundos: el historial. */
    @Query("SELECT * FROM sync_runs WHERE kind IN ('bancos', 'bancos.cuenta') AND started_at >= :desde ORDER BY started_at DESC, id DESC")
    fun lecturasDesde(desde: Long): Flow<List<EjecucionE>>

    /**
     * Borra de `sync_runs` lo anterior a [antes] (en milisegundos), de todos los tipos, salvo la última fila de cada tipo
     * que fue bien y la última que falló: los avisos miran la última lectura buena y la última sincronización, y tienen
     * que seguir encontrándolas aunque sean antiguas. Devuelve cuántas filas borró.
     */
    @Query(
        "DELETE FROM sync_runs WHERE started_at < :antes " +
            "AND id NOT IN (SELECT MAX(id) FROM sync_runs GROUP BY kind, ok)",
    )
    suspend fun podarEjecuciones(antes: Long): Int
}

/** `sync_runs.kind` de las lecturas de bancos (fijo también en las consultas de [BancosDao]). */
const val TIPO_EJECUCION = "bancos"

/**
 * `sync_runs.kind` de la lectura de una sola cuenta (*Leer ahora* en su pantalla). Va aparte para que no cuente como la
 * lectura de todas: ni la de al abrir la app ni los avisos de lecturas fallidas miran este tipo.
 */
const val TIPO_EJECUCION_CUENTA = "bancos.cuenta"

/** Programa las lecturas automáticas. Se llama al arrancar la app. */
object ProgramacionBancos {
    fun programar(app: AppConjunta) = TrabajoBancos.programar(app)

    /** Al abrir la app ya desbloqueada: lectura de las cuentas que nadie ha leído en 6 horas, y la diaria por si faltaba. */
    fun alAbrir(app: AppConjunta) {
        TrabajoBancos.leerSiHaceFalta(app)
        TrabajoBancos.programarDiaria(app)
    }
}
