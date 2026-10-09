package es.carteraconjunta.app.patrimonio

import android.database.Cursor
import androidx.sqlite.db.SimpleSQLiteQuery
import es.carteraconjunta.app.cartera.DatosPanel
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.patrimonio.DatosPatrimonio
import es.carteraconjunta.core.patrimonio.Patrimonio
import es.carteraconjunta.core.patrimonio.PatrimonioDeVista
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/**
 * Vuestro patrimonio ([Patrimonio]), leído de Room: lo de la cartera llega con [datosPanel] (lo mismo que pinta Inicio)
 * y los movimientos de las cuentas se leen aquí, con consultas propias. Solo lee.
 */
class RepositorioPatrimonio(
    private val db: BaseDatos,
    datosPanel: Flow<DatosPanel>,
    ambito: CoroutineScope,
    private val hoy: () -> LocalDate,
) {

    /**
     * El patrimonio de las cuatro vistas, vivo: se vuelve a calcular al cambiar las cuentas, los movimientos o la cartera
     * (aquí o en el otro móvil), fuera del hilo de la pantalla. null mientras llega el primero.
     */
    val estado: StateFlow<Map<Vista, PatrimonioDeVista>?> =
        combine(datosPanel, db.invalidationTracker.createFlow(TABLA_MOVIMIENTOS)) { datos, _ -> datos }
            .conflate()
            // Un fallo inesperado deja el último cálculo en vez de cortar el flujo para siempre.
            .mapNotNull { runCatching { calcular(it) }.getOrNull() }
            .flowOn(Dispatchers.IO)
            .stateIn(ambito, SharingStarted.WhileSubscribed(SEGUIR_MS), null)

    /** Lee los movimientos que hacen falta y calcula el patrimonio de las cuatro vistas con [datos]. */
    fun calcular(datos: DatosPanel): Map<Vista, PatrimonioDeVista> {
        val dia = hoy()
        // Desde el primer día que se pinta o, si el saldo de alguna cuenta es de antes, desde la fecha de su saldo.
        val desde = (datos.cuentas.mapNotNull { it.fechaSaldo } + Patrimonio.leerDesde(dia)).min()
        val leidos = DatosPatrimonio(
            cuentas = datos.cuentas,
            movimientos = movimientos(desde),
            primerApunte = primerApunte(),
            partida = datos.partida,
            compras = datos.compras,
            cuadres = datos.cuadres,
            precios = HistoricoPrecios(datos.precios),
        )
        return Patrimonio.calcular(leidos, dia)
    }

    private fun movimientos(desde: LocalDate): List<Movimiento> {
        val sql = "SELECT account_id, id, date, amount_cents, category, category_source, pair_id " +
            "FROM movements WHERE borrado = 0 AND date >= ?"
        return db.query(SimpleSQLiteQuery(sql, arrayOf(desde.toString()))).use { c ->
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
                            descripcion = "",
                            contraparte = null,
                            origen = OrigenMovimiento.BANCO,
                            categoria = c.texto(4)?.let { id -> Categoria.entries.firstOrNull { it.id == id } },
                            origenCategoria = c.texto(5)?.let { id -> OrigenCategoria.entries.firstOrNull { it.id == id } },
                            parId = c.texto(6),
                        ),
                    )
                }
            }
        }
    }

    /** El día del movimiento más antiguo guardado de cada cuenta: desde él se sabe su saldo. */
    private fun primerApunte(): Map<String, LocalDate> =
        db.query(SimpleSQLiteQuery("SELECT account_id, MIN(date) FROM movements WHERE borrado = 0 GROUP BY account_id")).use { c ->
            buildMap {
                while (c.moveToNext()) {
                    val fecha = c.texto(1)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: continue
                    put(c.getString(0), fecha)
                }
            }
        }

    private fun Cursor.texto(i: Int): String? = if (isNull(i)) null else getString(i)

    private companion object {
        const val TABLA_MOVIMIENTOS = "movements"

        /** Lo que sigue vivo el cálculo sin nadie mirándolo: lo justo para salir de la pantalla y volver. */
        const val SEGUIR_MS = 5_000L
    }
}
