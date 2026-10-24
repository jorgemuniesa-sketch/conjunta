package es.carteraconjunta.app.datos

import android.content.Context
import androidx.core.content.edit
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.banco.NormalizarMovimientos
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.modelo.Categoria
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

/**
 * Arreglos de datos que se ejecutan una sola vez al actualizar la app, cada uno con su marca en las preferencias.
 */
object Reparaciones {

    private const val PREFS = "reparaciones"
    private const val DIA_MS = 24 * 60 * 60_000L

    /**
     * Devuelve si ha cambiado algo (y por tanto hay que recalcular categorías y compras). Quien llama, tras recalcular,
     * avisa con [recalculado]: hasta entonces cada arranque vuelve a pedir el recálculo, porque si Android cierra la app
     * en medio (el primero tras actualizar es largo) las categorías se quedarían con las reglas de antes.
     */
    suspend fun aplicar(context: Context, db: BaseDatos, origen: String, ahora: Long): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pendienteAntes = leerRecalculos(context).pendiente
        var cambios = pendienteAntes
        // Si queda alguna por hacer, el recálculo se apunta antes de tocar nada: las de abajo confirman sus cambios en
        // Room antes que su marca, y si Android cierra la app entre medias la siguiente vez ya no encontrarían nada que
        // cambiar (los duplicados ya no están) y el recálculo se perdería. Si al final nada cambia, se quita.
        val pedido = if (!pendienteAntes && MARCAS.any { !prefs.getBoolean(it, false) }) pedirRecalculo(context) else null
        // Las marcas se guardan todas juntas al final, en una sola escritura: cada reparación se puede repetir sin
        // cambiar nada, así que si Android cierra la app antes, la siguiente vez solo se vuelve a mirar.
        val marcas = prefs.edit()
        if (!prefs.getBoolean(DUPLICADOS_TRANSACTION_ID, false)) {
            cambios = quitarDuplicadosPorTransactionId(db, origen, ahora) || cambios
            marcas.putBoolean(DUPLICADOS_TRANSACTION_ID, true)
        }
        if (!prefs.getBoolean(PAGINAS_REPETIDAS, false)) {
            cambios = quitarDuplicadosPorPaginasRepetidas(db) || cambios
            marcas.putBoolean(PAGINAS_REPETIDAS, true)
        }
        if (!prefs.getBoolean(COMPRAS_DIA_DE_EJECUCION, false)) {
            // Nada que borrar: basta con volver a deducir las compras con las reglas nuevas, y quien llama lo hace. Sin
            // compras guardadas (una instalación nueva) no hay nada que rehacer.
            cambios = hayCompras(db) || cambios
            marcas.putBoolean(COMPRAS_DIA_DE_EJECUCION, true)
        }
        if (!prefs.getBoolean(CATEGORIAS_AMPLIADAS, false)) {
            // Tampoco hay nada que borrar: el recálculo siembra las palabras clave nuevas y vuelve a categorizar todo con
            // las reglas de ahora, sin tocar lo puesto a mano. Solo si el móvil ya tenía sembradas las de antes: en una
            // instalación nueva no hay nada que rehacer.
            cambios = faltanReglasDeFabrica(db) || cambios
            marcas.putBoolean(CATEGORIAS_AMPLIADAS, true)
        }
        if (!prefs.getBoolean(COMPRAS_POR_CONCEPTO, false)) {
            // Igual: las compras guardadas y los planes detectados se vuelven a deducir una vez con las reglas nuevas.
            cambios = hayCompras(db) || cambios
            marcas.putBoolean(COMPRAS_POR_CONCEPTO, true)
        }
        if (!prefs.getBoolean(TODAS_LAS_CATEGORIAS, false)) {
            // Tampoco hay nada que borrar: el recálculo siembra las palabras de fábrica de las categorías nuevas, retira las
            // que cambiaron de categoría, pone a cada palabra la prioridad de su categoría y vuelve a categorizar todo, sin
            // tocar lo puesto a mano. Solo si el móvil ya tenía palabras sembradas: en una instalación nueva no hay nada.
            cambios = hayReglas(db) || cambios
            marcas.putBoolean(TODAS_LAS_CATEGORIAS, true)
        }
        if (!prefs.getBoolean(BIZUM_A_BIZUM, false)) {
            // Nada que borrar: el recálculo pone en Bizum los Bizum guardados con la categoría de antes, sin tocar lo
            // puesto a mano. Solo si el móvil ya había categorizado (tiene palabras sembradas): en una instalación nueva
            // no hay nada.
            cambios = hayReglas(db) || cambios
            marcas.putBoolean(BIZUM_A_BIZUM, true)
        }
        if (!prefs.getBoolean(TRASPASOS_REPARTIDOS, false)) {
            // Nada que borrar: el recálculo vuelve a emparejar los traspasos con las reglas nuevas, sin tocar lo puesto a
            // mano. Solo si el móvil ya había categorizado.
            cambios = hayReglas(db) || cambios
            marcas.putBoolean(TRASPASOS_REPARTIDOS, true)
        }
        if (!prefs.getBoolean(CUENTA_OTRA_PARTE, false)) {
            // La lectura de los bancos guarda ahora la cuenta de la otra parte (`counterparty_account`), que decide si una
            // transferencia es un traspaso o va fuera de la app. Cada cuenta se relee entera una vez ([faltaReleer]) para
            // rellenarla en lo ya guardado, y ya se recategoriza: el nombre «Transferencia interna» ya no impide un traspaso.
            marcas.putBoolean(RELEER_ENTERAS, true)
            cambios = hayReglas(db) || cambios
            marcas.putBoolean(CUENTA_OTRA_PARTE, true)
        }
        if (!prefs.getBoolean(PRESUPUESTOS_HOGAR, false)) {
            // Solo cambian presupuestos: no hay nada que recalcular.
            presupuestosDeHogarASuministros(db, origen, ahora)
            marcas.putBoolean(PRESUPUESTOS_HOGAR, true)
        }
        if (MARCAS.any { !prefs.getBoolean(it, false) }) marcas.commit()
        if (cambios) {
            if (pedido == null) pedirRecalculo(context)
        } else if (pedido != null) {
            recalculado(context, pedido)
        }
        return cambios
    }

    /**
     * Apunta, antes de empezar, que hay que recategorizar y volver a deducir las compras (lo hace
     * `AppConjunta.alCambiarMovimientos`): si Android cierra la app antes de terminar, el siguiente arranque lo repite
     * ([aplicar] devuelve true). Devuelve el número de este pedido, para [recalculado].
     */
    fun pedirRecalculo(context: Context): Long = synchronized(candadoRecalculos) {
        val numero = leerRecalculos(context).pedidos + 1
        escribirRecalculos(context, EstadoRecalculos(numero, pendiente = true))
        numero
    }

    /** El último pedido de recálculo apuntado ([pedirRecalculo]). */
    fun pedidos(context: Context): Long = synchronized(candadoRecalculos) { leerRecalculos(context).pedidos }

    /**
     * Ha terminado un recálculo que empezó con los pedidos apuntados hasta [hasta] (ver [pedidos]). Si mientras tanto se
     * ha pedido otro (otra lectura del banco que espera su turno), sigue pendiente: si Android cierra la app antes, el
     * siguiente arranque lo hace.
     */
    fun recalculado(context: Context, hasta: Long) = synchronized(candadoRecalculos) {
        val estado = leerRecalculos(context)
        if (estado.pendiente && estado.pedidos <= hasta) escribirRecalculos(context, EstadoRecalculos(estado.pedidos, pendiente = false))
    }

    /** El recálculo que pidió [aplicar] ha terminado: el siguiente arranque ya no lo repite. */
    fun recalculado(context: Context) = recalculado(context, Long.MAX_VALUE)

    /** Cuántos recálculos se han pedido en este móvil: [recalculado] solo quita la marca si no ha llegado otro después. */
    private const val PEDIDOS = "recalculos_pedidos"

    private const val PRESUPUESTOS_HOGAR = "presupuestos_hogar_a_suministros_v1"

    /** Las marcas de todas las reparaciones: si falta alguna, [aplicar] tiene algo que hacer. */
    private val MARCAS by lazy {
        listOf(
            DUPLICADOS_TRANSACTION_ID, PAGINAS_REPETIDAS, COMPRAS_DIA_DE_EJECUCION, CATEGORIAS_AMPLIADAS, COMPRAS_POR_CONCEPTO,
            TODAS_LAS_CATEGORIAS, BIZUM_A_BIZUM, TRASPASOS_REPARTIDOS, PRESUPUESTOS_HOGAR, CUENTA_OTRA_PARTE,
        )
    }

    private const val CUENTA_OTRA_PARTE = "cuenta_otra_parte_v1"

    /** Si hay que releer enteras, una vez, las cuentas que aún no estén en [RELEIDAS]. */
    private const val RELEER_ENTERAS = "releer_enteras_cuenta_otra_parte"
    private const val RELEIDAS = "releidas_cuenta_otra_parte"

    /** Si la cuenta [cuentaId] tiene que leerse entera (90 días) en la siguiente lectura de este móvil. */
    fun faltaReleer(context: Context, cuentaId: String): Boolean = synchronized(candadoRelectura) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getBoolean(RELEER_ENTERAS, false) && cuentaId !in prefs.getStringSet(RELEIDAS, emptySet()).orEmpty()
    }

    /** La cuenta [cuentaId] ya se ha leído entera: las siguientes lecturas vuelven a ser las de siempre. */
    fun releida(context: Context, cuentaId: String) = synchronized(candadoRelectura) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hechas = prefs.getStringSet(RELEIDAS, emptySet()).orEmpty()
        if (cuentaId !in hechas) prefs.edit(commit = true) { putStringSet(RELEIDAS, hechas + cuentaId) }
    }

    /** Para leer y cambiar de una en una las cuentas releídas ([releida]). */
    private val candadoRelectura = Any()

    /**
     * Los recálculos pedidos y si queda uno por hacer, en un archivo propio («12 1») y no en las preferencias: se pide
     * uno con cada cambio de movimientos, desde varios hilos, y escribir aquí no pasa por la cola de escrituras de
     * SharedPreferences. En las pruebas, esa cola se queda a veces esperando para siempre una escritura que Robolectric
     * descarta al pasar de una prueba a otra, y quien la esperaba con el candado cogido dejaba colgados a todos los
     * demás. Se escribe entero en un temporal, se lleva al disco y se cambia de nombre: nunca queda a medias.
     */
    private class EstadoRecalculos(val pedidos: Long, val pendiente: Boolean)

    private val candadoRecalculos = Any()

    private fun archivoRecalculos(context: Context) = File(context.noBackupFilesDir, ARCHIVO_RECALCULOS)

    private fun leerRecalculos(context: Context): EstadoRecalculos {
        val partes = runCatching { archivoRecalculos(context).takeIf { it.isFile }?.readText() }.getOrNull()?.trim()?.split(' ')
        val pedidos = partes?.getOrNull(0)?.toLongOrNull()
        if (pedidos != null) return EstadoRecalculos(pedidos, partes.getOrNull(1) == "1")
        // Hasta esta versión iba en las preferencias: lo que quedase apuntado ahí sigue contando.
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return EstadoRecalculos(prefs.getLong(PEDIDOS, 0), prefs.getBoolean(RECALCULO_PENDIENTE, false))
    }

    private fun escribirRecalculos(context: Context, estado: EstadoRecalculos) {
        val archivo = archivoRecalculos(context)
        archivo.parentFile?.mkdirs()
        val temporal = File(archivo.parentFile, "$ARCHIVO_RECALCULOS.tmp")
        val texto = "${estado.pedidos} ${if (estado.pendiente) 1 else 0}".toByteArray()
        FileOutputStream(temporal).use { salida ->
            salida.write(texto)
            salida.fd.sync()
        }
        if (!temporal.renameTo(archivo)) {
            FileOutputStream(archivo).use { salida ->
                salida.write(texto)
                salida.fd.sync()
            }
            temporal.delete()
        }
    }

    private const val ARCHIVO_RECALCULOS = "recalculos-pendientes"

    /**
     * Ajuste compartido con la hora desde la que un presupuesto de `hogar` es ya el de Hogar (muebles, limpieza…) y no
     * el de «Hogar y suministros». Lo deja el primer móvil que pasa los presupuestos y viaja al otro.
     */
    const val AJUSTE_HOGAR_DESDE = "presupuestos.hogar_desde"

    /**
     * Ajuste compartido que avisa de que el presupuesto de `hogar` de una vista (`presupuestos.hogar_revisar:<vista>`) no
     * se ha pasado a luz, agua y gas porque esa vista ya tenía uno: es de cuando Hogar incluía los suministros.
     */
    const val AJUSTE_HOGAR_REVISAR = "presupuestos.hogar_revisar:"

    /**
     * Hasta la versión 3, cuarta tanda, «Hogar y suministros» (`hogar`) era la luz, el agua, el gas y la casa; ahora la luz,
     * el agua y el gas son `suministros` y `hogar` es solo Hogar. Lo que solía presupuestarse en `hogar` eran los
     * suministros, así que cada presupuesto vivo de `hogar` de antes de este cambio pasa a `suministros`, una sola vez:
     *
     * - **De antes.** Los sellados antes de [AJUSTE_HOGAR_DESDE], que deja el primer móvil que lo hace (si no lo hay, ahora)
     *   y viaja al otro: un presupuesto de Hogar creado después en cualquiera de los dos no se mueve.
     * - **Mismo id.** Cada tramo pasa al id de `suministros` de su vista y su mes (`Presupuestos.id`), con el mismo límite,
     *   y el de `hogar` se marca borrado; los dos se sellan ahora con este móvil. Si los dos móviles lo hacen antes de
     *   pasarse los cambios, dejan las mismas filas y la unión se queda con una de ellas, igual en los dos.
     * - **Si la vista ya tenía Luz, agua y gas** (alguien lo puso tras la cuarta tanda), no se suma ni se duplica: el de
     *   `hogar` se queda como está y [AJUSTE_HOGAR_REVISAR] avisa en el editor para que alguien lo revise.
     *
     * Devuelve cuántos tramos ha pasado.
     */
    internal suspend fun presupuestosDeHogarASuministros(db: BaseDatos, origen: String, ahora: Long): Int = db.withTransaction {
        val sql = db.openHelper.writableDatabase
        val desde = sql.query("SELECT value FROM shared_settings WHERE id = ? AND borrado = 0", arrayOf<Any>(AJUSTE_HOGAR_DESDE))
            .use { c -> if (c.moveToFirst()) c.getString(0).toLongOrNull() else null }
        val corte = desde ?: ahora
        if (desde == null) guardarAjuste(sql, AJUSTE_HOGAR_DESDE, ahora.toString(), origen, ahora)
        class Tramo(val id: String, val scope: String, val importe: Long, val mes: String)
        val hogar = sql.query(
            "SELECT id, scope, amount_cents, desde FROM budgets WHERE category = ? AND borrado = 0 AND actualizado_en < ?",
            arrayOf<Any>(Categoria.HOGAR.id, corte),
        ).use { c -> buildList { while (c.moveToNext()) add(Tramo(c.getString(0), c.getString(1), c.getLong(2), c.getString(3))) } }
        if (hogar.isEmpty()) return@withTransaction 0
        val conSuministros = sql.query(
            "SELECT DISTINCT scope FROM budgets WHERE category = ? AND borrado = 0",
            arrayOf<Any>(Categoria.SUMINISTROS.id),
        ).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
        var pasados = 0
        for ((scope, tramos) in hogar.groupBy { it.scope }) {
            if (scope in conSuministros) {
                guardarAjuste(sql, AJUSTE_HOGAR_REVISAR + scope, tramos.maxBy { it.mes }.importe.toString(), origen, ahora)
                continue
            }
            for (t in tramos) {
                sql.execSQL(
                    "INSERT OR REPLACE INTO budgets (id, scope, category, amount_cents, desde, actualizado_en, origen, borrado) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, 0)",
                    arrayOf<Any>(idSuministros(scope, t.mes), scope, Categoria.SUMINISTROS.id, t.importe, t.mes, ahora, origen),
                )
                sql.execSQL("UPDATE budgets SET borrado = 1, actualizado_en = ?, origen = ? WHERE id = ?", arrayOf<Any>(ahora, origen, t.id))
                pasados++
            }
        }
        pasados
    }

    /** El id de `suministros` de la vista [scope] desde [mes], el mismo que daría `Presupuestos.id`. */
    private fun idSuministros(scope: String, mes: String): String = "$scope:${Categoria.SUMINISTROS.id}:$mes"

    private fun guardarAjuste(sql: SupportSQLiteDatabase, id: String, valor: String, origen: String, ahora: Long) = sql.execSQL(
        "INSERT OR REPLACE INTO shared_settings (id, value, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, 0)",
        arrayOf<Any>(id, valor, ahora, origen),
    )

    /** Una reparación pidió recalcular y aún no ha terminado ningún recálculo. */
    private const val RECALCULO_PENDIENTE = "recalculo_pendiente"

    /**
     * Desde la versión 3, cuarta tanda, hay 32 categorías (ocio, viajes, coche, vivienda, luz, agua y gas, ropa…) y las
     * palabras de fábrica se reparten entre ellas (ver *Categorías* en docs/PLAN.md). Al actualizar se recategoriza todo
     * una vez. Lo puesto a mano, las palabras vuestras (en su categoría de siempre: «hogar» sigue siendo hogar) y los
     * presupuestos no cambian.
     */
    private const val TODAS_LAS_CATEGORIAS = "todas_las_categorias_v1"

    /**
     * Desde la versión del 13 de octubre de 2026, todo Bizum, entre o salga, va a Bizum, y el que entra resta de los
     * gastos en vez de contar como ingreso (ver *Categorías*, regla 3 ter, en docs/PLAN.md). Hasta entonces un Bizum que
     * entraba iba a la categoría del gasto que más probablemente devolvía y uno con una palabra clave («CENA») iba a su
     * categoría. Al actualizar se recategoriza todo una vez; lo puesto a mano no cambia.
     */
    private const val BIZUM_A_BIZUM = "bizum_todo_a_bizum_v1"

    /**
     * Desde la versión del 16 de octubre de 2026, un traspaso puede repartirse entre varias cuentas vuestras (2.000 € de
     * la conjunta: 1.000 € a cada Trade Republic) y una transferencia interna de un banco solo se empareja con una cuenta
     * de ese banco (los 400 € a la cuenta de la hipoteca, fuera de la app, son un gasto). Hasta entonces los traspasos
     * guardados seguían como estaban hasta la siguiente lectura del banco: al actualizar se recategoriza todo una vez.
     */
    private const val TRASPASOS_REPARTIDOS = "traspasos_repartidos_v1"

    /** Si el móvil ya sembró palabras clave (de una versión anterior). */
    private fun hayReglas(db: BaseDatos): Boolean =
        db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM category_rules").use { c -> c.moveToFirst() && c.getInt(0) > 0 }

    /**
     * Desde la versión 3, tercera tanda, las categorías leen todo el texto del banco, hay muchas más palabras clave, un
     * Bizum que entra es una devolución y no un ingreso, y la app aprende de los cambios a mano (ver *Categorías* en
     * docs/PLAN.md). Al actualizar se recategoriza todo una vez; la descripción nueva de cada movimiento llega con la
     * siguiente lectura del banco, que reescribe los que relee.
     */
    private const val CATEGORIAS_AMPLIADAS = "categorias_ampliadas_v1"

    /** Si el móvil ya sembró palabras clave de fábrica y le faltan las de esta versión. */
    private fun faltanReglasDeFabrica(db: BaseDatos): Boolean {
        val hay = db.openHelper.writableDatabase.query("SELECT id FROM category_rules").use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }
        return hay.isNotEmpty() && ReglasIniciales.reglas.any { it.id !in hay }
    }

    /**
     * Desde la versión siguiente a la 1.0.123 cada inversión va sola a su ETF por lo que dice su concepto, y los planes
     * detectados reciben su ETF solos cuando no hay duda (ver *Compras automáticas de ETF* en docs/PLAN.md). Al arrancar se
     * vuelve a deducir una vez: lo elegido a mano se conserva y el otro móvil llega a lo mismo con los mismos datos.
     */
    private const val COMPRAS_POR_CONCEPTO = "compras_por_concepto_v1"

    /**
     * Hasta la 1.0.121 las compras de los planes eran del día del apunte del banco, con el cierre de ese día, y una compra
     * suelta compraba participaciones también con el euro de comisión. Desde la siguiente son del día en que Trade
     * Republic compró (ver *Compras automáticas de ETF* en docs/PLAN.md). Las compras guardadas se vuelven a deducir
     * una vez al arrancar: el recálculo solo reescribe las que cambian, y el otro móvil llega a lo mismo con los mismos
     * datos, así que no se pisan.
     */
    private const val COMPRAS_DIA_DE_EJECUCION = "compras_dia_de_ejecucion_v1"

    private fun hayCompras(db: BaseDatos): Boolean =
        db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM purchases WHERE borrado = 0").use { c ->
            c.moveToFirst() && c.getInt(0) > 0
        }

    private const val PAGINAS_REPETIDAS = "paginas_repetidas_v1"

    /**
     * Hasta la versión 1.0.47 Trade Republic devolvía la misma página una y otra vez y cada movimiento se guardaba
     * 30 veces (el máximo de páginas por lectura), cada copia con un hash distinto. En una cuenta donde todos los
     * grupos de movimientos idénticos tienen un tamaño múltiplo de un mismo número g ≥ 2, el número real de cada grupo
     * es su tamaño entre g: se conservan los que tienen el identificador que daría una lectura correcta (repetición
     * 1…real) y se borran del todo los demás, con las propuestas de plan y las compras sin ETF que salieron de ellos.
     */
    internal suspend fun quitarDuplicadosPorPaginasRepetidas(db: BaseDatos): Boolean = db.withTransaction {
        val sql = db.openHelper.writableDatabase
        class Fila(val cuenta: String, val id: String, val fecha: String, val importe: Long, val descripcion: String, val contraparte: String?)
        val filas = sql.query(
            "SELECT account_id, id, date, amount_cents, description, counterparty FROM movements " +
                "WHERE source = 'banco' AND id LIKE 'h:%' AND borrado = 0",
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(Fila(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getString(4), if (c.isNull(5)) null else c.getString(5)))
                }
            }
        }
        var borrados = 0
        for ((cuenta, deCuenta) in filas.groupBy { it.cuenta }) {
            val grupos = deCuenta.groupBy { listOf(it.fecha, it.importe.toString(), it.descripcion, it.contraparte.orEmpty()) }
            val g = grupos.values.map { it.size }.reduce(::mcd)
            if (g < 2) continue
            for (grupo in grupos.values) {
                val reales = grupo.size / g
                val f = grupo.first()
                // Una fecha que no se entiende no para la reparación de los demás: ese grupo se deja como está.
                val fecha = runCatching { LocalDate.parse(f.fecha) }.getOrNull() ?: continue
                val buenos = (1..reales).map {
                    NormalizarMovimientos.idPorHash(fecha, Dinero(f.importe), f.descripcion, f.contraparte, it)
                }.toSet()
                val conservar = grupo.filter { it.id in buenos }.map { it.id }.toSet()
                    .ifEmpty { grupo.map { it.id }.sorted().take(reales).toSet() }
                for (fila in grupo) {
                    if (fila.id in conservar) continue
                    sql.execSQL("DELETE FROM movements WHERE account_id = ? AND id = ?", arrayOf<Any>(cuenta, fila.id))
                    borrados++
                }
            }
        }
        if (borrados == 0) return@withTransaction false
        sql.execSQL("DELETE FROM plans WHERE source = 'detectado' AND isin IS NULL")
        sql.execSQL("DELETE FROM purchases WHERE isin IS NULL AND assigned_by = 'plan'")
        true
    }

    private fun mcd(a: Int, b: Int): Int = if (b == 0) a else mcd(b, a % b)

    private const val DUPLICADOS_TRANSACTION_ID = "duplicados_transaction_id_v1"

    /**
     * Hasta la versión 1.0.36 un movimiento sin `entry_reference` se identificaba por su `transaction_id`, que en
     * Trade Republic cambia en cada lectura: cada lectura volvía a guardar los mismos movimientos. Se marcan como
     * borrados los que tienen ese identificador (la siguiente lectura los vuelve a traer con uno estable), se fuerza a
     * esas cuentas a releer los últimos 90 días y se quitan las propuestas de plan y las compras sin ETF que salieron
     * de los duplicados (se vuelven a calcular solas).
     */
    internal suspend fun quitarDuplicadosPorTransactionId(db: BaseDatos, origen: String, ahora: Long): Boolean =
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            val cuentas = sql.query(
                "SELECT DISTINCT account_id FROM movements WHERE source = 'banco' AND id LIKE 'tx:%' AND borrado = 0",
            ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            if (cuentas.isEmpty()) return@withTransaction false
            sql.execSQL(
                "UPDATE movements SET borrado = 1, actualizado_en = ?, origen = ? " +
                    "WHERE source = 'banco' AND id LIKE 'tx:%' AND borrado = 0",
                arrayOf<Any>(ahora, origen),
            )
            val releer = ahora - 89 * DIA_MS
            for (cuenta in cuentas) {
                sql.execSQL("UPDATE accounts SET last_sync = ? WHERE id = ?", arrayOf<Any>(releer, cuenta))
            }
            // Las propuestas nunca se habían aceptado (sin ETF): se borran del todo para que se vuelvan a proponer bien.
            sql.execSQL("DELETE FROM plans WHERE source = 'detectado' AND isin IS NULL")
            sql.execSQL("DELETE FROM purchases WHERE isin IS NULL AND assigned_by = 'plan'")
            true
        }
}
