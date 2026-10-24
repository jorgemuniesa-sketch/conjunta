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

    /**
     * Si la palabra vuestra [generica], de las que encajan con cualquier transferencia
     * ([Categorizador.encajaConCualquierTransferencia]), ya sobra: hay reglas por cuenta que se llevan movimientos que
     * ella se llevaría (la hipoteca, por su cuenta) y quitarla no cambia la categoría de ningún movimiento guardado. Así
     * la app puede ofrecer quitarla, sin borrarla sola: es vuestra. false si no es una de esas palabras.
     */
    fun sobra(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        planes: List<Plan>,
        reglas: List<ReglaCategoria>,
        generica: ReglaCategoria,
    ): Boolean {
        if (!Categorizador.encajaConCualquierTransferencia(generica)) return false
        val sinCuentas = reglas.filterNot { Categorizador.esPalabraDeCuenta(Texto.normalizar(it.palabra)) }
        // Lo que la palabra se llevaría si no hubiera reglas por cuenta, y que ahora se lleva una de ellas.
        val cubiertos = movimientos.any { m ->
            val sinMano = m.copy(categoria = null, origenCategoria = null)
            Categorizador.porPalabras(sinMano, sinCuentas, cuentas)?.id == generica.id &&
                Categorizador.porPalabras(sinMano, reglas, cuentas)?.let { Categorizador.esPalabraDeCuenta(Texto.normalizar(it.palabra)) } == true
        }
        if (!cubiertos) return false
        val antes = Categorizador.aplicar(movimientos, cuentas, planes, reglas)
        val despues = Categorizador.aplicar(movimientos, cuentas, planes, reglas.filter { it.id != generica.id })
        return antes.zip(despues).none { (a, d) -> a.categoria != d.categoria }
    }
}
