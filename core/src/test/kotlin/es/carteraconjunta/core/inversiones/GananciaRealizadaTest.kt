package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.cuadre
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/**
 * Lo invertido y la ganancia con ventas (decisión del dueño del 24 de octubre de 2026): de lo invertido sale el coste
 * medio de lo vendido, no lo cobrado, y lo cobrado menos ese coste es la ganancia realizada, aparte. La rentabilidad
 * anual (TIR) sigue con el dinero que entra y sale de verdad. Ana y Luis y sus cifras son inventados.
 */
class GananciaRealizadaTest {

    private val hoy = d("2026-02-01")

    private fun valorar(
        partida: List<Participaciones>,
        compras: List<Compra>,
        world: String,
        sp500: String = "500",
        cuadres: List<Cuadre> = emptyList(),
    ) = Valoracion.valorar(hoy, partida, compras, precios(precio(WORLD, "2026-01-30", world), precio(SP500, "2026-01-30", sp500)), cuadres)

    /** Una venta de [partes] participaciones de la que entran [cobrado] € (ya sin el euro de comisión). */
    private fun venta(id: String, fecha: String, cobrado: String, partes: String, isin: String = WORLD, persona: Persona = Persona.P1) =
        compra(id, fecha, "-$cobrado", isin, "-$partes", persona)

    @Test
    fun ventaParcialConGanancia() {
        // Ana tenía 10 participaciones a 80 € (800 €) y vende 4 a 150 €: entran 599 € (600 menos el euro de comisión).
        // De lo invertido sale el coste medio de las 4, 320 €, y quedan 480 €. Lo ganado al vender: 599 − 320 = 279 €.
        // Las 6 que quedan valen 900 €: ganan 420 € sobre 480 €, un 87,50 %. Antes, restando lo cobrado, lo invertido
        // eran 201 € y la rentabilidad un 347,76 % que no tenía nada que ver con lo que va lo que queda.
        val ana = valorar(listOf(partida(WORLD, "10", "80", "2026-01-02")), listOf(venta("v", "2026-01-20", "599.00", "4")), "150").p1
        assertEquals(0, BigDecimal("6").compareTo(ana.participaciones()))
        assertEquals(euros("480.00"), ana.invertido)
        assertEquals(euros("900.00"), ana.valor)
        assertEquals(euros("420.00"), ana.ganancia)
        assertEquals(BigDecimal("87.50"), ana.rentabilidad)
        assertEquals(euros("279.00"), ana.realizada)
        assertEquals(euros("699.00"), ana.gananciaTotal)
        // Por ETF, lo mismo.
        val etf = ana.etfs.single()
        assertEquals(euros("480.00"), etf.invertido)
        assertEquals(euros("279.00"), etf.realizada)
    }

    @Test
    fun ventaParcialConPerdida() {
        // Ana vende 5 de sus 10 participaciones (a 80 €) cuando valen 60 €: entran 299 €, el coste medio de las 5 son
        // 400 € y pierde 101 €. Las 5 que quedan valen 300 € sobre 400 € invertidos: −100 €, un −25 %.
        val ana = valorar(listOf(partida(WORLD, "10", "80", "2026-01-02")), listOf(venta("v", "2026-01-20", "299.00", "5")), "60").p1
        assertEquals(euros("400.00"), ana.invertido)
        assertEquals(euros("300.00"), ana.valor)
        assertEquals(euros("-100.00"), ana.ganancia)
        assertEquals(BigDecimal("-25.00"), ana.rentabilidad)
        assertEquals(euros("-101.00"), ana.realizada)
        assertEquals(euros("-201.00"), ana.gananciaTotal)
    }

    @Test
    fun ventaTotalDejaInvertidoCeroYLaGananciaEnRealizada() {
        // Ana vende las 10 a 100 €: entran 999 €. Lo invertido queda en 0 (antes, −199 €) y los 199 € son lo ganado.
        val v = valorar(listOf(partida(WORLD, "10", "80", "2026-01-02")), listOf(venta("v", "2026-01-20", "999.00", "10")), "100")
        val ana = v.p1
        assertEquals(Dinero.CERO, ana.invertido)
        assertEquals(Dinero.CERO, ana.valor)
        assertEquals(Dinero.CERO, ana.ganancia)
        assertNull(ana.rentabilidad)
        assertEquals(euros("199.00"), ana.realizada)
        assertEquals(euros("199.00"), ana.gananciaTotal)
        // El ETF sigue en la valoración, sin participaciones, para que lo ganado no se pierda en el total.
        assertEquals(euros("199.00"), v.etfs.single().realizada)
        assertEquals(euros("199.00"), v.vista(Vista.TOTAL).realizada)
    }

    @Test
    fun comprasADistintosPreciosAntesYDespuesDeUnaVenta() {
        // Ana compra 10 a 10 € (100 €) y 10 a 20 € (200 €): 20 participaciones a 15 € de media. Vende 5 a 25 €: entran
        // 124 €, el coste medio es 75 € y gana 49 €; quedan 15 a 15 € (225 €). Después compra 3 a 30 € (90 €): 18
        // participaciones, 315 € invertidos, a 17,50 € de media. A 30 €, valen 540 €: 225 € de ganancia, más los 49 €.
        val compras = listOf(
            compra("c1", "2026-01-05", "100.00", WORLD, "10"),
            compra("c2", "2026-01-12", "200.00", WORLD, "10"),
            venta("v", "2026-01-19", "124.00", "5"),
            compra("c3", "2026-01-26", "90.00", WORLD, "3"),
        )
        val estadoTrasVenta = Tenencia(Persona.P1, WORLD, emptyList(), compras, emptyList()).estado(d("2026-01-19"))
        assertEquals(euros("225.00"), estadoTrasVenta.invertido)
        assertEquals(euros("49.00"), estadoTrasVenta.realizada)
        assertEquals(BigDecimal("15.0000"), Posicion.precioMedio(emptyList(), compras.take(3)))

        val ana = valorar(emptyList(), compras, "30").p1
        assertEquals(euros("315.00"), ana.invertido)
        assertEquals(euros("540.00"), ana.valor)
        assertEquals(euros("225.00"), ana.ganancia)
        assertEquals(euros("49.00"), ana.realizada)
        assertEquals(euros("274.00"), ana.gananciaTotal)
        assertEquals(BigDecimal("17.5000"), Posicion.precioMedio(emptyList(), compras))
        // Lo aportado hasta cada día (la línea de «Aportado y valor») va con la misma cuenta.
        assertEquals(euros("300.00"), Posicion.aportadoHasta(d("2026-01-18"), emptyList(), compras))
        assertEquals(euros("225.00"), Posicion.aportadoHasta(d("2026-01-19"), emptyList(), compras))
    }

    @Test
    fun elCosteDeLoVendidoSeRedondeaACentimosUnaVez() {
        // 3 participaciones a 33,3333 € (99,9999 €, 100,00 € invertidos). Vender 1 se lleva 33,33 € (33,3333 redondeado
        // a céntimos, HALF_UP); vender las otras 2, todo lo que queda: 66,67 €. Nada se queda colgando por redondeos.
        val partida = listOf(partida(WORLD, "3", "33.3333", "2026-01-02"))
        val una = listOf(venta("v1", "2026-01-10", "39.00", "1"))
        val tras = Tenencia(Persona.P1, WORLD, partida, una, emptyList()).estado(hoy)
        assertEquals(euros("66.67"), tras.invertido)
        assertEquals(euros("5.67"), tras.realizada)
        assertEquals(BigDecimal("33.3333"), Posicion.precioMedio(partida, una))
        val todas = una + venta("v2", "2026-01-20", "80.00", "2")
        val fin = Tenencia(Persona.P1, WORLD, partida, todas, emptyList()).estado(hoy)
        assertEquals(Dinero.CERO, fin.invertido)
        assertEquals(euros("19.00"), fin.realizada)
    }

    @Test
    fun lasDosPersonasYElTotal() {
        // Ana: 10 World a 80 €, vende 4 y cobra 599 € (gana 279 €). Luis: 10 World a 200 €, vende 5 y cobra 749 € (pierde
        // 251 €). El World vale 150 €.
        val partida = listOf(
            partida(WORLD, "10", "80", "2026-01-02"),
            partida(WORLD, "10", "200", "2026-01-02", Persona.P2),
            partida(SP500, "2", "450", "2026-01-02", Persona.P2),
        )
        val compras = listOf(
            venta("va", "2026-01-20", "599.00", "4"),
            venta("vl", "2026-01-21", "749.00", "5", persona = Persona.P2),
        )
        val v = valorar(partida, compras, "150")
        assertEquals(euros("480.00"), v.p1.invertido)
        assertEquals(euros("279.00"), v.p1.realizada)
        // Luis: 5 World (1.000 € invertidos, valen 750 €) y 2 S&P 500 (900 €, valen 1.000 €).
        assertEquals(euros("1900.00"), v.p2.invertido)
        assertEquals(euros("1750.00"), v.p2.valor)
        assertEquals(euros("-150.00"), v.p2.ganancia)
        assertEquals(euros("-251.00"), v.p2.realizada)
        assertEquals(euros("-401.00"), v.p2.gananciaTotal)
        // El total suma las dos, y por ETF también.
        val total = v.vista(Vista.TOTAL)
        assertEquals(euros("2380.00"), total.invertido)
        assertEquals(euros("2650.00"), total.valor)
        assertEquals(euros("270.00"), total.ganancia)
        assertEquals(euros("28.00"), total.realizada)
        assertEquals(euros("298.00"), total.gananciaTotal)
        val world = v.etfs.single { it.isin == WORLD }
        assertEquals(euros("1480.00"), world.invertido)
        assertEquals(euros("28.00"), world.realizada)
        assertEquals(Dinero.CERO, v.etfs.single { it.isin == SP500 }.realizada)
    }

    @Test
    fun conCuadresElCosteEsElDeLasQueHabiaDeVerdad() {
        // Ana tenía 10 a 80 € (800 €); el 15 Trade Republic dice 12 (2 llegaron con Saveback, sin salir dinero): siguen
        // siendo 800 € por 12. Vende 6 y cobra 599 €: el coste medio es 400 € y gana 199 €.
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"))
        val compras = listOf(venta("v", "2026-01-20", "599.00", "6"))
        val sinPrecioMedio = Tenencia(Persona.P1, WORLD, partida, compras, listOf(cuadre(WORLD, "2026-01-15", "12"))).estado(hoy)
        assertEquals(euros("400.00"), sinPrecioMedio.invertido)
        assertEquals(euros("199.00"), sinPrecioMedio.realizada)
        // Con el precio medio del bróker (70 €), lo invertido el 15 es 840 €: la venta se lleva 420 € y gana 179 €.
        val conPrecioMedio = Tenencia(Persona.P1, WORLD, partida, compras, listOf(cuadre(WORLD, "2026-01-15", "12", "70"))).estado(hoy)
        assertEquals(euros("420.00"), conPrecioMedio.invertido)
        assertEquals(euros("179.00"), conPrecioMedio.realizada)
        // Sin cuadres, la venta de 6 de las 10 se lleva 480 € y gana 119 €. Un cuadre posterior a la venta cambia las
        // participaciones, no lo ya realizado.
        val despues = Tenencia(Persona.P1, WORLD, partida, compras, listOf(cuadre(WORLD, "2026-01-25", "5"))).estado(hoy)
        assertEquals(0, BigDecimal("5").compareTo(despues.participaciones))
        assertEquals(euros("320.00"), despues.invertido)
        assertEquals(euros("119.00"), despues.realizada)
    }

    @Test
    fun unaVentaDelMismoDiaQueUnaCompraVaDespues() {
        // El mismo día Ana compra 1 a 100 € y la vende y cobra 109 €: la compra va antes, aunque su movimiento vaya
        // después por su id, así que la venta se lleva sus 100 € y gana 9 €.
        val compras = listOf(compra("z", "2026-01-20", "100.00", WORLD, "1"), venta("a", "2026-01-20", "109.00", "1"))
        val estado = Tenencia(Persona.P1, WORLD, emptyList(), compras, emptyList()).estado(hoy)
        assertEquals(Dinero.CERO, estado.invertido)
        assertEquals(euros("9.00"), estado.realizada)
    }

    @Test
    fun laVentaDeUnaNotificacionVaIgual() {
        // «Venta de valores · IE00B4L5Y983 …, 4 participaciones a 100 €»: entran 399 € (400 menos el euro de comisión).
        // De los 800 € de las 10 a 80 € salen 320 €; lo ganado son 79 €.
        val world = Fondo(WORLD, "EUNL", "iShares Core MSCI World", Indice.WORLD, BigDecimal("0.20"))
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"))
        val historico = precios(precio(WORLD, "2026-01-02", "100"))
        val notificacion = mov("v", "2026-01-20", "399.00", descripcion = "Venta de valores · IE00B4L5Y983 iShares Core MSCI World, 4 participaciones a 100 €")
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, listOf(notificacion), partida, emptyList(), historico, emptyList(), listOf(world))
        val ana = Valoracion.valorar(hoy, partida, compras, historico).p1
        assertEquals(euros("480.00"), ana.invertido)
        assertEquals(euros("600.00"), ana.valor)
        assertEquals(euros("79.00"), ana.realizada)
    }

    @Test
    fun laRentabilidadAnualSigueConElDineroQueEntraYSale() {
        // La TIR cuenta lo cobrado como dinero que vuelve (−599 € el día de la venta), no el coste de lo vendido.
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"))
        val compras = listOf(venta("v", "2026-01-20", "599.00", "4"))
        val historico = precios(precio(WORLD, "2026-01-02", "80"))
        val aportaciones = Tir.aportaciones(setOf(Persona.P1), partida, compras, historico, hoy)!!
        assertEquals(listOf(Aportacion(d("2026-01-02"), euros("800.00")), Aportacion(d("2026-01-20"), euros("-599.00"))), aportaciones)
    }

    private fun ValoracionPersona.participaciones(): BigDecimal = etfs.fold(BigDecimal.ZERO) { s, e -> s + e.participaciones }
}
