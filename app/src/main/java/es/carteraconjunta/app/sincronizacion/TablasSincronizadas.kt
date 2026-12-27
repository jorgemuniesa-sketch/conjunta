package es.carteraconjunta.app.sincronizacion

import android.content.ContentValues
import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import es.carteraconjunta.core.sincronizacion.IdMovil
import es.carteraconjunta.core.sincronizacion.Registro
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Tablas que viajan entre los dos móviles. `sync_runs` no viaja: es el registro de las tareas de cada móvil.
 */
val TABLAS_SINCRONIZADAS = listOf(
    "people", "funds", "prices", "plans", "plan_rejections", "purchases", "tr_trades", "imports", "holdings",
    "accounts", "movements", "category_rules", "budgets", "goals", "pair_settings", "snapshots", "share_checks",
    "movement_notes", "shared_settings",
)

/** Columnas de unión que tiene toda tabla que viaja (ver `datos/db/Entidades.kt`). */
internal const val COL_ACTUALIZADO = "actualizado_en"
internal const val COL_ORIGEN = "origen"
internal const val COL_BORRADO = "borrado"
private val COLUMNAS_UNION = setOf(COL_ACTUALIZADO, COL_ORIGEN, COL_BORRADO)

/**
 * Lo que llega del otro móvil no encaja con esta base de datos (tabla o columna desconocida, clave rota): casi
 * siempre porque los dos móviles tienen versiones distintas de la app. No se guarda nada y la marca no avanza, así
 * que tras actualizar se repite. El texto es fijo y no cita datos.
 */
class EsquemaDistinto : Exception("Los dos móviles tienen versiones distintas de la app: instalad la última en los dos")

/**
 * Lo que llega del otro móvil trae horas de cambio de más de un día en el futuro (o lo de aquí del pasado): la hora de
 * uno de los dos móviles está mal. Ganarían para siempre, así que no se guarda nada y la marca no avanza.
 */
class RelojAdelantado : Exception("La hora de uno de los dos móviles está mal: poned la hora automática en los dos")

internal class Columna(val nombre: String, val tipo: String, val noNula: Boolean)

/**
 * Forma de una tabla leída de SQLite (`PRAGMA table_info` e `index_list`), así la conversión es genérica y sigue
 * valiendo cuando el integrador añade columnas.
 */
internal class DescripcionTabla(
    val nombre: String,
    /** Columnas de la clave primaria, en su orden. */
    val clave: List<String>,
    /** El resto, sin las columnas de unión. */
    val datos: List<Columna>,
    /** Índices únicos que no son la clave primaria (por ejemplo `accounts.identification_hash`). */
    val unicos: List<List<String>>,
) {
    private val nombresDatos = datos.mapTo(HashSet()) { it.nombre }

    fun tieneColumna(nombre: String) = nombre in nombresDatos

    /** Clave del [Registro]: el valor si la clave es de una columna; si son varias, un array JSON (inequívoco). */
    fun codificarClave(valores: List<String>): String =
        if (valores.size == 1) valores[0] else JsonArray(valores.map(::JsonPrimitive)).toString()

    fun decodificarClave(clave: String): List<String> {
        if (this.clave.size == 1) return listOf(clave)
        val partes = try {
            Json.parseToJsonElement(clave) as? JsonArray
        } catch (e: Exception) {
            null
        } ?: throw EsquemaDistinto()
        val valores = partes.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: throw EsquemaDistinto() }
        if (valores.size != this.clave.size) throw EsquemaDistinto()
        return valores
    }

    /** `pk1 = ? AND pk2 = ?` */
    val dondeClave: String = clave.joinToString(" AND ") { "`$it` = ?" }

    companion object {
        fun leer(db: SupportSQLiteDatabase, tabla: String): DescripcionTabla {
            val clave = ArrayList<Pair<Int, String>>()
            val columnas = ArrayList<Columna>()
            val todas = HashSet<String>()
            db.query("PRAGMA table_info(`$tabla`)").use { c ->
                val iNombre = c.getColumnIndexOrThrow("name")
                val iTipo = c.getColumnIndexOrThrow("type")
                val iNoNula = c.getColumnIndexOrThrow("notnull")
                val iPk = c.getColumnIndexOrThrow("pk")
                while (c.moveToNext()) {
                    val nombre = c.getString(iNombre)
                    todas += nombre
                    val pk = c.getInt(iPk)
                    when {
                        pk > 0 -> clave += pk to nombre
                        nombre !in COLUMNAS_UNION -> columnas += Columna(nombre, c.getString(iTipo).uppercase(), c.getInt(iNoNula) != 0)
                    }
                }
            }
            check(clave.isNotEmpty() && todas.containsAll(COLUMNAS_UNION)) { "La tabla $tabla no se puede sincronizar" }
            val unicos = ArrayList<List<String>>()
            val indices = ArrayList<String>()
            db.query("PRAGMA index_list(`$tabla`)").use { c ->
                val iNombre = c.getColumnIndexOrThrow("name")
                val iUnico = c.getColumnIndexOrThrow("unique")
                val iOrigen = c.getColumnIndex("origin")
                while (c.moveToNext()) {
                    val esPk = iOrigen >= 0 && c.getString(iOrigen) == "pk"
                    if (c.getInt(iUnico) != 0 && !esPk) indices += c.getString(iNombre)
                }
            }
            for (indice in indices) {
                db.query("PRAGMA index_info(`$indice`)").use { c ->
                    val iNombre = c.getColumnIndexOrThrow("name")
                    val cols = ArrayList<String>()
                    while (c.moveToNext()) cols += c.getString(iNombre)
                    if (cols.isNotEmpty() && cols != clave.sortedBy { it.first }.map { it.second }) unicos += cols
                }
            }
            return DescripcionTabla(tabla, clave.sortedBy { it.first }.map { it.second }, columnas, unicos)
        }
    }
}

/** Convierte la fila actual de [c] (un `SELECT *` de la tabla) en un [Registro]. */
internal fun DescripcionTabla.aRegistro(c: Cursor, idPropio: String): Registro {
    val valoresClave = clave.map { c.getString(c.getColumnIndexOrThrow(it)) }
    val datos = LinkedHashMap<String, JsonElement>()
    for (col in this.datos) datos[col.nombre] = valorJson(c, c.getColumnIndexOrThrow(col.nombre))
    val origen = c.getString(c.getColumnIndexOrThrow(COL_ORIGEN))
    return Registro(
        tabla = nombre,
        clave = codificarClave(valoresClave),
        actualizadoEn = c.getLong(c.getColumnIndexOrThrow(COL_ACTUALIZADO)),
        // Una fila sin origen válido (no debería haberla) se envía como de este móvil: el otro rechazaría el registro.
        origen = origen?.takeIf(IdMovil::valido) ?: idPropio,
        borrado = c.getInt(c.getColumnIndexOrThrow(COL_BORRADO)) != 0,
        datos = JsonObject(datos),
    )
}

private fun valorJson(c: Cursor, i: Int): JsonElement = when (c.getType(i)) {
    Cursor.FIELD_TYPE_NULL -> JsonNull
    Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(c.getLong(i))
    Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(c.getDouble(i))
    Cursor.FIELD_TYPE_STRING -> JsonPrimitive(c.getString(i))
    // Ninguna tabla que viaja guarda binarios.
    else -> throw EsquemaDistinto()
}

/**
 * Valores de una fila para escribir [registro]: columnas de datos que trae más las de unión. Una columna desconocida
 * es de otra versión de la app y para la sincronización entera, para no perder nada.
 */
internal fun DescripcionTabla.valores(registro: Registro): ContentValues {
    val v = ContentValues()
    for ((nombre, valor) in registro.datos) {
        val columna = datos.firstOrNull { it.nombre == nombre } ?: throw EsquemaDistinto()
        poner(v, columna, valor)
    }
    decodificarClave(registro.clave).forEachIndexed { i, valor -> v.put(clave[i], valor) }
    v.put(COL_ACTUALIZADO, registro.actualizadoEn)
    v.put(COL_ORIGEN, registro.origen)
    v.put(COL_BORRADO, if (registro.borrado) 1 else 0)
    return v
}

/** Para insertar una fila nueva: las columnas obligatorias que el registro no trae (un borrado sin datos) van a cero. */
internal fun DescripcionTabla.completar(v: ContentValues) {
    for (col in datos) {
        if (v.containsKey(col.nombre) || !col.noNula) continue
        if (col.tipo.contains("INT")) v.put(col.nombre, 0L) else v.put(col.nombre, "")
    }
}

/** Texto más largo que se acepta del otro móvil en una celda (conceptos, alias, JSON de cabeceras). */
internal const val MAXIMO_TEXTO = 4096

internal val COLUMNAS_DECIMALES = setOf("price", "shares", "avg_price", "ter")
private val DECIMAL = Regex("""-?\d{1,15}(\.\d{1,12})?""")

/**
 * Cada valor tiene que encajar con el tipo de su columna: texto en las de texto (con un tope de longitud) y enteros en
 * las enteras. Un valor que no encaja viene de una versión con fallos o de un móvil manipulado: se rechaza todo.
 */
private fun poner(v: ContentValues, columna: Columna, valor: JsonElement) {
    val nombre = columna.nombre
    if (valor is JsonNull) {
        if (columna.noNula) throw EsquemaDistinto()
        v.putNull(nombre)
        return
    }
    val p = valor as? JsonPrimitive ?: throw EsquemaDistinto()
    val tipo = columna.tipo.uppercase()
    when {
        tipo.contains("INT") -> {
            val n = p.longOrNull ?: p.booleanOrNull?.let { if (it) 1L else 0L } ?: throw EsquemaDistinto()
            if (p.isString) throw EsquemaDistinto()
            v.put(nombre, n)
        }
        tipo.contains("TEXT") || tipo.contains("CHAR") -> {
            if (!p.isString || p.content.length > MAXIMO_TEXTO) throw EsquemaDistinto()
            // Participaciones, precios y TER se guardan como texto decimal: nada de exponentes ni números gigantes.
            if (nombre in COLUMNAS_DECIMALES && !DECIMAL.matches(p.content)) throw EsquemaDistinto()
            v.put(nombre, p.content)
        }
        tipo.contains("REAL") || tipo.contains("FLOA") || tipo.contains("DOUB") ->
            v.put(nombre, p.doubleOrNull ?: throw EsquemaDistinto())
        else -> throw EsquemaDistinto()
    }
}
