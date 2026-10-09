package es.carteraconjunta.core.patrimonio

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Datos inventados: la cuenta de casa (conjunta), la Trade Republic de Ana con sus participaciones de partida y una
 * compra, y la de Luis, aún sin saldo leído.
 */
class PatrimonioTest {

    private val hoy = LocalDate.of(2026, 10, 9)
    private val isin = "IE00INVENTADO1"

    private val casa = cuenta("casa", Titular.CONJUNTA, 100_000, banco = "Ibercaja")
    private val trAna = cuenta("tr-ana", Titular.P1, 30_000)
    private val trLuis = cuenta("tr-luis", Titular.P2, null)

    private val movimientos = listOf(
        mov("c1", casa, "2026-01-05", 50_000, Categoria.NOMINA),
        mov("c2", casa, "2026-09-30", -20_000, Categoria.HOGAR),
        mov("a1", trAna, "2026-02-01", 100_000, Categoria.TRASPASO),
        mov("a2", trAna, "2026-10-05", -10_000, Categoria.INVERSION),
    )
    private val partida = listOf(
        Participaciones(Persona.P1, isin, BigDecimal("5"), BigDecimal("8"), LocalDate.of(2026, 1, 1), OrigenParticipaciones.MANUAL),
    )
    private val compras = listOf(
        Compra("a2", Persona.P1, isin, null, LocalDate.of(2026, 10, 5), Dinero(10_000), BigDecimal("10"), LocalDate.of(2026, 10, 5), BigDecimal("10"), AsignacionCompra.PLAN),
    )
    private val precios = HistoricoPrecios(
        listOf("2025-12-31" to "9", "2026-06-01" to "10", "2026-10-05" to "10", "2026-10-08" to "12").map { (f, p) ->
            Precio(isin, LocalDate.parse(f), BigDecimal(p), FuentePrecio.EODHD)
        },
    )

    private fun datos(cuentas: List<Cuenta> = listOf(casa, trAna, trLuis), movs: List<Movimiento> = movimientos) =
        DatosPatrimonio(cuentas, movs, emptyMap(), partida, compras, emptyList(), precios)

    private fun calcular(vista: Vista, d: DatosPatrimonio = datos()) = Patrimonio.calcular(d, hoy, listOf(vista)).getValue(vista)

    @Test
    fun `hoy es el efectivo de todas las cuentas mas la cartera, como en Inicio`() {
        val total = calcular(Vista.TOTAL)
        // 15 participaciones (5 de partida y 10 compradas) al último cierre, 12 €.
        assertEquals(Dinero(18_000), total.hoy.cartera)
        assertEquals(Dinero(130_000), total.hoy.efectivo)
        assertEquals(Dinero(148_000), total.hoy.total)
        assertTrue(total.hoy.estimado)
        assertEquals(listOf("cuenta:casa", "cuenta:tr-ana", "cuenta:tr-luis", "cartera:p1"), total.partes.map { it.id })
        assertEquals(Dinero.CERO, total.hoy.de(Parte.de(trLuis)))
        // Las partes suman el total, al céntimo.
        assertEquals(total.hoy.total.centimos, total.hoy.porParte.values.sumOf { it.centimos })
    }

    @Test
    fun `un dia anterior rehace los saldos con los movimientos y valora la cartera con los cierres de entonces`() {
        val total = calcular(Vista.TOTAL)
        val haceUnaSemana = total.evolucion.single { it.fecha == LocalDate.of(2026, 10, 2) }
        // La casa aún no había pagado nada después del 30; la Trade Republic de Ana aún no había invertido los 100 €.
        assertEquals(Dinero(100_000), haceUnaSemana.de(Parte.de(casa)))
        assertEquals(Dinero(40_000), haceUnaSemana.de(Parte.de(trAna)))
        // Las 5 de partida al cierre del 1 de junio, 10 €: la compra es posterior.
        assertEquals(Dinero(5_000), haceUnaSemana.cartera)
        assertEquals(Dinero(145_000), haceUnaSemana.total)
        assertFalse(haceUnaSemana.estimado)

        val dosSemanas = total.evolucion.single { it.fecha == LocalDate.of(2026, 9, 25) }
        assertEquals(Dinero(120_000), dosSemanas.de(Parte.de(casa)))
    }

    @Test
    fun `la evolucion empieza el primer dia del que se sabe todo y acaba hoy`() {
        val total = calcular(Vista.TOTAL)
        // La Trade Republic de Ana tiene movimientos desde el 1 de febrero: el primer viernes de después es el 6.
        assertEquals(LocalDate.of(2026, 2, 6), total.desde.fecha)
        assertEquals(hoy, total.evolucion.last().fecha)
        assertEquals(total.hoy, total.evolucion.last())
        assertTrue(total.evolucion.zipWithNext().all { (a, b) -> b.fecha == a.fecha.plusWeeks(1) })
        // El 6 de febrero: la casa con lo de después del 30 de septiembre sin pagar, Ana con sus 1.000 € y 5 a 9 €.
        assertEquals(Dinero(120_000 + 40_000 + 4_500), total.desde.total)
        assertEquals(Dinero(148_000 - 164_500), total.cambio)
        assertTrue(total.conHistoria)
    }

    @Test
    fun `cada vista cuenta solo sus cuentas y su cartera, sin repartir la conjunta`() {
        val conjunta = calcular(Vista.CONJUNTA)
        assertEquals(listOf("cuenta:casa"), conjunta.partes.map { it.id })
        assertEquals(Dinero(100_000), conjunta.hoy.total)
        assertEquals(Dinero.CERO, conjunta.hoy.cartera)
        // La casa tiene movimientos desde el 5 de enero: el primer viernes de después es el 9.
        assertEquals(LocalDate.of(2026, 1, 9), conjunta.desde.fecha)

        val ana = calcular(Vista.P1)
        assertEquals(listOf("cuenta:tr-ana", "cartera:p1"), ana.partes.map { it.id })
        assertEquals(Dinero(30_000 + 18_000), ana.hoy.total)

        val luis = calcular(Vista.P2)
        assertEquals(listOf("cuenta:tr-luis"), luis.partes.map { it.id })
        assertEquals(Dinero.CERO, luis.hoy.total)

        // La suma de las tres vistas es la total, día a día.
        val total = calcular(Vista.TOTAL)
        assertEquals(total.hoy.total, conjunta.hoy.total + ana.hoy.total + luis.hoy.total)
    }

    @Test
    fun `una cuenta con saldo y sin movimientos solo se sabe hoy`() {
        val nueva = cuenta("nueva", Titular.CONJUNTA, 5_000)
        val conjunta = calcular(Vista.CONJUNTA, datos(cuentas = listOf(casa, nueva)))
        assertEquals(listOf(hoy), conjunta.evolucion.map { it.fecha })
        assertFalse(conjunta.conHistoria)
        assertEquals(Dinero(105_000), conjunta.hoy.total)
    }

    @Test
    fun `antes de las participaciones de partida no se sabe la cartera`() {
        val tarde = partida.map { it.copy(aFecha = LocalDate.of(2026, 8, 1)) }
        val d = datos().copy(partida = tarde)
        val ana = Patrimonio.calcular(d, hoy, listOf(Vista.P1)).getValue(Vista.P1)
        assertTrue(ana.desde.fecha >= LocalDate.of(2026, 8, 1))
        assertEquals(LocalDate.of(2026, 8, 7), ana.desde.fecha)
    }

    private fun cuenta(id: String, titular: Titular, saldo: Long?, banco: String = "Trade Republic") = Cuenta(
        id = id, banco = banco, pais = "ES", nombre = "Cuenta $id", ibanUltimos4 = "0000", moneda = "EUR", titular = titular,
        conectadaPor = if (titular == Titular.P2) Persona.P2 else Persona.P1, alias = null, saldo = saldo?.let(::Dinero),
        fechaSaldo = saldo?.let { hoy }, permisoHasta = null, estado = EstadoCuenta.ACTIVA, ultimaLectura = null,
        hashIdentificacion = "hash-$id",
    )

    private fun mov(id: String, cuenta: Cuenta, fecha: String, centimos: Long, categoria: Categoria) = Movimiento(
        cuentaId = cuenta.id, id = id, fecha = LocalDate.parse(fecha), importe = Dinero(centimos), descripcion = id,
        contraparte = null, origen = OrigenMovimiento.BANCO, categoria = categoria, origenCategoria = OrigenCategoria.AUTO, parId = null,
    )
}
