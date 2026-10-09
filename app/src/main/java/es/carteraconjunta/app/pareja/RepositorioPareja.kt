package es.carteraconjunta.app.pareja

import androidx.sqlite.db.SimpleSQLiteQuery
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
import es.carteraconjunta.core.pareja.ResumenConjunta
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

/**
 * Lo que entra, sale y queda en las cuentas conjuntas ([ResumenConjunta]), leído de Room. De `movements` y `accounts`
 * solo lee, con consultas propias y sin tocar los DAO de otros módulos.
 */
class RepositorioPareja(
    private val db: BaseDatos,
    ambito: CoroutineScope,
    private val hoy: () -> LocalDate,
) {

    /**
     * El resumen de hoy, vivo: se vuelve a calcular al cambiar los movimientos o las cuentas (aquí o en el otro móvil),
     * fuera del hilo de la pantalla. null mientras llega el primero. Lo comparten la tarjeta de Inicio y la pantalla, así
     * que al pasar de una a otra ya está calculado.
     */
    val resumen: StateFlow<ResumenConjunta?> =
        db.invalidationTracker.createFlow(TABLA_MOVIMIENTOS, TABLA_CUENTAS)
            // Un fallo inesperado deja el último resumen en vez de cortar el flujo para siempre.
            .mapNotNull { runCatching { calcular() }.getOrNull() }
            .flowOn(Dispatchers.IO)
            .stateIn(ambito, SharingStarted.WhileSubscribed(SEGUIR_MS), null)

    /** Lee lo que hace falta (el año natural y los últimos doce meses) y lo resume. */
    suspend fun calcular(): ResumenConjunta = withContext(Dispatchers.IO) {
        val mes = YearMonth.from(hoy())
        val (desde, hasta) = ResumenConjunta.ventana(mes)
        ResumenConjunta.calcular(movimientos(desde.atDay(1), hasta.atEndOfMonth()), cuentas(), mes)
    }

    private fun cuentas(): List<Cuenta> =
        db.query(SimpleSQLiteQuery("SELECT id, owner, balance_cents FROM accounts WHERE borrado = 0")).use { c ->
            buildList {
                while (c.moveToNext()) {
                    if (c.isNull(0) || c.isNull(1)) continue
                    val titular = Titular.entries.firstOrNull { it.id == c.getString(1) } ?: continue
                    add(cuenta(c.getString(0), titular, if (c.isNull(2)) null else Dinero(c.getLong(2))))
                }
            }
        }

    /** Los movimientos vivos de las cuentas conjuntas entre [desde] y [hasta], los dos incluidos. */
    private fun movimientos(desde: LocalDate, hasta: LocalDate): List<Movimiento> {
        val sql = "SELECT m.account_id, m.id, m.date, m.amount_cents, m.description, m.counterparty, m.category, " +
            "m.category_source, m.pair_id, m.mcc, m.bank_code FROM movements m JOIN accounts a ON a.id = m.account_id " +
            "WHERE m.borrado = 0 AND a.borrado = 0 AND a.owner = ? AND m.date BETWEEN ? AND ?"
        return db.query(SimpleSQLiteQuery(sql, arrayOf(Titular.CONJUNTA.id, desde.toString(), hasta.toString()))).use { c ->
            buildList {
                while (c.moveToNext()) {
                    // Indulgente: una fila con una fecha rara se salta en vez de tumbar la pantalla.
                    val fecha = runCatching { LocalDate.parse(c.getString(2)) }.getOrNull() ?: continue
                    add(
                        Movimiento(
                            cuentaId = c.getString(0),
                            id = c.getString(1),
                            fecha = fecha,
                            importe = Dinero(c.getLong(3)),
                            descripcion = c.getString(4) ?: "",
                            contraparte = c.textoONulo(5),
                            origen = OrigenMovimiento.BANCO,
                            categoria = c.textoONulo(6)?.let { id -> Categoria.entries.firstOrNull { it.id == id } },
                            origenCategoria = c.textoONulo(7)?.let { id -> OrigenCategoria.entries.firstOrNull { it.id == id } },
                            parId = c.textoONulo(8),
                            mcc = c.textoONulo(9),
                            codigoBanco = c.textoONulo(10),
                        ),
                    )
                }
            }
        }
    }

    private fun android.database.Cursor.textoONulo(i: Int): String? = if (isNull(i)) null else getString(i)

    companion object {
        private const val TABLA_MOVIMIENTOS = "movements"
        private const val TABLA_CUENTAS = "accounts"

        /** Lo que sigue vivo el resumen sin nadie mirándolo: lo justo para pasar de la tarjeta a la pantalla y volver. */
        private const val SEGUIR_MS = 5_000L

        /** De cada cuenta solo hacen falta el id, el titular y el saldo. */
        private fun cuenta(id: String, titular: Titular, saldo: Dinero?) = Cuenta(
            id = id, banco = "", pais = "", nombre = "", ibanUltimos4 = null, moneda = "EUR", titular = titular,
            conectadaPor = Persona.P1, alias = null, saldo = saldo, fechaSaldo = null, permisoHasta = null,
            estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = id,
        )
    }
}
