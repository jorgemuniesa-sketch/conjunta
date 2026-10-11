package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.ParteDeCifra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Lo que enseña la pantalla de cada cifra de «Este mes»: sus movimientos suman exactamente la cifra tocada, con las
 * reglas de *Totales* (traspasos fuera, devoluciones restando, inversión aparte). Cifras hechas a mano. Sin Android.
 * Datos inventados.
 */
class CifraEnVistaTest {

    private val octubre = YearMonth.of(2026, 10)

    private fun cuenta(id: String, titular: Titular, banco: String = "Banco Inventado") = Cuenta(
        id = id, banco = banco, pais = "ES", nombre = "Cuenta $id", ibanUltimos4 = null, moneda = "EUR",
        titular = titular, conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
        estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "hash-$id",
    )

    private fun mov(cuenta: String, id: String, dia: Int, centimos: Long, texto: String, categoria: Categoria?, par: String? = null) = Movimiento(
        cuentaId = cuenta, id = id, fecha = octubre.atDay(dia), importe = Dinero(centimos), descripcion = texto,
        contraparte = null, origen = OrigenMovimiento.BANCO, categoria = categoria,
        origenCategoria = categoria?.let { OrigenCategoria.AUTO }, parId = par,
    )

    private val cuentas = listOf(
        cuenta("casa", Titular.CONJUNTA),
        cuenta("tr-ana", Titular.P1, "Trade Republic"),
        cuenta("tr-luis", Titular.P2, "Trade Republic"),
    )

    private val movimientos = listOf(
        mov("casa", "n", 1, 200_000, "NOMINA EMPRESA INVENTADA", Categoria.NOMINA),
        mov("casa", "s1", 3, -8_000, "SUPER INVENTADO", Categoria.SUPERMERCADO),
        mov("casa", "s2", 9, -4_550, "SUPER INVENTADO", Categoria.SUPERMERCADO),
        // Se devuelven 20 € de la segunda compra: restan del súper.
        mov("casa", "s3", 10, 2_000, "DEVOLUCION SUPER INVENTADO", Categoria.SUPERMERCADO, "devolucion|casa|s2"),
        mov("casa", "x", 5, -1_234, "COSA SIN CLASIFICAR", null),
        mov("casa", "t1", 2, -10_000, "A TRADE REPUBLIC", Categoria.TRASPASO, "traspaso-1"),
        mov("tr-ana", "t2", 2, 10_000, "", Categoria.TRASPASO, "traspaso-1"),
        mov("tr-ana", "a1", 6, -5_000, "", Categoria.INVERSION),
        mov("tr-ana", "a2", 13, -2_500, "", Categoria.INVERSION),
        // El mismo id en la cuenta de Luis: su compra es de otro ETF.
        mov("tr-luis", "a1", 6, -4_000, "", Categoria.INVERSION),
        mov("tr-luis", "v", 20, 1_500, "", Categoria.INVERSION),
        mov("casa", "otro-mes", 30, -99_900, "SUPER INVENTADO", Categoria.SUPERMERCADO).copy(fecha = LocalDate.parse("2026-09-30")),
    )

    private val etfs = mapOf(("p1" to "a1") to "IE00INVENTADO1", ("p2" to "a1") to "IE00INVENTADO2")
    private val nombres = mapOf("IE00INVENTADO1" to "ETF Mundo Inventado")

    private fun cifra(c: CifraDelMes, vista: Vista = Vista.TOTAL) = calcularCifra(c, movimientos, cuentas, vista, octubre, etfs, nombres)

    private fun CifraEnVista.suma(): Dinero = porDia.flatMap { it.second }.map { it.importe }.suma()

    @Test
    fun losGastosSumanLaCifraDeEsteMesConLasDevolucionesRestando() {
        val gastos = cifra(CifraDelMes.GASTOS)
        // 80 + 45,50 − 20 de súper y 12,34 sin clasificar.
        assertEquals(Dinero(11_784), gastos.desglose.totales.gastos)
        assertEquals(-gastos.desglose.totales.gastos, gastos.suma())
        assertEquals(4, gastos.cantidad)
        assertEquals(mapOf(Categoria.SUPERMERCADO to Dinero(10_550), Categoria.OTROS_GASTOS to Dinero(1_234)), gastos.desglose.totales.gastosPorCategoria)
        assertEquals(Dinero(2_000), gastos.desglose.devueltoDeGastos)
        // Del día más reciente al más antiguo.
        assertEquals(listOf(10, 9, 5, 3), gastos.porDia.map { it.first.dayOfMonth })
    }

    @Test
    fun losIngresosSonLasEntradasSinTraspasosNiLoQueVuelveDeLaCartera() {
        val ingresos = cifra(CifraDelMes.INGRESOS)
        assertEquals(Dinero(200_000), ingresos.desglose.totales.ingresos)
        assertEquals(ingresos.desglose.totales.ingresos, ingresos.suma())
        assertEquals(1, ingresos.cantidad)
    }

    @Test
    fun elAhorroEsIngresosMenosGastosYSusMovimientosLoSuman() {
        val ahorro = cifra(CifraDelMes.AHORRO)
        assertEquals(Dinero(188_216), ahorro.desglose.totales.ahorro)
        assertEquals(ahorro.desglose.totales.ahorro, ahorro.suma())
        // Lo que no cuenta, aparte: el traspaso entra y sale lo mismo, y lo invertido va a la cartera.
        assertEquals(Dinero(10_000), ahorro.desglose.traspasosEntran)
        assertEquals(Dinero(10_000), ahorro.desglose.traspasosSalen)
        assertEquals(Dinero(11_500), ahorro.desglose.totales.invertido)
        assertEquals(Dinero(1_500), ahorro.desglose.vuelto)
    }

    @Test
    fun loInvertidoSaleDeCadaCuentaYDeCadaEtfYSumaLaCifra() {
        val invertido = cifra(CifraDelMes.INVERTIDO)
        assertEquals(Dinero(11_500), invertido.desglose.totales.invertido)
        assertEquals(-invertido.desglose.totales.invertido, invertido.suma())
        assertEquals(
            listOf(ParteDeCifra("tr-ana", Dinero(7_500), 2), ParteDeCifra("tr-luis", Dinero(4_000), 1)),
            invertido.porCuenta,
        )
        // Cada compra con el ETF de su persona, aunque los dos movimientos tengan el mismo id; la de 25 € aún sin ETF.
        assertEquals(
            listOf(
                ParteDeCifra<String?>("IE00INVENTADO1", Dinero(5_000), 1),
                ParteDeCifra<String?>("IE00INVENTADO2", Dinero(4_000), 1),
                ParteDeCifra<String?>(null, Dinero(2_500), 1),
            ),
            invertido.porEtf,
        )
        assertEquals(invertido.desglose.totales.invertido, invertido.porEtf.map { it.importe }.suma())
        // Lo que vuelve de la cartera se enseña aparte y no resta.
        assertEquals(listOf("v"), invertido.vueltaPorDia.flatMap { it.second }.map { it.id })
    }

    @Test
    fun cadaVistaSoloSumaSusCuentas() {
        val ana = cifra(CifraDelMes.INVERTIDO, Vista.P1)
        assertEquals(Dinero(7_500), ana.desglose.totales.invertido)
        assertEquals(listOf(ParteDeCifra("tr-ana", Dinero(7_500), 2)), ana.porCuenta)
        // En la vista conjunta no hay inversión ni ETF, y el traspaso a Trade Republic sale de la conjunta sin volver.
        val conjunta = cifra(CifraDelMes.TRASPASOS, Vista.CONJUNTA)
        assertEquals(listOf("t1"), conjunta.porDia.flatMap { it.second }.map { it.id })
        assertTrue(cifra(CifraDelMes.INVERTIDO, Vista.CONJUNTA).porEtf.isEmpty())
    }
}
