package es.carteraconjunta.app.notificaciones

import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.LectorNotificaciones
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Lo guardado de las notificaciones, en memoria: el Keystore de Android no está en las pruebas. */
class SoporteEnMemoria(var texto: String? = null) : SoporteNotificaciones {
    override fun leer(): String? = texto
    override fun escribir(texto: String) {
        this.texto = texto
    }
}

/** Datos inventados de las pruebas del módulo: Ana (p1) y Luis (p2), cada uno con su Trade Republic, y la conjunta. */
internal object DatosNotificaciones {
    const val TR_ANA = "cta-tr-ana"
    const val TR_LUIS = "cta-tr-luis"
    const val CONJUNTA = "cta-conjunta"

    private val MADRID = ZoneId.of("Europe/Madrid")

    fun hora(texto: String): Long = LocalDateTime.parse(texto).atZone(MADRID).toInstant().toEpochMilli()

    fun cuenta(id: String, banco: String, titular: String, actualizadoEn: Long = 1, origen: String = "movil-a") = CuentaE(
        id = id, bank = banco, country = "ES", name = "Cuenta inventada", ibanLast4 = "0000", currency = "EUR", owner = titular,
        connectedBy = if (titular == "p2") "p2" else "p1", alias = null, balanceCents = null, balanceDate = null,
        consentUntil = null, status = "activa", lastSync = null, identificationHash = "hash-$id", psuHeaders = null,
        actualizadoEn = actualizadoEn, origen = origen,
    )

    suspend fun cuentas(db: BaseDatos) {
        db.bancos().guardarCuenta(cuenta(TR_ANA, "Trade Republic", "p1"))
        db.bancos().guardarCuenta(cuenta(TR_LUIS, "Trade Republic", "p2"))
        db.bancos().guardarCuenta(cuenta(CONJUNTA, "Ibercaja Banco", "conjunta"))
    }

    /** Un movimiento como lo da Trade Republic: sin texto. */
    fun sinTexto(cuenta: String, id: String, fecha: String, centimos: Long) =
        Movimiento(cuenta, id, LocalDate.parse(fecha), Dinero(centimos), "", null, OrigenMovimiento.BANCO, null, null, null)

    fun leida(titulo: String?, texto: String, fuente: FuenteNotificacion = FuenteNotificacion.TRADE_REPUBLIC) =
        LectorNotificaciones.leer(fuente, titulo, texto)
}
