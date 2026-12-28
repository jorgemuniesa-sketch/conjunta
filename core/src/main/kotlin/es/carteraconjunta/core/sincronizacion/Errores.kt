package es.carteraconjunta.core.sincronizacion

/**
 * Errores del emparejamiento y de la sincronización.
 *
 * Los textos son fijos y nunca llevan datos recibidos, claves ni la causa original: una excepción de JSON o de
 * cifrado podría citar parte de un mensaje descifrado, y ahí viajan secretos. Por eso ninguno lleva `cause`.
 */
sealed class ErrorSincronizacion(mensaje: String) : Exception(mensaje) {

    /** El otro móvil no está emparejado con este (o este no lo está con él). */
    class OtroMovilDesconocido : ErrorSincronizacion("El otro móvil no está emparejado con este")

    /** El otro lado no ha demostrado tener la clave de emparejamiento, o la confirmación no cuadra. */
    class AutenticacionFallida : ErrorSincronizacion("El otro móvil no ha podido demostrar que está emparejado")

    /** Un mensaje alterado, repetido, fuera de orden o con un compromiso que no coincide. */
    class MensajeManipulado(detalle: String) : ErrorSincronizacion("Mensaje manipulado: $detalle")

    /**
     * Los dos móviles hablan versiones distintas del protocolo o de la base de datos: hay que instalar la misma APK en
     * los dos. [appOtro] es el nombre de la versión de la app del otro móvil, si lo ha dicho (una app anterior a la
     * versión 10 de la base de datos no lo dice). No va en el mensaje.
     */
    class VersionDistinta(val local: Int, val remota: Int, val appOtro: String? = null) :
        ErrorSincronizacion("Versión de protocolo distinta: este móvil usa la $local y el otro la $remota")

    class MensajeDemasiadoGrande(val bytes: Long, val maximo: Int) :
        ErrorSincronizacion("Mensaje de $bytes bytes, el máximo es $maximo")

    /** Un mensaje bien cifrado pero que no sigue el protocolo: tipo inesperado, campos que faltan o recuentos que no cuadran. */
    class ProtocoloInvalido(detalle: String) : ErrorSincronizacion("Protocolo no válido: $detalle")

    /**
     * Los cambios vienen con horas de más de un día en el futuro: la hora de uno de los dos móviles está mal. Ganarían para
     * siempre, así que no se guarda nada y la marca no avanza. Lo lanza quien los recibe y, avisado por él, también el otro:
     * los dos dicen que es la hora y no que se ha cortado la conexión.
     */
    class RelojMalPuesto : ErrorSincronizacion("La hora de uno de los dos móviles está mal: poned la hora automática en los dos")

    /** Una de las dos personas canceló el emparejamiento o dijo que los códigos no coinciden. */
    class Cancelado : ErrorSincronizacion("Emparejamiento cancelado")
}
