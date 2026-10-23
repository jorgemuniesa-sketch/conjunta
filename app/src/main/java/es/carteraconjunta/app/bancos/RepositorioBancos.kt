package es.carteraconjunta.app.bancos

import es.carteraconjunta.core.banco.NombreCuenta
import androidx.room.withTransaction
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.app.datos.AjustesCompartidos
import es.carteraconjunta.core.banco.ConciliarLectura
import es.carteraconjunta.core.banco.CuadreSaldo
import es.carteraconjunta.core.banco.SaldoLeido
import es.carteraconjunta.core.banco.CuentaBanco
import es.carteraconjunta.core.banco.HistorialLecturas
import es.carteraconjunta.core.banco.LectorCuenta
import es.carteraconjunta.core.banco.SesionBanco
import es.carteraconjunta.core.banco.VentanaBajas
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Escribe lo que viene del banco en `accounts` y `movements`. Cada escritura sella `actualizado_en` y `origen` para la
 * unión entre móviles, y no se reescriben filas que no cambian (cada escritura viajaría al otro móvil).
 * De los movimientos solo toca lo que da el banco: la categoría y el `pair_id` son del módulo de movimientos, salvo
 * la categoría puesta a mano que un movimiento hereda del que sustituye cuando el banco lo corrige.
 */
class RepositorioBancos(
    private val db: BaseDatos,
    private val origen: () -> String,
    private val ahora: () -> Long,
    /** Donde se apuntan los saldos leídos para comprobar que cuadran ([saldosLeidos]); sin él no se apuntan. */
    private val ajustes: AjustesCompartidos? = null,
) {

    private val dao get() = db.bancos()

    // Un solo Flow por repositorio: si se creara uno en cada lectura, la pantalla volvería a suscribirse en cada recomposición.
    val cuentas: Flow<List<CuentaE>> = db.bancos().cuentas()

    val ultimaEjecucion: Flow<EjecucionE?> = db.bancos().ultimaEjecucionFlow()

    suspend fun leerCuentas(): List<CuentaE> = dao.leerCuentas()

    // ---- Lectura para la pantalla de una cuenta ----

    /** Movimientos vivos de la cuenta desde [desde] (incluido), del más reciente al más antiguo. */
    fun movimientosDesde(cuentaId: String, desde: LocalDate): Flow<List<MovimientoE>> =
        dao.movimientosVivosDesde(cuentaId, desde.toString())

    /** Los [limite] movimientos vivos más recientes de la cuenta. */
    fun ultimosMovimientos(cuentaId: String, limite: Int): Flow<List<MovimientoE>> = dao.ultimosMovimientos(cuentaId, limite)

    /** Fecha (`YYYY-MM-DD`) del movimiento vivo más antiguo de la cuenta; null si no tiene ninguno. */
    fun primerMovimiento(cuentaId: String): Flow<String?> = dao.primerMovimiento(cuentaId)

    suspend fun cuenta(id: String): CuentaE? = dao.cuenta(id)

    /**
     * Guarda una cuenta de una sesión recién autorizada y devuelve su id. Se empareja por `identification_hash`, que
     * no cambia al reconectar: así se conservan el id, el alias, el titular y los movimientos.
     */
    suspend fun guardarCuentaConectada(
        sesion: SesionBanco,
        cuenta: CuentaBanco,
        persona: Persona,
        cabecerasRequeridas: List<String>,
    ): String = db.withTransaction {
        val previa = dao.cuentaPorHash(cuenta.hashIdentificacion)
        val id = previa?.id ?: idDeHash(cuenta.hashIdentificacion)
        val titular = previa?.owner ?: titularPorDefecto(sesion.banco, persona).id
        dao.guardarCuenta(
            CuentaE(
                id = id,
                bank = sesion.banco,
                country = sesion.pais,
                // El nombre del titular según el banco no se guarda: basta con lo que describe la cuenta.
                // Un código del tipo de cuenta («checking_account», lo que manda Trade Republic) no es un nombre.
                name = NombreCuenta.elegir(sesion.banco, cuenta.detalles, cuenta.producto),
                ibanLast4 = cuenta.ibanUltimos4 ?: previa?.ibanLast4,
                currency = cuenta.moneda,
                owner = titular,
                connectedBy = persona.id,
                alias = previa?.alias,
                balanceCents = previa?.balanceCents,
                balanceDate = previa?.balanceDate,
                consentUntil = sesion.validaHasta.toEpochMilli(),
                status = EstadoCuenta.ACTIVA.id,
                lastSync = previa?.lastSync,
                identificationHash = cuenta.hashIdentificacion,
                psuHeaders = JSONArray(cabecerasRequeridas).toString(),
                actualizadoEn = ahora(),
                origen = origen(),
                borrado = false,
                // El alias y el titular siguen siendo los que eligió alguien, con la hora y el móvil de ese cambio.
                ajustesEn = previa?.ajustesEn ?: 0,
                ajustesOrigen = previa?.ajustesOrigen ?: "",
                investOnly = previa?.investOnly,
            ),
        )
        id
    }

    /**
     * Saldo, última lectura y movimientos de una lectura. Devuelve cuántos movimientos son nuevos, cambiaron o se
     * dieron de baja.
     *
     * Una lectura que se cortó antes de terminar (`completa` = false) guarda lo que llegó, pero no cuenta como hecha:
     * `last_sync` se queda como estaba, así que la siguiente pasada vuelve a pedir la misma ventana, y no se da de
     * baja nada.
     *
     * Con [sesion] (la que ha servido para leer), la fila dice el permiso de esa sesión y quién la conectó si es la más
     * nueva que se conoce: si la cuenta se marcó caducada con una sesión vieja y la renovada llegó del otro móvil, la
     * lectura la deja activa y con su permiso de verdad.
     */
    suspend fun guardarLectura(cuentaId: String, lectura: LectorCuenta.Lectura, sesion: SesionCuenta? = null): Int {
        val (cambiados, leido) = guardarLecturaEnBase(cuentaId, lectura, sesion)
        if (leido != null) apuntarSaldo(cuentaId, leido)
        return cambiados
    }

    private suspend fun guardarLecturaEnBase(
        cuentaId: String,
        lectura: LectorCuenta.Lectura,
        sesion: SesionCuenta?,
    ): Pair<Int, SaldoLeido?> = db.withTransaction {
        val cambiados = guardarMovimientos(cuentaId, lectura.movimientos, lectura.bajas)
        val previa = dao.cuenta(cuentaId)
        if (previa != null) {
            val saldo = lectura.saldo
            val permiso = sesion?.validaHasta?.toEpochMilli()?.takeIf { previa.consentUntil == null || it >= previa.consentUntil }
            dao.guardarCuenta(
                previa.copy(
                    balanceCents = saldo?.importe?.centimos ?: previa.balanceCents,
                    balanceDate = if (saldo != null) (saldo.fecha?.toString() ?: hoy()) else previa.balanceDate,
                    status = EstadoCuenta.ACTIVA.id,
                    lastSync = if (lectura.completa) ahora() else previa.lastSync,
                    consentUntil = permiso ?: previa.consentUntil,
                    connectedBy = sesion?.takeIf { permiso != null }?.conectadaPor?.id ?: previa.connectedBy,
                    actualizadoEn = ahora(),
                    origen = origen(),
                ),
            )
        }
        // El saldo contable de una lectura completa, con lo que no explican los movimientos ya guardados (ver CuadreSaldo).
        val saldo = lectura.saldo?.takeIf { lectura.completa && it.tipo in CuadreSaldo.SALDOS_CONTABLES }
        val leido = saldo?.let {
            val fecha = it.fecha ?: LocalDate.parse(hoy())
            SaldoLeido(fecha, it.importe, CuadreSaldo.sinExplicar(it.importe, Dinero(dao.sumaHasta(cuentaId, fecha.toString()))))
        }
        cambiados to leido
    }

    /**
     * Apunta [leido] entre los saldos leídos de la cuenta (`shared_settings`): viajan al otro móvil, y así el aviso de
     * que no cuadra sale en los dos. Cada móvil apunta los suyos en su propia lista ([idSaldos], con su origen): si los
     * dos leen la cuenta antes de sincronizarse, una lista no pisa a la otra, y se cuenta la unión de las dos
     * ([saldosLeidos]). La lista de antes, común a los dos ([ID_SALDOS] + cuenta), pasa a la de este móvil.
     */
    private suspend fun apuntarSaldo(cuentaId: String, leido: SaldoLeido) {
        val ajustes = ajustes ?: return
        val id = idSaldos(cuentaId, origen())
        val todos = ajustes.esperar()
        val comun = ID_SALDOS + cuentaId
        val antes = CuadreSaldo.unir(listOf(CuadreSaldo.deTexto(todos[id]), CuadreSaldo.deTexto(todos[comun])))
        ajustes.guardar(id, CuadreSaldo.aTexto(CuadreSaldo.anotar(antes, leido.copy(hora = leido.hora ?: ahora()))))
        if (comun in todos) ajustes.quitar(comun)
    }

    /** Los saldos leídos de la cuenta por los dos móviles, juntos, y cada vez que cambian; vacío si no hay ninguno. */
    fun saldosLeidos(cuentaId: String): Flow<List<SaldoLeido>> =
        ajustes?.conPrefijo(ID_SALDOS)?.map { porId ->
            CuadreSaldo.unir(porId.filterKeys { it == cuentaId || it.startsWith("$cuentaId@") }.values.map(CuadreSaldo::deTexto))
        }?.distinctUntilChanged() ?: flowOf(emptyList())

    /**
     * Inserta los movimientos nuevos y actualiza los que cambiaron (fecha, importe, descripción, contraparte, código
     * de la operación `bank_code`, tipo de comercio `mcc` y cuenta de la otra parte `counterparty_account`),
     * conservando `category`, `category_source` y `pair_id`. Una descripción o contraparte vacía del banco no borra la
     * que ya hay guardada (la del CSV de Trade Republic), ni una lectura sin código, sin tipo de comercio o sin cuenta
     * de la otra parte lo que ya había. Los que no cambian no se tocan (ni su `actualizado_en`, que los haría viajar al
     * otro móvil). Devuelve cuántos se escribieron.
     *
     * Con [bajas] (la ventana de una lectura completa), los movimientos guardados de esas fechas con identificador de
     * hash que el banco ya no devuelve se dan de baja: es lo que queda cuando el banco corrige la fecha o el texto de
     * un movimiento sin `entry_reference`, que vuelve con otro identificador. El movimiento nuevo que lo sustituye
     * hereda su categoría puesta a mano y, si llega sin texto, su concepto (ver [ConciliarLectura]). Fuera de la
     * ventana no se da de baja nada, ni lo que tiene `entry_reference`, ni lo que no vino del banco.
     *
     * Los marcados como borrados se respetan, salvo los de identificador de hash: solo se dan de baja aquí, así que
     * si el banco vuelve a devolver uno, se recupera con la categoría que tenía.
     */
    suspend fun guardarMovimientos(cuentaId: String, movimientos: List<Movimiento>, bajas: VentanaBajas? = null): Int =
        db.withTransaction {
            require(movimientos.all { it.cuentaId == cuentaId }) { "Movimientos de otra cuenta" }
            // Si el banco repite un id en la misma descarga, vale el último.
            val porId = movimientos.associateBy { it.id }
            val existentes = porId.keys.chunked(TROZO).flatMap { dao.movimientos(cuentaId, it) }.associateBy { it.id }
            val t = ahora()
            val o = origen()

            val enVentana: Map<String, MovimientoE> = if (bajas == null) {
                emptyMap()
            } else {
                dao.movimientosDelBancoEntre(cuentaId, bajas.desde.toString(), bajas.hasta.toString()).associateBy { it.id }
            }
            val conciliacion = if (bajas == null) {
                ConciliarLectura.Resultado.NADA
            } else {
                ConciliarLectura.conciliar(
                    guardados = enVentana.values.mapNotNull(::aGuardado),
                    leidos = porId.values,
                    nuevos = porId.keys - existentes.keys,
                    ventana = bajas,
                )
            }
            val deBaja = conciliacion.bajas.mapNotNull { enVentana[it] }
                .map { it.copy(borrado = true, actualizadoEn = t, origen = o) }

            val escribir = porId.values.mapNotNull { m ->
                val previo = existentes[m.id]
                if (previo == null) {
                    // Si sustituye a uno que se da de baja, se queda con lo que el banco no da: la categoría que se
                    // le puso a mano y, si llega sin texto, el concepto que completó el CSV.
                    val anterior = conciliacion.herederos[m.id]?.let { enVentana[it] }
                    val manual = anterior?.takeIf { it.categorySource == OrigenCategoria.MANUAL.id }
                    // Con el sello de quien la puso, para que al juntar los móviles siga ganando a lo automático.
                    val sellada = manual?.takeIf { it.categoriaEn > 0 }
                    return@mapNotNull MovimientoE(
                        accountId = cuentaId, id = m.id, date = m.fecha.toString(), amountCents = m.importe.centimos,
                        description = m.descripcion.ifBlank { anterior?.description.orEmpty() },
                        counterparty = m.contraparte?.takeIf { it.isNotBlank() } ?: anterior?.counterparty,
                        source = OrigenMovimiento.BANCO.id,
                        category = manual?.category, categorySource = manual?.categorySource, pairId = null,
                        actualizadoEn = t, origen = o,
                        bankCode = m.codigoBanco ?: anterior?.bankCode, mcc = m.mcc ?: anterior?.mcc,
                        counterpartyAccount = m.cuentaOtraParte ?: anterior?.counterpartyAccount,
                        categoriaEn = if (manual == null) 0 else sellada?.categoriaEn ?: t,
                        categoriaOrigen = if (manual == null) "" else sellada?.categoriaOrigen ?: o,
                    )
                }
                if (previo.borrado && !previo.id.startsWith(ConciliarLectura.PREFIJO_HASH)) return@mapNotNull null
                // Trade Republic llega sin concepto ni contraparte; si el CSV ya los rellenó, el banco no los borra.
                val descripcion = m.descripcion.ifBlank { previo.description }
                val contraparte = m.contraparte?.takeIf { it.isNotBlank() } ?: previo.counterparty
                // El tipo de comercio y el código de la operación: si una lectura no los trae, se queda lo que había.
                val codigo = m.codigoBanco ?: previo.bankCode
                val mcc = m.mcc ?: previo.mcc
                val otraCuenta = m.cuentaOtraParte ?: previo.counterpartyAccount
                val igual = !previo.borrado && previo.date == m.fecha.toString() &&
                    previo.amountCents == m.importe.centimos && previo.description == descripcion &&
                    previo.counterparty == contraparte && previo.source == OrigenMovimiento.BANCO.id &&
                    previo.bankCode == codigo && previo.mcc == mcc && previo.counterpartyAccount == otraCuenta
                if (igual) {
                    null
                } else {
                    previo.copy(
                        date = m.fecha.toString(), amountCents = m.importe.centimos, description = descripcion,
                        counterparty = contraparte, source = OrigenMovimiento.BANCO.id, actualizadoEn = t, origen = o,
                        borrado = false, bankCode = codigo, mcc = mcc, counterpartyAccount = otraCuenta,
                    )
                }
            }
            val cambios = escribir + deBaja
            if (cambios.isNotEmpty()) dao.guardarMovimientos(cambios)
            // Si el banco cambió el identificador de un movimiento, su nota y sus etiquetas pasan al nuevo.
            es.carteraconjunta.app.movimientos.RepositorioNotas(db, origen, ahora).heredar(cuentaId, conciliacion.herederos)
            // Y, si su concepto lo puso una notificación de Trade Republic, de dónde salió.
            es.carteraconjunta.app.notificaciones.RepositorioNotificaciones.heredar(db, origen, ahora, cuentaId, conciliacion.herederos)
            cambios.size
        }

    /** null si la fecha guardada no se entiende: esa fila no entra en la conciliación y se queda como está. */
    private fun aGuardado(e: MovimientoE): ConciliarLectura.Guardado? = try {
        ConciliarLectura.Guardado(e.id, LocalDate.parse(e.date), Dinero(e.amountCents), e.description, e.counterparty)
    } catch (ex: DateTimeParseException) {
        null
    }

    suspend fun marcarEstado(cuentaId: String, estado: EstadoCuenta) {
        val previa = dao.cuenta(cuentaId) ?: return
        if (previa.status == estado.id) return
        dao.guardarCuenta(previa.copy(status = estado.id, actualizadoEn = ahora(), origen = origen()))
    }

    /*
     * El alias, el titular y si la cuenta es solo para invertir los elige una persona, y la misma fila la reescribe
     * cada lectura del banco. Por eso llevan
     * su propia hora y su propio móvil (`ajustes_en`, `ajustes_origen`) y la unión entre móviles los toma de quien los
     * cambió más tarde: si el otro móvil lee el banco antes de recibir el cambio, su fila es más reciente pero no
     * devuelve el alias anterior (ver `Union.unir` en core).
     *
     * No tocan `actualizado_en` ni `origen`, que son la hora y el móvil de lo que viene del banco: un cambio de alias
     * hecho con un saldo antiguo no lo hace pasar por reciente. La fila viaja igual, por el sello de los ajustes.
     * Leer y escribir van en una transacción para no pisar una lectura del banco que se guarde a la vez.
     */

    suspend fun cambiarAlias(cuentaId: String, alias: String?) = db.withTransaction {
        val previa = dao.cuenta(cuentaId) ?: return@withTransaction
        val limpio = alias?.trim()?.take(MAX_ALIAS)?.takeIf { it.isNotEmpty() }
        if (previa.alias == limpio) return@withTransaction
        dao.guardarCuenta(previa.copy(alias = limpio, ajustesEn = ahora(), ajustesOrigen = origen()))
    }

    suspend fun cambiarTitular(cuentaId: String, titular: Titular) = db.withTransaction {
        val previa = dao.cuenta(cuentaId) ?: return@withTransaction
        if (previa.owner == titular.id) return@withTransaction
        dao.guardarCuenta(previa.copy(owner = titular.id, ajustesEn = ahora(), ajustesOrigen = origen()))
    }

    /**
     * Dice si la cuenta es solo para invertir (sus salidas sin texto son inversión) o si también se paga con ella
     * (son gastos, salvo las ejecuciones de los planes). Quien lo cambia recalcula después las categorías.
     */
    suspend fun cambiarSoloInversion(cuentaId: String, soloInversion: Boolean) = db.withTransaction {
        val previa = dao.cuenta(cuentaId) ?: return@withTransaction
        if (previa.investOnly == soloInversion) return@withTransaction
        dao.guardarCuenta(previa.copy(investOnly = soloInversion, ajustesEn = ahora(), ajustesOrigen = origen()))
    }

    /**
     * Deja una lectura en `sync_runs`: de todas las cuentas ([TIPO_EJECUCION]) o de una ([TIPO_EJECUCION_CUENTA]). De
     * paso poda la tabla: lo de hace más de un año ([HistorialLecturas.DIAS_GUARDADOS]) se borra, de todos los tipos, para
     * que no crezca sin fin (ver [BancosDao.podarEjecuciones]).
     */
    suspend fun registrar(inicio: Long, ok: Boolean, nota: String, tipo: String = TIPO_EJECUCION) {
        dao.registrar(EjecucionE(kind = tipo, startedAt = inicio, ok = ok, note = nota.take(MAX_NOTA)))
        dao.podarEjecuciones(HistorialLecturas.limitePoda(Instant.ofEpochMilli(ahora())).toEpochMilli())
    }

    /** Las lecturas de bancos de este móvil desde [desde] (en milisegundos), de la más reciente a la más antigua. */
    fun lecturasDesde(desde: Long): Flow<List<EjecucionE>> = dao.lecturasDesde(desde)

    suspend fun ultimaEjecucionAhora(): EjecucionE? = dao.ultimaEjecucion()

    private fun hoy() = Instant.ofEpochMilli(ahora()).atZone(AppConjunta.MADRID).toLocalDate().toString()

    companion object {
        /** SQLite admite 999 variables por consulta. */
        private const val TROZO = 500
        const val MAX_ALIAS = 40
        private const val MAX_NOTA = 500

        /** Prefijo de los saldos leídos de cada cuenta en `shared_settings`. */
        const val ID_SALDOS = "bancos.saldos:"

        /** Los saldos leídos de una cuenta que apunta el móvil [origen]: `bancos.saldos:<cuenta>@<origen>`. */
        fun idSaldos(cuentaId: String, origen: String) = "$ID_SALDOS$cuentaId@$origen"

        /**
         * Id de la app para una cuenta: sale del `identification_hash`, así los dos móviles dan el mismo id a la misma
         * cuenta aunque cada uno la conectara por su lado.
         */
        fun idDeHash(hash: String): String =
            "cta-" + MessageDigest.getInstance("SHA-256").digest(hash.toByteArray(Charsets.UTF_8))
                .take(10).joinToString("") { "%02x".format(it) }

        /** Trade Republic es de quien lo conecta; el resto (Ibercaja) empieza como conjunta. Se cambia en la pantalla. */
        fun titularPorDefecto(banco: String, persona: Persona): Titular =
            if (banco.contains("Trade Republic", ignoreCase = true)) Titular.de(persona) else Titular.CONJUNTA

        fun cabeceras(cuenta: CuentaE): List<String> = try {
            SesionesBanco.listaDeJson(cuenta.psuHeaders?.let(::JSONArray))
        } catch (e: JSONException) {
            emptyList()
        }
    }
}
