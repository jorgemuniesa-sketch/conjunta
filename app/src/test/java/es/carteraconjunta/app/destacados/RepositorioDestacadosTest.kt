package es.carteraconjunta.app.destacados

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.analisis.RepositorioAnalisis
import es.carteraconjunta.app.cartera.RepositorioCartera
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.app.presupuestos.RepositorioPresupuestos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Destacado
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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
import java.time.LocalDate
import java.time.YearMonth

/** Datos inventados: cuentas, importes y comercios no son de nadie. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioDestacadosTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private val sql get() = db.openHelper.writableDatabase
    private val hoy = LocalDate.parse("2026-10-15")
    private val octubre = YearMonth.of(2026, 10)
    private var reloj = 1_000L

    private val movimientos = RepositorioMovimientos(db, { "movil-a" }, { reloj })
    private val analisis = RepositorioAnalisis(db, CoroutineScope(Dispatchers.Unconfined)) { hoy }
    private val presupuestos = RepositorioPresupuestos(db, { "movil-a" }, { reloj++ }, movimientos, analisis)
    private val cartera = RepositorioCartera(db, { "movil-a" }, { reloj++ })

    private fun repositorio(ambito: CoroutineScope, ocultos: Flow<Set<String>> = flowOf(emptySet())) =
        RepositorioDestacados(db, ambito, analisis, presupuestos.presupuestos, movimientos.cuentas, cartera.planes, ocultos) { hoy }

    @Test
    fun seLeenDosAnosParaEsperarElCargoDeCadaAnoYLoQueNoEsUnReciboNoSeEspera() = runTest {
        // El seguro del coche de los dos últimos octubres: el de este se espera el 20, y deja el saldo de casa en 45 €.
        movimiento("casa", "seguro-24", "2024-10-21", -41_260, "SEGURO COCHE INVENTADO", "seguros")
        movimiento("casa", "seguro-25", "2025-10-20", -45_500, "SEGURO COCHE INVENTADO", "seguros")
        val ocultos = MutableStateFlow(emptySet<String>())
        val repo = repositorio(backgroundScope, ocultos)
        val conjunta = repo.inicio.filterNotNull().first().getValue(Vista.CONJUNTA).prevision
        val seguro = conjunta.cargos.single()
        assertEquals(LocalDate.parse("2026-10-20"), seguro.fecha)
        assertEquals(12, seguro.cadaMeses)
        assertEquals(Dinero(50_000 - 45_500), conjunta.saldoFinDeMes)
        val recibo = conjunta.recibos.single { it.cadaMeses == 12 }
        // Decir que no es un recibo lo saca de lo previsto al momento; el recibo sigue entre los de la vista.
        ocultos.value = setOf(recibo.claveParaOcultar)
        val sin = repo.inicio.filterNotNull().first { it.getValue(Vista.CONJUNTA).prevision.ocultos.isNotEmpty() }.getValue(Vista.CONJUNTA).prevision
        assertTrue(sin.cargos.isEmpty())
        assertEquals(Dinero(50_000), sin.saldoFinDeMes)
        assertTrue(sin.recibos.any { it.id == recibo.id })
    }

    @Before
    fun datos() {
        cuenta("casa", "conjunta", 50_000, "Cuenta de casa inventada")
        cuenta("ana", "p1", 200_000, "Cuenta de Ana inventada")
        cuenta("broker", "p2", 12_000, "Efectivo inventado", banco = "Trade Republic")
        cuenta("vieja", "conjunta", 999_999, "Cuenta borrada", borrado = true)
        // De junio a septiembre: la compra cada semana, el alquiler el 5, una suscripción el 20 y la nómina el 28.
        listOf("2026-06", "2026-07", "2026-08", "2026-09").forEach { mes ->
            listOf("03", "10", "17", "24").forEach { movimiento("casa", "s-$mes-$it", "$mes-$it", -10_000, "SUPER INVENTADO", "supermercado") }
            movimiento("casa", "a-$mes", "$mes-05", -89_000, "RECIBO ALQUILER INVENTADO", "hogar")
            movimiento("ana", "f-$mes", "$mes-20", -1_299, "STREAMFLIX.COM", "suscripciones")
            movimiento("ana", "n-$mes", "$mes-28", 224_000, "NOMINA EMPRESA INVENTADA SL", "nomina")
        }
        // El 1 de junio, un traspaso en las cuentas de Ana y del bróker (no cuenta en las cifras): así cada cuenta tiene
        // movimientos desde los primeros días de junio y ese mes cuenta en las medias.
        movimiento("ana", "t-ana", "2026-06-01", 5_000, "TRASPASO INVENTADO", "traspaso")
        movimiento("broker", "t-broker", "2026-06-01", -5_000, "TRASPASO INVENTADO", "traspaso")
        // Octubre hasta el 15.
        movimiento("casa", "s-oct-03", "2026-10-03", -10_000, "SUPER INVENTADO", "supermercado")
        movimiento("casa", "s-oct-10", "2026-10-10", -10_000, "SUPER INVENTADO", "supermercado")
        movimiento("casa", "a-oct", "2026-10-05", -89_000, "RECIBO ALQUILER INVENTADO", "hogar")
        movimiento("casa", "b-oct", "2026-10-12", -3_500, "BAR INVENTADO", "restaurantes")
        movimiento("casa", "m-oct", "2026-10-12", -40_000, "MUEBLES INVENTADOS", "compras")
        movimiento("broker", "i-oct-05", "2026-10-05", -5_000, "", "inversion")
        movimiento("broker", "i-oct-12", "2026-10-12", -5_000, "", "inversion")
        // Lo borrado y lo de una cuenta borrada no cuentan.
        movimiento("casa", "x-oct", "2026-10-13", -77_700, "BORRADO INVENTADO", "compras", borrado = true)
        movimiento("vieja", "v-oct", "2026-10-13", -8_800, "DE LA CUENTA BORRADA", "compras")
        // Un plan de 50 € cada lunes de la persona 2.
        sql.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, `end`, source, actualizado_en, origen, borrado) " +
                "VALUES ('plan-1', 'p2', NULL, 5000, 1, '2026-06-01', NULL, 'detectado', 1, 'movil-a', 0)",
        )
    }

    @After
    fun cerrar() = db.close()

    private suspend fun conPresupuestos() {
        val junio = YearMonth.of(2026, 6)
        presupuestos.guardar(Vista.TOTAL, Categoria.SUPERMERCADO, Dinero(30_000), junio)
        presupuestos.guardar(Vista.TOTAL, Categoria.RESTAURANTES, Dinero(2_000), junio)
        presupuestos.guardar(Vista.CONJUNTA, null, Dinero(100_000), junio)
    }

    @Test
    fun lasCifrasSonLasDelAnalisisYLasDeLosPresupuestosAlCentimo() = runTest {
        conPresupuestos()
        val inicio = repositorio(backgroundScope).calcular()
        assertEquals(Vista.entries.toSet(), inicio.keys)

        var comprobados = 0
        for (vista in Vista.entries) {
            val destacados = inicio.getValue(vista).destacados
            val resumen = analisis.calcular(vista, octubre).resumen
            val progreso = presupuestos.progreso(vista, octubre) { hoy }.first()

            // Los presupuestos: lo gastado y la previsión que pinta Movimientos.
            assertEquals(
                progreso.filter { it.pasado }.map { Triple(it.categoria, it.gastado, it.limite) }.toSet(),
                destacados.filterIsInstance<Destacado.PresupuestoSuperado>().map { Triple(it.categoria, it.gastado, it.limite) }.toSet(),
            )
            assertEquals(
                progreso.filter { it.seVaAPasar }.map { Triple(it.categoria, it.proyeccion, it.limite) }.toSet(),
                destacados.filterIsInstance<Destacado.PresupuestoEnRiesgo>().map { Triple(it.categoria, it.prevision, it.limite) }.toSet(),
            )
            // El gasto del mes, lo invertido y cada categoría: los totales del análisis.
            destacados.filterIsInstance<Destacado.RitmoDeGasto>().forEach {
                assertEquals(resumen.totales.gastos, it.gastado)
                assertEquals(resumen.mesesMedia, it.meses)
                comprobados++
            }
            destacados.filterIsInstance<Destacado.Invertido>().forEach {
                assertEquals(resumen.totales.invertido, it.importe)
                assertEquals(resumen.anterior.invertido, it.mesAnterior)
                comprobados++
            }
            destacados.filterIsInstance<Destacado.CategoriaDesviada>().forEach { d ->
                assertEquals(resumen.categorias.first { it.categoria == d.categoria }.gasto, d.gastado)
                comprobados++
            }
            comprobados += destacados.count { it is Destacado.PresupuestoSuperado || it is Destacado.PresupuestoEnRiesgo }
        }
        // Y no es que no hubiera nada que comparar.
        assertTrue("Solo se han comprobado $comprobados cifras", comprobados >= 6)
    }

    @Test
    fun loDestacadoDelTotalEnSuOrden() = runTest {
        conPresupuestos()
        val inicio = repositorio(backgroundScope).calcular()
        assertEquals(
            listOf(
                // 35 € en restaurantes con un límite de 20 €.
                Destacado.PresupuestoSuperado(Categoria.RESTAURANTES, Dinero(3_500), Dinero(2_000)),
                // Supermercado: 200 € más 400 € de media por los 16 días que faltan de 31.
                Destacado.PresupuestoEnRiesgo(Categoria.SUPERMERCADO, Dinero(20_000), Dinero(30_000), Dinero(40_645)),
                // 1.525 € gastados frente a los 1.090 € que se llevaban otros meses el día 15.
                Destacado.RitmoDeGasto(Dinero(152_500), Dinero(109_000), 4),
                Destacado.GastoGrande("MUEBLES INVENTADOS", Categoria.COMPRAS, Dinero(40_000), LocalDate.parse("2026-10-12")),
                Destacado.Invertido(Dinero(10_000), Dinero.CERO),
            ),
            inicio.getValue(Vista.TOTAL).destacados,
        )
        // En la vista conjunta mandan su presupuesto y sus cuentas; lo invertido es de la persona 2.
        val conjunta = inicio.getValue(Vista.CONJUNTA)
        assertEquals(Destacado.PresupuestoSuperado(null, Dinero(152_500), Dinero(100_000)), conjunta.destacados.first())
        assertTrue(conjunta.destacados.none { it is Destacado.Invertido })
        assertEquals(setOf("casa"), conjunta.cuentas.keys)
    }

    @Test
    fun losProximosCargosYElSaldoPrevistoSalenDeLasCuentasDeLaVista() = runTest {
        val inicio = repositorio(backgroundScope).calcular()

        val total = inicio.getValue(Vista.TOTAL).prevision
        // Falta la suscripción del día 20; el alquiler del 5 ya ha llegado.
        val cargo = total.cargos.single()
        assertEquals("STREAMFLIX.COM", cargo.nombre)
        assertEquals("ana", cargo.cuentaId)
        assertEquals(LocalDate.parse("2026-10-20"), cargo.fecha)
        assertEquals(Dinero(1_299), total.totalCargos)
        assertEquals(Dinero(224_000), total.totalIngresos)
        // El plan: los lunes 5 y 12 ya salieron; quedan el 19 y el 26.
        assertEquals(listOf(19, 26), total.otros.map { it.fecha.dayOfMonth })
        assertEquals(Dinero(-10_000), total.netoOtros)
        // 500 € + 2.000 € + 120 € de hoy, menos 12,99 €, más la nómina y menos dos ejecuciones del plan.
        assertEquals(Dinero(262_000), total.saldoHoy)
        assertEquals(Dinero(262_000 - 1_299 + 224_000 - 10_000), total.saldoFinDeMes)
        assertTrue(total.enNegativo.isEmpty())
        assertEquals(setOf("casa", "ana", "broker"), inicio.getValue(Vista.TOTAL).cuentas.keys)

        // En la conjunta no queda nada por llegar; en la de la persona 2, las dos ejecuciones del plan.
        assertFalse(inicio.getValue(Vista.CONJUNTA).prevision.hayPrevistos)
        assertEquals(Dinero(50_000), inicio.getValue(Vista.CONJUNTA).prevision.saldoFinDeMes)
        assertEquals(Dinero(2_000), inicio.getValue(Vista.P2).prevision.saldoFinDeMes)
        assertEquals(Dinero(200_000 - 1_299 + 224_000), inicio.getValue(Vista.P1).prevision.saldoFinDeMes)

        // El calendario de cada vista sale de la misma pasada: a fin de mes dice el mismo saldo, y sigue 60 días.
        Vista.entries.forEach { vista ->
            val delMes = inicio.getValue(vista).prevision
            val calendario = inicio.getValue(vista).calendario!!
            assertEquals(delMes.saldoFinDeMes, calendario.dia(delMes.mes.atEndOfMonth())!!.saldo)
            assertEquals(delMes.hoy.plusDays(60), calendario.hasta)
        }
    }

    @Test
    fun laPrevisionDeGastoNoBajaDeLoGastadoMasLosRecibosQueFaltanYEsLaDelPresupuesto() = runTest {
        // Como en la app: el análisis pide los recibos que faltan a «Próximos cargos». En la vista de Ana, la media de los
        // 16 días que quedan (6,70 € de los 12,99 € de la suscripción) se quedaría corta: la suscripción del 20 entera.
        lateinit var repo: RepositorioDestacados
        val conRecibos = RepositorioAnalisis(db, backgroundScope, recibos = { vista, dia -> repo.recibosQueFaltan(vista, dia) }) { hoy }
        repo = RepositorioDestacados(db, backgroundScope, conRecibos, presupuestos.presupuestos, movimientos.cuentas, cartera.planes, flowOf(emptySet())) { hoy }
        val ana = repo.calcular().getValue(Vista.P1)
        val gastado = conRecibos.calcular(Vista.P1, octubre).resumen.totales.gastos
        assertEquals(Dinero(1_299), ana.prevision.totalCargos)
        assertEquals(gastado + Dinero(1_299), ana.prevision.gastoPrevisto)
        // El presupuesto del gasto total de Ana da la misma «Previsión a fin de mes».
        val conPresupuesto = RepositorioPresupuestos(db, { "movil-a" }, { reloj++ }, movimientos, conRecibos)
        conPresupuesto.guardar(Vista.P1, null, Dinero(100_000), octubre)
        val total = conPresupuesto.progreso(Vista.P1, octubre) { hoy }.first().single()
        assertEquals(ana.prevision.gastoPrevisto, total.proyeccion)
        // El widget lee lo mismo.
        assertEquals(ana.prevision, repo.previsiones(hoy).getValue(Vista.P1))
    }

    @Test
    fun laPrevisionDeLosWidgetsEsLaMismaQueLaDeInicio() = runTest {
        // Una sola previsión: la que leen los widgets para el ahorro previsto es, vista a vista, la de «Próximos cargos».
        val repo = repositorio(backgroundScope)
        val deInicio = repo.calcular().mapValues { it.value.prevision }
        assertEquals(deInicio, repo.previsiones(hoy))
    }

    @Test
    fun unBizumQueEntraCadaMesNoSeEsperaNiEnInicioNiEnElWidget() = runTest {
        // Luis le pasa a Ana 30 € por Bizum cada día 10, guardado como lo categoriza la app: devolución en Bizum. El 15 el
        // de octubre aún no ha llegado; ni así es un ingreso que falte (decidido por el dueño el 24 de octubre de 2026).
        listOf("2026-06", "2026-07", "2026-08", "2026-09").forEach { mes ->
            movimiento("ana", "bz-$mes", "$mes-10", 3_000, "BIZUM ABONO DE LUIS GIMNASIO", "bizum", par = "devolucion")
        }
        val repo = repositorio(backgroundScope)
        val inicio = repo.calcular()
        val ana = inicio.getValue(Vista.P1)
        // Solo falta la nómina, que se sigue esperando como siempre; el saldo previsto no cuenta con los 30 €.
        assertEquals(listOf(Categoria.NOMINA), ana.prevision.ingresos.map { it.categoria })
        assertEquals(Dinero(224_000), ana.prevision.totalIngresos)
        assertEquals(Dinero(200_000 - 1_299 + 224_000), ana.prevision.saldoFinDeMes)
        assertTrue(ana.prevision.series.none { it.categoria == Categoria.BIZUM })
        assertTrue(ana.destacados.none { it is Destacado.IngresoRetrasado })
        assertTrue(ana.calendario!!.previstos.none { it.categoria == Categoria.BIZUM })
        // El widget lee la misma previsión, vista a vista.
        assertEquals(inicio.mapValues { it.value.prevision }, repo.previsiones(hoy))
    }

    @Test
    fun unaCuentaQueSeQuedariaEnNegativoEsLoPrimero() = runTest {
        // Con 10 € en la cuenta de la persona 1, la suscripción del día 20 la deja en negativo hasta que llega la nómina.
        sql.execSQL("UPDATE accounts SET balance_cents = 1000 WHERE id = 'ana'")
        val ana = repositorio(backgroundScope).calcular().getValue(Vista.P1)
        assertEquals(Destacado.SaldoNegativo("ana", LocalDate.parse("2026-10-20"), Dinero(-299), Dinero(1_000)), ana.destacados.first())
        assertEquals(listOf("ana"), ana.prevision.enNegativo.map { it.cuentaId })
        assertEquals("Cuenta de Ana inventada", ana.cuentas.getValue("ana").nombre)
    }

    @Test
    fun elFlujoEmpiezaVacioYSeRecalculaAlCambiarMovimientosYPresupuestos() = runTest {
        val repo = repositorio(backgroundScope)
        assertNull(repo.inicio.value)
        val primero = repo.inicio.filterNotNull().first().getValue(Vista.TOTAL)
        assertTrue(primero.destacados.none { it is Destacado.PresupuestoSuperado })

        // Dentro de una transacción de Room, para que su registro de cambios avise al flujo.
        db.runInTransaction { movimiento("casa", "b2-oct", "2026-10-14", -1_500, "BAR INVENTADO", "restaurantes") }
        presupuestos.guardar(Vista.TOTAL, Categoria.RESTAURANTES, Dinero(2_000), YearMonth.of(2026, 6))
        val despues = repo.inicio.filterNotNull().first { inicio -> inicio.getValue(Vista.TOTAL).destacados.any { it is Destacado.PresupuestoSuperado } }
        assertEquals(
            Destacado.PresupuestoSuperado(Categoria.RESTAURANTES, Dinero(5_000), Dinero(2_000)),
            despues.getValue(Vista.TOTAL).destacados.first(),
        )
    }

    private fun cuenta(id: String, titular: String, saldo: Long, nombre: String, banco: String = "Banco Inventado", borrado: Boolean = false) {
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, ?, 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, ?, " +
                "?, NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', ?)",
            arrayOf<Any>(id, banco, nombre, titular, saldo, hoy.toString(), "hash-$id", if (borrado) 1 else 0),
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
        par: String? = null,
    ) {
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', ?, 'auto', ?, 1, 'movil-a', ?)",
            arrayOf<Any?>(cuenta, id, fecha, centimos, descripcion, categoria, par, if (borrado) 1 else 0),
        )
    }
}
