package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.suma
import java.time.Instant
import java.time.LocalDate

/** Foto diaria del patrimonio (tabla `snapshots`). */
object FotoDiaria {

    /** Fecha de negocio de una foto hecha en [instante]: el día que es en Madrid en ese momento. */
    fun fecha(instante: Instant): LocalDate = Fechas.deMadrid(instante)

    /**
     * Foto del día de [instante] con lo que hay en ese momento, siempre con estimaciones. La fecha sale del instante
     * y la cartera se valora a esa misma fecha: una tarea que corre cerca de medianoche, o en un móvil con otra zona
     * horaria, no puede dejar la foto en el día de antes ni en el de después. Repetirla el mismo día da otra foto de
     * ese día, que sustituye a la anterior.
     */
    fun hacer(
        instante: Instant,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        precios: HistoricoPrecios,
        cuentas: Iterable<Cuenta>,
        cuadres: Iterable<Cuadre> = emptyList(),
    ): Foto {
        val fecha = fecha(instante)
        return construir(fecha, Valoracion.valorar(fecha, partida, compras, precios, cuadres = cuadres), cuentas)
    }

    /**
     * La [foto] de un día pasado con los cierres que han llegado después (el de ese mismo día, si EODHD lo publicó tarde y
     * la foto de la noche se quedó con el de la víspera): la cartera se vuelve a valorar a su fecha y el efectivo, que es
     * el saldo de las cuentas de entonces, se queda como estaba.
     */
    fun rehacer(
        foto: Foto,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        precios: HistoricoPrecios,
        cuadres: Iterable<Cuadre> = emptyList(),
    ): Foto {
        val valoracion = Valoracion.valorar(foto.fecha, partida, compras, precios, cuadres = cuadres)
        return foto.copy(
            valorCartera = valoracion.valor,
            invertido = valoracion.invertido,
            valorP1 = valoracion.p1.valor,
            valorP2 = valoracion.p2.valor,
            estimada = valoracion.estimada,
        )
    }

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
