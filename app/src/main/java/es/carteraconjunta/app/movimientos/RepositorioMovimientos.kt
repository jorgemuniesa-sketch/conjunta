package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.banco.NombreCuenta
import androidx.room.withTransaction
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.ReglaE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.PorRevisar
import es.carteraconjunta.core.categorias.BizumRecibido
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.Motivo
import es.carteraconjunta.core.categorias.Motivos
import es.carteraconjunta.core.categorias.NombreComercio
import es.carteraconjunta.core.categorias.ReglaNueva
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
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

/** La compra de ETF que la app dedujo de una salida de Trade Republic, con las participaciones al cierre de su día. */
data class CompraDeEtf(
    /** null si la compra está sin asignar a un ETF. */
    val isin: String?,
    val nombre: String?,
    val ticker: String?,
    /** null si aún no hay precio: la compra cuenta a coste. */
    val participaciones: BigDecimal?,
    val precio: BigDecimal?,
    val fechaPrecio: LocalDate?,
)

/** Todo lo que enseña el detalle de un movimiento. */
data class DetalleMovimiento(
    val movimiento: Movimiento,
    val cuenta: Cuenta?,
    /** Por qué tiene su categoría. */
    val motivo: Motivo,
    /** La cuenta de la otra pata, si es un traspaso. */
    val otraCuenta: Cuenta?,
    /** Si es una compra de ETF, cuál y cuántas participaciones. */
    val compra: CompraDeEtf?,
    /** La palabra clave que se propone para hacer una regla con su comercio; vacía si su texto no da para una. */
    val palabra: String,
    /** La cuenta de la otra parte, si el banco la da: a dónde fue o de dónde vino el dinero. */
    val otraParte: OtraParte? = null,
    /**
     * La cuenta de la otra parte si no es de la app, como palabra de una regla por cuenta
     * ([Categorizador.cuentaDeFuera]): con ella se puede hacer una regla. null si el banco no la da o es vuestra.
     */
    val cuentaDeFuera: String? = null,
)

/**
 * Una pata de un traspaso que dejaría de serlo al cambiar a mano la categoría de otra ([RepositorioMovimientos.patasSueltas]):
 * el movimiento con la categoría que tendría entonces, y su cuenta.
 */
data class PataSuelta(val movimiento: Movimiento, val cuenta: Cuenta?)

/**
 * La cuenta de la otra parte de un movimiento ([iban], en grupos de cuatro): [nuestra] si es una cuenta de la app, y
 * [fuera] si seguro que no lo es (por eso no es un traspaso y cuenta como gasto o ingreso).
 */
data class OtraParte(val iban: String, val nuestra: Cuenta?, val fuera: Boolean)

/**
 * La palabra clave que la app aprendió de un cambio a mano (ver [RepositorioMovimientos.aprender]): lo que dice el aviso
 * («A partir de ahora, Mercadona irá a Supermercado») y lo que hace falta para deshacerla.
 */
data class ReglaAprendida(
    /** El comercio, como se dice: «Mercadona». */
    val comercio: String,
    /** La palabra clave guardada, sin mayúsculas ni tildes. */
    val palabra: String,
    val categoria: Categoria,
    /** El id de la regla guardada. */
    val id: String,
    /** El id de la regla que asignaba esa palabra a otra categoría y se ha quitado; deshacer la vuelve a poner. */
    val desplazada: String?,
    /** Cuántos otros movimientos ya guardados cambian de categoría con ella. */
    val cambian: Int,
    /**
     * Si es una regla por cuenta ([Categorizador.esPalabraDeCuenta]): las cuatro últimas cifras de esa cuenta, para el aviso
     * («lo que vaya a la cuenta ···4444»). null si es la de un comercio.
     */
    val cuenta: String? = null,
    /** Si el movimiento del que se aprendió entra dinero: «lo que llegue de la cuenta» en vez de «lo que vaya a». */
    val entra: Boolean = false,
)

/** Lo que pasaría al guardar una palabra clave: se enseña antes de guardarla. */
data class Simulacion(
    /** La palabra como se guardaría: sin mayúsculas ni tildes. */
    val palabra: String,
    val categoria: Categoria,
    /** Los movimientos que cambiarían de categoría, ya con la nueva, del más reciente al más antiguo. */
    val cambios: List<Movimiento>,
    /** La palabra ya es de esa categoría: no hay nada que guardar. */
    val yaEsta: Boolean,
    /** La categoría que la palabra asigna hoy, si es otra: al guardar pasa a la nueva. */
    val enOtra: Categoria?,
)

/**
 * Categorías de los movimientos y palabras clave (`category_rules`). Este módulo solo escribe
 * `movements.category`, `category_source` y `pair_id`, y `category_rules`. Una regla sella `actualizado_en` y `origen`,
 * y borrarla es marcarla; lo puesto a mano sella `categoria_en` y `categoria_origen`; el recálculo no sella nada.
 */
/** Un recálculo de categorías cada vez en todo el proceso (ver [RepositorioMovimientos.recalcular]). */
private val TURNO_RECALCULO = Mutex()

class RepositorioMovimientos(
    private val db: BaseDatos,
    private val origen: () -> String,
    private val ahora: () -> Long,
) {
    private val dao get() = db.movimientos()

    // ---- Lectura para la pantalla ----

    val hayMovimientos: Flow<Boolean> = dao.hayMovimientos()

    val cuentas: Flow<List<Cuenta>> = dao.cuentasVivas().map { filas -> filas.mapNotNull(::aCuenta) }

    /**
     * La fecha del primer movimiento guardado de cada cuenta viva: de ella sale el primer mes completo de cada vista
     * (`Analisis.primerMes`), aunque se lean solo unos meses de movimientos.
     */
    val primerasFechas: Flow<Map<String, LocalDate>> = dao.primerosMovimientos().map { filas ->
        filas.mapNotNull { f -> fecha(f.fecha)?.let { f.cuenta to it } }.toMap()
    }

    fun movimientosDelMes(mes: YearMonth): Flow<List<Movimiento>> =
        dao.delPeriodo(mes.atDay(1).toString(), mes.atEndOfMonth().toString())
            .map { filas -> filas.mapNotNull(::aMovimiento) }

    val reglas: Flow<List<ReglaCategoria>> = dao.reglasVivas().map { filas -> filas.mapNotNull(::aRegla) }

    /** Movimientos vivos entre dos fechas, las dos incluidas, del más reciente al más antiguo. */
    fun movimientosEntre(desde: LocalDate, hasta: LocalDate): Flow<List<Movimiento>> =
        dao.delPeriodo(desde.toString(), hasta.toString()).map { filas -> filas.mapNotNull(::aMovimiento) }

    /**
     * El ETF (su ISIN) de las compras deducidas de los movimientos de [mes], por persona e id del movimiento. Se leen con
     * unos días de margen por si la compra lleva la fecha de su ejecución y no la del movimiento.
     */
    fun etfsDelMes(mes: YearMonth): Flow<Map<Pair<String, String>, String>> =
        dao.comprasEntre(mes.atDay(1).minusDays(MARGEN_COMPRAS).toString(), mes.atEndOfMonth().plusDays(MARGEN_COMPRAS).toString())
            .map { filas -> filas.mapNotNull { c -> c.isin?.let { (c.person to c.movementId) to it } }.toMap() }

    /** El nombre de cada ETF dado de alta, por ISIN. */
    val nombresDeEtf: Flow<Map<String, String>> = dao.fondosVivos().map { filas -> filas.associate { it.isin to it.name } }

    /** Los movimientos entre los que se busca lo que está por revisar: los de los últimos [PorRevisar.DIAS] días hasta [hoy]. */
    fun recientes(hoy: LocalDate): Flow<List<Movimiento>> = movimientosEntre(PorRevisar.desde(hoy), hoy)

    /**
     * Los movimientos vivos que tienen nota o etiquetas, y cada cambio de los movimientos o de las notas: con ellos se
     * cuenta lo que suma cada etiqueta sin leer todos los movimientos.
     */
    val movimientosAnotados: Flow<List<Movimiento>> = db.notas().movimientosAnotados().map { filas -> filas.mapNotNull(::aMovimiento) }

    /**
     * El detalle de un movimiento, vivo: se vuelve a leer al cambiar su categoría, las palabras clave, los planes o las
     * compras. Emite null si el movimiento ya no está. Se lee y se calcula fuera del hilo de la pantalla.
     */
    fun detalle(cuentaId: String, id: String): Flow<DetalleMovimiento?> =
        db.invalidationTracker.createFlow("movements", "accounts", "plans", "category_rules", "purchases", "funds")
            .map { leerDetalle(cuentaId, id) }
            .flowOn(Dispatchers.IO)

    suspend fun leerDetalle(cuentaId: String, id: String): DetalleMovimiento? {
        val m = dao.buscarMovimiento(cuentaId, id)?.takeIf { !it.borrado }?.let(::aMovimiento) ?: return null
        val cuentas = dao.cuentas().mapNotNull(::aCuenta)
        val cuenta = cuentas.firstOrNull { it.id == cuentaId }
        // La otra pata de un traspaso y el plan de una inversión salen de los demás movimientos; el resto, no.
        val hacenFaltaTodos = m.origenCategoria == OrigenCategoria.TRASPASO ||
            (m.categoria == Categoria.INVERSION && m.origenCategoria == OrigenCategoria.AUTO) ||
            Devoluciones.esDevolucion(m)
        val todos = if (hacenFaltaTodos) movimientosVivos(cuentas) else listOf(m)
        val motivo = Motivos.de(m, todos, cuentas, dao.planes().mapNotNull(::aPlan), dao.reglas().mapNotNull(::aRegla))
        val persona = cuenta?.takeIf { it.esTradeRepublic }?.titular?.takeIf { it != Titular.CONJUNTA }
        val compra = persona?.takeIf { m.categoria == Categoria.INVERSION && m.importe.esNegativo }?.let { dao.compra(it.id, id) }
        return DetalleMovimiento(
            movimiento = m,
            cuenta = cuenta,
            motivo = motivo,
            otraCuenta = (motivo as? Motivo.Traspaso)?.otra?.let { otra -> cuentas.firstOrNull { it.id == otra.cuentaId } },
            compra = compra?.let { c ->
                val fondo = c.isin?.let { dao.fondo(it) }
                CompraDeEtf(c.isin, fondo?.name, fondo?.ticker, c.shares?.let(::decimal), c.price?.let(::decimal), c.priceDate?.let(::fecha))
            },
            palabra = NombreComercio.de(m)?.palabra ?: PorRevisar.palabraPara(listOf(m)),
            otraParte = m.cuentaOtraParte?.let { iban ->
                val fin = iban.filter(Char::isLetterOrDigit).uppercase().takeLast(4)
                val nuestra = cuentas.firstOrNull { it.id != cuentaId && it.ibanUltimos4?.uppercase() == fin }
                OtraParte(iban, nuestra, Categorizador.esDeFuera(m, cuentas))
            },
            cuentaDeFuera = Categorizador.cuentaDeFuera(m, cuentas),
        )
    }

    // ---- Reglas ----

    /**
     * Añade las reglas iniciales que falten por id. Es idempotente y no revive las borradas, porque
     * una regla borrada sigue en la tabla con su marca. Se siembran con `actualizado_en` = [SIEMBRA]:
     * los dos móviles las crean iguales, y así cualquier cambio vuestro (un borrado, por ejemplo) gana
     * siempre en la unión aunque el otro móvil siembre más tarde.
     */
    suspend fun sembrarReglas(): Int {
        val origen = origen()
        val sembradas = dao.sembrar(
            ReglasIniciales.reglas.map { ReglaE(it.id, it.palabra, it.categoria.id, it.prioridad, SIEMBRA, origen) },
        )
        return sembradas + ajustarReglas()
    }

    /**
     * Ajusta las reglas guardadas a la tabla de fábrica de ahora ([ReglasIniciales.ajustar]): retira las de fábrica que
     * cambiaron de categoría, deja como vuestras las que habíais vuelto a poner y pone a cada palabra la prioridad del
     * bloque de su categoría. No cambia `actualizado_en` ni `origen`: los dos móviles hacen lo mismo con los mismos datos, y
     * lo que cambiéis vosotros después sigue ganando en la unión. Sirve igual tras restaurar una copia antigua o recibir
     * reglas del otro móvil. Devuelve cuántas filas cambió.
     */
    suspend fun ajustarReglas(): Int = db.withTransaction {
        val filas = dao.todasLasReglas()
        val cambios = ReglasIniciales.ajustar(
            filas.map { ReglasIniciales.Fila(it.id, it.keyword, it.category, it.priority, it.actualizadoEn, it.borrado, it.origen) },
        )
        if (cambios.isNotEmpty()) {
            dao.guardarReglas(cambios.map { ReglaE(it.id, it.palabra, it.categoria, it.prioridad, it.actualizadoEn, it.origen, it.borrado) })
        }
        cambios.size
    }

    /**
     * Añade [texto] como palabra clave de [categoria]. Si la palabra es una de las iniciales de esa
     * categoría (borrada antes), revive esa misma fila; si no, el id sale de la categoría y la
     * palabra, para que la misma palabra añadida en los dos móviles sea una sola regla.
     */
    suspend fun anadirPalabra(categoria: Categoria, texto: String): ResultadoPalabra {
        val palabra = palabraDe(texto)
        if (palabra.isEmpty()) return ResultadoPalabra.Vacia
        val existente = dao.reglas().firstOrNull { it.mismaPalabra(palabra, categoria) }
        if (existente != null) {
            return if (existente.category == categoria.id) ResultadoPalabra.YaEsta
            else ResultadoPalabra.EnOtra(Categoria.deId(existente.category) ?: Categoria.OTROS_GASTOS)
        }
        dao.guardarRegla(ReglaE(idDe(categoria, palabra), palabra, categoria.id, prioridadDe(categoria), ahora(), origen()))
        return ResultadoPalabra.Anadida
    }

    /**
     * La palabra como se guarda: sin mayúsculas ni tildes y con el largo máximo. Un IBAN, junto: es una regla por cuenta
     * ([Categorizador.esPalabraDeCuenta]), escrito como se escriba.
     */
    private fun palabraDe(texto: String): String =
        Categorizador.palabraDeCuenta(texto) ?: Texto.normalizar(texto).take(LARGO_MAXIMO).trim()

    /** El id de la regla: el de la inicial si la palabra es una de las iniciales de esa categoría; si no, el propio. */
    private fun idDe(categoria: Categoria, palabra: String): String =
        ReglasIniciales.reglas.firstOrNull { it.categoria == categoria && Texto.normalizar(it.palabra) == palabra }?.id
            ?: "propia-${categoria.id}-$palabra"

    /**
     * Pone [texto] como palabra clave de [categoria] desde el detalle de un movimiento o la bandeja «Por revisar». Como
     * [anadirPalabra], pero si la palabra ya asignaba otra categoría la cambia de sitio en vez de negarse: quien crea
     * la regla desde un comercio ya ha visto qué movimientos cambian.
     *
     * La categoría puede ser cualquiera. Con otros gastos u otros ingresos la palabra sirve para dejar un comercio de
     * «Por revisar» como está y que no vuelva a salir. Se recuerda así, sin tabla nueva: los movimientos del comercio
     * (también los que lleguen después) pasan a estar clasificados por una regla, la palabra viaja al otro móvil como
     * cualquier otra, lleva la prioridad más baja ([PRIORIDAD_DEJAR]) para que cualquier otra le gane y se puede borrar
     * desde *Palabras clave*.
     */
    suspend fun ponerPalabra(categoria: Categoria, texto: String): ResultadoPalabra = db.withTransaction {
        val palabra = palabraDe(texto)
        if (palabra.isEmpty()) return@withTransaction ResultadoPalabra.Vacia
        val existente = dao.reglas().firstOrNull { it.mismaPalabra(palabra, categoria) }
        if (existente != null) {
            if (existente.category == categoria.id) return@withTransaction ResultadoPalabra.YaEsta
            borrarRegla(existente.id)
        }
        dao.guardarRegla(ReglaE(idDe(categoria, palabra), palabra, categoria.id, prioridadDe(categoria), ahora(), origen()))
        ResultadoPalabra.Anadida
    }

    /**
     * Lo que pasaría al guardar [texto] como palabra clave de [categoria] con [ponerPalabra]: los movimientos que
     * cambiarían de categoría, contados con el mismo [Categorizador] que hará el recálculo. null si la palabra queda
     * vacía. Recorre todos los movimientos: se llama fuera del hilo de la pantalla.
     */
    suspend fun simular(categoria: Categoria, texto: String): Simulacion? {
        val palabra = palabraDe(texto)
        if (palabra.isEmpty()) return null
        val filas = dao.reglas()
        val existente = filas.firstOrNull { it.mismaPalabra(palabra, categoria) }
        if (existente?.category == categoria.id) return Simulacion(palabra, categoria, emptyList(), yaEsta = true, enOtra = null)
        val cuentas = dao.cuentas().mapNotNull(::aCuenta)
        val nueva = ReglaCategoria(idDe(categoria, palabra), palabra, categoria, prioridadDe(categoria))
        val cambios = ReglaNueva.cambios(
            movimientosVivos(cuentas), cuentas, dao.planes().mapNotNull(::aPlan), filas.mapNotNull(::aRegla), nueva,
        )
        return Simulacion(
            palabra = palabra,
            categoria = categoria,
            cambios = cambios.sortedWith(compareByDescending<Movimiento> { it.fecha }.thenBy { it.cuentaId }.thenBy { it.id }),
            yaEsta = false,
            enOtra = existente?.let { Categoria.deId(it.category) },
        )
    }

    suspend fun borrarRegla(id: String) {
        val fila = dao.buscarRegla(id) ?: return
        if (fila.borrado) return
        dao.guardarRegla(fila.copy(borrado = true, actualizadoEn = ahora(), origen = origen()))
    }

    /** Deshace [borrarRegla]: la palabra vuelve tal cual estaba. Quien llama recalcula después las categorías. */
    suspend fun restaurarRegla(id: String) {
        val fila = dao.buscarRegla(id) ?: return
        if (!fila.borrado) return
        dao.guardarRegla(fila.copy(borrado = false, actualizadoEn = ahora(), origen = origen()))
    }

    /**
     * Los ids de las palabras vuestras que encajan con cualquier transferencia y ya sobran ([ReglaNueva.sobra]): las reglas
     * por cuenta se llevan lo que ellas se llevaban y quitarlas no cambia ningún movimiento. *Palabras clave* ofrece
     * quitarlas; no se borran solas. Recorre todos los movimientos: fuera del hilo de la pantalla.
     */
    suspend fun palabrasQueSobran(): Set<String> {
        val reglas = dao.reglas().mapNotNull(::aRegla)
        val genericas = reglas.filter(Categorizador::encajaConCualquierTransferencia)
        if (genericas.isEmpty() || reglas.none { Categorizador.esPalabraDeCuenta(Texto.normalizar(it.palabra)) }) return emptySet()
        val cuentas = dao.cuentas().mapNotNull(::aCuenta)
        val movimientos = movimientosVivos(cuentas)
        val planes = dao.planes().mapNotNull(::aPlan)
        return genericas.filter { ReglaNueva.sobra(movimientos, cuentas, planes, reglas, it) }.mapTo(HashSet()) { it.id }
    }

    // ---- Categorías de los movimientos ----

    /** Cambio a mano: gana siempre y ningún recálculo lo toca. Deja de ser pata de un traspaso. */
    suspend fun ponerManual(cuentaId: String, id: String, categoria: Categoria) {
        dao.ponerCategoria(cuentaId, id, categoria.id, OrigenCategoria.MANUAL.id, null, ahora(), origen())
    }

    /**
     * Aprende de un cambio a mano (ver *Categorías* en docs/PLAN.md): si el movimiento tiene un comercio reconocible
     * ([NombreComercio]), guarda su palabra clave en [categoria], igual que «Crear una regla con este comercio», para que
     * los siguientes de ese comercio (en cualquier cuenta) vayan solos a esa categoría. Es una regla como las demás:
     * viaja al otro móvil, se ve y se borra en *Palabras clave*, y lo puesto a mano en un movimiento le sigue ganando.
     *
     * No aprende nada (null) de un movimiento sin comercio, de un Bizum (cada uno es de una cosa distinta), si la
     * categoría es otros gastos u otros ingresos (no dicen nada), traspaso o inversión (lo es ese movimiento, no todo lo
     * que lleve su texto: «Transferencia Interna» va igual a Trade Republic que a la hipoteca) o si las palabras clave ya
     * lo llevan a esa categoría. Llamarla dos veces seguidas da null la segunda.
     *
     * Si el banco dice que el dinero va a (o viene de) una cuenta que no está en la app, aprende de esa cuenta y no del
     * comercio ([aprenderCuenta]): «Transferencia Interna» lo pone Ibercaja a todo, la cuenta de destino no engaña.
     */
    suspend fun aprender(cuentaId: String, id: String, categoria: Categoria): ReglaAprendida? = db.withTransaction {
        val m = dao.buscarMovimiento(cuentaId, id)?.takeIf { !it.borrado }?.let(::aMovimiento) ?: return@withTransaction null
        if (BizumRecibido.esBizum(m)) return@withTransaction null
        val cuentas = dao.cuentas().mapNotNull(::aCuenta)
        Categorizador.cuentaDeFuera(m, cuentas)?.let { return@withTransaction aprenderCuenta(m, it, categoria, cuentas) }
        if (categoria !in CATEGORIAS_QUE_SE_APRENDEN) return@withTransaction null
        val reconocido = NombreComercio.de(m) ?: return@withTransaction null
        val palabra = palabraDe(reconocido.palabra)
        if (palabra.length < NombreComercio.LARGO_MINIMO) return@withTransaction null
        val filas = dao.reglas()
        val reglas = filas.mapNotNull(::aRegla)
        // Si las palabras clave ya lo llevan ahí (con esta palabra u otra), no hay nada que aprender.
        val sinMano = m.copy(categoria = null, origenCategoria = null)
        val actual = Categorizador.porPalabras(sinMano, reglas)
        if (actual != null && Categorizador.categoriaPorPalabra(sinMano, actual) == categoria) return@withTransaction null
        val existente = filas.firstOrNull { it.mismaPalabra(palabra, categoria) }
        if (existente?.category == categoria.id) return@withTransaction null
        val nueva = ReglaCategoria(idDe(categoria, palabra), palabra, categoria, prioridadDe(categoria))
        val cambian = ReglaNueva.cambios(movimientosVivos(cuentas), cuentas, dao.planes().mapNotNull(::aPlan), reglas, nueva).size
        if (ponerPalabra(categoria, palabra) != ResultadoPalabra.Anadida) return@withTransaction null
        ReglaAprendida(reconocido.nombre, palabra, categoria, nueva.id, existente?.id, cambian)
    }

    /**
     * «Pasar a regla por cuenta»: el movimiento [id] está en su categoría por una palabra genérica
     * ([Categorizador.encajaConCualquierTransferencia]) y va a una cuenta de fuera de la app; guarda la regla por esa cuenta
     * en la categoría que ya tiene, para que no dependa de la palabra, con lo que hace falta para deshacerla. La palabra
     * genérica se queda (es vuestra): se puede borrar en *Palabras clave*. null si no hay cuenta de fuera o ya lo hace una
     * regla por cuenta. Quien llama recalcula después las categorías.
     */
    suspend fun pasarACuenta(cuentaId: String, id: String): ReglaAprendida? = db.withTransaction {
        val m = dao.buscarMovimiento(cuentaId, id)?.takeIf { !it.borrado }?.let(::aMovimiento) ?: return@withTransaction null
        val categoria = m.categoria ?: return@withTransaction null
        val cuentas = dao.cuentas().mapNotNull(::aCuenta)
        val cuenta = Categorizador.cuentaDeFuera(m, cuentas) ?: return@withTransaction null
        aprenderCuenta(m, cuenta, categoria, cuentas)
    }

    /**
     * [aprender] de la cuenta de fuera de [m] ([cuenta], ya como palabra): una regla por cuenta en [categoria], para que lo
     * que vaya a (o venga de) esa cuenta vaya solo ahí. Vale cualquier categoría menos traspaso (lo que va fuera de la app
     * nunca lo es): también otros gastos u otros ingresos, que saca esa cuenta de una palabra genérica que no le toca, e
     * inversión (un bróker que no está en la app). Se aprende aunque una palabra genérica ya lo lleve a esa categoría:
     * «Transferencia Interna → Vivienda» deja de hacer falta para la hipoteca. No, si ya lo hace una regla por cuenta.
     */
    private suspend fun aprenderCuenta(m: Movimiento, cuenta: String, categoria: Categoria, cuentas: List<Cuenta>): ReglaAprendida? {
        if (categoria !in CATEGORIAS_POR_CUENTA) return null
        val filas = dao.reglas()
        val reglas = filas.mapNotNull(::aRegla)
        val sinMano = m.copy(categoria = null, origenCategoria = null)
        val actual = Categorizador.porPalabras(sinMano, reglas, cuentas)
        if (actual != null && Categorizador.esPalabraDeCuenta(palabraDe(actual.palabra)) &&
            Categorizador.categoriaPorPalabra(sinMano, actual) == categoria
        ) {
            return null
        }
        val existente = filas.firstOrNull { it.mismaPalabra(cuenta, categoria) }
        if (existente?.category == categoria.id) return null
        val nueva = ReglaCategoria(idDe(categoria, cuenta), cuenta, categoria, prioridadDe(categoria))
        val cambian = ReglaNueva.cambios(movimientosVivos(cuentas), cuentas, dao.planes().mapNotNull(::aPlan), reglas, nueva).size
        if (ponerPalabra(categoria, cuenta) != ResultadoPalabra.Anadida) return null
        return ReglaAprendida(
            comercio = "", palabra = cuenta, categoria = categoria, id = nueva.id, desplazada = existente?.id, cambian = cambian,
            cuenta = Categorizador.finalDeCuenta(cuenta), entra = m.importe.centimos > 0,
        )
    }

    /**
     * Deshace [aprendida]: quita su regla y vuelve a poner la que asignaba la palabra a otra categoría, si se quitó al
     * aprenderla. El cambio a mano del movimiento se queda. Quien llama recalcula después las categorías.
     */
    suspend fun deshacer(aprendida: ReglaAprendida) = db.withTransaction {
        borrarRegla(aprendida.id)
        val desplazada = aprendida.desplazada?.let { dao.buscarRegla(it) } ?: return@withTransaction
        if (desplazada.borrado) dao.guardarRegla(desplazada.copy(borrado = false, actualizadoEn = ahora(), origen = origen()))
    }

    /**
     * Las otras patas del traspaso de [id] que dejarían de serlo si se le pone a mano [categoria]: lo puesto a mano no se
     * empareja, así que la otra pata se queda suelta y cuenta como ingreso o gasto. Cada una con la categoría que tendría
     * entonces, contada con el mismo [Categorizador] del recálculo (puede emparejarse con otra o ser una inversión: entonces
     * no sale). Vacío si no es un traspaso. Recorre todos los movimientos: fuera del hilo de la pantalla.
     */
    suspend fun patasSueltas(cuentaId: String, id: String, categoria: Categoria): List<PataSuelta> {
        val cuentas = dao.cuentas().mapNotNull(::aCuenta)
        val todos = movimientosVivos(cuentas)
        val m = todos.firstOrNull { it.cuentaId == cuentaId && it.id == id } ?: return emptyList()
        val par = m.parId?.takeIf { m.origenCategoria == OrigenCategoria.TRASPASO } ?: return emptyList()
        val otras = todos.filter { it.parId == par && it !== m }.map { it.cuentaId to it.id }.toSet()
        if (otras.isEmpty()) return emptyList()
        val conElCambio = todos.map { if (it === m) it.copy(categoria = categoria, origenCategoria = OrigenCategoria.MANUAL, parId = null) else it }
        return Categorizador.aplicar(conElCambio, cuentas, dao.planes().mapNotNull(::aPlan), dao.reglas().mapNotNull(::aRegla))
            .filter { (it.cuentaId to it.id) in otras && it.categoria != Categoria.TRASPASO }
            .sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.cuentaId }.thenBy { it.id })
            .map { suelta -> PataSuelta(suelta, cuentas.firstOrNull { it.id == suelta.cuentaId }) }
    }

    /** [ponerManual] en varios movimientos a la vez ([movimientos]: cuenta e id), todos o ninguno. */
    suspend fun ponerManual(movimientos: List<Pair<String, String>>, categoria: Categoria) = db.withTransaction {
        movimientos.forEach { (cuentaId, id) -> ponerManual(cuentaId, id, categoria) }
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
    suspend fun recalcular(): Int = TURNO_RECALCULO.withLock { recalcularEnSuTurno() }

    /**
     * Lo de [recalcular], de uno en uno en todo el proceso: el recálculo de las compras (al llegar precios, al dar de alta
     * un ETF o al asignar una compra) puede proponer un plan y recategorizar a la vez que otra pasada, y la que leyó antes
     * no puede escribir encima de lo que la otra ya dejó bien.
     */
    private suspend fun recalcularEnSuTurno(): Int {
        sembrarReglas()
        val cuentas = dao.cuentas().mapNotNull(::aCuenta)
        val pares = filasVivas(cuentas).mapNotNull { fila -> aMovimiento(fila)?.let { fila to it } }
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
        if (cambios.isNotEmpty()) dao.ponerCategoriasAutomaticas(cambios)
        return cambios.size
    }

    /** Las filas de los movimientos vivos de cuentas vivas: los que se categorizan. */
    private suspend fun filasVivas(cuentas: List<Cuenta>): List<MovimientoE> {
        val idsCuentas = cuentas.mapTo(HashSet()) { it.id }
        return dao.movimientos().filter { it.accountId in idsCuentas }
    }

    private suspend fun movimientosVivos(cuentas: List<Cuenta>): List<Movimiento> = filasVivas(cuentas).mapNotNull(::aMovimiento)

    // ---- Conversión desde Room. Indulgente: una fila rara se salta en vez de tumbar la app. ----

    private fun aCuenta(e: CuentaE): Cuenta? {
        val titular = Titular.entries.firstOrNull { it.id == e.owner } ?: return null
        return Cuenta(
            id = e.id,
            banco = e.bank,
            pais = e.country,
            nombre = NombreCuenta.legible(e.name, e.bank),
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
            soloInversion = e.investOnly,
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
        categoria = Categoria.deId(e.category),
        origenCategoria = OrigenCategoria.deId(e.categorySource),
        parId = e.pairId,
        mcc = e.mcc,
        codigoBanco = e.bankCode,
        cuentaOtraParte = e.counterpartyAccount,
    )

    private fun aPlan(e: PlanE): Plan? = runCatching {
        Plan(
            e.id, Persona.deId(e.person), e.isin, Dinero(e.amountCents), e.weekday, LocalDate.parse(e.start),
            e.end?.let(LocalDate::parse), OrigenPlan.entries.firstOrNull { it.id == e.source } ?: OrigenPlan.MANUAL,
        )
    }.getOrNull()

    private fun aRegla(e: ReglaE): ReglaCategoria? {
        val categoria = Categoria.deId(e.category) ?: return null
        return ReglaCategoria(e.id, e.keyword, categoria, e.priority)
    }

    private fun fecha(texto: String): LocalDate? = runCatching { LocalDate.parse(texto) }.getOrNull()

    private fun decimal(texto: String): BigDecimal? = runCatching { BigDecimal(texto) }.getOrNull()

    companion object {
        /** `actualizado_en` de las reglas sembradas: más antiguo que cualquier cambio real. */
        const val SIEMBRA = 0L

        const val LARGO_MAXIMO = PorRevisar.LARGO_MAXIMO

        /** Días de margen al buscar las compras de los movimientos de un mes. */
        const val MARGEN_COMPRAS = 7L

        /** Prioridad de las palabras que dejan un comercio en otros gastos u otros ingresos: cualquier otra les gana. */
        const val PRIORIDAD_DEJAR = 0

        /** Categorías con palabras clave de fábrica, en el orden de los selectores ([Categoria]). */
        val CATEGORIAS_CON_PALABRAS: List<Categoria> = Categoria.entries.filter { it in ReglasIniciales.CATEGORIAS }

        /**
         * Categorías que se pueden elegir al crear una regla desde un comercio: todas menos otros ingresos y otros
         * gastos, que son lo que queda cuando ninguna regla encaja. Inversión y traspaso valen para lo que la app no
         * ve sola: una aportación a un bróker que no es Trade Republic o un traspaso a una cuenta que no está en la app.
         */
        val CATEGORIAS_DE_REGLA: List<Categoria> =
            Categoria.entries.filter { it != Categoria.OTROS_INGRESOS && it != Categoria.OTROS_GASTOS }

        /**
         * Categorías de las que se aprende al cambiar a mano un movimiento ([aprender]): las de [CATEGORIAS_DE_REGLA] sin
         * traspaso ni inversión, que se eligen solo con «Crear una regla con este comercio».
         */
        val CATEGORIAS_QUE_SE_APRENDEN: List<Categoria> =
            CATEGORIAS_DE_REGLA.filter { it != Categoria.TRASPASO && it != Categoria.INVERSION }

        /**
         * Categorías de una regla por cuenta (ver [aprender]): todas menos traspaso, que nunca es lo que va a una cuenta de
         * fuera de la app.
         */
        val CATEGORIAS_POR_CUENTA: List<Categoria> = Categoria.entries.filter { it != Categoria.TRASPASO }

        /**
         * Si al cambiar una pata de un traspaso a [categoria] se ofrece ponerlas todas en ella: en una de gasto (la entrada
         * devuelve la salida y el total no cambia), en otros gastos o en otros ingresos. En una de ingresos (nómina,
         * ventas…) o en inversión no: la salida contaría como gasto con ese nombre.
         */
        fun todasLasPatasEn(categoria: Categoria): Boolean = categoria.esGasto || categoria == Categoria.OTROS_INGRESOS

        /**
         * Las palabras añadidas desde la app van en el bloque de prioridad de su categoría, como las
         * iniciales: dentro del bloque gana la palabra más larga. Inversión y traspaso, que no tienen palabras
         * iniciales, van en el último bloque; otros gastos y otros ingresos, por debajo de todas.
         */
        fun prioridadDe(categoria: Categoria): Int = ReglasIniciales.prioridadDe(categoria)

        /**
         * Si esta regla tiene la misma palabra que [palabra] (ya normalizada) en el mismo sentido que [categoria]: una
         * palabra puede estar a la vez en una categoría de ingresos y en otra de gastos ([Categorizador.mismoSentido]).
         */
        private fun ReglaE.mismaPalabra(palabra: String, categoria: Categoria): Boolean =
            Texto.normalizar(keyword) == palabra &&
                Categorizador.mismoSentido(Categoria.deId(category) ?: Categoria.OTROS_GASTOS, categoria)
    }
}
