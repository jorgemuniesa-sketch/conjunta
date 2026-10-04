package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import java.time.LocalDate

/** Datos de prueba inventados. */
internal object Datos {

    val IBERCAJA = cuenta("cta-conjunta", "Ibercaja Banco", Titular.CONJUNTA, saldo = 250_000)
    val TR_P1 = cuenta("cta-tr-p1", "Trade Republic", Titular.P1, saldo = 120_000)
    val TR_P2 = cuenta("cta-tr-p2", "Trade Republic", Titular.P2, saldo = 80_000)
    val CUENTAS = listOf(IBERCAJA, TR_P1, TR_P2)

    /** Las mismas, con las de Trade Republic marcadas como solo para invertir. */
    val CUENTAS_DE_INVERSION: List<Cuenta> by lazy { CUENTAS.map { if (it.esTradeRepublic) it.copy(soloInversion = true) else it } }

    /**
     * Sin [soloInversion], que es como vienen de fábrica: con las cuentas de Trade Republic también se paga, y así las
     * pruebas distinguen la ejecución de un plan de un gasto del mismo importe.
     */
    fun cuenta(id: String, banco: String, titular: Titular, saldo: Long? = null, soloInversion: Boolean? = null) = Cuenta(
        id = id,
        banco = banco,
        pais = "ES",
        nombre = "Cuenta $id",
        ibanUltimos4 = "0000",
        moneda = "EUR",
        titular = titular,
        conectadaPor = if (titular == Titular.P2) Persona.P2 else Persona.P1,
        alias = null,
        saldo = saldo?.let { Dinero(it) },
        fechaSaldo = LocalDate.parse("2026-09-30"),
        permisoHasta = null,
        estado = EstadoCuenta.ACTIVA,
        ultimaLectura = null,
        hashIdentificacion = "hash-$id",
        soloInversion = soloInversion,
    )

    fun mov(
        id: String,
        cuenta: Cuenta,
        fecha: String,
        centimos: Long,
        descripcion: String = "",
        contraparte: String? = null,
        categoria: Categoria? = null,
        origen: OrigenCategoria? = null,
        parId: String? = null,
    ) = Movimiento(
        cuentaId = cuenta.id,
        id = id,
        fecha = LocalDate.parse(fecha),
        importe = Dinero(centimos),
        descripcion = descripcion,
        contraparte = contraparte,
        origen = OrigenMovimiento.BANCO,
        categoria = categoria,
        origenCategoria = origen,
        parId = parId,
    )

    fun plan(
        id: String,
        persona: Persona,
        centimos: Long,
        inicio: String = "2026-01-05",
        fin: String? = null,
        origen: OrigenPlan = OrigenPlan.MANUAL,
        isin: String? = "IE00B4L5Y983",
    ) = Plan(
        id = id,
        persona = persona,
        isin = isin,
        importe = Dinero(centimos),
        diaSemana = 1,
        inicio = LocalDate.parse(inicio),
        fin = fin?.let { LocalDate.parse(it) },
        origen = origen,
    )
}
