package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuestos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Ibercaja llama «Transferencia Interna» a todo (revisión del Tester visual, 25 de octubre de 2026). Un traspaso es solo
 * entre cuentas de la app y lo decide la cuenta de destino: lo que va a otra cuenta de la app no es un gasto grande ni
 * un recibo; lo que va a una cuenta de fuera (la hipoteca) sí cuenta como gasto. Cuentas e IBAN inventados.
 */
class TransferenciaInternaTest {

    private val conjunta = Casa.cuenta("conjunta", Titular.CONJUNTA, 1_500_000, banco = "Ibercaja Banco").copy(ibanUltimos4 = "1111")
    private val trAna = Casa.cuenta("tr-ana", Titular.P1, 300_000, banco = "Trade Republic").copy(ibanUltimos4 = "2222")
    private val cuentas = listOf(conjunta, trAna)
    private val aAna = "ES00 1234 1234 1234 1234 2222"
    private val hipoteca = "ES00 9999 9999 9999 9999 4444"
    private val otraDeFuera = "ES00 8888 8888 8888 8888 5555"
    private val hoy = LocalDate.parse("2026-10-10")
    private val meses = listOf("2026-06", "2026-07", "2026-08", "2026-09", "2026-10")

    private var n = 0
    private fun mov(cuenta: es.carteraconjunta.core.modelo.Cuenta, fecha: String, centimos: Long, texto: String, otra: String? = null) =
        Movimiento(cuenta.id, "t${n++}", LocalDate.parse(fecha), Dinero(centimos), texto, null, es.carteraconjunta.core.modelo.OrigenMovimiento.BANCO, null, null, null, cuentaOtraParte = otra)

    /** Cada mes: la compra, los 400 € a la hipoteca y los 1.000 € a Trade Republic; la nómina hasta septiembre. */
    private fun historia(conGastoDeFuera: Boolean): List<Movimiento> {
        val crudos = meses.flatMap { m ->
            listOf(
                mov(conjunta, "$m-05", -60_000, "COMPRA TARJ. 5402XXXXXXXX1234 SUPER INVENTADO"),
                mov(conjunta, "$m-02", -40_000, "Transferencia Interna 0000000100000067D834790", hipoteca),
                mov(conjunta, "$m-01", -100_000, "Transferencia Interna 0000000100000067I070710", aAna),
                mov(trAna, "$m-01", 100_000, "Transferencia recibida"),
            )
        } + meses.dropLast(1).map { mov(conjunta, "$it-28", 250_000, "NOMINA EMPRESA INVENTADA") } +
            listOfNotNull(mov(conjunta, "2026-10-03", -100_000, "Transferencia Interna 0000000100000067X000001", otraDeFuera).takeIf { conGastoDeFuera })
        return Categorizador.aplicar(crudos, cuentas, emptyList(), ReglasIniciales.reglas)
    }

    private fun destacados(movs: List<Movimiento>): List<Destacado> {
        val analisis = Analisis.calcular(movs, cuentas, Vista.TOTAL, YearMonth.from(hoy), hoy)
        return Destacados.calcular(
            analisis,
            Totales.deLaVista(movs, cuentas, Vista.TOTAL),
            Presupuestos.progreso(emptyList(), analisis.resumen, Vista.TOTAL, hoy),
            ProximosCargos.calcular(movs, cuentas, Vista.TOTAL, hoy),
        )
    }

    @Test
    fun laQueVaAOtraCuentaDeLaAppEsTraspasoYLaDeFueraEsGasto() {
        val movs = historia(conGastoDeFuera = true)
        val aTr = movs.filter { it.cuentaOtraParte == aAna }
        assertEquals(5, aTr.size)
        assertTrue(aTr.all { it.categoria == Categoria.TRASPASO })
        assertTrue(movs.filter { it.cuentaOtraParte == hipoteca }.none { it.categoria == Categoria.TRASPASO })
        // Octubre: la compra, la hipoteca y la de fuera; no los 1.000 € a Trade Republic.
        assertEquals(Dinero(200_000), Totales.delMes(movs, cuentas, Vista.TOTAL, YearMonth.from(hoy)).gastos)
    }

    @Test
    fun unTraspasoDeVerdadNoEsUnReciboYLaHipotecaSi() {
        val recibos = ProximosCargos.calcular(historia(conGastoDeFuera = false), cuentas, Vista.TOTAL, hoy).recibos
        assertTrue(recibos.none { it.importe == Dinero(100_000) })
        assertEquals(1, recibos.count { it.importe == Dinero(40_000) })
    }

    @Test
    fun unTraspasoDeVerdadNoEsUnGastoGrandeYUnaTransferenciaAFueraSi() {
        // Sin nada de fuera, los 1.000 € a Trade Republic del día 1 no son un gasto grande.
        assertTrue(destacados(historia(conGastoDeFuera = false)).none { it is Destacado.GastoGrande })
        // Los 1.000 € a una cuenta de fuera del día 3 sí: es un gasto.
        val grande = destacados(historia(conGastoDeFuera = true)).filterIsInstance<Destacado.GastoGrande>().single()
        assertEquals(Dinero(100_000), grande.importe)
        assertEquals(LocalDate.parse("2026-10-03"), grande.fecha)
    }
}
