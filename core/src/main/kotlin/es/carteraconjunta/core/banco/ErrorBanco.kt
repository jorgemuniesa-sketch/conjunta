package es.carteraconjunta.core.banco

/**
 * Errores de Enable Banking. Los mensajes solo llevan texto fijo, el código de error de la API
 * (`ErrorCode` de la referencia) y el estado HTTP: nunca el JWT, la clave, el `session_id`,
 * identificadores de cuenta ni el cuerpo de la respuesta, porque pueden acabar en pantalla.
 * Tampoco se encadena la causa original, cuyo mensaje podría llevar la URL.
 */
sealed class ErrorBanco(mensaje: String) : Exception(mensaje) {
    /** Código `error` de la respuesta (por ejemplo `EXPIRED_SESSION`), si vino. */
    abstract val codigo: String?

    /** La sesión ya no vale: caducada, revocada, cerrada o desconocida. Hay que volver a conectar el banco. */
    class SesionCaducada(override val codigo: String?, val estadoHttp: Int) :
        ErrorBanco("El permiso del banco ha caducado o se ha revocado (${codigo ?: "HTTP $estadoHttp"}); hay que volver a conectarlo")

    /** El banco no deja más lecturas por ahora (`ASPSP_RATE_LIMIT_EXCEEDED`). Se reintenta en la pasada siguiente. */
    class LimiteBanco(override val codigo: String?) :
        ErrorBanco("El banco no permite más lecturas por ahora; se reintentará más tarde")

    /** La clave o el ID de la aplicación no valen, o la aplicación no tiene permiso para lo pedido. */
    class AplicacionNoValida(override val codigo: String?, val estadoHttp: Int) :
        ErrorBanco("Enable Banking rechaza la clave o la aplicación (${codigo ?: "HTTP $estadoHttp"}); hay que revisar la clave en Ajustes")

    /** Sin conexión, tiempo agotado o conexión cortada. */
    class ErrorRed(tipo: String) : ErrorBanco("No se pudo conectar con Enable Banking ($tipo)") {
        override val codigo: String? = null
    }

    /** Cualquier otro error de la API (del banco, parámetros, código de autorización caducado...). */
    class ErrorApi(override val codigo: String?, val estadoHttp: Int) :
        ErrorBanco("Error de Enable Banking (${codigo ?: "sin código"}, HTTP $estadoHttp)")

    /** La respuesta no tiene el formato esperado. */
    class RespuestaNoValida(que: String) : ErrorBanco("Respuesta de Enable Banking no válida: $que") {
        override val codigo: String? = null
    }

    companion object {
        private val SESION = setOf(
            "EXPIRED_SESSION", "REVOKED_SESSION", "CLOSED_SESSION", "SESSION_DOES_NOT_EXIST",
            // El `uid` de una cuenta solo vale mientras su sesión está autorizada.
            "ACCOUNT_DOES_NOT_EXIST",
            // El banco exige que el usuario entre otra vez: en la app es lo mismo que reconectar.
            "ASPSP_PSU_ACTION_REQUIRED",
        )
        private val APLICACION = setOf(
            "UNAUTHORIZED_ACCESS", "AUTHORIZATION_NOT_PROVIDED", "ACCESS_DENIED", "UNAUTHORIZED_IP",
            "NO_ACCOUNTS_ADDED", "REDIRECT_URI_NOT_ALLOWED",
        )

        /**
         * La FAQ de Enable Banking pide decidir por el código y no por el estado HTTP (un 401 puede ser
         * sesión caducada o clave mala). El estado solo se usa cuando la respuesta no trae código.
         */
        fun deRespuesta(estadoHttp: Int, codigo: String?): ErrorBanco = when {
            codigo == "ASPSP_RATE_LIMIT_EXCEEDED" -> LimiteBanco(codigo)
            codigo in SESION -> SesionCaducada(codigo, estadoHttp)
            codigo in APLICACION -> AplicacionNoValida(codigo, estadoHttp)
            codigo != null -> ErrorApi(codigo, estadoHttp)
            estadoHttp == 429 -> LimiteBanco(null)
            estadoHttp == 401 || estadoHttp == 403 -> AplicacionNoValida(null, estadoHttp)
            else -> ErrorApi(null, estadoHttp)
        }
    }
}
