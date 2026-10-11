package es.carteraconjunta.core.notificaciones

import es.carteraconjunta.core.Dinero
import java.math.BigDecimal

/*
 * Lo que la app saca de una notificación de Trade Republic o de Google Wallet (ver *Notificaciones de Trade Republic*
 * en docs/PLAN.md). Trade Republic no da por Enable Banking ningún texto de sus movimientos: la notificación que manda
 * al móvil al pagar, al ejecutarse un plan o al recibir dinero es lo único que dice el comercio.
 */

/** La app que mandó la notificación. [id] se guarda y viaja: no cambia nunca. */
enum class FuenteNotificacion(val id: String, val paquetes: Set<String>) {
    TRADE_REPUBLIC("tr", setOf("de.traderepublic.app")),
    GOOGLE_WALLET("wallet", setOf("com.google.android.apps.walletnfcrel"));

    companion object {
        /** La fuente de un paquete de Android; null si no es una de las que se leen (y entonces no se lee nada). */
        fun dePaquete(paquete: String?): FuenteNotificacion? = entries.firstOrNull { paquete in it.paquetes }

        fun deId(id: String?): FuenteNotificacion? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Qué dice la notificación que ha pasado. [signo] es el del movimiento que deja en la cuenta de efectivo: -1 si sale
 * dinero, 1 si entra y 0 si no mueve dinero de la cuenta (el Saveback lo pone Trade Republic). [id] se guarda y viaja.
 */
enum class TipoNotificacion(val id: String, val signo: Int) {
    PAGO("pago", -1),
    DEVOLUCION("devolucion", 1),
    RETIRADA("retirada", -1),
    INGRESO("ingreso", 1),
    ENVIO("envio", -1),
    PLAN("plan", -1),
    COMPRA("compra", -1),
    VENTA("venta", 1),
    REDONDEO("redondeo", -1),
    INTERESES("intereses", 1),
    DIVIDENDO("dividendo", 1),
    SAVEBACK("saveback", 0);

    /** Si deja un movimiento en la cuenta con el que emparejarla. */
    val mueveDinero: Boolean get() = signo != 0

    companion object {
        fun deId(id: String?): TipoNotificacion? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Lo entendido de una notificación: lo justo para ponerle concepto al movimiento, nunca su texto.
 *
 * @param importe lo que se movió, sin signo (el signo sale de [tipo]).
 * @param moneda código ISO 4217 (`EUR`, `USD`…).
 * @param comercio el comercio, quien manda o recibe el dinero, o el nombre del ETF; null si no lo dice.
 * @param isin el ISIN de un plan, una compra o una venta, si lo dice.
 * @param participaciones y [precio]: los de una orden, si los dice.
 */
data class NotificacionLeida(
    val fuente: FuenteNotificacion,
    val tipo: TipoNotificacion,
    val importe: Dinero,
    val moneda: String,
    val comercio: String?,
    val isin: String? = null,
    val participaciones: BigDecimal? = null,
    val precio: BigDecimal? = null,
)

/** Lo que sale de leer una notificación de una app que se lee. */
sealed interface Lectura {
    /** Se entiende: se guarda y se empareja con su movimiento. */
    data class Entendida(val leida: NotificacionLeida) : Lectura

    /**
     * Habla de dinero (trae un importe) pero no se sabe de qué: se guarda con su texto, solo en el móvil, para que el
     * dueño pueda pasar el formato y se añada una regla.
     */
    data class SinEntender(val texto: String) : Lectura

    /** No es de dinero (un aviso de precio, una noticia, un pago rechazado…): no se guarda nada. */
    data object Ignorada : Lectura
}
