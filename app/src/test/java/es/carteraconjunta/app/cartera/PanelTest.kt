package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Lógica de presentación del panel, sin Android. Cifras inventadas y hechas a mano. */
class PanelTest {

    private val hoy = LocalDate.parse("2026-10-01")
    private val world = "IE00B4L5Y983"
    private val sp500 = "IE00B5BMR087"

    private fun cuenta(id: String, titular: Titular, saldo: Long) = Cuenta(
        id, if (titular == Titular.CONJUNTA) "Ibercaja" else "Trade Republic", "ES", "Cuenta", null, "EUR", titular,
        Persona.P1, null, Dinero(saldo), hoy, null, EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    /**
     * p1: 10 World de partida a 80 € (invertido 800) y una compra de 50 € a 100 € (0,5 part.). Precio hoy 110 €.
     * Valor p1 = 10,5 × 110 = 1.155 €; invertido = 850 €.
     * p2: compra sin asignar de 25 € (a coste).
     */
    private val datos = DatosPanel(
        partida = listOf(Participaciones(Persona.P1, world, BigDecimal("10"), BigDecimal("80"), LocalDate.parse("2026-09-01"), OrigenParticipaciones.MANUAL)),
        compras = listOf(
            Compra("m1", Persona.P1, world, "plan", LocalDate.parse("2026-09-08"), Dinero(5000), BigDecimal("100"), LocalDate.parse("2026-09-08"), BigDecimal("0.500000"), AsignacionCompra.PLAN),
            Compra("m2", Persona.P2, null, null, LocalDate.parse("2026-09-09"), Dinero(2500), null, null, null, AsignacionCompra.PLAN),
        ),
        precios = listOf(Precio(world, LocalDate.parse("2026-09-30"), BigDecimal("110"), FuentePrecio.EODHD)),
        cuentas = listOf(cuenta("tr1", Titular.P1, 10000), cuenta("tr2", Titular.P2, 20000), cuenta("ib", Titular.CONJUNTA, 300000)),
        nombres = mapOf(world to "MSCI World"),
    )

    @Test
    fun laRentabilidadAnualCuentaCuandoEntroCadaEuroYNoExisteEnLaConjunta() {
        val haceUnAno = hoy.minusDays(365)
        // p1: 10 participaciones que valían 1.000 € hace un año y otras 10 compradas hoy por 1.100 €. Hoy valen 2.200 €:
        // lo de hace un año ha ganado un 10 % y lo de hoy aún nada.
        val d = DatosPanel(
            partida = listOf(Participaciones(Persona.P1, world, BigDecimal("10"), BigDecimal("80"), haceUnAno, OrigenParticipaciones.MANUAL)),
            compras = listOf(
                Compra("m1", Persona.P1, world, "plan", hoy, Dinero(110_000), BigDecimal("110"), hoy, BigDecimal("10"), AsignacionCompra.PLAN),
            ),
            precios = listOf(
                Precio(world, haceUnAno, BigDecimal("100"), FuentePrecio.EODHD),
                Precio(world, hoy, BigDecimal("110"), FuentePrecio.EODHD),
            ),
        )
        val v = Panel.valorar(d, hoy, conEstimadas = true)
        assertEquals(Dinero(220_000), v.p1.valor)
        val deP1 = Panel.rentabilidadAnual(d, v, Vista.P1, hoy, conEstimadas = true)!!
        assertEquals(BigDecimal("10.00"), deP1.anual)
        assertEquals(haceUnAno, deP1.desde)
        assertEquals(deP1, Panel.rentabilidadAnual(d, v, Vista.TOTAL, hoy, conEstimadas = true))
        assertNull(Panel.rentabilidadAnual(d, v, Vista.CONJUNTA, hoy, conEstimadas = true))
        assertNull(Panel.rentabilidadAnual(d, v, Vista.P2, hoy, conEstimadas = true))

        // Sin estimaciones solo cuenta la partida: 1.000 € que hoy valen 1.100 €.
        val sinEstimadas = Panel.valorar(d, hoy, conEstimadas = false)
        assertEquals(BigDecimal("10.00"), Panel.rentabilidadAnual(d, sinEstimadas, Vista.P1, hoy, conEstimadas = false)!!.anual)

        // Con el ejemplo de arriba no hay precio en la fecha de la partida: no se puede calcular.
        assertNull(Panel.rentabilidadAnual(datos, Panel.valorar(datos, hoy, true), Vista.P1, hoy, conEstimadas = true))
    }

    @Test
    fun lasCuatroVistasCuadranConElEjemploHechoAMano() {
        val v = Panel.valorar(datos, hoy, conEstimadas = true)
        val p1 = Panel.cifras(v, datos.cuentas, Vista.P1, datos.nombres)
        assertEquals(Dinero(115500), p1.valor)
        assertEquals(Dinero(85000), p1.invertido)
        assertEquals(Dinero(30500), p1.ganancia)
        assertEquals(BigDecimal("35.88"), p1.rentabilidad)
        assertEquals(Dinero(125500), p1.patrimonio)
        assertTrue(p1.estimada)
        assertEquals(listOf("MSCI World"), p1.etfs.map { it.nombre })

        val p2 = Panel.cifras(v, datos.cuentas, Vista.P2, datos.nombres)
        assertEquals(Dinero(2500), p2.valor)
        assertEquals(Dinero(2500), p2.sinAsignar)
        assertEquals(Dinero(22500), p2.patrimonio)

        val conjunta = Panel.cifras(v, datos.cuentas, Vista.CONJUNTA, datos.nombres)
        assertFalse(conjunta.conCartera)
        assertEquals(Dinero(300000), conjunta.patrimonio)
        assertTrue(conjunta.etfs.isEmpty())

        val total = Panel.cifras(v, datos.cuentas, Vista.TOTAL, datos.nombres)
        assertEquals(Dinero(118000), total.valor)
        assertEquals(Dinero(118000 + 330000), total.patrimonio)
        assertEquals(Dinero(330000), total.efectivo)
    }

    @Test
    fun sinEstimacionesSoloCuentanLasParticipacionesDePartida() {
        val v = Panel.valorar(datos, hoy, conEstimadas = false)
        val total = Panel.cifras(v, datos.cuentas, Vista.TOTAL, datos.nombres)
        assertEquals(Dinero(110000), total.valor)
        assertEquals(Dinero(80000), total.invertido)
        assertFalse(total.estimada)
    }

    @Test
    fun unFondoSinPrecioCuentaACoste() {
        val sinPrecio = datos.copy(precios = emptyList())
        val p1 = Panel.cifras(Panel.valorar(sinPrecio, hoy, true), sinPrecio.cuentas, Vista.P1, sinPrecio.nombres)
        assertTrue(p1.etfs.single().sinPrecio)
        assertEquals(p1.invertido, p1.valor)
    }

    @Test
    fun lasCifrasDicenElDiaDeLosPreciosYQueEtfVaAtrasado() {
        val ayer = hoy.minusDays(1)
        val partida = listOf(
            Participaciones(Persona.P1, world, BigDecimal("10"), BigDecimal("80"), LocalDate.parse("2026-09-01"), OrigenParticipaciones.MANUAL),
            Participaciones(Persona.P2, sp500, BigDecimal("2"), BigDecimal("400"), LocalDate.parse("2026-09-01"), OrigenParticipaciones.MANUAL),
        )
        // El cierre de hoy solo ha llegado para el World: los dos se valoran con el de ayer.
        val d = DatosPanel(
            partida = partida,
            precios = listOf(
                Precio(world, ayer, BigDecimal("100"), FuentePrecio.EODHD),
                Precio(world, hoy, BigDecimal("110"), FuentePrecio.EODHD),
                Precio(sp500, ayer, BigDecimal("500"), FuentePrecio.EODHD),
            ),
        )
        val v = Panel.valorar(d, hoy, conEstimadas = true)
        val total = Panel.cifras(v, d.cuentas, Vista.TOTAL, d.nombres)
        assertEquals(ayer, total.fechaPrecios)
        assertEquals(Dinero(100_000 + 100_000), total.valor)
        assertTrue(total.preciosAtrasados.isEmpty())
        assertTrue(total.etfs.none { it.precioAtrasado })
        assertEquals(ayer, Panel.cifras(v, d.cuentas, Vista.P1, d.nombres).fechaPrecios)
        assertNull(Panel.cifras(v, d.cuentas, Vista.CONJUNTA, d.nombres).fechaPrecios)

        // El S&P lleva diez días sin precio: se valora con el día del World y se avisa de que va atrasado.
        val viejo = d.copy(precios = d.precios.filter { it.isin == world } + Precio(sp500, hoy.minusDays(10), BigDecimal("500"), FuentePrecio.EODHD))
        val atrasada = Panel.valorar(viejo, hoy, conEstimadas = true)
        val cifras = Panel.cifras(atrasada, viejo.cuentas, Vista.TOTAL, viejo.nombres)
        assertEquals(hoy, cifras.fechaPrecios)
        assertEquals(Dinero(110_000 + 100_000), cifras.valor)
        assertEquals(listOf(sp500), cifras.preciosAtrasados)
        assertEquals(listOf(sp500), cifras.etfs.filter { it.precioAtrasado }.map { it.isin })
        assertTrue(Panel.cifras(atrasada, viejo.cuentas, Vista.P1, viejo.nombres).preciosAtrasados.isEmpty())
        assertEquals(listOf(sp500), Panel.cifras(atrasada, viejo.cuentas, Vista.P2, viejo.nombres).preciosAtrasados)
    }

    @Test
    fun laFotoDelPanelSeHaceConElDiaDeMadridDelInstante() {
        // Las 00:30 del 2 de octubre en Madrid.
        val foto = Panel.foto(datos, Instant.parse("2026-10-01T22:30:00Z"))
        assertEquals(LocalDate.parse("2026-10-02"), foto.fecha)
        assertEquals(Dinero(118000), foto.valorCartera)
        assertEquals(Dinero(330000), foto.efectivo)
        assertTrue(foto.estimada)
    }

    @Test
    fun laSerieDelGraficoSaleDeLasFotosDeCadaVista() {
        val fotos = listOf(
            Foto(LocalDate.parse("2026-09-30"), Dinero(300), Dinero(250), Dinero(200), Dinero(100), Dinero(5000), true),
            Foto(LocalDate.parse("2026-09-29"), Dinero(100), Dinero(90), Dinero(60), Dinero(40), Dinero(5000), false),
        )
        assertEquals(listOf(Dinero(100), Dinero(300)), Panel.serie(fotos, Vista.TOTAL).map { it.second })
        assertEquals(listOf(Dinero(60), Dinero(200)), Panel.serie(fotos, Vista.P1).map { it.second })
        assertEquals(listOf(Dinero(40), Dinero(100)), Panel.serie(fotos, Vista.P2).map { it.second })
        assertTrue(Panel.serie(fotos, Vista.CONJUNTA).isEmpty())
    }

    @Test
    fun puntosDelGraficoEnFracciones() {
        val serie = listOf(
            LocalDate.parse("2026-09-01") to Dinero(100),
            LocalDate.parse("2026-09-03") to Dinero(300),
            LocalDate.parse("2026-09-05") to Dinero(200),
        )
        assertEquals(listOf(0f to 0f, 0.5f to 1f, 1f to 0.5f), Panel.puntos(serie))
        assertEquals(listOf(0.5f to 0.5f), Panel.puntos(listOf(LocalDate.parse("2026-09-01") to Dinero(7))))
    }

    @Test
    fun formatoDeRentabilidadYGanancia() {
        assertEquals("+35,88 %", Panel.porcentaje(BigDecimal("35.88")))
        assertEquals("-0,50 %", Panel.porcentaje(BigDecimal("-0.50")))
        assertEquals("0,00 %", Panel.porcentaje(BigDecimal("0.00")))
        assertEquals("—", Panel.porcentaje(null))
        assertEquals("+12,30 €", Panel.conSigno(Dinero(1230)))
        assertEquals("-1,00 €", Panel.conSigno(Dinero(-100)))
    }

    @Test
    fun avisoDePrecioAntiguoConMasDeTresDiasDeNegociacion() {
        // Jueves 1 de octubre de 2026 a las 19:00 de Madrid: el último cierre disponible es el de ese día.
        val ahora = Instant.parse("2026-10-01T17:00:00Z")
        val precios = listOf(
            Precio(world, LocalDate.parse("2026-09-28"), BigDecimal("1"), FuentePrecio.EODHD), // faltan 3 cierres
            Precio(sp500, LocalDate.parse("2026-09-25"), BigDecimal("1"), FuentePrecio.MANUAL), // faltan 4
        )
        val estados = EstadoPrecios.de(listOf(world, sp500, "XX0000000000"), precios, ahora)
        assertFalse(estados.getValue(world).antiguo)
        assertTrue(estados.getValue(sp500).antiguo)
        assertTrue(estados.getValue("XX0000000000").antiguo)
        assertEquals(LocalDate.parse("2026-09-28"), estados.getValue(world).ultimo?.fecha)
    }

    @Test
    fun lasTareasDiariasSeProgramanALaHoraDeMadrid() {
        val antes = ZonedDateTime.parse("2026-10-01T10:00:00+02:00[Europe/Madrid]")
        assertEquals(Duration.ofHours(8).plusMinutes(30), Calendario.retrasoHasta(antes, LocalTime.of(18, 30)))
        val despues = ZonedDateTime.parse("2026-10-01T19:00:00+02:00[Europe/Madrid]")
        assertEquals(Duration.ofHours(23).plusMinutes(30), Calendario.retrasoHasta(despues, LocalTime.of(18, 30)))
    }

    @Test
    fun laFotoDeLaNocheNoPasaDeMedianocheAunqueCambieLaHora() {
        // La tarea se repite cada 24 horas de reloj: programada en invierno, en verano corre una hora más tarde, y
        // programada en verano, en invierno una hora antes. En los dos casos sigue siendo el mismo día en Madrid.
        for (programada in listOf("2026-01-15T12:00:00+01:00[Europe/Madrid]", "2026-07-15T12:00:00+02:00[Europe/Madrid]")) {
            val ahora = ZonedDateTime.parse(programada)
            val primera = ahora.plus(Calendario.retrasoHasta(ahora, Calendario.HORA_FOTO))
            assertEquals(Calendario.HORA_FOTO, primera.toLocalTime())
            for (dias in 0L..365L) {
                val ejecucion = primera.toInstant().plus(Duration.ofDays(dias)).atZone(primera.zone)
                assertTrue("$programada + $dias días: ${ejecucion.toLocalTime()}", ejecucion.hour in 21..23)
            }
        }
    }
}
