package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.ReglaCategoria

/** Por qué un movimiento tiene la categoría que tiene: cuál de las reglas de *Categorías* se la puso. */
sealed interface Motivo {

    /** Aún no se ha clasificado (acaba de llegar). */
    data object SinClasificar : Motivo

    /** Regla 1: la puso una persona a mano. */
    data object AMano : Motivo

    /** Regla 2: es una pata de un traspaso; [otra] es la otra pata, o null si ya no está. */
    data class Traspaso(val otra: Movimiento?) : Motivo

    /** Regla 3: salida de Trade Republic a la que le toca la ejecución de [plan]. */
    data class PorPlan(val plan: Plan) : Motivo

    /** Regla 3: su texto dice que es de un plan de inversión. */
    data object PorTextoDeInversion : Motivo

    /** Regla 3: sale, sin texto, de una cuenta solo para invertir y no le toca ningún plan. */
    data object PorCuentaDeInversion : Motivo

    /**
     * Regla 3 bis: es una entrada que devuelve [gasto] (de la misma cuenta y el mismo comercio) y lleva su categoría;
     * resta de los gastos. [gasto] es null si no está entre los movimientos que se miran o si la entrada dice que es una
     * devolución y su gasto es de antes de lo guardado.
     */
    data class PorDevolucion(val gasto: Movimiento?) : Motivo

    /**
     * Regla 3 ter: es un Bizum que entra y resta de [gasto], el gasto al que más probablemente devuelve (ver
     * [BizumRecibido]), y lleva su categoría. [gasto] es null si no hay ninguno al que devolver: entonces resta de Bizum.
     */
    data class PorBizum(val gasto: Movimiento?) : Motivo

    /** Regla 4: su texto lleva la palabra clave de [regla]. */
    data class PorPalabra(val regla: ReglaCategoria) : Motivo

    /** Paso 5: el banco dice que es un pago en un comercio del tipo [mcc] (ISO 18245), y ese tipo tiene categoría. */
    data class PorTipoDeComercio(val mcc: String) : Motivo {
        /** Lo que es ese tipo de comercio, en minúsculas («supermercados»), o null si la tabla no lo conoce. */
        val descripcion: String? get() = CategoriasPorMcc.tipo(mcc)?.descripcion
    }

    /**
     * Regla 3 o paso 5: el banco dice que es una [operacion] que da la categoría: una compra de valores es inversión,
     * una retirada de efectivo es efectivo, unos intereses que entran son intereses…
     */
    data class PorCodigoDelBanco(val operacion: TipoOperacion) : Motivo

    /**
     * Paso 5 bis: es un pago con tarjeta en un comercio que ni las palabras clave ni el banco ponen en una categoría, y va
     * a compras, que es lo general.
     */
    data object PorPagoConTarjeta : Motivo

    /** Regla 6: ninguna regla lo reconoce y va a otros ingresos u otros gastos según el signo. */
    data object SinRegla : Motivo

    /** La puso la app, pero con las reglas de ahora no se sabe cuál (cambiaron después y aún no se ha recalculado). */
    data object Automatica : Motivo
}

/** Explica la categoría de un movimiento con las mismas reglas que [Categorizador]. Sin efectos secundarios. */
object Motivos {

    /**
     * El motivo de la categoría de [m]. [movimientos] son todos los movimientos vivos (con [m] entre ellos): hacen
     * falta para dar con la otra pata de un traspaso y con el plan que le toca a una inversión.
     */
    fun de(
        m: Movimiento,
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        planes: List<Plan>,
        reglas: List<ReglaCategoria>,
    ): Motivo = when {
        m.origenCategoria == OrigenCategoria.MANUAL -> Motivo.AMano
        m.categoria == null || m.origenCategoria == null -> Motivo.SinClasificar
        m.origenCategoria == OrigenCategoria.TRASPASO -> Motivo.Traspaso(
            m.parId?.let { par -> movimientos.firstOrNull { it.parId == par && Traspasos.clave(it) != Traspasos.clave(m) } },
        )
        m.origenCategoria == OrigenCategoria.AUTO && Devoluciones.esDevolucion(m) -> {
            val gasto = Categorizador.gastoDevueltoPor(m, movimientos)
            // Un Bizum que devuelve un gasto de su mismo comercio es una devolución de las de siempre.
            if (BizumRecibido.esRecibido(m) && (gasto == null || Devoluciones.comercio(gasto) != Devoluciones.comercio(m))) {
                Motivo.PorBizum(gasto)
            } else {
                Motivo.PorDevolucion(gasto)
            }
        }
        m.origenCategoria == OrigenCategoria.REGLA ->
            Categorizador.porPalabras(m, reglas)?.takeIf { Categorizador.categoriaPorPalabra(m, it) == m.categoria }
                ?.let(Motivo::PorPalabra) ?: Motivo.Automatica
        m.categoria == Categoria.INVERSION -> when {
            Categorizador.esInversionPorTexto(m) -> Motivo.PorTextoDeInversion
            else -> Categorizador.planDe(m, movimientos, cuentas, planes)?.let(Motivo::PorPlan) ?: when {
                Categorizador.esInversionPorValores(m) -> Motivo.PorCodigoDelBanco(TipoOperacion.VALORES)
                Categorizador.esInversionPorCuenta(m, cuentas) -> Motivo.PorCuentaDeInversion
                else -> Motivo.Automatica
            }
        }
        m.categoria == Categoria.OTROS_GASTOS || m.categoria == Categoria.OTROS_INGRESOS -> Motivo.SinRegla
        else -> segunElBanco(m)
            ?: Motivo.PorPagoConTarjeta.takeIf { m.categoria == Categoria.COMPRAS && Categorizador.esPagoConTarjetaSinCategoria(m) }
            ?: Motivo.Automatica
    }

    /**
     * El paso 5, si es el que le dio a [m] su categoría: primero el tipo de comercio y después la operación, como en
     * [SegunElBanco.categoria]. null si con lo que dice el banco no sale la categoría que tiene.
     */
    private fun segunElBanco(m: Movimiento): Motivo? {
        val mcc = m.mcc
        val porComercio = CategoriasPorMcc.categoria(mcc)
        if (mcc != null && porComercio != null) return Motivo.PorTipoDeComercio(mcc).takeIf { porComercio == m.categoria }
        val operacion = SegunElBanco.operacion(SegunElBanco.codigo(m)) ?: return null
        return Motivo.PorCodigoDelBanco(operacion).takeIf { SegunElBanco.categoria(operacion, m.importe.centimos > 0) == m.categoria }
    }
}
