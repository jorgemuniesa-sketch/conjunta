package es.carteraconjunta.app.analisis

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/** Datos inventados: cuentas, importes y comercios no son de nadie. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioAnalisisTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private val sql get() = db.openHelper.writableDatabase
    private val hoy = LocalDate.parse("2026-09-20")
    private val sep = YearMonth.of(2026, 9)

    @Before
    fun datos() {
        cuenta("conjunta", "conjunta")
        cuenta("p1", "p1")
        cuenta("vieja", "conjunta", borrado = true)
        // Una suscripción inventada en la cuenta conjunta, cuatro meses seguidos.
        listOf("2026-06-15", "2026-07-15", "2026-08-15", "2026-09-15").forEachIndexed { i, fecha ->
            movimiento("conjunta", "s$i", fecha, -1_299, "STREAMFLIX.COM $i", "suscripciones")
        }
        // El primer día de junio, un traspaso (no cuenta en las cifras): junio, el primer mes leído, está completo.
        movimiento("conjunta", "t0", "2026-06-01", -5_000, "TRASPASO A OTRA CUENTA", "traspaso")
        movimiento("conjunta", "n1", "2026-08-01", 250_000, "NOMINA EMPRESA INVENTADA", "nomina")
        movimiento("conjunta", "n2", "2026-09-01", 260_000, "NOMINA EMPRESA INVENTADA", "nomina")
        movimiento("conjunta", "a1", "2026-08-10", -40_000, "COMPRA TARJ. 1111 SUPER INVENTADO", "supermercado")
        movimiento("conjunta", "a2", "2026-09-10", -50_000, "COMPRA TARJ. 2222 SUPER INVENTADO", "supermercado")
        movimiento("conjunta", "t1", "2026-09-11", -100_000, "TRASPASO A OTRA CUENTA", "traspaso")
        movimiento("conjunta", "i1", "2026-09-12", -20_000, "TRADE REPUBLIC", "inversion")
        movimiento("conjunta", "b1", "2026-09-13", -77_700, "BORRADO", "compras", borrado = true)
        movimiento("p1", "p1", "2026-09-14", -3_000, "BAR INVENTADO", "restaurantes")
        movimiento("vieja", "v1", "2026-09-14", -8_800, "CUENTA BORRADA", "compras")
        movimiento("conjunta", "x1", "2025-01-03", -9_900, "MUY ANTIGUO", "compras")
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun calculaElMesDeLaVistaSinTraspasosNiInversionNiBorrados() = runTest {
        val repo = RepositorioAnalisis(db, backgroundScope) { hoy }
        val a = repo.calcular(Vista.CONJUNTA, sep)
        val r = a.resumen
        assertEquals(Dinero(51_299), r.totales.gastos)
        assertEquals(Dinero(41_299), r.anterior.gastos)
        assertEquals(Dinero(260_000), r.totales.ingresos)
        assertEquals(Dinero(20_000), r.totales.invertido)
        assertEquals(listOf(Categoria.SUPERMERCADO, Categoria.SUSCRIPCIONES), r.categorias.map { it.categoria })
        assertEquals("super inventado", a.comercios.first().clave)
        assertEquals(20, a.acumulado.actual.size)
        assertEquals(12, a.evolucion.meses.size)

        val streamflix = a.recurrentes.single()
        assertEquals("streamflix", streamflix.clave)
        assertEquals(LocalDate.parse("2026-10-15"), streamflix.proximoCobro)
        assertEquals(Dinero(1_299), a.recurrentesAlMes)
    }

    @Test
    fun laVistaTotalSumaLasCuentasVivasDeTodos() = runTest {
        val repo = RepositorioAnalisis(db, backgroundScope) { hoy }
        assertEquals(Dinero(54_299), repo.calcular(Vista.TOTAL, sep).resumen.totales.gastos)
        assertEquals(Dinero(3_000), repo.calcular(Vista.P1, sep).resumen.totales.gastos)
    }

    @Test
    fun elResumenQueLeenLosPresupuestosEsElDelAnalisis() = runTest {
        val repo = RepositorioAnalisis(db, backgroundScope) { hoy }
        val resumen = repo.resumen(Vista.CONJUNTA, sep, hoy)
        assertEquals(repo.calcular(Vista.CONJUNTA, sep).resumen, resumen)
        // La conjunta tiene datos desde enero de 2025 (su primer movimiento guardado, aunque el análisis solo lea los
        // últimos doce meses): los seis meses previos cuentan, también marzo, abril y mayo, sin gastos.
        // (12,99 + 12,99 + 412,99) / 6 = 73,16 €.
        assertEquals(6, resumen.mesesMedia)
        assertEquals(Dinero(7_316), resumen.mediaDeGasto(null))
        assertEquals(Dinero(6_667), resumen.mediaDeGasto(Categoria.SUPERMERCADO))
        assertEquals(Dinero(650), resumen.mediaDeGasto(Categoria.SUSCRIPCIONES))
        assertEquals(Dinero.CERO, resumen.mediaDeGasto(Categoria.SALUD))
    }

    @Test
    fun elFlujoSeRecalculaAlCambiarLosMovimientos() = runTest {
        val repo = RepositorioAnalisis(db, backgroundScope) { hoy }
        val flujo = repo.analisis(Vista.P1, sep)
        assertTrue(flujo === repo.analisis(Vista.P1, sep))
        assertEquals(Dinero(3_000), flujo.filterNotNull().first().resumen.totales.gastos)
        // Dentro de una transacción de Room, para que su registro de cambios avise a los flujos.
        db.runInTransaction { movimiento("p1", "p2", "2026-09-15", -2_000, "OTRO BAR INVENTADO", "restaurantes") }
        assertEquals(Dinero(5_000), flujo.filterNotNull().first { it.resumen.totales.gastos != Dinero(3_000) }.resumen.totales.gastos)
    }

    /**
     * Una entrada puesta a mano en una categoría de gasto devuelve un gasto (ver *Totales*): resta de esa categoría en el
     * análisis y en el resumen del año igual que en Movimientos, no es un ingreso.
     */
    @Test
    fun unaEntradaPuestaAManoEnUnaCategoriaDeGastoRestaComoEnMovimientos() = runTest {
        movimiento("p1", "cena", "2026-09-16", 1_000, "TRANSFERENCIA DE LUIS", "restaurantes", origenCategoria = "manual")
        val repo = RepositorioAnalisis(db, backgroundScope) { hoy }
        val r = repo.calcular(Vista.P1, sep).resumen
        assertEquals(Dinero(2_000), r.totales.gastos)
        assertEquals(Dinero.CERO, r.totales.ingresos)
        assertEquals(Dinero(2_000), r.categorias.single { it.categoria == Categoria.RESTAURANTES }.gasto)
        assertEquals(Dinero(2_000), repo.calcularAno(Vista.P1, 2026).gastos)
        assertEquals(Dinero.CERO, repo.calcularAno(Vista.P1, 2026).ingresos)
    }

    // ---- El resumen del año ----

    @Test
    fun elResumenDelAnoSumaElAnoDeLaVistaSinTraspasosNiInversion() = runTest {
        val repo = RepositorioAnalisis(db, backgroundScope) { hoy }
        val r = repo.calcularAno(Vista.CONJUNTA, 2026)

        assertEquals(Dinero(510_000), r.ingresos)
        assertEquals(Dinero(95_196), r.gastos)
        assertEquals(Dinero(20_000), r.invertido)
        assertEquals(Dinero(414_804), r.ahorro)
        assertEquals(listOf(Categoria.SUPERMERCADO, Categoria.SUSCRIPCIONES), r.categorias.map { it.categoria })
        assertEquals(listOf(Dinero(90_000), Dinero(5_196)), r.categorias.map { it.gasto })
        assertEquals(12, r.meses.size)
        assertEquals(Dinero(51_299), r.meses[8].gastos)
        // Hay movimientos de la cuenta desde 2025: cuentan los meses cerrados de 2026, de enero a agosto.
        assertEquals((1..8).map { YearMonth.of(2026, it) }, r.mesesContados)
        assertEquals(Dinero(5_487), r.mediaGastos)
        assertEquals(YearMonth.of(2026, 8), r.mesMasGasto?.mes)
        assertEquals(YearMonth.of(2026, 1), r.mesMenosGasto?.mes)
    }

    @Test
    fun elResumenDelAnoRespetaLaVistaYDesdeCuandoTieneDatos() = runTest {
        val repo = RepositorioAnalisis(db, backgroundScope) { hoy }
        // La cuenta de p1 solo tiene un movimiento, de este mes: no hay meses cerrados y cuenta el mes en curso.
        val deP1 = repo.calcularAno(Vista.P1, 2026)
        assertEquals(Dinero(3_000), deP1.gastos)
        assertEquals(listOf(sep), deP1.mesesContados)
        assertEquals(Dinero(3_000), deP1.mediaGastos)
        assertEquals(null, deP1.mesMasGasto)
        // El total suma las cuentas vivas de todos; la cuenta borrada no cuenta.
        assertEquals(Dinero(98_196), repo.calcularAno(Vista.TOTAL, 2026).gastos)
        // Un año anterior, entero.
        val anterior = repo.calcularAno(Vista.CONJUNTA, 2025)
        assertEquals(Dinero(9_900), anterior.gastos)
        assertEquals(12, anterior.mesesContados.size)
        assertEquals(Dinero(825), anterior.mediaGastos)
        // Y uno sin nada.
        assertEquals(false, repo.calcularAno(Vista.P2, 2026).hayDatos)
    }

    @Test
    fun losAnosVanDelPrimeroConMovimientosAlActualYElResumenSigueVivo() = runTest {
        val repo = RepositorioAnalisis(db, backgroundScope) { hoy }
        assertEquals(listOf(2026, 2025), repo.anos().first())

        val flujo = repo.resumenAnual(Vista.P1, 2026)
        assertEquals(Dinero(3_000), flujo.first().gastos)
        db.runInTransaction { movimiento("p1", "p2", "2026-03-15", -2_000, "OTRO BAR INVENTADO", "restaurantes") }
        val despues = flujo.first { it.gastos != Dinero(3_000) }
        assertEquals(Dinero(5_000), despues.gastos)
        // Ahora la cuenta tiene datos desde el 15 de marzo: marzo está a medias y cuentan los meses cerrados desde abril.
        assertEquals((4..8).map { YearMonth.of(2026, it) }, despues.mesesContados)
    }

    private fun cuenta(id: String, titular: String, borrado: Boolean = false) {
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, 'Banco Inventado', 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, NULL, " +
                "NULL, NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', ?)",
            arrayOf<Any>(id, "Cuenta $id", titular, "hash-$id", if (borrado) 1 else 0),
        )
    }

    private fun movimiento(
        cuenta: String,
        id: String,
        fecha: String,
        centimos: Long,
        descripcion: String,
        categoria: String?,
        borrado: Boolean = false,
        origenCategoria: String = "auto",
    ) {
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', ?, ?, NULL, 1, 'movil-a', ?)",
            arrayOf<Any?>(cuenta, id, fecha, centimos, descripcion, categoria, origenCategoria, if (borrado) 1 else 0),
        )
    }
}
