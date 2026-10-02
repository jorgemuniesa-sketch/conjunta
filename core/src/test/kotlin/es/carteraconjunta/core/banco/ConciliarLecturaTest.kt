package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.banco.ConciliarLectura.Guardado
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ConciliarLecturaTest {

    private fun d(texto: String) = LocalDate.parse(texto)

    private val desde = d("2026-09-22")
    private val hasta = d("2026-10-02")

    /** Ventana de una lectura diaria del 2 de octubre: se pidió desde el 22 de septiembre y llegó algo de todos los días. */
    private val ventana = ConciliarLectura.ventana(desde, hasta, completa = true, fechasLeidas = listOf(d("2026-09-23"), hasta))!!

    private fun leido(fecha: String, centimos: Long, descripcion: String = "COMPRA", contraparte: String? = "TIENDA INVENTADA", n: Int = 1) =
        Movimiento(
            "cuenta-1", NormalizarMovimientos.idPorHash(d(fecha), Dinero(centimos), descripcion, contraparte, n), d(fecha),
            Dinero(centimos), descripcion, contraparte, OrigenMovimiento.BANCO, null, null, null,
        )

    private fun Movimiento.guardado(descripcion: String = this.descripcion, contraparte: String? = this.contraparte) =
        Guardado(id, fecha, importe, descripcion, contraparte)

    private fun descarga(nombre: String): List<Movimiento> = NormalizarMovimientos.normalizar(
        "cuenta-1",
        ClienteEnableBanking.JSON.decodeFromString(TransaccionesJson.serializer(), Utiles.recurso(nombre)).transactions,
    )

    /** Como la app: son nuevos los que llegan y no estaban guardados. */
    private fun conciliar(guardados: List<Guardado>, leidos: List<Movimiento>) =
        ConciliarLectura.conciliar(guardados, leidos, leidos.map { it.id }.toSet() - guardados.map { it.id }.toSet(), ventana)

    @Test
    fun `la ventana deja fuera los primeros dias y solo existe si la lectura fue completa y trajo algo`() {
        assertEquals(VentanaBajas(d("2026-09-25"), d("2026-10-02")), ventana)
        assertTrue(d("2026-09-25") in ventana && d("2026-10-02") in ventana)
        assertTrue(d("2026-09-24") !in ventana && d("2026-10-03") !in ventana)
        val leidas = listOf(d("2026-09-30"), d("2026-09-23"))
        assertNull(ConciliarLectura.ventana(desde, hasta, completa = false, fechasLeidas = leidas))
        assertNull(ConciliarLectura.ventana(desde, hasta, completa = true, fechasLeidas = emptyList()))
        // El historial no tiene fechas.
        assertNull(ConciliarLectura.ventana(null, null, completa = true, fechasLeidas = leidas))
        // Una ventana más corta que el margen no da bajas.
        assertNull(ConciliarLectura.ventana(d("2026-10-01"), hasta, completa = true, fechasLeidas = listOf(hasta)))
    }

    @Test
    fun `si el banco da menos dias de los pedidos, lo anterior a lo que devuelve no se toca`() {
        // Se pidieron 60 días y lo más antiguo que llega es del 20 de septiembre: la ventana no empieza en agosto.
        val recuperacion = ConciliarLectura.ventana(d("2026-08-03"), hasta, completa = true, fechasLeidas = listOf(d("2026-09-20"), hasta))
        assertEquals(VentanaBajas(d("2026-09-15"), hasta), recuperacion)
        // Con movimientos de toda la ventana manda el margen del principio.
        val entera = ConciliarLectura.ventana(d("2026-08-03"), hasta, completa = true, fechasLeidas = listOf(d("2026-08-03"), hasta))
        assertEquals(VentanaBajas(d("2026-08-06"), hasta), entera)
        // Un banco que devuelve también movimientos anteriores a lo pedido no adelanta la ventana.
        val deMas = ConciliarLectura.ventana(desde, hasta, completa = true, fechasLeidas = listOf(d("2026-07-01"), hasta))
        assertEquals(ventana, deMas)
    }

    @Test
    fun `si el banco corrige la fecha de un movimiento sin referencia, el viejo se da de baja y el nuevo lo hereda`() {
        val antes = descarga("movimientos_fecha_antes.json")
        val despues = descarga("movimientos_fecha_despues.json")
        val viejo = antes.single { it.importe == Dinero(-2340) }
        val nuevo = despues.single { it.importe == Dinero(-2340) }
        assertEquals(d("2026-09-29"), viejo.fecha)
        assertEquals(d("2026-09-30"), nuevo.fecha)
        assertTrue(viejo.id != nuevo.id)

        val r = conciliar(antes.map { it.guardado() }, despues)
        // Se van la ferretería del día 29 y el segundo café, que el banco ya no devuelve. La gasolina tiene referencia.
        val segundoCafe = antes.filter { it.importe == Dinero(-150) }.map { it.id }.single { id -> despues.none { it.id == id } }
        assertEquals(setOf(viejo.id, segundoCafe), r.bajas.toSet())
        assertEquals(mapOf(nuevo.id to viejo.id), r.herederos)
    }

    @Test
    fun `repetir la lectura no cambia nada`() {
        val despues = descarga("movimientos_fecha_despues.json")
        // Tras la primera pasada solo quedan vivos los que devuelve el banco.
        assertEquals(ConciliarLectura.Resultado.NADA, conciliar(despues.map { it.guardado() }, despues))
    }

    @Test
    fun `un movimiento con referencia del banco nunca se da de baja aunque no llegue`() {
        val conReferencia = Guardado("er:ER-0100", d("2026-09-30"), Dinero(-6000), "GASOLINA", "GASOLINERA DE PRUEBA")
        assertEquals(ConciliarLectura.Resultado.NADA, conciliar(listOf(conReferencia), listOf(leido("2026-10-01", -500))))
    }

    @Test
    fun `fuera de la ventana no se da de baja nada`() {
        val antiguo = leido("2026-09-10", -1000)
        val delMargen = leido("2026-09-24", -1000)
        val futuro = leido("2026-10-03", -1000)
        val dentro = leido("2026-09-25", -1000)
        val r = conciliar(listOf(antiguo, delMargen, futuro, dentro).map { it.guardado() }, listOf(leido("2026-10-01", -500)))
        assertEquals(listOf(dentro.id), r.bajas)
        assertTrue(r.herederos.isEmpty())
    }

    @Test
    fun `de dos iguales el mismo dia, si el banco deja uno, se va el segundo y nadie lo hereda`() {
        val uno = leido("2026-09-30", -150, "CAFE", "CAFETERIA DE PRUEBA", n = 1)
        val dos = leido("2026-09-30", -150, "CAFE", "CAFETERIA DE PRUEBA", n = 2)
        val r = conciliar(listOf(uno, dos).map { it.guardado() }, listOf(uno))
        assertEquals(listOf(dos.id), r.bajas)
        assertTrue(r.herederos.isEmpty())
    }

    @Test
    fun `hereda el mas cercano en fecha y nunca uno a mas de cinco dias`() {
        val viejo = leido("2026-09-28", -5000, "", null)
        val cerca = leido("2026-09-29", -5000, "", null)
        val lejos = leido("2026-10-01", -5000, "", null)
        assertEquals(mapOf(cerca.id to viejo.id), conciliar(listOf(viejo.guardado()), listOf(lejos, cerca)).herederos)

        // Un plan semanal: la salida de la semana siguiente, del mismo importe, no es la corrección de esta.
        val semanal = leido("2026-09-25", -5000, "", null)
        val siguiente = leido("2026-10-02", -5000, "", null)
        val r = conciliar(listOf(semanal.guardado()), listOf(siguiente))
        assertEquals(listOf(semanal.id), r.bajas)
        assertTrue(r.herederos.isEmpty())
    }

    @Test
    fun `en Trade Republic el concepto guardado viene del CSV y el banco no da ninguno`() {
        val viejo = leido("2026-09-28", -5000, "", null)
        val nuevo = leido("2026-09-29", -5000, "", null)
        val r = conciliar(listOf(viejo.guardado("Savings plan execution", "ETF INVENTADO")), listOf(nuevo))
        assertEquals(mapOf(nuevo.id to viejo.id), r.herederos)
    }

    @Test
    fun `con otro texto y otra fecha no es el mismo movimiento`() {
        val viejo = leido("2026-09-28", -5000, "RECIBO LUZ", "ELECTRICA INVENTADA")
        val otro = leido("2026-09-29", -5000, "RETIRADA CAJERO", null)
        val r = conciliar(listOf(viejo.guardado()), listOf(otro))
        assertEquals(listOf(viejo.id), r.bajas)
        assertTrue(r.herederos.isEmpty())
    }

    @Test
    fun `el texto corregido el mismo dia se hereda solo si no hay duda`() {
        val viejo = leido("2026-09-28", -5000, "COMPRA TARJETA", "TIENDA")
        val nuevo = leido("2026-09-28", -5000, "COMPRA TARJETA TIENDA INVENTADA SL", "TIENDA INVENTADA SL")
        assertEquals(mapOf(nuevo.id to viejo.id), conciliar(listOf(viejo.guardado()), listOf(nuevo)).herederos)

        // Dos que se van y dos que llegan con el mismo importe el mismo día: no se sabe cuál es cuál.
        val viejo2 = leido("2026-09-28", -5000, "PAGO MOVIL", "BAR")
        val nuevo2 = leido("2026-09-28", -5000, "PAGO MOVIL BAR INVENTADO", "BAR INVENTADO")
        val r = conciliar(listOf(viejo, viejo2).map { it.guardado() }, listOf(nuevo, nuevo2))
        assertEquals(setOf(viejo.id, viejo2.id), r.bajas.toSet())
        assertTrue(r.herederos.isEmpty())
    }

    @Test
    fun `solo hereda un movimiento que no estaba guardado`() {
        val viejo = leido("2026-09-28", -5000, "", null)
        val yaEstaba = leido("2026-09-29", -5000, "", null)
        val r = ConciliarLectura.conciliar(listOf(viejo.guardado(), yaEstaba.guardado()), listOf(yaEstaba), emptySet(), ventana)
        assertEquals(listOf(viejo.id), r.bajas)
        assertTrue(r.herederos.isEmpty())
    }

    @Test
    fun `el resultado no depende del orden en que lleguen las listas`() {
        val guardados = listOf(
            leido("2026-09-26", -1000, "A", null), leido("2026-09-27", -1000, "A", null),
            leido("2026-09-28", -2000, "B", "X"),
            leido("2026-09-30", -150, "CAFE", null, n = 1), leido("2026-09-30", -150, "CAFE", null, n = 2),
        ).map { it.guardado() }
        val leidos = listOf(
            leido("2026-09-28", -1000, "A", null), leido("2026-09-29", -1000, "A", null),
            leido("2026-09-28", -2000, "B CORREGIDO", "X"), leido("2026-09-30", -150, "CAFE", null, n = 1),
        )
        val derecho = conciliar(guardados, leidos)
        val reves = conciliar(guardados.reversed(), leidos.reversed())
        assertEquals(derecho.bajas, reves.bajas)
        assertEquals(derecho.herederos, reves.herederos)
        assertEquals(4, derecho.bajas.size)
        // Los dos «A» corridos de fecha y el «B» con el texto corregido; al segundo café no lo hereda nadie.
        assertEquals(3, derecho.herederos.size)
        assertEquals(3, derecho.herederos.values.toSet().size)
    }
}
