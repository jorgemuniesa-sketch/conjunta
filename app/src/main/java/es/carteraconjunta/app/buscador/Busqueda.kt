package es.carteraconjunta.app.buscador

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.busqueda.Buscador
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.busqueda.Grupo
import es.carteraconjunta.core.busqueda.Orden
import es.carteraconjunta.core.busqueda.Periodo
import es.carteraconjunta.core.busqueda.TipoMovimiento
import es.carteraconjunta.core.busqueda.TotalesFiltro
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import java.time.LocalDate

/*
 * Lo que el buscador calcula fuera del hilo de la pantalla y cómo guarda su filtro. Sin Android ni Compose, para
 * probarlo con JUnit.
 */

/** Una búsqueda ya hecha: el filtro con el que se hizo y todo lo que se pinta de ella. */
internal class Busqueda(
    val filtro: Filtro,
    val resultado: List<Movimiento>,
    val totales: TotalesFiltro,
    val grupos: List<Grupo>,
    /** El neto de cada día de [grupos]. */
    val netos: Map<LocalDate, Dinero>,
    val cuentasPorId: Map<String, Cuenta>,
    /** Las notas y las etiquetas con las que se buscó, para pintarlas y para el CSV. */
    val anotaciones: Anotaciones = Anotaciones.NINGUNA,
)

/**
 * Filtra, ordena, suma y agrupa. Recorre todos los movimientos leídos, así que la pantalla lo llama fuera de su hilo.
 * [anotaciones] son las notas y las etiquetas: el texto también se busca en ellas y el filtro de etiquetas las usa.
 */
internal fun buscar(
    movimientos: List<Movimiento>,
    cuentas: List<Cuenta>,
    filtro: Filtro,
    hoy: LocalDate,
    anotaciones: Anotaciones = Anotaciones.NINGUNA,
): Busqueda {
    val resultado = Buscador.filtrar(movimientos, cuentas, filtro, hoy, anotaciones)
    val grupos = Buscador.agrupar(resultado, filtro.orden)
    return Busqueda(
        filtro = filtro,
        resultado = resultado,
        totales = Buscador.totales(resultado),
        grupos = grupos,
        netos = grupos.mapNotNull { grupo -> grupo.fecha?.let { it to grupo.neto } }.toMap(),
        cuentasPorId = cuentas.associateBy { it.id },
        anotaciones = anotaciones,
    )
}

private const val SEPARADOR = "\n"
private const val CAMPOS_FILTRO = 11

/** Lo que guardaba la versión anterior, sin las etiquetas: se sigue entendiendo. */
private const val CAMPOS_FILTRO_SIN_ETIQUETAS = 10

/**
 * El filtro como lista de textos, que es lo que admite el estado guardado de la pantalla. La vista no va: es la de
 * toda la app y se guarda en las preferencias.
 */
internal fun filtroATextos(filtro: Filtro): List<String> = listOf(
    filtro.texto,
    filtro.cuentas.joinToString(SEPARADOR),
    filtro.categorias.joinToString(SEPARADOR) { it.id },
    filtro.tipos.joinToString(SEPARADOR) { it.name },
    filtro.periodo.name,
    filtro.desde?.toString().orEmpty(),
    filtro.hasta?.toString().orEmpty(),
    filtro.minimo?.centimos?.toString().orEmpty(),
    filtro.maximo?.centimos?.toString().orEmpty(),
    filtro.orden.name,
    filtro.etiquetas.joinToString(SEPARADOR),
)

/**
 * Lo guardado con [filtroATextos]. Lo que no se reconoce (una categoría que ya no existe, una fecha rara) queda como
 * en un filtro nuevo; null si la lista no es de las suyas.
 */
internal fun filtroDeTextos(textos: List<String>): Filtro? {
    if (textos.size != CAMPOS_FILTRO && textos.size != CAMPOS_FILTRO_SIN_ETIQUETAS) return null
    return Filtro(
        texto = textos[0],
        cuentas = textos[1].partes().toSet(),
        categorias = textos[2].partes().mapNotNullTo(LinkedHashSet()) { id -> Categoria.entries.firstOrNull { it.id == id } },
        etiquetas = textos.getOrNull(10)?.partes()?.toSet().orEmpty(),
        tipos = textos[3].partes().mapNotNullTo(LinkedHashSet()) { nombre -> TipoMovimiento.entries.firstOrNull { it.name == nombre } },
        periodo = Periodo.entries.firstOrNull { it.name == textos[4] } ?: Periodo.ESTE_MES,
        desde = fechaGuardada(textos[5]),
        hasta = fechaGuardada(textos[6]),
        minimo = textos[7].toLongOrNull()?.let(::Dinero),
        maximo = textos[8].toLongOrNull()?.let(::Dinero),
        orden = Orden.entries.firstOrNull { it.name == textos[9] } ?: Orden.FECHA_RECIENTE,
    )
}

private fun String.partes(): List<String> = split(SEPARADOR).filter { it.isNotEmpty() }

private fun fechaGuardada(texto: String): LocalDate? = runCatching { LocalDate.parse(texto) }.getOrNull()
