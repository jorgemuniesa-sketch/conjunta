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
import es.carteraconjunta.core.pareja.ResumenPareja
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

/**
 * Lo que entra, sale y queda en la cuenta conjunta (core.pareja), leído de Room. De `movements` y `accounts` solo lee,
 * con consultas propias y sin tocar los DAO de otros módulos. Lo que la pareja dice para saber de dónde viene el dinero
 * (palabras propias y entradas asignadas a mano) va en [AcuerdosPareja], que escribe la única tabla de este módulo
 * (`pair_settings`).
 */
class RepositorioPareja(
    private val db: BaseDatos,
    val acuerdos: AcuerdosPareja,
    private val nombre: (Persona) -> String,
    ambito: CoroutineScope,
    private val hoy: () -> LocalDate,
) {

    /**
     * El resumen de hoy, vivo: se vuelve a calcular al cambiar los movimientos, las cuentas, los nombres o los acuerdos
     * de la pareja (aquí o en el otro móvil), fuera del hilo de la pantalla. null mientras llega el primero. Lo comparten la tarjeta de Inicio
     * y la pantalla, así que al pasar de una a otra ya está calculado.
     */
    val resumen: StateFlow<ResumenPareja?> =
        combine(db.invalidationTracker.createFlow(TABLA_MOVIMIENTOS, TABLA_CUENTAS, TABLA_PERSONAS), acuerdos.leidos) { _, ajustes -> ajustes }
            // Un fallo inesperado deja el último resumen en vez de cortar el flujo para siempre.
            .mapNotNull { ajustes -> runCatching { calcular(ajustes) }.getOrNull() }
            .flowOn(Dispatchers.IO)
            .stateIn(ambito, SharingStarted.WhileSubscribed(SEGUIR_MS), null)

    /** Lee lo que hace falta (el año natural y los últimos doce meses) y lo resume con los acuerdos de la pareja. */
    suspend fun calcular(acordado: AjustesPareja? = null): ResumenPareja = withContext(Dispatchers.IO) {
        val ajustes = acordado ?: acuerdos.esperar()
        val mes = YearMonth.from(hoy())
        val (desde, hasta) = ResumenPareja.ventana(mes)
        val reglas = ajustes.reglas(Persona.entries.associateWith(nombre))
        ResumenPareja.calcular(movimientos(desde, hasta), cuentas(), reglas, mes)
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
        val sql = "SELECT account_id, id, date, amount_cents, description, counterparty, category, category_source, pair_id " +
            "FROM movements WHERE borrado = 0 AND date BETWEEN ? AND ?"
        return db.query(SimpleSQLiteQuery(sql, arrayOf(desde.toString(), hasta.toString()))).use { c ->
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
                            contraparte = if (c.isNull(5)) null else c.getString(5),
                            origen = OrigenMovimiento.BANCO,
                            categoria = if (c.isNull(6)) null else Categoria.entries.firstOrNull { it.id == c.getString(6) },
                            origenCategoria = if (c.isNull(7)) null else OrigenCategoria.entries.firstOrNull { it.id == c.getString(7) },
                            parId = if (c.isNull(8)) null else c.getString(8),
                        ),
                    )
                }
            }
        }
    }

    companion object {
        private const val TABLA_MOVIMIENTOS = "movements"
        private const val TABLA_CUENTAS = "accounts"
        private const val TABLA_PERSONAS = "people"

        /** Lo que sigue vivo el resumen sin nadie mirándolo: lo justo para pasar de la tarjeta a la pantalla y volver. */
        private const val SEGUIR_MS = 5_000L

        /** De cada cuenta solo hacen falta el id y el titular. */
        private fun cuenta(id: String, titular: Titular) = Cuenta(
            id = id, banco = "", pais = "", nombre = "", ibanUltimos4 = null, moneda = "EUR", titular = titular,
            conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
            estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = id,
        )
    }
}
