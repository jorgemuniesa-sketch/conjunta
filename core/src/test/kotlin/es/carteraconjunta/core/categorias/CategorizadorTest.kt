package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Datos.CUENTAS
import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.TR_P1
import es.carteraconjunta.core.categorias.Datos.TR_P2
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.categorias.Datos.plan
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.ReglaCategoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategorizadorTest {

    private fun categorizar(
        vararg movimientos: Movimiento,
        planes: List<Plan> = emptyList(),
        reglas: List<ReglaCategoria> = ReglasIniciales.reglas,
    ) = Categorizador.aplicar(movimientos.toList(), CUENTAS, planes, reglas)

    private fun categoriaDe(descripcion: String, centimos: Long = -1_000, contraparte: String? = null) =
        categorizar(mov("m", IBERCAJA, "2026-09-10", centimos, descripcion, contraparte)).single().categoria

    // 1. Cambio manual

    @Test
    fun cambioManualGanaYNoSeRecalcula() {
        val manual = mov(
            "m1", IBERCAJA, "2026-09-10", -4_550, "MERCADONA VALENCIA",
            categoria = Categoria.COMPRAS, origen = OrigenCategoria.MANUAL,
        )
        assertEquals(manual, categorizar(manual).single())
    }

    @Test
    fun unMovimientoManualNoSeEmparejaComoTraspaso() {
        val salida = mov("s", TR_P1, "2026-09-10", -20_000, categoria = Categoria.COMPRAS, origen = OrigenCategoria.MANUAL)
        val entrada = mov("e", IBERCAJA, "2026-09-10", 20_000, "TRANSFERENCIA")
        val (s, e) = categorizar(salida, entrada)
        assertEquals(salida, s)
        assertEquals(Categoria.OTROS_INGRESOS, e.categoria)
        assertNull(e.parId)
    }

    // 2. Traspasos

    @Test
    fun traspasoATresDiasSeEmpareja() {
        val (s, e) = categorizar(
            mov("s", IBERCAJA, "2026-09-10", -30_000, "TRANSFERENCIA A TR"),
            mov("e", TR_P1, "2026-09-13", 30_000),
        )
        assertEquals(Categoria.TRASPASO, s.categoria)
        assertEquals(Categoria.TRASPASO, e.categoria)
        assertEquals(OrigenCategoria.TRASPASO, s.origenCategoria)
        assertEquals(OrigenCategoria.TRASPASO, e.origenCategoria)
        assertEquals(s.parId, e.parId)
        assertEquals(Traspasos.parId(s, e), s.parId)
    }

    @Test
    fun traspasoACuatroDiasNoSeEmpareja() {
        val (s, e) = categorizar(
            mov("s", IBERCAJA, "2026-09-10", -30_000, "TRANSFERENCIA A TR"),
            mov("e", TR_P1, "2026-09-14", 30_000),
        )
        assertEquals(Categoria.OTROS_GASTOS, s.categoria)
        assertEquals(Categoria.OTROS_INGRESOS, e.categoria)
        assertNull(s.parId)
        assertNull(e.parId)
    }

    @Test
    fun laEntradaPuedeLlegarAntesQueLaSalida() {
        val (s, e) = categorizar(
            mov("s", TR_P2, "2026-09-12", -5_000),
            mov("e", IBERCAJA, "2026-09-10", 5_000, "TRANSFERENCIA RECIBIDA"),
        )
        assertEquals(Categoria.TRASPASO, s.categoria)
        assertEquals(s.parId, e.parId)
    }

    @Test
    fun traspasoEntreCuentaPersonalYConjunta() {
        val (s, e) = categorizar(
            mov("s", TR_P1, "2026-09-01", -100_000),
            mov("e", IBERCAJA, "2026-09-02", 100_000, "TRANSFERENCIA", "PERSONA UNO"),
        )
        assertEquals(Categoria.TRASPASO, s.categoria)
        assertEquals(Categoria.TRASPASO, e.categoria)
        assertEquals(s.parId, e.parId)
    }

    @Test
    fun enLaMismaCuentaNoHayTraspaso() {
        val (s, e) = categorizar(
            mov("s", IBERCAJA, "2026-09-10", -2_000, "DEVOLUCION RECIBO"),
            mov("e", IBERCAJA, "2026-09-10", 2_000, "ABONO RECIBO"),
        )
        assertEquals(Categoria.OTROS_GASTOS, s.categoria)
        assertEquals(Categoria.OTROS_INGRESOS, e.categoria)
    }

    @Test
    fun unCentimoDeDiferenciaNoEsTraspaso() {
        val (s, _) = categorizar(
            mov("s", IBERCAJA, "2026-09-10", -30_000),
            mov("e", TR_P1, "2026-09-10", 30_001),
        )
        assertEquals(Categoria.OTROS_GASTOS, s.categoria)
    }

    @Test
    fun conVariosCandidatosGanaElMasCercanoYCadaUnoEstaEnUnSoloPar() {
        val salida1 = mov("s1", IBERCAJA, "2026-09-10", -10_000)
        val salida2 = mov("s2", IBERCAJA, "2026-09-11", -10_000)
        val lejana = mov("e1", TR_P1, "2026-09-13", 10_000)
        val cercana = mov("e2", TR_P2, "2026-09-11", 10_000)
        val sobrante = mov("e3", TR_P1, "2026-09-20", 10_000)
        val r = categorizar(salida1, salida2, lejana, cercana, sobrante).associateBy { it.id }
        // s2 y e2 están a 0 días; s1 se queda con e1 (3 días); e3 queda sin pareja.
        assertEquals(r.getValue("s2").parId, r.getValue("e2").parId)
        assertEquals(r.getValue("s1").parId, r.getValue("e1").parId)
        assertEquals(Categoria.OTROS_INGRESOS, r.getValue("e3").categoria)
        assertEquals(2, r.values.mapNotNull { it.parId }.toSet().size)
    }

    @Test
    fun aIgualDistanciaEmparejaPorIdSinImportarElOrden() {
        val movimientos = listOf(
            mov("s", IBERCAJA, "2026-09-10", -10_000),
            mov("e-b", TR_P1, "2026-09-11", 10_000),
            mov("e-a", TR_P2, "2026-09-09", 10_000),
        )
        val directo = Categorizador.aplicar(movimientos, CUENTAS, emptyList(), ReglasIniciales.reglas)
        val inverso = Categorizador.aplicar(movimientos.reversed(), CUENTAS, emptyList(), ReglasIniciales.reglas)
        assertEquals(directo.sortedBy { it.id }, inverso.sortedBy { it.id })
        // A 1 día las dos; gana la cuenta que va antes en orden (cta-tr-p1 < cta-tr-p2).
        val porId = directo.associateBy { it.id }
        assertEquals(porId.getValue("s").parId, porId.getValue("e-b").parId)
        assertNull(porId.getValue("e-a").parId)
    }

    @Test
    fun unParQueYaNoEncajaSeDeshace() {
        val vieja = mov("s", IBERCAJA, "2026-09-10", -10_000, categoria = Categoria.TRASPASO, origen = OrigenCategoria.TRASPASO, parId = "traspaso-viejo")
        val r = categorizar(vieja).single()
        assertEquals(Categoria.OTROS_GASTOS, r.categoria)
        assertEquals(OrigenCategoria.AUTO, r.origenCategoria)
        assertNull(r.parId)
    }

    @Test
    fun elTraspasoVaAntesQueLaInversion() {
        // Orden del plan: una salida de TR con el importe de un plan que tiene su entrada en otra cuenta es traspaso.
        val (s, _) = categorizar(
            mov("s", TR_P1, "2026-09-07", -5_000),
            mov("e", IBERCAJA, "2026-09-08", 5_000),
            planes = listOf(plan("plan-1", Persona.P1, 5_000)),
        )
        assertEquals(Categoria.TRASPASO, s.categoria)
    }

    // 3. Inversión

    @Test
    fun inversionPorPlanActivoDelDueno() {
        val r = categorizar(mov("s", TR_P1, "2026-09-07", -5_000), planes = listOf(plan("plan-1", Persona.P1, 5_000))).single()
        assertEquals(Categoria.INVERSION, r.categoria)
        assertEquals(OrigenCategoria.AUTO, r.origenCategoria)
    }

    @Test
    fun inversionPorPlanDetectadoSinEtf() {
        val detectado = plan("plan-d", Persona.P2, 2_500, origen = OrigenPlan.DETECTADO, isin = null)
        val r = categorizar(mov("s", TR_P2, "2026-09-08", -2_500), planes = listOf(detectado)).single()
        assertEquals(Categoria.INVERSION, r.categoria)
    }

    @Test
    fun elPlanDeLaOtraPersonaNoCuenta() {
        val r = categorizar(mov("s", TR_P1, "2026-09-07", -5_000), planes = listOf(plan("plan-2", Persona.P2, 5_000))).single()
        assertEquals(Categoria.OTROS_GASTOS, r.categoria)
    }

    @Test
    fun unPlanTerminadoOSinEmpezarNoCuenta() {
        val terminado = plan("plan-t", Persona.P1, 5_000, inicio = "2026-01-05", fin = "2026-09-06")
        val futuro = plan("plan-f", Persona.P1, 5_000, inicio = "2026-09-08")
        val r = categorizar(mov("s", TR_P1, "2026-09-07", -5_000), planes = listOf(terminado, futuro)).single()
        assertEquals(Categoria.OTROS_GASTOS, r.categoria)
        val elUltimoDia = categorizar(mov("s", TR_P1, "2026-09-06", -5_000), planes = listOf(terminado)).single()
        assertEquals(Categoria.INVERSION, elUltimoDia.categoria)
    }

    @Test
    fun unaSalidaConDescripcionNoSeEmparejaConElPlan() {
        val r = categorizar(
            mov("s", TR_P1, "2026-09-07", -5_000, "PAGO TARJETA TIENDA"),
            planes = listOf(plan("plan-1", Persona.P1, 5_000)),
        ).single()
        assertEquals(Categoria.OTROS_GASTOS, r.categoria)
    }

    @Test
    fun soloEnLaCuentaDeTradeRepublic() {
        val r = categorizar(mov("s", IBERCAJA, "2026-09-07", -5_000), planes = listOf(plan("plan-1", Persona.P1, 5_000))).single()
        assertEquals(Categoria.OTROS_GASTOS, r.categoria)
    }

    @Test
    fun unaEntradaConElImporteDelPlanNoEsInversion() {
        val r = categorizar(mov("e", TR_P1, "2026-09-07", 5_000), planes = listOf(plan("plan-1", Persona.P1, 5_000))).single()
        assertEquals(Categoria.OTROS_INGRESOS, r.categoria)
    }

    @Test
    fun inversionPorTexto() {
        assertEquals(Categoria.INVERSION, categoriaDe("Savings plan execution IE00B4L5Y983"))
        assertEquals(Categoria.INVERSION, categoriaDe("PLAN DE INVERSIÓN MENSUAL"))
        assertEquals(Categoria.INVERSION, categoriaDe("Sparplan Ausführung"))
        assertEquals(Categoria.INVERSION, categoriaDe("", contraparte = "Savings Plan"))
    }

    // 4. Palabras clave

    @Test
    fun cadaReglaInicialAsignaSuCategoria() {
        for (regla in ReglasIniciales.reglas) {
            val r = categorizar(mov("m", IBERCAJA, "2026-09-10", -1_234, "pago ${regla.palabra} ref 42")).single()
            assertEquals("Palabra «${regla.palabra}»", regla.categoria, r.categoria)
            assertEquals(OrigenCategoria.REGLA, r.origenCategoria)
        }
    }

    @Test
    fun uberEatsEsRestauranteYUberTransporte() {
        assertEquals(Categoria.RESTAURANTES, categoriaDe("UBER EATS PEDIDO 1234"))
        assertEquals(Categoria.TRANSPORTE, categoriaDe("UBER TRIP MADRID"))
    }

    @Test
    fun amazonPrimeEsSuscripcionYAmazonCompras() {
        assertEquals(Categoria.SUSCRIPCIONES, categoriaDe("AMAZON PRIME CUOTA ANUAL"))
        assertEquals(Categoria.COMPRAS, categoriaDe("AMAZON MKTPLACE PEDIDO"))
    }

    @Test
    fun diaSoloComoPalabraCompleta() {
        assertEquals(Categoria.SUPERMERCADO, categoriaDe("DIA %ESTRELLA 1234"))
        assertEquals(Categoria.SUPERMERCADO, categoriaDe("COMPRA TARJ.", contraparte = "Supermercados DIA, S.A."))
        assertEquals(Categoria.OTROS_GASTOS, categoriaDe("DIARIO DEPORTIVO SUSCRIP"))
        assertEquals(Categoria.OTROS_GASTOS, categoriaDe("RECIBO MEDIADOS DE MES"))
        assertEquals(Categoria.OTROS_GASTOS, categoriaDe("PAGO DIAS LIBRES"))
    }

    @Test
    fun barBpYGasSoloComoPalabraCompleta() {
        assertEquals(Categoria.RESTAURANTES, categoriaDe("BAR PEPE"))
        assertEquals(Categoria.OTROS_GASTOS, categoriaDe("BARBERIA CENTRO"))
        assertEquals(Categoria.TRANSPORTE, categoriaDe("E.S. BP OLIVAR"))
        assertEquals(Categoria.OTROS_GASTOS, categoriaDe("BPXX TIENDA"))
        assertEquals(Categoria.HOGAR, categoriaDe("RECIBO GAS NATURAL"))
        assertEquals(Categoria.TRANSPORTE, categoriaDe("GASOLINERA LA RECTA"))
        assertEquals(Categoria.OTROS_GASTOS, categoriaDe("GASTOS MANTENIMIENTO"))
    }

    @Test
    fun sinMayusculasNiTildesSobreDescripcionYContraparte() {
        assertEquals(Categoria.NOMINA, categoriaDe("NÓMINA SEPTIEMBRE", centimos = 210_000))
        assertEquals(Categoria.SALUD, categoriaDe("Farmácia Ldo. Pérez"))
        assertEquals(Categoria.COMPRAS, categoriaDe("", contraparte = "EL CORTE INGLÉS"))
        assertEquals(Categoria.SUPERMERCADO, categoriaDe("COMPRA TARJETA", contraparte = "Mercadona"))
        assertEquals(Categoria.BIZUM, categoriaDe("BiZuM de Ana", centimos = 1_500))
    }

    @Test
    fun ganaLaReglaDeMayorPrioridadYLuegoLaPalabraMasLarga() {
        val reglas = listOf(
            ReglaCategoria("r-baja", "cine", Categoria.COMPRAS, 10),
            ReglaCategoria("r-alta", "cine", Categoria.SUSCRIPCIONES, 20),
            ReglaCategoria("r-corta", "gym", Categoria.COMPRAS, 5),
            ReglaCategoria("r-larga", "gym center", Categoria.SALUD, 5),
        )
        assertEquals(Categoria.SUSCRIPCIONES, categorizar(mov("a", IBERCAJA, "2026-09-10", -900, "CINE YELMO"), reglas = reglas).single().categoria)
        assertEquals(Categoria.SALUD, categorizar(mov("b", IBERCAJA, "2026-09-10", -900, "GYM CENTER CUOTA"), reglas = reglas).single().categoria)
        assertEquals(Categoria.COMPRAS, categorizar(mov("c", IBERCAJA, "2026-09-10", -900, "GYM BARRIO"), reglas = reglas).single().categoria)
    }

    @Test
    fun unaReglaAnadidaConTildesYMayusculasTambienEncaja() {
        val reglas = ReglasIniciales.reglas + ReglaCategoria("usuario-1", "Panadería", Categoria.SUPERMERCADO, 50)
        val r = categorizar(mov("m", IBERCAJA, "2026-09-10", -320, "PANADERIA LA ESPIGA"), reglas = reglas).single()
        assertEquals(Categoria.SUPERMERCADO, r.categoria)
        assertEquals(Categoria.SUPERMERCADO, Categorizador.reglaPara("panadería la espiga", reglas)?.categoria)
        assertNull(Categorizador.reglaPara("nada que ver", reglas))
    }

    // 5. Sin regla

    @Test
    fun sinReglaSegunElSigno() {
        val (positivo, negativo) = categorizar(
            mov("p", IBERCAJA, "2026-09-10", 4_200, "ABONO VARIOS"),
            mov("n", IBERCAJA, "2026-09-11", -4_200, "CARGO VARIOS"),
        )
        assertEquals(Categoria.OTROS_INGRESOS, positivo.categoria)
        assertEquals(Categoria.OTROS_GASTOS, negativo.categoria)
        assertEquals(OrigenCategoria.AUTO, positivo.origenCategoria)
        assertEquals(OrigenCategoria.AUTO, negativo.origenCategoria)
    }

    // Idempotencia

    @Test
    fun aplicarloDosVecesDaLoMismoYElCambioManualSobrevive() {
        val manual = mov("m", IBERCAJA, "2026-09-03", -1_999, "NETFLIX.COM", categoria = Categoria.OTROS_GASTOS, origen = OrigenCategoria.MANUAL)
        val movimientos = listOf(
            mov("n", IBERCAJA, "2026-09-01", 210_000, "NOMINA EMPRESA INVENTADA"),
            mov("t1", IBERCAJA, "2026-09-02", -50_000, "TRANSFERENCIA"),
            mov("t2", TR_P2, "2026-09-03", 50_000),
            mov("i", TR_P1, "2026-09-07", -5_000),
            mov("u", IBERCAJA, "2026-09-08", -1_550, "UBER EATS"),
            mov("x", TR_P1, "2026-09-09", -777),
            manual,
        )
        val planes = listOf(plan("plan-1", Persona.P1, 5_000))
        val primera = Categorizador.aplicar(movimientos, CUENTAS, planes, ReglasIniciales.reglas)
        val segunda = Categorizador.aplicar(primera, CUENTAS, planes, ReglasIniciales.reglas)
        assertEquals(primera, segunda)
        assertEquals(movimientos.map { it.id }, primera.map { it.id })
        assertEquals(manual, primera.single { it.id == "m" })
        val porId = primera.associateBy { it.id }
        assertEquals(Categoria.NOMINA, porId.getValue("n").categoria)
        assertEquals(Categoria.TRASPASO, porId.getValue("t1").categoria)
        assertEquals(Categoria.INVERSION, porId.getValue("i").categoria)
        assertEquals(Categoria.RESTAURANTES, porId.getValue("u").categoria)
        assertEquals(Categoria.OTROS_GASTOS, porId.getValue("x").categoria)
    }

    @Test
    fun laCategoriaAutomaticaAnteriorNoInfluye() {
        val conCategoriaVieja = mov("m", IBERCAJA, "2026-09-10", -900, "SPOTIFY", categoria = Categoria.COMPRAS, origen = OrigenCategoria.REGLA)
        assertEquals(Categoria.SUSCRIPCIONES, categorizar(conCategoriaVieja).single().categoria)
    }
}
