package es.carteraconjunta.app.bancos

import androidx.room.withTransaction
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CuentaBanco
import es.carteraconjunta.core.banco.LectorCuenta
import es.carteraconjunta.core.banco.SesionBanco
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONException
import java.security.MessageDigest
import java.time.Instant

/**
 * Escribe lo que viene del banco en `accounts` y `movements`. Cada escritura sella `actualizado_en` y `origen` para la
 * unión entre móviles, y no se reescriben filas que no cambian (cada escritura viajaría al otro móvil).
 * De los movimientos solo toca lo que da el banco: la categoría y el `pair_id` son del módulo de movimientos.
 */
class RepositorioBancos(private val db: BaseDatos, private val origen: () -> String, private val ahora: () -> Long) {

    private val dao get() = db.bancos()

    // Un solo Flow por repositorio: si se creara uno en cada lectura, la pantalla volvería a suscribirse en cada recomposición.
    val cuentas: Flow<List<CuentaE>> = db.bancos().cuentas()

    val ultimaEjecucion: Flow<EjecucionE?> = db.bancos().ultimaEjecucionFlow()

    suspend fun leerCuentas(): List<CuentaE> = dao.leerCuentas()

    suspend fun cuenta(id: String): CuentaE? = dao.cuenta(id)

    /**
     * Guarda una cuenta de una sesión recién autorizada y devuelve su id. Se empareja por `identification_hash`, que
     * no cambia al reconectar: así se conservan el id, el alias, el titular y los movimientos.
     */
    suspend fun guardarCuentaConectada(
        sesion: SesionBanco,
        cuenta: CuentaBanco,
        persona: Persona,
        cabecerasRequeridas: List<String>,
    ): String = db.withTransaction {
        val previa = dao.cuentaPorHash(cuenta.hashIdentificacion)
        val id = previa?.id ?: idDeHash(cuenta.hashIdentificacion)
        val titular = previa?.owner ?: titularPorDefecto(sesion.banco, persona).id
        dao.guardarCuenta(
            CuentaE(
                id = id,
                bank = sesion.banco,
                country = sesion.pais,
                // El nombre del titular según el banco no se guarda: basta con lo que describe la cuenta.
                name = cuenta.detalles?.takeIf { it.isNotBlank() } ?: cuenta.producto?.takeIf { it.isNotBlank() } ?: sesion.banco,
                ibanLast4 = cuenta.ibanUltimos4 ?: previa?.ibanLast4,
                currency = cuenta.moneda,
                owner = titular,
                connectedBy = persona.id,
                alias = previa?.alias,
                balanceCents = previa?.balanceCents,
                balanceDate = previa?.balanceDate,
                consentUntil = sesion.validaHasta.toEpochMilli(),
                status = EstadoCuenta.ACTIVA.id,
                lastSync = previa?.lastSync,
                identificationHash = cuenta.hashIdentificacion,
                psuHeaders = JSONArray(cabecerasRequeridas).toString(),
                actualizadoEn = ahora(),
                origen = origen(),
                borrado = false,
                // El alias y el titular siguen siendo los que eligió alguien, con la hora y el móvil de ese cambio.
                ajustesEn = previa?.ajustesEn ?: 0,
                ajustesOrigen = previa?.ajustesOrigen ?: "",
            ),
        )
        id
    }

    /** Saldo, última lectura y movimientos de una lectura. Devuelve cuántos movimientos son nuevos o cambiaron. */
    suspend fun guardarLectura(cuentaId: String, lectura: LectorCuenta.Lectura): Int = db.withTransaction {
        val cambiados = guardarMovimientos(cuentaId, lectura.movimientos)
        val previa = dao.cuenta(cuentaId)
        if (previa != null) {
            val saldo = lectura.saldo
            dao.guardarCuenta(
                previa.copy(
                    balanceCents = saldo?.importe?.centimos ?: previa.balanceCents,
                    balanceDate = if (saldo != null) (saldo.fecha?.toString() ?: hoy()) else previa.balanceDate,
                    status = EstadoCuenta.ACTIVA.id,
                    lastSync = ahora(),
                    actualizadoEn = ahora(),
                    origen = origen(),
                ),
            )
        }
        cambiados
    }

    /**
     * Inserta los movimientos nuevos y actualiza los que cambiaron (fecha, importe, descripción, contraparte),
     * conservando `category`, `category_source` y `pair_id`. Una descripción o contraparte vacía del banco no borra
     * la que ya hay guardada (la del CSV de Trade Republic). Los que no cambian no se tocan. Los marcados como
     * borrados se respetan. Devuelve cuántos se escribieron.
     */
    suspend fun guardarMovimientos(cuentaId: String, movimientos: List<Movimiento>): Int = db.withTransaction {
        require(movimientos.all { it.cuentaId == cuentaId }) { "Movimientos de otra cuenta" }
        // Si el banco repite un id en la misma descarga, vale el último.
        val porId = movimientos.associateBy { it.id }
        val existentes = porId.keys.chunked(TROZO).flatMap { dao.movimientos(cuentaId, it) }.associateBy { it.id }
        val t = ahora()
        val o = origen()
        val escribir = porId.values.mapNotNull { m ->
            val previo = existentes[m.id]
            if (previo == null) {
                return@mapNotNull MovimientoE(
                    accountId = cuentaId, id = m.id, date = m.fecha.toString(), amountCents = m.importe.centimos,
                    description = m.descripcion, counterparty = m.contraparte, source = OrigenMovimiento.BANCO.id,
                    category = null, categorySource = null, pairId = null, actualizadoEn = t, origen = o,
                )
            }
            if (previo.borrado) return@mapNotNull null
            // Trade Republic llega sin concepto ni contraparte; si el CSV ya los rellenó, el banco no los borra.
            val descripcion = m.descripcion.ifBlank { previo.description }
            val contraparte = m.contraparte?.takeIf { it.isNotBlank() } ?: previo.counterparty
            val igual = previo.date == m.fecha.toString() && previo.amountCents == m.importe.centimos &&
                previo.description == descripcion && previo.counterparty == contraparte &&
                previo.source == OrigenMovimiento.BANCO.id
            if (igual) {
                null
            } else {
                previo.copy(
                    date = m.fecha.toString(), amountCents = m.importe.centimos, description = descripcion,
                    counterparty = contraparte, source = OrigenMovimiento.BANCO.id, actualizadoEn = t, origen = o,
                )
            }
        }
        if (escribir.isNotEmpty()) dao.guardarMovimientos(escribir)
        escribir.size
    }

    suspend fun marcarEstado(cuentaId: String, estado: EstadoCuenta) {
        val previa = dao.cuenta(cuentaId) ?: return
        if (previa.status == estado.id) return
        dao.guardarCuenta(previa.copy(status = estado.id, actualizadoEn = ahora(), origen = origen()))
    }

    /*
     * El alias y el titular los elige una persona y la misma fila la reescribe cada lectura del banco. Por eso llevan
     * su propia hora y su propio móvil (`ajustes_en`, `ajustes_origen`) y la unión entre móviles los toma de quien los
     * cambió más tarde: si el otro móvil lee el banco antes de recibir el cambio, su fila es más reciente pero no
     * devuelve el alias anterior (ver `Union.unir` en core).
     *
     * No tocan `actualizado_en` ni `origen`, que son la hora y el móvil de lo que viene del banco: un cambio de alias
     * hecho con un saldo antiguo no lo hace pasar por reciente. La fila viaja igual, por el sello de los ajustes.
     * Leer y escribir van en una transacción para no pisar una lectura del banco que se guarde a la vez.
     */

    suspend fun cambiarAlias(cuentaId: String, alias: String?) = db.withTransaction {
        val previa = dao.cuenta(cuentaId) ?: return@withTransaction
        val limpio = alias?.trim()?.take(MAX_ALIAS)?.takeIf { it.isNotEmpty() }
        if (previa.alias == limpio) return@withTransaction
        dao.guardarCuenta(previa.copy(alias = limpio, ajustesEn = ahora(), ajustesOrigen = origen()))
    }

    suspend fun cambiarTitular(cuentaId: String, titular: Titular) = db.withTransaction {
        val previa = dao.cuenta(cuentaId) ?: return@withTransaction
        if (previa.owner == titular.id) return@withTransaction
        dao.guardarCuenta(previa.copy(owner = titular.id, ajustesEn = ahora(), ajustesOrigen = origen()))
    }

    suspend fun registrar(inicio: Long, ok: Boolean, nota: String) =
        dao.registrar(EjecucionE(kind = TIPO_EJECUCION, startedAt = inicio, ok = ok, note = nota.take(MAX_NOTA)))

    suspend fun ultimaEjecucionAhora(): EjecucionE? = dao.ultimaEjecucion()

    private fun hoy() = Instant.ofEpochMilli(ahora()).atZone(AppConjunta.MADRID).toLocalDate().toString()

    companion object {
        /** SQLite admite 999 variables por consulta. */
        private const val TROZO = 500
        const val MAX_ALIAS = 40
        private const val MAX_NOTA = 500

        /**
         * Id de la app para una cuenta: sale del `identification_hash`, así los dos móviles dan el mismo id a la misma
         * cuenta aunque cada uno la conectara por su lado.
         */
        fun idDeHash(hash: String): String =
            "cta-" + MessageDigest.getInstance("SHA-256").digest(hash.toByteArray(Charsets.UTF_8))
                .take(10).joinToString("") { "%02x".format(it) }

        /** Trade Republic es de quien lo conecta; el resto (Ibercaja) empieza como conjunta. Se cambia en la pantalla. */
        fun titularPorDefecto(banco: String, persona: Persona): Titular =
            if (banco.contains("Trade Republic", ignoreCase = true)) Titular.de(persona) else Titular.CONJUNTA

        fun cabeceras(cuenta: CuentaE): List<String> = try {
            SesionesBanco.listaDeJson(cuenta.psuHeaders?.let(::JSONArray))
        } catch (e: JSONException) {
            emptyList()
        }
    }
}
