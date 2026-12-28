package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.ui.graficos.Parte
import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.app.ui.graficos.Reparto
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.AportacionSemanal
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.inversiones.ConceptoInversion
import es.carteraconjunta.core.inversiones.CosteAnual
import es.carteraconjunta.core.inversiones.CosteCartera
import es.carteraconjunta.core.inversiones.EtfDeLosPlanes
import es.carteraconjunta.core.inversiones.EvolucionCartera
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.MotivoEtf
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.inversiones.PlanesParados
import es.carteraconjunta.core.inversiones.RentabilidadCartera
import es.carteraconjunta.core.inversiones.SavebackYRedondeos
import es.carteraconjunta.core.inversiones.Posicion
import es.carteraconjunta.core.inversiones.Tenencia
import es.carteraconjunta.core.inversiones.ValoracionEtf
import es.carteraconjunta.core.inversiones.ValoracionTotal
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/*
 * Lo que la pestaña Cartera y la pantalla de un ETF pintan, ya calculado fuera del hilo de la pantalla. Sin Android ni
 * Compose, para probarlo con JUnit. Las cuentas de dinero son las de core ([es.carteraconjunta.core.inversiones]).
 */

/** Un ETF con posición en la vista: una fila de «Tus ETF». */
internal data class FilaCartera(
    val etf: FilaEtf,
    /** Sus datos; null si el ETF ya no está en la lista (se borró y quedan compras suyas). */
    val fondo: Fondo?,
    /** Lo que pesa en la cartera de la vista, en tanto por ciento con un decimal. Todas las filas suman 100,0. */
    val peso: BigDecimal,
    /** Su color: el mismo que tiene en el reparto de Inicio. */
    val color: Int,
)

/** La cartera de una vista. La conjunta no tiene. */
internal data class CarteraDeVista(
    val cifras: CifrasPanel,
    /** Los ETF con posición, del que más vale al que menos. */
    val filas: List<FilaCartera>,
    /** Los ETF dados de alta que no tienen posición en esta vista. */
    val sinPosicion: List<Fondo>,
    val coste: CosteCartera,
    /** Lo que pone cada semana cada persona de la vista y de dónde sale ([AportacionSemanal]). */
    val aportaciones: Map<Persona, AportacionSemanal>,
    /** Los puntos del gráfico «Aportado y valor»: el valor y lo aportado hasta cada día. */
    val evolucion: List<PuntoEvolucion>,
    /** Cómo le ha ido la bolsa a esta cartera en cada periodo que se puede contar; vacío si no hay nada que contar. */
    val mercado: Map<PeriodoMercado, MercadoDePeriodo> = emptyMap(),
    /** El último dato real más antiguo de las posiciones de la vista (la partida o el último cuadre); null sin posiciones. */
    val datoReal: LocalDate? = null,
    /** Hay que cuadrar con Trade Republic ([hayQueCuadrar]). */
    val porCuadrar: Boolean = false,
    /** Lo que hay que cuadrar es un posible split. */
    val porSplit: Boolean = false,
) {
    /** Si hay algo que enseñar: alguna posición o alguna compra a coste. */
    val conPosiciones: Boolean get() = filas.isNotEmpty() || cifras.sinAsignar != Dinero.CERO
}

/** La posición en un ETF, de una persona o de las dos. */
internal data class PosicionDeEtf(
    val participaciones: BigDecimal,
    val valor: Dinero,
    val invertido: Dinero,
    val ganancia: Dinero,
    val rentabilidad: BigDecimal?,
    /** Lo que ha costado de media cada participación ([Posicion.precioMedio]). */
    val precioMedio: BigDecimal?,
    /** No hay ningún precio: todo cuenta a coste. */
    val sinPrecio: Boolean,
    /** El día del cuadre con Trade Republic que manda en la posición; null si aún manda la partida. */
    val cuadre: LocalDate? = null,
    /** Hay compras deducidas desde el último dato real: cuadrar con Trade Republic las deja exactas. */
    val conCompras: Boolean = false,
    /** El último dato real más antiguo de la posición (la partida o el último cuadre). */
    val datoReal: LocalDate? = null,
    /** Hay que cuadrar con Trade Republic ([hayQueCuadrar]). */
    val porCuadrar: Boolean = false,
    /** Lo que hay que cuadrar es un posible split. */
    val porSplit: Boolean = false,
    /** Lo ganado (o perdido) al vender participaciones de este ETF ([es.carteraconjunta.core.inversiones.Cifras.realizada]). */
    val realizada: Dinero = Dinero.CERO,
)

/** Todo lo de un ETF para su pantalla. */
internal data class FichaEtf(
    val fondo: Fondo,
    /** La posición de las dos personas juntas; null si nadie tiene. */
    val total: PosicionDeEtf?,
    /** La de cada persona que tiene. */
    val porPersona: Map<Persona, PosicionDeEtf>,
    /** Sus cierres, del más antiguo al más reciente. */
    val precios: List<Precio>,
    val estadoPrecio: EstadoPrecio,
    /** Sus compras deducidas, de la más reciente a la más antigua. */
    val compras: List<Compra>,
    /** Los planes que lo compran. */
    val planes: List<Plan>,
    /** Lo que cuesta al año la posición total; null sin TER o sin posición. */
    val costeAlAno: Dinero?,
)

/** Lo que la app sabe hoy de un ETF de una persona, para cuadrarlo con lo que dice Trade Republic. */
internal data class PosicionACuadrar(
    val fondo: Fondo,
    /** Las participaciones que calcula la app. */
    val participaciones: BigDecimal,
    /** De ellas, las que vienen de compras deducidas después del último dato real (la partida o el último cuadre). */
    val deCompras: BigDecimal,
    /** El día del último cuadre, o null si aún manda la partida (o no hay nada). */
    val cuadre: LocalDate?,
) {
    /** Hay compras desde el último dato real: cuadrar las deja como las pone Trade Republic. */
    val conCompras: Boolean get() = deCompras.signum() != 0
}

/** Cada cuánto se propone cuadrar con Trade Republic si hay compras de los planes: unas cuatro semanas. */
internal const val DIAS_PARA_CUADRAR = 28L

/**
 * Si se pide cuadrar con Trade Republic («Participaciones por cuadrar»): con un posible split sin cuadrar, siempre; si no,
 * cuando hay compras deducidas desde el último dato real y ese dato tiene ya [DIAS_PARA_CUADRAR] días. Con un plan semanal
 * siempre hay compras: pedirlo cada semana era ruido.
 */
internal fun hayQueCuadrar(conCompras: Boolean, datoReal: LocalDate?, hoy: LocalDate, split: Boolean): Boolean =
    split || (conCompras && (datoReal == null || !datoReal.plusDays(DIAS_PARA_CUADRAR).isAfter(hoy)))

/**
 * El último dato real más antiguo (la partida o el último cuadre) de las posiciones de [personas] que hoy tienen
 * participaciones, de todos los ETF o solo del [isin].
 */
internal fun datoReal(datos: DatosPanel, personas: Set<Persona>, hoy: LocalDate, isin: String? = null): LocalDate? =
    Tenencia.todas(datos.partida, datos.compras, datos.cuadres)
        .filter { it.persona in personas && (isin == null || it.isin == isin) }
        .mapNotNull { t ->
            val estado = t.estado(hoy)
            if (estado.participaciones.signum() > 0) estado.cuadre ?: t.desde else null
        }
        .minOrNull()

/** Un posible split de [fondo] que alguna de [personas] aún no ha cuadrado. */
internal data class AvisoSplit(val fondo: Fondo, val salto: HistoricoPrecios.Salto, val personas: Set<Persona>)

internal data class EstadoCartera(
    val hoy: LocalDate,
    val fondos: List<Fondo>,
    /** Los planes dados de alta o ya aceptados. */
    val planes: List<Plan>,
    /** Los que la app ha detectado y esperan que alguien les elija el ETF. */
    val detectados: List<Plan>,
    val partidas: List<Participaciones>,
    /** Todas las compras deducidas, de la más reciente a la más antigua. */
    val compras: List<Compra>,
    /** El último precio de cada ETF y si está antiguo. */
    val precios: Map<String, EstadoPrecio>,
    val vistas: Map<Vista, CarteraDeVista>,
    val fichas: Map<String, FichaEtf>,
    /** Los cuadres con Trade Republic, del más reciente al más antiguo. */
    val cuadres: List<Cuadre> = emptyList(),
    /** Los ETF de cada persona tal como los calcula la app hoy: primero los que tiene, del que más vale al que menos. */
    val paraCuadrar: Map<Persona, List<PosicionACuadrar>> = emptyMap(),
    /** Por qué cada compra va a su ETF, lo que se propone para lo que no tiene y los ETF que dicen los conceptos y faltan. */
    val asignaciones: Asignaciones = Asignaciones(),
    /** Planes dados de alta a mano que han dejado de ejecutarse: se propone terminarlos ([PlanesParados]). */
    val parados: List<PlanesParados.Parado> = emptyList(),
    /**
     * Planes detectados que la app ha dado por terminados hace poco porque otro igual se lleva las salidas que quedan: el
     * terminado y el que sigue. Se dice cuál sigue por si el que se paró en Trade Republic fue el otro.
     */
    val gemelos: List<Pair<Plan, Plan>> = emptyList(),
    /** Los ETF con un posible split después del último dato real de alguien que los tiene: hay que cuadrar. */
    val splits: List<AvisoSplit> = emptyList(),
    /** El ETF al que cada persona lleva el Saveback y los redondeos; quien no lo ha elegido no sale ([SavebackYRedondeos]). */
    val destinoSaveback: Map<Persona, String> = emptyMap(),
    /** Cuántas salidas de Trade Republic son la ejecución de cada plan, por su id ([ComprasAutomaticas.repartir]). */
    val salidasDePlan: Map<String, Int> = emptyMap(),
) {
    /** Las compras que esperan que alguien les asigne el ETF. */
    val comprasSinAsignar: List<Compra> get() = compras.filter { it.isin == null }

    /**
     * Cuántas cosas esperan una decisión en lo pendiente: una por cada fila de sus tarjetas que pide algo (ETF por dar de
     * alta, posibles splits, planes que ya no se ejecutan, planes detectados y compras sin ETF). Los [gemelos] no cuentan:
     * la app ya ha elegido cuál sigue y no piden nada. Es lo que dice la línea plegada de Cartera y el aviso de Inicio
     * ([Companion.porDecidir]).
     */
    val porDecidir: Int
        get() = contarPorDecidir(asignaciones.nuevos.size, splits.size, parados.size, detectados.size, comprasSinAsignar.size)

    /** El nombre de un ETF; si aún no está dado de alta, el que dice el concepto de sus compras o, si no, su ISIN. */
    fun nombreFondo(isin: String?): String =
        fondos.firstOrNull { it.isin == isin }?.nombre ?: asignaciones.nuevos.firstOrNull { it.isin == isin }?.nombre ?: isin.orEmpty()

    fun motivo(compra: Compra): MotivoEtf? = asignaciones.motivos[compra.clave]

    /** Los ETF dados de alta para elegir el de algo de [persona]: primero los que ya tiene, luego los demás. */
    fun fondosPara(persona: Persona): List<Fondo> {
        val suyos = EtfDeLosPlanes.etfsDe(persona, partidas, cuadres, compras, planes)
        return fondos.sortedByDescending { it.isin in suyos }
    }

    companion object {

        fun de(
            datos: DatosPanel,
            fondos: List<Fondo>,
            todosLosPlanes: List<Plan>,
            hoy: LocalDate,
            ahora: Instant,
            movimientos: List<Movimiento> = emptyList(),
            destinoSaveback: Map<Persona, String> = emptyMap(),
        ): EstadoCartera {
            val detectados = detectados(todosLosPlanes)
            val planes = todosLosPlanes - detectados.toSet()
            // Como en Inicio: con todo lo que se sabe, también las compras deducidas de Trade Republic.
            val valoracion = Panel.valorar(datos, hoy)
            val asignaciones = Asignaciones.de(datos, fondos, todosLosPlanes, movimientos)
            // Un ETF que aún no está dado de alta se llama como lo llama el concepto de sus compras.
            val nombres = asignaciones.nuevos.mapNotNull { n -> n.nombre?.let { n.isin to it } }.toMap() + fondos.associate { it.isin to it.nombre }
            val historico = HistoricoPrecios(datos.precios)
            val fotos = datos.fotos.sortedBy { it.fecha }
            val preciosPorIsin = datos.precios.groupBy { it.isin }.mapValues { (_, lista) -> lista.sortedBy { it.fecha } }
            val estadoPrecios = EstadoPrecios.de(fondos.map { it.isin }, datos.precios, ahora)
            val compras = datos.compras.sortedWith(compareByDescending<Compra> { it.fecha }.thenBy { it.movimientoId })
            val splits = splits(fondos, datos, historico, hoy)
            val aportaciones = Persona.entries.associateWith { AportacionSemanal.de(it, todosLosPlanes, datos.cuentas, movimientos, hoy) }
            return EstadoCartera(
                hoy = hoy,
                fondos = fondos,
                planes = planes,
                detectados = detectados,
                partidas = datos.partida,
                compras = compras,
                precios = estadoPrecios,
                vistas = Vista.entries.associateWith { vista ->
                    carteraDe(vista, valoracion, datos, fondos, nombres, aportaciones, fotos, hoy, historico, splits)
                },
                fichas = fondos.associate { fondo ->
                    fondo.isin to ficha(
                        fondo, valoracion, datos, compras, planes, preciosPorIsin[fondo.isin].orEmpty(),
                        estadoPrecios.getValue(fondo.isin), hoy, splits,
                    )
                },
                cuadres = datos.cuadres.sortedWith(compareByDescending<Cuadre> { it.fecha }.thenBy { it.persona }.thenBy { it.isin }),
                paraCuadrar = Persona.entries.associateWith { paraCuadrar(it, fondos, datos, valoracion, hoy) },
                asignaciones = asignaciones,
                parados = parados(datos, movimientos, todosLosPlanes, fondos),
                gemelos = gemelos(todosLosPlanes, hoy),
                salidasDePlan = Persona.entries.flatMap { persona ->
                    val suyos = EtfDeLosPlanes.fondosDe(persona, fondos, datos.partida, datos.compras, todosLosPlanes)
                    ComprasAutomaticas.repartir(
                        ComprasAutomaticas.salidasDeInversion(persona, datos.cuentas, movimientos),
                        todosLosPlanes.filter { it.persona == persona },
                        { ConceptoInversion.etf(it, fondos, suyos)?.isin },
                    ) { it.id }.values
                }.groupingBy { it.id }.eachCount(),
                splits = splits,
                destinoSaveback = destinoSaveback,
            )
        }

        /**
         * Cuántas cosas esperan una decisión en Cartera ([EstadoCartera.porDecidir]) sin calcular lo demás de la pestaña:
         * lo que dice el aviso de Inicio, con los mismos datos y las mismas cuentas, para que diga lo mismo que Cartera.
         */
        fun porDecidir(datos: DatosPanel, fondos: List<Fondo>, todosLosPlanes: List<Plan>, hoy: LocalDate, movimientos: List<Movimiento>): Int =
            contarPorDecidir(
                nuevos = Asignaciones.de(datos, fondos, todosLosPlanes, movimientos).nuevos.size,
                splits = splits(fondos, datos, HistoricoPrecios(datos.precios), hoy).size,
                parados = parados(datos, movimientos, todosLosPlanes, fondos).size,
                detectados = detectados(todosLosPlanes).size,
                compras = datos.compras.count { it.isin == null },
            )

        /** Lo que suma lo pendiente: una cosa por cada fila de sus tarjetas que pide algo. */
        private fun contarPorDecidir(nuevos: Int, splits: Int, parados: Int, detectados: Int, compras: Int): Int =
            nuevos + splits + parados + detectados + compras

        /** Los planes que la app ha detectado y esperan que alguien les elija el ETF. */
        private fun detectados(planes: List<Plan>): List<Plan> = planes.filter { it.origen == OrigenPlan.DETECTADO && it.isin == null }

        /** Los planes dados de alta a mano que han dejado de ejecutarse ([PlanesParados]). */
        private fun parados(datos: DatosPanel, movimientos: List<Movimiento>, planes: List<Plan>, fondos: List<Fondo>): List<PlanesParados.Parado> =
            PlanesParados.buscar(datos.cuentas, movimientos, planes, datos.compras, fondos, datos.partida)
                .filter { it.plan.origen == OrigenPlan.MANUAL && it.sustituto == null }

        /**
         * Los posibles splits ([HistoricoPrecios.saltos]) que aún no se han cuadrado: el último salto de cada ETF, si es
         * posterior al último dato real (la partida o el último cuadre) de alguien que tiene participaciones de él hoy.
         * Hasta que se cuadre, la app cuenta las participaciones de antes con el precio de después y el valor se hunde.
         */
        private fun splits(fondos: List<Fondo>, datos: DatosPanel, historico: HistoricoPrecios, hoy: LocalDate): List<AvisoSplit> =
            Tenencia.todas(datos.partida, datos.compras, datos.cuadres)
                .mapNotNull { t ->
                    val salto = historico.saltos(t.isin).lastOrNull { !it.fecha.isAfter(hoy) } ?: return@mapNotNull null
                    val estado = t.estado(hoy)
                    val real = estado.cuadre ?: t.desde ?: return@mapNotNull null
                    if (estado.participaciones.signum() > 0 && salto.fecha.isAfter(real)) Triple(t.isin, salto, t.persona) else null
                }
                .groupBy { it.first }
                .mapNotNull { (isin, lista) ->
                    val fondo = fondos.firstOrNull { it.isin == isin } ?: return@mapNotNull null
                    AvisoSplit(fondo, lista.first().second, lista.map { it.third }.toSortedSet())
                }

        /** Cuánto tiempo se dice cuál de dos planes iguales sigue, desde el fin del que se dio por parado. */
        private const val DIAS_AVISO_GEMELO = 35L

        /**
         * Los planes detectados terminados en las últimas semanas que tienen un plan igual (persona, importe y día) de otro
         * ETF que empezó antes de ese fin y sigue sin fin: el que [PlanesParados] dio por parado y el que sigue.
         */
        private fun gemelos(planes: List<Plan>, hoy: LocalDate): List<Pair<Plan, Plan>> =
            planes.filter { it.origen == OrigenPlan.DETECTADO && it.isin != null }.mapNotNull { parado ->
                val fin = parado.fin?.takeIf { it.isBefore(hoy) && !hoy.isAfter(it.plusDays(DIAS_AVISO_GEMELO)) } ?: return@mapNotNull null
                planes.filter {
                    it.id != parado.id && it.persona == parado.persona && it.importe == parado.importe &&
                        it.diaSemana == parado.diaSemana && it.fin == null && it.isin != null && it.isin != parado.isin &&
                        !it.inicio.isAfter(fin)
                }.minWithOrNull(compareBy<Plan>({ it.inicio }, { it.id }))?.let { parado to it }
            }

        /** Todos los ETF dados de alta, con lo que la app calcula hoy para [persona]: delante, los que tiene. */
        private fun paraCuadrar(
            persona: Persona,
            fondos: List<Fondo>,
            datos: DatosPanel,
            valoracion: ValoracionTotal,
            hoy: LocalDate,
        ): List<PosicionACuadrar> {
            val valor = valoracion.de(persona).etfs.associate { it.isin to it.valor.centimos }
            return fondos.map { fondo ->
                val estado = Tenencia(persona, fondo.isin, datos.partida, datos.compras, datos.cuadres).estado(hoy)
                PosicionACuadrar(fondo, estado.participaciones, estado.compradas, estado.cuadre)
            }.sortedWith(
                compareByDescending<PosicionACuadrar> { it.participaciones.signum() != 0 }
                    .thenByDescending { valor[it.fondo.isin] ?: 0L }
                    .thenBy { it.fondo.nombre },
            )
        }

        private fun carteraDe(
            vista: Vista,
            valoracion: ValoracionTotal,
            datos: DatosPanel,
            fondos: List<Fondo>,
            nombres: Map<String, String>,
            aportaciones: Map<Persona, AportacionSemanal>,
            fotos: List<Foto>,
            hoy: LocalDate,
            historico: HistoricoPrecios,
            splits: List<AvisoSplit>,
        ): CarteraDeVista {
            // Sin cuentas: aquí solo interesa la cartera, no el patrimonio.
            val cifras = Panel.cifras(valoracion, emptyList(), vista, nombres)
            val personas = personasDe(vista)
            val porIsin = fondos.associateBy { it.isin }
            val partes = cifras.etfs.map { Parte(it.isin, it.nombre, it.valor) } +
                listOfNotNull(Parte(SIN_ASIGNAR, SIN_ASIGNAR, cifras.sinAsignar).takeIf { it.importe.centimos > 0 })
            val pesos = Reparto.porciones(partes, Reparto.OTROS, maximo = Int.MAX_VALUE).associate { it.clave to it.porcentaje }
            // El color de cada ETF es el de su porción en el reparto de Inicio, que junta los más pequeños en «Otros».
            val claves = Reparto.porciones(partes, Reparto.OTROS).map { it.clave }
            val filas = cifras.etfs.sortedWith(compareByDescending<FilaEtf> { it.valor.centimos }.thenBy { it.nombre }).map { etf ->
                FilaCartera(
                    etf = etf,
                    fondo = porIsin[etf.isin],
                    peso = pesos[etf.isin] ?: BigDecimal.ZERO.setScale(1),
                    color = claves.indexOf(etf.isin).takeIf { it >= 0 } ?: claves.indexOf(Reparto.OTROS).coerceAtLeast(0),
                )
            }
            val conPosicion = cifras.etfs.mapTo(HashSet()) { it.isin }
            val real = datoReal(datos, personas, hoy)
            val porSplit = splits.any { s -> s.personas.any { it in personas } }
            return CarteraDeVista(
                cifras = cifras,
                filas = filas,
                sinPosicion = if (vista == Vista.CONJUNTA) emptyList() else fondos.filter { it.isin !in conPosicion },
                coste = CosteAnual.deCartera(filas.map { it.etf.isin to it.etf.valor }) { porIsin[it]?.ter },
                aportaciones = aportaciones.filterKeys { it in personas },
                evolucion = evolucion(vista, fotos, datos.compras),
                mercado = Panel.mercado(datos, valoracion, vista, historico),
                datoReal = real,
                porCuadrar = hayQueCuadrar(cifras.etfs.any { it.conCompras }, real, hoy, porSplit),
                porSplit = porSplit,
            )
        }

        /**
         * El valor de la cartera de la vista cada día con foto ([fotos], ya ordenadas por fecha), desde el primero con
         * cartera, y lo aportado desde ese primer día ([EvolucionCartera]): la misma base que «Cómo va la bolsa». Cada punto
         * lleva también lo comprado ese día, que se marca en la línea. Es la de «Aportado y valor» y la de la evolución de
         * la cartera de Inicio: las dos dicen lo mismo con el mismo periodo y la misma vista.
         */
        fun evolucion(vista: Vista, fotos: List<Foto>, compras: List<Compra>): List<PuntoEvolucion> {
            if (vista == Vista.CONJUNTA) return emptyList()
            val personas = personasDe(vista)
            val dias = fotos.map { f ->
                f.fecha to when (vista) {
                    Vista.P1 -> f.valorP1
                    Vista.P2 -> f.valorP2
                    else -> f.valorCartera
                }
            }
            return EvolucionCartera.puntos(dias, compras.filter { it.persona in personas }).map {
                PuntoEvolucion(it.fecha, listOf(it.valor, it.aportado), it.aportadoDelDia)
            }
        }

        private fun ficha(
            fondo: Fondo,
            valoracion: ValoracionTotal,
            datos: DatosPanel,
            compras: List<Compra>,
            planes: List<Plan>,
            precios: List<Precio>,
            estadoPrecio: EstadoPrecio,
            hoy: LocalDate,
            splits: List<AvisoSplit>,
        ): FichaEtf {
            val suPartida = datos.partida.filter { it.isin == fondo.isin }
            val susCompras = compras.filter { it.isin == fondo.isin }
            val susCuadres = datos.cuadres.filter { it.isin == fondo.isin }
            fun posicion(etf: ValoracionEtf?, personas: Set<Persona>): PosicionDeEtf? {
                // Vendido entero, sigue saliendo si dejó ganancia o pérdida: es lo único que queda que contar.
                if (etf == null || (etf.participaciones.signum() == 0 && etf.invertido == Dinero.CERO && etf.realizada == Dinero.CERO)) return null
                val real = datoReal(datos, personas, hoy, fondo.isin)
                val split = splits.any { s -> s.fondo.isin == fondo.isin && s.personas.any { it in personas } }
                return PosicionDeEtf(
                    participaciones = etf.participaciones,
                    valor = etf.valor,
                    invertido = etf.invertido,
                    ganancia = etf.ganancia,
                    rentabilidad = etf.rentabilidad,
                    precioMedio = Posicion.precioMedio(
                        suPartida.filter { it.persona in personas },
                        susCompras.filter { it.persona in personas },
                        susCuadres.filter { it.persona in personas },
                    ),
                    sinPrecio = etf.sinPrecio,
                    cuadre = etf.cuadre,
                    conCompras = etf.estimada,
                    datoReal = real,
                    porCuadrar = hayQueCuadrar(etf.estimada, real, hoy, split),
                    porSplit = split,
                    realizada = etf.realizada,
                )
            }
            val total = posicion(valoracion.etfs.firstOrNull { it.isin == fondo.isin }, Persona.entries.toSet())
            return FichaEtf(
                fondo = fondo,
                total = total,
                porPersona = Persona.entries.mapNotNull { persona ->
                    posicion(valoracion.de(persona).etfs.firstOrNull { it.isin == fondo.isin }, setOf(persona))?.let { persona to it }
                }.toMap(),
                precios = precios,
                estadoPrecio = estadoPrecio,
                compras = susCompras,
                planes = planes.filter { it.isin == fondo.isin }
                    .sortedWith(compareBy<Plan> { it.persona }.thenBy { it.inicio }.thenBy { it.id }),
                costeAlAno = total?.let { CosteAnual.deEtf(it.valor, fondo.ter) },
            )
        }

        private fun personasDe(vista: Vista): Set<Persona> = when (vista) {
            Vista.P1 -> setOf(Persona.P1)
            Vista.P2 -> setOf(Persona.P2)
            Vista.TOTAL -> setOf(Persona.P1, Persona.P2)
            Vista.CONJUNTA -> emptySet()
        }

        private const val SIN_ASIGNAR = "sin-asignar"
    }
}

/**
 * Los estados de la pestaña Cartera con cada cambio de los datos. Son cuentas sobre todas las compras y todos los
 * precios: quien lo recoge lo pasa a otro hilo con `flowOn`. Si los datos cambian a mitad, se termina con los que había
 * y se sigue con los más recientes. [inversiones] son las salidas de inversión, por lo que dice su concepto.
 */
internal fun estadosDeCartera(
    datos: Flow<DatosPanel>,
    fondos: Flow<List<Fondo>>,
    planes: Flow<List<Plan>>,
    hoy: LocalDate,
    inversiones: Flow<List<Movimiento>> = flowOf(emptyList()),
    destinoSaveback: Flow<Map<Persona, String>> = flowOf(emptyMap()),
    ahora: () -> Instant = { Instant.now() },
): Flow<EstadoCartera> =
    combine(datos, fondos, planes, inversiones, destinoSaveback) { deDatos, deFondos, dePlanes, deInversiones, destinos ->
        Entrada(deDatos, deFondos, dePlanes, deInversiones, destinos)
    }
        .conflate()
        .map { e -> EstadoCartera.de(e.datos, e.fondos, e.planes, hoy, ahora(), e.inversiones, e.destinos) }

/**
 * La rentabilidad de la cartera de cada vista contando cuándo entró cada euro ([Panel.rentabilidadAnual]), con cada cambio
 * de [datos]. Es lo más lento de la pestaña, así que va aparte y sale vista a vista, empezando por la que se está viendo
 * ([vistaActual]); la de antes se sigue viendo hasta que llega la nueva. Una vista que aún no está se está calculando.
 */
internal fun rentabilidadesDeCartera(datos: Flow<DatosPanel>, hoy: LocalDate, vistaActual: () -> Vista): Flow<Map<Vista, RentabilidadCartera?>> = flow {
    var sabidas = emptyMap<Vista, RentabilidadCartera?>()
    datos.conflate().collect { leidos ->
        val valoracion = Panel.valorar(leidos, hoy)
        val primera = vistaActual()
        for (vista in listOf(primera) + Vista.entries.filter { it != primera }) {
            sabidas = sabidas + (vista to Panel.rentabilidadAnual(leidos, valoracion, vista, hoy))
            emit(sabidas)
        }
    }
}

private class Entrada(
    val datos: DatosPanel,
    val fondos: List<Fondo>,
    val planes: List<Plan>,
    val inversiones: List<Movimiento>,
    val destinos: Map<Persona, String>,
)
