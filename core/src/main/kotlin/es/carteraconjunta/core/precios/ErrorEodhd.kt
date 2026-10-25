package es.carteraconjunta.core.precios

/**
 * Errores del cliente de EODHD. Los mensajes están en español, se pueden enseñar al usuario y nunca
 * llevan la clave ni la URL de la petición; por eso tampoco se encadena la excepción original.
 */
sealed class ErrorEodhd(mensaje: String) : Exception(mensaje) {

    /** Si es true, no tiene sentido seguir con los demás fondos en esta pasada. */
    abstract val detieneLaPasada: Boolean

    /** HTTP 401: falta la clave o no es válida. Hay que cambiarla en Ajustes. */
    class TokenInvalido : ErrorEodhd("La clave de EODHD no es válida. Hay que revisarla en Ajustes → Precios.") {
        override val detieneLaPasada = true
    }

    /** HTTP 402 (llamadas del día agotadas) o 429 (demasiadas por minuto). Se reintenta otro día. */
    class LimiteSuperado(val codigoHttp: Int) :
        ErrorEodhd("Se ha alcanzado el límite de llamadas de EODHD. Se reintentará más tarde.") {
        override val detieneLaPasada = true
    }

    /** HTTP 404 o ticker vacío o con caracteres no válidos. */
    class FondoNoEncontrado(val ticker: String) :
        ErrorEodhd("EODHD no encuentra el fondo $ticker en Xetra. Revisad su ticker.") {
        override val detieneLaPasada = false
    }

    /** HTTP 403: la clave es válida pero el plan de EODHD no da acceso a ese fondo. */
    class SinAcceso(val ticker: String) :
        ErrorEodhd("La clave de EODHD no da acceso al fondo $ticker.") {
        override val detieneLaPasada = false
    }

    /** Sin conexión, tiempo agotado o error 5xx de EODHD. Se reintenta en la siguiente pasada. */
    class ErrorRed(detalle: String) : ErrorEodhd("No se pudo hablar con EODHD ($detalle).") {
        override val detieneLaPasada = true
    }

    /** Código HTTP inesperado o respuesta que no es la lista de precios esperada. */
    class RespuestaInvalida(detalle: String) : ErrorEodhd("Respuesta inesperada de EODHD ($detalle).") {
        override val detieneLaPasada = false
    }
}
