package es.carteraconjunta.app.destacados

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.AjustesCompartidos
import es.carteraconjunta.core.analisis.Recibo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Lo que alguien ha dicho que no es un recibo, igual en los dos móviles. */
val AppConjunta.recibosOcultos: RecibosOcultos
    get() = servicio("destacados.ocultos") { RecibosOcultos(ajustesCompartidos) }

/**
 * Los recibos que alguien ha dicho que no lo son («No es un recibo»). Van en los ajustes compartidos (tabla
 * `shared_settings`, id `recibos.oculto:<recibo>`) y viajan al otro móvil como lo demás. No se borra ni se esconde
 * ningún movimiento: el recibo deja de esperarse en «Próximos cargos» y de destacarse, y en su pantalla sale aparte,
 * con lo que hace falta para volver a contarlo.
 */
class RecibosOcultos(private val ajustes: AjustesCompartidos) {

    /** Lo ocultado ([Recibo.claveParaOcultar]) y cada cambio, en cuanto se ha leído lo guardado. */
    val claves: Flow<Set<String>> = ajustes.conPrefijo(PREFIJO).map { it.keys }

    /** [recibo] no es un recibo. Se ve al momento y se guarda en segundo plano. */
    fun ocultar(recibo: Recibo) {
        // El valor no se usa para decidir nada: es lo que se lee en una copia de los datos.
        ajustes.guardar(PREFIJO + recibo.claveParaOcultar, recibo.nombre.ifBlank { recibo.importe.formatear() })
    }

    /** Vuelve a contar [recibo] como recibo, lo ocultara quien lo ocultara (por su comercio o solo a él). */
    fun mostrar(recibo: Recibo) {
        ajustes.quitar(PREFIJO + recibo.idBase)
        ajustes.quitar(PREFIJO + recibo.idConDia)
    }

    companion object {
        const val PREFIJO = "recibos.oculto:"
    }
}
