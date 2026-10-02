package es.carteraconjunta.core.sincronizacion

/**
 * La hora con la que este móvil sella sus cambios (`actualizado_en`). Es la del reloj del móvil, con dos correcciones
 * para que la unión entre los dos móviles no pierda nada:
 *
 * - No se repite ni retrocede. Si el reloj del móvil se atrasa (lo corrige la red, o alguien lo cambia a mano), los
 *   cambios siguen saliendo con horas crecientes: uno nuevo nunca pierde ante uno anterior de este mismo móvil ni se
 *   queda por debajo de lo que el otro ya ha recibido.
 * - No queda por debajo de lo último que llegó del otro móvil ([visto]). Si su reloj va unos minutos adelantado, lo
 *   que se cambie aquí después de recibir lo suyo gana igual.
 *
 * Es la regla de [Union.siguienteActualizadoEn] con memoria. Lo recordado solo cuenta si no se aleja del reloj más de
 * [MAXIMO_ADELANTO_MS]: una hora disparatada (un reloj que estuvo un rato en otro año) no se arrastra para siempre.
 *
 * [recordado] es lo que se guardó la última vez y [recordar] lo guarda. Se guarda por tramos de [RESERVA_MS], no en
 * cada llamada.
 */
class RelojDeCambios(
    private val reloj: () -> Long,
    recordado: Long,
    private val recordar: (Long) -> Unit,
) {
    private var ultimo = recordado
    private var reservado = recordado

    /** La hora para sellar un cambio hecho ahora. Cada llamada da un valor mayor que la anterior. */
    @Synchronized
    fun ahora(): Long {
        val real = reloj()
        val valor = if (ultimo >= real && ultimo - real <= MAXIMO_ADELANTO_MS) ultimo + 1 else real
        ultimo = valor
        reservar()
        return valor
    }

    /** Ha llegado del otro móvil un cambio sellado en [actualizadoEn]: los de aquí saldrán por encima. */
    @Synchronized
    fun visto(actualizadoEn: Long) {
        if (actualizadoEn > ultimo && actualizadoEn - reloj() <= MAXIMO_ADELANTO_MS) {
            ultimo = actualizadoEn
            reservar()
        }
    }

    private fun reservar() {
        if (ultimo in (reservado - RESERVA_MS + 1)..reservado) return
        reservado = ultimo + RESERVA_MS
        try {
            recordar(reservado)
        } catch (e: Exception) {
            // Si no se puede guardar, el reloj sigue valiendo mientras viva el proceso.
        }
    }

    companion object {
        /** Lo más que lo recordado puede ir por delante del reloj del móvil para tenerlo en cuenta. */
        const val MAXIMO_ADELANTO_MS = 24 * 60 * 60_000L

        /** Tramo que se guarda de una vez. Tras reiniciar la app, la hora puede ir como mucho esto por delante. */
        const val RESERVA_MS = 5_000L
    }
}
