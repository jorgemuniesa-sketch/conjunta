package es.carteraconjunta.app.movimientos

import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.ReglaE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.ReglaCategoria
import es.carteraconjunta.core.modelo.Titular
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** Lo que pasa al añadir una palabra clave. */
sealed interface ResultadoPalabra {
    data object Anadida : ResultadoPalabra
    data object Vacia : ResultadoPalabra
    data object YaEsta : ResultadoPalabra
    /** La palabra ya asigna otra categoría: hay que borrarla de allí primero. */
    data class EnOtra(val categoria: Categoria) : ResultadoPalabra
}

/**
 * Categorías de los movimientos y palabras clave (`category_rules`). Este módulo solo escribe
 * `movements.category`, `category_source` y `pair_id`, y `category_rules`; cada escritura sella
 * `actualizado_en` y `origen`, y borrar una regla es marcarla.
 */
class RepositorioMovimientos(
    private val db: BaseDatos,
    private val origen: () -> String,
    private val ahora: () -> Long,
) {
    private val dao get() = db.movimientos()

    // ---- Lectura para la pantalla ----

    val hayMovimientos: Flow<Boolean> = dao.hayMovimientos()

    val cuentas: Flow<List<Cuenta>> = dao.cuentasVivas().map { filas -> filas.mapNotNull(::aCuenta) }

    fun movimientosDelMes(mes: YearMonth): Flow<List<Movimiento>> =
        dao.delPeriodo(mes.atDay(1).toString(), mes.atEndOfMonth().toString())
            .map { filas -> filas.mapNotNull(::aMovimiento) }

    val reglas: Flow<List<ReglaCategoria>> = dao.reglasVivas().map { filas -> filas.mapNotNull(::aRegla) }

    // ---- Reglas ----

    /**
     * Añade las reglas iniciales que falten por id. Es idempotente y no revive las borradas, porque
     * una regla borrada sigue en la tabla con su marca. Se siembran con `actualizado_en` = [SIEMBRA]:
     * los dos móviles las crean iguales, y así cualquier cambio vuestro (un borrado, por ejemplo) gana
     * siempre en la unión aunque el otro móvil siembre más tarde.
     */
    suspend fun sembrarReglas(): Int {
        val origen = origen()
        return dao.sembrar(
            ReglasIniciales.reglas.map { ReglaE(it.id, it.palabra, it.categoria.id, it.prioridad, SIEMBRA, origen) },
        )
    }

    /**
     * Añade [texto] como palabra clave de [categoria]. Si la palabra es una de las iniciales de esa
     * categoría (borrada antes), revive esa misma fila; si no, el id sale de la categoría y la
     * palabra, para que la misma palabra añadida en los dos móviles sea una sola regla.
     */
    suspend fun anadirPalabra(categoria: Categoria, texto: String): ResultadoPalabra {
        val palabra = Texto.normalizar(texto).take(LARGO_MAXIMO)
        if (palabra.isEmpty()) return ResultadoPalabra.Vacia
        val existente = dao.reglas().firstOrNull { Texto.normalizar(it.keyword) == palabra }
        if (existente != null) {
            return if (existente.category == categoria.id) ResultadoPalabra.YaEsta
            else ResultadoPalabra.EnOtra(Categoria.entries.firstOrNull { it.id == existente.category } ?: Categoria.OTROS_GASTOS)
        }
        val id = ReglasIniciales.reglas
            .firstOrNull { it.categoria == categoria && Texto.normalizar(it.palabra) == palabra }?.id
            ?: "propia-${categoria.id}-$palabra"
        dao.guardarRegla(ReglaE(id, palabra, categoria.id, prioridadDe(categoria), ahora(), origen()))
        return ResultadoPalabra.Anadida
    }

    suspend fun borrarRegla(id: String) {
        val fila = dao.buscarRegla(id) ?: return
        if (fila.borrado) return
        dao.guardarRegla(fila.copy(borrado = true, actualizadoEn = ahora(), origen = origen()))
    }

    // ---- Categorías de los movimientos ----

    /** Cambio a mano: gana siempre y ningún recálculo lo toca. Deja de ser pata de un traspaso. */
    suspend fun ponerManual(cuentaId: String, id: String, categoria: Categoria) {
        dao.ponerCategoria(cuentaId, id, categoria.id, OrigenCategoria.MANUAL.id, null, ahora(), origen())
    }

    /** Quita el cambio a mano; el siguiente [recalcular] le pone la categoría automática. */
    suspend fun quitarManual(cuentaId: String, id: String) {
        dao.quitarManual(cuentaId, id, ahora(), origen())
    }

    /**
     * Recategoriza todos los movimientos vivos de cuentas vivas con [Categorizador] y guarda solo los que
     * cambian de categoría, de origen de categoría o de par. Nunca toca los manuales. Devuelve cuántos
     * movimientos cambió; una segunda llamada seguida devuelve 0.
     */
    suspend fun recalcular(): Int {
        sembrarReglas()
        val cuentas = dao.cuentas().mapNotNull(::aCuenta)
        val idsCuentas = cuentas.mapTo(HashSet()) { it.id }
        val filas = dao.movimientos().filter { it.accountId in idsCuentas }
        val pares = filas.mapNotNull { fila -> aMovimiento(fila)?.let { fila to it } }
        val planes = dao.planes().mapNotNull(::aPlan)
        val reglas = dao.reglas().mapNotNull(::aRegla)

        val nuevos = Categorizador.aplicar(pares.map { it.second }, cuentas, planes, reglas)
        val cambios = pares.zip(nuevos).mapNotNull { (par, nuevo) ->
            val fila = par.first
            if (fila.categorySource == OrigenCategoria.MANUAL.id) return@mapNotNull null
            val cambia = fila.category != nuevo.categoria?.id ||
                fila.categorySource != nuevo.origenCategoria?.id ||
                fila.pairId != nuevo.parId
            if (cambia) nuevo else null
        }
        if (cambios.isNotEmpty()) dao.ponerCategoriasAutomaticas(cambios, ahora(), origen())
        return cambios.size
    }

    // ---- Conversión desde Room. Indulgente: una fila rara se salta en vez de tumbar la app. ----

    private fun aCuenta(e: CuentaE): Cuenta? {
        val titular = Titular.entries.firstOrNull { it.id == e.owner } ?: return null
        return Cuenta(
            id = e.id,
            banco = e.bank,
            pais = e.country,
            nombre = e.name,
            ibanUltimos4 = e.ibanLast4,
            moneda = e.currency,
            titular = titular,
            conectadaPor = Persona.entries.firstOrNull { it.id == e.connectedBy } ?: Persona.P1,
            alias = e.alias,
            saldo = e.balanceCents?.let(::Dinero),
            fechaSaldo = e.balanceDate?.let(::fecha),
            permisoHasta = e.consentUntil?.let(Instant::ofEpochMilli),
            estado = EstadoCuenta.entries.firstOrNull { it.id == e.status } ?: EstadoCuenta.ACTIVA,
            ultimaLectura = e.lastSync?.let(Instant::ofEpochMilli),
            hashIdentificacion = e.identificationHash,
        )
    }

    private fun aMovimiento(e: MovimientoE): Movimiento? = Movimiento(
        cuentaId = e.accountId,
        id = e.id,
        fecha = fecha(e.date) ?: return null,
        importe = Dinero(e.amountCents),
        descripcion = e.description,
        contraparte = e.counterparty,
        origen = OrigenMovimiento.entries.firstOrNull { it.id == e.source } ?: OrigenMovimiento.BANCO,
        categoria = Categoria.entries.firstOrNull { it.id == e.category },
        origenCategoria = OrigenCategoria.entries.firstOrNull { it.id == e.categorySource },
        parId = e.pairId,
    )

    private fun aPlan(e: PlanE): Plan? = runCatching {
        Plan(
            e.id, Persona.deId(e.person), e.isin, Dinero(e.amountCents), e.weekday, LocalDate.parse(e.start),
            e.end?.let(LocalDate::parse), OrigenPlan.entries.firstOrNull { it.id == e.source } ?: OrigenPlan.MANUAL,
        )
    }.getOrNull()

    private fun aRegla(e: ReglaE): ReglaCategoria? {
        val categoria = Categoria.entries.firstOrNull { it.id == e.category } ?: return null
        return ReglaCategoria(e.id, e.keyword, categoria, e.priority)
    }

    private fun fecha(texto: String): LocalDate? = runCatching { LocalDate.parse(texto) }.getOrNull()

    companion object {
        /** `actualizado_en` de las reglas sembradas: más antiguo que cualquier cambio real. */
        const val SIEMBRA = 0L

        const val LARGO_MAXIMO = 40

        /** Categorías que se asignan por palabra clave, en el orden de la tabla del plan. */
        val CATEGORIAS_CON_PALABRAS: List<Categoria> = ReglasIniciales.reglas.map { it.categoria }.distinct()

        /**
         * Las palabras añadidas desde la app van en el bloque de prioridad de su categoría, como las
         * iniciales: dentro del bloque gana la palabra más larga.
         */
        fun prioridadDe(categoria: Categoria): Int =
            ReglasIniciales.reglas.firstOrNull { it.categoria == categoria }?.prioridad ?: ReglasIniciales.PASO
    }
}
