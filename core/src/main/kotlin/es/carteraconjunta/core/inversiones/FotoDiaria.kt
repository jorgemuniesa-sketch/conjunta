package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.suma
import java.time.LocalDate

/** Foto diaria del patrimonio (tabla `snapshots`). */
object FotoDiaria {

    /**
     * [valoracion] debe estar hecha a la misma fecha. El efectivo es la suma de los saldos conocidos de todas
     * las cuentas (las de las dos personas y la conjunta); una cuenta sin saldo no suma.
     */
    fun construir(fecha: LocalDate, valoracion: ValoracionTotal, cuentas: Iterable<Cuenta>): Foto = Foto(
        fecha = fecha,
        valorCartera = valoracion.valor,
        invertido = valoracion.invertido,
        valorP1 = valoracion.p1.valor,
        valorP2 = valoracion.p2.valor,
        efectivo = cuentas.mapNotNull { it.saldo }.suma(),
        estimada = valoracion.estimada,
    )
}
