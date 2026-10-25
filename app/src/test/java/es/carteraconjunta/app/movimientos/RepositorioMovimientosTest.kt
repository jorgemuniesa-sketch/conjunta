package es.carteraconjunta.app.movimientos

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.PorRevisar
import es.carteraconjunta.core.categorias.Motivo
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** Datos inventados: cuentas, importes y conceptos no son de nadie. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioMovimientosTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private var reloj = 1_000L
    private val repo = RepositorioMovimientos(db, { "movil-a" }, { reloj })
    private val sql get() = db.openHelper.writableDatabase
    private val dao get() = db.movimientos()

    @Before
    fun datos() {
        cuenta("ibercaja", "Ibercaja", "conjunta")
        cuenta("tr-p1", "Trade Republic", "p1")
        // Con la de p2 también se paga: alguien lo ha dicho en la pantalla de la cuenta. La de p1 es solo para invertir.
        cuenta("tr-p2", "Trade Republic", "p2", soloInversion = false)
        cuenta("vieja", "Banco Inventado", "p1", borrado = true)
    }

    @After
    fun cerrar() = db.close()

    // ---- Siembra de las reglas ----

    @Test
    fun sembrarAnadeLasReglasInicialesUnaSolaVez() = runTest {
        assertEquals(ReglasIniciales.reglas.size, repo.sembrarReglas())
        assertEquals(0, repo.sembrarReglas())
        val filas = dao.reglas()
        assertEquals(ReglasIniciales.reglas.size, filas.size)
        assertTrue(filas.all { it.actualizadoEn == RepositorioMovimientos.SIEMBRA && it.origen == "movil-a" })
        assertEquals(ReglasIniciales.reglas.map { it.id }.toSet(), repo.reglas.first().map { it.id }.toSet())
    }

    @Test
    fun sembrarNoReviveUnaReglaBorrada() = runTest {
        repo.sembrarReglas()
        val dia = ReglasIniciales.reglas.first { it.palabra == "dia" }
        repo.borrarRegla(dia.id)
        assertEquals(0, repo.sembrarReglas())
        val fila = dao.buscarRegla(dia.id)!!
        assertTrue(fila.borrado)
        assertEquals(reloj, fila.actualizadoEn)
        assertFalse(repo.reglas.first().any { it.id == dia.id })
    }

    @Test
    fun sembrarCompletaLasQueFaltanAunqueYaHubieraReglasDelOtroMovil() = runTest {
        // Una palabra propia llegó al sincronizar antes de que este móvil sembrara.
        repo.anadirPalabra(Categoria.COMPRAS, "Ferretería Inventada")
        assertEquals(ReglasIniciales.reglas.size, repo.sembrarReglas())
        assertEquals(ReglasIniciales.reglas.size + 1, dao.reglas().size)
    }

    // ---- Recalcular ----

    @Test
    fun recalcularAplicaLasReglasDelPlan() = runTest {
        datosDeSeptiembre()
        repo.recalcular()

        assertCategoria("m1", "ibercaja", Categoria.SUPERMERCADO, "regla")
        assertCategoria("m5", "ibercaja", Categoria.NOMINA, "regla")
        assertCategoria("m4", "tr-p1", Categoria.INVERSION, "auto")
        assertCategoria("m6", "tr-p2", Categoria.OTROS_GASTOS, "auto")
        val salida = dao.buscarMovimiento("ibercaja", "m2")!!
        val entrada = dao.buscarMovimiento("tr-p1", "m3")!!
        assertEquals(Categoria.TRASPASO.id, salida.category)
        assertEquals("traspaso", salida.categorySource)
        assertTrue(salida.pairId!!.startsWith("traspaso-"))
        assertEquals(salida.pairId, entrada.pairId)
        // Un movimiento de una cuenta borrada ni se toca ni empareja la inversión de m4 como traspaso.
        assertNull(dao.buscarMovimiento("vieja", "m9")!!.category)
    }

    @Test
    fun conTradeRepublicTambienSePagaYEnUnaCuentaSoloParaInvertirUnaSalidaSinTextoEsInversion() = runTest {
        datosDeSeptiembre()
        // Una salida suelta en la Trade Republic de p1, que nadie ha tocado: de fábrica con ella también se paga.
        movimiento("tr-p1", "suelta", "2026-09-18", -7_777, "")
        repo.recalcular()
        assertCategoria("suelta", "tr-p1", Categoria.OTROS_GASTOS, "auto")
        // La ejecución del plan sí es inversión, y el pago de p2, un gasto.
        assertEquals("plan-p1", (repo.leerDetalle("tr-p1", "m4")!!.motivo as Motivo.PorPlan).plan.id)
        assertCategoria("m6", "tr-p2", Categoria.OTROS_GASTOS, "auto")

        // p1 dice que la suya es solo para invertir: la salida suelta pasa a ser una inversión.
        sql.execSQL("UPDATE accounts SET invest_only = 1 WHERE id = 'tr-p1'")
        repo.recalcular()
        assertCategoria("suelta", "tr-p1", Categoria.INVERSION, "auto")
        assertEquals(Motivo.PorCuentaDeInversion, repo.leerDetalle("tr-p1", "suelta")!!.motivo)
        assertCategoria("m4", "tr-p1", Categoria.INVERSION, "auto")
        // Y si dice que con ella también paga, vuelve a ser un gasto.
        sql.execSQL("UPDATE accounts SET invest_only = 0 WHERE id = 'tr-p1'")
        repo.recalcular()
        assertCategoria("suelta", "tr-p1", Categoria.OTROS_GASTOS, "auto")
        assertCategoria("m4", "tr-p1", Categoria.INVERSION, "auto")
        // Y p2, que la suya es solo para invertir.
        sql.execSQL("UPDATE accounts SET invest_only = 1 WHERE id = 'tr-p2'")
        repo.recalcular()
        assertCategoria("m6", "tr-p2", Categoria.INVERSION, "auto")
    }

    @Test
    fun recalcularNoTocaLosManualesNiLosBorrados() = runTest {
        datosDeSeptiembre()
        repo.recalcular()

        val manual = dao.buscarMovimiento("ibercaja", "m7")!!
        assertEquals(Categoria.RESTAURANTES.id, manual.category)
        assertEquals("manual", manual.categorySource)
        assertEquals(500L, manual.actualizadoEn)
        assertEquals("otro-movil", manual.origen)
        val borrado = dao.buscarMovimiento("ibercaja", "m8")!!
        assertNull(borrado.category)
        assertEquals(1L, borrado.actualizadoEn)
    }

    @Test
    fun recalcularSoloEscribeLoQueCambiaYEsIdempotente() = runTest {
        datosDeSeptiembre()
        // m5 ya tenía la categoría correcta: no se reescribe.
        movimiento("ibercaja", "m10", "2026-09-20", -4599, "IBERDROLA FACTURA", categoria = "suministros", origenCategoria = "regla")

        // m1, m2, m3, m4, m5, m6 cambian; m7 (manual), m8 (borrado), m9 (cuenta borrada) y m10 (ya bien) no.
        assertEquals(6, repo.recalcular())
        val tras1 = dao.movimientos().associate { (it.accountId to it.id) to it.actualizadoEn }
        assertEquals(1L, dao.buscarMovimiento("ibercaja", "m10")!!.actualizadoEn)

        reloj = 9_000L
        assertEquals(0, repo.recalcular())
        assertEquals(tras1, dao.movimientos().associate { (it.accountId to it.id) to it.actualizadoEn })
    }

    @Test
    fun elRecalculoNoSellaNada() = runTest {
        // Ni la fila (lo del banco) ni la categoría aparte (lo puesto a mano): cada móvil recalcula lo mismo tras unir.
        datosDeSeptiembre()
        reloj = 7_777L
        repo.recalcular()
        val fila = dao.buscarMovimiento("ibercaja", "m1")!!
        assertNotNull(fila.category)
        assertEquals(1L, fila.actualizadoEn)
        assertEquals("movil-a", fila.origen)
        assertEquals(0L, fila.categoriaEn)
        assertEquals("", fila.categoriaOrigen)
    }

    @Test
    fun elCambioManualSobreviveARecalcularYSePuedeDeshacer() = runTest {
        datosDeSeptiembre()
        repo.recalcular()

        reloj = 2_000L
        repo.ponerManual("ibercaja", "m1", Categoria.COMPRAS)
        reloj = 3_000L
        assertEquals(0, repo.recalcular())
        val manual = dao.buscarMovimiento("ibercaja", "m1")!!
        assertEquals(Categoria.COMPRAS.id, manual.category)
        assertEquals("manual", manual.categorySource)
        // Desde la versión 10, el cambio a mano sella la categoría aparte (y no la fila, que es lo del banco).
        assertEquals(2_000L, manual.categoriaEn)

        repo.quitarManual("ibercaja", "m1")
        repo.recalcular()
        assertCategoria("m1", "ibercaja", Categoria.SUPERMERCADO, "regla")
    }

    @Test
    fun unaPataDeTraspasoCambiadaAManoDejaSolaALaOtra() = runTest {
        datosDeSeptiembre()
        repo.recalcular()
        repo.ponerManual("ibercaja", "m2", Categoria.OTROS_GASTOS)
        repo.recalcular()

        assertNull(dao.buscarMovimiento("ibercaja", "m2")!!.pairId)
        assertCategoria("m3", "tr-p1", Categoria.OTROS_INGRESOS, "auto")
        assertNull(dao.buscarMovimiento("tr-p1", "m3")!!.pairId)
    }

    // ---- Palabras clave ----

    @Test
    fun anadirYBorrarPalabrasRecategoriza() = runTest {
        movimiento("ibercaja", "p1", "2026-09-02", -350, "OBRADOR LA ESPIGA INVENTADA")
        repo.recalcular()
        assertCategoria("p1", "ibercaja", Categoria.OTROS_GASTOS, "auto")

        assertEquals(ResultadoPalabra.Anadida, repo.anadirPalabra(Categoria.SUPERMERCADO, "  Obrador "))
        val regla = dao.reglas().single { it.keyword == "obrador" }
        assertEquals("propia-supermercado-obrador", regla.id)
        assertEquals(RepositorioMovimientos.prioridadDe(Categoria.SUPERMERCADO), regla.priority)
        repo.recalcular()
        assertCategoria("p1", "ibercaja", Categoria.SUPERMERCADO, "regla")

        repo.borrarRegla(regla.id)
        assertTrue(dao.buscarRegla(regla.id)!!.borrado)
        repo.recalcular()
        assertCategoria("p1", "ibercaja", Categoria.OTROS_GASTOS, "auto")
    }

    @Test
    fun anadirPalabraVaciaRepetidaOEnOtraCategoria() = runTest {
        repo.sembrarReglas()
        assertEquals(ResultadoPalabra.Vacia, repo.anadirPalabra(Categoria.COMPRAS, "   "))
        assertEquals(ResultadoPalabra.YaEsta, repo.anadirPalabra(Categoria.SUPERMERCADO, "MERCADONA"))
        assertEquals(ResultadoPalabra.EnOtra(Categoria.SUPERMERCADO), repo.anadirPalabra(Categoria.COMPRAS, "Mercadona"))
    }

    @Test
    fun volverAAnadirUnaInicialBorradaReviveSuFila() = runTest {
        repo.sembrarReglas()
        val lidl = ReglasIniciales.reglas.first { it.palabra == "lidl" }
        repo.borrarRegla(lidl.id)
        assertEquals(ResultadoPalabra.Anadida, repo.anadirPalabra(Categoria.SUPERMERCADO, "Lidl"))
        assertFalse(dao.buscarRegla(lidl.id)!!.borrado)
        assertEquals(ReglasIniciales.reglas.size, dao.reglas().size)
    }

    // ---- Consultas de la pantalla ----

    @Test
    fun delMesDevuelveSoloEseMesSinBorradosYDelMasReciente() = runTest {
        assertFalse(repo.hayMovimientos.first())
        datosDeSeptiembre()
        movimiento("ibercaja", "agosto", "2026-08-31", -100, "AGOSTO")
        movimiento("ibercaja", "octubre", "2026-10-01", -100, "OCTUBRE")

        assertTrue(repo.hayMovimientos.first())
        val ids = repo.movimientosDelMes(YearMonth.of(2026, 9)).first().map { it.id }
        assertEquals(listOf("m7", "m6", "m5", "m4", "m9", "m3", "m2", "m1"), ids)
        assertEquals(listOf("ibercaja", "tr-p1", "tr-p2"), repo.cuentas.first().map { it.id }.sorted())
    }

    @Test
    fun lasCuatroVistasCuadranConElEjemploHechoAMano() = runTest {
        datosDeSeptiembre()
        repo.recalcular()
        val mes = YearMonth.of(2026, 9)
        val movs = repo.movimientosDelMes(mes).first()
        val cuentas = repo.cuentas.first()
        fun totales(v: Vista) = Totales.delMes(movs, cuentas, v, mes)

        // Conjunta: nómina 2.500,00; Mercadona 30,45 y el manual de 15,00; el traspaso no cuenta.
        with(totales(Vista.CONJUNTA)) {
            assertEquals(Dinero(250_000), ingresos)
            assertEquals(Dinero(4_545), gastos)
            assertEquals(Dinero.CERO, invertido)
            assertEquals(Dinero(245_455), ahorro)
        }
        // Persona 1: la entrada del traspaso no cuenta; 50,00 invertidos con el plan.
        with(totales(Vista.P1)) {
            assertEquals(Dinero.CERO, ingresos)
            assertEquals(Dinero.CERO, gastos)
            assertEquals(Dinero(5_000), invertido)
        }
        with(totales(Vista.P2)) {
            assertEquals(Dinero(1_299), gastos)
            assertEquals(mapOf(Categoria.OTROS_GASTOS to Dinero(1_299)), gastosPorCategoria)
        }
        with(totales(Vista.TOTAL)) {
            assertEquals(Dinero(250_000), ingresos)
            assertEquals(Dinero(5_844), gastos)
            assertEquals(Dinero(5_000), invertido)
            assertEquals(Dinero(244_156), ahorro)
        }
    }

    @Test
    fun recalcularMilesDeMovimientosEscribeUnaVez() = runTest {
        repeat(3_000) { i ->
            movimiento("ibercaja", "x$i", "2026-0${1 + i % 9}-1${i % 10}", -(100L + i), "COMPRA $i MERCADONA")
        }
        assertEquals(3_000, repo.recalcular())
        assertEquals(0, repo.recalcular())
        assertTrue(dao.movimientos().all { it.category == Categoria.SUPERMERCADO.id })
    }

    // ---- El detalle de un movimiento ----

    @Test
    fun elDetalleDiceLaCuentaYLaPalabraQueLePusoLaCategoria() = runTest {
        datosDeSeptiembre()
        repo.recalcular()

        val d = repo.leerDetalle("ibercaja", "m1")!!
        assertEquals("COMPRA MERCADONA VALENCIA", d.movimiento.descripcion)
        assertEquals("Cuenta ibercaja", d.cuenta?.nombre)
        assertEquals("mercadona", (d.motivo as Motivo.PorPalabra).regla.palabra)
        assertNull(d.compra)
        assertNull(d.otraCuenta)
        // La palabra que se propone para una regla sale de su texto, sin las palabras de relleno del banco.
        assertEquals("mercadona", d.palabra)
    }

    @Test
    fun elDetalleDeUnTraspasoDiceLaOtraCuentaYElDeUnCambioAManoLoDice() = runTest {
        datosDeSeptiembre()
        repo.recalcular()

        val salida = repo.leerDetalle("ibercaja", "m2")!!
        val motivo = salida.motivo as Motivo.Traspaso
        assertEquals("m3", motivo.otra?.id)
        assertEquals(LocalDate.parse("2026-09-06"), motivo.otra?.fecha)
        assertEquals("tr-p1", salida.otraCuenta?.id)
        assertEquals("ibercaja", repo.leerDetalle("tr-p1", "m3")!!.otraCuenta?.id)

        assertEquals(Motivo.AMano, repo.leerDetalle("ibercaja", "m7")!!.motivo)
        assertEquals(Motivo.SinRegla, repo.leerDetalle("tr-p2", "m6")!!.motivo)
        // Un movimiento borrado o que no existe no tiene detalle.
        assertNull(repo.leerDetalle("ibercaja", "m8"))
        assertNull(repo.leerDetalle("ibercaja", "no-existe"))
    }

    @Test
    fun elDetalleDeUnaCompraDeEtfDiceElPlanElEtfYLasParticipaciones() = runTest {
        datosDeSeptiembre()
        repo.recalcular()
        db.fondos().guardar(FondoE("IE00B4L5Y983", "EUNL", "ETF Inventado Mundial", "world", "0.20", 1, "movil-a"))
        db.cartera().guardarCompras(
            listOf(CompraE("m4", "p1", "IE00B4L5Y983", "plan-p1", "2026-09-07", 5_000, "100.5000", "2026-09-04", "0.497512", "plan", 1, "movil-a")),
        )

        val d = repo.leerDetalle("tr-p1", "m4")!!
        val plan = (d.motivo as Motivo.PorPlan).plan
        assertEquals("plan-p1", plan.id)
        assertEquals(Dinero(5_000), plan.importe)
        assertEquals(1, plan.diaSemana)
        val compra = d.compra!!
        assertEquals("ETF Inventado Mundial", compra.nombre)
        assertEquals("EUNL", compra.ticker)
        assertEquals(BigDecimal("0.497512"), compra.participaciones)
        assertEquals(BigDecimal("100.5000"), compra.precio)
        assertEquals(LocalDate.parse("2026-09-04"), compra.fechaPrecio)
        // Sin texto del banco no hay comercio con el que proponer una regla.
        assertEquals("", d.palabra)
        // La compra de otra persona con el mismo identificador de movimiento no es la de este.
        assertNull(repo.leerDetalle("tr-p2", "m6")!!.compra)
    }

    @Test
    fun elDetalleSigueVivoAlCambiarLaCategoria() = runTest {
        datosDeSeptiembre()
        repo.recalcular()
        val flujo = repo.detalle("ibercaja", "m1")
        assertEquals(Categoria.SUPERMERCADO, flujo.first()!!.movimiento.categoria)

        repo.ponerManual("ibercaja", "m1", Categoria.COMPRAS)
        val cambiado = flujo.first { it?.movimiento?.categoria == Categoria.COMPRAS }!!
        assertEquals(Motivo.AMano, cambiado.motivo)
    }

    // ---- Una regla con un comercio ----

    @Test
    fun simularCuentaLosMovimientosQueCambiariaLaPalabra() = runTest {
        repo.sembrarReglas()
        movimiento("ibercaja", "f1", "2026-09-03", -1_250, "ARTESANIA INVENTADA 0001")
        movimiento("ibercaja", "f2", "2026-08-03", -2_000, "COMPRA TARJ. ARTESANIA INVENTADA")
        movimiento("ibercaja", "f3", "2026-09-04", -700, "ARTESANIA INVENTADA", categoria = "restaurantes", origenCategoria = "manual")
        movimiento("ibercaja", "q1", "2026-09-05", -900, "ALFARERIA INVENTADA")
        repo.recalcular()

        val s = repo.simular(Categoria.SUPERMERCADO, "  Artesanía Inventada ")!!
        assertEquals("artesania inventada", s.palabra)
        assertEquals(Categoria.SUPERMERCADO, s.categoria)
        // Del más reciente al más antiguo, ya con la categoría nueva; el cambiado a mano no entra.
        assertEquals(listOf("f1", "f2"), s.cambios.map { it.id })
        assertTrue(s.cambios.all { it.categoria == Categoria.SUPERMERCADO })
        assertFalse(s.yaEsta)
        assertNull(s.enOtra)
        // Simular no escribe nada.
        assertEquals(Categoria.OTROS_GASTOS.id, dao.buscarMovimiento("ibercaja", "f1")!!.category)
        assertEquals(ReglasIniciales.reglas.size, dao.reglas().size)

        assertNull(repo.simular(Categoria.SUPERMERCADO, "   "))
        assertEquals(emptyList<String>(), repo.simular(Categoria.SUPERMERCADO, "no esta en ninguno")!!.cambios.map { it.id })
    }

    @Test
    fun simularAvisaSiLaPalabraYaEstaOEstaEnOtraCategoria() = runTest {
        repo.sembrarReglas()
        movimiento("ibercaja", "z1", "2026-09-03", -3_000, "ZARA INVENTADA")
        repo.recalcular()

        val misma = repo.simular(Categoria.ROPA, "ZARA")!!
        assertTrue(misma.yaEsta)
        assertEquals(emptyList<String>(), misma.cambios.map { it.id })

        val otra = repo.simular(Categoria.RESTAURANTES, "zara")!!
        assertFalse(otra.yaEsta)
        assertEquals(Categoria.ROPA, otra.enOtra)
        assertEquals(listOf("z1"), otra.cambios.map { it.id })
    }

    @Test
    fun ponerPalabraHaceLoQueSimularDijo() = runTest {
        repo.sembrarReglas()
        movimiento("ibercaja", "f1", "2026-09-03", -1_250, "ARTESANIA INVENTADA 0001")
        movimiento("ibercaja", "f2", "2026-08-03", -2_000, "COMPRA TARJ. ARTESANIA INVENTADA")
        movimiento("ibercaja", "q1", "2026-09-05", -900, "ALFARERIA INVENTADA")
        repo.recalcular()
        val simulados = repo.simular(Categoria.SUPERMERCADO, "artesania inventada")!!.cambios.map { it.id }

        reloj = 6_000L
        assertEquals(ResultadoPalabra.Anadida, repo.ponerPalabra(Categoria.SUPERMERCADO, "Artesanía Inventada"))
        assertEquals(simulados.size, repo.recalcular())
        assertCategoria("f1", "ibercaja", Categoria.SUPERMERCADO, "regla")
        assertCategoria("f2", "ibercaja", Categoria.SUPERMERCADO, "regla")
        assertCategoria("q1", "ibercaja", Categoria.OTROS_GASTOS, "auto")
        val regla = dao.buscarRegla("propia-supermercado-artesania inventada")!!
        assertEquals(6_000L, regla.actualizadoEn)
        assertEquals("movil-a", regla.origen)
        assertEquals(RepositorioMovimientos.prioridadDe(Categoria.SUPERMERCADO), regla.priority)

        assertEquals(ResultadoPalabra.YaEsta, repo.ponerPalabra(Categoria.SUPERMERCADO, "artesania inventada"))
        assertEquals(ResultadoPalabra.Vacia, repo.ponerPalabra(Categoria.SUPERMERCADO, "  "))
    }

    @Test
    fun ponerPalabraCambiaDeCategoriaUnaPalabraQueYaEstaba() = runTest {
        repo.sembrarReglas()
        movimiento("ibercaja", "z1", "2026-09-03", -3_000, "ZARA INVENTADA")
        repo.recalcular()
        val inicial = ReglasIniciales.reglas.first { it.palabra == "zara" }

        reloj = 6_000L
        assertEquals(ResultadoPalabra.Anadida, repo.ponerPalabra(Categoria.RESTAURANTES, "zara"))
        repo.recalcular()

        // La de antes queda borrada con su marca (viaja al otro móvil) y la palabra solo asigna una categoría.
        val antigua = dao.buscarRegla(inicial.id)!!
        assertTrue(antigua.borrado)
        assertEquals(6_000L, antigua.actualizadoEn)
        assertEquals(listOf(Categoria.RESTAURANTES), repo.reglas.first().filter { it.palabra == "zara" }.map { it.categoria })
        assertCategoria("z1", "ibercaja", Categoria.RESTAURANTES, "regla")
    }

    @Test
    fun dejarUnComercioEnOtrosGastosLoSacaDePorRevisarYCualquierOtraPalabraLeGana() = runTest {
        repo.sembrarReglas()
        movimiento("ibercaja", "f1", "2026-09-03", -1_250, "ARTESANIA INVENTADA 0001")
        movimiento("ibercaja", "f2", "2026-09-20", -2_000, "ARTESANIA INVENTADA 0002")
        repo.recalcular()
        val hoy = LocalDate.parse("2026-10-03")
        suspend fun porRevisar() = PorRevisar.bandeja(repo.recientes(hoy).first(), repo.cuentas.first(), Vista.TOTAL, hoy)
        val grupo = porRevisar().single()
        assertEquals(2, grupo.cantidad)
        assertEquals("artesania inventada", grupo.palabra)

        // Sin tabla nueva: una palabra clave de otros gastos, con la prioridad más baja.
        assertEquals(ResultadoPalabra.Anadida, repo.ponerPalabra(grupo.categoria, grupo.palabra))
        repo.recalcular()
        assertCategoria("f1", "ibercaja", Categoria.OTROS_GASTOS, "regla")
        assertEquals(emptyList<String>(), porRevisar().map { it.nombre })
        assertEquals(RepositorioMovimientos.PRIORIDAD_DEJAR, dao.buscarRegla("propia-otros_gastos-artesania inventada")!!.priority)
        // Uno nuevo del mismo comercio tampoco vuelve a salir.
        movimiento("ibercaja", "f3", "2026-10-02", -900, "ARTESANIA INVENTADA 0003")
        repo.recalcular()
        assertEquals(emptyList<String>(), porRevisar().map { it.nombre })

        // Una palabra con categoría de verdad le gana, aunque sea más corta.
        repo.ponerPalabra(Categoria.SUPERMERCADO, "artesania")
        repo.recalcular()
        assertCategoria("f1", "ibercaja", Categoria.SUPERMERCADO, "regla")
        assertCategoria("f3", "ibercaja", Categoria.SUPERMERCADO, "regla")
    }

    // ---- Datos inventados ----

    /**
     * Septiembre de 2026: una compra, un traspaso de la conjunta al Trade Republic de p1, una ejecución del
     * plan de p1, una nómina, un pago con tarjeta de p2, un cambio manual, un borrado y uno de una cuenta borrada.
     */
    // ---- Aprender de lo que se hace a mano ----

    @Test
    fun alPonerAManoUnComercioLosSiguientesVanSolosYSePuedeDeshacer() = runTest {
        movimiento("ibercaja", "a1", "2026-09-03", -2_450, "COMPRA TARJ. 5402XXXX ARTESANIA EL TORNO ZARAGOZA 03/09")
        movimiento("ibercaja", "a2", "2026-09-20", -1_200, "PAGO MOVIL EN ARTESANIA EL TORNO")
        movimiento("tr-p2", "a3", "2026-09-21", -900, "ARTESANIA EL TORNO")
        repo.recalcular()
        // Un pago con tarjeta en un comercio que no se conoce va a compras; sin nada que lo diga, a otros gastos.
        assertCategoria("a2", "ibercaja", Categoria.COMPRAS, "auto")
        assertCategoria("a3", "tr-p2", Categoria.OTROS_GASTOS, "auto")

        repo.ponerManual("ibercaja", "a1", Categoria.REGALOS)
        val aprendida = repo.aprender("ibercaja", "a1", Categoria.REGALOS)!!
        assertEquals("Artesania el Torno", aprendida.comercio)
        assertEquals("artesania el torno", aprendida.palabra)
        assertEquals(Categoria.REGALOS, aprendida.categoria)
        // Los otros dos, de cualquier cuenta.
        assertEquals(2, aprendida.cambian)
        assertNull(aprendida.desplazada)
        // Es una regla como las demás, sellada para que viaje al otro móvil.
        val fila = dao.buscarRegla(aprendida.id)!!
        assertEquals("artesania el torno", fila.keyword)
        assertEquals(reloj, fila.actualizadoEn)
        repo.recalcular()
        assertCategoria("a2", "ibercaja", Categoria.REGALOS, "regla")
        assertCategoria("a3", "tr-p2", Categoria.REGALOS, "regla")
        assertCategoria("a1", "ibercaja", Categoria.REGALOS, "manual")
        // La segunda vez no hay nada que aprender.
        assertNull(repo.aprender("ibercaja", "a1", Categoria.REGALOS))

        // Deshacer quita la regla; lo puesto a mano se queda.
        reloj = 2_000
        repo.deshacer(aprendida)
        assertTrue(dao.buscarRegla(aprendida.id)!!.borrado)
        repo.recalcular()
        assertCategoria("a2", "ibercaja", Categoria.COMPRAS, "auto")
        assertCategoria("a1", "ibercaja", Categoria.REGALOS, "manual")
    }

    @Test
    fun aprenderCambiaDeSitioUnaPalabraDeFabricaYDeshacerLaDevuelve() = runTest {
        repo.sembrarReglas()
        movimiento("ibercaja", "l1", "2026-09-03", -6_000, "PAGO MOVIL EN LIDL ZARAGOZA")
        movimiento("ibercaja", "l2", "2026-09-10", -3_000, "PAGO MOVIL EN LIDL UTEBO")
        repo.recalcular()
        assertCategoria("l2", "ibercaja", Categoria.SUPERMERCADO, "regla")
        repo.ponerManual("ibercaja", "l1", Categoria.HOGAR)
        val aprendida = repo.aprender("ibercaja", "l1", Categoria.HOGAR)!!
        assertEquals("lidl", aprendida.palabra)
        assertEquals("inicial-supermercado-lidl", aprendida.desplazada)
        repo.recalcular()
        assertCategoria("l2", "ibercaja", Categoria.HOGAR, "regla")
        repo.deshacer(aprendida)
        assertFalse(dao.buscarRegla("inicial-supermercado-lidl")!!.borrado)
        repo.recalcular()
        assertCategoria("l2", "ibercaja", Categoria.SUPERMERCADO, "regla")
    }

    @Test
    fun noSeAprendeDeUnBizumNiDeLoQueNoTieneComercioNiDeOtrosGastos() = runTest {
        movimiento("ibercaja", "b1", "2026-09-03", -2_000, "BIZUM A ANA GIL")
        movimiento("tr-p2", "t1", "2026-09-03", -2_000, "")
        movimiento("ibercaja", "o1", "2026-09-03", -2_000, "ARTESANIA EL TORNO")
        repo.recalcular()
        assertNull(repo.aprender("ibercaja", "b1", Categoria.RESTAURANTES))
        assertNull(repo.aprender("tr-p2", "t1", Categoria.RESTAURANTES))
        assertNull(repo.aprender("ibercaja", "o1", Categoria.OTROS_GASTOS))
    }

    @Test
    fun noSeAprendeUnTraspasoNiUnaInversionDeUnCambioAMano() = runTest {
        // «Transferencia Interna» va igual a Trade Republic que a la hipoteca: lo puesto a mano es de ese movimiento.
        movimiento("ibercaja", "i1", "2026-09-03", -100_000, "TRANSFERENCIA INTERNA HIPOTECA INVENTADA")
        movimiento("ibercaja", "i2", "2026-09-04", -40_000, "TRANSFERENCIA INTERNA HIPOTECA INVENTADA")
        repo.recalcular()
        repo.ponerManual("ibercaja", "i1", Categoria.TRASPASO)
        assertNull(repo.aprender("ibercaja", "i1", Categoria.TRASPASO))
        repo.ponerManual("ibercaja", "i1", Categoria.INVERSION)
        assertNull(repo.aprender("ibercaja", "i1", Categoria.INVERSION))
        assertTrue(dao.reglas().none { it.category == Categoria.TRASPASO.id || it.category == Categoria.INVERSION.id })
        repo.recalcular()
        assertCategoria("i2", "ibercaja", Categoria.VIVIENDA, "regla")
    }

    // ---- Reglas por la cuenta de destino y patas de un traspaso (mejoras de octubre) ----

    @Test
    fun alPonerAManoLoQueVaAUnaCuentaDeFueraSeAprendeLaCuentaYGanaALaPalabraGenerica() = runTest {
        // IBAN inventados: la conjunta acaba en 1111 y los Trade Republic en 2222 y 3333; la hipoteca (···4444) y la
        // academia (···5555) no están en la app. El dueño puso «Transferencia Interna → Vivienda».
        finales("ibercaja" to "1111", "tr-p1" to "2222", "tr-p2" to "3333")
        repo.anadirPalabra(Categoria.VIVIENDA, "Transferencia Interna")
        movimiento("ibercaja", "h1", "2026-09-02", -40_000, "Transferencia Interna", cuentaOtraParte = HIPOTECA)
        movimiento("ibercaja", "h2", "2026-10-02", -40_000, "Transferencia Interna", cuentaOtraParte = HIPOTECA)
        movimiento("ibercaja", "a1", "2026-09-05", -6_000, "Transferencia Interna", cuentaOtraParte = ACADEMIA)
        movimiento("ibercaja", "a2", "2026-10-05", -6_000, "Transferencia Interna", cuentaOtraParte = ACADEMIA)
        repo.recalcular()
        assertCategoria("a2", "ibercaja", Categoria.VIVIENDA, "regla")
        // El detalle ofrece la regla por la cuenta.
        assertEquals("es0000000000000000005555", repo.leerDetalle("ibercaja", "a1")!!.cuentaDeFuera)

        repo.ponerManual("ibercaja", "a1", Categoria.EDUCACION)
        val academia = repo.aprender("ibercaja", "a1", Categoria.EDUCACION)!!
        assertEquals("es0000000000000000005555", academia.palabra)
        assertEquals("5555", academia.cuenta)
        assertFalse(academia.entra)
        assertEquals(1, academia.cambian)
        repo.recalcular()
        assertCategoria("a2", "ibercaja", Categoria.EDUCACION, "regla")
        assertCategoria("h2", "ibercaja", Categoria.VIVIENDA, "regla")
        assertTrue(repo.leerDetalle("ibercaja", "a2")!!.motivo.let { it is Motivo.PorPalabra && it.regla.palabra == academia.palabra })

        // La hipoteca ya va a vivienda por la palabra genérica: ponerla ahí a mano aprende su cuenta igual, y la palabra
        // del dueño deja de hacer falta.
        repo.ponerManual("ibercaja", "h1", Categoria.VIVIENDA)
        val hipoteca = repo.aprender("ibercaja", "h1", Categoria.VIVIENDA)!!
        assertEquals("4444", hipoteca.cuenta)
        assertEquals(0, hipoteca.cambian)
        assertNull(repo.aprender("ibercaja", "h1", Categoria.VIVIENDA))
        repo.borrarRegla(dao.reglas().single { it.keyword == "transferencia interna" }.id)
        repo.recalcular()
        assertCategoria("h2", "ibercaja", Categoria.VIVIENDA, "regla")

        // Lo que va a una cuenta de la app no se aprende por cuenta: es un traspaso.
        movimiento("ibercaja", "t1", "2026-10-07", -10_000, "Transferencia Interna", cuentaOtraParte = "ES00 0000 0000 0000 0000 2222")
        repo.recalcular()
        assertNull(repo.leerDetalle("ibercaja", "t1")!!.cuentaDeFuera)
    }

    @Test
    fun unaReglaPorCuentaSeEscribeComoSeQuieraYSeDeshace() = runTest {
        finales("ibercaja" to "1111", "tr-p1" to "2222", "tr-p2" to "3333")
        // Desde «Palabras clave», con espacios: se guarda junta.
        assertEquals(ResultadoPalabra.Anadida, repo.anadirPalabra(Categoria.VIVIENDA, HIPOTECA))
        assertEquals("es0000000000000000004444", dao.reglas().single { it.category == Categoria.VIVIENDA.id && it.keyword.startsWith("es") }.keyword)
        movimiento("ibercaja", "h1", "2026-09-02", -40_000, "Transferencia Interna", cuentaOtraParte = HIPOTECA)
        repo.recalcular()
        assertCategoria("h1", "ibercaja", Categoria.VIVIENDA, "regla")
        // Cambiarla a mano a otra categoría la mueve de sitio, y deshacer devuelve la de antes.
        repo.ponerManual("ibercaja", "h1", Categoria.OTROS_GASTOS)
        val aprendida = repo.aprender("ibercaja", "h1", Categoria.OTROS_GASTOS)!!
        assertEquals("propia-vivienda-es0000000000000000004444", aprendida.desplazada)
        repo.deshacer(aprendida)
        assertFalse(dao.buscarRegla("propia-vivienda-es0000000000000000004444")!!.borrado)
    }

    @Test
    fun cambiarUnaPataDeUnTraspasoDiceComoQuedaLaOtraYPuedeCambiarLasDos() = runTest {
        datosDeSeptiembre()
        repo.recalcular()
        // m2 (conjunta) y m3 (Trade Republic de p1) son un traspaso: si m2 va a mano a vivienda, m3 queda en otros ingresos.
        val sueltas = repo.patasSueltas("ibercaja", "m2", Categoria.VIVIENDA)
        assertEquals(listOf("m3"), sueltas.map { it.movimiento.id })
        assertEquals(Categoria.OTROS_INGRESOS, sueltas.single().movimiento.categoria)
        assertEquals("tr-p1", sueltas.single().cuenta?.id)
        // Un movimiento que no es un traspaso no tiene otras patas.
        assertTrue(repo.patasSueltas("ibercaja", "m1", Categoria.VIVIENDA).isEmpty())

        repo.ponerManual(listOf("ibercaja" to "m2", "tr-p1" to "m3"), Categoria.TRASPASO)
        repo.recalcular()
        assertCategoria("m2", "ibercaja", Categoria.TRASPASO, "manual")
        assertCategoria("m3", "tr-p1", Categoria.TRASPASO, "manual")
    }

    private fun finales(vararg cuentas: Pair<String, String>) {
        cuentas.forEach { (id, fin) -> sql.execSQL("UPDATE accounts SET iban_last4 = ? WHERE id = ?", arrayOf<Any>(fin, id)) }
    }

    private suspend fun datosDeSeptiembre() {
        db.planes().guardar(PlanE("plan-p1", "p1", "IE00B4L5Y983", 5_000, 1, "2026-01-05", null, "manual", 1, "movil-a"))
        movimiento("ibercaja", "m1", "2026-09-03", -3_045, "COMPRA MERCADONA VALENCIA")
        movimiento("ibercaja", "m2", "2026-09-05", -20_000, "TRANSFERENCIA A TRADE REPUBLIC")
        movimiento("tr-p1", "m3", "2026-09-06", 20_000, "")
        movimiento("tr-p1", "m4", "2026-09-07", -5_000, "")
        movimiento("ibercaja", "m5", "2026-09-10", 250_000, "NOMINA EMPRESA INVENTADA SL")
        movimiento("tr-p2", "m6", "2026-09-12", -1_299, "")
        movimiento("ibercaja", "m7", "2026-09-15", -1_500, "ZARA", categoria = "restaurantes", origenCategoria = "manual", actualizadoEn = 500, origen = "otro-movil")
        movimiento("ibercaja", "m8", "2026-09-16", -999, "MERCADONA", borrado = true)
        movimiento("vieja", "m9", "2026-09-07", 5_000, "")
    }

    private fun cuenta(id: String, banco: String, titular: String, borrado: Boolean = false, soloInversion: Boolean? = null) {
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado, invest_only) VALUES (?, ?, 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, NULL, NULL, " +
                "NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', ?, ?)",
            arrayOf<Any?>(id, banco, "Cuenta $id", titular, "hash-$id", if (borrado) 1 else 0, soloInversion?.let { if (it) 1 else 0 }),
        )
    }

    private fun movimiento(
        cuenta: String,
        id: String,
        fecha: String,
        centimos: Long,
        descripcion: String,
        categoria: String? = null,
        origenCategoria: String? = null,
        actualizadoEn: Long = 1,
        origen: String = "movil-a",
        borrado: Boolean = false,
        cuentaOtraParte: String? = null,
    ) {
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado, counterparty_account) VALUES (?, ?, ?, ?, ?, NULL, 'banco', ?, ?, NULL, ?, ?, ?, ?)",
            arrayOf<Any?>(cuenta, id, fecha, centimos, descripcion, categoria, origenCategoria, actualizadoEn, origen, if (borrado) 1 else 0, cuentaOtraParte),
        )
    }

    private companion object {
        const val HIPOTECA = "ES00 0000 0000 0000 0000 4444"
        const val ACADEMIA = "ES00 0000 0000 0000 0000 5555"
    }

    private suspend fun assertCategoria(id: String, cuenta: String, categoria: Categoria, origen: String) {
        val fila: MovimientoE = dao.buscarMovimiento(cuenta, id)!!
        assertEquals("categoría de $id", categoria.id, fila.category)
        assertEquals("origen de la categoría de $id", origen, fila.categorySource)
    }
}
