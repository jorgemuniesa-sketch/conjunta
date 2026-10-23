package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Datos.CUENTAS
import es.carteraconjunta.core.categorias.Datos.CUENTAS_DE_INVERSION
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
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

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
    fun traspasoACuatroDiasDeDiarioNoSeEmpareja() {
        // De lunes a viernes: cuatro días hábiles.
        val (s, e) = categorizar(
            mov("s", IBERCAJA, "2026-09-07", -30_000, "TRANSFERENCIA A TR"),
            mov("e", TR_P1, "2026-09-11", 30_000),
        )
        assertEquals(Categoria.OTROS_GASTOS, s.categoria)
        assertEquals(Categoria.OTROS_INGRESOS, e.categoria)
        assertNull(s.parId)
        assertNull(e.parId)
    }

    @Test
    fun elFinDeSemanaNoCuentaEnLosDiasDeUnTraspaso() {
        // Sale el viernes por la tarde y llega el martes: cuatro días naturales, dos hábiles.
        val (s, e) = categorizar(
            mov("s", IBERCAJA, "2026-09-11", -100_000, "TRANSFERENCIA A TR"),
            mov("e", TR_P1, "2026-09-15", 100_000),
        )
        assertEquals(Categoria.TRASPASO, s.categoria)
        assertEquals(Categoria.TRASPASO, e.categoria)
        assertEquals(s.parId, e.parId)

        // Del jueves al martes, con un festivo por medio: tres hábiles. Del jueves al miércoles ya son cuatro.
        val (s2, e2) = categorizar(mov("s", TR_P1, "2026-09-10", -40_000), mov("e", IBERCAJA, "2026-09-15", 40_000, "TRANSFERENCIA"))
        assertEquals(s2.parId, e2.parId)
        assertEquals(Categoria.TRASPASO, e2.categoria)
        val (s3, e3) = categorizar(mov("s", TR_P1, "2026-09-10", -40_000), mov("e", IBERCAJA, "2026-09-16", 40_000, "TRANSFERENCIA"))
        assertNull(s3.parId)
        assertEquals(Categoria.OTROS_INGRESOS, e3.categoria)
    }

    @Test
    fun losDiasHabilesSeCuentanIgualEnLosDosSentidos() {
        fun dias(una: String, otra: String) = Traspasos.diasHabiles(LocalDate.parse(una), LocalDate.parse(otra))
        assertEquals(0, dias("2026-09-11", "2026-09-11"))
        assertEquals(1, dias("2026-09-11", "2026-09-14")) // de viernes a lunes
        assertEquals(1, dias("2026-09-14", "2026-09-11"))
        assertEquals(0, dias("2026-09-12", "2026-09-13")) // de sábado a domingo
        assertEquals(3, dias("2026-09-11", "2026-09-16")) // de viernes a miércoles
        assertEquals(4, dias("2026-09-07", "2026-09-11")) // de lunes a viernes
        assertEquals(Int.MAX_VALUE, dias("2026-09-11", "2026-09-17")) // seis días naturales: ya no se cuenta
        assertEquals(Int.MAX_VALUE, dias("2026-09-01", "2026-09-30"))
    }

    @Test
    fun conUnCandidatoDeEntreSemanaYOtroTrasElFinDeSemanaGanaElMasCercano() {
        val r = categorizar(
            mov("s", IBERCAJA, "2026-09-11", -100_000, "TRANSFERENCIA A TR"),
            mov("lunes", TR_P1, "2026-09-14", 100_000),
            mov("martes", TR_P2, "2026-09-15", 100_000),
        ).associateBy { it.id }
        assertEquals(r.getValue("s").parId, r.getValue("lunes").parId)
        assertNull(r.getValue("martes").parId)
        assertEquals(Categoria.OTROS_INGRESOS, r.getValue("martes").categoria)
    }

    @Test
    fun unaTransferenciaDeMilEurosEntreIbercajaYTradeRepublicNoEsGastoNiIngresoEnNingunaVista() {
        val mes = YearMonth.parse("2026-09")
        val movimientos = categorizar(
            mov("sale", IBERCAJA, "2026-09-10", -100_000, "TRANSFERENCIA A FAVOR DE PERSONA UNO"),
            mov("llega", TR_P1, "2026-09-10", 100_000),
            mov("super", IBERCAJA, "2026-09-10", -4_550, "MERCADONA VALENCIA"),
            mov("tarjeta", TR_P1, "2026-09-12", -1_990),
        )
        for (vista in Vista.entries) {
            val totales = Totales.delMes(movimientos, CUENTAS, vista, mes)
            assertEquals(vista.name, Dinero.CERO, totales.ingresos)
            assertEquals(vista.name, Dinero.CERO, totales.invertido)
        }
        // Lo demás sí cuenta: el súper en la conjunta y el pago con la tarjeta de Trade Republic en su dueño.
        assertEquals(Dinero(4_550), Totales.delMes(movimientos, CUENTAS, Vista.CONJUNTA, mes).gastos)
        assertEquals(Dinero(1_990), Totales.delMes(movimientos, CUENTAS, Vista.P1, mes).gastos)
        assertEquals(Dinero.CERO, Totales.delMes(movimientos, CUENTAS, Vista.P2, mes).gastos)
        assertEquals(Dinero(6_540), Totales.delMes(movimientos, CUENTAS, Vista.TOTAL, mes).gastos)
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
    fun unTraspasoRepartidoEntreDosCuentasEsTraspaso() {
        // 2.000 € de la conjunta: 1.000 € a cada Trade Republic, uno el mismo día y otro al siguiente.
        val (s, e1, e2) = categorizar(
            mov("s", IBERCAJA, "2026-10-05", -200_000, "TRANSFERENCIA EMITIDA"),
            mov("e1", TR_P1, "2026-10-05", 100_000),
            mov("e2", TR_P2, "2026-10-06", 100_000),
        )
        listOf(s, e1, e2).forEach { assertEquals(Categoria.TRASPASO, it.categoria) }
        assertEquals(s.parId, e1.parId)
        assertEquals(s.parId, e2.parId)
        // Al revés también: dos salidas de cuentas distintas que llegan juntas a una.
        val (a, b, c) = categorizar(
            mov("a", TR_P1, "2026-10-05", -50_000),
            mov("b", TR_P2, "2026-10-05", -50_000),
            mov("c", IBERCAJA, "2026-10-06", 100_000, "TRANSFERENCIA RECIBIDA"),
        )
        listOf(a, b, c).forEach { assertEquals(Categoria.TRASPASO, it.categoria) }
        assertEquals(a.parId, c.parId)
    }

    @Test
    fun unRepartoQueNoCuadraOEsPequenoNoEsTraspaso() {
        // No suma exacto.
        val (s, e1, e2) = categorizar(
            mov("s", IBERCAJA, "2026-10-05", -200_000, "TRANSFERENCIA EMITIDA"),
            mov("e1", TR_P1, "2026-10-05", 100_000),
            mov("e2", TR_P2, "2026-10-06", 99_999),
        )
        listOf(s, e1, e2).forEach { assertNull(it.parId) }
        // Dos entradas en la misma cuenta no son un reparto.
        val (t, f1, f2) = categorizar(
            mov("t", IBERCAJA, "2026-10-05", -200_000, "TRANSFERENCIA EMITIDA"),
            mov("f1", TR_P1, "2026-10-05", 100_000),
            mov("f2", TR_P1, "2026-10-06", 100_000),
        )
        listOf(t, f1, f2).forEach { assertNull(it.parId) }
        // Un pago pequeño que casualmente suma lo que dos entradas sueltas: no.
        val (p, g1, g2) = categorizar(
            mov("p", IBERCAJA, "2026-10-05", -2_000, "COMPRA TARJ. SUPER INVENTADO"),
            mov("g1", TR_P1, "2026-10-05", 1_200),
            mov("g2", TR_P2, "2026-10-05", 800),
        )
        listOf(p, g1, g2).forEach { assertNull(it.parId) }
    }

    // Cuentas con IBAN que acaba distinto: la conjunta en 1111, el Trade Republic de cada persona en 2222 y 3333. Fuera de
    // la app, la hipoteca (···4444) y otra cuenta (···5555). IBAN inventados.
    private val conjunta = IBERCAJA.copy(ibanUltimos4 = "1111")
    private val trJorge = TR_P1.copy(ibanUltimos4 = "2222")
    private val trNerea = TR_P2.copy(ibanUltimos4 = "3333")
    private val conIban = listOf(conjunta, trJorge, trNerea)
    private val aJorge = "ES00 0000 0000 0000 0000 2222"
    private val aNerea = "ES00 0000 0000 0000 0000 3333"
    private val hipoteca = "ES00 0000 0000 0000 0000 4444"
    private val deFuera = "ES00 0000 0000 0000 0000 5555"
    private val vivienda = ReglaCategoria("vivienda-interna", "Transferencia Interna", Categoria.VIVIENDA, 10)

    private fun conCuentas(vararg movimientos: Movimiento, reglas: List<ReglaCategoria> = ReglasIniciales.reglas, cuentas: List<es.carteraconjunta.core.modelo.Cuenta> = conIban) =
        Categorizador.aplicar(movimientos.toList(), cuentas, emptyList(), reglas)

    @Test
    fun loQueVaAUnaCuentaDeFueraNoEsTraspasoAunqueCuadre() {
        // Ibercaja manda 400 € a la hipoteca, fuera de la app; ese mismo día entran 400 € en Trade Republic. Ibercaja dice
        // a qué cuenta van: no son las dos patas de un traspaso.
        val (s, e) = conCuentas(
            mov("s", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca),
            mov("e", trJorge, "2026-10-02", 40_000),
        )
        assertEquals(Categoria.OTROS_GASTOS, s.categoria)
        assertEquals(Categoria.OTROS_INGRESOS, e.categoria)
        assertNull(s.parId)
        assertNull(e.parId)
        assertTrue(Categorizador.esDeFuera(s, conIban))
    }

    @Test
    fun lasTransferenciasALasCuentasDeLaAppSonTraspasosAunqueUnaReglaDigaOtraCosa() {
        // El caso del 1 de octubre: tres salidas de 1.000 € de la conjunta, todas «Transferencia Interna», con una regla que
        // las manda a vivienda. Una va al Trade Republic de Jorge, otra al de Nerea y otra a una cuenta de fuera. Las dos
        // primeras son traspasos; la de fuera y los 400 € de la hipoteca, gastos de vivienda.
        val movs = conCuentas(
            mov("s1", conjunta, "2026-10-01", -100_000, "Transferencia Interna").copy(cuentaOtraParte = aJorge),
            mov("s2", conjunta, "2026-10-01", -100_000, "Transferencia Interna").copy(cuentaOtraParte = aNerea),
            mov("s3", conjunta, "2026-10-01", -100_000, "Transferencia Interna").copy(cuentaOtraParte = deFuera),
            mov("h", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca),
            mov("e1", trJorge, "2026-10-01", 100_000),
            mov("e2", trNerea, "2026-10-02", 100_000),
            reglas = ReglasIniciales.reglas + vivienda,
        ).associateBy { it.id }
        for (id in listOf("s1", "s2", "e1", "e2")) assertEquals(id, Categoria.TRASPASO, movs.getValue(id).categoria)
        assertEquals(movs.getValue("s1").parId, movs.getValue("e1").parId)
        assertEquals(movs.getValue("s2").parId, movs.getValue("e2").parId)
        assertEquals(Categoria.VIVIENDA, movs.getValue("s3").categoria)
        assertEquals(Categoria.VIVIENDA, movs.getValue("h").categoria)
        assertNull(movs.getValue("s3").parId)
        assertNull(movs.getValue("h").parId)

        // En los totales del mes, de la conjunta solo cuentan como gasto los 1.400 € que salen de la app.
        val octubre = Totales.delMes(movs.values.toList(), conIban, Vista.TOTAL, YearMonth.of(2026, 10))
        assertEquals(Dinero(140_000), octubre.gastos)
        assertEquals(Dinero.CERO, octubre.ingresos)
    }

    @Test
    fun siElBancoDiceLaCuentaSeEmparejaConEsaYNoConLaMasCercana() {
        // Los 1.000 € van al Trade Republic de Nerea, que los recibe un día después; ese mismo día entran 1.000 € en el de
        // Jorge que vienen de fuera.
        val movs = conCuentas(
            mov("s", conjunta, "2026-10-01", -100_000, "Transferencia Interna").copy(cuentaOtraParte = aNerea),
            mov("j", trJorge, "2026-10-01", 100_000),
            mov("n", trNerea, "2026-10-02", 100_000),
        ).associateBy { it.id }
        assertEquals(movs.getValue("s").parId, movs.getValue("n").parId)
        assertEquals(Categoria.TRASPASO, movs.getValue("n").categoria)
        assertNull(movs.getValue("j").parId)
        assertEquals(Categoria.OTROS_INGRESOS, movs.getValue("j").categoria)
    }

    @Test
    fun loQueEntraDeUnaCuentaDeFueraNoEsTraspaso() {
        val (s, e) = conCuentas(
            mov("s", trJorge, "2026-10-02", -40_000),
            mov("e", conjunta, "2026-10-02", 40_000, "Transferencia recibida").copy(cuentaOtraParte = deFuera),
        )
        assertNull(s.parId)
        assertNull(e.parId)
        assertEquals(Categoria.OTROS_INGRESOS, e.categoria)
    }

    @Test
    fun sinLaCuentaDeLaOtraParteSeEmparejaComoSiempreSeLlameComoSeLlame() {
        // Ibercaja llama «Transferencia Interna» también a lo que manda a Trade Republic: el nombre no dice nada.
        for (texto in listOf("Transferencia Interna", "TRANSF. INTERNA 0000000100000067D834790")) {
            val (s, e) = conCuentas(
                mov("s", conjunta, "2026-10-01", -100_000, texto),
                mov("e", trJorge, "2026-10-01", 100_000),
                reglas = ReglasIniciales.reglas + vivienda,
            )
            assertEquals(texto, Categoria.TRASPASO, s.categoria)
            assertEquals(texto, Categoria.TRASPASO, e.categoria)
        }
    }

    @Test
    fun siDeUnaCuentaNoSeSabeElIbanPuedeSerLaOtraPata() {
        // Del Trade Republic de Nerea no se saben las últimas cifras: la salida a ···3333 puede ir ahí, porque no acaba
        // como ninguna otra cuenta de la app. A ···2222 (la de Jorge) no.
        val sinIban = listOf(conjunta, trJorge, trNerea.copy(ibanUltimos4 = null))
        val (s, e) = conCuentas(
            mov("s", conjunta, "2026-10-01", -100_000, "Transferencia Interna").copy(cuentaOtraParte = aNerea),
            mov("e", trNerea, "2026-10-01", 100_000),
            cuentas = sinIban,
        )
        assertEquals(Categoria.TRASPASO, s.categoria)
        assertEquals(s.parId, e.parId)
        val (t, f) = conCuentas(
            mov("t", conjunta, "2026-10-01", -100_000, "Transferencia Interna").copy(cuentaOtraParte = aJorge),
            mov("f", trNerea, "2026-10-01", 100_000),
            cuentas = sinIban,
        )
        // La salida va a la de Jorge: es un traspaso, aunque su otra pata aún no esté; la entrada de Nerea no es su pata.
        assertEquals(Categoria.TRASPASO, t.categoria)
        assertEquals(Traspasos.parIdSinPareja(t), t.parId)
        assertNull(f.parId)
        assertFalse(Categorizador.esDeFuera(t, sinIban))
    }

    @Test
    fun unTraspasoRepartidoTambienMiraLaCuenta() {
        // 2.000 € de la conjunta a una cuenta de fuera; ese día entran 1.000 € en cada Trade Republic: no es un reparto.
        val movs = conCuentas(
            mov("s", conjunta, "2026-10-01", -200_000, "Transferencia Interna").copy(cuentaOtraParte = deFuera),
            mov("j", trJorge, "2026-10-01", 100_000),
            mov("n", trNerea, "2026-10-01", 100_000),
        )
        movs.forEach { assertNull(it.id, it.parId) }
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
    fun laEjecucionDeUnPlanNoSeEmparejaComoTraspaso() {
        // El lunes se ejecuta el plan y el martes entra el mismo importe en la conjunta desde una cuenta que la app
        // no ve: la salida sigue siendo inversión y la entrada es un ingreso.
        val (s, e) = categorizar(
            mov("s", TR_P1, "2026-09-07", -5_000),
            mov("e", IBERCAJA, "2026-09-08", 5_000),
            planes = listOf(plan("plan-1", Persona.P1, 5_000)),
        )
        assertEquals(Categoria.INVERSION, s.categoria)
        assertNull(s.parId)
        assertEquals(Categoria.OTROS_INGRESOS, e.categoria)
        assertNull(e.parId)
    }

    @Test
    fun conLaEjecucionYUnTraspasoDelMismoImporteCadaUnoEsLoSuyo() {
        // Dos salidas iguales de Trade Republic en la semana y una entrada en la conjunta: al plan le toca una sola
        // (la primera por fecha) y la otra se empareja con la entrada.
        val r = categorizar(
            mov("a", TR_P1, "2026-09-07", -5_000),
            mov("b", TR_P1, "2026-09-08", -5_000),
            mov("e", IBERCAJA, "2026-09-08", 5_000),
            planes = listOf(plan("plan-1", Persona.P1, 5_000)),
        ).associateBy { it.id }
        assertEquals(Categoria.INVERSION, r.getValue("a").categoria)
        assertEquals(Categoria.TRASPASO, r.getValue("b").categoria)
        assertEquals(Categoria.TRASPASO, r.getValue("e").categoria)
        assertEquals(r.getValue("b").parId, r.getValue("e").parId)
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
    }

    @Test
    fun laUltimaEjecucionCuentaAunqueElBancoLaApunteDespuesDelFin() {
        // El plan (de los lunes) termina el lunes 7; el banco apunta esa ejecución el martes 8.
        val plan = plan("plan-t", Persona.P1, 5_000, inicio = "2026-01-05", fin = "2026-09-07")
        val elUltimoDia = categorizar(mov("s", TR_P1, "2026-09-07", -5_000), planes = listOf(plan)).single()
        assertEquals(Categoria.INVERSION, elUltimoDia.categoria)
        val apuntadaTarde = categorizar(mov("s", TR_P1, "2026-09-08", -5_000), planes = listOf(plan)).single()
        assertEquals(Categoria.INVERSION, apuntadaTarde.categoria)
        val laSemanaSiguiente = categorizar(mov("s", TR_P1, "2026-09-14", -5_000), planes = listOf(plan)).single()
        assertEquals(Categoria.OTROS_GASTOS, laSemanaSiguiente.categoria)
    }

    @Test
    fun unaSalidaIgualFueraDeLosDiasDelPlanEsUnGasto() {
        // El plan es de los lunes: una salida del mismo importe un viernes (más de 3 días después) no es su ejecución.
        val r = categorizar(mov("s", TR_P1, "2026-09-11", -5_000), planes = listOf(plan("plan-1", Persona.P1, 5_000))).single()
        assertEquals(Categoria.OTROS_GASTOS, r.categoria)
    }

    @Test
    fun aCadaEjecucionDelPlanLeTocaUnaSolaSalida() {
        // Lunes: la ejecución. Martes: un pago con tarjeta del mismo importe (Trade Republic no da el concepto).
        val r = categorizar(
            mov("a", TR_P1, "2026-09-07", -5_000),
            mov("b", TR_P1, "2026-09-08", -5_000),
            planes = listOf(plan("plan-1", Persona.P1, 5_000)),
        ).associateBy { it.id }
        assertEquals(Categoria.INVERSION, r.getValue("a").categoria)
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("b").categoria)
    }

    // 3 bis. Cuenta solo para invertir: la que alguien marca en su pantalla

    @Test
    fun deFabricaConTradeRepublicTambienSePagaYLoQueNoEsDeUnPlanEsUnGasto() {
        assertNull(TR_P1.soloInversion)
        assertFalse(TR_P1.paraInvertir)
        // Lunes: la ejecución del plan. Viernes: un pago con la tarjeta.
        val r = categorizar(
            mov("plan", TR_P1, "2026-09-07", -5_000),
            mov("tarjeta", TR_P1, "2026-09-11", -1_990),
            planes = listOf(plan("plan-1", Persona.P1, 5_000)),
        ).associateBy { it.id }
        assertEquals(Categoria.INVERSION, r.getValue("plan").categoria)
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("tarjeta").categoria)
    }

    private fun enCuentaDeInversion(vararg movimientos: Movimiento, planes: List<Plan> = emptyList()) =
        Categorizador.aplicar(movimientos.toList(), CUENTAS_DE_INVERSION, planes, ReglasIniciales.reglas).associateBy { it.id }

    @Test
    fun enUnaCuentaSoloParaInvertirUnaSalidaSinTextoEsInversionAunqueNoLeToquePlan() {
        // Lunes: la ejecución del plan. Martes: otra salida igual. Viernes: una compra suelta de otro importe.
        val r = enCuentaDeInversion(
            mov("plan", TR_P1, "2026-09-07", -5_000),
            mov("repetida", TR_P1, "2026-09-08", -5_000),
            mov("suelta", TR_P1, "2026-09-11", -12_345),
            planes = listOf(plan("plan-1", Persona.P1, 5_000)),
        )
        for (id in listOf("plan", "repetida", "suelta")) {
            assertEquals(id, Categoria.INVERSION, r.getValue(id).categoria)
            assertEquals(id, OrigenCategoria.AUTO, r.getValue(id).origenCategoria)
        }
    }

    @Test
    fun enUnaCuentaSoloParaInvertirLoQueEntraYLoQueTraeTextoSigueSusReglas() {
        val r = enCuentaDeInversion(
            mov("entra", TR_P1, "2026-09-08", 30_000),
            mov("con-texto", TR_P1, "2026-09-09", -1_250, "MERCADONA VALENCIA"),
            mov("otro-texto", TR_P1, "2026-09-10", -990, "ALGO QUE NADIE CONOCE"),
            mov("ibercaja", IBERCAJA, "2026-09-10", -990),
        )
        assertEquals(Categoria.OTROS_INGRESOS, r.getValue("entra").categoria)
        assertEquals(Categoria.SUPERMERCADO, r.getValue("con-texto").categoria)
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("otro-texto").categoria)
        // La Ibercaja no es una cuenta solo para invertir.
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("ibercaja").categoria)
    }

    @Test
    fun enUnaCuentaSoloParaInvertirSacarElDineroAOtraCuentaVuestraEsUnTraspaso() {
        val r = enCuentaDeInversion(
            mov("sale", TR_P1, "2026-09-10", -20_000),
            mov("llega", IBERCAJA, "2026-09-11", 20_000, "TRANSFERENCIA RECIBIDA"),
        )
        assertEquals(Categoria.TRASPASO, r.getValue("sale").categoria)
        assertEquals(Categoria.TRASPASO, r.getValue("llega").categoria)
        assertEquals(r.getValue("sale").parId, r.getValue("llega").parId)
    }

    @Test
    fun laEjecucionDeUnPlanNoSeEmparejaComoTraspasoPeroUnaSalidaSueltaSi() {
        // El lunes sale la ejecución del plan y otra salida igual, y ese día entran 50 € en la conjunta.
        val r = enCuentaDeInversion(
            mov("a", TR_P1, "2026-09-07", -5_000),
            mov("b", TR_P1, "2026-09-07", -5_000),
            mov("llega", IBERCAJA, "2026-09-07", 5_000, "TRANSFERENCIA RECIBIDA"),
            planes = listOf(plan("plan-1", Persona.P1, 5_000)),
        )
        assertEquals(Categoria.INVERSION, r.getValue("a").categoria)
        assertEquals(Categoria.TRASPASO, r.getValue("b").categoria)
        assertEquals(Categoria.TRASPASO, r.getValue("llega").categoria)
    }

    @Test
    fun siAlguienDiceQueTambienSePagaConEllaVuelveASerUnGasto() {
        val conTarjeta = CUENTAS_DE_INVERSION.map { if (it.id == TR_P1.id) it.copy(soloInversion = false) else it }
        val r = Categorizador.aplicar(
            listOf(mov("p1", TR_P1, "2026-09-11", -1_990), mov("p2", TR_P2, "2026-09-11", -1_990)),
            conTarjeta, emptyList(), ReglasIniciales.reglas,
        ).associateBy { it.id }
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("p1").categoria)
        assertEquals(Categoria.INVERSION, r.getValue("p2").categoria)
        // Y al revés: cualquier cuenta se puede marcar como solo para invertir (otro bróker, por ejemplo).
        val otroBroker = CUENTAS.map { if (it.id == IBERCAJA.id) it.copy(soloInversion = true) else it }
        val enIbercaja = Categorizador.aplicar(listOf(mov("i", IBERCAJA, "2026-09-11", -1_990)), otroBroker, emptyList(), ReglasIniciales.reglas)
        assertEquals(Categoria.INVERSION, enIbercaja.single().categoria)
    }

    @Test
    fun unCambioManualEnUnaCuentaSoloParaInvertirSeRespeta() {
        val aMano = mov("m", TR_P1, "2026-09-11", -1_990, categoria = Categoria.RESTAURANTES, origen = OrigenCategoria.MANUAL)
        assertEquals(aMano, enCuentaDeInversion(aMano).getValue("m"))
    }

    @Test
    fun unaSalidaConDescripcionNoSeEmparejaConElPlan() {
        val r = categorizar(
            mov("s", TR_P1, "2026-09-07", -5_000, "PAGO TARJETA TIENDA"),
            planes = listOf(plan("plan-1", Persona.P1, 5_000)),
        ).single()
        // Un pago con tarjeta en una tienda: una compra, no la ejecución del plan.
        assertEquals(Categoria.COMPRAS, r.categoria)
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
            // Las palabras de ingresos solo valen para lo que entra.
            val importe = if (regla.categoria.esIngreso) 1_234L else -1_234L
            val r = categorizar(mov("m", IBERCAJA, "2026-09-10", importe, "pago ${regla.palabra} ref 42")).single()
            assertEquals("Palabra «${regla.palabra}»", regla.categoria, r.categoria)
            // Un Bizum va a Bizum por ser un Bizum (regla 3 ter), antes que por su palabra.
            val origen = if (BizumRecibido.esBizum(r)) OrigenCategoria.AUTO else OrigenCategoria.REGLA
            assertEquals("Palabra «${regla.palabra}»", origen, r.origenCategoria)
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
        // «bar» no cae en «BARBERIA», que es de cuidado personal.
        assertEquals(Categoria.CUIDADO_PERSONAL, categoriaDe("BARBERIA CENTRO"))
        assertEquals(Categoria.COCHE, categoriaDe("E.S. BP OLIVAR"))
        assertEquals(Categoria.OTROS_GASTOS, categoriaDe("BPXX ARTESANIA"))
        assertEquals(Categoria.SUMINISTROS, categoriaDe("RECIBO GAS NATURAL"))
        assertEquals(Categoria.COCHE, categoriaDe("GASOLINERA LA RECTA"))
        assertEquals(Categoria.OTROS_GASTOS, categoriaDe("GASTOS VARIOS"))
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
