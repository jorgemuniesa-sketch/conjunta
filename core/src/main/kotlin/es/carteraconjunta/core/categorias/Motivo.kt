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

    /** Regla 4: su texto lleva la palabra clave de [regla]. */
    data class PorPalabra(val regla: ReglaCategoria) : Motivo

    /** Regla 5: ninguna regla lo reconoce y va a otros ingresos u otros gastos según el signo. */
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
        m.origenCategoria == OrigenCategoria.REGLA -> {
            val texto = listOfNotNull(m.descripcion, m.contraparte).joinToString(" ")
            Categorizador.reglaPara(texto, reglas)?.takeIf { it.categoria == m.categoria }?.let(Motivo::PorPalabra) ?: Motivo.Automatica
        }
        m.categoria == Categoria.INVERSION -> when {
            Categorizador.esInversionPorTexto(m) -> Motivo.PorTextoDeInversion
            else -> Categorizador.planDe(m, movimientos, cuentas, planes)?.let(Motivo::PorPlan)
                ?: if (Categorizador.esInversionPorCuenta(m, cuentas)) Motivo.PorCuentaDeInversion else Motivo.Automatica
        }
        m.categoria == Categoria.OTROS_GASTOS || m.categoria == Categoria.OTROS_INGRESOS -> Motivo.SinRegla
        else -> Motivo.Automatica
    }
}
