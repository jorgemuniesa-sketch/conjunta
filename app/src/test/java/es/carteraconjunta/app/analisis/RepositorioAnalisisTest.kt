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
        movimiento("conjunta", "n1", "2026-08-01", 250_000, "NOMINA EMPRESA INVENTADA", "nomina")
        movimiento("conjunta", "n2", "2026-09-01", 260_000, "NOMINA EMPRESA INVENTADA", "nomina")
        movimiento("conjunta", "a1", "2026-08-10", -40_000, "COMPRA TARJ. 1111 SUPER INVENTADO", "supermercado")
        movimiento("conjunta", "a2", "2026-09-10", -50_000, "COMPRA TARJ. 2222 SUPER INVENTADO", "supermercado")
        movimiento("conjunta", "t1", "2026-09-11", -100_000, "TRASPASO A OTRA CUENTA", "traspaso")
        movimiento("conjunta", "i1", "2026-09-12", -20_000, "TRADE REPUBLIC", "inversion")
        movimiento("conjunta", "b1", "2026-09-13", -77_700, "BORRADO", "compras", borrado = true)
        movimiento("p1", "p1", "2026-09-14", -3_000, "BAR INVENTADO", "restaurantes")
        movimiento("vieja", "v1", "2026-09-14", -8_800, "CUENTA BORRADA", "compras")
        movimiento("conjunta", "x1", "2025-01-10", -9_900, "MUY ANTIGUO", "compras")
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
        // Meses previos con datos: junio, julio y agosto. (12,99 + 12,99 + 412,99) / 3 = 146,32 €.
        assertEquals(3, resumen.mesesMedia)
        assertEquals(Dinero(14_632), resumen.mediaDeGasto(null))
        assertEquals(Dinero(13_333), resumen.mediaDeGasto(Categoria.SUPERMERCADO))
        assertEquals(Dinero(1_299), resumen.mediaDeGasto(Categoria.SUSCRIPCIONES))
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
    ) {
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', ?, 'auto', NULL, 1, 'movil-a', ?)",
            arrayOf<Any?>(cuenta, id, fecha, centimos, descripcion, categoria, if (borrado) 1 else 0),
        )
    }
}
