package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import java.time.LocalDate

/** Una pareja inventada con una cuenta de casa y una cuenta de cada uno. */
internal object DatosPareja {

    val CASA = cuenta("casa", Titular.CONJUNTA)
    val DE_ANA = cuenta("de-ana", Titular.P1)
    val DE_LUIS = cuenta("de-luis", Titular.P2)
    val CUENTAS = listOf(CASA, DE_ANA, DE_LUIS)

    val ANA_Y_LUIS = reglas("Ana", "Luis")

    fun reglas(
        p1: String,
        p2: String,
        palabrasP1: List<String> = emptyList(),
        palabrasP2: List<String> = emptyList(),
        asignaciones: Map<ClaveMovimiento, AsignacionManual> = emptyMap(),
    ) = ReglasPareja(
        nombres = mapOf(Persona.P1 to p1, Persona.P2 to p2),
        palabras = mapOf(Persona.P1 to palabrasP1, Persona.P2 to palabrasP2),
        asignaciones = asignaciones,
    )

    fun cuenta(id: String, titular: Titular) = Cuenta(
        id = id,
        banco = "Banco Inventado",
        pais = "ES",
        nombre = "Cuenta $id",
        ibanUltimos4 = "0000",
        moneda = "EUR",
        titular = titular,
        conectadaPor = if (titular == Titular.P2) Persona.P2 else Persona.P1,
        alias = null,
        saldo = null,
        fechaSaldo = null,
        permisoHasta = null,
        estado = EstadoCuenta.ACTIVA,
        ultimaLectura = null,
        hashIdentificacion = "hash-$id",
    )

    /** Sin decir la categoría, la que le pondría la app sin reglas: otros ingresos si entra y otros gastos si sale. */
    fun mov(
        id: String,
        cuenta: Cuenta,
        fecha: String,
        centimos: Long,
        descripcion: String = "",
        contraparte: String? = null,
        categoria: Categoria? = if (centimos > 0) Categoria.OTROS_INGRESOS else Categoria.OTROS_GASTOS,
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
        origenCategoria = if (parId != null) OrigenCategoria.TRASPASO else OrigenCategoria.AUTO,
        parId = parId,
    )

    /** Las dos patas de un traspaso emparejado: la salida de [de] y la entrada en [a]. */
    fun traspaso(id: String, de: Cuenta, a: Cuenta, fecha: String, centimos: Long, texto: String = "TRASPASO"): List<Movimiento> = listOf(
        mov("$id-sale", de, fecha, -centimos, texto, categoria = Categoria.TRASPASO, parId = "par-$id"),
        mov("$id-entra", a, fecha, centimos, texto, categoria = Categoria.TRASPASO, parId = "par-$id"),
    )
}
