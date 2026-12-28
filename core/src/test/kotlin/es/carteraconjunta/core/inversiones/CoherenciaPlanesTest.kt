package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Random

/**
 * Las categorías y las compras tienen que contar lo mismo: una salida sin texto que es inversión por un plan tiene
 * siempre la compra de ese plan, y los planes que se proponen no cambian eso. Datos inventados.
 */
class CoherenciaPlanesTest {

    /** Lo que hace la app tras cada cambio: categorizar y deducir las compras de las dos personas. */
    private class Estado(val movimientos: List<Movimiento>, val compras: List<Compra>)

    private fun calcular(
        movimientos: List<Movimiento>,
        planes: List<Plan>,
        partida: List<Participaciones> = emptyList(),
        aMano: List<Compra> = emptyList(),
        cuentas: List<Cuenta> = CUENTAS,
    ): Estado {
        val categorizados = Categorizador.aplicar(movimientos, cuentas, planes, ReglasIniciales.reglas)
        val compras = Persona.entries.flatMap {
            ComprasAutomaticas.deducir(it, cuentas, categorizados, partida, planes, HistoricoPrecios.VACIO, aMano)
        }
        return Estado(categorizados, compras)
    }

    private fun proponer(estado: Estado, planes: List<Plan>) =
        Persona.entries.flatMap { DeteccionPlanes.proponer(it, CUENTAS, estado.movimientos, estado.compras, planes) }

    private fun sinTexto(m: Movimiento) = m.descripcion.isBlank() && m.contraparte.isNullOrBlank()

    /**
     * Toda salida sin texto que es inversión automática y posterior al punto de partida tiene compra, y con plan
     * (o con el ETF que alguien le puso a mano). Devuelve cuántas ha comprobado.
     */
    private fun comprobarCoherencia(estado: Estado, partida: List<Participaciones>, planes: List<Plan>): Int {
        var comprobadas = 0
        for (persona in Persona.entries) {
            val ids = ComprasAutomaticas.cuentasTradeRepublic(persona, CUENTAS).map { it.id }.toSet()
            val asOf = ComprasAutomaticas.puntoDePartida(persona, null, partida)
            val suyas = estado.compras.filter { it.persona == persona }.associateBy { it.movimientoId }
            val inversiones = estado.movimientos.filter { it.cuentaId in ids && it.categoria == Categoria.INVERSION && it.importe.esNegativo }
            // Lo que Trade Republic ejecutó hasta el día de la partida ya va en ella, aunque el banco lo apunte después.
            val ejecuciones = ComprasAutomaticas.repartir(inversiones, planes.filter { it.persona == persona }) { it.id }
            estado.movimientos
                .filter { it.cuentaId in ids && it.categoria == Categoria.INVERSION && it.origenCategoria == OrigenCategoria.AUTO }
                .filter { sinTexto(it) && (asOf == null || ComprasAutomaticas.diaDeCompra(ejecuciones[it.id], it.fecha).isAfter(asOf)) }
                .forEach { m ->
                    val compra = suyas[m.id]
                    assertNotNull("La inversión ${m.id} del ${m.fecha} no tiene compra", compra)
                    assertTrue(
                        "La inversión ${m.id} del ${m.fecha} se queda sin plan",
                        compra!!.planId != null || compra.asignadaPor == AsignacionCompra.MANUAL,
                    )
                    comprobadas++
                }
            // Y al revés: toda compra sale de una salida de inversión de la persona.
            suyas.values.forEach { c ->
                assertTrue(estado.movimientos.any { it.cuentaId in ids && it.id == c.movimientoId && it.categoria == Categoria.INVERSION })
            }
        }
        return comprobadas
    }

    private fun nuevo(id: String, fecha: String, importe: String, cuenta: String = "tr-p1", descripcion: String = "") =
        mov(id, fecha, importe, cuenta, categoria = null, descripcion = descripcion, origenCategoria = null)

    private fun aMano(id: String, fecha: String, importe: String, categoria: Categoria) =
        mov(id, fecha, importe, categoria = categoria, origenCategoria = OrigenCategoria.MANUAL)

    // Ocho semanas desde el lunes 5 de enero de 2026. El punto de partida de p1 es el domingo 11.
    private val planes = listOf(
        plan("world", WORLD, "50.00", 1, inicio = "2025-12-01"),
        plan("sp", SP500, "50.00", 1, inicio = "2026-01-12"),
        plan("variable", WORLD, "30.00", Plan.CUALQUIER_DIA, inicio = "2026-01-01"),
        plan("viejo", SP500, "25.00", 3, inicio = "2025-12-03", fin = "2026-01-28"),
        plan("de-p2", WORLD, "50.00", 1, inicio = "2025-12-01", persona = Persona.P2),
    )
    private val partida = listOf(partida(WORLD, "10", "90", "2026-01-11"))

    private val movimientos = listOf(
        // Semana 0: antes del punto de partida. El plan «sp» aún no ha empezado.
        nuevo("a0", "2026-01-05", "-50.00"),
        nuevo("v0", "2026-01-06", "-30.00"),
        nuevo("w0", "2026-01-07", "-25.00"),
        // Semana 1: dos planes de 50 € el mismo lunes y un pago con tarjeta del mismo importe el martes.
        nuevo("a1", "2026-01-12", "-50.00"),
        nuevo("b1", "2026-01-12", "-50.00"),
        nuevo("t1", "2026-01-13", "-50.00"),
        nuevo("w1", "2026-01-14", "-25.00"),
        nuevo("v1", "2026-01-15", "-30.00"),
        // Semana 2: las del lunes llegan el martes, la del miércoles el jueves, y una segunda salida de 30 €.
        nuevo("v2", "2026-01-19", "-30.00"),
        nuevo("a2", "2026-01-20", "-50.00"),
        nuevo("b2", "2026-01-20", "-50.00"),
        nuevo("w2", "2026-01-22", "-25.00"),
        nuevo("v2b", "2026-01-23", "-30.00"),
        // Semana 3: el lunes entra el mismo importe en la conjunta, y el viernes hay un traspaso de 50 €.
        nuevo("a3", "2026-01-26", "-50.00"),
        nuevo("b3", "2026-01-26", "-50.00"),
        nuevo("i3", "2026-01-26", "50.00", cuenta = "ibercaja", descripcion = "Ingreso inventado"),
        nuevo("v3", "2026-01-28", "-30.00"),
        nuevo("w3", "2026-01-28", "-25.00"),
        nuevo("tr3", "2026-01-30", "-50.00"),
        nuevo("e3", "2026-01-30", "50.00", cuenta = "ibercaja", descripcion = "Transferencia recibida"),
        // Semana 4: el plan «viejo» ya ha terminado; el sábado, una compra suelta marcada a mano como inversión.
        nuevo("a4", "2026-02-02", "-50.00"),
        nuevo("b4", "2026-02-02", "-50.00"),
        nuevo("w4", "2026-02-04", "-25.00"),
        aMano("m4", "2026-02-07", "-75.00", Categoria.INVERSION),
        nuevo("v4", "2026-02-08", "-30.00"),
        // Semana 5: una de las dos ejecuciones trae texto (del CSV); la salida igual del martes ya no tiene plan libre.
        nuevo("a5", "2026-02-09", "-50.00"),
        nuevo("s5", "2026-02-09", "-50.00", descripcion = "Savings plan execution"),
        nuevo("b5", "2026-02-10", "-50.00"),
        nuevo("v5", "2026-02-11", "-30.00"),
        // Semana 6: a «b6» se le ha puesto otro ETF a mano; el martes, otra salida marcada a mano como inversión.
        nuevo("a6", "2026-02-16", "-50.00"),
        nuevo("b6", "2026-02-16", "-50.00"),
        aMano("h6", "2026-02-17", "-50.00", Categoria.INVERSION),
        nuevo("v6", "2026-02-19", "-30.00"),
        // Semana 7: tres salidas iguales el lunes para dos planes.
        nuevo("a7", "2026-02-23", "-50.00"),
        nuevo("b7", "2026-02-23", "-50.00"),
        nuevo("c7", "2026-02-23", "-50.00"),
        nuevo("v7", "2026-02-24", "-30.00"),
        // La cuenta conjunta.
        nuevo("n1", "2026-01-28", "2000.00", cuenta = "ibercaja", descripcion = "NOMINA EMPRESA INVENTADA"),
        nuevo("s1", "2026-02-03", "-45.50", cuenta = "ibercaja", descripcion = "MERCADONA VALENCIA"),
    ) +
        // p2 invierte lo mismo los mismos lunes: los identificadores se repiten, porque solo son únicos en su cuenta.
        (0..7).map { nuevo("a$it", d("2026-01-05").plusWeeks(it.toLong()).toString(), "-50.00", cuenta = "tr-p2") }

    private val asignadaAMano = listOf(compra("b6", "2026-02-16", "50.00", WORLD, null, asignadaPor = AsignacionCompra.MANUAL))

    private fun categoriasDeP1(estado: Estado) = estado.movimientos.filter { it.cuentaId == "tr-p1" }.associate { it.id to it.categoria }

    @Test
    fun cadaSalidaDeInversionDeUnPlanTieneLaCompraDeEsePlan() {
        val estado = calcular(movimientos, planes, partida, asignadaAMano)

        val categorias = categoriasDeP1(estado)
        val gastos = setOf("t1", "v2b", "w4", "b5", "c7")
        assertEquals(gastos, categorias.filterValues { it == Categoria.OTROS_GASTOS }.keys)
        assertEquals(setOf("tr3"), categorias.filterValues { it == Categoria.TRASPASO }.keys)
        assertEquals(categorias.keys - gastos - "tr3", categorias.filterValues { it == Categoria.INVERSION }.keys)
        // El traspaso se empareja con su entrada, y la entrada del lunes no se lleva la ejecución de un plan.
        val conjunta = estado.movimientos.filter { it.cuentaId == "ibercaja" }.associate { it.id to it.categoria }
        assertEquals(Categoria.TRASPASO, conjunta["e3"])
        assertEquals(Categoria.OTROS_INGRESOS, conjunta["i3"])
        assertEquals(Categoria.NOMINA, conjunta["n1"])
        assertEquals(Categoria.SUPERMERCADO, conjunta["s1"])

        // 26 salidas sin texto de p1 son inversión por un plan; las 3 de la semana 0 quedan antes del punto de partida.
        assertEquals(23 + 8, comprobarCoherencia(estado, partida, planes))

        val deP1 = estado.compras.filter { it.persona == Persona.P1 }.associateBy { it.movimientoId }
        assertEquals(26, deP1.size)
        assertTrue(listOf("a0", "v0", "w0").none { it in deP1 })
        assertEquals("world", deP1.getValue("a1").planId)
        assertEquals("sp", deP1.getValue("b1").planId)
        assertEquals(listOf("world", "sp"), listOf(deP1.getValue("a2").planId, deP1.getValue("b2").planId))
        assertEquals("viejo", deP1.getValue("w2").planId)
        assertEquals("viejo", deP1.getValue("w3").planId)
        assertEquals(List(7) { "variable" }, (1..7).map { deP1.getValue("v$it").planId })
        // La que dice en su texto que es de un plan elige primero: la otra del lunes 9 se lleva la segunda ejecución.
        assertEquals(listOf("sp", "world"), listOf(deP1.getValue("a5").planId, deP1.getValue("s5").planId))
        // La compra suelta marcada a mano queda sin asignar; la que tiene otro ETF puesto a mano lo conserva, y su
        // ejecución del plan pasa a la otra salida marcada a mano esa semana.
        assertNull(deP1.getValue("m4").planId)
        assertNull(deP1.getValue("m4").isin)
        assertEquals(AsignacionCompra.MANUAL, deP1.getValue("b6").asignadaPor)
        assertEquals(WORLD, deP1.getValue("b6").isin)
        assertEquals("sp", deP1.getValue("h6").planId)

        // p2: las ocho, con su plan, aunque sus movimientos se llamen como los de p1.
        val deP2 = estado.compras.filter { it.persona == Persona.P2 }
        assertEquals(8, deP2.size)
        assertTrue(deP2.all { it.planId == "de-p2" })

        // Nada que proponer: las ejecuciones anteriores al punto de partida ya son de sus planes.
        assertTrue(proponer(estado, planes).isEmpty())
    }

    @Test
    fun enCuentasSoloParaInvertirLoQueNoEsDeUnPlanEsUnaCompraSinAsignarYLosPlanesSeDetectanIgual() {
        // Las mismas ocho semanas, más un plan de 20 € los jueves que nadie ha dado de alta, en cuentas de Trade
        // Republic con las que no se paga nada, que es como vienen de fábrica.
        val jueves = (2..6).map { nuevo("d$it", d("2026-01-08").plusWeeks(it.toLong()).toString(), "-20.00") }
        val conTarjeta = calcular(movimientos + jueves, planes, partida, asignadaAMano)
        val estado = calcular(movimientos + jueves, planes, partida, asignadaAMano, Datos.CUENTAS_DE_INVERSION)

        // El reparto entre los planes no cambia: cada ejecución se lleva la misma salida.
        fun conPlan(e: Estado) = e.compras.filter { it.planId != null }.associate { (it.persona to it.movimientoId) to it.planId }
        assertEquals(conPlan(conTarjeta), conPlan(estado))

        // Lo que en una cuenta con tarjeta era un gasto sin texto, aquí es inversión.
        val antes = categoriasDeP1(conTarjeta)
        val ahora = categoriasDeP1(estado)
        val sinTexto = estado.movimientos.filter { it.cuentaId == "tr-p1" && sinTexto(it) }.map { it.id }.toSet()
        val eranGasto = antes.filterValues { it == Categoria.OTROS_GASTOS }.keys
        assertTrue(eranGasto.any { it in sinTexto })
        for (id in eranGasto) {
            assertEquals(id, if (id in sinTexto) Categoria.INVERSION else Categoria.OTROS_GASTOS, ahora[id])
        }
        assertEquals(antes - eranGasto, ahora - eranGasto)

        // Y cada una de esas tiene su compra, sin plan y sin ETF: cuenta a coste hasta que alguien le elige el ETF.
        val deP1 = estado.compras.filter { it.persona == Persona.P1 }.associateBy { it.movimientoId }
        for (id in eranGasto.filter { it in sinTexto }) {
            val compra = deP1.getValue(id)
            assertNull(id, compra.planId)
            assertNull(id, compra.isin)
        }
        assertTrue(jueves.all { it.id in deP1 })

        // El plan de los jueves se propone igual, y al aceptarlo sus cinco salidas pasan a ser suyas.
        val propuesto = proponer(estado, planes).single()
        assertEquals("detectado-p1-2000-4-2026-01-22-1", propuesto.id)
        val despues = calcular(estado.movimientos, planes + propuesto, partida, asignadaAMano, Datos.CUENTAS_DE_INVERSION)
        assertEquals(jueves.map { it.id }.toSet(), despues.compras.filter { it.planId == propuesto.id }.map { it.movimientoId }.toSet())
        assertTrue(proponer(despues, planes + propuesto).isEmpty())
    }

    @Test
    fun repetirloODesordenarloDaLoMismo() {
        val estado = calcular(movimientos, planes, partida, asignadaAMano)
        val otraVez = calcular(estado.movimientos, planes, partida, estado.compras + asignadaAMano)
        assertEquals(estado.movimientos, otraVez.movimientos)
        assertEquals(estado.compras, otraVez.compras)

        val desordenado = calcular(movimientos.shuffled(Random(7)), planes.reversed(), partida, asignadaAMano)
        assertEquals(estado.movimientos.toSet(), desordenado.movimientos.toSet())
        assertEquals(estado.compras.toSet(), desordenado.compras.toSet())
    }

    @Test
    fun unPlanDetectadoPasaSusSalidasAInversionConSuCompraYNoSeVuelveAProponer() {
        // Un plan de 20 € los jueves que nadie ha dado de alta: cinco semanas seguidas.
        val jueves = (2..6).map { nuevo("d$it", d("2026-01-08").plusWeeks(it.toLong()).toString(), "-20.00") }
        val antes = calcular(movimientos + jueves, planes, partida, asignadaAMano)
        assertTrue(categoriasDeP1(antes).filterKeys { it.startsWith("d") }.values.all { it == Categoria.OTROS_GASTOS })

        val propuesto = proponer(antes, planes).single()
        assertEquals("detectado-p1-2000-4-2026-01-22-1", propuesto.id)
        assertNull(propuesto.fin)

        val conPlan = planes + propuesto
        val despues = calcular(antes.movimientos, conPlan, partida, asignadaAMano)
        assertEquals(23 + 8 + 5, comprobarCoherencia(despues, partida, conPlan))
        val suyas = despues.compras.filter { it.planId == propuesto.id }
        assertEquals(jueves.map { it.id }, suyas.map { it.movimientoId })
        assertTrue(suyas.all { it.isin == null })
        // Las compras de los planes que ya había no cambian.
        assertEquals(antes.compras.toSet(), (despues.compras - suyas.toSet()).toSet())
        assertTrue(proponer(despues, conPlan).isEmpty())
    }

    // ---- Datos al azar, siempre los mismos (semilla fija) ----

    private val importes = listOf(2_000L, 3_000L, 5_000L)
    private val lunes0: LocalDate = d("2026-01-05")

    private fun movimiento(
        cuenta: String,
        id: String,
        fecha: LocalDate,
        centimos: Long,
        texto: String = "",
        categoria: Categoria? = null,
    ) = Movimiento(
        cuenta, id, fecha, Dinero(centimos), texto, null, OrigenMovimiento.BANCO, categoria,
        categoria?.let { OrigenCategoria.MANUAL }, null,
    )

    private fun planesAlAzar(azar: Random): List<Plan> = (0 until 1 + azar.nextInt(5)).map { i ->
        val inicio = lunes0.plusDays(azar.nextInt(36) - 15L)
        Plan(
            id = "plan-${azar.nextInt(50)}-$i",
            persona = if (azar.nextInt(5) == 0) Persona.P2 else Persona.P1,
            isin = if (azar.nextInt(4) == 0) null else WORLD,
            importe = Dinero(importes[azar.nextInt(importes.size)]),
            diaSemana = azar.nextInt(6),
            inicio = inicio,
            fin = if (azar.nextInt(3) == 0) inicio.plusDays(azar.nextInt(30).toLong()) else null,
            origen = OrigenPlan.MANUAL,
        )
    }

    private fun movimientosAlAzar(azar: Random): List<Movimiento> {
        val lista = ArrayList<Movimiento>()
        var n = 0
        for (semana in 0 until 7) {
            repeat(azar.nextInt(6)) {
                val fecha = lunes0.plusWeeks(semana.toLong()).plusDays(azar.nextInt(7).toLong())
                val centimos = -importes[azar.nextInt(importes.size)]
                val id = "m${azar.nextInt(90)}-${n++}"
                val cuenta = if (azar.nextInt(6) == 0) "tr-p2" else "tr-p1"
                lista += when (azar.nextInt(12)) {
                    0 -> movimiento(cuenta, id, fecha, centimos, texto = "Savings plan inventado")
                    1 -> movimiento(cuenta, id, fecha, centimos, texto = "Bar Inventado")
                    2 -> movimiento(cuenta, id, fecha, centimos, categoria = Categoria.INVERSION)
                    3 -> movimiento(cuenta, id, fecha, centimos, categoria = Categoria.COMPRAS)
                    else -> movimiento(cuenta, id, fecha, centimos)
                }
            }
            // Entradas en la conjunta que pueden emparejarse como traspaso.
            repeat(azar.nextInt(2)) {
                val fecha = lunes0.plusWeeks(semana.toLong()).plusDays(azar.nextInt(7).toLong())
                lista += movimiento("ibercaja", "e${n++}", fecha, importes[azar.nextInt(importes.size)], texto = "Transferencia")
            }
        }
        return lista
    }

    @Test
    fun conDatosAlAzarNingunaInversionDeUnPlanSeQuedaSinSuCompra() {
        var comprobadas = 0
        var propuestos = 0
        for (semilla in 1L..400L) {
            val azar = Random(semilla)
            var planes = planesAlAzar(azar)
            val movimientos = movimientosAlAzar(azar)
            val partida = if (azar.nextBoolean()) emptyList() else listOf(partida(WORLD, "1", "90", lunes0.plusDays(azar.nextInt(25).toLong()).toString()))
            val salidasP1 = movimientos.filter { it.cuentaId == "tr-p1" }
            val aMano = (0 until azar.nextInt(3)).filter { salidasP1.isNotEmpty() }.map {
                val m = salidasP1[azar.nextInt(salidasP1.size)]
                Compra(m.id, Persona.P1, SP500, null, m.fecha, -m.importe, null, null, null, AsignacionCompra.MANUAL)
            }.distinctBy { it.movimientoId }

            var estado = calcular(movimientos, planes, partida, aMano)
            // Como la app: si se propone un plan, se da de alta sin ETF, se recategoriza y se vuelve a deducir.
            repeat(3) {
                comprobadas += comprobarCoherencia(estado, partida, planes)
                val repetido = calcular(estado.movimientos, planes, partida, aMano)
                assertEquals("semilla $semilla", estado.movimientos, repetido.movimientos)
                assertEquals("semilla $semilla", estado.compras, repetido.compras)
                val desordenado = calcular(movimientos.shuffled(azar), planes.shuffled(azar), partida, aMano)
                assertEquals("semilla $semilla", estado.movimientos.toSet(), desordenado.movimientos.toSet())
                assertEquals("semilla $semilla", estado.compras.toSet(), desordenado.compras.toSet())

                val nuevos = proponer(estado, planes).filter { n -> planes.none { it.id == n.id } }
                // Un plan propuesto nunca pisa a otro de su importe que empieza después.
                nuevos.forEach { n ->
                    val posteriores = planes.filter { it.persona == n.persona && it.importe == n.importe && it.inicio.isAfter(n.inicio) }
                        .filter { !n.diaFijo || !it.diaFijo || it.diaSemana == n.diaSemana }
                    assertTrue("semilla $semilla", posteriores.all { n.fin != null && n.fin!!.isBefore(it.inicio) })
                }
                propuestos += nuevos.size
                planes = planes + nuevos
                estado = calcular(estado.movimientos, planes, partida, aMano)
            }
            comprobarCoherencia(estado, partida, planes)
        }
        // La prueba no vale si los datos al azar no llegan a ejercitar nada.
        assertTrue("Solo $comprobadas inversiones comprobadas", comprobadas > 1_000)
        assertTrue("Solo $propuestos planes propuestos", propuestos > 20)
    }
}
