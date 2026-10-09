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
 *    porque ese día entre el mismo importe en otra cuenta. Y, en una cuenta solo para invertir
 *    ([Cuenta.paraInvertir]), cualquier otra salida sin texto que no sea un traspaso: de esa cuenta no se paga nada,
 *    así que el dinero que sale va a la cartera. Esa sí se empareja antes como traspaso si lo es, igual que una salida
 *    que el banco dice que es una compra de valores ([SegunElBanco.esDeValores]), que también es inversión. Lo que el
 *    banco dice que es otra cosa (un pago con tarjeta, una retirada de efectivo: [SegunElBanco.noEsInversion]) no es
 *    la ejecución de un plan ni dinero que va a la cartera.
 * 3 bis. Devolución: una entrada que devuelve un gasto de su misma cuenta lleva la categoría de ese gasto y lo resta
 *    ([Devoluciones]). No se empareja como traspaso.
 * 4. Palabra clave de `category_rules`.
 * 5. Lo que dice el banco: la categoría de su tipo de comercio o de su operación ([SegunElBanco.categoria]).
 * 6. Sin regla: otros ingresos u otros gastos según el signo.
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
        val inversiones = inversiones(movimientos, cuentas, planes)
        // Una entrada que devuelve un gasto de su misma cuenta no es la otra pata de un traspaso.
        val devoluciones = Devoluciones.emparejar(movimientos)
        val pares = Traspasos.emparejar(
            movimientos.filter {
                it.origenCategoria != OrigenCategoria.MANUAL && Traspasos.clave(it) !in inversiones && Traspasos.clave(it) !in devoluciones
            },
        )
            .flatMap { listOf(Traspasos.clave(it.salida) to it.parId, Traspasos.clave(it.entrada) to it.parId) }
            .toMap()
        val ordenadas = ordenar(reglas)
        val paraInvertir = cuentas.filter { it.paraInvertir }.mapTo(HashSet()) { it.id }

        val categorizados = movimientos.map { m ->
            if (m.origenCategoria == OrigenCategoria.MANUAL) return@map m
            val clave = Traspasos.clave(m)
            val parId = pares[clave]
            if (parId != null) {
                m.copy(categoria = Categoria.TRASPASO, origenCategoria = OrigenCategoria.TRASPASO, parId = parId)
            } else {
                val esInversion = clave in inversiones || esSalidaDeInversion(m, paraInvertir) || esSalidaDeValores(m)
                val (categoria, origen) = sinTraspaso(m, esInversion, ordenadas)
                m.copy(categoria = categoria, origenCategoria = origen, parId = null)
            }
        }
        return conDevoluciones(categorizados, devoluciones)
    }

    /**
     * Regla 3 bis: la entrada que devuelve un gasto lleva la categoría que ha quedado en ese gasto y la marca de
     * devolución ([Devoluciones]), si es una categoría de gasto (un traspaso o una inversión no se devuelven). La que
     * dice que es una devolución sin que aparezca su gasto se marca si lo que le han dado las demás reglas es una
     * categoría de gasto (no otros gastos, que no dice nada).
     */
    private fun conDevoluciones(categorizados: List<Movimiento>, devoluciones: Map<Pair<String, String>, Movimiento>): List<Movimiento> {
        val porClave = categorizados.associateBy { Traspasos.clave(it) }
        return categorizados.map { m ->
            if (m.origenCategoria == OrigenCategoria.MANUAL || m.importe.centimos <= 0 || m.categoria == Categoria.TRASPASO) return@map m
            val devuelto = devoluciones[Traspasos.clave(m)]
            val gasto = devuelto?.let { porClave[Traspasos.clave(it)] }
            when {
                gasto != null && gasto.categoria in Devoluciones.DE_GASTO ->
                    m.copy(categoria = gasto.categoria, origenCategoria = OrigenCategoria.AUTO, parId = Devoluciones.parId(gasto))
                devuelto == null && m.categoria in Devoluciones.DE_GASTO && m.categoria != Categoria.OTROS_GASTOS &&
                    Devoluciones.diceQueLoEs(m) -> m.copy(parId = Devoluciones.parId(null))
                else -> m
            }
        }
    }

    /**
     * El gasto que devuelve [m] (regla 3 bis), si es una devolución de un gasto que está en [movimientos]. Sirve a la app
     * para explicar por qué un movimiento tiene su categoría.
     */
    fun gastoDevueltoPor(m: Movimiento, movimientos: List<Movimiento>): Movimiento? =
        Devoluciones.gastoDe(m)?.let { (cuenta, id) -> movimientos.firstOrNull { it.cuentaId == cuenta && it.id == id } }

    /** Reglas 3 a 6 para un movimiento suelto. [reglas] ya en orden de [ordenar]. */
    private fun sinTraspaso(m: Movimiento, esInversion: Boolean, reglas: List<ReglaNormalizada>): Pair<Categoria, OrigenCategoria> {
        if (esInversion) return Categoria.INVERSION to OrigenCategoria.AUTO
        val texto = texto(m)
        val regla = reglas.firstOrNull { Texto.contiene(texto, it.palabra, it.completa) }
        if (regla != null) return regla.categoria to OrigenCategoria.REGLA
        SegunElBanco.categoria(m)?.let { return it to OrigenCategoria.AUTO }
        val porSigno = if (m.importe.centimos >= 0) Categoria.OTROS_INGRESOS else Categoria.OTROS_GASTOS
        return porSigno to OrigenCategoria.AUTO
    }

    private fun texto(m: Movimiento) = Texto.normalizar(listOfNotNull(m.descripcion, m.contraparte).joinToString(" "))

    /**
     * Si [m] es una salida sin texto de una de las cuentas solo para invertir ([paraInvertir], sus ids) y el banco no
     * dice que sea otra cosa (un pago con tarjeta, por ejemplo).
     */
    private fun esSalidaDeInversion(m: Movimiento, paraInvertir: Set<String>): Boolean =
        m.importe.centimos < 0 && m.cuentaId in paraInvertir && texto(m).isEmpty() && !SegunElBanco.noEsInversion(m)

    /** Si [m] es una salida que el banco dice que es una compra de valores (regla 3), de cualquier cuenta. */
    private fun esSalidaDeValores(m: Movimiento): Boolean = m.importe.centimos < 0 && SegunElBanco.esDeValores(m)

    /**
     * Si [m] es inversión solo porque sale, sin texto, de una cuenta solo para invertir (regla 3). Sirve a la app
     * para explicar por qué un movimiento tiene su categoría.
     */
    fun esInversionPorCuenta(m: Movimiento, cuentas: List<Cuenta>): Boolean =
        esSalidaDeInversion(m, cuentas.filter { it.paraInvertir }.mapTo(HashSet()) { it.id })

    /**
     * Si [m] es inversión porque el banco dice que es una compra de valores (regla 3). Sirve a la app para explicar por
     * qué un movimiento tiene su categoría.
     */
    fun esInversionPorValores(m: Movimiento): Boolean = esSalidaDeValores(m)

    /**
     * Claves de los movimientos no manuales que son inversión (regla 3): los que lo dicen en su texto y, en la
     * cuenta de efectivo de Trade Republic de cada persona, las salidas sin texto a las que les toca la ejecución
     * de un plan suyo. En el reparto entran también las que ya son inversión por otra vía (a mano, por su texto o
     * porque el banco dice que son una compra de valores), igual que en las compras, para que una ejecución no se
     * cuente dos veces. No entran las que el banco dice que son otra cosa ([SegunElBanco.noEsInversion]).
     */
    private fun inversiones(movimientos: List<Movimiento>, cuentas: List<Cuenta>, planes: List<Plan>): Set<Pair<String, String>> {
        val reparto = repartoInversion(movimientos, cuentas, planes)
        return reparto.porTexto + reparto.porPlan.keys
    }

    /** Las inversiones de la regla 3: las que lo son por su texto y, de las demás, el plan que le toca a cada una. */
    private class RepartoInversion(val porTexto: Set<Pair<String, String>>, val porPlan: Map<Pair<String, String>, Plan>)

    private fun repartoInversion(movimientos: List<Movimiento>, cuentas: List<Cuenta>, planes: List<Plan>): RepartoInversion {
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
                    clave in porTexto -> true
                    else -> (textos.getValue(clave).isEmpty() || SegunElBanco.esDeValores(m)) && !SegunElBanco.noEsInversion(m)
                }
            }
            ComprasAutomaticas.repartir(suyas, planes.filter { it.persona == persona }) { Traspasos.clave(it) }.entries
        }.filter { it.key !in manuales && it.key !in porTexto }.associate { it.key to it.value }

        return RepartoInversion(porTexto, porPlan)
    }

    /**
     * El plan cuya ejecución hace de [m] una inversión (regla 3), o null si no lo es por un plan: lo es por su texto,
     * se puso a mano o no es una inversión. [movimientos] son todos, como en [aplicar]: el reparto depende de las demás
     * salidas. Sirve a la app para explicar por qué un movimiento tiene su categoría.
     */
    fun planDe(m: Movimiento, movimientos: List<Movimiento>, cuentas: List<Cuenta>, planes: List<Plan>): Plan? =
        repartoInversion(movimientos, cuentas, planes).porPlan[Traspasos.clave(m)]

    /** Si [m] es una salida que dice en su texto que es de un plan de inversión (regla 3). */
    fun esInversionPorTexto(m: Movimiento): Boolean {
        val texto = texto(m)
        return m.importe.centimos < 0 && TEXTOS_INVERSION.any { texto.contains(it) }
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
