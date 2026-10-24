package es.carteraconjunta.app.avisos

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.RoomDatabase
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import es.carteraconjunta.app.datos.db.SELLAR_MANUALES
import es.carteraconjunta.core.seguridad.ArchivoDanado
import es.carteraconjunta.core.seguridad.CifradoConContrasena
import es.carteraconjunta.core.seguridad.ContrasenaIncorrecta
import es.carteraconjunta.core.sincronizacion.Union
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** El archivo no es una exportación válida de esta app. El texto es fijo y no cita datos. */
class ExportacionNoValida(motivo: String) : Exception(motivo)

/** La exportación lleva contraseña y no se ha dado (o no es la suya): hay que pedirla. */
class CopiaConContrasena(val incorrecta: Boolean) : Exception(if (incorrecta) Copias.CONTRASENA_INCORRECTA else "Copia con contraseña")

/** Una tabla tal cual: nombres de columna y filas con un valor por columna (texto, número o null). */
class TablaExportada(val columnas: List<String>, val filas: List<List<JsonElement>>)

/** Una exportación leída y validada, lista para restaurar. */
class Exportacion(
    val exportadaEn: Long,
    val esquema: Int,
    /** Preferencias sin secretos (quién usa el móvil y los nombres). */
    val preferencias: Map<String, String>,
    val tablas: Map<String, TablaExportada>,
) {
    fun filas(tabla: String): Int = tablas[tabla]?.filas?.size ?: 0

    /** Filas sin la marca de borrado (para decir cuántos movimientos o cuentas trae). */
    fun vivas(tabla: String): Int {
        val t = tablas[tabla] ?: return 0
        val i = t.columnas.indexOf("borrado").takeIf { it >= 0 } ?: return t.filas.size
        return t.filas.count { (it[i] as? JsonPrimitive)?.longOrNull == 0L }
    }
}

/**
 * Exportar y restaurar todos los datos de Room. El archivo es un ZIP con `datos.json` (todas las tablas de datos, todas
 * las filas, borradas incluidas, para restaurar) y CSV legibles en `csv/`. Con contraseña, ese mismo ZIP va cifrado entero
 * ([CifradoConContrasena]: PBKDF2 y AES-GCM); sin ella, cualquiera que tenga el archivo lo puede leer. Solo lee Room y las preferencias que le
 * pasan: nunca el almacén de secretos, así que no puede llevar claves, token, sesiones de banco ni la clave de
 * emparejamiento. `sync_runs` tampoco va: es el registro de tareas de este móvil, no datos, y sus notas pueden llevar
 * textos de error de los bancos.
 */
class Copias(private val db: RoomDatabase) {

    private val sql: SupportSQLiteDatabase get() = db.openHelper.writableDatabase

    /**
     * Escribe la exportación en [salida]. Con [contrasena], cifrada ([CifradoConContrasena]); la contraseña no se guarda
     * ni se cambia: quien llama la borra.
     */
    fun exportar(salida: OutputStream, preferencias: Map<String, String>, ahora: Long, contrasena: CharArray? = null) {
        if (contrasena == null) return exportarZip(salida, preferencias, ahora)
        val zip = ByteArrayOutputStream().also { exportarZip(it, preferencias, ahora) }.toByteArray()
        salida.write(CifradoConContrasena.cifrar(zip, contrasena))
        salida.flush()
    }

    private fun exportarZip(salida: OutputStream, preferencias: Map<String, String>, ahora: Long) {
        // Todo se lee en una transacción para que el JSON y los CSV sean una foto coherente aunque otra tarea escriba.
        val entradas = LinkedHashMap<String, String>()
        db.runInTransaction {
            val json = JsonObject(
                mapOf(
                    "formato" to JsonPrimitive(FORMATO),
                    "version" to JsonPrimitive(VERSION),
                    "esquema" to JsonPrimitive(sql.version),
                    "exportada_en" to JsonPrimitive(ahora),
                    "preferencias" to JsonObject(preferencias.mapValues { JsonPrimitive(it.value) }),
                    "tablas" to JsonObject(tablas().associateWith { volcar(it) }),
                ),
            )
            entradas[DATOS] = json.toString()
            for (csv in CsvExportacion.TODOS) entradas[CARPETA_CSV + csv.archivo] = CsvExportacion.generar(sql, csv)
        }
        ZipOutputStream(salida).use { zip ->
            for ((nombre, contenido) in entradas) {
                zip.putNextEntry(ZipEntry(nombre))
                zip.write(contenido.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }

    /**
     * Lee un ZIP de [exportar] (o su `datos.json` suelto) y comprueba versión y estructura sin tocar nada. Si va cifrado,
     * lo abre con [contrasena]; sin ella, o con una que no es la suya, lanza [CopiaConContrasena] para pedirla.
     */
    fun leer(entrada: InputStream, ahora: Long, contrasena: CharArray? = null): Exportacion {
        val texto = try {
            val buffer = BufferedInputStream(entrada)
            buffer.mark(CifradoConContrasena.CABECERA.size)
            val inicio = buffer.readNBytesCompat(CifradoConContrasena.CABECERA.size)
            buffer.reset()
            if (CifradoConContrasena.esCifrado(inicio)) {
                if (contrasena == null) throw CopiaConContrasena(incorrecta = false)
                val zip = try {
                    CifradoConContrasena.descifrar(leerBytesConTope(buffer), contrasena)
                } catch (e: ContrasenaIncorrecta) {
                    throw CopiaConContrasena(incorrecta = true)
                } catch (e: ArchivoDanado) {
                    // La contraseña es la buena: no se vuelve a pedir, se dice que el archivo no está entero.
                    throw ExportacionNoValida(CIFRADA_DANADA)
                } catch (e: IllegalArgumentException) {
                    throw ExportacionNoValida(NO_VALIDA)
                }
                leerDatos(BufferedInputStream(zip.inputStream()))
            } else {
                leerDatos(buffer)
            }
        } catch (e: java.io.IOException) {
            throw ExportacionNoValida(NO_VALIDA)
        }
        val raiz = try {
            Json.parseToJsonElement(texto) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: throw ExportacionNoValida(NO_VALIDA)
        val formato = (raiz["formato"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (formato != FORMATO) throw ExportacionNoValida(NO_VALIDA)
        val version = (raiz["version"] as? JsonPrimitive)?.intOrNull ?: throw ExportacionNoValida(NO_VALIDA)
        val esquema = (raiz["esquema"] as? JsonPrimitive)?.intOrNull ?: throw ExportacionNoValida(NO_VALIDA)
        if (version > VERSION || esquema > sql.version) throw ExportacionNoValida(MAS_NUEVA)
        if (version < 1 || esquema < 1) throw ExportacionNoValida(NO_VALIDA)
        val exportadaEn = (raiz["exportada_en"] as? JsonPrimitive)?.longOrNull ?: throw ExportacionNoValida(NO_VALIDA)
        val preferenciasJson = raiz["preferencias"] as? JsonObject ?: throw ExportacionNoValida(NO_VALIDA)
        val preferencias = preferenciasJson.mapValues { (_, v) ->
            (v as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw ExportacionNoValida(NO_VALIDA)
        }
        val tablasJson = raiz["tablas"] as? JsonObject ?: throw ExportacionNoValida(NO_VALIDA)
        // Del mismo esquema, tiene que traer justo las tablas de esta base de datos: un archivo al que le falta una
        // está cortado, y restaurarlo la borraría entera. De un esquema anterior puede faltarle alguna (la que se
        // añadió después, que queda vacía) pero no traer ninguna que aquí no exista. Con las columnas de cada tabla
        // pasa lo mismo: tienen que ser las de ahora, salvo las que a un esquema anterior le falten por haberse
        // añadido después (ver validarTabla).
        val propias = tablas().toSet()
        val anterior = esquema < sql.version
        val encaja = tablasJson.keys == propias || (anterior && propias.containsAll(tablasJson.keys))
        if (!encaja) throw ExportacionNoValida(OTRA_VERSION)
        val tablas = tablasJson.mapValues { (nombre, t) -> validarTabla(nombre, t, ahora + UN_DIA_MS, anterior) }
        return Exportacion(exportadaEn, esquema, preferencias, tablas)
    }

    /** Sustituye todos los datos de Room por los de [exportacion], en una sola transacción: o todo o nada. */
    fun restaurar(exportacion: Exportacion) {
        try {
            db.runInTransaction {
                val base = sql
                // Las tablas que la exportación no trae (es de un esquema anterior) se quedan vacías: restaurar
                // sustituye todos los datos, no los mezcla con los que hubiera. Una columna que no trae (se añadió
                // después) queda con el valor por defecto de la tabla.
                for (nombre in tablas()) if (nombre !in exportacion.tablas) base.delete(nombre, null, null)
                for ((nombre, tabla) in exportacion.tablas) {
                    base.delete(nombre, null, null)
                    for (fila in tabla.filas) {
                        val v = ContentValues()
                        tabla.columnas.forEachIndexed { i, columna -> poner(v, columna, fila[i]) }
                        base.insert(nombre, SQLiteDatabase.CONFLICT_ABORT, v)
                    }
                }
                // Lo puesto a mano en una copia de antes de la versión 10 no trae su sello aparte: se le pone, como al
                // actualizar, para que al sincronizar siga ganando a la categoría automática del otro móvil.
                if (exportacion.tablas["movements"]?.columnas?.contains("categoria_en") == false) base.execSQL(SELLAR_MANUALES)
            }
        } catch (e: android.database.SQLException) {
            throw ExportacionNoValida(NO_SE_PUDO)
        }
    }

    /** Tablas de datos de la app, sin las internas de SQLite, Android y Room. */
    internal fun tablas(): List<String> =
        sql.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
        ).use { c ->
            buildList { while (c.moveToNext()) c.getString(0).takeIf { it !in EXCLUIDAS }?.let(::add) }
        }

    /** [seRellenaSola]: si una fila que no trae la columna se puede guardar (tiene valor por defecto o admite null). */
    private class Columna(val tipo: String, val noNula: Boolean, val seRellenaSola: Boolean)

    private fun columnas(tabla: String): Map<String, Columna> =
        sql.query("PRAGMA table_info(`$tabla`)").use { c ->
            val iNombre = c.getColumnIndexOrThrow("name")
            val iTipo = c.getColumnIndexOrThrow("type")
            val iNoNula = c.getColumnIndexOrThrow("notnull")
            val iDefecto = c.getColumnIndexOrThrow("dflt_value")
            val iPk = c.getColumnIndexOrThrow("pk")
            buildMap {
                while (c.moveToNext()) {
                    val enClave = c.getInt(iPk) > 0
                    val noNula = c.getInt(iNoNula) != 0 || enClave
                    val seRellenaSola = !enClave && (!c.isNull(iDefecto) || !noNula)
                    put(c.getString(iNombre), Columna(c.getString(iTipo).uppercase(), noNula, seRellenaSola))
                }
            }
        }

    private fun volcar(tabla: String): JsonObject {
        val filas = ArrayList<JsonElement>()
        var columnas = emptyList<String>()
        sql.query(SimpleSQLiteQuery("SELECT * FROM `$tabla`")).use { c ->
            columnas = c.columnNames.toList()
            while (c.moveToNext()) filas.add(JsonArray(columnas.indices.map { valorJson(c, it) }))
        }
        return JsonObject(mapOf("columnas" to JsonArray(columnas.map(::JsonPrimitive)), "filas" to JsonArray(filas)))
    }

    /**
     * Mismas columnas que la tabla de esta base de datos y cada valor del tipo de su columna (entero, texto, null solo
     * donde se admite). A una exportación de un esquema [anterior] le puede faltar una columna que se añadió después,
     * si la tabla sabe rellenarla sola (como `ajustes_en` y `ajustes_origen` de `accounts`, que empiezan en 0 y vacío);
     * nunca puede traer una que aquí no exista.
     *
     * Un `actualizado_en` de más de un día en el futuro se rechaza: ganaría siempre en la unión con el otro móvil. Lo
     * mismo la hora del alias y el titular de una cuenta, que se unen aparte.
     */
    private fun validarTabla(nombre: String, t: JsonElement, maximoActualizado: Long, anterior: Boolean): TablaExportada {
        val obj = t as? JsonObject ?: throw ExportacionNoValida(NO_VALIDA)
        val columnas = (obj["columnas"] as? JsonArray ?: throw ExportacionNoValida(NO_VALIDA)).map {
            (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: throw ExportacionNoValida(NO_VALIDA)
        }
        val existentes = columnas(nombre)
        val traidas = columnas.toSet()
        val faltan = existentes.keys - traidas
        val seRellenan = anterior && faltan.all { existentes.getValue(it).seRellenaSola }
        if (traidas.size != columnas.size || !existentes.keys.containsAll(traidas) || (faltan.isNotEmpty() && !seRellenan)) {
            throw ExportacionNoValida(OTRA_VERSION)
        }
        val formas = columnas.map { existentes.getValue(it) }
        val horas = listOfNotNull(COL_ACTUALIZADO, Union.APARTE[nombre]?.hora).map { columnas.indexOf(it) }.filter { it >= 0 }
        val filas = (obj["filas"] as? JsonArray ?: throw ExportacionNoValida(NO_VALIDA)).map { f ->
            val fila = f as? JsonArray ?: throw ExportacionNoValida(NO_VALIDA)
            if (fila.size != columnas.size) throw ExportacionNoValida(NO_VALIDA)
            fila.forEachIndexed { i, v -> if (!valido(v, formas[i])) throw ExportacionNoValida(NO_VALIDA) }
            if (horas.any { ((fila[it] as? JsonPrimitive)?.longOrNull ?: 0L) > maximoActualizado }) {
                throw ExportacionNoValida(NO_VALIDA)
            }
            fila
        }
        return TablaExportada(columnas, filas)
    }

    private fun valido(v: JsonElement, columna: Columna): Boolean = when {
        v is JsonNull -> !columna.noNula
        v !is JsonPrimitive -> false
        columna.tipo.contains("INT") -> !v.isString && v.longOrNull != null
        columna.tipo.contains("TEXT") || columna.tipo.contains("CHAR") -> v.isString
        columna.tipo.contains("REAL") -> !v.isString && v.doubleOrNull != null
        else -> true
    }

    /** `datos.json` del ZIP, o el archivo entero si es un JSON suelto. Con tope de tamaño por entrada. */
    private fun leerDatos(entrada: BufferedInputStream): String {
        entrada.mark(4)
        val firma = ByteArray(2)
        val n = entrada.read(firma)
        entrada.reset()
        if (n == 2 && firma[0] == 'P'.code.toByte() && firma[1] == 'K'.code.toByte()) {
            // Se lee el ZIP entero y tienen que estar todas sus entradas: así un archivo cortado o dañado (CRC de cada
            // entrada) se rechaza aunque `datos.json` esté completo.
            var datos: String? = null
            val vistas = HashSet<String>()
            ZipInputStream(entrada).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val contenido = leerConTope(zip)
                    vistas += e.name
                    if (e.name == DATOS) datos = contenido
                }
            }
            if (!vistas.containsAll(ENTRADAS)) throw ExportacionNoValida(NO_VALIDA)
            return datos ?: throw ExportacionNoValida(NO_VALIDA)
        }
        return leerConTope(entrada)
    }

    private fun leerConTope(entrada: InputStream): String = leerBytesConTope(entrada).toString(Charsets.UTF_8)

    private fun leerBytesConTope(entrada: InputStream): ByteArray {
        val salida = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = entrada.read(buffer)
            if (n < 0) break
            total += n
            if (total > TAMANO_MAXIMO) throw ExportacionNoValida(NO_VALIDA)
            salida.write(buffer, 0, n)
        }
        return salida.toByteArray()
    }

    /** Hasta [n] bytes, menos si el archivo es más corto (`readNBytes` no está en Android 11). */
    private fun InputStream.readNBytesCompat(n: Int): ByteArray {
        val bytes = ByteArray(n)
        var leidos = 0
        while (leidos < n) {
            val r = read(bytes, leidos, n - leidos)
            if (r < 0) break
            leidos += r
        }
        return bytes.copyOf(leidos)
    }

    companion object {
        const val FORMATO = "cartera-conjunta-exportacion"
        const val VERSION = 1
        const val DATOS = "datos.json"
        const val TIPO_MIME = "application/zip"

        /** El de una exportación con contraseña: ya no es un ZIP que se pueda abrir. */
        const val TIPO_MIME_CIFRADA = "application/octet-stream"

        /** Lo más corta que puede ser la contraseña de una copia. */
        const val CONTRASENA_MINIMA = 8
        private const val CARPETA_CSV = "csv/"
        private val ENTRADAS = listOf(DATOS) + CsvExportacion.TODOS.map { CARPETA_CSV + it.archivo }
        private const val TAMANO_MAXIMO = 200L * 1024 * 1024
        private const val UN_DIA_MS = 24L * 60 * 60 * 1000
        private const val COL_ACTUALIZADO = "actualizado_en"

        /** Internas de Android y Room, y el registro de tareas de este móvil. */
        private val EXCLUIDAS = setOf("android_metadata", "room_master_table", "sync_runs")

        // Textos fijos de error (se muestran tal cual en Ajustes).
        const val NO_VALIDA = "El archivo no es una exportación de Cartera conjunta o está dañado."
        const val MAS_NUEVA = "La exportación es de una versión más nueva de la app: actualízala antes de restaurar."
        const val OTRA_VERSION = "La exportación no encaja con esta versión de la app."
        const val NO_SE_PUDO = "No se pudo restaurar la exportación. Los datos de este móvil no han cambiado."
        const val CONTRASENA_INCORRECTA = "Esa contraseña no abre la copia. Revisadla y volved a probar."
        const val CIFRADA_DANADA =
            "La contraseña es la buena, pero el archivo está cortado o dañado. Volved a copiarlo de donde lo guardasteis. Los datos de este móvil no han cambiado."
    }
}

private fun valorJson(c: Cursor, i: Int): JsonElement = when (c.getType(i)) {
    Cursor.FIELD_TYPE_NULL -> JsonNull
    Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(c.getLong(i))
    Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(c.getDouble(i))
    Cursor.FIELD_TYPE_STRING -> JsonPrimitive(c.getString(i))
    // Ninguna tabla guarda binarios.
    else -> throw IllegalStateException("Columna binaria no prevista")
}

private fun poner(v: ContentValues, columna: String, valor: JsonElement) {
    if (valor is JsonNull) {
        v.putNull(columna)
        return
    }
    val p = valor as JsonPrimitive
    when {
        p.isString -> v.put(columna, p.content)
        p.longOrNull != null -> v.put(columna, p.longOrNull)
        p.doubleOrNull != null -> v.put(columna, p.doubleOrNull)
        else -> throw ExportacionNoValida(Copias.NO_VALIDA)
    }
}
