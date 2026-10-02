package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.ReglaCategoria
import es.carteraconjunta.core.modelo.Titular

/**
 * Aplica las reglas de *Categorías* de docs/PLAN.md en su orden; gana la primera que encaja:
 *
 * 1. Cambio manual: siempre gana y el movimiento se devuelve tal cual.
 * 2. Traspaso entre vuestras cuentas ([Traspasos]).
 * 3. Inversión: salida sin texto de la cuenta de efectivo de Trade Republic con el importe de un plan
 *    activo de su dueño, o salida con un texto de plan de inversión.
 * 4. Palabra clave de `category_rules`.
 * 5. Sin regla: otros ingresos u otros gastos según el signo.
 *
 * Sin efectos secundarios e idempotente: los movimientos que no son manuales se recalculan desde cero
 * cada vez, así que aplicarlo dos veces da lo mismo.
 */
object Categorizador {

    /** Palabras cortas que solo cuentan como palabra completa (`dia` no cae en `diario`). */
    val PALABRAS_COMPLETAS: Set<String> = setOf("dia", "bar", "bp", "gas")

    private val TEXTOS_INVERSION = listOf("plan de inversion", "savings plan", "sparplan")

    /**
     * Devuelve los mismos movimientos, en el mismo orden, con `categoria`, `origenCategoria` y `parId`
     * actualizados. [movimientos] puede mezclar varias cuentas; [cuentas] da el banco y el titular de
     * cada una.
     */
    fun aplicar(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        planes: List<Plan>,
        reglas: List<ReglaCategoria>,
    ): List<Movimiento> {
        val cuentasPorId = cuentas.associateBy { it.id }
        val pares = Traspasos.emparejar(movimientos.filter { it.origenCategoria != OrigenCategoria.MANUAL })
            .flatMap { listOf(Traspasos.clave(it.salida) to it.parId, Traspasos.clave(it.entrada) to it.parId) }
            .toMap()
        val ordenadas = ordenar(reglas)

        return movimientos.map { m ->
            if (m.origenCategoria == OrigenCategoria.MANUAL) return@map m
            val parId = pares[Traspasos.clave(m)]
            if (parId != null) {
                m.copy(categoria = Categoria.TRASPASO, origenCategoria = OrigenCategoria.TRASPASO, parId = parId)
            } else {
                val (categoria, origen) = sinTraspaso(m, cuentasPorId[m.cuentaId], planes, ordenadas)
                m.copy(categoria = categoria, origenCategoria = origen, parId = null)
            }
        }
    }

    /** Reglas 3 a 5 para un movimiento suelto. [reglas] ya en orden de [ordenar]. */
    private fun sinTraspaso(
        m: Movimiento,
        cuenta: Cuenta?,
        planes: List<Plan>,
        reglas: List<ReglaNormalizada>,
    ): Pair<Categoria, OrigenCategoria> {
        val texto = Texto.normalizar(listOfNotNull(m.descripcion, m.contraparte).joinToString(" "))
        if (esInversion(m, texto, cuenta, planes)) return Categoria.INVERSION to OrigenCategoria.AUTO
        val regla = reglas.firstOrNull { Texto.contiene(texto, it.palabra, it.completa) }
        if (regla != null) return regla.categoria to OrigenCategoria.REGLA
        val porSigno = if (m.importe.centimos >= 0) Categoria.OTROS_INGRESOS else Categoria.OTROS_GASTOS
        return porSigno to OrigenCategoria.AUTO
    }

    private fun esInversion(m: Movimiento, texto: String, cuenta: Cuenta?, planes: List<Plan>): Boolean {
        if (m.importe.centimos >= 0) return false
        if (TEXTOS_INVERSION.any { texto.contains(it) }) return true
        if (cuenta == null || !cuenta.esTradeRepublic || texto.isNotEmpty()) return false
        val persona = when (cuenta.titular) {
            Titular.P1 -> Persona.P1
            Titular.P2 -> Persona.P2
            Titular.CONJUNTA -> return false
        }
        return planes.any { it.persona == persona && it.importe == -m.importe && it.activoEn(m.fecha) }
    }

    /**
     * La regla de palabra clave que encaja con un texto, o null. Sirve a la app para enseñar qué regla
     * se aplicaría al editar las palabras clave.
     */
    fun reglaPara(texto: String, reglas: List<ReglaCategoria>): ReglaCategoria? {
        val normal = Texto.normalizar(texto)
        return ordenar(reglas).firstOrNull { Texto.contiene(normal, it.palabra, it.completa) }?.regla
    }

    /**
     * Mayor prioridad primero; a igual prioridad, la palabra más larga (más concreta) y luego el id,
     * para que el resultado no dependa del orden en que lleguen las reglas.
     */
    private fun ordenar(reglas: List<ReglaCategoria>): List<ReglaNormalizada> =
        reglas.map { regla ->
            val palabra = Texto.normalizar(regla.palabra)
            ReglaNormalizada(regla, palabra, palabra in PALABRAS_COMPLETAS)
        }.filter { it.palabra.isNotEmpty() }
            .sortedWith(
                compareByDescending<ReglaNormalizada> { it.regla.prioridad }
                    .thenByDescending { it.palabra.length }
                    .thenBy { it.regla.id },
            )

    private data class ReglaNormalizada(val regla: ReglaCategoria, val palabra: String, val completa: Boolean) {
        val categoria: Categoria get() = regla.categoria
    }
}
