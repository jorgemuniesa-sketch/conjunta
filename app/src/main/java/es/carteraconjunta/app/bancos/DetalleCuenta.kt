package es.carteraconjunta.app.bancos

import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.banco.EntradasYSalidas
import es.carteraconjunta.core.banco.SaldoReconstruido
import es.carteraconjunta.core.banco.SerieSaldo
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException

/*
 * Lo que la pantalla de una cuenta calcula fuera del hilo de la pantalla: el saldo de los últimos 90 días, lo que ha
 * entrado y salido este mes y los últimos movimientos por día. Sin Compose, para probarlo sin pintar nada.
 */

/** El saldo día a día de una cuenta y lo que se ha movido en ella en [mes]. */
internal data class DetalleCuenta(
    /** El saldo de cada día de los últimos 90, reconstruido hacia atrás ([SaldoReconstruido]). */
    val serie: SerieSaldo,
    val mes: YearMonth,
    /** Lo que ha entrado y salido de la cuenta en [mes], contando todo lo que se mueve en ella. */
    val delMes: EntradasYSalidas,
)

/** Los últimos movimientos de una cuenta, por día y del más reciente al más antiguo. */
internal data class UltimosMovimientos(
    val porDia: List<Pair<LocalDate, List<Movimiento>>>,
    val cantidad: Int,
    /** Si la cuenta tiene más movimientos de los que se enseñan: sale «Ver más». */
    val hayMas: Boolean,
)

/** Cuántos movimientos se enseñan al abrir una cuenta, y cuántos más carga cada «Ver más». */
internal const val MOVIMIENTOS_POR_PAGINA = 20

/**
 * El detalle de la cuenta, vivo: se vuelve a calcular cuando cambian sus movimientos. [saldo] y [fechaSaldo] son los
 * guardados en la cuenta; al cambiar, la pantalla pide un flujo nuevo.
 */
internal fun detalleDeCuenta(
    repo: RepositorioBancos,
    cuentaId: String,
    saldo: Dinero?,
    fechaSaldo: LocalDate?,
    hoy: LocalDate,
): Flow<DetalleCuenta> {
    val periodo = hoy.minusDays(SaldoReconstruido.DIAS.toLong())
    // Si el saldo guardado es anterior al periodo, hacen falta también los movimientos posteriores a su fecha.
    val desde = if (fechaSaldo != null && fechaSaldo.isBefore(periodo)) fechaSaldo else periodo
    return combine(repo.movimientosDesde(cuentaId, desde), repo.primerMovimiento(cuentaId)) { filas, primero ->
        calcularDetalle(saldo, fechaSaldo, filas.mapNotNull(::aMovimiento), primero?.let(::fecha), hoy)
    }
}

/** [movimientos] son los vivos de la cuenta desde el principio del periodo; [primerMovimiento], la fecha del más antiguo que tiene. */
internal fun calcularDetalle(
    saldo: Dinero?,
    fechaSaldo: LocalDate?,
    movimientos: List<Movimiento>,
    primerMovimiento: LocalDate?,
    hoy: LocalDate,
): DetalleCuenta {
    val mes = YearMonth.from(hoy)
    return DetalleCuenta(
        serie = SaldoReconstruido.serie(saldo, fechaSaldo, movimientos, hoy, primerMovimiento),
        mes = mes,
        delMes = EntradasYSalidas.delMes(movimientos, mes),
    )
}

/** Los [cuantos] movimientos más recientes de la cuenta, vivos: se piden uno más para saber si quedan. */
internal fun ultimosDeCuenta(repo: RepositorioBancos, cuentaId: String, cuantos: Int): Flow<UltimosMovimientos> =
    repo.ultimosMovimientos(cuentaId, cuantos + 1).map { filas -> agruparUltimos(filas.mapNotNull(::aMovimiento), cuantos) }

/** [recientes] llegan del más reciente al más antiguo, con uno más de [cuantos] si la cuenta tiene más. */
internal fun agruparUltimos(recientes: List<Movimiento>, cuantos: Int): UltimosMovimientos {
    val visibles = recientes.take(cuantos)
    return UltimosMovimientos(
        porDia = visibles.groupBy { it.fecha }.toSortedMap(compareByDescending { it }).toList(),
        cantidad = visibles.size,
        hayMas = recientes.size > cuantos,
    )
}

internal fun saldoDe(cuenta: CuentaE): Dinero? = cuenta.balanceCents?.let(::Dinero)

internal fun fechaSaldoDe(cuenta: CuentaE): LocalDate? = cuenta.balanceDate?.let(::fecha)

// ---- Conversión desde Room. Indulgente: una fila rara se salta en vez de tumbar la pantalla. ----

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
    mcc = e.mcc,
    codigoBanco = e.bankCode,
)

private fun fecha(texto: String): LocalDate? = try {
    LocalDate.parse(texto)
} catch (e: DateTimeParseException) {
    null
}
