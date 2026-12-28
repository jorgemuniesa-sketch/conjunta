package es.carteraconjunta.app.objetivos

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.Panel
import es.carteraconjunta.app.cartera.RepositorioPanel
import es.carteraconjunta.app.cartera.panel
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.ObjetivoE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.Apunte
import es.carteraconjunta.core.objetivos.DatosObjetivos
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.Objetivos
import es.carteraconjunta.core.objetivos.ProgresoObjetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

/** Repositorio de objetivos de la app, uno por proceso. */
val AppConjunta.objetivos: RepositorioObjetivos
    get() = servicio("objetivos.repo") { RepositorioObjetivos(db, { preferencias.origen }, ::ahora, panel) }

/**
 * Lo que pintan la tarjeta de Inicio y la pantalla: cómo va cada objetivo y los [datos] con los que se ha medido, para
 * poner nombre a las cuentas y decir en el formulario cuánto hay hoy de lo que se elige.
 */
class EstadoObjetivos(val progresos: List<ProgresoObjetivo>, val datos: DatosObjetivos) {
    val cuentas: List<Cuenta> get() = datos.cuentas
}

/**
 * Objetivos de ahorro (`goals`). Cada escritura sella `actualizado_en` y `origen`, y borrar es marcar, así que viajan al
 * otro móvil como las demás tablas. Lo que hay hoy sale de donde lo saca Inicio: la valoración del panel
 * ([Panel.valorar], con estimaciones) y las cuentas con su titular, para que las cifras coincidan al céntimo.
 */
class RepositorioObjetivos(
    private val db: BaseDatos,
    private val origen: () -> String,
    private val ahora: () -> Long,
    private val panel: RepositorioPanel,
    private val hoy: () -> LocalDate = { AppConjunta.hoyMadridFecha() },
) {
    private val dao get() = db.objetivos()

    /** Los objetivos vivos, por orden de creación. */
    val objetivos: Flow<List<Objetivo>> = dao.vivos().map { filas -> filas.mapNotNull(::aObjetivo) }

    /**
     * Lo último que se calculó, para pintarlo al momento al volver a la pantalla o al cambiar de vista en Inicio,
     * mientras llega lo nuevo. null hasta el primer cálculo.
     */
    @Volatile
    var ultimo: EstadoObjetivos? = null
        private set

    /**
     * Cómo va cada objetivo, en el orden de la lista; se recalcula al cambiar los objetivos, las cuentas, los
     * movimientos, la cartera o los precios. Valora toda la cartera en cada cambio: quien lo recoge lo pasa a otro
     * hilo con `flowOn`.
     */
    fun estado(): Flow<EstadoObjetivos> {
        val dia = hoy()
        val paraElRitmo = combine(
            dao.apuntesDesde(Objetivos.desdeCuando(dia).toString()),
            dao.primerosApuntes(),
            dao.cambiosDePartida(),
        ) { apuntes, primeros, cambios -> Triple(apuntes, primeros, cambios) }
        return combine(objetivos, panel.datos, paraElRitmo) { lista, leidos, (apuntes, primeros, cambios) ->
            val valoracion = Panel.valorar(leidos, dia)
            val datos = DatosObjetivos(
                cuentas = leidos.cuentas,
                cartera = Vista.entries.associateWith { valoracion.vista(it) },
                fotos = leidos.fotos,
                apuntes = apuntes.mapNotNull { fila -> fecha(fila.fecha)?.let { apunte(fila, it) } },
                primerApunte = primeros.mapNotNull { fila -> fecha(fila.fecha)?.let { fila.cuenta to it } }.toMap(),
                partidaCambiada = cambios.mapNotNull { fila ->
                    Persona.entries.firstOrNull { it.id == fila.persona }?.let { it to Fechas.deMadrid(Instant.ofEpochMilli(fila.cambio)) }
                }.toMap(),
            )
            EstadoObjetivos(Objetivos.progresos(lista, datos, dia), datos)
        }.conflate().onEach { ultimo = it }
    }

    /** Guarda un objetivo nuevo o cambiado ([Objetivo.id] decide cuál). */
    suspend fun guardar(objetivo: Objetivo) = dao.guardar(
        ObjetivoE(
            id = objetivo.id,
            name = objetivo.nombre,
            targetCents = objetivo.importe.centimos,
            deadline = objetivo.fechaLimite?.toString(),
            scope = scope(objetivo.vista),
            counts = objetivo.queCuenta.id,
            accountId = objetivo.cuentaId,
            icon = objetivo.icono.id,
            createdAt = objetivo.creadoEn,
            actualizadoEn = ahora(),
            origen = origen(),
        ),
    )

    /** Borra el objetivo con marca, para que el borrado llegue al otro móvil. Devuelve false si ya no estaba. */
    suspend fun borrar(id: String): Boolean = dao.borrar(id, ahora(), origen()) > 0

    /** La hora de creación de un objetivo nuevo: la de los cambios de este móvil. */
    fun horaDeCreacion(): Long = ahora()

    private val nuevoPedido = AtomicBoolean(false)

    /** La tarjeta de Inicio pide que la pantalla de objetivos se abra ya con el formulario de uno nuevo. */
    fun pedirNuevo() = nuevoPedido.set(true)

    /** true una sola vez tras [pedirNuevo]: lo recoge la pantalla al abrirse. */
    fun tomarPeticionDeNuevo(): Boolean = nuevoPedido.getAndSet(false)

    companion object {
        fun scope(vista: Vista): String = vista.name.lowercase()

        private fun fecha(texto: String): LocalDate? = runCatching { LocalDate.parse(texto) }.getOrNull()

        /** El apunte de [fila] del día [dia], con lo que dice si es una devolución y de qué gasto ([Apunte.de]). */
        private fun apunte(fila: FilaApunte, dia: LocalDate): Apunte = Apunte.de(
            Movimiento(
                cuentaId = fila.cuenta,
                id = fila.id,
                fecha = dia,
                importe = Dinero(fila.centimos),
                descripcion = "",
                contraparte = null,
                origen = OrigenMovimiento.BANCO,
                categoria = fila.categoria?.let { Categoria.deId(it) },
                origenCategoria = fila.origenCategoria?.let { OrigenCategoria.deId(it) },
                parId = fila.par,
            ),
        )

        /** Conversión desde Room. Indulgente: una fila rara (de otra versión) se salta en vez de tumbar la app. */
        internal fun aObjetivo(e: ObjetivoE): Objetivo? {
            val vista = Vista.entries.firstOrNull { scope(it) == e.scope } ?: return null
            val queCuenta = QueCuenta.deId(e.counts) ?: return null
            if (e.targetCents <= 0 || e.name.isBlank()) return null
            val limite = if (e.deadline == null) null else fecha(e.deadline) ?: return null
            return Objetivo(
                id = e.id,
                nombre = e.name,
                importe = Dinero(e.targetCents),
                fechaLimite = limite,
                vista = vista,
                queCuenta = queCuenta,
                cuentaId = e.accountId.takeIf { queCuenta == QueCuenta.CUENTA },
                icono = IconoObjetivo.deId(e.icon),
                creadoEn = e.createdAt,
            )
        }
    }
}
