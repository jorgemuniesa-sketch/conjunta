package es.carteraconjunta.app.sincronizacion

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.RoomDatabase
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import es.carteraconjunta.core.seguridad.EntradaSecreto
import es.carteraconjunta.core.seguridad.Secretos
import es.carteraconjunta.core.sincronizacion.DatosSincronizacion
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.IdMovil
import es.carteraconjunta.core.sincronizacion.MarcaDeAgua
import es.carteraconjunta.core.sincronizacion.Registro
import es.carteraconjunta.core.sincronizacion.Secreto
import es.carteraconjunta.core.sincronizacion.Union
import java.util.concurrent.ConcurrentHashMap

/**
 * [DatosSincronizacion] sobre Room y el almacén de secretos. Lee y escribe las [TABLAS_SINCRONIZADAS] de forma
 * genérica con SQL, a partir de la forma real de cada tabla, y aplica lo recibido en una sola transacción.
 *
 * [alCambiar] se llama tras aplicar algún cambio (en la app, `alCambiarMovimientos`) y [alRecibir], con la hora más
 * alta de lo aplicado, para que lo que se cambie aquí después quede por encima. [horaDeCambios] es la hora con la que
 * este móvil sella sus cambios (`AppConjunta.ahora`), para el corte de lo que se envía ([corteDeEnvio]).
 */
class DatosRoom(
    private val db: RoomDatabase,
    private val secretos: Secretos,
    private val emparejados: Emparejados,
    private val idPropio: () -> String,
    private val alRecibir: (Long) -> Unit = {},
    private val horaDeCambios: (() -> Long)? = null,
    private val alCambiar: () -> Unit = {},
) : DatosSincronizacion {

    private val descripciones = ConcurrentHashMap<String, DescripcionTabla>()

    private val sql: SupportSQLiteDatabase get() = db.openHelper.writableDatabase

    /** Versión de la base de datos: los dos móviles solo se pasan cambios si tienen la misma. */
    val versionEsquema: Int get() = sql.version

    private fun descripcion(tabla: String): DescripcionTabla? {
        if (tabla !in TABLAS_SINCRONIZADAS) return null
        return descripciones.getOrPut(tabla) { DescripcionTabla.leer(sql, tabla) }
    }

    /**
     * Lo que se envía se lee tabla a tabla, sin una foto de toda la base de datos, y la lectura de un banco, el recálculo
     * o una categoría puesta a mano pueden guardar a la vez. Además, un cambio se sella antes de esperar su turno para
     * guardarse: uno sellado antes puede guardarse después de otro. El otro móvil solo avanza su marca de este hasta la
     * hora de ahora menos [MARGEN_ENVIO_MS]; lo de después le vuelve a llegar la siguiente vez (unirlo otra vez no cambia
     * nada) y no se pierde.
     */
    override fun corteDeEnvio(): Long? = horaDeCambios?.invoke()?.let { it - MARGEN_ENVIO_MS }

    override fun registrosDesde(marca: MarcaDeAgua): Sequence<Registro> = sequence {
        val id = idPropio()
        // Tabla a tabla, para no tener toda la base de datos en memoria a la vez ni un cursor abierto mientras se envía.
        for (tabla in TABLAS_SINCRONIZADAS) {
            val d = checkNotNull(descripcion(tabla))
            val (donde, args) = filtro(marca, tabla)
            val lista = ArrayList<Registro>()
            sql.query(SimpleSQLiteQuery("SELECT * FROM `$tabla`$donde", args)).use { c ->
                while (c.moveToNext()) lista += d.aRegistro(c, id)
            }
            yieldAll(lista)
        }
    }

    /**
     * Lo que puede faltarle al otro según su marca: por cada origen que conoce, lo de su marca en adelante; de los
     * orígenes que no conoce, todo. Devuelve de más (nunca de menos): la sincronización vuelve a filtrar.
     *
     * En las tablas con campos que se unen aparte (el alias y el titular de `accounts`, la categoría puesta a mano de
     * `movements`) una fila también viaja por el cambio de esos campos, que lleva su propia hora y su propio origen: se
     * devuelven las que tienen ese cambio en la marca o después, con la misma regla.
     */
    private fun filtro(marca: MarcaDeAgua, tabla: String): Pair<String, Array<Any?>> {
        if (marca.porOrigen.isEmpty()) return "" to emptyArray()
        // Dos móviles dan dos orígenes; una marca con muchos más no es de esta app.
        if (marca.porOrigen.size > MAXIMO_ORIGENES) throw EsquemaDistinto()
        val partes = ArrayList<String>()
        val args = ArrayList<Any?>()
        partes += "`$COL_ORIGEN` NOT IN (" + marca.porOrigen.keys.joinToString(",") { "?" } + ")"
        args.addAll(marca.porOrigen.keys)
        for ((origen, desde) in marca.porOrigen) {
            partes += "(`$COL_ORIGEN` = ? AND `$COL_ACTUALIZADO` >= ?)"
            args += origen
            args += desde
        }
        Union.APARTE[tabla]?.let { g ->
            partes += "(`${g.hora}` > 0 AND `${g.origen}` NOT IN (" + marca.porOrigen.keys.joinToString(",") { "?" } + "))"
            args.addAll(marca.porOrigen.keys)
            for ((origen, desde) in marca.porOrigen) {
                partes += "(`${g.origen}` = ? AND `${g.hora}` >= ?)"
                args += origen
                args += desde
            }
        }
        return " WHERE " + partes.joinToString(" OR ") to args.toTypedArray()
    }

    override fun leer(tabla: String, clave: String): Registro? {
        val d = descripcion(tabla) ?: return null
        return leer(d, clave)
    }

    private fun leer(d: DescripcionTabla, clave: String): Registro? {
        val valores = d.decodificarClave(clave)
        return sql.query(SimpleSQLiteQuery("SELECT * FROM `${d.nombre}` WHERE ${d.dondeClave}", valores.toTypedArray())).use { c ->
            if (c.moveToFirst()) d.aRegistro(c, idPropio()) else null
        }
    }

    /**
     * Hasta dónde se conoce lo del otro. Con la base vacía no se conoce nada, diga lo que diga la marca guardada: si Android
     * la borra por estar dañada, la marca sigue en el almacén y el otro no volvería a mandar lo de antes.
     */
    override fun marcaDeAgua(idOtro: String): MarcaDeAgua = if (vacia()) MarcaDeAgua() else emparejados.marcaDeAgua(idOtro)

    private fun vacia(): Boolean =
        sql.query("SELECT EXISTS(SELECT 1 FROM accounts) OR EXISTS(SELECT 1 FROM movements)").use { it.moveToFirst() && it.getInt(0) == 0 }

    override fun secretos(): Map<String, Secreto> {
        val id = idPropio()
        // Los secretos de antes de la fase 7 no tienen origen: se envían como de este móvil y con su hora (0).
        return secretos.compartidos().mapValues { (_, e) ->
            Secreto(e.valor, e.actualizadoEn, e.origen.takeIf(IdMovil::valido) ?: id, e.borrado)
        }
    }

    /**
     * Guarda en una transacción de Room los registros y, dentro de ella y al final, los secretos: si algo falla no
     * queda nada a medias. La marca de agua se guarda después de confirmar la transacción; si eso fallara, la próxima
     * vez el otro reenvía lo mismo y la unión no cambia nada.
     *
     * Cada registro se une con la fila que haya ([Union.unir]): casi siempre gana uno entero, y en `accounts` el alias y
     * el titular se toman de quien los cambió más tarde y el resto de quien leyó el banco más tarde.
     */
    override fun aplicar(idOtro: String, registros: List<Registro>, secretos: Map<String, Secreto>, marca: MarcaDeAgua) {
        // Fechas de cambio imposibles (más de un día en el futuro) harían ganar una fila para siempre: se rechaza todo.
        // Cuenta también la hora de lo que se une aparte (el alias de una cuenta, la categoría puesta a mano), que gana por
        // su cuenta. Una hora negativa no es de esta app; una en el futuro es de un reloj mal puesto, y se dice así.
        if (registros.any { it.actualizadoEn < 0 } || secretos.values.any { it.actualizadoEn < 0 }) throw EsquemaDistinto()
        val limite = System.currentTimeMillis() + UN_DIA_MS
        if (registros.any { it.horaMasAlta > limite } || secretos.values.any { it.actualizadoEn > limite }) throw ErrorSincronizacion.RelojMalPuesto()
        var cambiados = 0
        db.runInTransaction {
            val base = sql
            for (r in registros) {
                val d = descripcion(r.tabla) ?: throw EsquemaDistinto()
                // Se vuelve a unir aquí con lo que hay ahora: otra parte de la app pudo cambiar la fila desde que se unió.
                val actual = leer(d, r.clave)
                val unido = if (actual == null) r else Union.unir(actual, r)
                if (unido == actual) continue
                if (escribir(base, d, unido, existe = actual != null)) cambiados++
            }
            // Igual con las claves: una importada aquí mientras tanto es más nueva y se queda.
            val ganan = Union.unirSecretos(this.secretos(), secretos)
            if (ganan.isNotEmpty()) {
                this.secretos.aplicarCompartidos(
                    ganan.mapValues { (_, s) -> EntradaSecreto(if (s.borrado) "" else s.valor, s.actualizadoEn, s.origen, s.borrado) },
                )
            }
        }
        emparejados.guardarMarca(idOtro, marca)
        registros.maxOfOrNull { it.horaMasAlta }?.let(alRecibir)
        if (cambiados > 0) alCambiar()
    }

    /** Escribe [r]. Devuelve false si no se escribe por chocar con un índice único y perder ante la fila local. */
    private fun escribir(base: SupportSQLiteDatabase, d: DescripcionTabla, r: Registro, existe: Boolean): Boolean {
        val valores = d.valores(r)
        if (!resolverUnicos(base, d, r, valores)) return false
        if (existe) {
            base.update(d.nombre, CONFLICTO_ABORTAR, valores, d.dondeClave, d.decodificarClave(r.clave).toTypedArray())
        } else {
            d.completar(valores)
            base.insert(d.nombre, CONFLICTO_ABORTAR, valores)
        }
        return true
    }

    /**
     * Si [r] choca con otra fila en un índice único (dos móviles que conectaron la misma cuenta antes de emparejarse),
     * se queda la que gana según la unión, igual en los dos móviles: si gana [r], la otra fila se quita; si no, [r] no
     * se guarda.
     */
    private fun resolverUnicos(base: SupportSQLiteDatabase, d: DescripcionTabla, r: Registro, valores: ContentValues): Boolean {
        val propia = d.decodificarClave(r.clave)
        for (unico in d.unicos) {
            if (unico.any { !valores.containsKey(it) || valores.get(it) == null }) continue
            val donde = unico.joinToString(" AND ") { "`$it` = ?" } + " AND NOT (${d.dondeClave})"
            val args = unico.map { valores.get(it) } + propia
            val choques = base.query(SimpleSQLiteQuery("SELECT * FROM `${d.nombre}` WHERE $donde", args.toTypedArray())).use { c ->
                buildList { while (c.moveToNext()) add(d.aRegistro(c, idPropio())) }
            }
            for (otra in choques) {
                if (!Union.gana(r, otra)) return false
            }
            for (otra in choques) {
                base.delete(d.nombre, d.dondeClave, d.decodificarClave(otra.clave).toTypedArray())
            }
        }
        return true
    }

    companion object {
        private const val CONFLICTO_ABORTAR = SQLiteDatabase.CONFLICT_ABORT

        /**
         * Lo más que puede pasar entre que un cambio se sella y se guarda: lo que tarda la transacción más larga que
         * le haga esperar (aplicar una sincronización grande, un recálculo de todos los movimientos). Con holgura.
         */
        const val MARGEN_ENVIO_MS = 5 * 60_000L
    }
}

private const val UN_DIA_MS = 24 * 60 * 60_000L
private const val MAXIMO_ORIGENES = 16
