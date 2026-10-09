package es.carteraconjunta.core.avisos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.avisos.AvisoInteligente.CargoRepetido
import es.carteraconjunta.core.avisos.AvisoInteligente.GastoFueraDeLoNormal
import es.carteraconjunta.core.avisos.AvisoInteligente.NominaRecibida
import es.carteraconjunta.core.avisos.AvisoInteligente.PresupuestoAlcanzado
import es.carteraconjunta.core.avisos.AvisoInteligente.ReciboMasCaro
import es.carteraconjunta.core.avisos.AvisoInteligente.SaldoEnNegativo
import es.carteraconjunta.core.avisos.Hogar.HOY
import es.carteraconjunta.core.avisos.Hogar.hace
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/** Cuántos avisos salen al día, en qué orden, sin repetir ninguno, y cuándo se callan. Datos inventados. */
class TopeDiarioTest {

    private val mes = YearMonth.from(HOY)
    private val saldo = SaldoEnNegativo("casa", mes, HOY.plusDays(6), Dinero(-12_050), Dinero(30_000))
    private val superado = PresupuestoAlcanzado(Vista.TOTAL, Categoria.RESTAURANTES, mes, 100, Dinero(31_200), Dinero(30_000), 104, HOY)
    private val repetido = CargoRepetido("casa", "MERCADONA AVDA. GOYA", Dinero(3_785), listOf(hace(1), HOY), "mercadona avda")
    private val fuera = GastoFueraDeLoNormal("casa", HOY, "MEDIAMARKT ZARAGOZA", Categoria.COMPRAS, Dinero(40_000), Dinero(2_450), false)
    private val recibo = ReciboMasCaro("ana", hace(1), "STREAMFLIX.COM", Categoria.SUSCRIPCIONES, Dinero(1_399), Dinero(1_299), false, "streamflix")
    private val al80 = PresupuestoAlcanzado(Vista.TOTAL, Categoria.SUPERMERCADO, mes, 80, Dinero(24_500), Dinero(30_000), 81, HOY)
    private val nomina = NominaRecibida("ana", HOY, "NOMINA TALLERES DEL EBRO SL", Dinero(224_000))

    /** Desordenados a propósito. */
    private val todos = listOf(nomina, recibo, al80, fuera, saldo, repetido, superado)

    @Test
    fun loMasImportantePrimero() {
        val orden = TopeDiario.repartir(todos, emptySet(), enviadosHoy = 0, maximo = todos.size).sueltos
        assertEquals(listOf(saldo, superado, repetido, fuera, recibo, al80, nomina), orden)
    }

    @Test
    fun comoMuchoTresSueltosAlDiaYLosDemasJuntos() {
        val reparto = TopeDiario.repartir(todos, emptySet(), enviadosHoy = 0)
        assertEquals(listOf(saldo, superado, repetido), reparto.sueltos)
        assertEquals(listOf(fuera, recibo, al80, nomina), reparto.juntos)

        // Si hoy ya han salido dos, solo cabe uno suelto.
        val conDos = TopeDiario.repartir(todos, emptySet(), enviadosHoy = 2)
        assertEquals(listOf(saldo), conDos.sueltos)
        assertEquals(6, conDos.juntos.size)

        // Con los tres de hoy ya fuera, todo va junto.
        val conTres = TopeDiario.repartir(todos, emptySet(), enviadosHoy = 3)
        assertTrue(conTres.sueltos.isEmpty())
        assertEquals(7, conTres.juntos.size)
        assertEquals(todos.size, TopeDiario.repartir(todos, emptySet(), enviadosHoy = 9).juntos.size)
    }

    @Test
    fun ningunAvisoSeDaDosVeces() {
        val dichas = setOf(saldo.clave, fuera.clave)
        val reparto = TopeDiario.repartir(todos + todos, dichas, enviadosHoy = 0, maximo = 10)
        assertEquals(listOf(superado, repetido, recibo, al80, nomina), reparto.sueltos)
        assertTrue(TopeDiario.repartir(todos, todos.map { it.clave }.toSet(), enviadosHoy = 0).vacio)
    }

    @Test
    fun pasarDelLimiteDejaDichoElOchentaPorCiento() {
        val del80 = superado.copy(umbral = 80, gastado = Dinero(24_100), porcentaje = 80)
        // Si llegan los dos a la vez, sale solo el de pasarse.
        val reparto = TopeDiario.repartir(listOf(del80, superado), emptySet(), enviadosHoy = 0)
        assertEquals(listOf(superado), reparto.sueltos)
        assertEquals(setOf(superado.clave, del80.clave), reparto.claves)
        // Y si ya se avisó de pasarse, el 80 % que vuelva (tras una devolución) tampoco sale.
        assertTrue(TopeDiario.repartir(listOf(del80), reparto.claves, enviadosHoy = 0).vacio)
        // Pero tras avisar del 80 %, pasarse sí es noticia.
        assertEquals(listOf(superado), TopeDiario.repartir(listOf(superado), setOf(del80.clave), enviadosHoy = 0).sueltos)
    }

    @Test
    fun laPrimeraRevisionNoAvisaDeNada() {
        val d = AvisosInteligentes.decidir(todos, primeraVez = true, llegaHistorial = false)
        assertTrue(d.avisar.isEmpty())
        assertEquals(todos, d.callar)
    }

    @Test
    fun conElPrimerHistorialDeUnaCuentaSeCallanElSaldoYLosPresupuestos() {
        val d = AvisosInteligentes.decidir(todos, primeraVez = false, llegaHistorial = true)
        assertEquals(listOf(nomina, recibo, fuera, repetido), d.avisar)
        assertEquals(listOf(al80, saldo, superado), d.callar)
        assertEquals(todos, AvisosInteligentes.decidir(todos, primeraVez = false, llegaHistorial = false).avisar)
    }

    @Test
    fun lasClavesDicenDeQueSituacionSeHabla() {
        assertEquals("saldo:casa:2026-10", saldo.clave)
        assertEquals("saldo:casa:2026-10:peor", saldo.copy(antes = Dinero(-5_000)).clave)
        assertEquals("presupuesto:total:restaurantes:2026-10:100", superado.clave)
        assertEquals("presupuesto:total:todos:2026-10:80", al80.copy(categoria = null).clave)
        assertEquals("repetido:casa:mercadona avda:3785:${hace(1)}", repetido.clave)
        assertEquals("recibo:ana:streamflix:1399", recibo.clave)
        assertEquals("nomina:ana:$HOY:224000", nomina.clave)
    }
}
