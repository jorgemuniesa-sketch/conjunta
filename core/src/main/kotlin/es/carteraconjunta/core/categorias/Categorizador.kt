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
 *    que no está en la app es un gasto (o un ingreso, si viene de fuera), nunca un traspaso; y lo que va a otra cuenta
 *    de la app es un traspaso aunque su otra pata aún no esté ([Traspasos.parIdSinPareja]), con más plazo para que
 *    llegue. Un pago con tarjeta, una retirada de efectivo, un recibo o una comisión ([noEsTraspasoPorSuTipo]) no son
 *    la pata de un traspaso, salvo que el banco diga que el dinero va a la otra cuenta.
 * 3. Inversión: salida sin texto de la cuenta de efectivo de Trade Republic a la que le toca la ejecución de un
 *    plan de su dueño (el mismo reparto que las compras, [ComprasAutomaticas.repartir]), o salida con un texto de
 *    inversión ([TEXTOS_INVERSION] o un ISIN). Una inversión no se empareja como traspaso: la ejecución semanal de un
 *    plan no se pierde porque ese día entre el mismo importe en otra cuenta. Y, en una cuenta solo para invertir
 *    ([Cuenta.paraInvertir]), cualquier otra salida sin texto que no sea un traspaso: de esa cuenta no se paga nada,
 *    así que el dinero que sale va a la cartera. Esa sí se empareja antes como traspaso si lo es, igual que una salida
 *    que el banco dice que es una compra de valores ([SegunElBanco.esDeValores]), que también es inversión. Lo que el
 *    banco dice que es otra cosa (un pago con tarjeta, una retirada de efectivo: [SegunElBanco.noEsInversion]) no es
 *    la ejecución de un plan ni dinero que va a la cartera. Lo que vuelve de la cartera también es inversión: una
 *    entrada que es una venta de valores ([esEntradaDeCartera]).
 * 3 bis. Devolución: una entrada que devuelve un gasto de su misma cuenta lleva la categoría de ese gasto y lo resta
 *    ([Devoluciones]). No se empareja como traspaso. Un Bizum que entra no devuelve ningún gasto así (3 ter). La de un
 *    pago con tarjeta que no encuentra su gasto resta de compras.
 * 3 ter. Bizum: todo Bizum, entre o salga, va a Bizum ([BizumRecibido]), por encima de la devolución de 3 bis, las
 *    palabras clave y lo que diga el banco. El que entra es una devolución sin gasto conocido, nunca un ingreso; el que
 *    sale, un gasto.
 * 4. Palabra clave de `category_rules` ([porPalabras]), sobre la descripción, la contraparte y lo que dice el banco de
 *    la operación. Antes que ninguna, la regla por cuenta: la que es un IBAN ([esPalabraDeCuenta]) encaja con lo que va a
 *    (o viene de) esa cuenta según el banco, se llame como se llame la transferencia. Las de ingresos (nómina, intereses, otros ingresos) solo para lo que entra, y las de otros gastos solo
 *    para lo que sale; entre dos que encajan, la que contiene a la otra. Unos intereses que se pagan (de un descubierto,
 *    un préstamo) van a comisiones del banco si ninguna otra palabra dice qué son. Las vuestras solo como palabra entera;
 *    en una transferencia, las de fábrica en el concepto y no en el nombre ([Busqueda]), y las que también son palabras
 *    corrientes ([SOLO_COMERCIO]) solo como comercio. Si gana una de fábrica de una cadena que vende de todo y el banco
 *    da un tipo de comercio con otra categoría, gana el banco.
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
        "buy trade", "kauforder", "plan de ahorro", "ejecucion del plan", "saveback",
    )

    /**
     * Textos que dicen que una entrada es dinero que vuelve de la cartera (regla 3): la venta de un valor o el reembolso
     * de un fondo, sin mayúsculas ni tildes. No es un ingreso.
     */
    val TEXTOS_VENTA: List<String> = listOf(
        "venta de valores", "venta valores", "venta de participaciones", "venta de acciones", "orden de venta",
        "reembolso de fondos", "reembolso de participaciones", "reembolso fondo", "wertpapierverkauf", "verkauf",
        "verkaufsorder", "sell trade", "sell order",
    )

    /** Lo que dice que una entrada con un ISIN es lo que rinde un valor (un dividendo, un cupón) y no su venta. */
    private val TEXTOS_RENDIMIENTO = listOf(
        "dividendo", "dividendos", "dividend", "dividends", "dividende", "ausschuttung", "interes", "intereses", "interest",
        "zinsen", "zins", "cupon", "coupon", "ertrag", "ertrage", "distribucion", "rendimiento", "rendimientos",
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
        // la hipoteca, que no está en la app, no son un traspaso aunque ese día entren 400 € en Trade Republic. Y si dice
        // que es otra cuenta de la app, la otra pata tiene más plazo para llegar ([Traspasos.DIAS_HABILES_CONFIRMADO]).
        val finales = cuentas.associate { it.id to it.ibanUltimos4?.let(::ultimas4) }
        val confirmado = { salida: Movimiento, entrada: Movimiento ->
            vaA(salida, entrada.cuentaId, finales) || vaA(entrada, salida.cuentaId, finales)
        }
        // Un pago con tarjeta, una retirada de efectivo, un recibo o una comisión no son un traspaso aunque cuadren en
        // importe y fecha con una entrada en otra cuenta, salvo que el banco diga que el dinero va a esa cuenta.
        val porSuTipo = movimientos.filter(::noEsTraspasoPorSuTipo).mapTo(HashSet(), Traspasos::clave)
        val puedenSerPar = { salida: Movimiento, entrada: Movimiento ->
            puedeIrA(salida, entrada.cuentaId, finales) && puedeIrA(entrada, salida.cuentaId, finales) &&
                (confirmado(salida, entrada) || (Traspasos.clave(salida) !in porSuTipo && Traspasos.clave(entrada) !in porSuTipo))
        }
        val emparejar = { devueltas: Map<Pair<String, String>, Movimiento> ->
            emparejarTraspasos(movimientos, inversiones, devueltas, puedenSerPar, confirmado, finales)
        }
        // Una entrada que devuelve un gasto de su misma cuenta no es la otra pata de un traspaso. Un Bizum que entra no
        // devuelve ningún gasto concreto (regla 3 ter): no se lleva el de otra devolución; ni lo que vuelve de la cartera
        // (una venta de valores). Y lo que se devuelve es un gasto: una salida que acaba siendo un traspaso no lo es, así
        // que lo que entra después del mismo importe y de la misma persona (el dinero que vuelve de la cuenta a la que se
        // mandó) no la devuelve. Se repite sin esas salidas hasta que ninguna devolución se lleva un traspaso; casi
        // siempre basta una vuelta. Una inversión tampoco es un gasto: la ejecución de un plan no es lo que devuelve
        // «Devolución de un pago con tarjeta», aunque esté más cerca que el pago.
        val paraInvertir = cuentas.filter { it.paraInvertir }.mapTo(HashSet()) { it.id }
        val noEsGasto = { m: Movimiento ->
            m.importe.centimos < 0 && if (m.origenCategoria == OrigenCategoria.MANUAL) {
                m.categoria == Categoria.INVERSION || m.categoria == Categoria.TRASPASO
            } else {
                Traspasos.clave(m) in inversiones || esSalidaDeInversion(m, paraInvertir) || esSalidaDeValores(m)
            }
        }
        val candidatas = movimientos.filterNot { BizumRecibido.esRecibido(it) || esEntradaDeCartera(it) || noEsGasto(it) }
        var noSonGastos = emptySet<Pair<String, String>>()
        var devoluciones = Devoluciones.emparejar(candidatas)
        var pares = emparejar(devoluciones)
        while (true) {
            val traspasosDevueltos = devoluciones.values.map(Traspasos::clave).filter { it in pares }
            if (traspasosDevueltos.isEmpty()) break
            noSonGastos = noSonGastos + traspasosDevueltos
            val excluidas = noSonGastos
            devoluciones = Devoluciones.emparejar(candidatas.filter { Traspasos.clave(it) !in excluidas })
            pares = emparejar(devoluciones)
        }
        val ordenadas = ordenar(reglas)

        val categorizados = movimientos.map { m ->
            if (m.origenCategoria == OrigenCategoria.MANUAL) return@map m
            val clave = Traspasos.clave(m)
            val parId = pares[clave]
            if (parId != null) {
                m.copy(categoria = Categoria.TRASPASO, origenCategoria = OrigenCategoria.TRASPASO, parId = parId)
            } else {
                val esInversion = clave in inversiones || esSalidaDeInversion(m, paraInvertir) || esSalidaDeValores(m)
                if (!esInversion && BizumRecibido.esBizum(m)) return@map BizumRecibido.categorizar(m)
                val (categoria, origen) = sinTraspaso(m, esInversion, ordenadas, esDeFuera(m, finales))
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
        confirmado: (Movimiento, Movimiento) -> Boolean,
        finales: Map<String, String?>,
    ): Map<Pair<String, String>, String> {
        val (bizums, resto) = movimientos.filter {
            it.origenCategoria != OrigenCategoria.MANUAL && Traspasos.clave(it) !in inversiones && Traspasos.clave(it) !in devoluciones
        }.partition(BizumRecibido::esBizum)
        val pares = (Traspasos.emparejar(resto, puedenSerPar, confirmado) + Traspasos.emparejar(bizums, puedenSerPar, confirmado))
            .flatMap { listOf(Traspasos.clave(it.salida) to it.parId, Traspasos.clave(it.entrada) to it.parId) }
            .toMap()
        // Lo que el banco dice que va a otra cuenta de la app es un traspaso aunque su otra pata aún no esté (no se ha
        // leído, o llega tarde): lleva su propio `pair_id` hasta que llegue la otra y se empareje con ella.
        val sinPareja = resto.filter { Traspasos.clave(it) !in pares && vaAOtraDeLaApp(it, finales) }
            .associate { Traspasos.clave(it) to Traspasos.parIdSinPareja(it) }
        return pares + sinPareja
    }

    /**
     * Si el banco dice que [m] va a (o viene de) la cuenta [otra] de la app: la cuenta de la otra parte
     * ([Movimiento.cuentaOtraParte]) acaba como ella. [finales] son las cuatro últimas cifras del IBAN de cada cuenta.
     */
    private fun vaA(m: Movimiento, otra: String, finales: Map<String, String?>): Boolean {
        if (otra == m.cuentaId) return false
        val suya = m.cuentaOtraParte?.let(::ultimas4) ?: return false
        return finales[otra] == suya
    }

    /** Si el banco dice que [m] va a (o viene de) otra cuenta de la app, sea cual sea. */
    private fun vaAOtraDeLaApp(m: Movimiento, finales: Map<String, String?>): Boolean = finales.keys.any { vaA(m, it, finales) }

    /**
     * Si [palabra] (ya normalizada) es la de una regla por cuenta: un IBAN entero, junto y en minúsculas
     * («es9121000418450200051332»). No se busca en el texto: encaja con lo que va a (o viene de) esa cuenta según el banco
     * ([cuentaDe]) y gana a las demás palabras clave (regla 4): «Transferencia Interna» lo pone Ibercaja a todo, la cuenta
     * de destino dice a dónde va el dinero.
     */
    fun esPalabraDeCuenta(palabra: String): Boolean = palabra.none { it.isWhitespace() } && NombreComercio.pareceCuenta(palabra)

    /** La palabra de una regla por cuenta para [iban], escrito como sea; null si no es un IBAN. */
    fun palabraDeCuenta(iban: String): String? =
        iban.filter { it.isLetterOrDigit() }.lowercase().takeIf { NombreComercio.pareceCuenta(it) }

    /** La cuenta de la otra parte de [m] que da el banco ([Movimiento.cuentaOtraParte]), como palabra de regla por cuenta. */
    fun cuentaDe(m: Movimiento): String? = m.cuentaOtraParte?.let(::palabraDeCuenta)

    /**
     * La cuenta de la otra parte de [m] si no es de la app ([esDeFuera]): con ella se puede hacer una regla por cuenta. Una
     * cuenta de la app no la necesita: lo que va a ella es un traspaso.
     */
    fun cuentaDeFuera(m: Movimiento, cuentas: List<Cuenta>): String? = cuentaDe(m)?.takeIf { esDeFuera(m, cuentas) }

    /** Las cuatro últimas cifras de la cuenta de una regla por cuenta ([esPalabraDeCuenta]), en mayúsculas. */
    fun finalDeCuenta(palabra: String): String = palabra.takeLast(4).uppercase()

    /**
     * Si [regla] es una palabra vuestra hecha solo de palabras de operación («transferencia interna», «interna», «transf.
     * emitida»): no nombra a nadie, así que encaja con cualquier transferencia, también con las que van a una cuenta que no
     * le toca (Ibercaja llama «Transferencia Interna» a todo). La app lo avisa y propone una regla por la cuenta. Las de
     * fábrica, las reglas por cuenta y las de traspaso (lo que va a una cuenta de fuera nunca lo es) no.
     */
    fun encajaConCualquierTransferencia(regla: ReglaCategoria): Boolean {
        if (ReglasIniciales.esInicial(regla) || regla.categoria == Categoria.TRASPASO) return false
        val palabra = Texto.normalizar(regla.palabra)
        if (esPalabraDeCuenta(palabra)) return false
        val trozos = palabra.split(NO_LETRAS).filter { it.isNotEmpty() }
        return trozos.any { it !in ENLACES_DE_OPERACION } && trozos.all { it in DE_TRANSFERENCIA || it in ENLACES_DE_OPERACION }
    }

    private val NO_LETRAS = Regex("[^a-z0-9]+")

    /** Lo que dice que es una transferencia y de qué clase, sin nombrar a nadie. */
    private val DE_TRANSFERENCIA: Set<String> = setOf(
        "transferencia", "transferencias", "transf", "trf", "trans", "transfer", "uberweisung", "traspaso", "traspasos",
    ) + NombreComercio.CLASES_DE_OPERACION

    /** Lo que puede ir entre esas palabras sin nombrar a nadie: «transferencia a favor de». */
    private val ENLACES_DE_OPERACION = setOf("a", "al", "de", "del", "el", "la", "en", "y", "favor")

    /**
     * Si el banco dice que [m] va a (o viene de) otra cuenta de [cuentas]: es un traspaso aunque su otra pata aún no
     * esté. Sirve a la app para explicarlo.
     */
    fun vaAOtraCuentaDeLaApp(m: Movimiento, cuentas: List<Cuenta>): Boolean =
        vaAOtraDeLaApp(m, cuentas.associate { it.id to it.ibanUltimos4?.let(::ultimas4) })

    /**
     * Si el banco o el texto dicen que [m] es algo que no es un traspaso (regla 2): un pago con tarjeta (o su
     * devolución), una retirada de efectivo, un recibo o una comisión. Solo se empareja si además el banco dice que el
     * dinero va a la otra cuenta.
     */
    fun noEsTraspasoPorSuTipo(m: Movimiento): Boolean {
        if (SegunElBanco.operacion(m) in NO_SON_TRASPASO || !m.mcc.isNullOrBlank()) return true
        val texto = Texto.normalizar(textoDe(m))
        return TEXTOS_TARJETA.any { texto.contains(it) } || TEXTOS_NO_TRASPASO.any { Texto.contiene(texto, it, completa = true) }
    }

    /** Operaciones que no son un traspaso entre vuestras cuentas. */
    private val NO_SON_TRASPASO = setOf(
        TipoOperacion.PAGO_TARJETA, TipoOperacion.RETIRADA_EFECTIVO, TipoOperacion.RECIBO, TipoOperacion.COMISION,
    )

    /** Textos de lo que no es un traspaso, además de [TEXTOS_TARJETA]: como palabra entera y sin tildes. */
    private val TEXTOS_NO_TRASPASO = listOf(
        "retirada de efectivo", "retirada efectivo", "reintegro", "cajero", "recibo", "recibos", "adeudo", "domiciliacion",
        "comision", "comisiones", "devolucion",
    )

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

    /** [esDeFuera] con las últimas cifras de las cuentas ya sacadas ([aplicar]). */
    private fun esDeFuera(m: Movimiento, finales: Map<String, String?>): Boolean {
        val suya = m.cuentaOtraParte?.let(::ultimas4) ?: return false
        return finales.none { (id, f) -> id != m.cuentaId && (f == null || f == suya) }
    }

    /** Las cuatro últimas letras o cifras de un IBAN (o de sus últimas cifras), en mayúsculas; null si no hay cuatro. */
    private fun ultimas4(iban: String): String? =
        iban.filter { it.isLetterOrDigit() }.uppercase().takeLast(4).takeIf { it.length == 4 }

    /**
     * Regla 3 bis: la entrada que devuelve un gasto lleva la categoría que ha quedado en ese gasto y la marca de
     * devolución ([Devoluciones]), si es una categoría de gasto (un traspaso o una inversión no se devuelven). La que
     * dice que es una devolución sin que aparezca su gasto se marca si lo que le han dado las demás reglas es una
     * categoría de gasto (no otros gastos, que no dice nada). Y la devolución de un pago con tarjeta que nada reconoce
     * («Devolución de un pago con tarjeta», sin comercio) resta de compras, que es donde va un pago con tarjeta que nada
     * más reconoce (paso 5 bis), en vez de quedarse en otros ingresos.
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
                devuelto == null && m.categoria == Categoria.OTROS_INGRESOS && m.origenCategoria == OrigenCategoria.AUTO &&
                    Devoluciones.devuelveUnPagoConTarjeta(m) -> m.copy(categoria = Categoria.COMPRAS, parId = Devoluciones.parId(null))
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

    /**
     * Reglas 3 a 6 para un movimiento suelto. [reglas] ya en orden de [ordenar]. [fuera]: el banco dice que el dinero va a
     * una cuenta que no está en la app (una palabra de traspaso no vale).
     */
    private fun sinTraspaso(m: Movimiento, esInversion: Boolean, reglas: List<ReglaNormalizada>, fuera: Boolean): Pair<Categoria, OrigenCategoria> {
        if (esInversion) return Categoria.INVERSION to OrigenCategoria.AUTO
        val salida = m.importe.centimos < 0
        elegir(busqueda(m, fuera), reglas)?.let { regla ->
            // Si la palabra es de una cadena que vende de todo (un supermercado, unos grandes almacenes) y el banco da un
            // tipo de comercio con otra categoría, gana el banco: «E.S. CARREFOUR» con el de una gasolinera es del coche.
            if (regla.inicial && regla.categoria in CADENAS) {
                CategoriasPorMcc.categoria(m.mcc)?.takeIf { it != regla.categoria }?.let { return it to OrigenCategoria.AUTO }
            }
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
     * Si [m] es dinero que vuelve de la cartera (regla 3): una entrada que dice que es una venta de valores
     * ([TEXTOS_VENTA]), que el banco dice que es de valores, o que lleva un ISIN y no dice que sea un dividendo o unos
     * intereses. No es un ingreso (ver *Totales*).
     */
    fun esEntradaDeCartera(m: Movimiento): Boolean {
        if (m.importe.centimos <= 0) return false
        if (SegunElBanco.esDeValores(m)) return true
        val texto = texto(m)
        if (TEXTOS_VENTA.any { Texto.contiene(texto, it, completa = true) }) return true
        if (!Isin.aparece(texto)) return false
        val rinde = SegunElBanco.operacion(m) in setOf(TipoOperacion.DIVIDENDOS, TipoOperacion.INTERESES) ||
            TEXTOS_RENDIMIENTO.any { Texto.contiene(texto, it, completa = true) }
        return !rinde
    }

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
    fun esInversionPorValores(m: Movimiento): Boolean = esSalidaDeValores(m) || (m.importe.centimos > 0 && SegunElBanco.esDeValores(m))

    /**
     * Claves de los movimientos no manuales que son inversión (regla 3): los que lo dicen en su texto y, en la
     * cuenta de efectivo de Trade Republic de cada persona, las salidas sin texto a las que les toca la ejecución
     * de un plan suyo. En el reparto entran también las que ya son inversión por otra vía (a mano, por su texto o
     * porque el banco dice que son una compra de valores), igual que en las compras, para que una ejecución no se
     * cuente dos veces. No entran las que el banco dice que son otra cosa ([SegunElBanco.noEsInversion]).
     */
    private fun inversiones(movimientos: List<Movimiento>, cuentas: List<Cuenta>, planes: List<Plan>): Set<Pair<String, String>> {
        val reparto = repartoInversion(movimientos, cuentas, planes)
        val vuelven = movimientos.filter { it.origenCategoria != OrigenCategoria.MANUAL && esEntradaDeCartera(it) }.map { Traspasos.clave(it) }
        return reparto.porTexto + reparto.porPlan.keys + vuelven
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
    fun esInversionPorTexto(m: Movimiento): Boolean =
        (m.importe.centimos < 0 && diceInversion(texto(m))) || (esEntradaDeCartera(m) && !SegunElBanco.esDeValores(m))

    /**
     * La regla de palabra clave que encaja con un texto, o null. Sirve a la app para enseñar qué regla
     * se aplicaría al editar las palabras clave. Sin saber si el dinero entra o sale, valen todas.
     */
    fun reglaPara(texto: String, reglas: List<ReglaCategoria>): ReglaCategoria? =
        elegir(busqueda(texto), ordenar(reglas))?.regla

    /**
     * La regla de palabra clave que le da a [m] su categoría (regla 4), o null si no encaja ninguna. Es la misma elección
     * que hace [aplicar] si se dan las [cuentas] (sin ellas no se sabe si el dinero va fuera de la app, y una palabra de
     * traspaso vale siempre): sirve a la app para explicar por qué un movimiento tiene su categoría.
     */
    fun porPalabras(m: Movimiento, reglas: List<ReglaCategoria>, cuentas: List<Cuenta>? = null): ReglaCategoria? =
        elegir(busqueda(m, fuera = cuentas != null && esDeFuera(m, cuentas)), ordenar(reglas))?.regla

    /** La categoría que le da a [m] la regla [regla] (regla 4): la suya, salvo unos intereses que se pagan. */
    fun categoriaPorPalabra(m: Movimiento, regla: ReglaCategoria): Categoria =
        if (m.importe.centimos < 0 && regla.categoria == Categoria.INTERESES) Categoria.COMISIONES else regla.categoria

    /**
     * Dónde se buscan las palabras clave de un movimiento (regla 4), todo normalizado:
     *
     * - [texto]: todo su texto ([textoDe]). Ahí se buscan las palabras vuestras.
     * - [concepto]: en una transferencia, el texto sin el nombre de quien envía o recibe, si el banco lo da aparte (la
     *   contraparte, o lo que va detrás de «Transferencia recibida ·»); si no, todo. Ahí se buscan las de fábrica.
     * - [nombre]: ese nombre. Solo valen ahí las de fábrica de los organismos y las empresas que dan nombre a la
     *   categoría ([DE_ENTIDADES]): «SEGURIDAD SOCIAL», «AGENCIA TRIBUTARIA».
     * - [comercio]: el comercio que reconoce [NombreComercio] si no es una transferencia; las palabras de fábrica que
     *   también son palabras corrientes o nombres ([SOLO_COMERCIO]: «dia», «luz») solo valen si el comercio empieza por
     *   ellas.
     */
    private class Busqueda(
        val texto: String,
        val concepto: String,
        val nombre: String,
        val entra: Boolean?,
        val fuera: Boolean,
        comercio: () -> String?,
        /** La cuenta de la otra parte, como palabra de regla por cuenta ([cuentaDe]); null si el banco no la da. */
        val cuenta: String? = null,
    ) {
        val comercio: String? by lazy(LazyThreadSafetyMode.NONE, comercio)
    }

    private fun busqueda(m: Movimiento, fuera: Boolean): Busqueda {
        val texto = Texto.normalizar(textoDe(m))
        val entra = m.importe.centimos > 0
        val cuenta = cuentaDe(m)
        if (!esTransferencia(m, texto)) return Busqueda(texto, texto, "", entra, fuera, { NombreComercio.de(m)?.palabra }, cuenta)
        val descripcion = Texto.normalizar(m.descripcion)
        val contraparte = m.contraparte?.takeIf { it.isNotBlank() && !NombreComercio.pareceCuenta(it) }?.let(Texto::normalizar)
        // Trade Republic (por su notificación): «Transferencia recibida · LUZ MARIA», con el nombre detrás.
        val (delante, detras) = descripcion.split(SEPARADOR_NOTIFICACION, limit = 2).let { it[0] to it.getOrNull(1)?.trim() }
        val (sinNombre, nombre) = when {
            detras != null && esTransferencia(delante) -> delante to listOfNotNull(detras, contraparte).joinToString(" ")
            contraparte != null && contraparte.isNotEmpty() -> descripcion.replace(contraparte, " ") to contraparte
            else -> descripcion to ""
        }
        val concepto = Texto.normalizar(listOfNotNull(sinNombre, SegunElBanco.codigo(m)?.descripcion).joinToString(" "))
        return Busqueda(texto, concepto, nombre, entra, fuera, { null }, cuenta)
    }

    /** Para un texto suelto ([reglaPara]): sin saber si el dinero entra o sale, ni a qué cuenta va. */
    private fun busqueda(texto: String): Busqueda {
        val normal = Texto.normalizar(texto)
        val transferencia = esTransferencia(normal)
        return Busqueda(
            normal, normal, "", entra = null, fuera = false,
            comercio = { if (transferencia) null else NombreComercio.de(texto)?.palabra },
            cuenta = palabraDeCuenta(texto),
        )
    }

    /** Si [m] es una transferencia: lo dice el banco o su texto ([texto], normalizado) empieza como una. */
    private fun esTransferencia(m: Movimiento, texto: String): Boolean =
        esTransferencia(texto) || SegunElBanco.operacion(SegunElBanco.codigo(m)) == TipoOperacion.TRANSFERENCIA

    private fun esTransferencia(texto: String): Boolean = TRANSFERENCIA.containsMatchIn(texto)

    private val TRANSFERENCIA = Regex("^(transferencia|transferencias|transf|trf|trans|transfer|uberweisung)\\b")
    private const val SEPARADOR_NOTIFICACION = " · "

    /**
     * Palabras de fábrica que también son palabras corrientes o nombres de persona («ANA CENA DIA 12», «LUZ MARIA»,
     * «REGALO DE CUMPLEAÑOS»): solo cuentan como el comercio que se paga, si el comercio empieza por ellas (detrás de
     * «COMPRA TARJ.», «PAGO MOVIL», «RECIBO»…), nunca en una transferencia.
     */
    val SOLO_COMERCIO: Set<String> = setOf(
        "dia", "luz", "once", "dice", "regalo", "regalos", "fever", "opera", "circo", "game", "action", "home", "store",
        "shop", "race", "regal", "genesis", "lime", "bolt", "tiger", "pandora", "mango", "puma", "guess", "vans", "camper",
        "humana", "habitat", "dir", "unir", "saba", "indigo", "verti", "ocaso", "liberty", "lupa", "upper", "simply", "podo",
        "silbo", "arriva", "horno", "rest", "tous", "wax", "tier", "voi", "dott", "zoom", "slack", "proton", "lucera",
        "notion", "canva", "bazar", "outlet", "moda",
    )

    /**
     * Categorías cuyas palabras de fábrica valen también en el nombre de quien envía o recibe una transferencia: las de
     * organismos y empresas que dicen de qué es el dinero (el SEPE, la Agencia Tributaria, la comunidad de propietarios,
     * una aseguradora, una eléctrica).
     */
    private val DE_ENTIDADES = setOf(
        Categoria.NOMINA, Categoria.AYUDAS, Categoria.IMPUESTOS, Categoria.VIVIENDA, Categoria.SUMINISTROS, Categoria.TELEFONO,
        Categoria.SEGUROS, Categoria.EDUCACION,
    )

    /** Categorías de las cadenas que venden de todo: ante un tipo de comercio con otra categoría, gana el banco. */
    private val CADENAS = setOf(Categoria.SUPERMERCADO, Categoria.COMPRAS)

    /** Si la regla [r] encaja con lo que se busca ([Busqueda]). */
    private fun encaja(b: Busqueda, r: ReglaNormalizada): Boolean = when {
        // La regla por cuenta, solo con la cuenta que da el banco: nunca en el texto.
        r.deCuenta -> b.cuenta == r.palabra
        // Las vuestras, en todo el texto y como palabra entera: «interna» no está en «INTERNACIONAL».
        !r.inicial -> Texto.contiene(b.texto, r.palabra, completa = true)
        r.palabra in SOLO_COMERCIO -> Texto.contiene(b.concepto, r.palabra, completa = true) &&
            b.comercio?.let { Texto.contiene(it, r.palabra, completa = true) && it.startsWith(r.palabra) } == true
        else -> Texto.contiene(b.concepto, r.palabra, r.completa) ||
            (b.nombre.isNotEmpty() && r.categoria in DE_ENTIDADES && Texto.contiene(b.nombre, r.palabra, r.completa))
    }

    /**
     * La regla que gana para lo que se busca ([Busqueda]). Valen las que encajan ([encaja]) y van en el sentido del
     * dinero ([Busqueda.entra]; null si no se sabe): las de ingresos solo si entra y las de otros gastos solo si sale;
     * unos intereses también si sale ([categoriaPorPalabra]). Una de traspaso no vale si el banco dice que el dinero va a
     * una cuenta que no está en la app ([Busqueda.fuera]). Gana la primera de [reglas] (ya en el orden de [ordenar])
     * salvo que otra que encaje contenga su palabra y sea más larga: entonces la más larga de esas («repsol luz» le gana
     * a «repsol» aunque transporte vaya antes que hogar, y «uber eats» a «uber»). Las de prioridad más baja
     * ([PRIORIDAD_MINIMA], las de «dejarlo como está») nunca ganan así. Unos intereses que se pagan solo ganan si no
     * encaja ninguna otra. Antes que todas, la regla por cuenta ([esPalabraDeCuenta]) que encaje: dice a quién va el dinero.
     */
    private fun elegir(b: Busqueda, reglas: List<ReglaNormalizada>): ReglaNormalizada? {
        if (b.texto.isEmpty() && b.cuenta == null) return null
        val entra = b.entra
        fun encaja(r: ReglaNormalizada) = encaja(b, r)
        fun vale(r: ReglaNormalizada) = enSuSentido(r.categoria, entra) && !(b.fuera && r.categoria == Categoria.TRASPASO) && encaja(r)
        if (b.cuenta != null) reglas.firstOrNull { it.deCuenta && vale(it) }?.let { return it }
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
            ReglaNormalizada(regla, palabra, palabra in PALABRAS_COMPLETAS, ReglasIniciales.esInicial(regla), esPalabraDeCuenta(palabra))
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

    /**
     * [inicial]: una de fábrica ([ReglasIniciales]); las vuestras solo cuentan como palabra entera. [deCuenta]: una regla por
     * cuenta ([esPalabraDeCuenta]).
     */
    private data class ReglaNormalizada(
        val regla: ReglaCategoria,
        val palabra: String,
        val completa: Boolean,
        val inicial: Boolean,
        val deCuenta: Boolean,
    ) {
        val categoria: Categoria get() = regla.categoria
    }
}
