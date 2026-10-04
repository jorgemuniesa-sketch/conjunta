package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.FuentePrecio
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
import java.time.LocalDate

/** Datos de prueba inventados. */
object Datos {
    const val WORLD = "IE00B4L5Y983"
    const val SP500 = "IE00B5BMR087"

    val CUENTAS = listOf(
        cuenta("tr-p1", "Trade Republic", Titular.P1, saldo = "120.50"),
        cuenta("tr-p2", "Trade Republic", Titular.P2, saldo = "80.00"),
        cuenta("ibercaja", "Ibercaja Banco", Titular.CONJUNTA, saldo = "1500.25"),
    )

    fun d(texto: String): LocalDate = LocalDate.parse(texto)

    fun euros(texto: String) = Dinero.deEuros(texto)

    /**
     * Sin [soloInversion], que es como vienen de fábrica: con las cuentas de Trade Republic también se paga, y así las
     * pruebas de los planes distinguen una ejecución de un gasto del mismo importe. Las de una cuenta solo para
     * invertir lo dicen.
     */
    fun cuenta(id: String, banco: String, titular: Titular, saldo: String?, soloInversion: Boolean? = null) = Cuenta(
        id = id, banco = banco, pais = "ES", nombre = id, ibanUltimos4 = null, moneda = "EUR", titular = titular,
        conectadaPor = if (titular == Titular.P2) Persona.P2 else Persona.P1, alias = null,
        saldo = saldo?.let { euros(it) }, fechaSaldo = null, permisoHasta = null, estado = EstadoCuenta.ACTIVA,
        ultimaLectura = null, hashIdentificacion = "hash-$id", soloInversion = soloInversion,
    )

    /** Las mismas cuentas, con las de Trade Republic marcadas como solo para invertir. */
    val CUENTAS_DE_INVERSION: List<Cuenta> by lazy { CUENTAS.map { if (it.esTradeRepublic) it.copy(soloInversion = true) else it } }

    fun mov(
        id: String,
        fecha: String,
        importe: String,
        cuenta: String = "tr-p1",
        categoria: Categoria? = Categoria.INVERSION,
        descripcion: String = "",
        origenCategoria: OrigenCategoria? = OrigenCategoria.AUTO,
    ) = Movimiento(
        cuentaId = cuenta, id = id, fecha = d(fecha), importe = euros(importe), descripcion = descripcion,
        contraparte = null, origen = OrigenMovimiento.BANCO, categoria = categoria, origenCategoria = origenCategoria,
        parId = null,
    )

    fun plan(
        id: String,
        isin: String?,
        importe: String,
        diaSemana: Int,
        inicio: String = "2025-01-01",
        fin: String? = null,
        persona: Persona = Persona.P1,
    ) = Plan(id, persona, isin, euros(importe), diaSemana, d(inicio), fin?.let { d(it) }, OrigenPlan.MANUAL)

    fun precio(isin: String, fecha: String, valor: String) = Precio(isin, d(fecha), BigDecimal(valor), FuentePrecio.EODHD)

    fun precios(vararg lista: Precio) = HistoricoPrecios(lista.toList())

    fun partida(isin: String, participaciones: String, precioMedio: String, aFecha: String, persona: Persona = Persona.P1) =
        Participaciones(persona, isin, BigDecimal(participaciones), BigDecimal(precioMedio), d(aFecha), OrigenParticipaciones.MANUAL)

    fun cuadre(isin: String, fecha: String, participaciones: String, precioMedio: String? = null, persona: Persona = Persona.P1) =
        Cuadre(persona, isin, d(fecha), BigDecimal(participaciones), precioMedio?.let { BigDecimal(it) })

    fun compra(
        movimientoId: String,
        fecha: String,
        importe: String,
        isin: String?,
        participaciones: String?,
        persona: Persona = Persona.P1,
        asignadaPor: AsignacionCompra = AsignacionCompra.PLAN,
    ) = Compra(
        movimientoId, persona, isin, null, d(fecha), euros(importe), null, null,
        participaciones?.let { BigDecimal(it) }, asignadaPor,
    )
}
