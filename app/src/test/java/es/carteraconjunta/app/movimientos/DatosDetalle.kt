package es.carteraconjunta.app.movimientos

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.NotaMovimientoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.PrecioE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.notificaciones.ConceptoPuesto
import java.time.LocalDate

/**
 * Movimientos de todos los tipos que puede abrir el detalle, inventados pero con la forma de los de verdad: compras de
 * ETF de Trade Republic por plan, por concepto (puesto por una notificación), de un ETF sin dar de alta, sin ETF y sin
 * precio; traspasos, devoluciones, un Bizum que entra, movimientos sin texto, con MCC y con código del banco, con nota y
 * etiquetas, de una cuenta borrada, de una cuenta que no existe y con categorías que la app no conoce.
 */
internal object DatosDetalle {

    const val IBERCAJA = "det-ibercaja"
    const val TR_ANA = "det-tr-ana"
    const val TR_LUIS = "det-tr-luis"
    const val VIEJA = "det-vieja"

    const val MUNDO = "IE00B4L5Y983"
    const val SP500 = "IE00B5BMR087"

    /** Un ISIN válido de un ETF que no está dado de alta en Cartera. */
    const val SIN_ALTA = "IE00BK5BQT80"

    private const val ORIGEN = "movil-pruebas"

    /** El concepto que deja una notificación de Trade Republic en la ejecución de un plan. */
    const val CONCEPTO_PLAN = "Plan de inversión · $MUNDO iShares Core MSCI World, 0,270833 participaciones a 110,77\u00A0€"

    /** Los movimientos que se abren, por su clave en la prueba: cuenta e id. */
    val movimientos = linkedMapOf(
        "plan" to (TR_ANA to "det-plan"),
        "plan-sin-precio" to (TR_LUIS to "det-plan-sin-precio"),
        "concepto" to (TR_ANA to "det-concepto"),
        "por-dar-de-alta" to (TR_ANA to "det-alta"),
        "concepto-con-eszett" to (TR_ANA to "det-strasse"),
        "sin-etf" to (TR_ANA to "det-sin-etf"),
        "plan-sin-etf" to (TR_LUIS to "det-plan-detectado"),
        "nota" to (IBERCAJA to "det-nota"),
        "traspaso-sale" to (IBERCAJA to "det-traspaso-sale"),
        "traspaso-entra" to (TR_ANA to "det-traspaso-entra"),
        "gasto-devuelto" to (IBERCAJA to "det-gasto-zara"),
        "devolucion" to (IBERCAJA to "det-devolucion"),
        "bizum" to (IBERCAJA to "det-bizum"),
        "sin-texto" to (IBERCAJA to "det-sin-texto"),
        "mcc" to (TR_LUIS to "det-mcc"),
        "mcc-desconocido" to (TR_LUIS to "det-mcc-raro"),
        "codigo" to (IBERCAJA to "det-codigo"),
        "codigo-raro" to (IBERCAJA to "det-codigo-raro"),
        "a-mano" to (IBERCAJA to "det-a-mano"),
        "aprender" to (IBERCAJA to "det-aprender"),
        "categoria-desconocida" to (IBERCAJA to "det-desconocida"),
        "cuenta-borrada" to (VIEJA to "det-de-la-vieja"),
        "sin-cuenta" to ("det-no-existe" to "det-huerfano"),
        "enorme" to (IBERCAJA to "det-enorme"),
        "cero" to (IBERCAJA to "det-cero"),
        "emojis" to (IBERCAJA to "det-emojis"),
        "bisiesto" to (IBERCAJA to "det-bisiesto"),
        "venta" to (TR_LUIS to "det-venta"),
    )

    suspend fun sembrar(app: AppConjunta, hoy: LocalDate = AppConjunta.hoyMadridFecha()) {
        val ahora = System.currentTimeMillis()
        val db = app.db
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")

        db.fondos().guardar(FondoE(MUNDO, "EUNL", "iShares Core MSCI World", "world", "0.20", ahora, ORIGEN))
        db.fondos().guardar(FondoE(SP500, "SXR8", "iShares Core S&P 500", "sp500", "raro", ahora, ORIGEN))
        db.cartera().guardarPrecios((0L..10L).map { PrecioE(MUNDO, hoy.minusDays(it).toString(), "110.7700", "eodhd", ahora, ORIGEN) })

        // Ana: 30 € el día de la semana de hoy al MSCI World. Luis: 25 € el de hoy al S&P 500, que aún no tiene precios,
        // y un plan detectado sin ETF dos días antes.
        db.planes().guardar(PlanE("det-plan-ana", "p1", MUNDO, 3_000, hoy.dayOfWeek.value, hoy.minusWeeks(8).toString(), null, "manual", ahora, ORIGEN))
        db.planes().guardar(PlanE("det-plan-luis", "p2", SP500, 2_500, hoy.dayOfWeek.value, hoy.minusWeeks(8).toString(), null, "manual", ahora, ORIGEN))
        val antes = hoy.minusDays(2)
        db.planes().guardar(PlanE("det-plan-detectado", "p2", null, 1_000, antes.dayOfWeek.value, hoy.minusWeeks(8).toString(), null, "detectado", ahora, ORIGEN))

        listOf(
            cuenta(IBERCAJA, "Ibercaja", "checking_account", "conjunta", "7740", hoy, ahora),
            cuenta(TR_ANA, "Trade Republic", "checking_account", "p1", null, hoy, ahora).copy(investOnly = true),
            cuenta(TR_LUIS, "Trade Republic", "Cuenta de efectivo", "p2", null, hoy, ahora).copy(balanceCents = null, balanceDate = null),
            cuenta(VIEJA, "Banco Viejo", "Cuenta vieja", "p1", "0001", hoy, ahora).copy(borrado = true),
        ).forEach { db.bancos().guardarCuenta(it) }

        fun mov(clave: String, fecha: LocalDate, centimos: Long, texto: String, contraparte: String? = null, mcc: String? = null, codigo: String? = null, categoria: String? = null, origenCategoria: String? = null): MovimientoE {
            val (cuenta, id) = movimientos.getValue(clave)
            return MovimientoE(cuenta, id, fecha.toString(), centimos, texto, contraparte, "banco", categoria, origenCategoria, null, ahora, ORIGEN, false, codigo, mcc)
        }
        val bisiesto = LocalDate.of(2024, 2, 29)
        db.bancos().guardarMovimientos(
            listOf(
                mov("plan", hoy, -3_000, ""),
                mov("plan-sin-precio", hoy, -2_500, ""),
                mov("concepto", hoy.minusDays(1), -3_000, CONCEPTO_PLAN),
                mov("por-dar-de-alta", hoy.minusDays(3), -5_000, "Compra de valores · $SIN_ALTA Vanguard FTSE All-World"),
                // «ß» crece al pasarla a mayúsculas («SS»): con el ISIN al final, leer el concepto se salía del texto.
                mov("concepto-con-eszett", hoy.minusDays(6), -3_000, "Compra de valores · Großhandel Straße $MUNDO"),
                mov("sin-etf", hoy.minusDays(4), -4_000, ""),
                mov("plan-sin-etf", antes, -1_000, ""),
                mov("nota", hoy.minusDays(1), -4_550, "COMPRA TARJ. RESTAURANTE INVENTADO"),
                mov("traspaso-sale", hoy.minusDays(5), -50_000, "TRANSFERENCIA A TRADE REPUBLIC INVENTADA"),
                mov("traspaso-entra", hoy.minusDays(5), 50_000, ""),
                mov("gasto-devuelto", hoy.minusDays(7), -1_999, "COMPRA TARJ. ZARA INVENTADA"),
                mov("devolucion", hoy.minusDays(6), 1_999, "DEVOLUCION COMPRA TARJ. ZARA INVENTADA"),
                mov("bizum", hoy.minusDays(1), 1_500, "BIZUM DE LUIS CENA", contraparte = "LUIS INVENTADO"),
                mov("sin-texto", hoy.minusDays(2), -1_000, "  "),
                mov("mcc", hoy.minusDays(1), -2_350, "", mcc = "5812", codigo = "PMNT/CCRD: Pago con tarjeta"),
                mov("mcc-desconocido", hoy.minusDays(2), -990, "", mcc = "0000", codigo = "{\"raro\": [1,2]}"),
                mov("codigo", hoy.minusDays(3), -6_000, "", codigo = "PMNT/CWDL: Retirada de efectivo"),
                mov("codigo-raro", hoy.minusDays(3), 12, "", codigo = "/"),
                mov("a-mano", hoy.minusDays(2), -2_000, "ARTESANIA INVENTADA 0001", categoria = "salud", origenCategoria = "manual"),
                mov("aprender", hoy.minusDays(2), -900, "ARTESANIA INVENTADA 0002"),
                mov("categoria-desconocida", hoy.minusDays(3), -700, "TIENDA DE OTRA VERSION"),
                mov("cuenta-borrada", hoy.minusDays(3), -800, "CAFETERIA INVENTADA"),
                mov("sin-cuenta", hoy.minusDays(3), -1_100, "MOVIMIENTO SIN CUENTA"),
                mov("enorme", hoy.withDayOfMonth(1), 99_999_999_999_99, "NOMINA ENORME INVENTADA"),
                mov("cero", hoy.withDayOfMonth(hoy.lengthOfMonth()).coerceAtMost(hoy), 0, "AJUSTE DE CERO EUROS"),
                mov("emojis", hoy.minusDays(1), -1_234, "🍕🍺 CENA " + "MUY ".repeat(60) + "LARGA 🎉👨‍👩‍👧‍👦 ÑANDÚ STRAßE"),
                mov("bisiesto", bisiesto, -2_900, "COMPRA DEL 29 DE FEBRERO"),
                mov("venta", hoy.minusDays(1), 25_000, "Venta de valores · $SP500 iShares Core S&P 500"),
            ),
        )

        db.notas().guardar(NotaMovimientoE(IBERCAJA, "det-nota", "Cena de cumpleaños con los amigos 🎂", "cumple\nviaje a lisboa\n🎉", ahora, ORIGEN))
        db.notas().guardar(NotaMovimientoE(TR_ANA, "det-plan", "", "inversión", ahora, ORIGEN))
        app.ajustesCompartidos.guardar(
            ConceptoPuesto.id(TR_ANA, "det-concepto"),
            ConceptoPuesto(CONCEPTO_PLAN, ahora - 3_600_000, "tr", "plan").aTexto(),
        )
        app.ajustesCompartidos.esperar()
        app.movimientos.sembrarReglas()
        app.alCambiarMovimientos()

        // Lo que deja otra versión de la app: una categoría que esta no conoce y una compra con cifras que no se leen.
        db.openHelper.writableDatabase.execSQL(
            "UPDATE movements SET category = 'categoria_de_otra_version', category_source = 'regla' WHERE id = 'det-desconocida'",
        )
        db.cartera().guardarCompras(
            listOf(
                CompraE("det-plan-sin-precio", "p2", SP500, "det-plan-luis", hoy.toString(), 2_500, "no-es-un-numero", "ayer", "x", "plan", ahora, ORIGEN),
                // La compra de la salida con «ß», como la dejaría el otro móvil o una versión anterior.
                CompraE("det-strasse", "p1", MUNDO, null, hoy.minusDays(6).toString(), 3_000, "110.77", hoy.minusDays(6).toString(), "0.270833", "plan", ahora, ORIGEN),
            ),
        )
    }

    private fun cuenta(id: String, banco: String, nombre: String, titular: String, iban: String?, hoy: LocalDate, ahora: Long) = CuentaE(
        id, banco, "ES", nombre, iban, "EUR", titular, "p1", null, 100_000, hoy.toString(), ahora + 90L * 86_400_000,
        "activa", ahora, "hash-$id", null, ahora, ORIGEN,
    )
}
