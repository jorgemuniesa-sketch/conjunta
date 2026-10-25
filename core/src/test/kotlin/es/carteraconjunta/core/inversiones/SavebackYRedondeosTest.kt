package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.FormularioCuadre
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.cuadre
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * El Saveback y los redondeos a un ETF elegido (ver *Saveback y redondeos* en docs/PLAN.md). Ana tiene un plan de 32,50 €
 * los lunes en el World y Trade Republic le invierte 15 € de Saveback al mes y algún redondeo. Todo inventado.
 */
class SavebackYRedondeosTest {

    private val world = Fondo(WORLD, "EUNL", "iShares Core MSCI World", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo(SP500, "SXR8", "iShares Core S&P 500", Indice.SP500, BigDecimal("0.07"))
    private val fondos = listOf(world, sp500)

    /** El World a 100 € todo noviembre (los lunes y el día 2, que es cuando llega el Saveback). */
    private val historico = precios(
        precio(WORLD, "2026-10-30", "100"), precio(WORLD, "2026-11-02", "100"), precio(WORLD, "2026-11-09", "100"),
        precio(WORLD, "2026-11-16", "100"), precio(WORLD, "2026-11-23", "100"), precio(WORLD, "2026-11-30", "100"),
    )
    private val delPlan = plan("lunes", WORLD, "32.50", diaSemana = 1, inicio = "2026-01-05")
    private val partida = listOf(partida(WORLD, "10", "80", "2026-10-31"))

    /** Las ejecuciones del plan de noviembre, sin texto: 130 € en cuatro lunes. */
    private val ejecuciones = listOf("2026-11-09", "2026-11-16", "2026-11-23", "2026-11-30").map {
        mov("plan-$it", it, "-32.50")
    }
    private val saveback = SavebackYRedondeos.Saveback(Persona.P1, d("2026-11-02"), euros("15.00"))

    private fun deducir(
        movimientos: List<Movimiento> = ejecuciones,
        etf: String? = WORLD,
        savebacks: List<SavebackYRedondeos.Saveback> = listOf(saveback),
        planes: List<Plan> = listOf(delPlan),
        partidas: List<Participaciones> = partida,
        existentes: List<Compra> = emptyList(),
    ) = ComprasAutomaticas.deducir(
        Persona.P1, CUENTAS, movimientos, partidas, planes, historico, existentes, fondos,
        etfSaveback = etf, savebacks = savebacks,
    )

    @Test
    fun elSavebackEntraConInvertidoCeroYLasParticipacionesDeSuCierre() {
        val c = deducir().single { SavebackYRedondeos.esSaveback(it) }
        assertEquals("saveback:2026-11-02:1500", c.movimientoId)
        assertEquals(WORLD, c.isin)
        assertEquals(Dinero.CERO, c.importe)
        assertEquals(d("2026-11-02"), c.fecha)
        assertEquals(BigDecimal("0.150000"), c.participaciones)
        assertEquals(BigDecimal("100"), c.precio)
        assertNull(c.planId)
        assertEquals(euros("15.00"), SavebackYRedondeos.importeDe(c))
        assertEquals(euros("15.00"), SavebackYRedondeos.entrado(c))
    }

    @Test
    fun cuentaComoGananciaYNoComoDineroInvertido() {
        // 10 participaciones de partida a 80 € (800 €), 1,3 del plan (130 €) y 0,15 del Saveback, todas a 100 €: valen
        // 1.145 € y Ana ha puesto 930 €. Los 15 € del Saveback son ganancia, como los 200 € que ha subido la partida.
        val compras = deducir()
        val ana = Valoracion.valorar(d("2026-11-30"), partida, compras, historico).p1
        assertEquals(euros("930.00"), ana.invertido)
        assertEquals(euros("1145.00"), ana.valor)
        assertEquals(euros("215.00"), ana.ganancia)
    }

    @Test
    fun apagadoNoEntraNadaYElRedondeoQuedaSinAsignar() {
        val redondeo = mov("r1", "2026-11-12", "-0.73", descripcion = "Redondeo del plan de inversión")
        val compras = deducir(ejecuciones + redondeo, etf = null)
        assertTrue(compras.none { SavebackYRedondeos.esSaveback(it) })
        val r = compras.single { it.movimientoId == "r1" }
        assertNull(r.isin)
        assertEquals(euros("0.73"), r.importe)
    }

    @Test
    fun conElAjusteElRedondeoVaAlEtfElegidoSinComision() {
        val redondeo = mov("r1", "2026-11-16", "-0.73", descripcion = "Redondeo del plan de inversión")
        val r = deducir(ejecuciones + redondeo).single { it.movimientoId == "r1" }
        assertEquals(WORLD, r.isin)
        assertEquals(euros("0.73"), r.importe)
        // Sin el euro de comisión de una compra suelta: 0,73 € a 100 €.
        assertEquals(BigDecimal("0.007300"), r.participaciones)
        assertEquals(MotivoEtf.Redondeo, MotivoEtf.de(r, redondeo, fondos, listOf(delPlan)))
    }

    @Test
    fun loQueDiceElConceptoGanaAlAjuste() {
        val redondeo = mov("r1", "2026-11-16", "-0.73", descripcion = "Round up · IE00B5BMR087 iShares Core S&P 500")
        val r = deducir(ejecuciones + redondeo).single { it.movimientoId == "r1" }
        assertEquals(SP500, r.isin)
        // A mano gana a todo.
        val aMano = r.copy(isin = SP500, asignadaPor = AsignacionCompra.MANUAL)
        val otra = mov("r2", "2026-11-17", "-0.40", descripcion = "Redondeo del plan de inversión")
        val manual = Compra("r2", Persona.P1, SP500, null, d("2026-11-17"), euros("0.40"), null, null, null, AsignacionCompra.MANUAL)
        val compras = deducir(ejecuciones + redondeo + otra, existentes = listOf(aMano, manual))
        assertEquals(SP500, compras.single { it.movimientoId == "r2" }.isin)
    }

    @Test
    fun elMotivoDeUnSavebackLoDice() {
        val c = deducir().single { SavebackYRedondeos.esSaveback(it) }
        assertEquals(MotivoEtf.Saveback, MotivoEtf.de(c, null, fondos, listOf(delPlan)))
    }

    @Test
    fun conElSavebackElCuadreDelMesNoSeAparta() {
        // En Trade Republic Ana tiene 10 + 1,3 del plan + 0,15 del Saveback = 11,45 participaciones.
        val reales = BigDecimal("11.45")
        fun diferencia(compras: List<Compra>): Boolean {
            val estado = Tenencia(Persona.P1, WORLD, partida, compras, emptyList()).estado(d("2026-11-30"))
            return FormularioCuadre.diferencia(estado.participaciones, estado.compradas, reales).grande
        }
        // Sin el ajuste se aparta 0,15 de 1,3 estimadas (más del 5 %): parecía que faltaba una compra.
        assertTrue(diferencia(deducir(etf = null)))
        assertFalse(diferencia(deducir()))
    }

    @Test
    fun noEntraLoDeAntesDeLaPartidaNiLoRepetido() {
        val antes = SavebackYRedondeos.Saveback(Persona.P1, d("2026-10-02"), euros("12.40"))
        val delDia = SavebackYRedondeos.Saveback(Persona.P1, d("2026-10-31"), euros("9.10"))
        // Android vuelve a dar la notificación al día siguiente: la misma, no otro Saveback.
        val repetido = saveback.copy(fecha = d("2026-11-03"))
        val deLuis = SavebackYRedondeos.Saveback(Persona.P2, d("2026-11-02"), euros("7.00"))
        val compras = deducir(savebacks = listOf(antes, delDia, saveback, repetido, deLuis)).filter { SavebackYRedondeos.esSaveback(it) }
        assertEquals(listOf("saveback:2026-11-02:1500"), compras.map { it.movimientoId })
        // Un mes después, el mismo importe es otro Saveback.
        val diciembre = saveback.copy(fecha = d("2026-12-02"))
        assertEquals(2, deducir(savebacks = listOf(saveback, diciembre)).count { SavebackYRedondeos.esSaveback(it) })
    }

    @Test
    fun siElBancoDaElSavebackComoSalidaNoSeCuentaDosVeces() {
        val delBanco = mov("sb", "2026-11-03", "-15.00", descripcion = "Saveback")
        val compras = deducir(ejecuciones + delBanco)
        assertTrue(compras.none { SavebackYRedondeos.esSaveback(it) })
        val c = compras.single { it.movimientoId == "sb" }
        assertEquals(WORLD, c.isin)
        assertEquals(BigDecimal("0.150000"), c.participaciones)
    }

    @Test
    fun sinCierreCuentaACosteQueEsCero() {
        val c = ComprasAutomaticas.deducir(
            Persona.P1, CUENTAS, emptyList(), emptyList(), emptyList(), HistoricoPrecios.VACIO,
            etfSaveback = WORLD, savebacks = listOf(saveback),
        ).single()
        assertNull(c.participaciones)
        assertEquals(Dinero.CERO, c.importe)
        assertEquals(Dinero.CERO, Valoracion.valorar(d("2026-11-30"), emptyList(), listOf(c), HistoricoPrecios.VACIO).p1.valor)
    }

    @Test
    fun losRedondeosYElSavebackNoSeDetectanComoPlan() {
        val redondeos = (0..3).map {
            mov("r$it", d("2026-11-02").plusWeeks(it.toLong()).toString(), "-0.50", descripcion = "Redondeo del plan de inversión")
        }
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, redondeos, emptyList(), emptyList(), HistoricoPrecios.VACIO)
        assertEquals(emptyList<Plan>(), DeteccionPlanes.proponer(Persona.P1, CUENTAS, redondeos, compras, emptyList()))
        // La misma racha sin texto sí es un plan.
        val sinTexto = redondeos.map { it.copy(descripcion = "", categoria = Categoria.OTROS_GASTOS) }
        assertEquals(1, DeteccionPlanes.proponer(Persona.P1, CUENTAS, sinTexto, emptyList(), emptyList()).size)
    }

    @Test
    fun enComoVaLaBolsaElSavebackVaConLoAportadoYNoEsGanancia() {
        val compras = deducir()
        val mes = Mercado.calcular(PeriodoMercado.MES, setOf(Persona.P1), partida, compras, emptyList(), historico, d("2026-11-30"))!!
        // Con el precio quieto el mercado no ha hecho nada; lo aportado son los 130 € del plan y los 15 € regalados.
        assertEquals(Dinero.CERO, mes.ganancia)
        assertEquals(euros("145.00"), mes.aportado)
        // La pantalla lo dice por separado: 130 € vuestros y 15 € que regala Trade Republic.
        assertEquals(euros("15.00"), mes.regalado)
        assertEquals(euros("130.00"), mes.aportadoVuestro)
    }

    @Test
    fun losAjustesSeLeenDeSharedSettings() {
        val ajustes = mapOf(
            "cartera.saveback.etf:p1" to WORLD,
            "cartera.saveback.etf:p2" to " ",
            saveback.id to "1500",
            "cartera.saveback:p3:2026-11-02:100" to "1",
            "cartera.saveback:p1:no-es-fecha:100" to "1",
            "cartera.saveback:p1:2026-11-02:0" to "1",
            "movimientos.algo" to "x",
        )
        assertEquals(mapOf(Persona.P1 to WORLD), SavebackYRedondeos.etfs(ajustes))
        assertEquals(listOf(saveback), SavebackYRedondeos.savebacks(ajustes))
        assertEquals("cartera.saveback:p1:2026-11-02:1500", saveback.id)
        assertEquals("cartera.saveback.etf:p2", SavebackYRedondeos.idEtf(Persona.P2))
    }
}
