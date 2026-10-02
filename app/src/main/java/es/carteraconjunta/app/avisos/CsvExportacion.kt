package es.carteraconjunta.app.avisos

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import es.carteraconjunta.core.Dinero

/**
 * CSV legibles de la exportación, para abrir con una hoja de cálculo en español: separador `;`, coma decimal, UTF-8
 * con BOM. Solo filas vivas. Los importes salen en euros (`-12,34`), sin símbolo, para poder sumarlos.
 */
internal object CsvExportacion {

    /** Un CSV: su consulta y qué columnas son céntimos o decimales guardados como texto. */
    class Csv(val archivo: String, val consulta: String, val centimos: Set<String> = emptySet(), val decimales: Set<String> = emptySet())

    val TODOS = listOf(
        Csv(
            "movimientos.csv",
            "SELECT m.date AS fecha, a.bank AS banco, COALESCE(a.alias, a.name) AS cuenta, a.owner AS titular, " +
                "m.amount_cents AS importe, m.description AS concepto, m.counterparty AS contraparte, " +
                "m.category AS categoria, m.category_source AS origen_categoria, m.source AS origen " +
                "FROM movements m LEFT JOIN accounts a ON a.id = m.account_id WHERE m.borrado = 0 " +
                "ORDER BY m.date, m.account_id, m.id",
            centimos = setOf("importe"),
        ),
        Csv(
            "cuentas.csv",
            "SELECT bank AS banco, name AS nombre, alias, owner AS titular, connected_by AS conectada_por, " +
                "iban_last4 AS iban_ultimos4, currency AS moneda, balance_cents AS saldo, balance_date AS fecha_saldo, " +
                "status AS estado FROM accounts WHERE borrado = 0 ORDER BY bank, name",
            centimos = setOf("saldo"),
        ),
        Csv(
            "fondos.csv",
            "SELECT isin, ticker, name AS nombre, index_key AS indice, ter FROM funds WHERE borrado = 0 ORDER BY name",
            decimales = setOf("ter"),
        ),
        Csv(
            "planes.csv",
            "SELECT person AS persona, isin, amount_cents AS importe, weekday AS dia_semana, start AS inicio, " +
                "`end` AS fin, source AS origen FROM plans WHERE borrado = 0 ORDER BY person, start",
            centimos = setOf("importe"),
        ),
        Csv(
            "compras.csv",
            "SELECT date AS fecha, person AS persona, isin, amount_cents AS importe, price AS precio, " +
                "price_date AS fecha_precio, shares AS participaciones, assigned_by AS asignada_por " +
                "FROM purchases WHERE borrado = 0 ORDER BY date, person",
            centimos = setOf("importe"),
            decimales = setOf("precio", "participaciones"),
        ),
        Csv(
            "participaciones.csv",
            "SELECT person AS persona, isin, shares AS participaciones, avg_price AS precio_medio, as_of AS a_fecha, " +
                "source AS origen FROM holdings WHERE borrado = 0 ORDER BY person, isin",
            decimales = setOf("participaciones", "precio_medio"),
        ),
        Csv(
            "precios.csv",
            "SELECT isin, date AS fecha, price AS precio, source AS fuente FROM prices WHERE borrado = 0 ORDER BY isin, date",
            decimales = setOf("precio"),
        ),
    )

    fun generar(db: SupportSQLiteDatabase, csv: Csv): String {
        val sb = StringBuilder(BOM)
        db.query(csv.consulta).use { c ->
            val columnas = c.columnNames.toList()
            sb.append(columnas.joinToString(";", transform = ::celda)).append("\r\n")
            while (c.moveToNext()) {
                columnas.forEachIndexed { i, nombre ->
                    if (i > 0) sb.append(';')
                    sb.append(valor(c, i, nombre, csv))
                }
                sb.append("\r\n")
            }
        }
        return sb.toString()
    }

    private fun valor(c: Cursor, i: Int, nombre: String, csv: Csv): String = when {
        c.isNull(i) -> ""
        nombre in csv.centimos -> Dinero(c.getLong(i)).aEuros().toPlainString().replace('.', ',')
        // Decimales que guardamos nosotros como texto (BigDecimal): solo cifras y punto, se cambia a coma.
        nombre in csv.decimales && DECIMAL.matches(c.getString(i)) -> c.getString(i).replace('.', ',')
        else -> celda(c.getString(i))
    }

    /**
     * Texto entre comillas si hace falta. Lo que empieza como una fórmula (`=`, `+`, `-`, `@`, tabulador o retorno)
     * lleva un apóstrofo delante: el concepto de una transferencia lo escribe un tercero y la hoja de cálculo no debe
     * ejecutarlo.
     */
    fun celda(texto: String): String {
        val seguro = if (texto.isNotEmpty() && texto[0] in INICIO_FORMULA) "'$texto" else texto
        val necesitaComillas = seguro.any { it == ';' || it == '"' || it == '\n' || it == '\r' }
        return if (necesitaComillas) "\"" + seguro.replace("\"", "\"\"") + "\"" else seguro
    }

    // Marca de orden de bytes: Excel abre el CSV como UTF-8 (escrita con escape para que el archivo no la lleve).
    private val BOM = 0xFEFF.toChar().toString()
    private val INICIO_FORMULA = setOf('=', '+', '-', '@', '\t', '\r')
    private val DECIMAL = Regex("-?\\d+(\\.\\d+)?")
}
