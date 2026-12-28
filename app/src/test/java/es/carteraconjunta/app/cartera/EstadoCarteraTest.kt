package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.suma
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** Lo que la pestaña Cartera y la pantalla de un ETF pintan, sin Android. Cifras inventadas y hechas a mano. */
class EstadoCarteraTest {

    private val hoy = LocalDate.parse("2026-10-01")
    private val ahora = Instant.parse("2026-10-01T08:00:00Z")
    private val world = Fondo("IE00B4L5Y983", "EUNL", "MSCI World inventado", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo("IE00B5BMR087", "SXR8", "S&P 500 inventado", Indice.SP500, BigDecimal("0.07"))
    private val emergentes = Fondo("IE00BKM4GZ66", "IS3N", "Emergentes inventado", Indice.EM, null)
    private val fondos = listOf(emergentes, world, sp500)

    private fun d(texto: String) = LocalDate.parse(texto)
    private fun euros(texto: String) = Dinero.deEuros(texto)
    private fun partida(persona: Persona, fondo: Fondo, participaciones: String, medio: String) =
        Participaciones(persona, fondo.isin, BigDecimal(participaciones), BigDecimal(medio), d("2026-09-01"), OrigenParticipaciones.MANUAL)

    private val planDeLuis = Plan("plan-p2", Persona.P2, world.isin, euros("50"), 1, d("2026-09-01"), null, OrigenPlan.MANUAL)
    private val planTerminado = Plan("plan-viejo", Persona.P1, sp500.isin, euros("30"), 3, d("2026-01-01"), d("2026-08-31"), OrigenPlan.MANUAL)
    private val planDetectado = Plan("detectado", Persona.P2, null, euros("25"), 4, d("2026-09-03"), null, OrigenPlan.DETECTADO)
    private val planes = listOf(planTerminado, planDeLuis, planDetectado)

    private val compraDelPlan = Compra(
        "m1", Persona.P2, world.isin, "plan-p2", d("2026-09-08"), euros("50"), BigDecimal("100"), d("2026-09-08"),
        BigDecimal("0.500000"), AsignacionCompra.PLAN,
    )
    private val compraSinEtf = Compra("m2", Persona.P2, null, null, d("2026-09-09"), euros("25"), null, null, null, AsignacionCompra.PLAN)

    /**
     * p1: 10 World a 80 € y 2 S&P a 500 €. p2: 1 S&P a 520 €, una compra de 50 € de World a 100 € (0,5 part.) y otra de
     * 25 € sin ETF. Hoy el World cierra a 110 € y el S&P a 600 €.
     * World: 10,5 × 110 = 1.155 € (invertido 850 €). S&P: 3 × 600 = 1.800 € (invertido 1.520 €). Sin ETF: 25 €.
     */
    private val datos = DatosPanel(
        partida = listOf(partida(Persona.P1, world, "10", "80"), partida(Persona.P1, sp500, "2", "500"), partida(Persona.P2, sp500, "1", "520")),
        compras = listOf(compraDelPlan, compraSinEtf),
        precios = listOf(
            Precio(world.isin, d("2026-09-30"), BigDecimal("110"), FuentePrecio.EODHD),
            Precio(sp500.isin, d("2026-09-30"), BigDecimal("600"), FuentePrecio.EODHD),
            Precio(world.isin, d("2026-09-29"), BigDecimal("100"), FuentePrecio.MANUAL),
        ),
        fotos = listOf(
            Foto(d("2026-09-10"), euros("2700"), euros("2395"), euros("2100"), euros("600"), Dinero.CERO, true),
            Foto(d("2026-09-07"), euros("2600"), euros("2320"), euros("2050"), euros("550"), Dinero.CERO, false),
        ),
    )

    private val estado = EstadoCartera.de(datos, fondos, planes, hoy, ahora)

    @Test
    fun elTotalSumaLosEtfDeLosDosYLasComprasSinEtf() {
        val total = estado.vistas.getValue(Vista.TOTAL)
        assertEquals(euros("2980"), total.cifras.valor)
        assertEquals(euros("2395"), total.cifras.invertido)
        assertEquals(euros("585"), total.cifras.ganancia)
        assertEquals(euros("25"), total.cifras.sinAsignar)
        // Con las compras deducidas de Luis: el World de los dos tiene compras desde el último dato real.
        assertTrue(total.filas.any { it.etf.conCompras })
        assertEquals(d("2026-09-30"), total.cifras.fechaPrecios)
        assertTrue(total.conPosiciones)
    }

    @Test
    fun lasFilasVanDeMayorAMenorConSuPesoYElColorDelReparto() {
        val filas = estado.vistas.getValue(Vista.TOTAL).filas
        assertEquals(listOf(sp500.isin, world.isin), filas.map { it.etf.isin })
        assertEquals(listOf(sp500, world), filas.map { it.fondo })
        assertEquals(listOf(euros("1800"), euros("1155")), filas.map { it.etf.valor })
        // 1.800 / 2.980 = 60,40 %; 1.155 / 2.980 = 38,76 %; las compras sin ETF, el 0,84 %. Con el reparto del resto: 60,4 + 38,8 + 0,8.
        assertEquals(listOf(BigDecimal("60.4"), BigDecimal("38.8")), filas.map { it.peso })
        assertEquals(listOf(0, 1), filas.map { it.color })
    }

    @Test
    fun losEtfSinPosicionVanAparteYEnLaConjuntaNoHayCartera() {
        assertEquals(listOf(emergentes), estado.vistas.getValue(Vista.TOTAL).sinPosicion)
        // Ana no tiene compras ni participaciones de emergentes; el World y el S&P sí.
        val ana = estado.vistas.getValue(Vista.P1)
        assertEquals(listOf(sp500.isin, world.isin), ana.filas.map { it.etf.isin })
        assertEquals(listOf(emergentes), ana.sinPosicion)
        val conjunta = estado.vistas.getValue(Vista.CONJUNTA)
        assertTrue(conjunta.filas.isEmpty())
        assertTrue(conjunta.sinPosicion.isEmpty())
        assertFalse(conjunta.conPosiciones)
        assertEquals(Dinero.CERO, conjunta.loDeCadaSemana())
    }

    @Test
    fun cadaPersonaVeSoloLoSuyo() {
        val luis = estado.vistas.getValue(Vista.P2)
        // 1 S&P a 600 €, 0,5 World a 110 € y 25 € sin ETF.
        assertEquals(euros("680"), luis.cifras.valor)
        assertEquals(euros("595"), luis.cifras.invertido)
        assertEquals(listOf(euros("600"), euros("55")), luis.filas.map { it.etf.valor })
        // 600 / 680 = 88,2 %; 55 / 680 = 8,1 %; 25 / 680 = 3,7 %.
        assertEquals(listOf(BigDecimal("88.2"), BigDecimal("8.1")), luis.filas.map { it.peso })
        val ana = estado.vistas.getValue(Vista.P1)
        assertEquals(euros("2300"), ana.cifras.valor)
        assertTrue(ana.filas.none { it.etf.conCompras })
    }

    @Test
    fun loQueCuestaAlAnoSaleDelTerDeCadaEtfPorLoQueValeEnLaVista() {
        val total = estado.vistas.getValue(Vista.TOTAL).coste
        // 1.800 € al 0,07 % y 1.155 € al 0,20 %: 1,26 € + 2,31 €. TER medio: (126 + 231) / 2.955 = 0,1208 %.
        assertEquals(listOf(euros("1.26"), euros("2.31")), total.etfs.map { it.alAno })
        assertEquals(euros("3.57"), total.alAno)
        assertEquals(BigDecimal("0.12"), total.terMedio)
        // Luis: 600 € al 0,07 % (0,42 €) y 55 € al 0,20 % (0,11 €).
        assertEquals(euros("0.53"), estado.vistas.getValue(Vista.P2).coste.alAno)
        assertNull(estado.vistas.getValue(Vista.CONJUNTA).coste.terMedio)
    }

    @Test
    fun laAportacionSemanalEsLaDeLosPlanesActivosHoyDeLaVista() {
        // El plan de Ana terminó en agosto. De Luis cuentan los dos: el detectado aún no tiene ETF, pero su dinero ya sale.
        assertEquals(euros("75"), estado.vistas.getValue(Vista.TOTAL).loDeCadaSemana())
        assertEquals(euros("75"), estado.vistas.getValue(Vista.P2).loDeCadaSemana())
        assertEquals(Dinero.CERO, estado.vistas.getValue(Vista.P1).loDeCadaSemana())
    }

    @Test
    fun loPendienteSonLosPlanesDetectadosSinEtfYLasComprasSinAsignar() {
        assertEquals(listOf(planDetectado), estado.detectados)
        assertEquals(listOf(planTerminado, planDeLuis), estado.planes)
        assertEquals(listOf(compraSinEtf), estado.comprasSinAsignar)
        // Las compras, de la más reciente a la más antigua.
        assertEquals(listOf(compraSinEtf, compraDelPlan), estado.compras)
    }

    @Test
    fun cadaPlanSabeCuantasSalidasLleva() {
        // La cuenta de Trade Republic de Luis: tres jueves con 25 € (el plan detectado) y una salida de otro importe.
        val cuenta = Cuenta(
            id = "tr-luis", banco = "Trade Republic", pais = "DE", nombre = "Trade Republic", ibanUltimos4 = null, moneda = "EUR",
            titular = Titular.P2, conectadaPor = Persona.P2, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
            estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "hash-tr-luis",
        )
        fun salida(id: String, fecha: String, importe: String) = Movimiento(
            "tr-luis", id, d(fecha), euros(importe), "", null, OrigenMovimiento.BANCO, Categoria.INVERSION, OrigenCategoria.AUTO, null,
        )
        val salidas = listOf(
            salida("s1", "2026-09-03", "-25"), salida("s2", "2026-09-10", "-25"), salida("s3", "2026-09-17", "-25"),
            salida("s4", "2026-09-18", "-40"),
        )
        val conSalidas = EstadoCartera.de(datos.copy(cuentas = listOf(cuenta)), fondos, planes, hoy, ahora, salidas)
        assertEquals(3, conSalidas.salidasDePlan[planDetectado.id])
        assertNull(conSalidas.salidasDePlan[planDeLuis.id])
    }

    @Test
    fun aportadoYValorEnElTotalEsElValorDeCadaFotoYLoAportadoDesdeElPrimerDia() {
        // Las compras del 8 y del 9 (50 € y 25 €, días sin foto) se marcan en el punto del 10 y son lo aportado desde el
        // primer día: la misma base que «Cómo va la bolsa».
        assertEquals(
            listOf(
                PuntoEvolucion(d("2026-09-07"), listOf(euros("2600"), Dinero.CERO)),
                PuntoEvolucion(d("2026-09-10"), listOf(euros("2700"), euros("75")), aportado = euros("75")),
            ),
            estado.vistas.getValue(Vista.TOTAL).evolucion,
        )
        assertTrue(estado.vistas.getValue(Vista.CONJUNTA).evolucion.isEmpty())
    }

    @Test
    fun aportadoYValorDeUnaPersonaEsSuValorDeLaFotoYLoQueHaAportadoDesdeElPrimerDia() {
        // Luis: el día 8 compra 50 € y el 9, 25 €. Ana no compra nada.
        assertEquals(
            listOf(
                PuntoEvolucion(d("2026-09-07"), listOf(euros("550"), Dinero.CERO)),
                PuntoEvolucion(d("2026-09-10"), listOf(euros("600"), euros("75")), aportado = euros("75")),
            ),
            estado.vistas.getValue(Vista.P2).evolucion,
        )
        assertEquals(
            listOf(
                PuntoEvolucion(d("2026-09-07"), listOf(euros("2050"), Dinero.CERO)),
                PuntoEvolucion(d("2026-09-10"), listOf(euros("2100"), Dinero.CERO)),
            ),
            estado.vistas.getValue(Vista.P1).evolucion,
        )
    }

    @Test
    fun laFichaDeUnEtfLlevaLaPosicionTotalYLaDeCadaPersona() {
        val ficha = estado.fichas.getValue(world.isin)
        val total = ficha.total!!
        assertEquals(0, BigDecimal("10.5").compareTo(total.participaciones))
        assertEquals(euros("1155"), total.valor)
        assertEquals(euros("850"), total.invertido)
        assertEquals(euros("305"), total.ganancia)
        assertEquals(BigDecimal("35.88"), total.rentabilidad)
        // 850 € entre 10,5 participaciones.
        assertEquals(BigDecimal("80.9524"), total.precioMedio)
        assertTrue(total.conCompras)

        assertEquals(listOf(Persona.P1, Persona.P2), ficha.porPersona.keys.toList())
        val ana = ficha.porPersona.getValue(Persona.P1)
        assertEquals(euros("1100"), ana.valor)
        assertEquals(BigDecimal("80.0000"), ana.precioMedio)
        assertFalse(ana.conCompras)
        val luis = ficha.porPersona.getValue(Persona.P2)
        assertEquals(euros("55"), luis.valor)
        assertEquals(euros("50"), luis.invertido)
        assertEquals(BigDecimal("100.0000"), luis.precioMedio)
        assertTrue(luis.conCompras)
    }

    @Test
    fun laFichaLlevaLosCierresPorFechaLasComprasLosPlanesYElCoste() {
        val ficha = estado.fichas.getValue(world.isin)
        assertEquals(listOf(d("2026-09-29"), d("2026-09-30")), ficha.precios.map { it.fecha })
        assertEquals(d("2026-09-30"), ficha.estadoPrecio.ultimo?.fecha)
        assertFalse(ficha.estadoPrecio.antiguo)
        assertEquals(listOf(compraDelPlan), ficha.compras)
        assertEquals(listOf(planDeLuis), ficha.planes)
        assertEquals(euros("2.31"), ficha.costeAlAno)
        // El plan terminado de Ana sigue saliendo en su ETF.
        assertEquals(listOf(planTerminado), estado.fichas.getValue(sp500.isin).planes)
    }

    @Test
    fun unEtfSinPosicionNiPreciosTieneSuFichaVacia() {
        val ficha = estado.fichas.getValue(emergentes.isin)
        assertNull(ficha.total)
        assertTrue(ficha.porPersona.isEmpty())
        assertTrue(ficha.precios.isEmpty())
        assertNull(ficha.estadoPrecio.ultimo)
        assertTrue(ficha.estadoPrecio.antiguo)
        assertTrue(ficha.compras.isEmpty())
        assertNull(ficha.costeAlAno)
    }

    @Test
    fun sinNadaNoHayPosicionesNiNadaPendiente() {
        val vacio = EstadoCartera.de(DatosPanel(), emptyList(), emptyList(), hoy, ahora)
        assertTrue(vacio.fondos.isEmpty())
        assertTrue(vacio.fichas.isEmpty())
        assertTrue(vacio.detectados.isEmpty())
        assertFalse(vacio.vistas.getValue(Vista.TOTAL).conPosiciones)
        assertEquals(Dinero.CERO, vacio.vistas.getValue(Vista.TOTAL).cifras.valor)
        assertEquals("ISIN-RARO", vacio.nombreFondo("ISIN-RARO"))
    }

    @Test
    fun elFlujoDaElEstadoDeLosDatosQueLlegan() = runBlocking {
        val delFlujo = estadosDeCartera(flowOf(datos), flowOf(fondos), flowOf(planes), hoy) { ahora }.first()
        assertEquals(estado, delFlujo)
        assertEquals("MSCI World inventado", delFlujo.nombreFondo(world.isin))
    }

    @Test
    fun losPreciosYElTerSeEscribenConDosDecimalesComoPoco() {
        assertEquals("110,50\u00A0€", precioEnEuros(BigDecimal("110.5")))
        assertEquals("112,4567\u00A0€", precioEnEuros(BigDecimal("112.4567")))
        assertEquals("1.204,00\u00A0€", precioEnEuros(BigDecimal("1204")))
        assertEquals("100,00\u00A0€", precioEnEuros(BigDecimal("1E+2")))
        assertEquals("88,40\u00A0€", precioEnEuros(BigDecimal("88.4000")))
        assertEquals("0,20\u00A0%", porcentajeCorto(BigDecimal("0.2")))
        assertEquals("0,07\u00A0%", porcentajeCorto(BigDecimal("0.07")))
        assertEquals("0,125\u00A0%", porcentajeCorto(BigDecimal("0.125")))
        assertEquals("0,00\u00A0%", porcentajeCorto(BigDecimal.ZERO))
    }

    @Test
    fun unPlanSeCuentaEnUnaFrase() {
        assertEquals("50,00\u00A0€ los lunes desde el 1\u00A0sept 2026", cuandoPlan(planDeLuis))
        assertEquals("30,00\u00A0€ los miércoles desde el 1\u00A0ene 2026 hasta el 31\u00A0ago 2026", cuandoPlan(planTerminado))
        assertEquals("25,00\u00A0€ una vez por semana desde el 3\u00A0sept 2026", cuandoPlan(planDetectado.copy(diaSemana = Plan.CUALQUIER_DIA)))
    }

    private fun CarteraDeVista.loDeCadaSemana(): Dinero = aportaciones.values.map { it.importe }.suma()
}
