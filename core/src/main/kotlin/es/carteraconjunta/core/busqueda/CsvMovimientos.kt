package es.carteraconjunta.core.busqueda

import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.modelo.Movimiento

/**
 * CSV del resultado de una búsqueda, para abrir con una hoja de cálculo en español: separador `;`, coma decimal,
 * UTF-8 con BOM y fin de línea `\r\n`. Los importes van en euros con signo y sin símbolo (`-12,34`) para poder sumarlos.
 * Al final van la nota (con sus saltos de línea, entre comillas) y las etiquetas, separadas por comas.
 */
object CsvMovimientos {

    val CABECERA = listOf("fecha", "cuenta", "concepto", "contraparte", "categoria", "tipo", "importe", "nota", "etiquetas")

    /** [nombreCuenta] da el nombre visible de cada cuenta por su id; [anotaciones], la nota y las etiquetas de cada uno. */
    fun generar(
        movimientos: List<Movimiento>,
        anotaciones: Anotaciones = Anotaciones.NINGUNA,
        nombreCuenta: (String) -> String,
    ): String {
        val sb = StringBuilder(BOM)
        sb.append(CABECERA.joinToString(";")).append("\r\n")
        for (m in movimientos) {
            val anotacion = anotaciones.de(m)
            val celdas = listOf(
                Fechas.escrita(m.fecha),
                celda(nombreCuenta(m.cuentaId)),
                celda(m.descripcion),
                celda(m.contraparte.orEmpty()),
                celda(Buscador.categoriaEfectiva(m).nombre),
                NOMBRE_TIPO.getValue(TipoMovimiento.de(m)),
                m.importe.aEuros().toPlainString().replace('.', ','),
                celda(anotacion?.nota.orEmpty()),
                celda(anotacion?.etiquetas.orEmpty().joinToString(", ")),
            )
            sb.append(celdas.joinToString(";")).append("\r\n")
        }
        return sb.toString()
    }

    /**
     * Texto entre comillas si hace falta. Lo que empieza como una fórmula (`=`, `+`, `-`, `@`, tabulador o retorno)
     * lleva un apóstrofo delante: el concepto de una transferencia lo escribe un tercero y la hoja de cálculo no debe
     * ejecutarlo.
     */
    fun celda(texto: String): String {
        val seguro = if (texto.isNotEmpty() && texto[0] in INICIO_FORMULA) "'$texto" else texto
        val comillas = seguro.any { it == ';' || it == '"' || it == '\n' || it == '\r' }
        return if (comillas) "\"" + seguro.replace("\"", "\"\"") + "\"" else seguro
    }

    private val NOMBRE_TIPO = mapOf(
        TipoMovimiento.INGRESO to "Ingreso",
        TipoMovimiento.GASTO to "Gasto",
        TipoMovimiento.TRASPASO to "Traspaso",
        TipoMovimiento.INVERSION to "Inversión",
    )

    // Marca de orden de bytes para que Excel lo abra como UTF-8 (escrita con escape para que el código no la lleve).
    private val BOM = 0xFEFF.toChar().toString()
    private val INICIO_FORMULA = setOf('=', '+', '-', '@', '\t', '\r')
}
