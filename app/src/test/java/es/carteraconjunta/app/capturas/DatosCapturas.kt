package es.carteraconjunta.app.capturas

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.bancos.LectorBancos
import es.carteraconjunta.app.bancos.bancos
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.FotoE
import es.carteraconjunta.app.datos.db.ImportacionE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.ParticipacionesE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.PrecioE
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

/**
 * Los datos con los que se pintan las capturas, todos inventados: Ana y Luis, tres cuentas, trece meses de
 * movimientos con comercios variados, dos ETF con ocho meses de precios, participaciones de partida, un plan con sus
 * compras, las fotos diarias y unos presupuestos. Se escriben en las tablas tal cual (sin bancos ni precios de
 * verdad) y siempre salen iguales para una misma fecha.
 */
internal object DatosCapturas {

    const val CASA = "cap-casa"
    const val NOMINA = "cap-nomina"
    const val BROKER = "cap-broker"

    private const val ORIGEN = "movil-capturas"
    private const val DIA_MS = 24L * 60 * 60 * 1000
    private const val DIAS_HISTORIA = 240L

    private class Etf(val isin: String, val ticker: String, val nombre: String, val indice: String, val ter: String, val precio: String, val inicio: Int)

    private val MUNDO = Etf("IE00B4L5Y983", "EUNL", "MSCI World Acc", "world", "0.20", "112.46", 8450)
    private val SP500 = Etf("IE00B5BMR087", "SXR8", "S&P 500 Acc", "sp500", "0.07", "598.32", 8120)
    private val ETFS = listOf(MUNDO, SP500)

    private class Partida(val persona: String, val etf: Etf, val participaciones: String, val precioMedio: String)

    private val PARTIDAS = listOf(
        Partida("p1", MUNDO, "142.5", "88.40"),
        Partida("p1", SP500, "12", "512.00"),
        Partida("p2", SP500, "8.25", "530.10"),
    )

    private const val PLAN_LUIS = "cap-plan-luis"
    private const val SEMANAS_PLAN = 10L
    private const val CUOTA_PLAN = 5_000L

    /** Lo que lleva la app de una pareja que ya la usa a diario. */
    suspend fun sembrar(app: AppConjunta, hoy: LocalDate = AppConjunta.hoyMadridFecha()) {
        val ahora = System.currentTimeMillis()
        val db = app.db
        val inicio = hoy.minusDays(DIAS_HISTORIA)

        ETFS.forEach { e -> db.fondos().guardar(FondoE(e.isin, e.ticker, e.nombre, e.indice, e.ter, ahora, ORIGEN)) }
        PARTIDAS.forEach { p ->
            db.participaciones().guardar(
                ParticipacionesE(p.persona, p.etf.isin, p.participaciones, p.precioMedio, inicio.toString(), "manual", ahora, ORIGEN),
            )
        }

        val precios = ETFS.associateWith { precios(it, inicio, hoy) }
        db.cartera().guardarPrecios(
            precios.flatMap { (e, porDia) -> porDia.map { (dia, precio) -> PrecioE(e.isin, dia.toString(), precio.toPlainString(), "eodhd", ahora, ORIGEN) } },
        )

        // El plan de Luis: 50 € cada lunes al MSCI World. Sus compras salen de Trade Republic, así que son estimadas.
        val lunes = (1..SEMANAS_PLAN).map { hoy.with(DayOfWeek.MONDAY).minusWeeks(it) }.sorted()
        db.planes().guardar(PlanE(PLAN_LUIS, "p2", MUNDO.isin, CUOTA_PLAN, 1, lunes.first().toString(), null, "manual", ahora, ORIGEN))
        val preciosMundo = precios.getValue(MUNDO)
        val compras = lunes.map { dia ->
            val (fechaPrecio, precio) = ultimo(preciosMundo, dia)
            val partes = BigDecimal(CUOTA_PLAN).movePointLeft(2).divide(precio, 6, RoundingMode.HALF_UP)
            CompraE(idCompra(dia), "p2", MUNDO.isin, PLAN_LUIS, dia.toString(), CUOTA_PLAN, precio.toPlainString(), fechaPrecio.toString(), partes.toPlainString(), "plan", ahora, ORIGEN)
        }
        db.cartera().guardarCompras(compras)
        db.cartera().guardarImportacion(
            ImportacionE("cap-csv-1", "p2", "trade-republic-luis.csv", 46, hoy.minusMonths(7).toString(), hoy.minusDays(12).toString(), ahora - 12 * DIA_MS, ahora, ORIGEN),
        )

        val cuentas = listOf(
            cuenta(CASA, "Ibercaja", "ES", "Cuenta de casa", "7740", "conjunta", "p1", 348_215, 160, hoy, ahora),
            cuenta(NOMINA, "Ibercaja", "ES", "Cuenta nómina", "4821", "p1", "p1", 591_740, 160, hoy, ahora),
            cuenta(BROKER, "Trade Republic", "DE", "Cuenta de efectivo", null, "p2", "p2", 126_408, 120, hoy, ahora),
        )
        cuentas.forEach { db.bancos().guardarCuenta(it) }
        db.bancos().guardarMovimientos(movimientos(hoy, lunes, ahora))
        db.bancos().registrar(
            EjecucionE(kind = "bancos", startedAt = ahora - 35 * 60 * 1000, ok = true, note = "Leídas 3 de 3 cuentas; 4 movimientos nuevos o cambiados."),
        )
        db.cartera().registrar(EjecucionE(kind = "precios", startedAt = ahora - 14 * 60 * 60 * 1000, ok = true, note = "2 precios nuevos"))

        fotos(inicio, hoy, precios, compras, cuentas.sumOf { it.balanceCents ?: 0 }).forEach { db.cartera().guardarFoto(it) }

        app.movimientos.sembrarReglas()
        val desde = YearMonth.from(hoy).minusMonths(3)
        app.presupuestos.guardar(Vista.TOTAL, null, Dinero(260_000), desde)
        app.presupuestos.guardar(Vista.TOTAL, Categoria.SUPERMERCADO, Dinero(48_000), desde)
        app.presupuestos.guardar(Vista.TOTAL, Categoria.RESTAURANTES, Dinero(16_000), desde)
        app.presupuestos.guardar(Vista.TOTAL, Categoria.SUSCRIPCIONES, Dinero(4_000), desde)
    }

    /** Un plan que la app ha visto en las salidas de Trade Republic de Luis y al que aún no se le ha elegido ETF. */
    suspend fun conPlanDetectado(app: AppConjunta, hoy: LocalDate = AppConjunta.hoyMadridFecha()) {
        val jueves = hoy.with(DayOfWeek.THURSDAY).minusWeeks(4)
        app.db.planes().guardar(PlanE("cap-plan-detectado", "p2", null, 2_500, 4, jueves.toString(), null, "detectado", System.currentTimeMillis(), ORIGEN))
    }

    /** Una salida de Trade Republic que no encaja en ningún plan: una compra sin ETF, pendiente de asignar a mano. */
    suspend fun conCompraSinAsignar(app: AppConjunta, hoy: LocalDate = AppConjunta.hoyMadridFecha()) {
        val ahora = System.currentTimeMillis()
        val dia = hoy.minusDays(2)
        app.db.bancos().guardarMovimientos(
            listOf(MovimientoE(BROKER, "cap-suelta", dia.toString(), -30_000, "", null, "banco", "inversion", "auto", null, ahora, ORIGEN)),
        )
        app.db.cartera().guardarCompras(
            listOf(CompraE("cap-suelta", "p2", null, null, dia.toString(), 30_000, null, null, null, "plan", ahora, ORIGEN)),
        )
    }

    /**
     * Una cartera difícil de pintar: ocho ETF con nombres tan largos como los de verdad, uno sin ningún precio, y casi todos
     * por debajo de lo que costaron, con las fotos diarias cuesta abajo.
     */
    suspend fun conMuchosEtfYPerdidas(app: AppConjunta, hoy: LocalDate = AppConjunta.hoyMadridFecha()) {
        val ahora = System.currentTimeMillis()
        val db = app.db
        val inicio = hoy.minusDays(DIAS_HISTORIA)
        listOf(
            listOf("IE00INVENT01", "IS3N", "iShares Core MSCI Emerging Markets IMI UCITS ETF USD (Acc)", "em", "p1", "210", "41.20", "29.80"),
            listOf("IE00INVENT02", "VGEA", "Vanguard FTSE Developed Europe UCITS ETF EUR Accumulating", "europe", "p2", "55.25", "44.10", "39.02"),
            listOf("IE00INVENT03", "XDEW", "Xtrackers MSCI World Equal Weight Screened UCITS ETF 1C", "world_ew", "p1", "14", "92.00", "90.15"),
            listOf("IE00INVENT04", "ZPRV", "SPDR MSCI USA Small Cap Value Weighted UCITS ETF", "otro", "p2", "3.5", "61.00", "48.70"),
            listOf("IE00INVENT05", "EUNH", "iShares Core € Govt Bond UCITS ETF EUR (Dist)", "otro", "p1", "2", "112.40", "109.90"),
            listOf("IE00INVENT06", "NUEV", "Amundi Prime All Country World UCITS ETF Acc", "otro", "p2", "5", "10.00", ""),
        ).forEach { (isin, ticker, nombre, indice, persona, partes, medio, fin) ->
            db.fondos().guardar(FondoE(isin, ticker, nombre, indice, "0.22", ahora, ORIGEN))
            db.participaciones().guardar(ParticipacionesE(persona, isin, partes, medio, inicio.toString(), "manual", ahora, ORIGEN))
            if (fin.isEmpty()) return@forEach
            val dias = generateSequence(inicio) { it.plusDays(1) }.takeWhile { it.isBefore(hoy) }.filter { es.carteraconjunta.core.precios.CalendarioXetra.esDiaDeNegociacion(it) }.toList()
            val de = BigDecimal(medio)
            val a = BigDecimal(fin)
            db.cartera().guardarPrecios(
                dias.mapIndexed { i, dia ->
                    val precio = de + (a - de) * BigDecimal(i) / BigDecimal(dias.size) + BigDecimal(i % 7).movePointLeft(2)
                    PrecioE(isin, dia.toString(), precio.setScale(4, RoundingMode.HALF_UP).toPlainString(), "eodhd", ahora, ORIGEN)
                },
            )
        }
        // Los dos de siempre, también cuesta abajo desde hace dos meses.
        db.cartera().leerPrecios().filter { p -> ETFS.any { it.isin == p.isin } && p.date > hoy.minusDays(60).toString() }.let { ultimos ->
            db.cartera().guardarPrecios(
                ultimos.map { p ->
                    val dias = java.time.temporal.ChronoUnit.DAYS.between(hoy.minusDays(60), LocalDate.parse(p.date))
                    p.copy(price = (BigDecimal(p.price) * BigDecimal(1000 - 6 * dias) / BigDecimal(1000)).setScale(4, RoundingMode.HALF_UP).toPlainString())
                },
            )
        }
        generateSequence(hoy.minusDays(80)) { it.plusDays(1) }.takeWhile { !it.isAfter(hoy) }.forEachIndexed { i, dia ->
            val p1 = 3_650_000L - 14_000L * i + 40_000L * (i % 5)
            val p2 = 1_050_000L - 4_300L * i
            db.cartera().guardarFoto(es.carteraconjunta.app.datos.db.FotoE(dia.toString(), p1 + p2, 4_300_000L, p1, p2, 1_066_363L, false))
        }
    }

    private operator fun <T> List<T>.component6(): T = this[5]
    private operator fun <T> List<T>.component7(): T = this[6]
    private operator fun <T> List<T>.component8(): T = this[7]

    /**
     * Luis vende 3 de sus 8,25 participaciones del S&P 500 (a 530,10 € de media) hace 10 días, al cierre de ese día y con
     * el euro de comisión: de lo invertido salen 1.590,30 € y lo demás de lo cobrado es lo ganado al vender. Devuelve lo
     * cobrado, en céntimos.
     */
    suspend fun conVentaDeLuis(app: AppConjunta, hoy: LocalDate = AppConjunta.hoyMadridFecha()): Long {
        val ahora = System.currentTimeMillis()
        val dia = hoy.minusDays(10).toString()
        val precio = app.db.cartera().leerPrecios().filter { it.isin == SP500.isin && it.date <= dia }.maxBy { it.date }
        val cobrado = BigDecimal(precio.price).multiply(BigDecimal(3)).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong() - 100
        app.db.bancos().guardarMovimientos(
            listOf(
                MovimientoE(
                    BROKER, "cap-venta", dia, cobrado,
                    "Venta de valores · ${SP500.isin} iShares Core S&P 500, 3 participaciones a ${precio.price.replace('.', ',')} €",
                    null, "banco", "inversion", "auto", null, ahora, ORIGEN,
                ),
            ),
        )
        app.db.cartera().guardarCompras(
            listOf(CompraE("cap-venta", "p2", SP500.isin, null, dia, -cobrado, precio.price, dia, "-3.000000", "plan", ahora, ORIGEN)),
        )
        return cobrado
    }

    /** El permiso de la cuenta de Trade Republic caduca en [dias] días: toca renovarlo. */
    suspend fun conPermisoPorCaducar(app: AppConjunta, dias: Long = 6) {
        val cuenta = app.db.bancos().cuenta(BROKER) ?: return
        app.db.bancos().guardarCuenta(cuenta.copy(consentUntil = System.currentTimeMillis() + dias * DIA_MS))
    }

    /**
     * Nadie lee los bancos desde hace [dias] días y no hay movimientos desde entonces: la cuenta de casa la tenía que leer el
     * otro móvil y las demás no tienen el permiso en este.
     */
    fun sinLeer(app: AppConjunta, dias: Long = 38) {
        val ahora = System.currentTimeMillis()
        val leida = ahora - dias * DIA_MS
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL("DELETE FROM movements WHERE date > ?", arrayOf<Any>(AppConjunta.hoyMadridFecha().minusDays(dias).toString()))
        sql.execSQL("UPDATE accounts SET last_sync = ?, connected_by = 'p2'", arrayOf<Any>(leida))
        val cuentas = runBlocking { app.bancos.repo.leerCuentas() }
        val nota = "Leídas 0 de ${cuentas.size} cuentas; 0 movimientos nuevos o cambiados.\n" +
            cuentas.joinToString("\n") { LectorBancos.nombreCuenta(it) + ": " + LectorBancos.SIN_SESION_AJENA }
        sql.execSQL("INSERT INTO sync_runs (kind, started_at, ok, note) VALUES ('bancos', ?, 1, ?)", arrayOf<Any>(ahora - 60_000, nota))
    }

    private fun idCompra(dia: LocalDate) = "cap-plan-$dia"

    private fun cuenta(
        id: String, banco: String, pais: String, nombre: String, iban: String?, titular: String, por: String,
        saldo: Long, permisoDias: Long, hoy: LocalDate, ahora: Long,
    ) = CuentaE(
        id, banco, pais, nombre, iban, "EUR", titular, por, null, saldo, hoy.toString(), ahora + permisoDias * DIA_MS,
        "activa", ahora - 35 * 60 * 1000, "cap-hash-$id", null, ahora, ORIGEN,
    )

    /** Cierres de los días laborables desde [inicio] hasta ayer: un camino con ruido que sube hasta el precio de hoy. */
    private fun precios(e: Etf, inicio: LocalDate, hoy: LocalDate): List<Pair<LocalDate, BigDecimal>> {
        val azar = Random(e.isin.hashCode())
        val dias = generateSequence(inicio) { it.plusDays(1) }.takeWhile { it.isBefore(hoy) }.filter { it.dayOfWeek.value <= 5 }.toList()
        var ruido = 0
        return dias.mapIndexed { k, dia ->
            val n = dias.size - 1
            ruido += azar.nextInt(-55, 56)
            val base = e.inicio + (10_000 - e.inicio) * k / n
            val camino = base + ruido * (n - k) / n
            dia to BigDecimal(e.precio).multiply(BigDecimal(camino)).divide(BigDecimal(10_000), 4, RoundingMode.HALF_UP)
        }
    }

    /** El último cierre conocido en [dia] (el de ese día o el anterior que haya). */
    private fun ultimo(precios: List<Pair<LocalDate, BigDecimal>>, dia: LocalDate): Pair<LocalDate, BigDecimal> =
        precios.lastOrNull { !it.first.isAfter(dia) } ?: precios.first()

    /**
     * Fotos diarias desde las participaciones de partida hasta ayer, con las mismas cuentas que hace la app: lo que cada
     * uno tenía ese día al último cierre conocido. La de hoy la hace la app al abrirse.
     */
    private fun fotos(
        inicio: LocalDate,
        hoy: LocalDate,
        precios: Map<Etf, List<Pair<LocalDate, BigDecimal>>>,
        compras: List<CompraE>,
        efectivoHoy: Long,
    ): List<FotoE> {
        val azar = Random(11)
        val dias = generateSequence(inicio) { it.plusDays(1) }.takeWhile { it.isBefore(hoy) }.toList()
        val aportado = PARTIDAS.fold(BigDecimal.ZERO) { acc, p -> acc + BigDecimal(p.participaciones).multiply(BigDecimal(p.precioMedio)) }
        return dias.mapIndexed { k, dia ->
            val precio = ETFS.associateWith { ultimo(precios.getValue(it), dia).second }
            fun valor(persona: String) = PARTIDAS.filter { it.persona == persona }
                .fold(BigDecimal.ZERO) { acc, p -> acc + BigDecimal(p.participaciones).multiply(precio.getValue(p.etf)) }
            val hechas = compras.filter { !LocalDate.parse(it.date).isAfter(dia) }
            val enCompras = hechas.fold(BigDecimal.ZERO) { acc, c -> acc + BigDecimal(c.shares).multiply(precio.getValue(MUNDO)) }
            val p1 = Dinero.deEuros(valor("p1").setScale(2, RoundingMode.HALF_UP))
            val p2 = Dinero.deEuros((valor("p2") + enCompras).setScale(2, RoundingMode.HALF_UP))
            val invertido = Dinero.deEuros(aportado.setScale(2, RoundingMode.HALF_UP)).centimos + hechas.sumOf { it.amountCents }
            val faltan = dias.size - 1 - k
            val efectivo = efectivoHoy - 310_000L * faltan / dias.size + azar.nextLong(-45_000, 45_000) * faltan / dias.size
            FotoE(dia.toString(), (p1 + p2).centimos, invertido, p1.centimos, p2.centimos, efectivo, hechas.isNotEmpty())
        }
    }

    private class Comercio(val texto: String, val categoria: String, val minimo: Int, val maximo: Int)

    /** Pagos con tarjeta de cualquier día. Las descripciones llevan las palabras clave con las que la app categoriza. */
    private val TARJETA = listOf(
        Comercio("MERCADONA AVDA. GOYA", "supermercado", 2_350, 9_800),
        Comercio("LIDL SUPERMERCADOS", "supermercado", 1_420, 5_600),
        Comercio("CARREFOUR EXPRESS", "supermercado", 640, 3_100),
        Comercio("EROSKI CENTER", "supermercado", 1_180, 4_700),
        Comercio("ALDI SUPERMERCADOS", "supermercado", 1_350, 4_200),
        Comercio("RESTAURANTE CASA PASCUAL", "restaurantes", 3_200, 7_400),
        Comercio("CAFETERIA LA TERTULIA", "restaurantes", 280, 960),
        Comercio("BAR EL TUBO", "restaurantes", 750, 2_800),
        Comercio("GLOVO PEDIDO", "restaurantes", 1_490, 3_300),
        Comercio("TELEPIZZA", "restaurantes", 1_690, 2_790),
        Comercio("REPSOL E.S. VIA HISPANIDAD", "transporte", 4_200, 7_300),
        Comercio("RENFE VIAJEROS", "transporte", 1_265, 6_870),
        Comercio("PARKING PLAZA SALAMERO", "transporte", 340, 1_420),
        Comercio("CABIFY", "transporte", 720, 1_880),
        Comercio("AMAZON MARKETPLACE", "compras", 1_199, 8_990),
        Comercio("ZARA", "compras", 1_995, 7_990),
        Comercio("DECATHLON", "compras", 899, 6_499),
        Comercio("IKEA", "compras", 1_500, 12_900),
        Comercio("EL CORTE INGLES", "compras", 2_400, 9_500),
        Comercio("FARMACIA PASEO SAGASTA", "salud", 495, 3_260),
        Comercio("CLINICA DENTAL MIRAFLORES", "salud", 4_500, 12_000),
        Comercio("FRUTERIA EL HUERTO", "otros_gastos", 520, 1_940),
        Comercio("PANADERIA SANTA ENGRACIA", "otros_gastos", 185, 760),
        Comercio("PELUQUERIA NUEVO ESTILO", "otros_gastos", 1_600, 4_800),
        Comercio("LIBRERIA CALAMO", "otros_gastos", 1_290, 3_890),
        Comercio("GIMNASIO DELICIAS CUOTA", "otros_gastos", 3_490, 3_490),
    )

    /** Trece meses, el actual incluido, hasta hoy. Trade Republic no da concepto: sus movimientos van sin texto. */
    private fun movimientos(hoy: LocalDate, comprasPlan: List<LocalDate>, ahora: Long): List<MovimientoE> {
        val lista = mutableListOf<MovimientoE>()
        var n = 0

        fun mov(cuenta: String, fecha: LocalDate, centimos: Long, texto: String, categoria: String?, par: String? = null, id: String? = null) {
            if (fecha.isAfter(hoy)) return
            lista += MovimientoE(
                cuenta, id ?: "cap-${n++}", fecha.toString(), centimos, texto, null, "banco", categoria,
                when {
                    par != null -> "traspaso"
                    categoria != null -> "auto"
                    else -> null
                },
                par, ahora, ORIGEN,
            )
        }

        (12 downTo 0).map { YearMonth.from(hoy).minusMonths(it.toLong()) }.forEach { mes ->
            val azar = Random(mes.year * 100 + mes.monthValue)
            fun dia(d: Int) = mes.atDay(d.coerceAtMost(mes.lengthOfMonth()))
            fun entre(desde: Int, hasta: Int) = azar.nextLong(desde.toLong(), hasta.toLong() + 1)

            // Ingresos y lo que va de una cuenta a otra.
            mov(NOMINA, dia(28), 224_000L + if (mes.monthValue == 12 || mes.monthValue == 6) 198_000L else 0L, "NOMINA TALLERES DEL EBRO SL", "nomina")
            val par = "cap-par-$mes"
            mov(NOMINA, dia(1), -85_000, "TRASPASO A CUENTA DE CASA", "traspaso", par)
            mov(CASA, dia(1), 85_000, "TRASPASO A CUENTA DE CASA", "traspaso", par)
            mov(CASA, dia(1), 80_000, "TRANSFERENCIA DE LUIS GASTOS DE CASA", "otros_ingresos")
            mov(BROKER, dia(2), 25_000, "", "otros_ingresos")
            mov(BROKER, dia(1), entre(160, 310), "Intereses", "intereses")

            // Recibos de la cuenta de casa.
            mov(CASA, dia(3), -89_000, "RECIBO ALQUILER VIVIENDA", "hogar")
            mov(CASA, dia(9), -entre(5_400, 9_800), "ENDESA ENERGIA RECIBO LUZ", "hogar")
            mov(CASA, dia(15), -entre(2_900, 7_600), "NATURGY GAS RECIBO", "hogar")
            if (mes.monthValue % 3 == 1) mov(CASA, dia(19), -entre(4_100, 5_300), "RECIBO AGUA Y BASURAS", "hogar")
            mov(CASA, dia(5), -3_600, "DIGI SPAIN TELECOM", "telefono")
            mov(CASA, dia(6), -2_785, "MAPFRE SEGURO HOGAR", "seguros")
            if (mes.monthValue == 3) mov(NOMINA, dia(17), -41_260, "MUTUA SEGURO COCHE", "seguros")
            if (mes.monthValue == 5 || mes.monthValue == 10) mov(CASA, dia(20), -28_450, "AYUNTAMIENTO IBI", "impuestos")
            mov(NOMINA, dia(4), -1_399, "NETFLIX.COM", "suscripciones")
            mov(NOMINA, dia(11), -1_099, "SPOTIFY", "suscripciones")
            mov(CASA, dia(21), -899, "DISNEY PLUS", "suscripciones")
            mov(NOMINA, dia(2), -199, "GOOGLE STORAGE", "suscripciones")

            // La compra de la semana y los pagos del día a día, cada uno en su cuenta.
            (1..mes.lengthOfMonth()).forEach { d ->
                val fecha = mes.atDay(d)
                if (fecha.dayOfWeek == DayOfWeek.SATURDAY) {
                    val c = TARJETA[azar.nextInt(0, 2)]
                    mov(CASA, fecha, -entre(c.minimo + 2_500, c.maximo + 2_000), c.texto, c.categoria)
                }
                repeat(azar.nextInt(0, 3)) {
                    val c = TARJETA[azar.nextInt(TARJETA.size)]
                    val cuenta = if (c.categoria == "supermercado" || azar.nextInt(3) == 0) CASA else NOMINA
                    mov(cuenta, fecha, -entre(c.minimo, c.maximo), c.texto, c.categoria)
                }
            }
            if (azar.nextBoolean()) mov(NOMINA, dia(azar.nextInt(8, 27)), -entre(2, 6) * 1_000, "CAJERO RETIRADA EFECTIVO", "efectivo")
            if (azar.nextBoolean()) mov(NOMINA, dia(azar.nextInt(5, 27)), entre(900, 3_200), "BIZUM DE MARTA CENA", "bizum")
            if (azar.nextInt(3) == 0) mov(NOMINA, dia(azar.nextInt(5, 27)), -entre(1_000, 2_500), "BIZUM A PABLO REGALO", "bizum")
        }

        comprasPlan.forEach { dia -> mov(BROKER, dia, -CUOTA_PLAN, "", "inversion", id = idCompra(dia)) }
        return lista
    }
}
