package es.carteraconjunta.app.estabilidad

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.NotaMovimientoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.PrecioE
import es.carteraconjunta.app.objetivos.objetivos
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

/**
 * Un juego de datos al límite, inventado: miles de movimientos, importes enormes y de 0 €, textos larguísimos con emojis,
 * categorías que la app no conoce, cuentas sin saldo, fechas en el límite del mes y el 29 de febrero, notas y etiquetas
 * largas, un ETF con un nombre que no cabe y objetivos y presupuestos desorbitados. Con él ninguna pantalla puede cerrar
 * la app.
 */
internal object DatosExtremos {

    const val CASA = "ext-casa"
    const val ANA = "ext-ana"
    const val LUIS = "ext-luis"
    const val RARA = "ext-rara"
    const val VIEJA = "ext-vieja"

    private const val ORIGEN = "movil-extremo"
    private const val MUNDO = "IE00B4L5Y983"
    private const val LARGO = "IE00BK5BQT80"

    /** Lo más grande que se mueve: mil millones de euros. Sumado miles de veces sigue cabiendo en un Long. */
    private const val ENORME = 100_000_000_000L

    private val TEXTOS = listOf(
        "",
        "   ",
        "MERCADONA AVDA. INVENTADA 12",
        "COMPRA TARJ. 5402XXXX " + "MUY ".repeat(80) + "LARGA",
        "🍕🍺🎉👨‍👩‍👧‍👦 " + "🍕".repeat(150),
        "BIZUM DE PERSONA INVENTADA cena 🍝",
        "DEVOLUCION COMPRA TARJ. ZARA INVENTADA",
        "TRANSFERENCIA A CUENTA INVENTADA",
        "RECIBO LUZ INVENTADA S.A. «factura» \"mes\" 'año'",
        "NOMINA EMPRESA INVENTADA S.L.",
        "Straße Großhandel ÑANDÚ ĲSSEL ﬁﬂ",
        "<b>html</b> & %s %d %1\$s {json} \\n \\t",
        "​‎  espacios raros   y saltos\nde línea\r\n",
    )

    suspend fun sembrar(app: AppConjunta, hoy: LocalDate = AppConjunta.hoyMadridFecha(), cuantos: Int = 3_000) {
        val ahora = System.currentTimeMillis()
        val db = app.db
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana " + "🌟".repeat(20), "Luis con un nombre larguísimo que no cabe en ninguna parte")
        app.sembrarNombres()

        listOf(
            cuenta(CASA, "Ibercaja", "checking_account", "conjunta", ahora).copy(balanceCents = null, balanceDate = null),
            cuenta(ANA, "Trade Republic", "checking_account", "p1", ahora).copy(balanceCents = 0, investOnly = true),
            cuenta(LUIS, "Trade Republic", "Cuenta de efectivo", "p2", ahora).copy(balanceCents = ENORME),
            cuenta(RARA, "Banco 🏦 " + "Inventado ".repeat(12), "card_account", "p1", ahora).copy(balanceCents = -ENORME, consentUntil = 0),
            cuenta(VIEJA, "Banco Viejo", "Cuenta vieja", "p2", ahora).copy(borrado = true),
        ).forEach { db.bancos().guardarCuenta(it) }

        db.fondos().guardar(FondoE(MUNDO, "EUNL", "iShares Core MSCI World", "world", "0.20", ahora, ORIGEN))
        db.fondos().guardar(FondoE(LARGO, "X", "ETF " + "con un nombre larguísimo ".repeat(8) + "📈", "indice_desconocido", "no-es-un-numero", ahora, ORIGEN))
        db.cartera().guardarPrecios(
            (0L..400L).flatMap { d ->
                val dia = hoy.minusDays(d)
                listOf(
                    PrecioE(MUNDO, dia.toString(), "%.4f".format(java.util.Locale.ROOT, 100 + (d % 37) - 18.0), "eodhd", ahora, ORIGEN),
                    PrecioE(LARGO, dia.toString(), if (d % 50 == 0L) "0.0001" else "123456.7890", "eodhd", ahora, ORIGEN),
                )
            },
        )
        db.planes().guardar(PlanE("ext-plan-ana", "p1", MUNDO, 3_000, hoy.dayOfWeek.value, hoy.minusMonths(13).toString(), null, "manual", ahora, ORIGEN))
        db.planes().guardar(PlanE("ext-plan-luis", "p2", LARGO, 1, 0, hoy.minusMonths(13).toString(), null, "detectado", ahora, ORIGEN))
        db.planes().guardar(PlanE("ext-plan-sin-etf", "p2", null, ENORME, 3, hoy.minusMonths(2).toString(), hoy.minusMonths(1).toString(), "detectado", ahora, ORIGEN))

        val azar = Random(20261012)
        val cuentas = listOf(CASA, CASA, CASA, ANA, LUIS, RARA, VIEJA, "ext-no-existe")
        val bisiesto = LocalDate.of(2024, 2, 29)
        val movimientos = (0 until cuantos).map { i ->
            val cuenta = cuentas[i % cuentas.size]
            val fecha = when (i % 23) {
                0 -> bisiesto
                1 -> YearMonth.from(hoy).atDay(1)
                2 -> YearMonth.from(hoy).minusMonths(1).atEndOfMonth()
                3 -> hoy
                4 -> YearMonth.from(hoy).minusMonths(12).atEndOfMonth()
                else -> hoy.minusDays(azar.nextLong(0, 420))
            }
            val centimos = when (i % 41) {
                0 -> 0L
                1 -> ENORME
                2 -> -ENORME
                3 -> 1L
                4 -> -1L
                else -> if (azar.nextInt(5) == 0) azar.nextLong(1, 500_000) else -azar.nextLong(1, 50_000)
            }
            val texto = when {
                cuenta == ANA && i % 3 == 0 -> ""
                cuenta == LUIS && i % 7 == 0 -> "Plan de inversión · $MUNDO iShares Core MSCI World, 0,270833 participaciones a 110,77\u00A0€"
                else -> TEXTOS[azar.nextInt(TEXTOS.size)]
            }
            val mcc = listOf(null, null, "5411", "5812", "0000", "abcd", "")[azar.nextInt(7)]
            val codigo = listOf(null, null, "PMNT/CCRD: Pago con tarjeta", "/", ": ", "{\"raro\": true}", "017/02")[azar.nextInt(7)]
            MovimientoE(cuenta, "ext-$i", fecha.toString(), centimos, texto, if (i % 11 == 0) "CONTRAPARTE 🙂 INVENTADA" else null, "banco", null, null, null, ahora, ORIGEN, false, codigo, mcc)
        }
        db.bancos().guardarMovimientos(movimientos)
        app.movimientos.sembrarReglas()
        app.alCambiarMovimientos()

        // Lo que deja otra versión de la app: categorías que esta no conoce y orígenes raros.
        db.openHelper.writableDatabase.execSQL(
            "UPDATE movements SET category = 'categoria_de_otra_version', category_source = 'regla' WHERE CAST(substr(id, 5) AS INTEGER) % 97 = 0",
        )
        db.openHelper.writableDatabase.execSQL(
            "UPDATE movements SET category = 'supermercado', category_source = 'origen_raro' WHERE CAST(substr(id, 5) AS INTEGER) % 89 = 0",
        )
        (0 until cuantos step 37).forEach { i ->
            db.notas().guardar(
                NotaMovimientoE(
                    cuentas[i % cuentas.size], "ext-$i", "Nota 📝 " + "larga ".repeat(80),
                    listOf("viaje 🏖️", "t".repeat(30), "Lisboa", "lisboa", "#raro", "  ").joinToString("\n"), ahora, ORIGEN,
                ),
            )
        }
        app.objetivos.guardar(Objetivo("ext-objetivo", "Objetivo 🎯 " + "enorme ".repeat(10), Dinero(ENORME), hoy.plusYears(80), Vista.TOTAL, QueCuenta.TODO, null, IconoObjetivo.CASA, ahora))
        app.objetivos.guardar(Objetivo("ext-objetivo-pasado", "Ya pasó", Dinero(1), bisiesto, Vista.CONJUNTA, QueCuenta.CUENTA, CASA, IconoObjetivo.VIAJE, ahora))
        app.presupuestos.guardar(Vista.TOTAL, null, Dinero(ENORME), YearMonth.from(hoy).minusMonths(14))
        app.presupuestos.guardar(Vista.TOTAL, Categoria.SUPERMERCADO, Dinero(1), YearMonth.from(hoy))
    }

    private fun cuenta(id: String, banco: String, nombre: String, titular: String, ahora: Long) = CuentaE(
        id, banco, "ES", nombre, null, "EUR", titular, "p1", null, 0, AppConjunta.hoyMadrid(), ahora + 90L * 86_400_000,
        "activa", ahora, "hash-$id", null, ahora, ORIGEN,
    )
}
