package es.carteraconjunta.app.avisos

import kotlinx.coroutines.flow.first
import es.carteraconjunta.app.destacados.recibosOcultos
import androidx.sqlite.db.SimpleSQLiteQuery
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.aModelo
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.presupuestos.RepositorioPresupuestos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.AvisoInteligente
import es.carteraconjunta.core.avisos.AvisosInteligentes
import es.carteraconjunta.core.avisos.DatosRevision
import es.carteraconjunta.core.avisos.Reparto
import es.carteraconjunta.core.avisos.TopeDiario
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** Lo que publica una revisión: un aviso suelto, o el de «Y N avisos más» con todas sus líneas de hoy. */
interface PublicadorInteligente {
    fun suelto(id: Int, titulo: String, texto: String): Boolean
    fun mas(id: Int, lineas: List<String>): Boolean
}

/**
 * La revisión de los avisos inteligentes: mira lo que ha llegado desde la anterior (los movimientos con `rowid` por
 * encima de la marca de [MemoriaInteligente]), aplica las reglas de core ([AvisosInteligentes]) y publica lo nuevo
 * con el tope del día ([TopeDiario]). Solo lee Room: no escribe en ninguna tabla ni sale a internet.
 *
 * - **Sin marca** (recién instalada o restaurada una copia) no avisa de nada: deja la marca arriba y da por dicho lo
 *   que ya pasa (un presupuesto al 90 %, una cuenta que acabaría en negativo).
 * - **El primer historial de una cuenta** (al conectar un banco o al emparejar los móviles) no avisa: lo que llega de
 *   una cuenta que aún no tenía movimientos aquí es su pasado. Y esa vez se callan también el saldo y los presupuestos.
 * - **Sin categoría** aún (la revisión llegó antes que el recálculo) un movimiento no se mira: la marca se queda antes
 *   de él y la siguiente revisión lo verá ya categorizado.
 * - Si Android no deja publicar, no hace nada (ni mueve la marca): cuando se activen los avisos se verá lo de los
 *   últimos 3 días.
 *
 * Se puede llamar todas las veces que se quiera y desde varios sitios a la vez: van de una en una y nunca avisa dos
 * veces de lo mismo.
 */
internal class RevisionInteligente(
    private val db: BaseDatos,
    private val memoria: MemoriaInteligente,
    private val ajustes: AjustesInteligentes,
    private val yo: () -> Persona?,
    private val ahora: () -> Long,
    /** Los recibos marcados como «No es un recibo»: no se esperan, igual que en Inicio. */
    private val ocultos: suspend () -> Set<String> = { emptySet() },
    /** Lo que se espera a leer [ocultos] (de `shared_settings`); si no llegan, esta revisión no se hace. */
    private val esperaOcultosMs: Long = ESPERA_OCULTOS_MS,
    private val textos: (List<Cuenta>) -> TextosInteligentes,
) {
    /** Compartido con la revisión diaria ([turnoDeAvisos]): las dos gastan el mismo tope del día. */
    private val turno = turnoDeAvisos

    /** Lo que hizo una revisión: lo que salió suelto, lo que fue al de «Y N avisos más» y lo que se dio por dicho callado. */
    data class Resultado(
        val sueltos: List<AvisoInteligente> = emptyList(),
        val juntos: List<AvisoInteligente> = emptyList(),
        val callados: List<AvisoInteligente> = emptyList(),
    )

    /**
     * Los recibos ocultos se leen antes de coger el turno y con un tope de espera: si `shared_settings` no se llegara a
     * leer nunca, la revisión se quedaría esperando con el turno cogido, y con ella la diaria de avisos y cada
     * recálculo (`alCambiarMovimientos` espera a esta revisión). Sin ellos no se revisa nada ni se mueve la marca: lo
     * verá la siguiente.
     */
    suspend fun revisar(puedeAvisar: Boolean, publicador: PublicadorInteligente): Resultado {
        if (yo() == null || !puedeAvisar) return Resultado()
        val ocultos = withTimeoutOrNull(esperaOcultosMs) { ocultos() } ?: return Resultado()
        return turno.withLock { withContext(Dispatchers.IO) { revisarYa(puedeAvisar, publicador, ocultos) } }
    }

    private suspend fun revisarYa(puedeAvisar: Boolean, publicador: PublicadorInteligente, ocultos: Set<String>): Resultado {
        val quien = yo() ?: return Resultado()
        if (!puedeAvisar) return Resultado()
        val maximo = maximoRowid()
        val marca = memoria.marca
        // Una marca por encima de lo que hay es de antes de rehacer la tabla (una copia restaurada): se empieza de cero.
        val primeraVez = marca == null || maximo < marca
        if (!primeraVez && maximo == marca) return Resultado()
        val activos = ajustes.activos
        if (activos.isEmpty()) {
            memoria.marca = maximo
            return Resultado()
        }

        val filas = if (primeraVez) emptyList() else filasEntre(marca ?: 0L, maximo)
        val hasta = filas.firstOrNull { it.sinCategoria }?.let { it.rowid - 1 } ?: maximo
        val listas = filas.filter { it.rowid <= hasta }.mapNotNull { it.movimiento }
        val conocidas = if (primeraVez) emptySet() else cuentasConMovimientosHasta(marca ?: 0L)
        val (nuevos, historial) = listas.partition { it.cuentaId in conocidas }

        val momento = ahora()
        val hoy = Instant.ofEpochMilli(momento).atZone(AppConjunta.MADRID).toLocalDate()
        val cuentas = db.bancos().leerCuentas().mapNotNull { it.aModelo() }
        val deInteres = ajustes.cuentasDeInteres(cuentas, quien)
        val datos = DatosRevision(
            hoy = hoy,
            nuevos = nuevos,
            movimientos = movimientosDesde(hoy.minusMonths(MESES_LEIDOS).withDayOfMonth(1)),
            cuentas = cuentas,
            presupuestos = db.presupuestos().leer().mapNotNull { RepositorioPresupuestos.aPresupuesto(it) },
            cuentasDeInteres = deInteres,
            vistasDeInteres = ajustes.vistasDeInteres(quien),
            activos = activos,
            saldosAvisados = memoria.saldos(YearMonth.from(hoy), deInteres),
            saldosAvisadosSiguiente = memoria.saldos(YearMonth.from(hoy).plusMonths(1), deInteres),
            recibosOcultos = ocultos,
            primeras = primerasFechas(),
        )
        val decision = AvisosInteligentes.decidir(AvisosInteligentes.revisar(datos), primeraVez, historial.isNotEmpty())
        val dia = memoria.delDia(hoy)
        val reparto = TopeDiario.repartir(decision.avisar, memoria.dichas().keys, dia.enviados)
        val publicado = publicar(reparto, dia, hoy, cuentas, publicador)
        memoria.recordar(publicado.sueltos + publicado.juntos + decision.callar, momento)
        memoria.marca = hasta
        return Resultado(publicado.sueltos, publicado.juntos, decision.callar)
    }

    /**
     * Publica los sueltos y, si no caben todos, añade los demás al de «Y N avisos más» de hoy. Lo que Android no deja
     * publicar no se da por dicho.
     */
    private fun publicar(reparto: Reparto, dia: MemoriaInteligente.Dia, hoy: LocalDate, cuentas: List<Cuenta>, publicador: PublicadorInteligente): Reparto {
        if (reparto.vacio) return reparto
        val frases = textos(cuentas)
        val sueltos = reparto.sueltos.filter { publicador.suelto(memoria.siguienteId(), frases.titulo(it), frases.texto(it)) }
        var juntos = emptyList<AvisoInteligente>()
        var nuevoDia = dia.copy(enviados = dia.enviados + sueltos.size)
        if (reparto.juntos.isNotEmpty()) {
            val idMas = dia.idMas.takeIf { it != 0 } ?: memoria.siguienteId()
            val lineas = (dia.lineasMas + reparto.juntos.map(frases::linea)).takeLast(MAXIMO_LINEAS)
            if (publicador.mas(idMas, lineas)) {
                juntos = reparto.juntos
                nuevoDia = nuevoDia.copy(idMas = idMas, lineasMas = lineas)
            }
        }
        memoria.guardarDia(hoy, nuevoDia)
        return Reparto(sueltos, juntos)
    }

    // ---- Lo que se lee de Room (solo lectura) ----

    private class Fila(val rowid: Long, val movimiento: Movimiento?, val sinCategoria: Boolean)

    private fun maximoRowid(): Long =
        db.query(SimpleSQLiteQuery("SELECT COALESCE(MAX(rowid), 0) FROM movements")).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    /** Las cuentas que ya tenían algún movimiento (vivo o no) hasta [marca]: las demás traen su historial. */
    private fun cuentasConMovimientosHasta(marca: Long): Set<String> =
        db.query(SimpleSQLiteQuery("SELECT DISTINCT account_id FROM movements WHERE rowid <= ?", arrayOf(marca))).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }

    /** Los movimientos vivos de cuentas vivas que han llegado entre las dos marcas, por orden de llegada. */
    private fun filasEntre(desde: Long, hasta: Long): List<Fila> {
        val sql = "SELECT m.rowid, $COLUMNAS FROM movements m JOIN accounts a ON a.id = m.account_id " +
            "WHERE a.borrado = 0 AND m.borrado = 0 AND m.rowid > ? AND m.rowid <= ? ORDER BY m.rowid"
        return db.query(SimpleSQLiteQuery(sql, arrayOf(desde, hasta))).use { c ->
            buildList {
                while (c.moveToNext()) {
                    // Una fecha que no se entiende no se categoriza nunca: no puede parar la marca.
                    val m = movimiento(c, 1)
                    add(Fila(c.getLong(0), m, sinCategoria = m != null && c.isNull(1 + COL_CATEGORIA)))
                }
            }
        }
    }

    private fun movimientosDesde(desde: LocalDate): List<Movimiento> {
        val sql = "SELECT $COLUMNAS FROM movements m JOIN accounts a ON a.id = m.account_id " +
            "WHERE a.borrado = 0 AND m.borrado = 0 AND m.date >= ?"
        return db.query(SimpleSQLiteQuery(sql, arrayOf(desde.toString()))).use { c ->
            buildList { while (c.moveToNext()) movimiento(c, 0)?.let(::add) }
        }
    }

    /** La fecha del primer movimiento vivo de cada cuenta viva, como el análisis y los presupuestos. */
    private suspend fun primerasFechas(): Map<String, LocalDate> =
        db.movimientos().primerosMovimientos().first()
            .mapNotNull { f -> runCatching { LocalDate.parse(f.fecha) }.getOrNull()?.let { f.cuenta to it } }.toMap()

    private fun movimiento(c: android.database.Cursor, i: Int): Movimiento? {
        val fecha = runCatching { LocalDate.parse(c.getString(i + 2)) }.getOrNull() ?: return null
        fun texto(k: Int) = if (c.isNull(i + k)) null else c.getString(i + k)
        return Movimiento(
            cuentaId = c.getString(i),
            id = c.getString(i + 1),
            fecha = fecha,
            importe = Dinero(c.getLong(i + 3)),
            descripcion = texto(4).orEmpty(),
            contraparte = texto(5),
            origen = OrigenMovimiento.BANCO,
            categoria = texto(COL_CATEGORIA)?.let { id -> Categoria.deId(id) },
            origenCategoria = texto(7)?.let { id -> OrigenCategoria.deId(id) },
            parId = texto(8),
            mcc = texto(9),
            codigoBanco = texto(10),
        )
    }

    private companion object {
        /** Lo que se espera a tener leídos los recibos ocultos: se leen en un momento, salvo que algo vaya muy mal. */
        const val ESPERA_OCULTOS_MS = 10_000L

        const val COLUMNAS = "m.account_id, m.id, m.date, m.amount_cents, m.description, m.counterparty, m.category, " +
            "m.category_source, m.pair_id, m.mcc, m.bank_code"
        const val COL_CATEGORIA = 6

        /** Lo que se lee hacia atrás: los recibos de cada mes y lo normal de cada comercio salen de aquí. */
        const val MESES_LEIDOS = 24L

        /** Líneas que guarda el de «Y N avisos más»: más no se leen. */
        const val MAXIMO_LINEAS = 20
    }
}

/** La revisión de los avisos inteligentes de la app, una por proceso. */
internal val AppConjunta.revisionInteligente: RevisionInteligente
    get() = servicio("avisos.inteligentes") {
        RevisionInteligente(
            db, MemoriaInteligente(this), AjustesInteligentes(this), { preferencias.yo }, { System.currentTimeMillis() },
            { recibosOcultos.claves.first() },
        ) { cuentas -> TextosInteligentes(this, cuentas, preferencias.yo, preferencias::nombre) }
    }

/**
 * Mira si lo que acaba de llegar merece un aviso inteligente y lo publica. **Se llama tras cada cambio de movimientos**:
 * al final de `AppConjunta.alCambiarMovimientos()` (después de recategorizar, aparte: no la espera), que corre tras cada lectura de bancos,
 * cada sincronización que trae cambios, un CSV o una copia restaurada. Si no ha llegado nada nuevo, no hace nada.
 * También la llama la revisión diaria de avisos. No sale a internet ni escribe en Room.
 */
suspend fun AppConjunta.revisarAvisosInteligentes() {
    if (!preferencias.configurada) return
    val notificador = Notificador(this)
    revisionInteligente.revisar(
        notificador.puedeAvisar(),
        object : PublicadorInteligente {
            override fun suelto(id: Int, titulo: String, texto: String) = notificador.publicarInteligente(id, titulo, texto)
            override fun mas(id: Int, lineas: List<String>) = notificador.publicarMas(id, lineas)
        },
    )
}
