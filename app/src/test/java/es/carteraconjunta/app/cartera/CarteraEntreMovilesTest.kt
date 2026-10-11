package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.app.sincronizacion.Movil
import es.carteraconjunta.app.sincronizacion.ServicioDePrueba
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Con los mismos datos, los dos móviles dan las mismas cifras al céntimo. Dos móviles enteros, cada uno con su base de
 * datos en memoria, que se ponen al día por el buzón cifrado: cada uno mete lo suyo (su partida, sus planes, lo que lee
 * de su banco y, uno solo, los cierres de EODHD), deduce las compras por su cuenta y se pasan los cambios. Después de
 * sincronizar y recalcular en los dos, Inicio enseña lo mismo en las cuatro vistas.
 *
 * Datos inventados: Ana (persona 1) en el móvil A y Luis (persona 2) en el móvil B.
 *
 * - Ana apuntó el viernes 2 de octubre lo que tenía: 12,5 del MSCI World a 80 € y 2 del S&P 500 a 400 €. Tiene un plan
 *   de 50 € al World los lunes y otro de 25 € al S&P 500 los jueves. La ejecución del jueves 8 la apunta el banco el
 *   viernes 9.
 * - Luis apuntó el miércoles 7 sus 6,5 del MSCI Europe a 70 €, con la compra de su plan de ese día (40 €) ya dentro.
 *   El banco apunta esa compra el jueves 8: no es una compra nueva.
 * - Luis cuadra hoy el S&P 500 de Ana en su móvil con lo que pone Trade Republic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CarteraEntreMovilesTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(java.util.Base64.getEncoder().encodeToString(ByteArray(32) { (it * 5 + 9).toByte() }))
    private val hoy = LocalDate.parse("2026-10-09")

    private val world = Fondo("IE00B4L5Y983", "EUNL", "MSCI World inventado", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo("IE00B5BMR087", "SXR8", "S&P 500 inventado", Indice.SP500, BigDecimal("0.07"))
    private val europa = Fondo("IE00B4K48X80", "EUNK", "MSCI Europe inventado", Indice.EUROPE, BigDecimal("0.12"))

    @Before
    fun emparejar() {
        a.emparejados.guardar(Emparejado(b.id, clave))
        b.emparejados.guardar(Emparejado(a.id, clave))
    }

    @After
    fun cerrar() {
        a.cerrar()
        b.cerrar()
    }

    private fun cartera(m: Movil) = RepositorioCartera(m.db, { m.id }, { m.reloj++ })
    private fun inversiones(m: Movil) = RepositorioInversiones(m.db, { m.id }, { m.reloj++ })
    private fun precios(m: Movil) = RepositorioPrecios(m.db, { m.id }, { m.reloj++ })
    private fun movimientos(m: Movil) = RepositorioMovimientos(m.db, { m.id }, { m.reloj++ })
    private fun panel(m: Movil) = RepositorioPanel(m.db, { m.id }, { m.reloj++ })

    /** Pasadas alternas por el buzón hasta que ninguno de los dos tiene nada que bajar ni que subir. */
    private fun porElBuzon() {
        repeat(8) {
            val ra = a.sincronizador.porBuzon(servicio)!!
            val rb = b.sincronizador.porBuzon(servicio)!!
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Los móviles siguen subiendo o bajando bloques")
    }

    /** Lo que hace cada móvil tras leer el banco o recibir cambios: categorías y compras (`alCambiarMovimientos`). */
    private suspend fun recalcular(m: Movil) {
        movimientos(m).recalcular()
        inversiones(m).recalcular()
    }

    private fun cuenta(m: Movil, id: String, titular: String, saldoCentimos: Long, banco: String = "Trade Republic") = m.insertar(
        "accounts",
        mapOf(
            "id" to id, "bank" to banco, "country" to "DE", "name" to "Cuenta inventada", "currency" to "EUR",
            "owner" to titular, "connected_by" to if (titular == "p2") "p2" else "p1", "balance_cents" to saldoCentimos,
            "status" to "activa", "identification_hash" to "hash-$id", "actualizado_en" to m.reloj++, "origen" to m.id,
            "borrado" to false, "ajustes_en" to 0L, "ajustes_origen" to "",
        ),
    )

    /** Una salida de Trade Republic, como llega del banco: sin categoría y, si el banco no lo da, sin concepto. */
    private fun salida(m: Movil, cuenta: String, id: String, fecha: String, centimos: Long, concepto: String = "", codigo: String? = null) = m.insertar(
        "movements",
        mapOf(
            "account_id" to cuenta, "id" to id, "date" to fecha, "amount_cents" to -centimos, "description" to concepto,
            "counterparty" to null, "source" to "banco", "category" to null, "category_source" to null, "pair_id" to null,
            "actualizado_en" to m.reloj++, "origen" to m.id, "borrado" to false, "bank_code" to codigo,
        ),
    )

    private fun plan(id: String, persona: Persona, fondo: Fondo, centimos: Long, dia: Int) =
        Plan(id, persona, fondo.isin, Dinero(centimos), dia, LocalDate.parse("2026-06-01"), null, OrigenPlan.MANUAL)

    private fun partida(persona: Persona, fondo: Fondo, participaciones: String, precio: String, fecha: String) =
        Participaciones(persona, fondo.isin, BigDecimal(participaciones), BigDecimal(precio), LocalDate.parse(fecha), OrigenParticipaciones.MANUAL)

    /** Cierres inventados de los días de Xetra del 28 de septiembre al 8 de octubre: el de hoy aún no ha llegado. */
    private fun cierres(): List<Precio> {
        val dias = listOf("2026-09-28", "2026-09-29", "2026-09-30", "2026-10-01", "2026-10-02", "2026-10-05", "2026-10-06", "2026-10-07", "2026-10-08")
        val world = listOf("100.10", "100.40", "99.80", "100.90", "101.30", "101.10", "102.00", "102.45", "102.15")
        val sp500 = listOf("498.20", "500.00", "502.35", "501.10", "503.80", "505.00", "504.60", "507.25", "506.90")
        val europa = listOf("75.20", "75.05", "75.60", "76.10", "75.90", "76.30", "76.75", "76.40", "76.95")
        return dias.indices.flatMap { i ->
            val dia = LocalDate.parse(dias[i])
            listOf(
                Precio(this.world.isin, dia, BigDecimal(world[i]), FuentePrecio.EODHD),
                Precio(this.sp500.isin, dia, BigDecimal(sp500[i]), FuentePrecio.EODHD),
                Precio(this.europa.isin, dia, BigDecimal(europa[i]), FuentePrecio.EODHD),
            )
        }
    }

    /** Las cifras de Inicio de las cuatro vistas, calculadas como las calcula su pestaña. */
    private suspend fun cifrasDeInicio(m: Movil): Map<Vista, CifrasPanel> {
        val datos = panel(m).leerDatos()
        val nombres = m.db.cartera().fondos().associate { it.isin to it.name }
        val valoracion = Panel.valorar(datos, hoy)
        return Vista.entries.associateWith { Panel.cifras(valoracion, datos.cuentas, it, nombres) }
    }

    @Test
    fun conLasMismasTablasLosDosMovilesDanLasMismasCifrasAlCentimo() = runBlocking {
        // Cada móvil empieza con lo suyo: A lee la cuenta de Ana y la conjunta, B la de Luis.
        cuenta(a, "tr-p1", "p1", 31_250)
        cuenta(a, "ibercaja", "conjunta", 1_250_075, banco = "Ibercaja Banco")
        cuenta(b, "tr-p2", "p2", 18_040)
        porElBuzon()

        cartera(a).guardarFondo(world)
        cartera(a).guardarFondo(sp500)
        cartera(a).guardarParticipaciones(partida(Persona.P1, world, "12.5", "80", "2026-10-02"))
        cartera(a).guardarParticipaciones(partida(Persona.P1, sp500, "2", "400", "2026-10-02"))
        cartera(a).guardarPlan(plan("plan-world", Persona.P1, world, 5_000, 1))
        cartera(a).guardarPlan(plan("plan-sp500", Persona.P1, sp500, 2_500, 4))
        salida(a, "tr-p1", "h:ana-0928", "2026-09-28", 5_000)
        salida(a, "tr-p1", "h:ana-1005", "2026-10-05", 5_000)
        salida(a, "tr-p1", "h:ana-1009", "2026-10-09", 2_500)
        // Solo A tiene la clave de EODHD: los cierres llegan a B por el buzón.
        precios(a).guardar(cierres())

        cartera(b).guardarFondo(europa)
        cartera(b).guardarParticipaciones(partida(Persona.P2, europa, "6.5", "70", "2026-10-07"))
        cartera(b).guardarPlan(plan("plan-europa", Persona.P2, europa, 4_000, 3))
        salida(b, "tr-p2", "h:luis-0930", "2026-09-30", 4_000)
        salida(b, "tr-p2", "h:luis-1008", "2026-10-08", 4_000)

        // Cada uno deduce sus compras con lo que tiene, antes de saber nada del otro.
        recalcular(a)
        recalcular(b)
        porElBuzon()
        // B cuadra hoy el S&P 500 de Ana con lo que pone Trade Republic (la compra del jueves ya va dentro).
        cartera(b).guardarCuadres(listOf(Cuadre(Persona.P1, sp500.isin, hoy, BigDecimal("2.049321"))))
        // Lo que llega del otro móvil vuelve a categorizar y a deducir, en los dos, hasta que no cambia nada.
        repeat(3) {
            recalcular(a)
            recalcular(b)
            porElBuzon()
        }

        // Las mismas tablas…
        for (tabla in listOf("purchases", "holdings", "share_checks", "prices", "plans", "movements", "accounts")) {
            assertEquals(tabla, a.volcar(tabla), b.volcar(tabla))
        }
        // …dan las mismas cifras, al céntimo, en las cuatro vistas.
        val enA = cifrasDeInicio(a)
        val enB = cifrasDeInicio(b)
        for (vista in Vista.entries) assertEquals(vista.name, enA.getValue(vista), enB.getValue(vista))

        // Y son las de verdad. Ana: 12,5 + 50 / 101,10 del World y las 2,049321 del cuadre, al cierre del 8.
        val compras = panel(a).leerDatos().compras.associateBy { it.movimientoId }
        assertEquals(setOf("h:ana-1005", "h:ana-1009"), compras.keys)
        // La compra del jueves 8 la apunta el banco el viernes 9: es del día 8, con el cierre del día 8.
        assertEquals(LocalDate.parse("2026-10-08"), compras.getValue("h:ana-1009").fecha)
        assertEquals(BigDecimal("506.90"), compras.getValue("h:ana-1009").precio)
        assertEquals(BigDecimal("0.494560"), compras.getValue("h:ana-1005").participaciones)
        val ana = enA.getValue(Vista.P1)
        // World: 12,994560 × 102,15 = 1.327,39 €; S&P 500: 2,049321 × 506,90 = 1.038,80 €.
        assertEquals(Dinero(132_739 + 103_880), ana.valor)
        // 1.000 € y 800 € de partida, más las dos compras de 50 € y 25 €.
        assertEquals(Dinero(100_000 + 80_000 + 5_000 + 2_500), ana.invertido)
        // Luis: la compra del miércoles 7 ya va en su partida de ese día. 6,5 × 76,95 = 500,18 €.
        val luis = enA.getValue(Vista.P2)
        assertEquals(Dinero(50_018), luis.valor)
        assertEquals(Dinero(45_500), luis.invertido)
        assertTrue(luis.etfs.none { it.sinPrecio })
        assertEquals(ana.valor + luis.valor, enA.getValue(Vista.TOTAL).valor)
        assertEquals(Dinero(31_250 + 18_040 + 1_250_075) + ana.valor + luis.valor, enB.getValue(Vista.TOTAL).patrimonio)
    }

    @Test
    fun antesDeQueLleguenLosCierresUnEtfCuentaACosteYAlLlegarCuadra() = runBlocking {
        // Luis da de alta su ETF; A, que tiene la clave de EODHD, aún no ha bajado sus cierres.
        cartera(b).guardarFondo(europa)
        cartera(b).guardarParticipaciones(partida(Persona.P2, europa, "6.5", "70", "2026-10-09"))
        porElBuzon()
        val sinCierres = cifrasDeInicio(b).getValue(Vista.P2)
        assertTrue(sinCierres.etfs.single().sinPrecio)
        assertEquals(sinCierres.invertido, sinCierres.valor)

        // A los baja: hasta la siguiente pasada por el buzón, solo A los tiene y los dos móviles no dan lo mismo.
        precios(a).guardar(cierres())
        assertNotEquals(cifrasDeInicio(a).getValue(Vista.P2).valor, cifrasDeInicio(b).getValue(Vista.P2).valor)

        // En cuanto se pasan los cambios, los dos dan lo mismo y ya no hay nada a coste.
        porElBuzon()
        recalcular(a)
        recalcular(b)
        porElBuzon()
        assertEquals(cifrasDeInicio(a), cifrasDeInicio(b))
        assertEquals(Dinero(50_018), cifrasDeInicio(b).getValue(Vista.P2).valor)
    }

    @Test
    fun unaCompraQueVaASuEtfPorElConceptoDaLoMismoEnLosDosMoviles() = runBlocking {
        // Luis no tiene ningún plan dado de alta. El banco da el concepto de dos de sus salidas: la ejecución de un plan
        // del MSCI Europe con sus participaciones y su precio, y una compra suelta del S&P 500, que solo ha dado de alta
        // Ana, sin cifras y con el código de una compra de valores. La tercera es otra compra de valores sin concepto.
        cuenta(a, "tr-p1", "p1", 31_250)
        cuenta(b, "tr-p2", "p2", 18_040)
        porElBuzon()
        cartera(a).guardarFondo(world)
        cartera(a).guardarFondo(sp500)
        precios(a).guardar(cierres())
        cartera(b).guardarFondo(europa)
        // 0,524109 × 76,32 = 40,0000 €.
        salida(b, "tr-p2", "h:luis-1007", "2026-10-07", 4_000, "Sparplanausführung IE00B4K48X80 iShares MSCI Europe, Menge 0,524109, Kurs 76,32 EUR")
        salida(b, "tr-p2", "h:luis-1008", "2026-10-08", 30_000, "Buy trade IE00B5BMR087 iShares Core S&P 500", codigo = "SETT/TRAD")
        salida(b, "tr-p2", "h:luis-1009", "2026-10-09", 2_000, codigo = "SETT/TRAD")

        recalcular(b)
        porElBuzon()
        repeat(3) {
            recalcular(a)
            recalcular(b)
            porElBuzon()
        }

        for (tabla in listOf("purchases", "prices", "plans", "movements", "funds")) {
            assertEquals(tabla, a.volcar(tabla), b.volcar(tabla))
        }
        val enA = cifrasDeInicio(a)
        for (vista in Vista.entries) assertEquals(vista.name, enA.getValue(vista), cifrasDeInicio(b).getValue(vista))

        val compras = panel(a).leerDatos().compras.associateBy { it.movimientoId }
        // La del plan, con las participaciones y el precio del concepto, que son los de verdad.
        val europaDeLuis = compras.getValue("h:luis-1007")
        assertEquals(europa.isin, europaDeLuis.isin)
        assertEquals(BigDecimal("0.524109"), europaDeLuis.participaciones)
        assertEquals(BigDecimal("76.32"), europaDeLuis.precio)
        // La suelta, al S&P 500 con el cierre del día 8 y sin el euro de comisión: 299 / 506,90.
        val sp500DeLuis = compras.getValue("h:luis-1008")
        assertEquals(sp500.isin, sp500DeLuis.isin)
        assertEquals(BigDecimal("0.589860"), sp500DeLuis.participaciones)
        // La que no dice qué compró queda sin ETF, a coste.
        assertEquals(null, compras.getValue("h:luis-1009").isin)
    }
}
