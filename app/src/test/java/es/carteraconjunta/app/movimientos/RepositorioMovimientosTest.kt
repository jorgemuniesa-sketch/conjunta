package es.carteraconjunta.app.movimientos

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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
        cuenta("tr-p2", "Trade Republic", "p2")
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
        movimiento("ibercaja", "m10", "2026-09-20", -4599, "IBERDROLA FACTURA", categoria = "hogar", origenCategoria = "regla")

        // m1, m2, m3, m4, m5, m6 cambian; m7 (manual), m8 (borrado), m9 (cuenta borrada) y m10 (ya bien) no.
        assertEquals(6, repo.recalcular())
        val tras1 = dao.movimientos().associate { (it.accountId to it.id) to it.actualizadoEn }
        assertEquals(1L, dao.buscarMovimiento("ibercaja", "m10")!!.actualizadoEn)

        reloj = 9_000L
        assertEquals(0, repo.recalcular())
        assertEquals(tras1, dao.movimientos().associate { (it.accountId to it.id) to it.actualizadoEn })
    }

    @Test
    fun cadaCambioSellaOrigenYHora() = runTest {
        datosDeSeptiembre()
        reloj = 7_777L
        repo.recalcular()
        val fila = dao.buscarMovimiento("ibercaja", "m1")!!
        assertEquals(7_777L, fila.actualizadoEn)
        assertEquals("movil-a", fila.origen)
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
        assertEquals(2_000L, manual.actualizadoEn)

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
        movimiento("ibercaja", "p1", "2026-09-02", -350, "PANADERÍA LA ESPIGA INVENTADA")
        repo.recalcular()
        assertCategoria("p1", "ibercaja", Categoria.OTROS_GASTOS, "auto")

        assertEquals(ResultadoPalabra.Anadida, repo.anadirPalabra(Categoria.SUPERMERCADO, "  Panadería "))
        val regla = dao.reglas().single { it.keyword == "panaderia" }
        assertEquals("propia-supermercado-panaderia", regla.id)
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

    // ---- Datos inventados ----

    /**
     * Septiembre de 2026: una compra, un traspaso de la conjunta al Trade Republic de p1, una ejecución del
     * plan de p1, una nómina, un pago con tarjeta de p2, un cambio manual, un borrado y uno de una cuenta borrada.
     */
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

    private fun cuenta(id: String, banco: String, titular: String, borrado: Boolean = false) {
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, ?, 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, NULL, NULL, " +
                "NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', ?)",
            arrayOf<Any>(id, banco, "Cuenta $id", titular, "hash-$id", if (borrado) 1 else 0),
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
    ) {
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', ?, ?, NULL, ?, ?, ?)",
            arrayOf<Any?>(cuenta, id, fecha, centimos, descripcion, categoria, origenCategoria, actualizadoEn, origen, if (borrado) 1 else 0),
        )
    }

    private suspend fun assertCategoria(id: String, cuenta: String, categoria: Categoria, origen: String) {
        val fila: MovimientoE = dao.buscarMovimiento(cuenta, id)!!
        assertEquals("categoría de $id", categoria.id, fila.category)
        assertEquals("origen de la categoría de $id", origen, fila.categorySource)
    }
}
