package es.carteraconjunta.app.demo

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.FotoE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.ParticipacionesE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.PrecioE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

/**
 * Datos de demostración, todos inventados (personas, bancos, ISIN, importes): dos personas, cinco cuentas, un año de
 * movimientos, cuatro ETF con precios, participaciones de partida, unas compras estimadas y 400 fotos diarias.
 * Solo existe en debug. Repetirlo sustituye lo mismo (mismos ids), sin duplicar.
 */
object DatosDemo {

    private class Etf(val isin: String, val ticker: String, val nombre: String, val indice: String, val precio: String, val inicio: Int)
    private class Partida(val persona: String, val etf: Etf, val participaciones: String, val precioMedio: String)

    private val MUNDO = Etf("ZZ00DEMO0001", "DMW1", "Demo Mundo Acumulación", "world", "102.35", 8200)
    private val SP500 = Etf("ZZ00DEMO0002", "DSP5", "Demo EE. UU. 500", "sp500", "498.10", 7800)
    private val EMERG = Etf("ZZ00DEMO0003", "DEMG", "Demo Emergentes", "em", "28.40", 10400)
    private val EUROPA = Etf("ZZ00DEMO0004", "DEUR", "Demo Europa", "europe", "39.20", 10300)
    private val ETFS = listOf(MUNDO, SP500, EMERG, EUROPA)

    private val PARTIDAS = listOf(
        Partida("p1", MUNDO, "120.5", "85.20"),
        Partida("p1", SP500, "14", "410.00"),
        Partida("p2", MUNDO, "60", "88.00"),
        Partida("p2", EMERG, "150", "30.10"),
        Partida("p2", EUROPA, "25", "41.00"),
    )

    private const val DIAS_FOTOS = 400

    suspend fun cargar(app: AppConjunta) {
        val prefs = app.preferencias
        if (!prefs.configurada) {
            prefs.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
            app.sembrarNombres()
        }
        val origen = prefs.origen
        val ahora = app.ahora()
        val hoy = AppConjunta.hoyMadridFecha()
        val db = app.db

        ETFS.forEach { e -> db.fondos().guardar(FondoE(e.isin, e.ticker, e.nombre, e.indice, "0.20", ahora, origen)) }
        PARTIDAS.forEach { p ->
            db.participaciones().guardar(
                ParticipacionesE(p.persona, p.etf.isin, p.participaciones, p.precioMedio, hoy.minusDays(DIAS_FOTOS.toLong()).toString(), "manual", ahora, origen),
            )
        }

        // Precios de los días laborables del último mes y medio, con un camino que acaba en el precio de hoy.
        val azar = Random(7)
        val precios = ETFS.flatMap { e ->
            (1..45L).map { hoy.minusDays(it) }.filter { it.dayOfWeek.value <= 5 }.map { dia ->
                val ruido = azar.nextInt(-150, 150)
                val precio = BigDecimal(e.precio).multiply(BigDecimal(10_000 + ruido)).divide(BigDecimal(10_000), 4, RoundingMode.HALF_UP)
                PrecioE(e.isin, dia.toString(), precio.toPlainString(), "eodhd", ahora, origen)
            } + PrecioE(e.isin, hoy.minusDays(1).toString(), e.precio, "eodhd", ahora, origen)
        }
        db.cartera().guardarPrecios(precios)

        // Plan de Luis: 50 € los lunes en los emergentes; sus compras son estimadas (salen de Trade Republic).
        db.planes().guardar(PlanE("demo-plan-p2", "p2", EMERG.isin, 5000, 1, hoy.minusWeeks(8).toString(), null, "manual", ahora, origen))
        val lunes = (1..8L).map { hoy.with(DayOfWeek.MONDAY).minusWeeks(it) }
        db.cartera().guardarCompras(
            lunes.map { d ->
                val partes = BigDecimal(50).divide(BigDecimal(EMERG.precio), 6, RoundingMode.HALF_UP)
                CompraE("demo-tr2-inv-$d", "p2", EMERG.isin, "demo-plan-p2", d.toString(), 5000, EMERG.precio, d.minusDays(3).toString(), partes.toPlainString(), "plan", ahora, origen)
            },
        )

        val cuentas = cuentas(hoy, ahora, origen)
        cuentas.forEach { db.bancos().guardarCuenta(it) }
        db.bancos().guardarMovimientos(MovimientosDemo.crear(hoy, ahora, origen) + lunes.map { d ->
            MovimientoE("demo-tr-p2", "demo-tr2-inv-$d", d.toString(), -5000, "", null, "banco", "inversion", "auto", null, ahora, origen)
        })

        fotos(hoy, cuentas.sumOf { it.balanceCents ?: 0 }, lunes).forEach { db.cartera().guardarFoto(it) }
    }

    private fun cuentas(hoy: LocalDate, ahora: Long, origen: String): List<CuentaE> {
        val dia = 24L * 60 * 60 * 1000
        fun cuenta(id: String, banco: String, pais: String, nombre: String, iban: String?, titular: String, por: String, saldo: Long, permisoDias: Long) =
            CuentaE(
                id, banco, pais, nombre, iban, "EUR", titular, por, null, saldo, hoy.toString(), ahora + permisoDias * dia,
                "activa", ahora - 2 * 60 * 60 * 1000, "demo-hash-$id", null, ahora, origen,
            )
        return listOf(
            cuenta("demo-ib-p1", "Ibercaja", "ES", "Cuenta nómina", "4821", "p1", "p1", 421537, 160),
            cuenta("demo-ib-p2", "Ibercaja", "ES", "Cuenta personal", "1937", "p2", "p2", 310280, 160),
            cuenta("demo-ib-conj", "Ibercaja", "ES", "Cuenta de casa", "7740", "conjunta", "p1", 689012, 160),
            cuenta("demo-tr-p1", "Trade Republic", "DE", "Cuenta de efectivo", null, "p1", "p1", 51240, 120),
            cuenta("demo-tr-p2", "Trade Republic", "DE", "Cuenta de efectivo", null, "p2", "p2", 23815, 9),
        )
    }

    /**
     * Fotos diarias hasta ayer: cada día se tenía una parte creciente de las participaciones de hoy (como si se hubieran
     * ido comprando) a un precio que recorre un camino hasta el de hoy. Algunos días recientes van marcados como estimados.
     */
    private fun fotos(hoy: LocalDate, efectivoHoy: Long, compras: List<LocalDate>): List<FotoE> {
        val azar = Random(11)
        val n = DIAS_FOTOS
        val ruido = IntArray(ETFS.size)
        return (0 until n).map { k ->
            val dia = hoy.minusDays((n - k).toLong())
            val avance = BigDecimal(k).divide(BigDecimal(n - 1), 6, RoundingMode.HALF_UP)
            val parte = BigDecimal("0.35").add(BigDecimal("0.65").multiply(avance))
            val precios = ETFS.mapIndexed { i, e ->
                ruido[i] += azar.nextInt(-70, 71)
                val base = e.inicio + (10_000 - e.inicio) * k / (n - 1)
                val camino = base + ruido[i] * (n - 1 - k) / (n - 1)
                e.isin to BigDecimal(e.precio).multiply(BigDecimal(camino)).divide(BigDecimal(10_000), 4, RoundingMode.HALF_UP)
            }.toMap()
            fun valor(persona: String) = Dinero.deEuros(
                PARTIDAS.filter { it.persona == persona }.fold(BigDecimal.ZERO) { acc, p ->
                    acc + BigDecimal(p.participaciones).multiply(parte).multiply(precios.getValue(p.etf.isin))
                },
            )
            val invertido = Dinero.deEuros(
                PARTIDAS.fold(BigDecimal.ZERO) { acc, p -> acc + BigDecimal(p.participaciones).multiply(BigDecimal(p.precioMedio)).multiply(parte) },
            )
            // Las compras de Luis ya hechas ese día: 50 € cada una, valoradas al precio del día.
            val hechas = compras.count { !it.isAfter(dia) }
            val enCompras = Dinero.deEuros(
                BigDecimal(50 * hechas).divide(BigDecimal(EMERG.precio), 6, RoundingMode.HALF_UP).multiply(precios.getValue(EMERG.isin)),
            )
            val p1 = valor("p1")
            val p2 = valor("p2") + enCompras
            val efectivo = efectivoHoy - 260_000L * (n - 1 - k) / (n - 1) + azar.nextLong(-40_000, 40_000)
            val estimada = hechas > 0
            FotoE(dia.toString(), (p1 + p2).centimos, invertido.centimos + 5000L * hechas, p1.centimos, p2.centimos, efectivo, estimada)
        }
    }

    /** Meses de los movimientos: los 13 últimos, el actual incluido. */
    internal fun meses(hoy: LocalDate): List<YearMonth> = (12 downTo 0).map { YearMonth.from(hoy).minusMonths(it.toLong()) }
}
