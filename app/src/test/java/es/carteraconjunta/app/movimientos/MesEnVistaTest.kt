package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Lo que la lista de Movimientos y la tarjeta «Este mes» calculan fuera del hilo de la pantalla. Sin Android. Datos
 * inventados.
 */
class MesEnVistaTest {

    private val mes = YearMonth.of(2026, 10)

    private fun cuenta(id: String, titular: Titular) = Cuenta(
        id = id, banco = "Banco Inventado", pais = "ES", nombre = "Cuenta $id", ibanUltimos4 = null, moneda = "EUR",
        titular = titular, conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
        estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "hash-$id",
    )

    private fun movimiento(cuenta: String, id: String, fecha: String, centimos: Long, categoria: Categoria?) = Movimiento(
        cuentaId = cuenta, id = id, fecha = LocalDate.parse(fecha), importe = Dinero(centimos), descripcion = "Inventado $id",
        contraparte = null, origen = OrigenMovimiento.BANCO, categoria = categoria,
        origenCategoria = categoria?.let { OrigenCategoria.AUTO }, parId = null,
    )

    private val cuentas = listOf(cuenta("conjunta", Titular.CONJUNTA), cuenta("tr-p1", Titular.P1))

    private val delMes = listOf(
        movimiento("conjunta", "m4", "2026-10-07", -800, null),
        movimiento("tr-p1", "m3", "2026-10-05", -5000, Categoria.INVERSION),
        movimiento("conjunta", "m1", "2026-10-02", -1250, Categoria.SUPERMERCADO),
        movimiento("conjunta", "m2", "2026-10-02", 200_000, Categoria.NOMINA),
    )

    @Test
    fun enElTotalSalenTodosPorDiaDelMasRecienteAlMasAntiguo() {
        val total = calcularMes(delMes, cuentas, Vista.TOTAL, mes)

        assertEquals(mes, total.mes)
        assertEquals(Vista.TOTAL, total.vista)
        assertEquals(4, total.cantidad)
        assertEquals(
            listOf(LocalDate.parse("2026-10-07"), LocalDate.parse("2026-10-05"), LocalDate.parse("2026-10-02")),
            total.porDia.map { it.first },
        )
        assertEquals(listOf("m1", "m2"), total.porDia.last().second.map { it.id })
        assertEquals(setOf("conjunta", "tr-p1"), total.cuentasPorId.keys)
        // Las cifras son las de Totales: la inversión no es gasto.
        assertEquals(Totales.delMes(delMes, cuentas, Vista.TOTAL, mes), total.totales)
        assertEquals(Dinero(200_000), total.totales.ingresos)
        assertEquals(Dinero(2050), total.totales.gastos)
        assertEquals(Dinero(5000), total.totales.invertido)
    }

    @Test
    fun enCadaVistaSoloSalenLosMovimientosDeSusCuentas() {
        val p1 = calcularMes(delMes, cuentas, Vista.P1, mes)
        assertEquals(1, p1.cantidad)
        assertEquals(listOf("m3"), p1.porDia.single().second.map { it.id })
        assertEquals(Dinero.CERO, p1.totales.gastos)
        assertEquals(Dinero(5000), p1.totales.invertido)

        val conjunta = calcularMes(delMes, cuentas, Vista.CONJUNTA, mes)
        assertEquals(3, conjunta.cantidad)
        assertEquals(Dinero(2050), conjunta.totales.gastos)

        // Una vista sin movimientos queda vacía de verdad: cero movimientos y ningún día.
        val p2 = calcularMes(delMes, cuentas, Vista.P2, mes)
        assertEquals(0, p2.cantidad)
        assertTrue(p2.porDia.isEmpty())
        assertEquals(Dinero.CERO, p2.totales.ingresos)
    }

    @Test
    fun lasCifrasDelMesSalenParaLasCuatroVistasALaVez() {
        val porVista = totalesPorVista(delMes, cuentas, mes)

        assertEquals(Vista.entries.toSet(), porVista.keys)
        Vista.entries.forEach { vista ->
            assertEquals(Totales.delMes(delMes, cuentas, vista, mes), porVista[vista])
        }
        assertEquals(Dinero(2050), porVista.getValue(Vista.CONJUNTA).gastos)
        assertEquals(Dinero(5000), porVista.getValue(Vista.P1).invertido)
    }
}
