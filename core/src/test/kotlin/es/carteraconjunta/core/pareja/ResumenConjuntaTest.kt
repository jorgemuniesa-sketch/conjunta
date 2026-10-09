package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ResumenConjuntaTest {

    private val casa = cuenta("casa", Titular.CONJUNTA, saldo = 120_000)
    private val deAna = cuenta("de-ana", Titular.P1, saldo = 50_000)
    private val deLuis = cuenta("de-luis", Titular.P2)
    private val cuentas = listOf(casa, deAna, deLuis)
    private val octubre = YearMonth.of(2026, 10)

    @Test
    fun `entra y sale todo lo de la conjunta, en bruto, y queda la diferencia`() {
        val movimientos = listOf(
            mov("nomina", casa, "2026-10-01", 180_000, Categoria.NOMINA),
            mov("traspaso-ana", casa, "2026-10-01", 85_000, Categoria.TRASPASO, parId = "p1"),
            mov("sale-ana", deAna, "2026-10-01", -85_000, Categoria.TRASPASO, parId = "p1"),
            mov("alquiler", casa, "2026-10-03", -89_000, Categoria.HOGAR),
            mov("lidl", casa, "2026-10-04", -7_158, Categoria.SUPERMERCADO),
            mov("devolucion", casa, "2026-10-05", 1_200, Categoria.SUPERMERCADO),
            mov("a-invertir", casa, "2026-10-06", -20_000, Categoria.INVERSION),
            mov("sin-categoria", casa, "2026-10-07", -500, null),
            // De las cuentas de cada uno no cuenta nada, ni siquiera aquí.
            mov("cafe-luis", deLuis, "2026-10-02", -250, Categoria.RESTAURANTES),
        )

        val mes = ResumenConjunta.calcular(movimientos, cuentas, octubre).de(Periodo.ESTE_MES)

        assertEquals(Dinero(180_000 + 85_000 + 1_200), mes.entra)
        assertEquals(Dinero(89_000 + 7_158 + 20_000 + 500), mes.sale)
        assertEquals(Dinero(266_200 - 116_658), mes.queda)
        // Ningún movimiento de la conjunta se pierde, y ninguno de fuera entra.
        assertEquals(
            listOf("sin-categoria", "a-invertir", "devolucion", "lidl", "alquiler", "nomina", "traspaso-ana"),
            mes.movimientos.map { it.id },
        )
        assertEquals(
            mapOf(Categoria.NOMINA to Dinero(180_000), Categoria.TRASPASO to Dinero(85_000), Categoria.SUPERMERCADO to Dinero(1_200)),
            mes.entradasPorCategoria,
        )
        assertEquals(listOf(Categoria.NOMINA, Categoria.TRASPASO, Categoria.SUPERMERCADO), mes.entradasPorCategoria.keys.toList())
        assertEquals(
            listOf(
                Categoria.HOGAR to Dinero(89_000),
                Categoria.INVERSION to Dinero(20_000),
                Categoria.SUPERMERCADO to Dinero(7_158),
                Categoria.OTROS_GASTOS to Dinero(500),
            ),
            mes.salidasPorCategoria.toList(),
        )
        // Las partes suman lo de arriba, al céntimo.
        assertEquals(mes.entra.centimos, mes.entradasPorCategoria.values.sumOf { it.centimos })
        assertEquals(mes.sale.centimos, mes.salidasPorCategoria.values.sumOf { it.centimos })
    }

    @Test
    fun `los periodos suman sus meses y el grafico del mes trae los cinco anteriores`() {
        val movimientos = listOf(
            mov("dic", casa, "2025-12-15", 10_000, Categoria.OTROS_INGRESOS),
            mov("ene", casa, "2026-01-10", -3_000, Categoria.SUPERMERCADO),
            mov("may", casa, "2026-05-10", 4_000, Categoria.BIZUM),
            mov("oct", casa, "2026-10-01", -1_000, Categoria.COMPRAS),
            // Fuera de la ventana: de hace más de doce meses.
            mov("viejo", casa, "2025-10-31", 99_999, Categoria.OTROS_INGRESOS),
        )

        val resumen = ResumenConjunta.calcular(movimientos, cuentas, octubre)

        with(resumen.de(Periodo.ESTE_ANO)) {
            assertEquals(Dinero(4_000), entra)
            assertEquals(Dinero(4_000), sale)
            assertEquals(Dinero.CERO, queda)
            assertEquals(10, meses.size)
        }
        with(resumen.de(Periodo.DOCE_MESES)) {
            assertEquals(YearMonth.of(2025, 11), meses.first())
            assertEquals(Dinero(14_000), entra)
            assertEquals(listOf("oct", "may", "ene", "dic"), this.movimientos.map { it.id })
        }
        val grafico = resumen.grafico(Periodo.ESTE_MES)
        assertEquals((5L downTo 0L).map { octubre.minusMonths(it) }, grafico.map { it.mes })
        assertEquals(Dinero(4_000), grafico.single { it.mes == YearMonth.of(2026, 5) }.entra)
        assertEquals(Dinero(1_000), grafico.last().sale)
    }

    @Test
    fun `el saldo es la suma de los leidos de las cuentas conjuntas`() {
        val otra = cuenta("casa-2", Titular.CONJUNTA, saldo = 30_000)
        val sinSaldo = cuenta("casa-3", Titular.CONJUNTA)
        assertEquals(Dinero(150_000), ResumenConjunta.calcular(emptyList(), cuentas + otra + sinSaldo, octubre).saldo)
        assertNull(ResumenConjunta.calcular(emptyList(), listOf(cuenta("x", Titular.CONJUNTA), deAna), octubre).saldo)
    }

    @Test
    fun `un traspaso entre dos cuentas conjuntas sale de una y entra en la otra`() {
        val otra = cuenta("casa-2", Titular.CONJUNTA)
        val movimientos = listOf(
            mov("sale", casa, "2026-10-02", -5_000, Categoria.TRASPASO, parId = "x"),
            mov("entra", otra, "2026-10-02", 5_000, Categoria.TRASPASO, parId = "x"),
        )
        val mes = ResumenConjunta.calcular(movimientos, cuentas + otra, octubre).de(Periodo.ESTE_MES)
        assertEquals(Dinero(5_000), mes.entra)
        assertEquals(Dinero(5_000), mes.sale)
        assertEquals(Dinero.CERO, mes.queda)
        assertEquals(2, mes.movimientos.size)
    }

    @Test
    fun `sin cuenta conjunta no hay nada que contar`() {
        val resumen = ResumenConjunta.calcular(listOf(mov("a", deAna, "2026-10-01", 1_000, null)), listOf(deAna, deLuis), octubre)
        assertFalse(resumen.hayConjunta)
        assertFalse(resumen.hayMovimiento)
        assertEquals(Dinero.CERO, resumen.de(Periodo.ESTE_MES).entra)
    }

    @Test
    fun `con algo en el ano hay movimiento aunque el mes este vacio`() {
        val resumen = ResumenConjunta.calcular(listOf(mov("a", casa, "2026-02-01", 1_000, null)), cuentas, octubre)
        assertTrue(resumen.hayMovimiento)
        assertFalse(resumen.de(Periodo.ESTE_MES).conMovimiento)
        assertEquals(mapOf(Categoria.OTROS_INGRESOS to Dinero(1_000)), resumen.de(Periodo.ESTE_ANO).entradasPorCategoria)
    }

    private fun cuenta(id: String, titular: Titular, saldo: Long? = null) = Cuenta(
        id = id, banco = "Banco Inventado", pais = "ES", nombre = "Cuenta $id", ibanUltimos4 = "0000", moneda = "EUR",
        titular = titular, conectadaPor = if (titular == Titular.P2) Persona.P2 else Persona.P1, alias = null,
        saldo = saldo?.let(::Dinero), fechaSaldo = saldo?.let { LocalDate.of(2026, 10, 8) }, permisoHasta = null,
        estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "hash-$id",
    )

    private fun mov(id: String, cuenta: Cuenta, fecha: String, centimos: Long, categoria: Categoria?, parId: String? = null) = Movimiento(
        cuentaId = cuenta.id, id = id, fecha = LocalDate.parse(fecha), importe = Dinero(centimos), descripcion = id.uppercase(),
        contraparte = null, origen = OrigenMovimiento.BANCO, categoria = categoria,
        origenCategoria = if (parId != null) OrigenCategoria.TRASPASO else OrigenCategoria.AUTO, parId = parId,
    )
}
