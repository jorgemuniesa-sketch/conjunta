package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Datos.CUENTAS
import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.GrupoCategoria
import es.carteraconjunta.core.modelo.ReglaCategoria
import es.carteraconjunta.core.modelo.TipoCategoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuestos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/** Las categorías de la versión 3, cuarta tanda: cuáles son, cómo se leen y cómo se ajustan las palabras guardadas. */
class TodasLasCategoriasTest {

    @Test
    fun losIdsDeSiempreNoCambian() {
        val deAntes = listOf(
            "nomina", "intereses", "supermercado", "restaurantes", "transporte", "hogar", "telefono", "suscripciones",
            "compras", "salud", "seguros", "impuestos", "efectivo", "bizum", "inversion", "traspaso", "otros_ingresos",
            "otros_gastos",
        )
        for (id in deAntes) assertEquals(id, Categoria.deId(id)?.id)
        val nuevas = listOf(
            "ocio", "viajes", "coche", "vivienda", "suministros", "ropa", "cuidado_personal", "deporte", "educacion",
            "mascotas", "regalos", "comisiones", "ayudas", "ventas",
        )
        for (id in nuevas) assertEquals(id, Categoria.deId(id)?.id)
        assertEquals(deAntes.size + nuevas.size, Categoria.entries.size)
        assertEquals(Categoria.entries.size, Categoria.entries.map { it.id }.toSet().size)
        assertEquals("Hogar", Categoria.HOGAR.nombre)
        assertEquals("Luz, agua y gas", Categoria.SUMINISTROS.nombre)
    }

    @Test
    fun unIdQueNoSeConoceNoRompeNada() {
        assertNull(Categoria.deId("criptomonedas"))
        assertNull(Categoria.deId(""))
        assertNull(Categoria.deId(null))
        // Con el importe, lo que cuenta Totales para un movimiento sin categoría.
        assertEquals(Categoria.OTROS_GASTOS, Categoria.deId("criptomonedas", -1_000))
        assertEquals(Categoria.OTROS_INGRESOS, Categoria.deId("criptomonedas", 1_000))
        assertEquals(Categoria.OTROS_INGRESOS, Categoria.deId(null, 0))
        assertEquals(Categoria.MASCOTAS, Categoria.deId("mascotas", 1_000))
    }

    @Test
    fun gastosIngresosYLoQueVaAparte() {
        assertEquals(
            listOf(Categoria.NOMINA, Categoria.AYUDAS, Categoria.INTERESES, Categoria.VENTAS, Categoria.OTROS_INGRESOS),
            Categoria.DE_INGRESO,
        )
        assertEquals(setOf(Categoria.INVERSION, Categoria.TRASPASO), Categoria.entries.filter { it.tipo == TipoCategoria.APARTE }.toSet())
        assertEquals(25, Categoria.DE_GASTO.size)
        // El orden de los selectores: primero los gastos, por grupos, luego los ingresos y al final lo que va aparte.
        assertEquals(Categoria.entries.map { it.grupo }, Categoria.entries.map { it.grupo }.sortedBy { it.ordinal })
        assertEquals(GrupoCategoria.APARTE, Categoria.entries.last().grupo)
        // Presupuestos y devoluciones: solo de gastos.
        assertEquals(Categoria.DE_GASTO, Presupuestos.CATEGORIAS_DE_GASTO)
        assertEquals(Categoria.DE_GASTO.toSet(), Devoluciones.DE_GASTO)
    }

    @Test
    fun lasAyudasYLasVentasSonIngresosEnLosTotales() {
        val movimientos = Categorizador.aplicar(
            listOf(
                mov("sepe", IBERCAJA, "2026-10-02", 95_000, "TRANSF. SEPE PRESTACION DESEMPLEO"),
                mov("wallapop", IBERCAJA, "2026-10-03", 4_500, "TRANSF. DE WALLAPOP SL"),
                mov("vet", IBERCAJA, "2026-10-04", -6_000, "COMPRA TARJ. VETERINARIO SAN ANTON"),
            ),
            CUENTAS, emptyList(), ReglasIniciales.reglas,
        )
        val t = Totales.delMes(movimientos, CUENTAS, Vista.CONJUNTA, YearMonth.parse("2026-10"))
        assertEquals(Dinero(99_500), t.ingresos)
        assertEquals(mapOf(Categoria.AYUDAS to Dinero(95_000), Categoria.VENTAS to Dinero(4_500)), t.ingresosPorCategoria)
        assertEquals(mapOf(Categoria.MASCOTAS to Dinero(6_000)), t.gastosPorCategoria)
        // Una venta no es la devolución de nada.
        assertFalse(movimientos.any { Devoluciones.esDevolucion(it) })
    }

    @Test
    fun ningunaPalabraEstaDosVecesEnElMismoSentido() {
        val porPalabra = ReglasIniciales.reglas.groupBy { Texto.normalizar(it.palabra) to it.categoria.esIngreso }
        val repetidas = porPalabra.filterValues { it.size > 1 }.keys
        assertEquals(emptySet<Pair<String, Boolean>>(), repetidas)
        // Las que están en una de ingresos y en otra de gastos: una venta si entra y una compra si sale.
        val enLasDos = ReglasIniciales.reglas.groupBy { Texto.normalizar(it.palabra) }.filterValues { it.size > 1 }.keys
        assertEquals(setOf("wallapop", "vinted", "ebay", "seguridad social"), enLasDos)
    }

    @Test
    fun laPrioridadDeCadaCategoriaEsLaDeSuBloque() {
        for (regla in ReglasIniciales.reglas) assertEquals(regla.palabra, ReglasIniciales.prioridadDe(regla.categoria), regla.prioridad)
        assertEquals(Categorizador.PRIORIDAD_MINIMA, ReglasIniciales.prioridadDe(Categoria.OTROS_GASTOS))
        assertEquals(Categorizador.PRIORIDAD_MINIMA, ReglasIniciales.prioridadDe(Categoria.OTROS_INGRESOS))
        assertEquals(ReglasIniciales.PASO, ReglasIniciales.prioridadDe(Categoria.INVERSION))
        assertEquals(ReglasIniciales.PASO, ReglasIniciales.prioridadDe(Categoria.TRASPASO))
        // Lo que dice de qué es el gasto va antes que la cadena que lo cobra; lo general, al final.
        val p = ReglasIniciales::prioridadDe
        assertTrue(p(Categoria.NOMINA) > p(Categoria.SUPERMERCADO))
        assertTrue(p(Categoria.VIAJES) > p(Categoria.SUPERMERCADO))
        assertTrue(p(Categoria.COCHE) > p(Categoria.SUPERMERCADO))
        assertTrue(p(Categoria.RESTAURANTES) > p(Categoria.HOGAR))
        assertTrue(p(Categoria.ROPA) > p(Categoria.COMPRAS))
        assertTrue(p(Categoria.COMPRAS) > p(Categoria.BIZUM))
    }

    // ---- Ajustar las palabras guardadas a la tabla de ahora ----

    private fun fila(id: String, palabra: String, categoria: String, prioridad: Int, actualizadoEn: Long = ReglasIniciales.SIEMBRA, borrado: Boolean = false) =
        ReglasIniciales.Fila(id, palabra, categoria, prioridad, actualizadoEn, borrado)

    @Test
    fun unaPalabraDeFabricaQueCambiaDeCategoriaSeRetira() {
        // «hotel» era de transporte (prioridad 1000) y ahora es de viajes, con otro id.
        val vieja = fila("inicial-transporte-hotel", "hotel", "transporte", 1_000)
        val cambios = ReglasIniciales.ajustar(listOf(vieja))
        assertEquals(listOf(vieja.copy(borrado = true)), cambios)
        // El sello no cambia: un cambio vuestro posterior sigue ganando en la unión.
        assertEquals(ReglasIniciales.SIEMBRA, cambios.single().actualizadoEn)
    }

    @Test
    fun unaPalabraDeFabricaQueSigueEnSuCategoriaCogeSuPrioridad() {
        val mercadona = ReglasIniciales.reglas.first { it.palabra == "mercadona" }
        val guardada = fila(mercadona.id, "mercadona", "supermercado", 1_200)
        assertEquals(listOf(guardada.copy(prioridad = mercadona.prioridad)), ReglasIniciales.ajustar(listOf(guardada)))
        // Ya ajustada, no hay nada que cambiar.
        assertEquals(emptyList<ReglasIniciales.Fila>(), ReglasIniciales.ajustar(listOf(guardada.copy(prioridad = mercadona.prioridad))))
    }

    @Test
    fun lasPalabrasVuestrasSiguenEnSuCategoriaConLaPrioridadDeSuBloque() {
        // Una palabra vuestra de «hogar» (de cuando era hogar y suministros) sigue en hogar.
        val vuestra = fila("propia-hogar-electricidad pepe", "electricidad pepe", "hogar", 900, actualizadoEn = 1_700_000_000_000)
        val cambios = ReglasIniciales.ajustar(listOf(vuestra))
        assertEquals(listOf(vuestra.copy(prioridad = ReglasIniciales.prioridadDe(Categoria.HOGAR))), cambios)
        assertEquals("hogar", cambios.single().categoria)
        // Las de dejar un comercio como está, las borradas y las de una categoría que no se conoce no se tocan.
        val dejar = fila("propia-otros_gastos-artesania", "artesania", "otros_gastos", 0, 5)
        val borrada = fila("inicial-salud-gimnasio", "gimnasio", "salud", 500, 7, borrado = true)
        val futura = fila("propia-cripto-bitpanda", "bitpanda", "cripto", 300, 9)
        assertEquals(emptyList<ReglasIniciales.Fila>(), ReglasIniciales.ajustar(listOf(dejar, borrada, futura)))
    }

    @Test
    fun unaPalabraDeFabricaQueHabiaisVueltoAPonerSeQuedaComoVuestra() {
        // «gimnasio» era de salud; la habíais borrado y vuelto a poner en salud: sigue en salud, ahora como vuestra.
        val revivida = fila("inicial-salud-gimnasio", "gimnasio", "salud", 500, actualizadoEn = 1_700_000_000_000)
        val cambios = ReglasIniciales.ajustar(listOf(revivida)).associateBy { it.id }
        assertTrue(cambios.getValue("inicial-salud-gimnasio").borrado)
        val propia = cambios.getValue("propia-salud-gimnasio")
        assertEquals(fila("propia-salud-gimnasio", "gimnasio", "salud", ReglasIniciales.prioridadDe(Categoria.SALUD), 1_700_000_000_000), propia)
        // Y le gana a la de fábrica de deporte con la misma palabra.
        val reglas = ReglasIniciales.reglas + ReglaCategoria(propia.id, propia.palabra, Categoria.SALUD, propia.prioridad)
        val m = Categorizador.aplicar(listOf(mov("m", IBERCAJA, "2026-10-02", -3_000, "GIMNASIO DELICIAS")), CUENTAS, emptyList(), reglas)
        assertEquals(Categoria.SALUD, m.single().categoria)
        // Si la vuestra ya está, no se duplica.
        val conLaVuestra = ReglasIniciales.ajustar(listOf(revivida, propia))
        assertEquals(listOf(revivida.copy(borrado = true)), conLaVuestra)
    }

    @Test
    fun ajustarDosVecesDaLoMismo() {
        val filas = listOf(
            fila("inicial-transporte-hotel", "hotel", "transporte", 1_000),
            fila("inicial-supermercado-mercadona", "mercadona", "supermercado", 1_200),
            fila("propia-hogar-xyz", "xyz", "hogar", 900, 3),
            fila("inicial-salud-gimnasio", "gimnasio", "salud", 500, 4),
        )
        val cambios = ReglasIniciales.ajustar(filas)
        val despues = (filas.associateBy { it.id } + cambios.associateBy { it.id }).values.toList()
        assertEquals(emptyList<ReglasIniciales.Fila>(), ReglasIniciales.ajustar(despues))
    }
}
