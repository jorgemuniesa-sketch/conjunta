package es.carteraconjunta.core.busqueda

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.etiquetas.NotaMovimiento
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Datos inventados: ni las cuentas ni los conceptos son de nadie. */
class BuscadorTest {

    private val hoy = LocalDate.parse("2026-10-15")
    private val cuentas = listOf(cuenta("conj", Titular.CONJUNTA), cuenta("p1", Titular.P1), cuenta("p2", Titular.P2))

    private val movs = listOf(
        mov("conj", "a", "2026-10-02", -4550, "MERCADONA VALÉNCIA", categoria = Categoria.SUPERMERCADO),
        mov("conj", "b", "2026-10-02", 250000, "Nómina octubre", categoria = Categoria.NOMINA),
        mov("p1", "c", "2026-10-10", -1250, "Bar Inventado", contraparte = "Café Ñandú"),
        mov("p1", "d", "2026-09-20", -10000, "Traspaso a conjunta", categoria = Categoria.TRASPASO),
        mov("p2", "e", "2026-10-05", -5000, "Plan de ahorro", categoria = Categoria.INVERSION),
        mov("p2", "f", "2025-12-31", -999, "Netflix", categoria = Categoria.SUSCRIPCIONES),
        mov("fantasma", "g", "2026-10-03", -100, "Cuenta borrada"),
    )

    private fun buscar(filtro: Filtro) = Buscador.filtrar(movs, cuentas, filtro, hoy).map { it.id }

    @Test
    fun porDefectoEsteMesEnTotalYDelMasReciente() {
        assertEquals(listOf("c", "e", "a", "b"), buscar(Filtro()))
    }

    @Test
    fun textoSinTildesNiMayusculasEnConceptoContraparteYCategoria() {
        val todo = Filtro(periodo = Periodo.TODO)
        assertEquals(listOf("a"), buscar(todo.copy(texto = "valencia")))
        assertEquals(listOf("c"), buscar(todo.copy(texto = "CAFE nandu")))
        assertEquals(listOf("b"), buscar(todo.copy(texto = "nomina")))
        assertEquals(listOf("f"), buscar(todo.copy(texto = "suscrip")))
        assertEquals(emptyList<String>(), buscar(todo.copy(texto = "mercadona bar")))
    }

    @Test
    fun textoBuscaElImporteSinSigno() {
        val todo = Filtro(periodo = Periodo.TODO)
        assertEquals(listOf("a"), buscar(todo.copy(texto = "45,50")))
        assertEquals(listOf("a"), buscar(todo.copy(texto = "45.5")))
        assertEquals(listOf("a"), buscar(todo.copy(texto = "45")))
        assertEquals(listOf("b"), buscar(todo.copy(texto = "2500")))
        assertEquals(listOf("c"), buscar(todo.copy(texto = "-12,50")))
        // Con punto de miles, como se escribe aquí.
        assertEquals(listOf("b"), buscar(todo.copy(texto = "2.500")))
        assertEquals(listOf("b"), buscar(todo.copy(texto = "2.500,00")))
    }

    @Test
    fun unNumeroDisparatadoNoEsUnImporteNiCierraLaApp() {
        val todo = Filtro(periodo = Periodo.TODO)
        assertEquals(emptyList<String>(), buscar(todo.copy(texto = "99999999999999999999,50")))
        assertEquals(emptyList<String>(), buscar(todo.copy(texto = "123456789012345678901234567890")))
        assertNull(Buscador.leerImporte("99999999999999999999,50"))
        assertNull(Buscador.leerImporte("123456789012345678901234567890"))
    }

    @Test
    fun vistaYCuentas() {
        val todo = Filtro(periodo = Periodo.TODO)
        assertEquals(listOf("c", "d"), buscar(todo.copy(vista = Vista.P1)))
        assertEquals(listOf("a", "b"), buscar(todo.copy(vista = Vista.CONJUNTA)))
        assertEquals(listOf("e", "f"), buscar(todo.copy(cuentas = setOf("p2"))))
        // La cuenta elegida tiene que estar además en la vista.
        assertEquals(emptyList<String>(), buscar(todo.copy(vista = Vista.P1, cuentas = setOf("p2"))))
    }

    @Test
    fun categoriasConLasSinCategoriaComoOtros() {
        val todo = Filtro(periodo = Periodo.TODO)
        assertEquals(listOf("c"), buscar(todo.copy(categorias = setOf(Categoria.OTROS_GASTOS))))
        assertEquals(listOf("a", "f"), buscar(todo.copy(categorias = setOf(Categoria.SUPERMERCADO, Categoria.SUSCRIPCIONES))))
    }

    @Test
    fun tipos() {
        val todo = Filtro(periodo = Periodo.TODO)
        assertEquals(listOf("b"), buscar(todo.copy(tipos = setOf(TipoMovimiento.INGRESO))))
        assertEquals(listOf("c", "a", "f"), buscar(todo.copy(tipos = setOf(TipoMovimiento.GASTO))))
        assertEquals(listOf("d"), buscar(todo.copy(tipos = setOf(TipoMovimiento.TRASPASO))))
        assertEquals(listOf("e"), buscar(todo.copy(tipos = setOf(TipoMovimiento.INVERSION))))
    }

    @Test
    fun periodos() {
        assertEquals(listOf("d"), buscar(Filtro(periodo = Periodo.MES_PASADO)))
        assertEquals(listOf("c", "e", "a", "b", "d"), buscar(Filtro(periodo = Periodo.TRES_MESES)))
        assertEquals(listOf("c", "e", "a", "b", "d"), buscar(Filtro(periodo = Periodo.ESTE_ANO)))
        assertEquals(LocalDate.parse("2026-08-01") to LocalDate.parse("2026-10-31"), Periodo.TRES_MESES.rango(hoy))
        assertEquals(LocalDate.parse("2026-12-31"), Periodo.ESTE_ANO.rango(hoy)!!.second)
        assertNull(Periodo.TODO.rango(hoy))
        val aMano = Filtro(periodo = Periodo.PERSONALIZADO, desde = LocalDate.parse("2025-12-01"), hasta = LocalDate.parse("2026-09-30"))
        assertEquals(listOf("d", "f"), buscar(aMano))
        assertEquals(listOf("c", "e", "a", "b"), buscar(aMano.copy(desde = LocalDate.parse("2026-10-01"), hasta = null)))
    }

    @Test
    fun importeMinimoYMaximoSinSignoYAunqueEstenAlReves() {
        val todo = Filtro(periodo = Periodo.TODO)
        assertEquals(listOf("e", "a"), buscar(todo.copy(minimo = Dinero(4000), maximo = Dinero(5000))))
        assertEquals(listOf("e", "a"), buscar(todo.copy(minimo = Dinero(5000), maximo = Dinero(4000))))
        assertEquals(listOf("b", "d"), buscar(todo.copy(minimo = Dinero(10000))))
    }

    @Test
    fun ordenPorImporte() {
        val todo = Filtro(periodo = Periodo.TODO)
        assertEquals(listOf("b", "d", "e", "a", "c", "f"), buscar(todo.copy(orden = Orden.IMPORTE_MAYOR)))
        assertEquals(listOf("f", "c", "a", "e", "d", "b"), buscar(todo.copy(orden = Orden.IMPORTE_MENOR)))
        assertEquals(listOf("f", "d", "a", "b", "e", "c"), buscar(todo.copy(orden = Orden.FECHA_ANTIGUA)))
    }

    @Test
    fun totalesSinTraspasosYConInversionAparte() {
        val lista = Buscador.filtrar(movs, cuentas, Filtro(periodo = Periodo.TODO), hoy)
        val t = Buscador.totales(lista)
        assertEquals(Dinero(250000), t.ingresos)
        assertEquals(Dinero(4550 + 1250 + 999), t.gastos)
        assertEquals(Dinero(5000), t.invertido)
        // Lo invertido no resta del neto: pasa del efectivo a la cartera.
        assertEquals(Dinero(250000 - 4550 - 1250 - 999), t.neto)
        assertEquals(6, t.cantidad)
    }

    @Test
    fun agruparPorDiaOEnUnSoloGrupo() {
        val lista = Buscador.filtrar(movs, cuentas, Filtro(), hoy)
        val dias = Buscador.agrupar(lista, Orden.FECHA_RECIENTE)
        assertEquals(listOf("2026-10-10", "2026-10-05", "2026-10-02"), dias.map { it.fecha.toString() })
        assertEquals(Dinero(250000 - 4550), dias.last().neto)
        // El día 5 solo hay una inversión: pasa del efectivo a la cartera y el neto del día es cero.
        assertEquals(Dinero.CERO, dias[1].neto)
        // Y lo que vuelve de la cartera tampoco es un ingreso.
        val venta = mov("p2", "v", "2026-10-06", 3000, "", categoria = Categoria.INVERSION)
        assertEquals(TipoMovimiento.INVERSION, TipoMovimiento.de(venta))
        val conVenta = Buscador.totales(lista + venta)
        assertEquals(Dinero(250000), conVenta.ingresos)
        assertEquals(Dinero(5000), conVenta.invertido)
        val unico = Buscador.agrupar(lista, Orden.IMPORTE_MAYOR)
        assertEquals(1, unico.size)
        assertNull(unico.single().fecha)
        assertTrue(Buscador.agrupar(emptyList(), Orden.FECHA_RECIENTE).isEmpty())
    }

    /** La nota de un movimiento del súper y las etiquetas de un viaje, puestas en movimientos de dos cuentas. */
    private val anotaciones = Anotaciones.de(
        listOf(
            NotaMovimiento("conj", "a", "Compra para la cena de Marta", listOf("Cumpleaños Marta"), 10),
            NotaMovimiento("p1", "c", "", listOf("viaje-lisboa", "cafés"), 20),
            NotaMovimiento("p2", "f", "Se paga a medias con Pablo", listOf("Viaje-Lisboa"), 30),
        ),
    )

    private fun buscarConNotas(filtro: Filtro) = Buscador.filtrar(movs, cuentas, filtro, hoy, anotaciones).map { it.id }

    @Test
    fun elTextoBuscaTambienEnLaNotaYEnLasEtiquetas() {
        val todo = Filtro(periodo = Periodo.TODO)
        // En la nota, sin tildes ni mayúsculas.
        assertEquals(listOf("a"), buscarConNotas(todo.copy(texto = "cena de MARTA")))
        assertEquals(listOf("f"), buscarConNotas(todo.copy(texto = "pablo")))
        // En las etiquetas, también un trozo de una.
        assertEquals(listOf("c", "f"), buscarConNotas(todo.copy(texto = "lisboa")))
        assertEquals(listOf("a"), buscarConNotas(todo.copy(texto = "cumpleanos")))
        // Cada palabra puede estar en un sitio distinto: el concepto y la etiqueta.
        assertEquals(listOf("c"), buscarConNotas(todo.copy(texto = "inventado lisboa")))
        // Con «#» delante, solo en las etiquetas: la etiqueta «cafés» cuenta, la contraparte «Café Ñandú» no.
        assertEquals(listOf("c"), buscarConNotas(todo.copy(texto = "#cafe")))
        assertEquals(listOf("c"), buscarConNotas(todo.copy(texto = "nandu")))
        assertEquals(emptyList<String>(), buscarConNotas(todo.copy(texto = "#nandu")))
        assertEquals(listOf("a"), buscarConNotas(todo.copy(texto = "#marta")))
        assertEquals(emptyList<String>(), buscarConNotas(todo.copy(texto = "#mercadona")))
        // Sin anotaciones, lo de siempre.
        assertEquals(emptyList<String>(), buscar(todo.copy(texto = "lisboa")))
    }

    @Test
    fun elFiltroDeEtiquetasDejaLosQueLlevanAlgunaDeEllas() {
        val todo = Filtro(periodo = Periodo.TODO)
        val lisboa = Etiquetas.clave("viaje-lisboa")
        val marta = Etiquetas.clave("cumpleaños marta")
        // Escrita de dos formas, es la misma etiqueta.
        assertEquals(listOf("c", "f"), buscarConNotas(todo.copy(etiquetas = setOf(lisboa))))
        assertEquals(listOf("c", "a", "f"), buscarConNotas(todo.copy(etiquetas = setOf(lisboa, marta))))
        // Junto con los demás filtros: la vista y el periodo.
        assertEquals(listOf("c"), buscarConNotas(todo.copy(etiquetas = setOf(lisboa), vista = Vista.P1)))
        assertEquals(listOf("c"), buscarConNotas(Filtro(etiquetas = setOf(lisboa))))
        assertEquals(emptyList<String>(), buscarConNotas(todo.copy(etiquetas = setOf("no-existe"))))
        assertEquals(1, Filtro(etiquetas = setOf(lisboa)).filtrosExtra)
        // Lo que suma lo filtrado, con las reglas de siempre.
        val viaje = Buscador.filtrar(movs, cuentas, todo.copy(etiquetas = setOf(lisboa)), hoy, anotaciones)
        assertEquals(Dinero(1250 + 999), Buscador.totales(viaje).gastos)
    }

    @Test
    fun filtrosExtraYLeerImporte() {
        assertEquals(0, Filtro().filtrosExtra)
        // El texto no: se ve en su campo y se quita con su «Borrar».
        assertEquals(1, Filtro(texto = "x", minimo = Dinero(1)).filtrosExtra)
        assertEquals(Dinero(123456), Buscador.leerImporte("1.234,56"))
        assertEquals(Dinero(1250), Buscador.leerImporte("-12.5"))
        // «1.000» son mil euros, no uno.
        assertEquals(Dinero(100_000), Buscador.leerImporte("1.000"))
        assertEquals(Dinero(100_000), Buscador.leerImporte("1.000\u00A0€"))
        assertEquals(Dinero(1_050), Buscador.leerImporte("10.50"))
        assertNull(Buscador.leerImporte("doce"))
        assertFalse(Buscador.coincide(movs[0], "1"))
    }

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
        concepto: String,
        contraparte: String? = null,
        categoria: Categoria? = null,
    ) = Movimiento(
        cuentaId = cuenta, id = id, fecha = LocalDate.parse(fecha), importe = Dinero(centimos), descripcion = concepto,
        contraparte = contraparte, origen = OrigenMovimiento.BANCO, categoria = categoria, origenCategoria = null, parId = null,
    )
}
