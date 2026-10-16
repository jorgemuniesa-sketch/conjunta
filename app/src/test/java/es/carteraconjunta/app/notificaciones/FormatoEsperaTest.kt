package es.carteraconjunta.app.notificaciones

import es.carteraconjunta.core.notificaciones.Capturada
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.TipoNotificacion
import org.junit.Assert.assertEquals
import org.junit.Test

/** Lo que se ve en Ajustes de cada notificación que espera su movimiento. */
class FormatoEsperaTest {

    private fun capturada(tipo: TipoNotificacion, centimos: Long, moneda: String = "EUR", comercio: String? = "Comercio Inventado") =
        Capturada("id", "clave", 0L, FuenteNotificacion.TRADE_REPUBLIC.id, tipo.id, centimos, moneda, comercio)

    @Test
    fun dicePorQueConceptoYConQueImporte() {
        assertEquals("Pago con tarjeta · Comercio Inventado · -21,78\u00A0€", FormatoNotificaciones.espera(capturada(TipoNotificacion.PAGO, 2_178)))
        assertEquals("Devolución · Comercio Inventado · +5,00\u00A0€", FormatoNotificaciones.espera(capturada(TipoNotificacion.DEVOLUCION, 500)))
    }

    @Test
    fun enOtraMonedaLlevaSuCodigo() {
        assertEquals("Pago con tarjeta · Comercio Inventado · -25,00\u00A0USD", FormatoNotificaciones.espera(capturada(TipoNotificacion.PAGO, 2_500, "USD")))
    }
}
