package es.carteraconjunta.core.notificaciones

import es.carteraconjunta.core.notificaciones.EmparejarNotificaciones.Libre
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class EmparejarNotificacionesTest {

    private val madrid = ZoneId.of("Europe/Madrid")

    private fun hora(texto: String): Long = LocalDateTime.parse(texto).atZone(madrid).toInstant().toEpochMilli()

    private fun capturada(id: String, cuando: String, tipo: TipoNotificacion, centimos: Long, moneda: String = "EUR") =
        Capturada(id, "clave-$id", hora(cuando), FuenteNotificacion.TRADE_REPUBLIC.id, tipo.id, centimos, moneda, "Comercio $id")

    private fun libre(id: String, fecha: String, centimos: Long, cuenta: String = TR) = Libre(cuenta, id, LocalDate.parse(fecha), centimos)

    private fun parejas(capturadas: List<Capturada>, libres: List<Libre>): Map<String, String> {
        val una = EmparejarNotificaciones.emparejar(capturadas, libres).associate { it.capturada.id to it.movimiento.id }
        // No depende del orden de las listas.
        assertEquals(una, EmparejarNotificaciones.emparejar(capturadas.reversed(), libres.reversed()).associate { it.capturada.id to it.movimiento.id })
        return una
    }

    @Test
    fun mismoImporteDelDiaDeLaNotificacionACincoDiasDespues() {
        val pago = capturada("n1", "2026-10-10T13:42", TipoNotificacion.PAGO, 1_250)
        assertEquals(mapOf("n1" to "m"), parejas(listOf(pago), listOf(libre("m", "2026-10-10", -1_250))))
        assertEquals(mapOf("n1" to "m"), parejas(listOf(pago), listOf(libre("m", "2026-10-15", -1_250))))
        // El día anterior (avisado a mediodía, no de madrugada), más de cinco días después, otro importe u otro signo: no.
        assertEquals(emptyMap<String, String>(), parejas(listOf(pago), listOf(libre("m", "2026-10-09", -1_250))))
        assertEquals(emptyMap<String, String>(), parejas(listOf(pago), listOf(libre("m", "2026-10-08", -1_250))))
        assertEquals(emptyMap<String, String>(), parejas(listOf(pago), listOf(libre("m", "2026-10-16", -1_250))))
        assertEquals(emptyMap<String, String>(), parejas(listOf(pago), listOf(libre("m", "2026-10-11", -1_251))))
        assertEquals(emptyMap<String, String>(), parejas(listOf(pago), listOf(libre("m", "2026-10-11", 1_250))))
    }

    @Test
    fun unPagoDeMedianocheVaAlMovimientoDelDiaAnterior() {
        // Caso del arreglo: un pago a las 23:59 del 10 avisado a las 00:00 del 11 (o uno de las 00:30 del 11 en Madrid, que
        // el banco apunta el 10 por la hora UTC). Antes se buscaba desde el 11 y se quedaba sin concepto.
        val pago = capturada("n1", "2026-10-11T00:00", TipoNotificacion.PAGO, 1_250)
        assertEquals(mapOf("n1" to "m"), parejas(listOf(pago), listOf(libre("m", "2026-10-10", -1_250))))
        val madrugada = capturada("n1", "2026-10-11T00:30", TipoNotificacion.PAGO, 1_250)
        assertEquals(mapOf("n1" to "m"), parejas(listOf(madrugada), listOf(libre("m", "2026-10-10", -1_250))))
        // El día es el de Madrid: el 9 ya queda fuera.
        assertEquals(emptyMap<String, String>(), parejas(listOf(madrugada), listOf(libre("m", "2026-10-09", -1_250))))
        // Hasta las 2:00 de Madrid; desde entonces, solo desde el mismo día.
        val tarde = capturada("n1", "2026-10-11T01:59", TipoNotificacion.PAGO, 1_250)
        assertEquals(mapOf("n1" to "m"), parejas(listOf(tarde), listOf(libre("m", "2026-10-10", -1_250))))
        val dos = capturada("n1", "2026-10-11T02:00", TipoNotificacion.PAGO, 1_250)
        assertEquals(emptyMap<String, String>(), parejas(listOf(dos), listOf(libre("m", "2026-10-10", -1_250))))
    }

    /**
     * Dos cafés iguales, el lunes y el martes, y solo el del martes avisado (el lunes el móvil estaba apagado): el aviso
     * del martes por la mañana no se queda con el movimiento del lunes, que también llega sin concepto de Trade
     * Republic, sino que espera al suyo.
     */
    @Test
    fun unAvisoDeDiaNoSeQuedaConElMovimientoIgualDelDiaAnterior() {
        val cafe = capturada("n1", "2026-10-13T10:00", TipoNotificacion.PAGO, 150)
        assertEquals(emptyMap<String, String>(), parejas(listOf(cafe), listOf(libre("lunes", "2026-10-12", -150))))
        assertEquals(
            mapOf("n1" to "martes"),
            parejas(listOf(cafe), listOf(libre("lunes", "2026-10-12", -150), libre("martes", "2026-10-14", -150))),
        )
    }

    @Test
    fun aIgualDistanciaGanaElDeDespues() {
        // De madrugada, cuando también cuenta el día anterior.
        val pago = capturada("n1", "2026-10-10T01:00", TipoNotificacion.PAGO, 1_250)
        val libres = listOf(libre("antes", "2026-10-09", -1_250), libre("despues", "2026-10-11", -1_250))
        assertEquals(mapOf("n1" to "despues"), parejas(listOf(pago), libres))
        // El del mismo día, antes que los dos.
        assertEquals(mapOf("n1" to "mismo"), parejas(listOf(pago), libres + libre("mismo", "2026-10-10", -1_250)))
    }

    @Test
    fun conVariosCandidatosElMasCercanoEnFecha() {
        val pago = capturada("n1", "2026-10-10T13:42", TipoNotificacion.PAGO, 1_250)
        val libres = listOf(libre("lejos", "2026-10-14", -1_250), libre("cerca", "2026-10-11", -1_250), libre("medio", "2026-10-12", -1_250))
        assertEquals(mapOf("n1" to "cerca"), parejas(listOf(pago), libres))
    }

    @Test
    fun importesIgualesElMismoDiaUnoACadaUnoYEnOrden() {
        val manana = capturada("cafe-manana", "2026-10-10T09:05", TipoNotificacion.PAGO, 250)
        val tarde = capturada("cafe-tarde", "2026-10-10T17:30", TipoNotificacion.PAGO, 250)
        val libres = listOf(libre("m-11", "2026-10-11", -250), libre("m-12", "2026-10-12", -250))
        assertEquals(mapOf("cafe-manana" to "m-11", "cafe-tarde" to "m-12"), parejas(listOf(tarde, manana), libres))

        // Con un solo movimiento, se lo lleva la primera; la otra espera al suyo.
        assertEquals(mapOf("cafe-manana" to "m-11"), parejas(listOf(tarde, manana), listOf(libre("m-11", "2026-10-11", -250))))

        // Los dos movimientos el mismo día: uno a cada una, siempre el mismo.
        val mismoDia = listOf(libre("b", "2026-10-10", -250), libre("a", "2026-10-10", -250))
        assertEquals(mapOf("cafe-manana" to "a", "cafe-tarde" to "b"), parejas(listOf(manana, tarde), mismoDia))
    }

    @Test
    fun devolucionesIngresosYPlanesConSuSigno() {
        val devolucion = capturada("dev", "2026-10-10T10:00", TipoNotificacion.DEVOLUCION, 1_999)
        val plan = capturada("plan", "2026-10-06T08:00", TipoNotificacion.PLAN, 2_500)
        val ingreso = capturada("ing", "2026-10-07T08:00", TipoNotificacion.INGRESO, 10_000)
        val libres = listOf(
            libre("salida-1999", "2026-10-11", -1_999),
            libre("entrada-1999", "2026-10-12", 1_999),
            libre("plan-ma", "2026-10-07", -2_500),
            libre("entrada-100", "2026-10-07", 10_000),
        )
        assertEquals(
            mapOf("dev" to "entrada-1999", "plan" to "plan-ma", "ing" to "entrada-100"),
            parejas(listOf(devolucion, plan, ingreso), libres),
        )
    }

    @Test
    fun unaOrdenPruebaConElEuroDeComisionSiNoEstaElExacto() {
        val compra = capturada("compra", "2026-10-08T15:00", TipoNotificacion.COMPRA, 31_560)
        assertEquals(mapOf("compra" to "con-comision"), parejas(listOf(compra), listOf(libre("con-comision", "2026-10-09", -31_660))))
        // El exacto gana aunque esté más lejos.
        assertEquals(
            mapOf("compra" to "exacto"),
            parejas(listOf(compra), listOf(libre("con-comision", "2026-10-08", -31_660), libre("exacto", "2026-10-10", -31_560))),
        )
        val venta = capturada("venta", "2026-10-08T15:00", TipoNotificacion.VENTA, 76_860)
        assertEquals(mapOf("venta" to "neto"), parejas(listOf(venta), listOf(libre("neto", "2026-10-09", 76_760))))
        // Un pago no prueba con comisión.
        val pago = capturada("pago", "2026-10-08T15:00", TipoNotificacion.PAGO, 1_000)
        assertEquals(emptyMap<String, String>(), parejas(listOf(pago), listOf(libre("m", "2026-10-09", -1_100))))
    }

    @Test
    fun otraMonedaYElSavebackNoSeEmparejan() {
        val dolares = capturada("usd", "2026-10-10T13:42", TipoNotificacion.PAGO, 2_000, moneda = "USD")
        val saveback = capturada("sb", "2026-10-10T13:42", TipoNotificacion.SAVEBACK, 123)
        val libres = listOf(libre("m", "2026-10-11", -2_000), libre("s", "2026-10-11", -123), libre("s2", "2026-10-11", 123))
        assertEquals(emptyMap<String, String>(), parejas(listOf(dolares, saveback), libres))
    }

    @Test
    fun cadaMovimientoRecibeUnaSolaNotificacionAunqueSeRepitaEnDosCuentas() {
        val pago = capturada("n1", "2026-10-10T13:42", TipoNotificacion.PAGO, 1_250)
        val otraIgual = capturada("n2", "2026-10-10T13:43", TipoNotificacion.PAGO, 1_250)
        val libres = listOf(libre("m", "2026-10-11", -1_250), libre("m", "2026-10-11", -1_250))
        assertEquals(mapOf("n1" to "m"), parejas(listOf(pago, otraIgual), libres))
    }

    // ---- Poner una a mano (mejoras de octubre) ----

    @Test
    fun aManoValenLasDelImporteADosSemanasLaMasCercanaPrimero() {
        val m = libre("m", "2026-10-10", -1_250)
        val cerca = capturada("cerca", "2026-10-03T10:00", TipoNotificacion.PAGO, 1_250)
        val lejos = capturada("lejos", "2026-10-22T10:00", TipoNotificacion.PAGO, 1_250)
        val fuera = capturada("fuera", "2026-10-25T10:00", TipoNotificacion.PAGO, 1_250)
        val otroImporte = capturada("otro", "2026-10-10T10:00", TipoNotificacion.PAGO, 1_251)
        val entra = capturada("entra", "2026-10-10T10:00", TipoNotificacion.INGRESO, 1_250)
        // Ni el aviso de una semana antes del movimiento ni el de doce días después se emparejarían solos: a mano, sí.
        assertEquals(listOf("cerca", "lejos"), EmparejarNotificaciones.candidatas(listOf(lejos, fuera, otroImporte, entra, cerca), m).map { it.id })
        assertEquals(listOf("cerca"), EmparejarNotificaciones.candidatas(listOf(lejos, cerca), m, cuantas = 1).map { it.id })
    }

    @Test
    fun aManoUnaCompraDeValoresTambienConElEuroDeComision() {
        val compra = capturada("c", "2026-10-10T10:00", TipoNotificacion.COMPRA, 10_000)
        val exacta = capturada("e", "2026-10-12T10:00", TipoNotificacion.PAGO, 10_100)
        val conComision = libre("m", "2026-10-10", -10_100)
        // Primero la del importe exacto, aunque esté más lejos.
        assertEquals(listOf("e", "c"), EmparejarNotificaciones.candidatas(listOf(compra, exacta), conComision).map { it.id })
    }

    private companion object {
        const val TR = "cta-tr-ana"
    }
}
