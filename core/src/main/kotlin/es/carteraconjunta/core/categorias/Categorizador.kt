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
 * 2. Traspaso entre vuestras cuentas ([Traspasos]), salvo las salidas que son inversión. Un Bizum solo se empareja con
 *    otro Bizum, y si el banco dice a qué cuenta va el dinero ([puedeIrA]), solo con esa cuenta: lo que va a una cuenta
 *    que no está en la app es un gasto (o un ingreso, si viene de fuera), nunca un traspaso.
 * 3. Inversión: salida sin texto de la cuenta de efectivo de Trade Republic a la que le toca la ejecución de un
 *    plan de su dueño (el mismo reparto que las compras, [ComprasAutomaticas.repartir]), o salida con un texto de
 *    inversión ([TEXTOS_INVERSION] o un ISIN). Una inversión no se empareja como traspaso: la ejecución semanal de un
 *    plan no se pierde porque ese día entre el mismo importe en otra cuenta. Y, en una cuenta solo para invertir
 *    ([Cuenta.paraInvertir]), cualquier otra salida sin texto que no sea un traspaso: de esa cuenta no se paga nada,
 *    así que el dinero que sale va a la cartera. Esa sí se empareja antes como traspaso si lo es, igual que una salida
 *    que el banco dice que es una compra de valores ([SegunElBanco.esDeValores]), que también es inversión. Lo que el
 *    banco dice que es otra cosa (un pago con tarjeta, una retirada de efectivo: [SegunElBanco.noEsInversion]) no es
 *    la ejecución de un plan ni dinero que va a la cartera.
 * 3 bis. Devolución: una entrada que devuelve un gasto de su misma cuenta lleva la categoría de ese gasto y lo resta
 *    ([Devoluciones]). No se empareja como traspaso. Un Bizum que entra no devuelve ningún gasto así (3 ter).
 * 3 ter. Bizum: todo Bizum, entre o salga, va a Bizum ([BizumRecibido]), por encima de la devolución de 3 bis, las
 *    palabras clave y lo que diga el banco. El que entra es una devolución sin gasto conocido, nunca un ingreso; el que
 *    sale, un gasto.
 * 4. Palabra clave de `category_rules` ([porPalabras]), sobre la descripción, la contraparte y lo que dice el banco de
 *    la operación: las de ingresos (nómina, intereses, otros ingresos) solo para lo que entra, y las de otros gastos solo
 *    para lo que sale; entre dos que encajan, la que contiene a la otra. Unos intereses que se pagan (de un descubierto,
 *    un préstamo) van a comisiones del banco si ninguna otra palabra dice qué son.
 * 5. Lo que dice el banco: la categoría de su tipo de comercio o de su operación ([SegunElBanco.categoria]).
 * 5 bis. Un pago con tarjeta en un comercio que nada de lo anterior reconoce: compras ([esPagoConTarjetaSinCategoria]).
 * 6. Sin regla: otros ingresos u otros gastos según el signo.
 *
 * Sin efectos secundarios e idempotente: los movimientos que no son manuales se recalculan desde cero
 * cada vez, así que aplicarlo dos veces da lo mismo.
 */
object Categorizador {

    /** Palabras que solo cuentan como palabra completa (`dia` no cae en `diario`, ni `zara` en `zaragoza`). */
    val PALABRAS_COMPLETAS: Set<String> = ReglasIniciales.COMPLETAS

    /** Textos que dicen que una salida es una inversión (regla 3), sin mayúsculas ni tildes. */
    val TEXTOS_INVERSION: List<String> = listOf(
        "plan de inversion", "savings plan", "sparplan", "compra de valores", "compra valores", "wertpapierkauf",
        "suscripcion de fondos", "suscripcion fondos", "suscripcion fondo", "suscripcion de participaciones",
        "buy trade", "kauforder", "plan de ahorro", "ejecucion del plan",
    )

    /** Prioridad de las palabras que dejan un comercio en otros gastos u otros ingresos: cualquier otra les gana. */
    const val PRIORIDAD_MINIMA = 0

    /** Categorías de ingresos: sus palabras clave solo valen para lo que entra. */
    private val DE_INGRESOS: Set<Categoria> = Categoria.DE_INGRESO.toSet()

    /**
     * Textos con los que el banco dice que una salida es un pago con tarjeta en un comercio (paso 5 bis), sin mayúsculas
     * ni tildes. Ibercaja pone «COMPRA TARJ.» o «PAGO MOVIL EN» delante del comercio.
     */
    val TEXTOS_TARJETA: List<String> = listOf(
        "compra tarj", "compra con tarjeta", "compra tarjeta", "pago con tarjeta", "pago tarjeta", "pago tarj", "pago movil",
        "compra movil", "apple pay", "google pay", "samsung pay", "compra internet", "compra online", "compra en comercio",
        "kartenzahlung", "card payment", "card transaction",
    )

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
        // Si el banco dice a qué cuenta va (o de cuál viene) el dinero, solo se empareja con esa: los 400 € a la cuenta de
        // la hipoteca, que no está en la app, no son un traspaso aunque ese día entren 400 € en Trade Republic.
        val finales = cuentas.associate { it.id to it.ibanUltimos4?.let(::ultimas4) }
        val puedenSerPar = { salida: Movimiento, entrada: Movimiento ->
            puedeIrA(salida, entrada.cuentaId, finales) && puedeIrA(entrada, salida.cuentaId, finales)
        }
        // Una entrada que devuelve un gasto de su misma cuenta no es la otra pata de un traspaso. Un Bizum que entra no
        // devuelve ningún gasto concreto (regla 3 ter): no se lleva el de otra devolución. Y lo que se devuelve es un
        // gasto: una salida que acaba siendo un traspaso no lo es, así que lo que entra después del mismo importe y de la
        // misma persona (el dinero que vuelve de la cuenta a la que se mandó) no la devuelve. Se repite sin esas salidas
        // hasta que ninguna devolución se lleva un traspaso; casi siempre basta una vuelta.
        val candidatas = movimientos.filterNot(BizumRecibido::esRecibido)
        var noSonGastos = emptySet<Pair<String, String>>()
        var devoluciones = Devoluciones.emparejar(candidatas)
        var pares = emparejarTraspasos(movimientos, inversiones, devoluciones, puedenSerPar)
        while (true) {
            val traspasosDevueltos = devoluciones.values.map(Traspasos::clave).filter { it in pares }
            if (traspasosDevueltos.isEmpty()) break
            noSonGastos = noSonGastos + traspasosDevueltos
            val excluidas = noSonGastos
            devoluciones = Devoluciones.emparejar(candidatas.filter { Traspasos.clave(it) !in excluidas })
            pares = emparejarTraspasos(movimientos, inversiones, devoluciones, puedenSerPar)
        }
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
                if (!esInversion && BizumRecibido.esBizum(m)) return@map BizumRecibido.categorizar(m)
                val (categoria, origen) = sinTraspaso(m, esInversion, ordenadas)
                m.copy(categoria = categoria, origenCategoria = origen, parId = null)
            }
        }
        return conDevoluciones(categorizados, devoluciones)
    }

    /**
     * Los traspasos (regla 2) de [movimientos]: el `pair_id` de cada pata por su clave. No entran lo puesto a mano, las
     * inversiones ni las entradas que devuelven un gasto; un Bizum solo se empareja con otro Bizum: una salida de Trade
     * Republic del mismo importe que un Bizum que entra en la conjunta no es un traspaso.
     */
    private fun emparejarTraspasos(
        movimientos: List<Movimiento>,
        inversiones: Set<Pair<String, String>>,
        devoluciones: Map<Pair<String, String>, Movimiento>,
        puedenSerPar: (Movimiento, Movimiento) -> Boolean,
    ): Map<Pair<String, String>, String> {
        val (bizums, resto) = movimientos.filter {
            it.origenCategoria != OrigenCategoria.MANUAL && Traspasos.clave(it) !in inversiones && Traspasos.clave(it) !in devoluciones
        }.partition(BizumRecibido::esBizum)
        return (Traspasos.emparejar(resto, puedenSerPar) + Traspasos.emparejar(bizums, puedenSerPar))
            .flatMap { listOf(Traspasos.clave(it.salida) to it.parId, Traspasos.clave(it.entrada) to it.parId) }
            .toMap()
    }

    /**
     * Si la otra pata de [m] puede estar en la cuenta [otra], según la cuenta de la otra parte que dice el banco
     * ([Movimiento.cuentaOtraParte]); [finales] son las cuatro últimas cifras del IBAN de cada cuenta de la app. Si el
     * banco no la dice, puede. Si la dice, tiene que acabar como [otra]; y si de [otra] no se saben, que no acabe como
     * ninguna otra cuenta de la app. Así una transferencia a una cuenta que no está en la app nunca es un traspaso, se
     * llame como se llame («Transferencia interna» la pone Ibercaja tanto a Trade Republic como a la hipoteca).
     */
    fun puedeIrA(m: Movimiento, otra: String, finales: Map<String, String?>): Boolean {
        val suya = m.cuentaOtraParte?.let(::ultimas4) ?: return true
        val deOtra = finales[otra] ?: return finales.none { (id, f) -> id != m.cuentaId && f == suya }
        return deOtra == suya
    }

    /**
     * Si [m] va a (o viene de) una cuenta que no está en la app, según la cuenta de la otra parte que dice el banco: no
     * acaba como ninguna de [cuentas] (salvo la suya) y de todas se saben las últimas cifras. Sirve a la app para
     * explicar por qué una transferencia cuenta como gasto o ingreso y no como traspaso.
     */
    fun esDeFuera(m: Movimiento, cuentas: List<Cuenta>): Boolean {
        val suya = m.cuentaOtraParte?.let(::ultimas4) ?: return false
        val otras = cuentas.filter { it.id != m.cuentaId }.map { it.ibanUltimos4?.let(::ultimas4) }
        return otras.none { it == null || it == suya }
    }

    /** Las cuatro últimas letras o cifras de un IBAN (o de sus últimas cifras), en mayúsculas; null si no hay cuatro. */
    private fun ultimas4(iban: String): String? =
        iban.filter { it.isLetterOrDigit() }.uppercase().takeLast(4).takeIf { it.length == 4 }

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
            if (BizumRecibido.esBizum(m)) return@map m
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
        val salida = m.importe.centimos < 0
        elegir(m, reglas)?.let { regla ->
            // Unos intereses que se pagan no son un ingreso: van con las comisiones del banco.
            val categoria = if (salida && regla.categoria == Categoria.INTERESES) Categoria.COMISIONES else regla.categoria
            return categoria to OrigenCategoria.REGLA
        }
        SegunElBanco.categoria(m)?.let { return it to OrigenCategoria.AUTO }
        if (esPagoConTarjetaSinCategoria(m)) return Categoria.COMPRAS to OrigenCategoria.AUTO
        return Categoria.porSigno(m.importe.centimos) to OrigenCategoria.AUTO
    }

    /**
     * Paso 5 bis: una salida que es un pago con tarjeta en un comercio que ni las palabras clave ni el banco ponen en una
     * categoría va a compras, que es lo general: se ha comprado algo en una tienda. Lo dice el banco (su operación, o un
     * tipo de comercio que la tabla no conoce) o el texto ([TEXTOS_TARJETA]). Un tipo de comercio que la tabla conoce y
     * deja sin categoría (un banco, un cambio de divisa, un envío de dinero) no es una compra, ni una retirada de efectivo.
     */
    fun esPagoConTarjetaSinCategoria(m: Movimiento): Boolean {
        if (m.importe.centimos >= 0) return false
        val tipo = SegunElBanco.tipoDeComercio(m)
        if (tipo != null) return false
        val operacion = SegunElBanco.operacion(SegunElBanco.codigo(m))
        if (operacion != null && operacion != TipoOperacion.PAGO_TARJETA) return false
        if (operacion == TipoOperacion.PAGO_TARJETA || (m.mcc != null && m.mcc.isNotBlank())) return true
        val texto = Texto.normalizar(textoDe(m))
        return TEXTOS_TARJETA.any { texto.contains(it) }
    }

    /**
     * El texto de [m] para las palabras clave: la descripción, la contraparte y la descripción de la operación que da el
     * banco (hay bancos que ponen ahí el comercio), sin repetir. Sin normalizar.
     */
    fun textoDe(m: Movimiento): String =
        listOfNotNull(m.descripcion, m.contraparte, SegunElBanco.codigo(m)?.descripcion)
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" ")

    /**
     * El texto de [m] para saber si una salida llega «sin texto» (regla 3): la descripción y la contraparte, normalizadas.
     * Un número de cuenta como contraparte no cuenta: no dice qué es la operación.
     */
    private fun texto(m: Movimiento) =
        Texto.normalizar(listOfNotNull(m.descripcion, m.contraparte?.takeIf { !NombreComercio.pareceCuenta(it) }).joinToString(" "))

    /** Si [texto] (normalizado) dice que es una inversión: un texto de [TEXTOS_INVERSION] o un ISIN. */
    private fun diceInversion(texto: String): Boolean = TEXTOS_INVERSION.any { texto.contains(it) } || Isin.aparece(texto)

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
            .filter { clave -> clave !in manuales && diceInversion(textos.getValue(clave)) }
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

    /** Si [m] es una salida que dice en su texto que es de un plan de inversión o de una compra de valores (regla 3). */
    fun esInversionPorTexto(m: Movimiento): Boolean = m.importe.centimos < 0 && diceInversion(texto(m))

    /**
     * La regla de palabra clave que encaja con un texto, o null. Sirve a la app para enseñar qué regla
     * se aplicaría al editar las palabras clave. Sin saber si el dinero entra o sale, valen todas.
     */
    fun reglaPara(texto: String, reglas: List<ReglaCategoria>): ReglaCategoria? =
        elegir(Texto.normalizar(texto), entra = null, ordenar(reglas))?.regla

    /**
     * La regla de palabra clave que le da a [m] su categoría (regla 4), o null si no encaja ninguna. Es la misma elección
     * que hace [aplicar]: sirve a la app para explicar por qué un movimiento tiene su categoría.
     */
    fun porPalabras(m: Movimiento, reglas: List<ReglaCategoria>): ReglaCategoria? = elegir(m, ordenar(reglas))?.regla

    /** La categoría que le da a [m] la regla [regla] (regla 4): la suya, salvo unos intereses que se pagan. */
    fun categoriaPorPalabra(m: Movimiento, regla: ReglaCategoria): Categoria =
        if (m.importe.centimos < 0 && regla.categoria == Categoria.INTERESES) Categoria.COMISIONES else regla.categoria

    private fun elegir(m: Movimiento, reglas: List<ReglaNormalizada>): ReglaNormalizada? =
        elegir(Texto.normalizar(textoDe(m)), entra = m.importe.centimos > 0, reglas)

    /**
     * La regla que gana para un texto ya normalizado. Valen las que encajan y van en el sentido del dinero ([entra]; null
     * si no se sabe): las de ingresos solo si entra y las de otros gastos solo si sale; unos intereses también si sale
     * ([categoriaPorPalabra]). Gana la primera de [reglas] (ya en el orden de [ordenar]) salvo que otra que encaje
     * contenga su palabra y sea más larga: entonces la más larga de esas («repsol luz» le gana a «repsol» aunque
     * transporte vaya antes que hogar, y «uber eats» a «uber»). Las de prioridad más baja ([PRIORIDAD_MINIMA], las de
     * «dejarlo como está») nunca ganan así. Unos intereses que se pagan solo ganan si no encaja ninguna otra.
     */
    private fun elegir(texto: String, entra: Boolean?, reglas: List<ReglaNormalizada>): ReglaNormalizada? {
        if (texto.isEmpty()) return null
        fun encaja(r: ReglaNormalizada) = Texto.contiene(texto, r.palabra, r.completa)
        fun vale(r: ReglaNormalizada) = enSuSentido(r.categoria, entra) && encaja(r)
        val primera = reglas.firstOrNull(::vale)
            ?: return reglas.firstOrNull { entra == false && it.categoria == Categoria.INTERESES && encaja(it) }
        if (primera.regla.prioridad <= PRIORIDAD_MINIMA) return primera
        return reglas.asSequence()
            .filter { it.regla.prioridad > PRIORIDAD_MINIMA && it.palabra.length > primera.palabra.length && it.palabra.contains(primera.palabra) }
            .filter(::vale)
            .maxWithOrNull(compareBy<ReglaNormalizada> { it.palabra.length }.thenBy { it.regla.prioridad }.thenByDescending { it.regla.id })
            ?: primera
    }

    /**
     * Si dos reglas con la misma palabra son la misma ([ordenar]): las dos de ingresos o las dos de lo demás. Sirve a la
     * app para saber si una palabra nueva sustituye a otra que ya está.
     */
    fun mismoSentido(a: Categoria, b: Categoria): Boolean = (a in DE_INGRESOS) == (b in DE_INGRESOS)

    /** Si una palabra de [categoria] vale para dinero que entra ([entra] true), sale (false) o no se sabe (null). */
    private fun enSuSentido(categoria: Categoria, entra: Boolean?): Boolean = when {
        entra == null -> true
        categoria in DE_INGRESOS -> entra
        categoria == Categoria.OTROS_GASTOS -> !entra
        else -> true
    }

    /**
     * Mayor prioridad primero; a igual prioridad, la palabra más larga (más concreta) y luego el id,
     * para que el resultado no dependa del orden en que lleguen las reglas. Si la misma palabra está dos veces (una de
     * fábrica y otra puesta por vosotros, que llegaron por separado a cada móvil), vale la vuestra. Una palabra puede
     * estar a la vez en una categoría de ingresos, para lo que entra, y en otra, para lo que sale («wallapop» es una venta
     * si entra y una compra si sale): son dos palabras distintas ([mismoSentido]).
     */
    private fun ordenar(reglas: List<ReglaCategoria>): List<ReglaNormalizada> =
        reglas.map { regla ->
            val palabra = Texto.normalizar(regla.palabra)
            ReglaNormalizada(regla, palabra, palabra in PALABRAS_COMPLETAS)
        }.filter { it.palabra.isNotEmpty() }
            .groupBy { it.palabra to (it.categoria in DE_INGRESOS) }
            .values.map { iguales ->
                iguales.minWith(
                    compareBy<ReglaNormalizada> { ReglasIniciales.esInicial(it.regla) }
                        .thenByDescending { it.regla.prioridad }
                        .thenBy { it.regla.id },
                )
            }
            .sortedWith(
                compareByDescending<ReglaNormalizada> { it.regla.prioridad }
                    .thenByDescending { it.palabra.length }
                    .thenBy { it.regla.id },
            )

    private data class ReglaNormalizada(val regla: ReglaCategoria, val palabra: String, val completa: Boolean) {
        val categoria: Categoria get() = regla.categoria
    }
}
