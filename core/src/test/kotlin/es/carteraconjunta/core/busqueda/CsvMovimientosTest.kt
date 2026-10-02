package es.carteraconjunta.core.busqueda

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Datos inventados. */
class CsvMovimientosTest {

    private fun mov(id: String, centimos: Long, concepto: String, contraparte: String?, categoria: Categoria?) = Movimiento(
        cuentaId = "c1", id = id, fecha = LocalDate.parse("2026-10-02"), importe = Dinero(centimos), descripcion = concepto,
        contraparte = contraparte, origen = OrigenMovimiento.BANCO, categoria = categoria, origenCategoria = null, parId = null,
    )

    @Test
    fun separadorPuntoYComaComaDecimalYBom() {
        val csv = CsvMovimientos.generar(
            listOf(
                mov("a", -123456, "Compra; con \"comillas\"", null, Categoria.COMPRAS),
                mov("b", 5, "Intereses", "Banco Inventado", Categoria.INTERESES),
                mov("c", -10000, "Traspaso", null, Categoria.TRASPASO),
            ),
        ) { "Cuenta $it" }
        val lineas = csv.removePrefix("﻿").split("\r\n")
        assertEquals('﻿', csv.first())
        assertEquals("fecha;cuenta;concepto;contraparte;categoria;tipo;importe", lineas[0])
        assertEquals("02/10/2026;Cuenta c1;\"Compra; con \"\"comillas\"\"\";;Compras;Gasto;-1234,56", lineas[1])
        assertEquals("02/10/2026;Cuenta c1;Intereses;Banco Inventado;Intereses;Ingreso;0,05", lineas[2])
        assertEquals("02/10/2026;Cuenta c1;Traspaso;;Traspaso;Traspaso;-100,00", lineas[3])
        assertEquals("", lineas[4])
    }

    @Test
    fun neutralizaFormulasConApostrofo() {
        assertEquals("'=HYPERLINK(\"x\")".let { "\"" + it.replace("\"", "\"\"") + "\"" }, CsvMovimientos.celda("=HYPERLINK(\"x\")"))
        assertEquals("'+34 600", CsvMovimientos.celda("+34 600"))
        assertEquals("'-resta", CsvMovimientos.celda("-resta"))
        assertEquals("'@SUMA", CsvMovimientos.celda("@SUMA"))
        assertEquals("Normal", CsvMovimientos.celda("Normal"))
        val csv = CsvMovimientos.generar(listOf(mov("a", -100, "=1+1", "@otro", null))) { "-cuenta" }
        assertEquals("02/10/2026;'-cuenta;'=1+1;'@otro;Otros gastos;Gasto;-1,00", csv.removePrefix("﻿").split("\r\n")[1])
    }
}
