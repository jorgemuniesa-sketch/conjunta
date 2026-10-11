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
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.ReglaCategoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Por qué un movimiento tiene su categoría y qué cambiaría una palabra clave nueva. Datos inventados. */
class MotivoYReglaNuevaTest {

    private val reglas = ReglasIniciales.reglas

    private fun categorizar(movimientos: List<Movimiento>, planes: List<Plan> = emptyList(), con: List<ReglaCategoria> = reglas) =
        Categorizador.aplicar(movimientos, CUENTAS, planes, con)

    private fun motivo(m: Movimiento, todos: List<Movimiento>, planes: List<Plan> = emptyList()) =
        Motivos.de(m, todos, CUENTAS, planes, reglas)

    // ---- El motivo de la categoría ----

    @Test
    fun porLaPalabraClaveQueEncaja() {
        val todos = categorizar(listOf(mov("m", IBERCAJA, "2026-09-10", -4_550, "COMPRA TARJ. MERCADONA VALENCIA")))
        val motivo = motivo(todos.single(), todos) as Motivo.PorPalabra
        assertEquals("mercadona", motivo.regla.palabra)
        assertEquals(Categoria.SUPERMERCADO, motivo.regla.categoria)
    }

    @Test
    fun conVariasPalabrasEsLaQueGana() {
        // «uber eats» (restaurantes) va antes que «uber» (transporte).
        val todos = categorizar(listOf(mov("m", IBERCAJA, "2026-09-10", -1_800, "UBER EATS PEDIDO")))
        assertEquals("uber eats", (motivo(todos.single(), todos) as Motivo.PorPalabra).regla.palabra)
    }

    @Test
    fun puestaAMano() {
        val manual = mov("m", IBERCAJA, "2026-09-10", -4_550, "MERCADONA", categoria = Categoria.COMPRAS, origen = OrigenCategoria.MANUAL)
        assertEquals(Motivo.AMano, motivo(manual, listOf(manual)))
    }

    @Test
    fun sinReglaVaAOtros() {
        val todos = categorizar(
            listOf(
                mov("g", IBERCAJA, "2026-09-10", -1_200, "ARTESANIA EL TORNO"),
                mov("i", IBERCAJA, "2026-09-11", 5_000, "ABONO ARTESANIA EL TORNO"),
            ),
        )
        assertEquals(listOf(Categoria.OTROS_GASTOS, Categoria.OTROS_INGRESOS), todos.map { it.categoria })
        assertEquals(listOf(Motivo.SinRegla, Motivo.SinRegla), todos.map { motivo(it, todos) })
    }

    @Test
    fun elTraspasoDiceCualEsLaOtraPata() {
        val todos = categorizar(
            listOf(
                mov("s", IBERCAJA, "2026-10-01", -85_000, "TRASPASO A CUENTA"),
                mov("e", TR_P1, "2026-10-02", 85_000),
                mov("x", TR_P2, "2026-10-02", 20_000),
            ),
        )
        val salida = motivo(todos[0], todos) as Motivo.Traspaso
        assertEquals(TR_P1.id, salida.otra?.cuentaId)
        assertEquals("e", salida.otra?.id)
        val entrada = motivo(todos[1], todos) as Motivo.Traspaso
        assertEquals(IBERCAJA.id, entrada.otra?.cuentaId)
        // Si la otra pata no está entre los movimientos (se dio de baja), el motivo sigue siendo el traspaso.
        assertNull((motivo(todos[0], listOf(todos[0])) as Motivo.Traspaso).otra)
    }

    @Test
    fun laInversionDiceQuePlanLeToca() {
        // 2026-09-07 y 2026-09-14 son lunes; el plan es de 50 € los lunes.
        val delPlan = plan("plan-1", Persona.P1, 5_000)
        val todos = categorizar(
            listOf(
                mov("a", TR_P1, "2026-09-07", -5_000),
                mov("b", TR_P1, "2026-09-14", -5_000),
                // Otra salida igual la misma semana: la ejecución ya tiene la suya, así que es un gasto.
                mov("c", TR_P1, "2026-09-15", -5_000),
                mov("t", IBERCAJA, "2026-09-16", -10_000, "SAVINGS PLAN BROKER"),
            ),
            planes = listOf(delPlan),
        )
        assertEquals(Motivo.PorPlan(delPlan), motivo(todos[0], todos, listOf(delPlan)))
        assertEquals(Motivo.PorPlan(delPlan), motivo(todos[1], todos, listOf(delPlan)))
        assertEquals(Categoria.OTROS_GASTOS, todos[2].categoria)
        assertEquals(Motivo.SinRegla, motivo(todos[2], todos, listOf(delPlan)))
        assertEquals(Motivo.PorTextoDeInversion, motivo(todos[3], todos, listOf(delPlan)))
        assertEquals(delPlan, Categorizador.planDe(todos[0], todos, CUENTAS, listOf(delPlan)))
        assertNull(Categorizador.planDe(todos[2], todos, CUENTAS, listOf(delPlan)))
        assertNull(Categorizador.planDe(todos[3], todos, CUENTAS, listOf(delPlan)))
    }

    @Test
    fun enUnaCuentaSoloParaInvertirLaInversionSinPlanDiceQueEsPorLaCuenta() {
        val delPlan = plan("plan-1", Persona.P1, 5_000)
        val todos = Categorizador.aplicar(
            listOf(mov("a", TR_P1, "2026-09-07", -5_000), mov("c", TR_P1, "2026-09-09", -7_777)),
            Datos.CUENTAS_DE_INVERSION, listOf(delPlan), reglas,
        )
        fun motivo(m: Movimiento) = Motivos.de(m, todos, Datos.CUENTAS_DE_INVERSION, listOf(delPlan), reglas)
        assertEquals(Motivo.PorPlan(delPlan), motivo(todos[0]))
        assertEquals(Categoria.INVERSION, todos[1].categoria)
        assertEquals(Motivo.PorCuentaDeInversion, motivo(todos[1]))
        // Si la cuenta deja de ser solo para invertir y aún no se ha recalculado, no se inventa el motivo.
        assertEquals(Motivo.Automatica, Motivos.de(todos[1], todos, CUENTAS, listOf(delPlan), reglas))
    }

    @Test
    fun sinClasificarOConReglasQueYaNoEstan() {
        val recien = mov("m", IBERCAJA, "2026-09-10", -1_000, "ALGO")
        assertEquals(Motivo.SinClasificar, motivo(recien, listOf(recien)))
        // Lo clasificó una palabra que ya se borró y aún no se ha recalculado: no se inventa cuál.
        val antiguo = mov("m", IBERCAJA, "2026-09-10", -1_000, "LA ESQUINITA", categoria = Categoria.COMPRAS, origen = OrigenCategoria.REGLA)
        assertEquals(Motivo.Automatica, motivo(antiguo, listOf(antiguo)))
        // Una inversión automática cuyo plan ya no existe.
        val sinPlan = mov("m", TR_P1, "2026-09-07", -5_000, categoria = Categoria.INVERSION, origen = OrigenCategoria.AUTO)
        assertEquals(Motivo.Automatica, motivo(sinPlan, listOf(sinPlan)))
    }

    // ---- Lo que cambiaría una palabra clave nueva ----

    private fun regla(palabra: String, categoria: Categoria, prioridad: Int = 100) =
        ReglaCategoria("propia-${categoria.id}-$palabra", palabra, categoria, prioridad)

    @Test
    fun cuentaLosMovimientosQueCambiarianDeCategoria() {
        val todos = categorizar(
            listOf(
                mov("a", IBERCAJA, "2026-09-10", -1_200, "ARTESANIA EL TORNO"),
                mov("b", IBERCAJA, "2026-08-10", -900, "COMPRA TARJ. ARTESANIA EL TORNO 0123"),
                mov("c", IBERCAJA, "2026-09-11", -2_000, "ENCUADERNACION CALAMO"),
                // A mano: una regla nueva no lo toca.
                mov("d", IBERCAJA, "2026-09-12", -700, "ARTESANIA EL TORNO", categoria = Categoria.RESTAURANTES, origen = OrigenCategoria.MANUAL),
            ),
        )
        val cambios = ReglaNueva.cambios(todos, CUENTAS, emptyList(), reglas, regla("artesania el torno", Categoria.SUPERMERCADO))
        assertEquals(listOf("a", "b"), cambios.map { it.id })
        assertEquals(listOf(Categoria.SUPERMERCADO, Categoria.SUPERMERCADO), cambios.map { it.categoria })
        assertEquals(listOf(OrigenCategoria.REGLA, OrigenCategoria.REGLA), cambios.map { it.origenCategoria })
    }

    @Test
    fun siGanaOtraPalabraConMasPrioridadNoCambiaNada() {
        // «mercadona» (supermercado) va antes que cualquier palabra de restaurantes.
        val todos = categorizar(listOf(mov("a", IBERCAJA, "2026-09-10", -1_200, "BAR MERCADONA CENTRO")))
        assertEquals(Categoria.SUPERMERCADO, todos.single().categoria)
        val prioridadRestaurantes = reglas.first { it.categoria == Categoria.RESTAURANTES }.prioridad
        val nueva = regla("bar centro", Categoria.RESTAURANTES, prioridadRestaurantes)
        assertEquals(emptyList<Movimiento>(), ReglaNueva.cambios(todos, CUENTAS, emptyList(), reglas, nueva))
    }

    @Test
    fun laPalabraQueContieneAOtraGanaAunqueTengaMenosPrioridad() {
        // «bar mercadona» es más concreta que «mercadona»: gana aunque restaurantes vaya detrás de supermercado.
        val todos = categorizar(listOf(mov("a", IBERCAJA, "2026-09-10", -1_200, "BAR MERCADONA CENTRO")))
        val prioridadRestaurantes = reglas.first { it.categoria == Categoria.RESTAURANTES }.prioridad
        val nueva = regla("bar mercadona", Categoria.RESTAURANTES, prioridadRestaurantes)
        assertEquals(listOf(Categoria.RESTAURANTES), ReglaNueva.cambios(todos, CUENTAS, emptyList(), reglas, nueva).map { it.categoria })
        // Pero una de «dejarlo como está» nunca gana así.
        val dejar = regla("mercadona centro", Categoria.OTROS_GASTOS, prioridad = 0)
        assertEquals(emptyList<Movimiento>(), ReglaNueva.cambios(todos, CUENTAS, emptyList(), reglas, dejar))
    }

    @Test
    fun losTraspasosYLasInversionesNoCambianPorUnaPalabra() {
        val delPlan = plan("plan-1", Persona.P1, 5_000)
        val todos = categorizar(
            listOf(
                mov("s", IBERCAJA, "2026-10-01", -85_000, "ENVIO AHORRO MENSUAL"),
                mov("e", TR_P1, "2026-10-02", 85_000),
                mov("p", TR_P1, "2026-09-07", -5_000),
                mov("o", IBERCAJA, "2026-09-20", -3_000, "ENVIO AHORRO MENSUAL"),
            ),
            planes = listOf(delPlan),
        )
        val cambios = ReglaNueva.cambios(todos, CUENTAS, listOf(delPlan), reglas, regla("envio ahorro", Categoria.SEGUROS))
        assertEquals(listOf("o"), cambios.map { it.id })
    }

    @Test
    fun unaPalabraQueYaEstaEnOtraCategoriaSeCambiaDeSitio() {
        val todos = categorizar(
            listOf(
                mov("a", IBERCAJA, "2026-09-10", -3_000, "ZARA GRAN VIA"),
                mov("b", IBERCAJA, "2026-09-11", -4_000, "IKEA"),
            ),
        )
        assertEquals(listOf(Categoria.ROPA, Categoria.HOGAR), todos.map { it.categoria })
        val nueva = regla("ZARA", Categoria.RESTAURANTES)
        val quedan = ReglaNueva.con(reglas, nueva)
        assertEquals(reglas.size, quedan.size)
        assertEquals(listOf(Categoria.RESTAURANTES), quedan.filter { Texto.normalizar(it.palabra) == "zara" }.map { it.categoria })
        val cambios = ReglaNueva.cambios(todos, CUENTAS, emptyList(), reglas, nueva)
        assertEquals(listOf("a"), cambios.map { it.id })
        assertEquals(Categoria.RESTAURANTES, cambios.single().categoria)
    }

    @Test
    fun dejarUnComercioEnOtrosGastosNoCambiaSuCategoriaPeroSiSuOrigen() {
        val todos = categorizar(listOf(mov("a", IBERCAJA, "2026-09-10", -1_200, "ARTESANIA EL TORNO")))
        val dejar = regla("artesania el torno", Categoria.OTROS_GASTOS, prioridad = 0)
        // No cambia de categoría: no hay nada que contar.
        assertEquals(emptyList<Movimiento>(), ReglaNueva.cambios(todos, CUENTAS, emptyList(), reglas, dejar))
        // Pero pasa a estar clasificado por una regla, y así deja de estar por revisar.
        val despues = categorizar(todos, con = ReglaNueva.con(reglas, dejar)).single()
        assertEquals(Categoria.OTROS_GASTOS, despues.categoria)
        assertEquals(OrigenCategoria.REGLA, despues.origenCategoria)
        // Una palabra con categoría de verdad gana siempre a la de «dejar como está».
        val conOtra = categorizar(todos, con = ReglaNueva.con(ReglaNueva.con(reglas, dejar), regla("artesania", Categoria.SUPERMERCADO))).single()
        assertEquals(Categoria.SUPERMERCADO, conOtra.categoria)
    }
}
