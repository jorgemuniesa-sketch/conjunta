package es.carteraconjunta.app.cartera

import androidx.room.withTransaction
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.ImportacionE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.inversiones.CsvTradeRepublic
import java.time.LocalDate
import java.util.UUID

/** Resumen de una importación del CSV para enseñarlo al usuario. No lleva datos de las filas. */
data class ResumenImportacion(
    val nuevas: Int,
    val repetidas: Int,
    val ignoradas: Int,
    /** ETF del nuevo punto de partida (los que quedan con participaciones). */
    val etf: Int,
    val asOf: LocalDate?,
    val movimientosCompletados: Int,
)

/**
 * Importación opcional del CSV de Trade Republic (fase 9): guarda las filas nuevas en `tr_trades` y la importación
 * en `imports`, sustituye las participaciones de partida de la persona y completa el concepto de los movimientos
 * de su cuenta de Trade Republic. Importar el mismo archivo dos veces no añade ni cambia nada.
 */
class ImportadorCsv(private val db: BaseDatos, private val origen: () -> String, private val ahora: () -> Long) {

    private val dao get() = db.cartera()

    /** @throws IllegalArgumentException si el archivo no parece un CSV de Trade Republic (mensaje sin datos). */
    suspend fun importar(texto: String, persona: Persona, nombreArchivo: String): ResumenImportacion = db.withTransaction {
        val anteriores = dao.operacionesCsv(persona.id).mapNotNull { it.aModelo() }
        val r = CsvTradeRepublic.importar(texto, persona, anteriores)
        val t = ahora()
        val o = origen()

        if (r.nuevas.isNotEmpty()) {
            val id = UUID.randomUUID().toString()
            dao.guardarOperacionesCsv(r.nuevas.map { it.aFila(id, t, o) })
            dao.guardarImportacion(
                ImportacionE(
                    id = id, person = persona.id, filename = nombreArchivo.take(MAX_NOMBRE), rows = r.nuevas.size,
                    firstDate = r.primeraFecha?.toString(), lastDate = r.ultimaFecha?.toString(), importedAt = t,
                    actualizadoEn = t, origen = o,
                ),
            )
        }

        // Nuevo punto de partida: sustituye todas las participaciones de partida de la persona. Sale de todas las
        // filas de `tr_trades` (las de antes y las nuevas) en un orden que solo usa lo que se guarda
        // (CsvTradeRepublic.ORDEN), así que da lo mismo en cuántos archivos lleguen las filas y en qué orden.
        // Si el CSV no trae filas nuevas o ninguna compra ni venta de ETF, las participaciones se dejan como estaban.
        if (r.nuevas.isNotEmpty() && r.participaciones.isNotEmpty()) {
            val previas = dao.participacionesConBorradas(persona.id).associateBy { it.isin }
            val nuevas = r.participaciones.map { it.aFila(t, o) }
            val cambiadas = nuevas.filter { n ->
                val p = previas[n.isin]
                p == null || p.borrado || p.copy(actualizadoEn = 0, origen = "") != n.copy(actualizadoEn = 0, origen = "")
            }
            val isinsNuevos = nuevas.map { it.isin }.toSet()
            val sobran = previas.values.filter { !it.borrado && it.isin !in isinsNuevos }
                .map { it.copy(borrado = true, actualizadoEn = t, origen = o) }
            if (cambiadas.isNotEmpty() || sobran.isNotEmpty()) dao.guardarParticipaciones(cambiadas + sobran)
        }

        val completados = completarMovimientos(persona, r.efectivo, t, o)
        ResumenImportacion(
            nuevas = r.nuevas.size,
            repetidas = r.repetidas,
            ignoradas = r.ignoradas,
            etf = r.participaciones.count { it.participaciones.signum() > 0 },
            asOf = r.asOf,
            movimientosCompletados = completados,
        )
    }

    private suspend fun completarMovimientos(
        persona: Persona,
        efectivo: List<es.carteraconjunta.core.inversiones.FilaEfectivo>,
        t: Long,
        o: String,
    ): Int {
        if (efectivo.isEmpty()) return 0
        val cuentas = ComprasAutomaticas.cuentasTradeRepublic(persona, dao.leerCuentas().mapNotNull { it.aModelo() })
        if (cuentas.isEmpty()) return 0
        val movimientos = dao.movimientosDe(cuentas.map { it.id }).mapNotNull { it.aModelo() }
        val completados = CsvTradeRepublic.completarMovimientos(movimientos, efectivo)
        var cambiados = 0
        movimientos.zip(completados).forEach { (antes, despues) ->
            if (antes.descripcion != despues.descripcion || antes.contraparte != despues.contraparte) {
                dao.completarMovimiento(despues.cuentaId, despues.id, despues.descripcion, despues.contraparte, t, o)
                cambiados++
            }
        }
        return cambiados
    }

    companion object {
        const val MAX_NOMBRE = 120

        /** Un CSV de Trade Republic de varios años ocupa unos cientos de KB; más de esto no se lee. */
        const val TAMANO_MAXIMO = 10 * 1024 * 1024
    }
}
