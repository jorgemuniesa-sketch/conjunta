package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.banco.NombreCuenta
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.CuadreE
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.FilaTrE
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.FotoE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.ParticipacionesE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.PrecioE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.OperacionCsv
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Titular
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/*
 * Paso entre las filas de Room y el modelo de core. Las filas que no se entienden (un valor desconocido
 * que llegó de otra versión de la app) se descartan en vez de romper la tarea entera.
 */

/** Un TER que no se entiende se queda sin TER: el ETF sigue saliendo. */
internal fun FondoE.aModelo() =
    Fondo(isin, ticker, name, Indice.deId(indexKey), ter?.let { runCatching { BigDecimal(it) }.getOrNull() })

internal fun PrecioE.aModelo(): Precio? = runCatching {
    Precio(isin, LocalDate.parse(date), BigDecimal(price), FuentePrecio.entries.first { it.id == source })
}.getOrNull()

internal fun Precio.aFila(ahora: Long, origen: String) =
    PrecioE(isin, fecha.toString(), precio.toPlainString(), fuente.id, ahora, origen)

/**
 * Un origen que no se conoce cuenta como plan dado de alta a mano, igual que al categorizar (RepositorioMovimientos):
 * si las categorías contaran un plan que las compras descartan, sus salidas serían inversión sin compra de ese plan.
 */
internal fun PlanE.aModelo(): Plan? = runCatching {
    Plan(
        id, Persona.deId(person), isin, Dinero(amountCents), weekday, LocalDate.parse(start), end?.let(LocalDate::parse),
        OrigenPlan.entries.firstOrNull { it.id == source } ?: OrigenPlan.MANUAL,
    )
}.getOrNull()

internal fun Plan.aFila(ahora: Long, origen: String) = PlanE(
    id, persona.id, isin, importe.centimos, diaSemana, inicio.toString(), fin?.toString(), this.origen.id, ahora, origen,
)

internal fun ParticipacionesE.aModelo(): Participaciones? = runCatching {
    Participaciones(
        Persona.deId(person), isin, BigDecimal(shares), BigDecimal(avgPrice), LocalDate.parse(asOf),
        OrigenParticipaciones.entries.first { it.id == source },
    )
}.getOrNull()

internal fun Participaciones.aFila(ahora: Long, origen: String) = ParticipacionesE(
    persona.id, isin, participaciones.toPlainString(), precioMedio.toPlainString(), aFecha.toString(), this.origen.id,
    ahora, origen,
)

internal fun CompraE.aModelo(): Compra? = runCatching {
    Compra(
        movimientoId = movementId,
        persona = Persona.deId(person),
        isin = isin,
        planId = planId,
        fecha = LocalDate.parse(date),
        importe = Dinero(amountCents),
        precio = price?.let(::BigDecimal),
        fechaPrecio = priceDate?.let(LocalDate::parse),
        participaciones = shares?.let(::BigDecimal),
        asignadaPor = AsignacionCompra.entries.first { it.id == assignedBy },
    )
}.getOrNull()

internal fun Compra.aFila(ahora: Long, origen: String) = CompraE(
    movementId = movimientoId,
    person = persona.id,
    isin = isin,
    planId = planId,
    date = fecha.toString(),
    amountCents = importe.centimos,
    price = precio?.toPlainString(),
    priceDate = fechaPrecio?.toString(),
    shares = participaciones?.toPlainString(),
    assignedBy = asignadaPor.id,
    actualizadoEn = ahora,
    origen = origen,
)

/** Mismo contenido, sin mirar la hora ni el móvil del último cambio. */
internal fun CompraE.mismoContenido(otra: CompraE) =
    copy(actualizadoEn = 0, origen = "") == otra.copy(actualizadoEn = 0, origen = "")

internal fun CuentaE.aModelo(): Cuenta? {
    val titular = Titular.entries.firstOrNull { it.id == owner } ?: return null
    return Cuenta(
        id = id,
        banco = bank,
        pais = country,
        nombre = NombreCuenta.legible(name, bank),
        ibanUltimos4 = ibanLast4,
        moneda = currency,
        titular = titular,
        conectadaPor = Persona.entries.firstOrNull { it.id == connectedBy } ?: Persona.P1,
        alias = alias,
        saldo = balanceCents?.let(::Dinero),
        fechaSaldo = balanceDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        permisoHasta = consentUntil?.let(Instant::ofEpochMilli),
        estado = EstadoCuenta.entries.firstOrNull { it.id == status } ?: EstadoCuenta.ACTIVA,
        ultimaLectura = lastSync?.let(Instant::ofEpochMilli),
        hashIdentificacion = identificationHash,
        soloInversion = investOnly,
    )
}

internal fun CuadreE.aModelo(): Cuadre? = runCatching {
    Cuadre(Persona.deId(person), isin, LocalDate.parse(date), BigDecimal(shares), avgPrice?.let(::BigDecimal))
}.getOrNull()

internal fun Cuadre.aFila(ahora: Long, origen: String) = CuadreE(
    persona.id, isin, fecha.toString(), participaciones.toPlainString(), precioMedio?.toPlainString(), ahora, origen,
)

internal fun MovimientoE.aModelo(): Movimiento? {
    val fecha = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
    return Movimiento(
        cuentaId = accountId,
        id = id,
        fecha = fecha,
        importe = Dinero(amountCents),
        descripcion = description,
        contraparte = counterparty,
        origen = OrigenMovimiento.entries.firstOrNull { it.id == source } ?: OrigenMovimiento.BANCO,
        categoria = Categoria.deId(category),
        origenCategoria = OrigenCategoria.deId(categorySource),
        parId = pairId,
        mcc = mcc,
        codigoBanco = bankCode,
        cuentaOtraParte = counterpartyAccount,
    )
}

internal fun FilaTrE.aModelo(): OperacionCsv? = runCatching {
    OperacionCsv(
        transactionId = transactionId,
        persona = Persona.deId(person),
        fecha = LocalDate.parse(date),
        momento = date,
        categoria = category,
        tipo = type,
        isin = isin,
        nombre = null,
        participaciones = shares?.let(::BigDecimal),
        precio = price?.let(::BigDecimal),
        importe = Dinero(amountCents),
        comision = Dinero(feeCents),
        impuesto = Dinero(taxCents),
        descripcion = description,
        contraparte = null,
    )
}.getOrNull()

internal fun OperacionCsv.aFila(importacion: String, ahora: Long, origen: String) = FilaTrE(
    transactionId = transactionId,
    person = persona.id,
    date = fecha.toString(),
    category = categoria,
    type = tipo,
    isin = isin,
    shares = participaciones?.toPlainString(),
    price = precio?.toPlainString(),
    amountCents = importe.centimos,
    feeCents = comision.centimos,
    taxCents = impuesto.centimos,
    // Lo que dice de qué es, aunque solo lo traiga en otra columna: con ello se completan los movimientos que lleguen después.
    description = descripcion ?: contraparte ?: nombre,
    importId = importacion,
    actualizadoEn = ahora,
    origen = origen,
)

internal fun FotoE.aModelo() = Foto(
    LocalDate.parse(date), Dinero(portfolioValueCents), Dinero(investedCents), Dinero(p1ValueCents), Dinero(p2ValueCents),
    Dinero(cashCents), estimated,
)

internal fun Foto.aFila() = FotoE(
    fecha.toString(), valorCartera.centimos, invertido.centimos, valorP1.centimos, valorP2.centimos, efectivo.centimos,
    estimada,
)
