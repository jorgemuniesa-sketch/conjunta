package es.carteraconjunta.app.movimientos

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.analisis.RepositorioAnalisis
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.cartera.DatosPanel
import es.carteraconjunta.app.cartera.Panel
import es.carteraconjunta.app.cartera.aModelo
import es.carteraconjunta.app.cartera.panel
import es.carteraconjunta.app.escritorio.Escritorio
import es.carteraconjunta.app.objetivos.RepositorioColchon
import es.carteraconjunta.app.pareja.RepositorioPareja
import es.carteraconjunta.app.patrimonio.RepositorioPatrimonio
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.PorRevisar
import es.carteraconjunta.core.inversiones.SavebackYRedondeos
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.suma
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * El mes de `MesDeLaParejaTest` de `core` (Ana y Luis, inventados), pero con la app de verdad: los movimientos llegan a
 * Room sin categoría como los deja la lectura de los bancos, la app los categoriza y deduce las compras con su recálculo
 * ([AppConjunta.alCambiarMovimientos]), y cada pantalla lee de Room con sus repositorios: «Este mes» y la lista de
 * Movimientos, de dónde sale cada cifra, la pantalla de una categoría, el análisis y el resumen del año, el widget, la
 * cuenta conjunta, el colchón, la cartera y el patrimonio. Todas dan las cifras calculadas a mano, también tras las
 * correcciones de las mejoras de octubre (reglas por cuenta, «Es un Bizum», compras supuestas, cambiar una pata de un
 * traspaso, el Saveback y los redondeos).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MesDeLaParejaEnLaAppTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val db get() = app.db
    private val ambito = CoroutineScope(Dispatchers.Unconfined)
    private val septiembre = YearMonth.of(2026, 9)
    private val hoy = LocalDate.parse("2026-10-23")

    @Before
    fun datos() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        runBlocking { app.reparaciones?.join() }
        val sql = db.openHelper.writableDatabase
        fun cuenta(id: String, banco: String, iban: String, titular: String, saldo: Long) = sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, balance_cents, " +
                "balance_date, consent_until, status, last_sync, identification_hash, psu_headers, actualizado_en, origen, " +
                "borrado, ajustes_en, ajustes_origen, invest_only) VALUES (?, ?, 'ES', ?, ?, 'EUR', ?, 'p1', NULL, ?, ?, NULL, " +
                "'activa', NULL, ?, NULL, 1, 'movil-a', 0, 0, '', NULL)",
            arrayOf<Any?>(id, banco, "Cuenta $id", iban, titular, saldo, hoy.toString(), "hash-$id"),
        )
        cuenta(CONJUNTA, "Ibercaja Banco", "1111", "conjunta", 1_250_000)
        cuenta(TR_ANA, "Trade Republic", "2222", "p1", 310_000)
        cuenta(TR_LUIS, "Trade Republic", "3333", "p2", 190_000)

        for ((isin, ticker, nombre, indice) in listOf(
            listOf(SP500, "SXR8", "iShares Core S&P 500 UCITS ETF USD (Acc)", "sp500"),
            listOf(WORLD, "EUNL", "iShares Core MSCI World UCITS ETF USD (Acc)", "world"),
        )) {
            sql.execSQL(
                "INSERT INTO funds (isin, ticker, name, index_key, ter, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, NULL, 1, 'movil-a', 0)",
                arrayOf<Any?>(isin, ticker, nombre, indice),
            )
        }
        generateSequence(LocalDate.parse("2026-06-01")) { it.plusDays(1) }.takeWhile { !it.isAfter(hoy) }
            .filter { it.dayOfWeek.value <= 5 }
            .forEach { dia ->
                for ((isin, precio) in listOf(SP500 to "600", WORLD to "100")) {
                    sql.execSQL(
                        "INSERT INTO prices (isin, date, price, source, actualizado_en, origen, borrado) VALUES (?, ?, ?, 'eodhd', 1, 'movil-a', 0)",
                        arrayOf<Any?>(isin, dia.toString(), precio),
                    )
                }
            }
        for ((isin, partes, medio) in listOf(listOf(SP500, "3", "500"), listOf(WORLD, "10", "90"))) {
            sql.execSQL(
                "INSERT INTO holdings (person, isin, shares, avg_price, as_of, source, actualizado_en, origen, borrado) " +
                    "VALUES ('p1', ?, ?, ?, '2026-07-01', 'manual', 1, 'movil-a', 0)",
                arrayOf<Any?>(isin, partes, medio),
            )
        }
        for ((id, persona, isin, centimos, dia) in listOf(
            listOf("ana-sp500", "p1", SP500, 3_000L, 5),
            listOf("ana-world", "p1", WORLD, 3_000L, 5),
            listOf("luis-world", "p2", WORLD, 5_000L, 1),
        )) {
            sql.execSQL(
                "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, `end`, source, actualizado_en, origen, borrado) " +
                    "VALUES (?, ?, ?, ?, ?, '2026-06-01', NULL, 'manual', 1, 'movil-a', 0)",
                arrayOf<Any?>(id, persona, isin, centimos, dia),
            )
        }
        // Ibercaja llama «Transferencia Interna» a todo: la palabra que la lleva a vivienda es vuestra.
        sql.execSQL(
            "INSERT INTO category_rules (id, keyword, category, priority, actualizado_en, origen, borrado) VALUES " +
                "('vuestra-interna', 'transferencia interna', 'vivienda', ?, 1, 'movil-a', 0)",
            arrayOf<Any?>(RepositorioMovimientos.prioridadDe(Categoria.VIVIENDA)),
        )
        movimientos().forEachIndexed { i, (cuenta, fecha, centimos, texto, otra) ->
            sql.execSQL(
                "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                    "category_source, pair_id, actualizado_en, origen, borrado, counterparty_account, categoria_en, categoria_origen) " +
                    "VALUES (?, ?, ?, ?, ?, NULL, 'banco', NULL, NULL, NULL, 1, 'movil-a', 0, ?, 0, '')",
                arrayOf<Any?>(cuenta, "m$i", fecha, centimos, texto, otra),
            )
        }
        runBlocking { app.alCambiarMovimientos() }
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    private data class Crudo(val cuenta: String, val fecha: String, val centimos: Long, val texto: String = "", val otra: String? = null)

    /** Los de `MesDeLaParejaTest`, en el mismo orden. */
    private fun movimientos(): List<Crudo> = buildList {
        fun planesAna(apunte: String, conConcepto: Boolean = false) {
            add(Crudo(TR_ANA, apunte, -3_000, if (conConcepto) "Plan de inversión · IE00B4L5Y983 iShares Core MSCI World UCITS ETF, 0,3 participaciones a 100 €" else ""))
            add(Crudo(TR_ANA, apunte, -3_000, if (conConcepto) "Plan de inversión · IE00B5BMR087 iShares Core S&P 500 UCITS ETF, 0,05 participaciones a 600 €" else ""))
        }
        add(Crudo(CONJUNTA, "2026-07-20", -5_000, "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"))
        planesAna("2026-07-24")
        add(Crudo(TR_LUIS, "2026-07-27", -5_000))
        add(Crudo(CONJUNTA, "2026-08-03", 210_000, "ABONO NOMINA EMPRESA INVENTADA SL"))
        add(Crudo(CONJUNTA, "2026-08-03", 185_000, "ABONO NOMINA OTRA EMPRESA INVENTADA SA"))
        add(Crudo(CONJUNTA, "2026-08-03", -100_000, "Transferencia Interna", A_TR_ANA))
        add(Crudo(CONJUNTA, "2026-08-03", -100_000, "Transferencia Interna", A_TR_LUIS))
        add(Crudo(TR_ANA, "2026-08-03", 100_000))
        add(Crudo(TR_LUIS, "2026-08-04", 100_000))
        add(Crudo(CONJUNTA, "2026-08-05", -40_000, "Transferencia Interna", HIPOTECA))
        add(Crudo(CONJUNTA, "2026-08-10", -12_000, "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"))
        add(Crudo(CONJUNTA, "2026-08-20", -5_995, "COMPRA TARJ. 5402XXXXXXXX1234 ZARA ZARAGOZA"))
        for (viernes in listOf("2026-08-07", "2026-08-14", "2026-08-21", "2026-08-28")) planesAna(viernes)
        for (lunes in listOf("2026-08-03", "2026-08-10", "2026-08-17", "2026-08-24", "2026-08-31")) add(Crudo(TR_LUIS, lunes, -5_000))
        add(Crudo(CONJUNTA, "2026-09-01", 210_000, "ABONO NOMINA EMPRESA INVENTADA SL"))
        add(Crudo(CONJUNTA, "2026-09-01", 185_000, "ABONO NOMINA OTRA EMPRESA INVENTADA SA"))
        add(Crudo(CONJUNTA, "2026-09-02", -100_000, "Transferencia Interna", A_TR_ANA))
        add(Crudo(CONJUNTA, "2026-09-02", -100_000, "Transferencia Interna", A_TR_LUIS))
        add(Crudo(TR_ANA, "2026-09-02", 100_000))
        add(Crudo(TR_LUIS, "2026-09-03", 100_000))
        add(Crudo(CONJUNTA, "2026-09-04", -40_000, "Transferencia Interna", HIPOTECA))
        add(Crudo(TR_LUIS, "2026-09-04", 40_000))
        add(Crudo(CONJUNTA, "2026-09-07", -8_745, "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"))
        add(Crudo(CONJUNTA, "2026-09-09", -6_420, "RECIBO IBERDROLA CLIENTES SAU"))
        add(Crudo(CONJUNTA, "2026-09-12", -3_000, "BIZUM ENVIADO A PEDRO CENA"))
        add(Crudo(CONJUNTA, "2026-09-13", 4_500, "BIZUM RECIBIDO DE PEDRO CENA"))
        add(Crudo(CONJUNTA, "2026-09-15", 5_995, "DEVOLUCION COMPRA TARJ. 5402XXXXXXXX1234 ZARA ZARAGOZA"))
        add(Crudo(CONJUNTA, "2026-09-18", -4_590, "RECIBO MOVISTAR"))
        add(Crudo(CONJUNTA, "2026-09-20", 2_500, "BIZUM RECIBIDO DE MARTA LOTERIA"))
        planesAna("2026-09-04", conConcepto = true)
        planesAna("2026-09-11")
        planesAna("2026-09-21")
        planesAna("2026-09-25")
        add(Crudo(TR_ANA, "2026-09-03", -4_995, "Pago con tarjeta · ZALANDO"))
        add(Crudo(TR_ANA, "2026-09-08", -2_340, "Pago con tarjeta · MERCADONA"))
        add(Crudo(TR_ANA, "2026-09-10", -1_250, "Pago con tarjeta · BAR LA ESQUINA"))
        add(Crudo(TR_ANA, "2026-09-14", -3_000, "Pago con tarjeta · CINES YELMO"))
        add(Crudo(TR_ANA, "2026-09-16", 109_900, "Venta de valores · IE00B5BMR087 iShares Core S&P 500 UCITS ETF, 2 participaciones a 550 €"))
        add(Crudo(TR_ANA, "2026-09-17", 4_995, "Devolución · ZALANDO"))
        for (lunes in listOf("2026-09-07", "2026-09-14", "2026-09-21", "2026-09-28")) add(Crudo(TR_LUIS, lunes, -5_000))
        add(Crudo(TR_LUIS, "2026-09-11", -1_500, "Pago con tarjeta · MCDONALDS"))
        add(Crudo(TR_LUIS, "2026-09-24", -6_000))
    }

    /** Ingresos, gastos e invertido de septiembre en cada vista, calculados a mano (ver `MesDeLaParejaTest`). */
    private val esperado = mapOf(
        Vista.CONJUNTA to listOf(Dinero(400_995), Dinero(55_755), Dinero.CERO),
        Vista.P1 to listOf(Dinero.CERO, Dinero(6_590), Dinero(24_000)),
        Vista.P2 to listOf(Dinero(40_000), Dinero(7_500), Dinero(20_000)),
        Vista.TOTAL to listOf(Dinero(440_995), Dinero(69_845), Dinero(44_000)),
    )

    @Test
    fun cadaPantallaDaLasCifrasDelMes() = runBlocking {
        val repo = app.movimientos
        val delMes = repo.movimientosDelMes(septiembre).first()
        val cuentas = repo.cuentas.first()
        // Lo que guarda la app: los traspasos a cada Trade Republic, la hipoteca en vivienda y la venta como inversión.
        assertEquals(4, delMes.count { it.categoria == Categoria.TRASPASO })
        assertEquals(Categoria.VIVIENDA, delMes.single { it.importe == Dinero(-40_000) }.categoria)
        assertEquals(Categoria.INVERSION, delMes.single { it.importe == Dinero(109_900) }.categoria)

        val analisis = RepositorioAnalisis(db, ambito) { hoy }
        for ((vista, cifras) in esperado) {
            val donde = "$vista"
            // «Este mes» y la lista de Movimientos.
            val t = calcularMes(delMes, cuentas, vista, septiembre).totales
            assertEquals(donde, cifras, listOf(t.ingresos, t.gastos, t.invertido))
            assertEquals(donde, t, totalesPorVista(delMes, cuentas, septiembre).getValue(vista))
            // De dónde sale cada cifra: lo invertido por ETF suma lo invertido; todo con su ETF.
            val etfs = repo.etfsDelMes(septiembre).first()
            val invertido = calcularCifra(CifraDelMes.INVERTIDO, delMes, cuentas, vista, septiembre, etfs)
            assertEquals(donde, t.invertido, invertido.porEtf.map { it.importe }.suma())
            assertTrue(donde, invertido.porEtf.none { it.clave == null })
            // La pantalla de cada categoría, la del análisis.
            val a = analisis.calcular(vista, septiembre)
            assertEquals(donde, t, a.resumen.totales)
            for (categoria in Categoria.entries.filter { it.esGasto }) {
                val f = filtrar(delMes, cuentas, vista, FiltroLista.deCategoria(categoria, septiembre))
                assertEquals("$donde $categoria", t.gastosPorCategoria[categoria] ?: Dinero.CERO, f.gastos)
            }
            // El resumen del año: agosto y septiembre son los meses completos.
            val ano = analisis.calcularAno(vista, 2026)
            assertEquals(donde, t, ano.meses[8])
            assertEquals(donde, 1, a.resumen.mesesMedia)
            // El widget «Este mes», un día de septiembre.
            val widget = Escritorio.esteMes(vista, delMes, cuentas, LocalDate.parse("2026-09-30"))
            assertEquals(donde, cifras, listOf(widget.ingresado, widget.gastado, widget.invertido))
        }
    }

    @Test
    fun laConjuntaElColchonLaCarteraYElPatrimonio() = runBlocking(Dispatchers.IO) {
        // La cuenta conjunta en bruto, en septiembre: todo lo que entra y sale, también los traspasos.
        val conjunta = RepositorioPareja(db, ambito) { LocalDate.parse("2026-09-30") }.calcular().de(Periodo.ESTE_MES)
        assertEquals(Dinero(395_000 + 4_500 + 5_995 + 2_500), conjunta.entra)
        assertEquals(Dinero(200_000 + 40_000 + 8_745 + 6_420 + 3_000 + 4_590), conjunta.sale)
        assertEquals(Dinero(200_000), conjunta.salidasPorCategoria[Categoria.TRASPASO])

        // El colchón cuenta agosto y septiembre, cada uno con su gasto de Totales.
        val colchon = RepositorioColchon(app.movimientos, flowOf(emptyMap()), app.ajustesCompartidos) { hoy }.estado().first()
        assertEquals(2, colchon.getValue(Vista.TOTAL).mesesConDatos)
        assertEquals(Dinero(1_250_000), colchon.getValue(Vista.CONJUNTA).liquido)

        // Las compras deducidas: 18 de Ana y su venta, en negativo; 10 de Luis.
        val compras = db.cartera().leerCompras().mapNotNull { it.aModelo() }
        assertEquals(19, compras.count { it.persona == Persona.P1 })
        assertEquals(BigDecimal("-2.000000"), compras.single { it.importe.esNegativo }.participaciones)
        assertEquals(10, compras.count { it.persona == Persona.P2 })

        // La cartera de Inicio y el patrimonio, con los mismos datos que pinta Inicio.
        val datos: DatosPanel = app.panel.leerDatos()
        val valoracion = Panel.valorar(datos, hoy)
        assertEquals(Dinero(214_000), valoracion.p1.valor)
        // La venta se lleva de lo invertido el coste medio de sus 2 participaciones (1.020,90 €, no los 1.099 € que
        // entraron); lo demás es lo ganado al vender (ver `MesDeLaParejaTest`).
        assertEquals(Dinero(191_910), valoracion.p1.invertido)
        assertEquals(Dinero(7_810), valoracion.p1.realizada)
        assertEquals(Dinero(50_000), valoracion.p2.valor)
        val patrimonio = RepositorioPatrimonio(db, flowOf(datos), ambito) { hoy }.calcular(datos)
        for (vista in Vista.entries) {
            val inicio = Panel.cifras(valoracion, datos.cuentas, vista, emptyMap())
            assertEquals("$vista", inicio.patrimonio, patrimonio.getValue(vista).hoy.total)
        }
        assertEquals(Dinero(1_250_000 + 310_000 + 190_000 + 214_000 + 50_000), patrimonio.getValue(Vista.TOTAL).hoy.total)
    }

    @Test
    fun unaCuentaConectadaDespuesNoDejaContarLosMesesDeAntes() = runBlocking(Dispatchers.IO) {
        // Luis conecta otra cuenta el 15 de septiembre: en su vista y en el total, agosto y septiembre ya no están
        // completos. El análisis, el colchón y el gasto del día a día lo saben por el primer movimiento guardado de cada
        // cuenta, aunque solo lean unos meses.
        val sql = db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, balance_cents, " +
                "balance_date, consent_until, status, last_sync, identification_hash, psu_headers, actualizado_en, origen, " +
                "borrado, ajustes_en, ajustes_origen, invest_only) VALUES ('ahorro-luis', 'Banco Inventado', 'ES', 'Ahorro', " +
                "'4444', 'EUR', 'p2', 'p2', NULL, 50000, ?, NULL, 'activa', NULL, 'hash-ahorro', NULL, 1, 'movil-a', 0, 0, '', NULL)",
            arrayOf<Any?>(hoy.toString()),
        )
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado, counterparty_account, categoria_en, categoria_origen) " +
                "VALUES ('ahorro-luis', 'a1', '2026-09-15', -2000, 'COMPRA TARJ. 5402XXXXXXXX9999 MERCADONA ZARAGOZA', NULL, " +
                "'banco', NULL, NULL, NULL, 1, 'movil-a', 0, NULL, 0, '')",
        )
        app.alCambiarMovimientos()
        val analisis = RepositorioAnalisis(db, ambito) { hoy }
        val colchon = RepositorioColchon(app.movimientos, flowOf(emptyMap()), app.ajustesCompartidos) { hoy }.estado().first()
        for (vista in listOf(Vista.P2, Vista.TOTAL)) {
            assertEquals("$vista", 0, analisis.calcular(vista, septiembre).resumen.mesesMedia)
            assertEquals("$vista", 0, colchon.getValue(vista).mesesConDatos)
        }
        assertEquals(1, analisis.calcular(Vista.CONJUNTA, septiembre).resumen.mesesMedia)
        assertEquals(2, colchon.getValue(Vista.CONJUNTA).mesesConDatos)
    }

    /** Un movimiento más, como lo deja la lectura de los bancos: sin categoría. */
    private fun anadir(cuenta: String, id: String, fecha: String, centimos: Long, texto: String, otra: String? = null) =
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado, counterparty_account, categoria_en, categoria_origen) " +
                "VALUES (?, ?, ?, ?, ?, NULL, 'banco', NULL, NULL, NULL, 1, 'movil-a', 0, ?, 0, '')",
            arrayOf<Any?>(cuenta, id, fecha, centimos, texto, otra),
        )

    /**
     * Las mejoras de octubre con la app de verdad, sobre el mismo mes (ver `MesDeLaParejaTest`): una «Transferencia
     * Interna» de 150 € a la hermana de Luis que la palabra vuestra lleva a vivienda, dos pagos en un comercio que nada
     * reconoce y un redondeo de Ana. Se corrige como lo haría la pareja (regla por cuenta desde el detalle, «Pasar a regla
     * por cuenta», «Es un Bizum», la categoría de las compras supuestas) y cada pantalla sigue dando lo mismo.
     */
    @Test
    fun lasMejorasDeOctubreCuadranEnTodasLasPantallas() = runBlocking(Dispatchers.IO) {
        anadir(CONJUNTA, "x-hermana", "2026-09-22", -15_000, "Transferencia Interna", HERMANA)
        anadir(CONJUNTA, "x-bernal-1", "2026-09-05", -2_350, "COMPRA TARJ. 5402XXXXXXXX1234 BERNAL Y FILLOS ZARAGOZA")
        anadir(CONJUNTA, "x-bernal-2", "2026-09-19", -1_890, "COMPRA TARJ. 5402XXXXXXXX1234 BERNAL Y FILLOS ZARAGOZA")
        anadir(TR_ANA, "x-redondeo", "2026-09-08", -60, "Redondeo del plan de inversión")
        app.alCambiarMovimientos()
        val repo = app.movimientos
        fun delMes() = runBlocking { repo.movimientosDelMes(septiembre).first() }
        fun cat(cuenta: String, id: String) = delMes().single { it.cuentaId == cuenta && it.id == id }.categoria
        val cuentas = repo.cuentas.first()
        val hipoteca = delMes().single { it.cuentaId == CONJUNTA && it.importe == Dinero(-40_000) }

        // Lo que la app deja solo: el regalo, en vivienda por la palabra que encaja con cualquier transferencia; el
        // redondeo, a la cartera; los pagos de Bernal, en compras supuestas.
        assertEquals(Categoria.VIVIENDA, cat(CONJUNTA, "x-hermana"))
        assertEquals(Categoria.INVERSION, cat(TR_ANA, "x-redondeo"))
        val revision = PorRevisar.revision(repo.recientes(hoy).first(), cuentas, Vista.TOTAL, hoy)
        assertEquals(listOf("x-bernal-2", "x-bernal-1"), revision.supuestos.single().movimientos.map { it.id })
        val sinConcepto = revision.sinConcepto.single()
        assertEquals(Dinero(-6_000), sinConcepto.importe)

        // Ana pone el regalo en Regalos desde su detalle: la app aprende la cuenta de la hermana, no «Transferencia Interna».
        repo.ponerManual(CONJUNTA, "x-hermana", Categoria.REGALOS)
        val aprendida = repo.aprender(CONJUNTA, "x-hermana", Categoria.REGALOS)!!
        assertEquals("7777", aprendida.cuenta)
        assertEquals(Categoria.REGALOS, aprendida.categoria)
        // Y pasa la hipoteca a su regla por cuenta: la de vivienda ya no depende de la palabra.
        val deLaHipoteca = repo.pasarACuenta(CONJUNTA, hipoteca.id)!!
        assertEquals("9999", deLaHipoteca.cuenta)
        // Con las dos reglas por cuenta, el regalo va a Regalos solo, aunque se quite lo puesto a mano.
        repo.quitarManual(CONJUNTA, "x-hermana")
        // «Es un Bizum» en la salida sin concepto de Luis, y Bernal a hogar con una palabra.
        repo.ponerManual(sinConcepto.cuentaId, sinConcepto.id, Categoria.BIZUM)
        assertEquals(ResultadoPalabra.Anadida, repo.ponerPalabra(Categoria.HOGAR, revision.supuestos.single().palabra))
        app.alCambiarMovimientos()

        assertEquals(Categoria.REGALOS, cat(CONJUNTA, "x-hermana"))
        assertEquals(Categoria.VIVIENDA, cat(CONJUNTA, hipoteca.id))
        assertEquals(Categoria.HOGAR, cat(CONJUNTA, "x-bernal-1"))
        assertEquals(Categoria.BIZUM, cat(sinConcepto.cuentaId, sinConcepto.id))
        // Ya no queda nada de eso por revisar.
        val despues = PorRevisar.revision(repo.recientes(hoy).first(), cuentas, Vista.TOTAL, hoy)
        assertTrue(despues.supuestos.isEmpty() && despues.sinConcepto.isEmpty())

        // Las cifras del mes, a mano: el regalo y Bernal en la conjunta; el redondeo, en lo invertido de Ana; el Bizum de
        // Luis no cambia nada (sale de otros gastos y entra en Bizum).
        val esperadas = mapOf(
            Vista.CONJUNTA to listOf(Dinero(400_995), Dinero(55_755 + 15_000 + 4_240), Dinero.CERO),
            Vista.P1 to listOf(Dinero.CERO, Dinero(6_590), Dinero(24_060)),
            Vista.P2 to listOf(Dinero(40_000), Dinero(7_500), Dinero(20_000)),
            Vista.TOTAL to listOf(Dinero(440_995), Dinero(69_845 + 15_000 + 4_240), Dinero(44_060)),
        )
        val todos = delMes()
        val analisis = RepositorioAnalisis(db, ambito) { hoy }
        for ((vista, cifras) in esperadas) {
            val donde = "$vista"
            val t = calcularMes(todos, cuentas, vista, septiembre).totales
            assertEquals(donde, cifras, listOf(t.ingresos, t.gastos, t.invertido))
            assertEquals(donde, t, analisis.calcular(vista, septiembre).resumen.totales)
            assertEquals(donde, t, analisis.calcularAno(vista, 2026).meses[8])
            for (categoria in Categoria.entries.filter { it.esGasto }) {
                val f = filtrar(todos, cuentas, vista, FiltroLista.deCategoria(categoria, septiembre))
                assertEquals("$donde $categoria", t.gastosPorCategoria[categoria] ?: Dinero.CERO, f.gastos)
            }
            val widget = Escritorio.esteMes(vista, todos, cuentas, LocalDate.parse("2026-09-30"))
            assertEquals(donde, cifras, listOf(widget.ingresado, widget.gastado, widget.invertido))
        }
        val total = calcularMes(todos, cuentas, Vista.TOTAL, septiembre).totales
        assertEquals(Dinero(15_000), total.gastosPorCategoria[Categoria.REGALOS])
        assertEquals(Dinero(4_240), total.gastosPorCategoria[Categoria.HOGAR])
        // El Bizum de Luis (60 €) se lo come en parte lo que sobraba del Bizum recibido en la conjunta (40 €).
        assertEquals(Dinero(2_000), total.gastosPorCategoria[Categoria.BIZUM])
        assertEquals(Dinero.CERO, total.bizumSinGasto)

        // La cuenta conjunta en bruto suma lo nuevo como salidas, también el regalo.
        val conjunta = RepositorioPareja(db, ambito) { LocalDate.parse("2026-09-30") }.calcular().de(Periodo.ESTE_MES)
        assertEquals(Dinero(200_000 + 40_000 + 8_745 + 6_420 + 3_000 + 4_590 + 15_000 + 4_240), conjunta.sale)
    }

    @Test
    fun cambiarUnaPataDeUnTraspasoDiceComoQuedaLaOtra() = runBlocking(Dispatchers.IO) {
        val repo = app.movimientos
        val delMes = repo.movimientosDelMes(septiembre).first()
        val aAna = delMes.single { it.cuentaId == CONJUNTA && it.importe == Dinero(-100_000) && it.cuentaOtraParte == A_TR_ANA }
        val entrada = delMes.single { it.cuentaId == TR_ANA && it.importe == Dinero(100_000) }
        // Poner solo la salida en vivienda deja suelta la entrada de Trade Republic, que pasaría a otros ingresos.
        val suelta = repo.patasSueltas(CONJUNTA, aAna.id, Categoria.VIVIENDA).single()
        assertEquals(entrada.id, suelta.movimiento.id)
        assertEquals(Categoria.OTROS_INGRESOS, suelta.movimiento.categoria)
        // «Poner los dos en Vivienda»: la salida es un gasto de la conjunta y la entrada, lo que lo devuelve en el total.
        repo.ponerManual(listOf(CONJUNTA to aAna.id, TR_ANA to entrada.id), Categoria.VIVIENDA)
        app.alCambiarMovimientos()
        val todos = repo.movimientosDelMes(septiembre).first()
        val cuentas = repo.cuentas.first()
        assertEquals(Dinero(55_755 + 100_000), calcularMes(todos, cuentas, Vista.CONJUNTA, septiembre).totales.gastos)
        assertEquals(Dinero(69_845), calcularMes(todos, cuentas, Vista.TOTAL, septiembre).totales.gastos)
        // En la vista de Ana, la entrada sin gasto que devolver es un ingreso de vivienda.
        assertEquals(Dinero(100_000), calcularMes(todos, cuentas, Vista.P1, septiembre).totales.ingresosPorCategoria[Categoria.VIVIENDA])
    }

    @Test
    fun elSavebackYElRedondeoEnLaCarteraYElPatrimonio() = runBlocking(Dispatchers.IO) {
        anadir(TR_ANA, "x-redondeo", "2026-09-08", -60, "Redondeo del plan de inversión")
        app.alCambiarMovimientos()
        val antes = Panel.valorar(app.panel.leerDatos(), hoy)
        // Sin elegir ETF, el redondeo cuenta a coste y sin ETF.
        assertEquals(Dinero(60), antes.p1.sinAsignar)
        // Ana lleva el Saveback y los redondeos al World; su móvil apuntó el Saveback del 2 de septiembre dos veces
        // (Android repitió la notificación al día siguiente).
        app.ajustesCompartidos.guardar(SavebackYRedondeos.idEtf(Persona.P1), WORLD)
        app.ajustesCompartidos.guardar(SavebackYRedondeos.Saveback(Persona.P1, LocalDate.parse("2026-09-02"), Dinero(1_500)).id, "1500")
        app.ajustesCompartidos.guardar(SavebackYRedondeos.Saveback(Persona.P1, LocalDate.parse("2026-09-03"), Dinero(1_500)).id, "1500")
        app.ajustesCompartidos.asentar()
        app.alCambiarMovimientos()

        val compras = db.cartera().leerCompras().mapNotNull { it.aModelo() }
        val saveback = compras.single(SavebackYRedondeos::esSaveback)
        assertEquals(Dinero.CERO, saveback.importe)
        assertEquals(WORLD, compras.single { it.movimientoId == "x-redondeo" }.isin)
        val datos = app.panel.leerDatos()
        val v = Panel.valorar(datos, hoy)
        // El redondeo ya contaba en lo invertido; el Saveback solo sube el valor: es ganancia.
        assertEquals(antes.p1.invertido, v.p1.invertido)
        assertEquals(antes.p1.valor + Dinero(1_500), v.p1.valor)
        assertEquals(antes.p1.ganancia + Dinero(1_500), v.p1.ganancia)
        // Lo invertido de «Este mes» no cambia: el Saveback no sale de ninguna cuenta.
        val t = calcularMes(app.movimientos.movimientosDelMes(septiembre).first(), app.movimientos.cuentas.first(), Vista.P1, septiembre).totales
        assertEquals(Dinero(24_060), t.invertido)
        // El patrimonio de Inicio y el de «Vuestro patrimonio» siguen siendo el mismo.
        val patrimonio = RepositorioPatrimonio(db, flowOf(datos), ambito) { hoy }.calcular(datos)
        for (vista in Vista.entries) {
            assertEquals("$vista", Panel.cifras(v, datos.cuentas, vista, emptyMap()).patrimonio, patrimonio.getValue(vista).hoy.total)
        }
        assertEquals(Dinero(1_250_000 + 310_000 + 190_000 + 214_000 + 60 + 1_500 + 50_000), patrimonio.getValue(Vista.TOTAL).hoy.total)
    }

    private companion object {
        const val CONJUNTA = "ibercaja"
        const val TR_ANA = "tr-ana"
        const val TR_LUIS = "tr-luis"
        const val SP500 = "IE00B5BMR087"
        const val WORLD = "IE00B4L5Y983"
        const val HIPOTECA = "ES00 2085 0000 0000 0000 9999"
        const val A_TR_ANA = "DE00 1001 0000 0000 0000 2222"
        const val A_TR_LUIS = "DE00 1001 0000 0000 0000 3333"
        const val HERMANA = "ES00 0049 0000 0000 0000 7777"
    }
}
