package es.carteraconjunta.core.banco

import es.carteraconjunta.core.modelo.Movimiento
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Fachada para la app: lee saldo y movimientos de una cuenta y los devuelve ya normalizados.
 * Lanza [ErrorBanco]: [ErrorBanco.SesionCaducada] marca la cuenta y avisa para reconectar;
 * [ErrorBanco.LimiteBanco] se reintenta en la pasada siguiente.
 */
class LectorCuenta(
    private val cliente: ClienteEnableBanking,
    private val reloj: Clock = Clock.systemUTC(),
) {
    data class Lectura(
        val saldo: SaldoCuenta?,
        val movimientos: List<Movimiento>,
        /** Peticiones a Enable Banking que costó la lectura. */
        val peticiones: Int,
        /** false si se cortó la paginación por el máximo de páginas. */
        val completa: Boolean,
    )

    /**
     * Saldo y movimientos contabilizados de los últimos [dias] días (10 en la lectura diaria, según el plan).
     * Enable Banking interpreta las fechas en UTC, así que el día de hoy se calcula en UTC.
     *
     * [presencia] solo se pasa cuando el usuario está delante (al abrir la app o tocar *Actualizar*): así la
     * lectura no gasta el cupo de lecturas de fondo del banco. Si el banco rechaza las cabeceras, se repite
     * una vez como lectura de fondo.
     */
    fun leer(
        cuentaId: String,
        uid: String,
        dias: Int = 10,
        moneda: String? = null,
        presencia: CabecerasPsu? = null,
        cabecerasRequeridas: List<String> = emptyList(),
        maxPaginas: Int = ClienteEnableBanking.MAX_PAGINAS,
    ): Lectura {
        require(dias >= 1) { "Hay que leer al menos un día" }
        val hoy = LocalDate.now(reloj.withZone(ZoneOffset.UTC))
        return leerCon(cuentaId, uid, moneda, presencia, cabecerasRequeridas) { psu ->
            cliente.transacciones(uid, hoy.minusDays(dias.toLong()), hoy, psu, Estrategia.DEFAULT, maxPaginas)
        }
    }

    /**
     * Historial completo al conectar (estrategia `longest`). Solo está disponible la primera hora tras autorizar;
     * después muchos bancos limitan a 90 días.
     */
    fun leerHistorial(
        cuentaId: String,
        uid: String,
        moneda: String? = null,
        presencia: CabecerasPsu? = null,
        cabecerasRequeridas: List<String> = emptyList(),
        maxPaginas: Int = ClienteEnableBanking.MAX_PAGINAS,
    ): Lectura = leerCon(cuentaId, uid, moneda, presencia, cabecerasRequeridas) { psu ->
        cliente.transacciones(uid, null, null, psu, Estrategia.LONGEST, maxPaginas)
    }

    private fun leerCon(
        cuentaId: String,
        uid: String,
        moneda: String?,
        presencia: CabecerasPsu?,
        requeridas: List<String>,
        transacciones: (Map<String, String>) -> LecturaTransacciones,
    ): Lectura {
        val antes = cliente.peticiones
        var psu = presencia?.paraBanco(requeridas).orEmpty()
        val saldo = try {
            cliente.saldo(uid, moneda, psu)
        } catch (e: ErrorBanco.ErrorApi) {
            if (psu.isEmpty() || e.codigo !in CABECERAS_RECHAZADAS) throw e
            psu = emptyMap()
            cliente.saldo(uid, moneda, psu)
        }
        val lectura = transacciones(psu)
        return Lectura(
            saldo = saldo,
            movimientos = NormalizarMovimientos.normalizar(cuentaId, lectura.transacciones),
            peticiones = cliente.peticiones - antes,
            completa = lectura.completa,
        )
    }

    private companion object {
        val CABECERAS_RECHAZADAS = setOf("PSU_HEADER_NOT_PROVIDED", "PSU_HEADER_INVALID")
    }
}
