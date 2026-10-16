package es.carteraconjunta.app.datos

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.banco.NormalizarMovimientos
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReparacionesTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private val sql get() = db.openHelper.writableDatabase
    private val ahora = 1_800_000_000_000L

    @After
    fun cerrar() = db.close()

    private fun movimiento(cuenta: String, id: String) = sql.execSQL(
        "INSERT INTO movements (account_id, id, date, amount_cents, description, source, actualizado_en, origen, borrado) " +
            "VALUES (?, ?, '2026-09-28', -3000, '', 'banco', 1, 'otro', 0)",
        arrayOf<Any>(cuenta, id),
    )

    private fun cuenta(id: String) = sql.execSQL(
        "INSERT INTO accounts (id, bank, country, name, currency, owner, connected_by, status, last_sync, " +
            "identification_hash, actualizado_en, origen, borrado) " +
            "VALUES (?, 'Banco inventado', 'ES', 'Cuenta', 'EUR', 'p1', 'p1', 'activa', ?, ?, 1, 'otro', 0)",
        arrayOf<Any>(id, ahora - 1000, "hash-$id"),
    )

    /**
     * La app de la prueba pasa sus propias reparaciones al arrancar, en segundo plano y con estas mismas preferencias: se
     * espera a que acabe para que no marque ni quite nada en medio de la prueba.
     */
    private fun esperarArranque() = runBlocking { ApplicationProvider.getApplicationContext<AppConjunta>().reparaciones?.join() }

    private fun contar(consulta: String): Int = sql.query(consulta).use { c -> c.moveToFirst(); c.getInt(0) }

    @Test
    fun quitaLosDuplicadosPorTransactionIdYFuerzaARelee90Dias() = runTest {
        cuenta("tr")
        cuenta("ibercaja")
        movimiento("tr", "tx:aaa")
        movimiento("tr", "tx:bbb")
        movimiento("tr", "h:0123")
        movimiento("ibercaja", "er:1")
        sql.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, source, actualizado_en, origen, borrado) " +
                "VALUES ('detectado-1', 'p1', NULL, 3000, 1, '2026-08-03', 'detectado', 1, 'otro', 0)",
        )
        sql.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, source, actualizado_en, origen, borrado) " +
                "VALUES ('mio', 'p1', 'IE00B5BMR087', 3000, 1, '2026-08-03', 'manual', 1, 'otro', 0)",
        )

        assertTrue(Reparaciones.quitarDuplicadosPorTransactionId(db, "este", ahora))

        assertEquals(2, contar("SELECT COUNT(*) FROM movements WHERE id LIKE 'tx:%' AND borrado = 1 AND origen = 'este'"))
        assertEquals(1, contar("SELECT COUNT(*) FROM movements WHERE id = 'h:0123' AND borrado = 0"))
        assertEquals(1, contar("SELECT COUNT(*) FROM movements WHERE id = 'er:1' AND borrado = 0"))
        assertEquals(1, contar("SELECT COUNT(*) FROM accounts WHERE id = 'tr' AND last_sync < ${ahora - 88L * 24 * 3600 * 1000}"))
        assertEquals(1, contar("SELECT COUNT(*) FROM accounts WHERE id = 'ibercaja' AND last_sync = ${ahora - 1000}"))
        assertEquals(0, contar("SELECT COUNT(*) FROM plans WHERE id = 'detectado-1'"))
        assertEquals(1, contar("SELECT COUNT(*) FROM plans WHERE id = 'mio'"))
    }

    @Test
    fun sinDuplicadosNoHaceNada() = runTest {
        cuenta("ibercaja")
        movimiento("ibercaja", "er:1")
        assertFalse(Reparaciones.quitarDuplicadosPorTransactionId(db, "este", ahora))
        assertEquals(0, contar("SELECT COUNT(*) FROM movements WHERE borrado = 1"))
    }

    private fun movimientoHash(cuenta: String, fecha: String, centimos: Long, n: Int) = sql.execSQL(
        "INSERT INTO movements (account_id, id, date, amount_cents, description, source, actualizado_en, origen, borrado) " +
            "VALUES (?, ?, ?, ?, '', 'banco', 1, 'otro', 0)",
        arrayOf<Any>(
            cuenta,
            NormalizarMovimientos.idPorHash(LocalDate.parse(fecha), Dinero(centimos), "", null, n),
            fecha,
            centimos,
        ),
    )

    @Test
    fun quitaLasCopiasDePaginasRepetidasYDejaLasReales() = runTest {
        cuenta("tr")
        cuenta("ibercaja")
        (1..30).forEach { movimientoHash("tr", "2026-09-28", -3000, it) } // un movimiento real
        (1..60).forEach { movimientoHash("tr", "2026-09-21", -3000, it) } // dos reales iguales
        movimiento("ibercaja", "er:1")
        movimiento("ibercaja", "er:2")

        assertTrue(Reparaciones.quitarDuplicadosPorPaginasRepetidas(db))

        assertEquals(1, contar("SELECT COUNT(*) FROM movements WHERE account_id = 'tr' AND date = '2026-09-28'"))
        assertEquals(2, contar("SELECT COUNT(*) FROM movements WHERE account_id = 'tr' AND date = '2026-09-21'"))
        assertEquals(2, contar("SELECT COUNT(*) FROM movements WHERE account_id = 'ibercaja'"))
        val esperado = NormalizarMovimientos.idPorHash(LocalDate.parse("2026-09-28"), Dinero(-3000), "", null, 1)
        assertEquals(1, contar("SELECT COUNT(*) FROM movements WHERE id = '$esperado'"))
    }

    @Test
    fun sinPaginasRepetidasNoBorraNada() = runTest {
        cuenta("tr")
        movimientoHash("tr", "2026-09-28", -3000, 1)
        movimientoHash("tr", "2026-09-28", -3000, 2)
        movimientoHash("tr", "2026-09-21", -3000, 1)
        assertFalse(Reparaciones.quitarDuplicadosPorPaginasRepetidas(db))
        assertEquals(3, contar("SELECT COUNT(*) FROM movements"))
    }

    @Test
    fun alActualizarSeVuelvenADeducirLasComprasUnaSolaVez() = runTest {
        val contexto = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = contexto.getSharedPreferences("reparaciones", android.content.Context.MODE_PRIVATE)
        esperarArranque()
        // Una instalación nueva, sin compras guardadas: no hay nada que rehacer.
        prefs.edit().clear().commit()
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))

        // Con compras de una versión anterior, la primera vez pide recalcular (pasan al día de la ejecución)…
        prefs.edit().clear().commit()
        sql.execSQL(
            "INSERT INTO purchases (movement_id, person, isin, plan_id, date, amount_cents, price, price_date, shares, " +
                "assigned_by, actualizado_en, origen, borrado) VALUES ('m1', 'p1', 'IE00B4L5Y983', 'plan', '2026-10-09', 2500, " +
                "'100', '2026-10-09', '0.250000', 'plan', 1, 'otro', 0)",
        )
        assertTrue(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        Reparaciones.recalculado(contexto)
        // …y las siguientes ya no.
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
    }

    @Test
    fun siLaAppSeCierraAntesDeRecalcularElSiguienteArranqueLoPideOtraVez() = runTest {
        val contexto = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = contexto.getSharedPreferences("reparaciones", android.content.Context.MODE_PRIVATE)
        esperarArranque()
        prefs.edit().clear().commit()
        sql.execSQL(
            "INSERT INTO category_rules (id, keyword, category, priority, actualizado_en, origen, borrado) VALUES " +
                "('inicial-supermercado-mercadona', 'mercadona', 'supermercado', 1200, 0, 'otro', 0)",
        )
        assertTrue(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        // Android cierra la app en medio del recálculo: no se ha llamado a `recalculado`, así que el siguiente arranque
        // lo vuelve a pedir aunque las reparaciones ya estén marcadas…
        assertTrue(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        // …hasta que un recálculo termina.
        Reparaciones.recalculado(contexto)
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
    }

    @Test
    fun unRecalculoQueSeCortaSeTerminaAlSiguienteArranque() = runTest {
        val contexto = ApplicationProvider.getApplicationContext<android.content.Context>()
        esperarArranque()
        // Un móvil al día: nada que reparar ni que recalcular.
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        // Llega lo del otro móvil y empieza el recálculo (`alCambiarMovimientos` lo apunta antes de empezar), pero Android
        // cierra la app antes de que termine: el siguiente arranque lo pide…
        Reparaciones.pedirRecalculo(contexto)
        assertTrue(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        // …y, cuando un recálculo termina, ya no.
        ApplicationProvider.getApplicationContext<AppConjunta>().alCambiarMovimientos()
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
    }

    @Test
    fun unRecalculoQueTerminaNoQuitaElQueSePidioMientrasTanto() = runTest {
        val contexto = ApplicationProvider.getApplicationContext<android.content.Context>()
        esperarArranque()
        // Una lectura del banco empieza su recálculo y, mientras, una sincronización pide otro, que espera su turno.
        Reparaciones.pedirRecalculo(contexto)
        val primera = Reparaciones.pedidos(contexto)
        Reparaciones.pedirRecalculo(contexto)
        // Termina el primero: el segundo sigue pendiente (si Android cierra la app ahora, el arranque lo hace)…
        Reparaciones.recalculado(contexto, primera)
        assertTrue(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        // …hasta que también termina.
        Reparaciones.recalculado(contexto, Reparaciones.pedidos(contexto))
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
    }

    @Test
    fun alActualizarSeVuelvenACategorizarLosMovimientosUnaSolaVez() = runTest {
        val contexto = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = contexto.getSharedPreferences("reparaciones", android.content.Context.MODE_PRIVATE)
        esperarArranque()
        // Una instalación nueva, sin palabras clave sembradas: no hay nada que recategorizar.
        prefs.edit().clear().commit()
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        // Con las palabras clave de una versión anterior, la primera vez pide recalcular las categorías con las nuevas…
        prefs.edit().clear().commit()
        sql.execSQL(
            "INSERT INTO category_rules (id, keyword, category, priority, actualizado_en, origen, borrado) VALUES " +
                "('inicial-supermercado-mercadona', 'mercadona', 'supermercado', 1200, 0, 'otro', 0)",
        )
        assertTrue(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        Reparaciones.recalculado(contexto)
        // …y las siguientes ya no.
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
    }

    @Test
    fun alActualizarSeVuelvenAPonerLosBizumEnBizumUnaSolaVez() = runTest {
        val contexto = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = contexto.getSharedPreferences("reparaciones", android.content.Context.MODE_PRIVATE)
        esperarArranque()
        // Una instalación nueva, que aún no ha categorizado nada: no hay nada que recategorizar.
        prefs.edit().clear().commit()
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        // Un móvil que ya categorizaba con la versión anterior (todas las demás reparaciones hechas): la primera vez pide
        // recalcular para poner los Bizum en Bizum…
        prefs.edit().clear().commit()
        Reparaciones.aplicar(contexto, db, "movil-a", ahora)
        Reparaciones.recalculado(contexto)
        prefs.edit().remove("bizum_todo_a_bizum_v1").commit()
        sql.execSQL(
            "INSERT INTO category_rules (id, keyword, category, priority, actualizado_en, origen, borrado) VALUES " +
                "('inicial-bizum-bizum', 'bizum', 'bizum', 100, 0, 'otro', 0)",
        )
        assertTrue(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        Reparaciones.recalculado(contexto)
        assertTrue(prefs.getBoolean("bizum_todo_a_bizum_v1", false))
        // …y las siguientes ya no.
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
    }

    @Test
    fun alActualizarSeVuelvenAEmparejarLosTraspasosUnaSolaVez() = runTest {
        val contexto = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = contexto.getSharedPreferences("reparaciones", android.content.Context.MODE_PRIVATE)
        esperarArranque()
        // Un móvil que ya categorizaba con la versión anterior (todas las demás reparaciones hechas): la primera vez pide
        // recalcular para volver a emparejar los traspasos…
        prefs.edit().clear().commit()
        Reparaciones.aplicar(contexto, db, "movil-a", ahora)
        Reparaciones.recalculado(contexto)
        prefs.edit().remove("traspasos_repartidos_v1").commit()
        sql.execSQL(
            "INSERT INTO category_rules (id, keyword, category, priority, actualizado_en, origen, borrado) VALUES " +
                "('inicial-bizum-bizum', 'bizum', 'bizum', 100, 0, 'otro', 0)",
        )
        assertTrue(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        Reparaciones.recalculado(contexto)
        assertTrue(prefs.getBoolean("traspasos_repartidos_v1", false))
        // …y las siguientes ya no.
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
    }

    @Test
    fun alActualizarSeRecategorizaYCadaCuentaSeReleeEnteraUnaSolaVez() = runTest {
        val contexto = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = contexto.getSharedPreferences("reparaciones", android.content.Context.MODE_PRIVATE)
        esperarArranque()
        // Un móvil que ya categorizaba con la versión anterior (todas las demás reparaciones hechas).
        prefs.edit().clear().commit()
        Reparaciones.aplicar(contexto, db, "movil-a", ahora)
        Reparaciones.recalculado(contexto)
        prefs.edit().remove("cuenta_otra_parte_v1").remove("releer_enteras_cuenta_otra_parte").commit()
        sql.execSQL(
            "INSERT INTO category_rules (id, keyword, category, priority, actualizado_en, origen, borrado) VALUES " +
                "('inicial-bizum-bizum', 'bizum', 'bizum', 100, 0, 'otro', 0)",
        )
        assertFalse(Reparaciones.faltaReleer(contexto, "cta-1"))
        // La primera vez pide recalcular (el nombre de la transferencia ya no impide un traspaso) y releer las cuentas…
        assertTrue(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        Reparaciones.recalculado(contexto)
        assertTrue(Reparaciones.faltaReleer(contexto, "cta-1"))
        assertTrue(Reparaciones.faltaReleer(contexto, "cta-2"))
        // …cada una hasta que se lee entera…
        Reparaciones.releida(contexto, "cta-1")
        assertFalse(Reparaciones.faltaReleer(contexto, "cta-1"))
        assertTrue(Reparaciones.faltaReleer(contexto, "cta-2"))
        // …y arrancar otra vez no lo vuelve a pedir.
        assertFalse(Reparaciones.aplicar(contexto, db, "movil-a", ahora))
        assertFalse(Reparaciones.faltaReleer(contexto, "cta-1"))
    }
}
