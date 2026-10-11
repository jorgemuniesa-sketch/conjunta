package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.ReglaCategoria

/** Lo que pasaría al añadir una palabra clave, antes de guardarla. Sin efectos secundarios. */
object ReglaNueva {

    /**
     * Las reglas que quedarían al añadir [nueva]: sustituye a la que tenga su id o su misma palabra (sin mayúsculas ni
     * tildes) en el mismo sentido, porque una palabra solo puede asignar una categoría a lo que entra y otra a lo que
     * sale ([Categorizador.mismoSentido]).
     */
    fun con(reglas: List<ReglaCategoria>, nueva: ReglaCategoria): List<ReglaCategoria> {
        val palabra = Texto.normalizar(nueva.palabra)
        return reglas.filter {
            it.id != nueva.id && (Texto.normalizar(it.palabra) != palabra || !Categorizador.mismoSentido(it.categoria, nueva.categoria))
        } + nueva
    }

    /**
     * Los movimientos que cambiarían de categoría al añadir [nueva], ya con la categoría que tendrían, en el orden de
     * [movimientos]. Se comparan las dos clasificaciones enteras con [Categorizador], así que cuenta lo mismo que hará
     * el recálculo: no entran los cambiados a mano, los traspasos, las inversiones ni los movimientos en los que gana
     * otra palabra con más prioridad.
     */
    fun cambios(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        planes: List<Plan>,
        reglas: List<ReglaCategoria>,
        nueva: ReglaCategoria,
    ): List<Movimiento> {
        val antes = Categorizador.aplicar(movimientos, cuentas, planes, reglas)
        val despues = Categorizador.aplicar(movimientos, cuentas, planes, con(reglas, nueva))
        return antes.zip(despues).filter { (a, d) -> a.categoria != d.categoria }.map { it.second }
    }
}
