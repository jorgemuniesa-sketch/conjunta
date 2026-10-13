package es.carteraconjunta.app.sincronizacion

import android.content.ContentValues
import android.database.Cursor
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.seguridad.AlmacenSecretos
import es.carteraconjunta.core.seguridad.CifradorAesGcm
import es.carteraconjunta.core.seguridad.Secretos
import es.carteraconjunta.core.seguridad.Soporte
import es.carteraconjunta.core.sincronizacion.ResultadoSincronizacion
import es.carteraconjunta.core.sincronizacion.Rol
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator

/** Un móvil de prueba: base de datos en memoria, secretos en memoria y su sincronizador. Datos siempre inventados. */
class Movil(val id: String, origenSecretos: String = id) {
    val db: BaseDatos = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()

    @Volatile
    var reloj = 1_000L

    private val clave = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val almacen = AlmacenSecretos(CifradorAesGcm({ clave }), Memoria(), { origenSecretos }, { reloj })
    val secretos = Secretos(almacen) { "2026-10-02" }
    val emparejados = Emparejados(secretos)

    @Volatile
    var avisosDeCambio = 0
    val datos = DatosRoom(db, secretos, emparejados, { id }) { avisosDeCambio++ }
    val sincronizador = Sincronizador(datos, emparejados, { id }, { reloj })

    val sql: SupportSQLiteDatabase get() = db.openHelper.writableDatabase

    fun insertar(tabla: String, valores: Map<String, Any?>) {
        val v = ContentValues()
        for ((k, valor) in valores) {
            when (valor) {
                null -> v.putNull(k)
                is String -> v.put(k, valor)
                is Long -> v.put(k, valor)
                is Int -> v.put(k, valor)
                is Boolean -> v.put(k, if (valor) 1 else 0)
                else -> error("tipo no previsto")
            }
        }
        sql.insert(tabla, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE, v)
    }

    /** Todas las filas de [tabla] con todas sus columnas, en orden de clave: para comparar dos móviles. */
    fun volcar(tabla: String): List<Map<String, Any?>> {
        val orden = if (tabla in TABLAS_SINCRONIZADAS) DescripcionTabla.leer(sql, tabla).clave.joinToString(",") { "`$it`" } else "1"
        return sql.query("SELECT * FROM `$tabla` ORDER BY $orden").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add((0 until c.columnCount).associate { i -> c.getColumnName(i) to valor(c, i) })
                }
            }
        }
    }

    fun cerrar() = db.close()

    private fun valor(c: Cursor, i: Int): Any? = when (c.getType(i)) {
        Cursor.FIELD_TYPE_NULL -> null
        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
        else -> c.getString(i)
    }

    private class Memoria : Soporte {
        @Volatile
        var datos: ByteArray? = null
        override fun leer() = datos
        override fun escribir(datos: ByteArray) {
            this.datos = datos
        }
        override fun borrar() {
            datos = null
        }
    }
}

/**
 * Filas inventadas para cualquier tabla que viaja, a partir de su forma real: [n] distingue filas; con [conNulos],
 * las columnas que admiten null van a null.
 */
fun filaInventada(movil: Movil, tabla: String, n: Int, actualizadoEn: Long, origen: String, borrado: Boolean = false, conNulos: Boolean = false): Map<String, Any?> {
    val d = DescripcionTabla.leer(movil.sql, tabla)
    val fila = LinkedHashMap<String, Any?>()
    d.clave.forEachIndexed { i, col -> fila[col] = "$tabla-$col-$n-$i" }
    d.datos.forEachIndexed { i, col ->
        fila[col.nombre] = when {
            conNulos && !col.noNula -> null
            col.tipo.contains("INT") -> (n * 1000L + i) * if (i % 2 == 0) 1 else -1
            col.nombre in COLUMNAS_DECIMALES -> "$n.456789"
            else -> "${col.nombre} ñ «$n» 123.456789"
        }
    }
    fila[COL_ACTUALIZADO] = actualizadoEn
    fila[COL_ORIGEN] = origen
    fila[COL_BORRADO] = borrado
    return fila
}

/**
 * [a] y [b], ya emparejados, se sincronizan como en la wifi de casa: una sola conexión con los cambios en los dos
 * sentidos. [b] la abre, como si tuviera el id menor. Devuelve lo que vio cada uno; si falla, lanza.
 */
fun sincronizarJuntos(a: Movil, b: Movil): Pair<ResultadoSincronizacion, ResultadoSincronizacion> {
    val (ca, cb) = CanalEnCola.par(Int.MAX_VALUE)
    val (ra, rb) = enParalelo(
        { ca.cerrar(); cb.cerrar() },
        { a.sincronizador.sincronizar(ca, Rol.RESPONDEDOR, Via.WIFI) },
        { b.sincronizador.sincronizar(cb, Rol.INICIADOR, Via.WIFI) },
    )
    return ra.getOrThrow() to rb.getOrThrow()
}

/** Ejecuta [a] y [b] a la vez; si uno falla, [alFallar] corta el canal para que el otro no se quede esperando. */
fun <A, B> enParalelo(alFallar: () -> Unit, a: () -> A, b: () -> B): Pair<Result<A>, Result<B>> {
    val hilos = Executors.newFixedThreadPool(2)
    try {
        fun <T> lanzar(f: () -> T) = hilos.submit(
            Callable {
                try {
                    f()
                } catch (e: Throwable) {
                    alFallar()
                    throw e
                }
            },
        )
        val fa = lanzar(a)
        val fb = lanzar(b)
        return esperar(fa) to esperar(fb)
    } finally {
        hilos.shutdownNow()
    }
}

private fun <T> esperar(f: java.util.concurrent.Future<T>): Result<T> = try {
    Result.success(f.get(60, TimeUnit.SECONDS))
} catch (e: ExecutionException) {
    Result.failure(e.cause ?: e)
}
