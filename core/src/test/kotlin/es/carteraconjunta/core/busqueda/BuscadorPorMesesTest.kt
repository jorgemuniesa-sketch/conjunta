package es.carteraconjunta.core.busqueda

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.ResumenAnual
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.etiquetas.NotaMovimiento
import es.carteraconjunta.core.etiquetas.TotalesEtiquetas
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * Con varios meses, el buscador suma lo mismo que las demás pantallas: una devolución resta del gasto de su mes y lo que
 * sobra es ingreso (*Totales*), mes a mes. Datos inventados: un hotel de noviembre del que devuelven una parte en
 * diciembre.
 */
class BuscadorPorMesesTest {

    private val hoy = LocalDate.parse("2027-01-04")
    private val casa = Cuenta(
        id = "casa", banco = "Banco Inventado", pais = "ES", nombre = "Cuenta de casa", ibanUltimos4 = null, moneda = "EUR",
        titular = Titular.CONJUNTA, conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
        estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "hash-casa",
    )
    private val cuentas = listOf(casa)

    private fun mov(id: String, fecha: String, centimos: Long, texto: String, categoria: Categoria, par: String? = null) = Movimiento(
        casa.id, id, LocalDate.parse(fecha), Dinero(centimos), texto, null, OrigenMovimiento.BANCO, categoria, null, par,
    )

    private val hotel = mov("hotel", "2026-11-20", -20_000, "HOTEL INVENTADO LISBOA", Categoria.VIAJES)
    private val movs = listOf(
        hotel,
        mov("devuelto", "2026-12-05", 8_000, "DEVOLUCION HOTEL INVENTADO LISBOA", Categoria.VIAJES, Devoluciones.parId(hotel)),
        mov("super", "2026-12-10", -5_000, "SUPER INVENTADO", Categoria.SUPERMERCADO),
    )

    @Test
    fun elAno2026SumaLoMismoEnElBuscadorQueEnElResumenDelAno() {
        val ano = ResumenAnual.calcular(movs, cuentas, Vista.TOTAL, 2026, hoy)
        assertEquals(Dinero(25_000), ano.gastos)
        assertEquals(Dinero(8_000), ano.ingresos)

        val filtro = Filtro(periodo = Periodo.PERSONALIZADO, desde = LocalDate.parse("2026-01-01"), hasta = LocalDate.parse("2026-12-31"))
        val buscado = Buscador.totales(Buscador.filtrar(movs, cuentas, filtro, hoy))
        assertEquals(ano.gastos, buscado.gastos)
        assertEquals(ano.ingresos, buscado.ingresos)
        assertEquals(ano.invertido, buscado.invertido)
        assertEquals(ano.ahorro, buscado.neto)
        assertEquals(3, buscado.cantidad)
    }

    @Test
    fun unaEtiquetaSumaLoMismoEnSuPantallaQueEnElBuscadorQueAbre() {
        val anotaciones = Anotaciones.de(listOf("hotel", "devuelto").map { NotaMovimiento(casa.id, it, "", listOf("viaje-lisboa"), 10) })
        val clave = Etiquetas.clave("viaje-lisboa")
        val etiqueta = TotalesEtiquetas.de(clave, movs, cuentas, Vista.TOTAL, anotaciones)!!
        val buscado = Buscador.totales(
            Buscador.filtrar(movs, cuentas, Filtro(etiquetas = setOf(clave), periodo = Periodo.TODO), hoy, anotaciones),
        )
        // La etiqueta: 200,00 € y +80,00 €.
        assertEquals(etiqueta.gastos, buscado.gastos)
        assertEquals(etiqueta.ingresos, buscado.ingresos)
        assertEquals(etiqueta.neto, buscado.neto)
    }

    @Test
    fun enUnSoloMesNoCambiaNada() {
        val delMes = Buscador.totales(movs.filter { it.fecha.monthValue == 12 })
        assertEquals(Dinero(5_000), delMes.gastos)
        assertEquals(Dinero(8_000), delMes.ingresos)
        assertEquals(TotalesFiltro(Dinero.CERO, Dinero.CERO, Dinero.CERO, 0), Buscador.totales(emptyList()))
    }
}
