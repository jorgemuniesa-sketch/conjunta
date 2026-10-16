package es.carteraconjunta.app.buscador

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.busqueda.Buscador
import es.carteraconjunta.core.busqueda.CsvMovimientos
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.busqueda.Periodo
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Datos inventados: cuentas, importes y conceptos no son de nadie. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioBuscadorTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private val repo = RepositorioBuscador(db)
    private val sql get() = db.openHelper.writableDatabase

    @Before
    fun datos() {
        cuenta("ibercaja", "conjunta", alias = "Casa")
        cuenta("tr-p1", "p1")
        cuenta("vieja", "p2", borrado = true)
        movimiento("ibercaja", "m1", "2026-10-02", -4550, "COMPRA MERCADONA", "Mercadona S.A.", "supermercado", "auto")
        movimiento("ibercaja", "m2", "2026-09-28", 250000, "Nómina", null, "nomina", "manual")
        movimiento("tr-p1", "m3", "2026-10-05", -5000, "", null, null, null)
        movimiento("tr-p1", "m4", "2026-10-06", -100, "Borrado", null, null, null, borrado = true)
        movimiento("vieja", "m5", "2026-10-03", -700, "De cuenta borrada", null, null, null)
        movimiento("ibercaja", "m6", "no-es-fecha", -1, "Fila rara", null, null, null)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun leeCuentasVivasConSusDatos() {
        val cuentas = repo.leerCuentas()
        assertEquals(listOf("ibercaja", "tr-p1"), cuentas.map { it.id })
        assertEquals(Titular.CONJUNTA, cuentas[0].titular)
        assertEquals("Casa", nombreCuenta(cuentas[0]))
        assertEquals("Cuenta tr-p1", nombreCuenta(cuentas[1]))
        assertNull(cuentas[1].saldo)
    }

    @Test
    fun leeMovimientosVivosDeCuentasVivasEnElRango() {
        assertEquals(listOf("m3", "m1", "m2"), repo.leerMovimientos(null, null).map { it.id })
        val octubre = repo.leerMovimientos(LocalDate.parse("2026-10-01"), LocalDate.parse("2026-10-31"))
        assertEquals(listOf("m3", "m1"), octubre.map { it.id })
        val m1 = octubre.last()
        assertEquals(Dinero(-4550), m1.importe)
        assertEquals("Mercadona S.A.", m1.contraparte)
        assertEquals(Categoria.SUPERMERCADO, m1.categoria)
        assertEquals(OrigenCategoria.AUTO, m1.origenCategoria)
        assertEquals(listOf("m2"), repo.leerMovimientos(null, LocalDate.parse("2026-09-30")).map { it.id })
    }

    @Test
    fun losFlujosVuelvenAEmitirAlCambiarLaTabla() = runTest {
        assertEquals(3, repo.movimientos(null, null).first().size)
        movimiento("tr-p1", "m7", "2026-10-07", 1200, "Bizum de vuelta", null, null, null)
        assertEquals(4, repo.movimientos(null, null).first().size)
        assertEquals(2, repo.cuentas.first().size)
    }

    @Test
    fun buscarYExportarLoLeido() {
        val hoy = LocalDate.parse("2026-10-15")
        val cuentas = repo.leerCuentas()
        val movs = repo.leerMovimientos(null, null)
        val filtro = Filtro(texto = "mercadona", vista = Vista.CONJUNTA, periodo = Periodo.TODO)
        val resultado = Buscador.filtrar(movs, cuentas, filtro, hoy)
        assertEquals(listOf("m1"), resultado.map { it.id })
        val csv = CsvMovimientos.generar(resultado) { id -> cuentas.first { it.id == id }.let(::nombreCuenta) }
        assertTrue(csv.contains("02/10/2026;Casa;COMPRA MERCADONA;Mercadona S.A.;Supermercado;Gasto;-45,50;;\r\n"))
    }

    @Test
    fun nombresDeDiaYSigno() {
        assertEquals("Viernes, 2 de octubre de 2026", nombreDia(LocalDate.parse("2026-10-02")))
        assertEquals("+12,00\u00A0€", conSigno(Dinero(1200)))
        assertEquals("-0,05\u00A0€", conSigno(Dinero(-5)))
    }

    private fun cuenta(id: String, titular: String, alias: String? = null, borrado: Boolean = false) {
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, 'Banco Inventado', 'ES', ?, NULL, 'EUR', ?, 'p1', ?, NULL, NULL, " +
                "NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', ?)",
            arrayOf<Any?>(id, "Cuenta $id", titular, alias, "hash-$id", if (borrado) 1 else 0),
        )
    }

    private fun movimiento(
        cuenta: String,
        id: String,
        fecha: String,
        centimos: Long,
        descripcion: String,
        contraparte: String?,
        categoria: String?,
        origenCategoria: String?,
        borrado: Boolean = false,
    ) {
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, ?, 'banco', ?, ?, NULL, 1, 'movil-a', ?)",
            arrayOf<Any?>(cuenta, id, fecha, centimos, descripcion, contraparte, categoria, origenCategoria, if (borrado) 1 else 0),
        )
    }
}
