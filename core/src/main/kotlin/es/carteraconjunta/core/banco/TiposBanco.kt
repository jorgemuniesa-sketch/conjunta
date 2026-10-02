package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Un banco (ASPSP) de `GET /aspsps`. */
data class Banco(
    /** Nombre exacto que hay que mandar en `POST /auth`. */
    val nombre: String,
    val pais: String,
    /** `maximum_consent_validity`: lo más que puede durar el permiso. null si no viene. */
    val permisoMaximo: Duration?,
    /** Cabeceras que el banco exige para considerar que el usuario está delante (todas o ninguna). */
    val cabecerasPsuRequeridas: List<String>,
    val beta: Boolean,
    val bic: String?,
)

/** Respuesta de `POST /auth`: a dónde mandar al usuario y el `state` que hay que guardar para comprobar la vuelta. */
data class Autorizacion(val url: String, val state: String, val validoHasta: Instant) {
    override fun toString() = "Autorizacion(oculta)"
}

/** Cuenta de una sesión recién autorizada (`POST /sessions`). */
data class CuentaBanco(
    /** Identificador para pedir saldos y movimientos. Solo vale mientras la sesión esté autorizada. */
    val uid: String?,
    /** Empareja la cuenta entre sesiones: no cambia al reconectar. */
    val hashIdentificacion: String,
    val iban: String?,
    /** Titular según el banco. */
    val nombre: String?,
    /** Descripción de la cuenta que da el banco o puso el usuario. */
    val detalles: String?,
    val producto: String?,
    val moneda: String,
) {
    val ibanUltimos4: String? get() = iban?.filter { it.isLetterOrDigit() }?.takeLast(4)?.takeIf { it.length == 4 }
}

/** Sesión autorizada. El `sessionId` es un secreto: va al almacén cifrado, nunca a Room ni a logs. */
class SesionBanco(
    val sessionId: String,
    val banco: String,
    val pais: String,
    val validaHasta: Instant,
    val cuentas: List<CuentaBanco>,
) {
    override fun toString() = "SesionBanco(banco=$banco, pais=$pais, validaHasta=$validaHasta, cuentas=${cuentas.size})"
}

/** Estados de sesión de la referencia (`SessionStatus`). */
enum class EstadoSesion {
    AUTHORIZED, CANCELLED, CLOSED, EXPIRED, INVALID, PENDING_AUTHORIZATION, RETURNED_FROM_BANK, REVOKED, DESCONOCIDO;

    /** Ya no sirve para leer y hay que volver a conectar el banco. */
    val terminada: Boolean get() = this in setOf(CANCELLED, CLOSED, EXPIRED, INVALID, REVOKED)

    companion object {
        fun deTexto(texto: String) = entries.firstOrNull { it.name == texto } ?: DESCONOCIDO
    }
}

data class InfoSesion(val estado: EstadoSesion, val validaHasta: Instant, val hashesCuentas: Map<String, String>)

/** Saldo elegido de una cuenta (ver [SeleccionSaldo]). */
data class SaldoCuenta(val importe: Dinero, val moneda: String?, val tipo: String, val fecha: LocalDate?)

/** Resultado de leer movimientos paginando. `completa` es false si se cortó por el máximo de páginas. */
data class LecturaTransacciones(val transacciones: List<TransaccionBanco>, val peticiones: Int, val completa: Boolean)

/** Cómo pide Enable Banking los movimientos (`TransactionsFetchStrategy`). */
enum class Estrategia(val id: String) {
    /** Las fechas pedidas. */
    DEFAULT("default"),

    /** Todo lo que el banco dé desde `date_from` (ignora `date_to`). Para el historial completo al conectar. */
    LONGEST("longest"),
}
