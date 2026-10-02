package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.ReglaCategoria

/**
 * Aplica las reglas de *Categorías* de docs/PLAN.md en su orden; gana la primera que encaja:
 *
 * 1. Cambio manual: siempre gana y el movimiento se devuelve tal cual.
 * 2. Traspaso entre vuestras cuentas ([Traspasos]), salvo las salidas que son inversión.
 * 3. Inversión: salida sin texto de la cuenta de efectivo de Trade Republic a la que le toca la ejecución de un
 *    plan de su dueño (el mismo reparto que las compras, [ComprasAutomaticas.repartir]), o salida con un texto de
 *    plan de inversión. Una inversión no se empareja como traspaso: la ejecución semanal de un plan no se pierde
 *    porque ese día entre el mismo importe en otra cuenta.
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
        val inversiones = inversiones(movimientos, cuentas, planes)
        val pares = Traspasos.emparejar(
            movimientos.filter { it.origenCategoria != OrigenCategoria.MANUAL && Traspasos.clave(it) !in inversiones },
        )
            .flatMap { listOf(Traspasos.clave(it.salida) to it.parId, Traspasos.clave(it.entrada) to it.parId) }
            .toMap()
        val ordenadas = ordenar(reglas)

        return movimientos.map { m ->
            if (m.origenCategoria == OrigenCategoria.MANUAL) return@map m
            val clave = Traspasos.clave(m)
            val parId = pares[clave]
            if (parId != null) {
                m.copy(categoria = Categoria.TRASPASO, origenCategoria = OrigenCategoria.TRASPASO, parId = parId)
            } else {
                val (categoria, origen) = sinTraspaso(m, clave in inversiones, ordenadas)
                m.copy(categoria = categoria, origenCategoria = origen, parId = null)
            }
        }
    }

    /** Reglas 3 a 5 para un movimiento suelto. [reglas] ya en orden de [ordenar]. */
    private fun sinTraspaso(m: Movimiento, esInversion: Boolean, reglas: List<ReglaNormalizada>): Pair<Categoria, OrigenCategoria> {
        if (esInversion) return Categoria.INVERSION to OrigenCategoria.AUTO
        val texto = texto(m)
        val regla = reglas.firstOrNull { Texto.contiene(texto, it.palabra, it.completa) }
        if (regla != null) return regla.categoria to OrigenCategoria.REGLA
        val porSigno = if (m.importe.centimos >= 0) Categoria.OTROS_INGRESOS else Categoria.OTROS_GASTOS
        return porSigno to OrigenCategoria.AUTO
    }

    private fun texto(m: Movimiento) = Texto.normalizar(listOfNotNull(m.descripcion, m.contraparte).joinToString(" "))

    /**
     * Claves de los movimientos no manuales que son inversión (regla 3): los que lo dicen en su texto y, en la
     * cuenta de efectivo de Trade Republic de cada persona, las salidas sin texto a las que les toca la ejecución
     * de un plan suyo. En el reparto entran también las que ya son inversión por otra vía (a mano o por su texto),
     * igual que en las compras, para que una ejecución no se cuente dos veces.
     */
    private fun inversiones(movimientos: List<Movimiento>, cuentas: List<Cuenta>, planes: List<Plan>): Set<Pair<String, String>> {
        val salidas = movimientos.filter { it.importe.centimos < 0 }
        val textos = salidas.associate { Traspasos.clave(it) to texto(it) }
        val manuales = salidas.filter { it.origenCategoria == OrigenCategoria.MANUAL }.map { Traspasos.clave(it) }.toSet()
        val porTexto = salidas.map { Traspasos.clave(it) }
            .filter { clave -> clave !in manuales && TEXTOS_INVERSION.any { textos.getValue(clave).contains(it) } }
            .toSet()

        val porPlan = Persona.entries.flatMap { persona ->
            val ids = ComprasAutomaticas.cuentasTradeRepublic(persona, cuentas).map { it.id }.toSet()
            val suyas = salidas.filter { m ->
                val clave = Traspasos.clave(m)
                m.cuentaId in ids && when {
                    clave in manuales -> m.categoria == Categoria.INVERSION
                    else -> clave in porTexto || textos.getValue(clave).isEmpty()
                }
            }
            ComprasAutomaticas.repartir(suyas, planes.filter { it.persona == persona }) { Traspasos.clave(it) }.keys
        }.filter { it !in manuales && it !in porTexto }

        return porTexto + porPlan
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
