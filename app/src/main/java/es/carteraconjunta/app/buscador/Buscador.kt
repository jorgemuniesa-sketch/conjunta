package es.carteraconjunta.app.buscador

import android.database.Cursor
import androidx.sqlite.db.SimpleSQLiteQuery
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

/*
 * Buscador de movimientos: búsqueda, filtros, cambio de categoría y exportación a CSV. Solo lee `movements` y
 * `accounts` con consultas propias; los cambios de categoría pasan por el módulo de movimientos.
 */

val AppConjunta.buscador: RepositorioBuscador
    get() = servicio("buscador.repo") { RepositorioBuscador(db) }

/** Lecturas del buscador. Los flujos se vuelven a emitir cuando cambian `movements` o `accounts`. */
class RepositorioBuscador(private val db: BaseDatos) {

    /** Cuentas vivas, ordenadas por titular, banco y nombre. */
    val cuentas: Flow<List<Cuenta>> =
        db.invalidationTracker.createFlow(CUENTAS).map { leerCuentas() }.flowOn(Dispatchers.IO)

    /** Movimientos vivos de cuentas vivas entre [desde] y [hasta] (incluidos; null = sin límite). */
    fun movimientos(desde: LocalDate?, hasta: LocalDate?): Flow<List<Movimiento>> =
        db.invalidationTracker.createFlow(MOVIMIENTOS, CUENTAS).map { leerMovimientos(desde, hasta) }.flowOn(Dispatchers.IO)

    fun leerCuentas(): List<Cuenta> =
        db.query(SimpleSQLiteQuery("SELECT * FROM accounts WHERE borrado = 0 ORDER BY owner, bank, name, id")).use { c ->
            buildList { while (c.moveToNext()) aCuenta(c)?.let { add(it) } }
        }

    fun leerMovimientos(desde: LocalDate?, hasta: LocalDate?): List<Movimiento> {
        val condiciones = StringBuilder(
            "SELECT * FROM movements WHERE borrado = 0 AND account_id IN (SELECT id FROM accounts WHERE borrado = 0)",
        )
        val argumentos = ArrayList<Any>()
        if (desde != null) {
            condiciones.append(" AND date >= ?")
            argumentos += desde.toString()
        }
        if (hasta != null) {
            condiciones.append(" AND date <= ?")
            argumentos += hasta.toString()
        }
        condiciones.append(" ORDER BY date DESC, account_id, id")
        return db.query(SimpleSQLiteQuery(condiciones.toString(), argumentos.toTypedArray())).use { c ->
            buildList { while (c.moveToNext()) aMovimiento(c)?.let { add(it) } }
        }
    }

    // ---- Conversión. Indulgente: una fila rara se salta en vez de tumbar la pantalla. ----

    private fun aCuenta(c: Cursor): Cuenta? {
        val titular = Titular.entries.firstOrNull { it.id == c.texto("owner") } ?: return null
        return Cuenta(
            id = c.texto("id") ?: return null,
            banco = c.texto("bank").orEmpty(),
            pais = c.texto("country").orEmpty(),
            nombre = c.texto("name").orEmpty(),
            ibanUltimos4 = c.texto("iban_last4"),
            moneda = c.texto("currency").orEmpty(),
            titular = titular,
            conectadaPor = Persona.entries.firstOrNull { it.id == c.texto("connected_by") } ?: Persona.P1,
            alias = c.texto("alias"),
            saldo = c.numero("balance_cents")?.let(::Dinero),
            fechaSaldo = c.texto("balance_date")?.let(::fecha),
            permisoHasta = c.numero("consent_until")?.let(Instant::ofEpochMilli),
            estado = EstadoCuenta.entries.firstOrNull { it.id == c.texto("status") } ?: EstadoCuenta.ACTIVA,
            ultimaLectura = c.numero("last_sync")?.let(Instant::ofEpochMilli),
            hashIdentificacion = c.texto("identification_hash").orEmpty(),
        )
    }

    private fun aMovimiento(c: Cursor): Movimiento? = Movimiento(
        cuentaId = c.texto("account_id") ?: return null,
        id = c.texto("id") ?: return null,
        fecha = c.texto("date")?.let(::fecha) ?: return null,
        importe = Dinero(c.numero("amount_cents") ?: return null),
        descripcion = c.texto("description").orEmpty(),
        contraparte = c.texto("counterparty"),
        origen = OrigenMovimiento.entries.firstOrNull { it.id == c.texto("source") } ?: OrigenMovimiento.BANCO,
        categoria = Categoria.entries.firstOrNull { it.id == c.texto("category") },
        origenCategoria = OrigenCategoria.entries.firstOrNull { it.id == c.texto("category_source") },
        parId = c.texto("pair_id"),
        mcc = c.texto("mcc"),
        codigoBanco = c.texto("bank_code"),
    )

    private fun Cursor.texto(columna: String): String? {
        val i = getColumnIndexOrThrow(columna)
        return if (isNull(i)) null else getString(i)
    }

    private fun Cursor.numero(columna: String): Long? {
        val i = getColumnIndexOrThrow(columna)
        return if (isNull(i)) null else getLong(i)
    }

    private fun fecha(texto: String): LocalDate? = runCatching { LocalDate.parse(texto) }.getOrNull()

    private companion object {
        const val MOVIMIENTOS = "movements"
        const val CUENTAS = "accounts"
    }
}
