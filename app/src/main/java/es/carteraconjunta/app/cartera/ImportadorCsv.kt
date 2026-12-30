package es.carteraconjunta.app.cartera

import androidx.room.withTransaction
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.ImportacionE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.inversiones.CompletarConCsv
import es.carteraconjunta.core.inversiones.CsvTradeRepublic
import es.carteraconjunta.core.inversiones.FilaEfectivo
import es.carteraconjunta.core.inversiones.PropuestaCsv
import java.time.LocalDate
import java.util.UUID

/** Resumen de una importación del CSV para enseñarlo al usuario. No lleva datos de las filas. */
data class ResumenImportacion(
    val nuevas: Int,
    val repetidas: Int,
    val ignoradas: Int,
    /** ETF cuyas participaciones cambian (por una partida nueva o un cuadre). */
    val etf: Int,
    val asOf: LocalDate?,
    /** Movimientos de Trade Republic que no tenían texto y ya lo tienen. */
    val movimientosCompletados: Int,
    /** Los que siguen sin él: son de fechas que el CSV no trae. */
    val sinConcepto: Int,
)

/**
 * Importación opcional del CSV de Trade Republic (fase 9), en dos pasos: [preparar] lee el archivo y dice lo que haría
 * con las participaciones de cada ETF que menciona ([PropuestaCsv]: nueva partida, cuadre o nada), sin escribir nada;
 * [guardar], cuando la persona lo confirma, guarda las filas nuevas en `tr_trades` y la importación en `imports`, la
 * partida o los cuadres, y completa los movimientos de su cuenta de Trade Republic ([CompletarConCsv]). Un ETF que el CSV
 * no menciona no se toca. Importar el mismo archivo dos veces no añade ni cambia nada.
 *
 * El banco puede apuntar un pago días después de que salga en el CSV: [completarConLoImportado] vuelve a mirar en cada
 * recálculo las filas ya guardadas, para que ese movimiento también tenga su concepto sin importar nada otra vez.
 */
class ImportadorCsv(private val db: BaseDatos, private val origen: () -> String, private val ahora: () -> Long) {

    private val dao get() = db.cartera()

    /** Lo leído de un archivo, listo para confirmar. */
    class Preparada(val propuesta: PropuestaCsv, val nombreArchivo: String)

    /** @throws IllegalArgumentException si el archivo no parece un CSV de Trade Republic (mensaje sin datos). */
    suspend fun preparar(texto: String, persona: Persona, nombreArchivo: String): Preparada {
        val anteriores = dao.operacionesCsv(persona.id).mapNotNull { it.aModelo() }
        val r = CsvTradeRepublic.importar(texto, persona, anteriores)
        val propuesta = PropuestaCsv.de(
            persona,
            r,
            dao.participaciones().mapNotNull { it.aModelo() },
            dao.leerCompras().mapNotNull { it.aModelo() },
            dao.leerCuadres().mapNotNull { it.aModelo() },
        )
        return Preparada(propuesta, nombreArchivo)
    }

    /**
     * Guarda lo preparado. Las filas que entretanto ya se hubieran importado no se repiten. Con [soloConceptos] completa
     * los movimientos y deja las participaciones como están: las compras y ventas de ETF no se guardan, y así otro día se
     * pueden importar con el mismo archivo.
     */
    suspend fun guardar(preparada: Preparada, soloConceptos: Boolean = false): ResumenImportacion = db.withTransaction {
        val propuesta = preparada.propuesta
        val persona = propuesta.persona
        val r = propuesta.importacion
        val t = ahora()
        val o = origen()
        val ya = dao.operacionesCsv(persona.id).mapTo(HashSet()) { it.transactionId }
        val nuevas = r.nuevas.filter { it.transactionId !in ya && !(soloConceptos && it.isin != null && (it.esCompra || it.esVenta)) }

        if (nuevas.isNotEmpty()) {
            val id = UUID.randomUUID().toString()
            dao.guardarOperacionesCsv(nuevas.map { it.aFila(id, t, o) })
            dao.guardarImportacion(
                ImportacionE(
                    id = id, person = persona.id, filename = preparada.nombreArchivo.take(MAX_NOMBRE), rows = nuevas.size,
                    firstDate = r.primeraFecha?.toString(), lastDate = r.ultimaFecha?.toString(), importedAt = t,
                    actualizadoEn = t, origen = o,
                ),
            )
        }

        // La partida de los ETF que el CSV cuenta desde el principio. Sale de todas las filas de `tr_trades` (las de
        // antes y las nuevas) en un orden que solo usa lo que se guarda (CsvTradeRepublic.ORDEN), así que da lo mismo en
        // cuántos archivos lleguen las filas y en qué orden. Solo se escribe lo que cambia, y nunca se borra nada.
        if (!soloConceptos && nuevas.isNotEmpty() && propuesta.partidas.isNotEmpty()) {
            val previas = dao.participacionesConBorradas(persona.id).associateBy { it.isin }
            val cambiadas = propuesta.partidas.map { it.aFila(t, o) }.filter { n ->
                val p = previas[n.isin]
                p == null || p.borrado || p.copy(actualizadoEn = 0, origen = "") != n.copy(actualizadoEn = 0, origen = "")
            }
            if (cambiadas.isNotEmpty()) dao.guardarParticipaciones(cambiadas)
        }
        // Los ETF que el CSV no cuenta desde el principio: un cuadre del día de su última fila.
        if (!soloConceptos && nuevas.isNotEmpty() && propuesta.cuadres.isNotEmpty()) dao.guardarCuadres(propuesta.cuadres.map { it.aFila(t, o) })

        val completados = completarMovimientos(persona, r.efectivo, t, o)
        ResumenImportacion(
            nuevas = nuevas.size,
            repetidas = r.repetidas + r.nuevas.count { it.transactionId in ya },
            ignoradas = r.ignoradas,
            etf = if (soloConceptos) 0 else propuesta.lineas.count { it.cambia },
            asOf = r.asOf,
            movimientosCompletados = completados,
            sinConcepto = dao.cuantosSinConcepto(cuentasDe(persona)),
        )
    }

    /** Prepara y guarda sin preguntar: para las pruebas y lo que no tiene pantalla. */
    suspend fun importar(texto: String, persona: Persona, nombreArchivo: String): ResumenImportacion =
        guardar(preparar(texto, persona, nombreArchivo))

    /**
     * Completa con las filas ya importadas de cada persona los movimientos que han llegado después sin texto, o que lo han
     * perdido al juntarse los dos móviles. Devuelve cuántos: quien llama recategoriza después.
     */
    suspend fun completarConLoImportado(): Int = db.withTransaction {
        Persona.entries.sumOf { persona ->
            if (dao.cuantosSinConcepto(cuentasDe(persona)) == 0) return@sumOf 0
            val filas = CsvTradeRepublic.filasEfectivo(dao.operacionesCsv(persona.id).mapNotNull { it.aModelo() })
            completarMovimientos(persona, filas, ahora(), origen())
        }
    }

    /** Las cuentas de Trade Republic de la persona. */
    private suspend fun cuentasDe(persona: Persona): List<String> =
        ComprasAutomaticas.cuentasTradeRepublic(persona, dao.leerCuentas().mapNotNull { it.aModelo() }).map { it.id }

    /** Cuántos movimientos sin texto lo tienen ahora. */
    private suspend fun completarMovimientos(persona: Persona, efectivo: List<FilaEfectivo>, t: Long, o: String): Int {
        if (efectivo.isEmpty()) return 0
        val cuentas = cuentasDe(persona)
        if (cuentas.isEmpty()) return 0
        val movimientos = dao.movimientosDe(cuentas).mapNotNull { it.aModelo() }
        var conTexto = 0
        movimientos.zip(CompletarConCsv.completar(movimientos, efectivo)).forEach { (antes, despues) ->
            if (antes == despues) return@forEach
            dao.completarMovimiento(
                despues.cuentaId, despues.id, despues.descripcion, despues.contraparte, despues.cuentaOtraParte, despues.mcc, t, o,
            )
            if (antes.descripcion != despues.descripcion) conTexto++
        }
        return conTexto
    }

    companion object {
        const val MAX_NOMBRE = 120

        /** Un CSV de Trade Republic de varios años ocupa unos cientos de KB; más de esto no se lee. */
        const val TAMANO_MAXIMO = 10 * 1024 * 1024
    }
}
