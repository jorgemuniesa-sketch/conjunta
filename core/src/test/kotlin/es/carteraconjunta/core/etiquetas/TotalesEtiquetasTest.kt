package es.carteraconjunta.core.etiquetas

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/**
 * Lo que suma cada etiqueta en cada vista, con las reglas de *Totales*: un viaje con gastos de las tres cuentas, un
 * Bizum de un amigo que paga su parte, un traspaso entre vuestras cuentas, una inversión y una venta. Las cuentas, los
 * comercios y los importes son inventados y las cuentas están hechas a mano.
 */
class TotalesEtiquetasTest {

    private val cuentas = listOf(cuenta("conj", Titular.CONJUNTA), cuenta("p1", Titular.P1), cuenta("p2", Titular.P2))

    private val movimientos = listOf(
        mov("conj", "m1", "2026-07-03", -42_000, "HOTEL ALFAMA LISBOA", null),
        mov("p1", "m2", "2026-07-04", -3_550, "RESTAURANTE O POVO", Categoria.RESTAURANTES),
        mov("p2", "m3", "2026-07-05", -12_000, "VUELOS INVENTADOS", Categoria.TRANSPORTE),
        // Como lo deja el categorizador: un Bizum que entra es una devolución de Bizum, no un ingreso.
        mov("p1", "m4", "2026-07-08", 2_500, "BIZUM DE PABLO CENA", Categoria.BIZUM, parId = Devoluciones.parId(null)),
        mov("p1", "m5", "2026-07-02", -20_000, "TRASPASO A CONJUNTA", Categoria.TRASPASO),
        mov("conj", "m6", "2026-07-02", 20_000, "TRASPASO DE ANA", Categoria.TRASPASO),
        mov("p2", "m7", "2026-07-06", -5_000, "", Categoria.INVERSION),
        mov("p2", "m8", "2026-07-07", 3_000, "", Categoria.INVERSION),
        mov("conj", "m9", "2026-08-15", -6_000, "BAR EL TUBO", Categoria.RESTAURANTES),
        // Un movimiento de una cuenta que ya no está no cuenta en ninguna vista.
        mov("fantasma", "m10", "2026-07-04", -99_999, "CUENTA BORRADA", null),
        mov("conj", "m11", "2026-07-04", -1_234, "SIN ETIQUETA", Categoria.COMPRAS),
    )

    private val anotaciones = Anotaciones.de(
        listOf("m1", "m3", "m4", "m5", "m6", "m7", "m8").map { id ->
            NotaMovimiento(cuentaDe(id), id, "", listOf("viaje-lisboa"), 10)
        } + listOf(
            NotaMovimiento("p1", "m2", "Cena con Pablo", listOf("Viaje-Lisboa", "cenas"), 20),
            NotaMovimiento("conj", "m9", "", listOf("cenas"), 30),
            NotaMovimiento("fantasma", "m10", "", listOf("viaje-lisboa", "huérfana"), 5),
        ),
    )

    private val lisboa = Etiquetas.clave("viaje-lisboa")

    @Test
    fun loQueCostoElViajeEnElTotalSinTraspasosYConLaInversionAparte() {
        val viaje = TotalesEtiquetas.de(lisboa, movimientos, cuentas, Vista.TOTAL, anotaciones)!!
        assertEquals("viaje-lisboa", viaje.etiqueta)
        // Los ocho movimientos del viaje, también el traspaso, la inversión y la venta.
        assertEquals(8, viaje.cantidad)
        // Hotel, restaurante y vuelos (el hotel no tenía categoría: cuenta como otros gastos).
        assertEquals(Dinero(42_000 + 3_550 + 12_000), viaje.gastos)
        // El Bizum de Pablo es una devolución de Bizum: sin nada mandado por Bizum, sobra entero y es ingreso de Bizum. Lo
        // que vuelve de la cartera no es un ingreso.
        assertEquals(Dinero(2_500), viaje.ingresos)
        // La inversión va aparte y no la baja la venta.
        assertEquals(Dinero(5_000), viaje.invertido)
        assertEquals(Dinero(2_500 - 57_550), viaje.neto)
        assertEquals(LocalDate.parse("2026-07-02"), viaje.desde)
        assertEquals(LocalDate.parse("2026-07-08"), viaje.hasta)
    }

    @Test
    fun cadaVistaCuentaSoloSusCuentas() {
        val deAna = TotalesEtiquetas.de(lisboa, movimientos, cuentas, Vista.P1, anotaciones)!!
        assertEquals(3, deAna.cantidad)
        assertEquals(Dinero(3_550), deAna.gastos)
        assertEquals(Dinero(2_500), deAna.ingresos)
        assertEquals(Dinero.CERO, deAna.invertido)

        val conjunta = TotalesEtiquetas.de(lisboa, movimientos, cuentas, Vista.CONJUNTA, anotaciones)!!
        assertEquals(2, conjunta.cantidad)
        assertEquals(Dinero(42_000), conjunta.gastos)
        // Lo que llega de Ana es un traspaso: no es un ingreso de la conjunta.
        assertEquals(Dinero.CERO, conjunta.ingresos)
        assertEquals(LocalDate.parse("2026-07-03"), conjunta.hasta)

        val deLuis = TotalesEtiquetas.de(lisboa, movimientos, cuentas, Vista.P2, anotaciones)!!
        assertEquals(Dinero(12_000), deLuis.gastos)
        assertEquals(Dinero(5_000), deLuis.invertido)
        assertEquals(Dinero.CERO, deLuis.ingresos)
    }

    @Test
    fun losMovimientosDeUnaEtiquetaDelMasReciente() {
        assertEquals(
            listOf("m4", "m8", "m7", "m3", "m2", "m1", "m6", "m5"),
            TotalesEtiquetas.movimientos(lisboa, movimientos, cuentas, Vista.TOTAL, anotaciones).map { it.id },
        )
        assertEquals(listOf("m9", "m2"), TotalesEtiquetas.movimientos("cenas", movimientos, cuentas, Vista.TOTAL, anotaciones).map { it.id })
        assertNull(TotalesEtiquetas.de("no-existe", movimientos, cuentas, Vista.TOTAL, anotaciones))
    }

    @Test
    fun todasLasEtiquetasLasQueTienenMovimientosDelaVistaPrimero() {
        val todas = TotalesEtiquetas.todas(movimientos, cuentas, Vista.TOTAL, anotaciones)
        assertEquals(listOf("cenas", "viaje-lisboa", "huérfana"), todas.map { it.etiqueta })
        val cenas = todas.first()
        assertEquals(2, cenas.cantidad)
        assertEquals(Dinero(3_550 + 6_000), cenas.gastos)
        assertEquals(LocalDate.parse("2026-07-04"), cenas.desde)
        // La que solo está en un movimiento de una cuenta que ya no está, sin movimientos ni cifras.
        val huerfana = todas.last()
        assertEquals(0, huerfana.cantidad)
        assertEquals(Dinero.CERO, huerfana.gastos)
        assertNull(huerfana.desde)
        assertNull(huerfana.hasta)

        // En la vista de Luis las cenas no tienen movimientos: van detrás, por orden alfabético.
        assertEquals(
            listOf("viaje-lisboa", "cenas", "huérfana"),
            TotalesEtiquetas.todas(movimientos, cuentas, Vista.P2, anotaciones).map { it.etiqueta },
        )
        assertEquals(emptyList<ResumenEtiqueta>(), TotalesEtiquetas.todas(movimientos, cuentas, Vista.TOTAL, Anotaciones.NINGUNA))
    }

    private fun cuentaDe(id: String) = movimientos.first { it.id == id }.cuentaId

    private fun cuenta(id: String, titular: Titular) = Cuenta(
        id = id, banco = "Banco Inventado", pais = "ES", nombre = "Cuenta $id", ibanUltimos4 = null, moneda = "EUR",
        titular = titular, conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
        estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "hash-$id",
    )

    private fun mov(
        cuenta: String,
        id: String,
        fecha: String,
        centimos: Long,
        descripcion: String,
        categoria: Categoria?,
        parId: String? = null,
    ) = Movimiento(
        cuentaId = cuenta, id = id, fecha = LocalDate.parse(fecha), importe = Dinero(centimos), descripcion = descripcion,
        contraparte = null, origen = OrigenMovimiento.BANCO, categoria = categoria, origenCategoria = null, parId = parId,
    )
}
