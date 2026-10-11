package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.banco.CodigoBanco
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento

/**
 * Lo que el banco dice que es un movimiento, aparte de su texto: el tipo de operación de su código
 * (`bank_transaction_code`, ver [CodigoBanco]) o, si no lo da, el que se deduce de su tipo de comercio.
 */
enum class TipoOperacion {
    PAGO_TARJETA, RETIRADA_EFECTIVO, TRANSFERENCIA, RECIBO, BIZUM, NOMINA, INTERESES, DIVIDENDOS, VALORES, COMISION, IMPUESTOS;

    /** Cómo se dice, según entre ([entra]) o salga el dinero: «Pago con tarjeta», «Transferencia recibida»… */
    fun nombre(entra: Boolean): String = when (this) {
        PAGO_TARJETA -> if (entra) "Devolución de un pago con tarjeta" else "Pago con tarjeta"
        RETIRADA_EFECTIVO -> "Retirada de efectivo"
        TRANSFERENCIA -> if (entra) "Transferencia recibida" else "Transferencia enviada"
        RECIBO -> if (entra) "Recibo devuelto" else "Recibo domiciliado"
        BIZUM -> if (entra) "Bizum recibido" else "Bizum enviado"
        NOMINA -> "Nómina"
        INTERESES -> "Intereses"
        DIVIDENDOS -> "Dividendos"
        VALORES -> if (entra) "Venta de valores" else "Compra de valores"
        COMISION -> if (entra) "Devolución de una comisión" else "Comisión del banco"
        IMPUESTOS -> if (entra) "Devolución de impuestos" else "Impuestos"
    }

    /** [nombre] para ir dentro de una frase: en minúsculas, salvo Bizum, que es una marca. */
    fun enFrase(entra: Boolean): String = nombre(entra).let { if (this == BIZUM) it else it.replaceFirstChar(Char::lowercaseChar) }
}

/**
 * Lo que se sabe de un movimiento por lo que da el banco además del texto: su tipo de comercio (el MCC, ver
 * [CategoriasPorMcc]) y su tipo de operación ([TipoOperacion]). Sirve a [Categorizador] en dos sitios de *Categorías*:
 *
 * - **Regla 3.** Una salida que el banco dice que es una compra de valores es inversión ([esDeValores]). Y una salida
 *   que el banco dice que es otra cosa (un pago con tarjeta, una retirada de efectivo…, ver [noEsInversion]) no es la
 *   ejecución de un plan ni, en una cuenta solo para invertir, dinero que va a la cartera.
 * - **Paso 5**, detrás de las palabras clave: la categoría del tipo de comercio y, si no tiene, la de la operación
 *   ([categoria]).
 *
 * Lo reconoce por los códigos ISO 20022 que algunos bancos ponen en el código (`CCRD`, `POSD`, `CWDL`, `SECU`, `INTR`…,
 * en cualquier campo y también juntos, `PMNT-CCRD-CWDL`) y, si no los hay, por las palabras de su descripción, en
 * español, inglés y alemán (Trade Republic es un banco alemán). Lo que no reconoce no cambia nada.
 */
object SegunElBanco {

    /** El tipo de operación de un código del banco, o null si no se reconoce. */
    fun operacion(codigo: CodigoBanco?): TipoOperacion? {
        if (codigo == null) return null
        porCodigos(codigo.partes.toSet())?.let { return it }
        val descripcion = codigo.descripcion?.let(Texto::normalizar)?.takeIf { it.isNotEmpty() } ?: return null
        return POR_TEXTO.firstOrNull { (_, palabras) -> palabras.any { Texto.contiene(descripcion, it, completa = true) } }?.first
    }

    /**
     * El tipo de operación de [m]: el de su código y, si no lo tiene, el de su tipo de comercio (un MCC es siempre de
     * una tarjeta: un pago o, en un cajero, una retirada de efectivo). null si el banco no dice nada que se entienda.
     */
    fun operacion(m: Movimiento): TipoOperacion? =
        operacion(codigo(m)) ?: CategoriasPorMcc.tipo(m.mcc)?.let {
            if (it.categoria == Categoria.EFECTIVO) TipoOperacion.RETIRADA_EFECTIVO else TipoOperacion.PAGO_TARJETA
        }

    /**
     * Lo que es la operación dicho para una persona: el nombre del tipo de operación o, si no se reconoce, la descripción
     * que da el banco (en mayúsculas sostenidas se pasa a frase: «REINTEGRO CAJERO» es «Reintegro cajero»). null si no
     * hay ninguna de las dos: un código suelto que no se entiende no se enseña.
     */
    fun nombreOperacion(m: Movimiento): String? {
        val entra = m.importe.centimos > 0
        operacion(m)?.let { return it.nombre(entra) }
        val descripcion = codigo(m)?.descripcion ?: return null
        val letras = descripcion.filter { it.isLetter() }
        return if (letras.isNotEmpty() && letras.all { it.isUpperCase() }) {
            descripcion.lowercase().replaceFirstChar(Char::uppercaseChar)
        } else {
            descripcion
        }
    }

    /**
     * Un concepto para un movimiento que llega sin él (Trade Republic): «Pago con tarjeta · Gasolineras», «Retirada de
     * efectivo», «Compra de valores». El tipo de comercio no se repite si no dice más que la categoría que ya tiene el
     * movimiento («Pago con tarjeta», en restaurantes) o que la operación (un cajero). null si el banco no dice nada que
     * se entienda.
     */
    fun concepto(m: Movimiento): String? {
        val operacion = nombreOperacion(m)
        val comercio = tipoDeComercio(m)?.descripcion
            ?.takeIf { operacion(m) != TipoOperacion.RETIRADA_EFECTIVO }
            ?.takeIf { d -> m.categoria == null || singular(d) != singular(m.categoria.nombre) }
            ?.replaceFirstChar(Char::uppercaseChar)
        return listOfNotNull(operacion, comercio).joinToString(" · ").takeIf { it.isNotEmpty() }
    }

    private fun singular(texto: String) = Texto.normalizar(texto).removeSuffix("s")

    /** El código del banco de [m], leído de lo que se guardó. */
    fun codigo(m: Movimiento): CodigoBanco? = CodigoBanco.deTexto(m.codigoBanco)

    /** El tipo de comercio de [m], si lo trae y la tabla lo conoce. */
    fun tipoDeComercio(m: Movimiento): TipoDeComercio? = CategoriasPorMcc.tipo(m.mcc)

    /**
     * Paso 5 de *Categorías*: la categoría que dan los datos del banco. Primero la de su tipo de comercio; si no tiene,
     * la de su operación ([categoria] de la operación). null si no dan ninguna.
     */
    fun categoria(m: Movimiento): Categoria? =
        CategoriasPorMcc.categoria(m.mcc) ?: categoria(operacion(codigo(m)), entra = m.importe.centimos > 0)

    /**
     * La categoría de una operación, solo cuando no hay duda: una retirada de efectivo es efectivo y un Bizum, Bizum;
     * los intereses, los dividendos y la nómina, si entran; los impuestos, si salen, van a impuestos y tasas, y las
     * comisiones del banco y los intereses que se pagan (de un descubierto o un préstamo), a comisiones del banco. Las
     * demás (un pago con tarjeta, un recibo, una transferencia…) no dicen de qué es el gasto.
     */
    fun categoria(operacion: TipoOperacion?, entra: Boolean): Categoria? = when (operacion) {
        TipoOperacion.RETIRADA_EFECTIVO -> Categoria.EFECTIVO
        TipoOperacion.BIZUM -> Categoria.BIZUM
        TipoOperacion.INTERESES -> if (entra) Categoria.INTERESES else Categoria.COMISIONES
        TipoOperacion.DIVIDENDOS -> Categoria.INTERESES.takeIf { entra }
        TipoOperacion.NOMINA -> Categoria.NOMINA.takeIf { entra }
        TipoOperacion.IMPUESTOS -> Categoria.IMPUESTOS.takeIf { !entra }
        TipoOperacion.COMISION -> Categoria.COMISIONES.takeIf { !entra }
        else -> null
    }

    /** Si el banco dice que es una compra o venta de valores. Una salida así es inversión (regla 3). */
    fun esDeValores(m: Movimiento): Boolean = operacion(codigo(m)) == TipoOperacion.VALORES

    /**
     * Si el banco dice que [m] es otra cosa que una inversión: un pago con tarjeta, una retirada de efectivo, una
     * comisión, o algo con categoría propia por su tipo de comercio o su operación. Entonces no es la ejecución de un
     * plan aunque tenga su importe y su día, ni, en una cuenta solo para invertir, dinero que pasa a la cartera.
     *
     * Un tipo de comercio que no da categoría (un banco, un cambio de divisa, un bróker) no cuenta, ni una transferencia
     * o un recibo, que es como podría llegar el dinero de un plan: si un banco pusiera lo mismo a todo, no se perdería
     * ninguna ejecución.
     */
    fun noEsInversion(m: Movimiento): Boolean {
        val operacion = operacion(codigo(m))
        if (operacion == TipoOperacion.VALORES) return false
        return operacion in NO_SON_INVERSION || categoria(m) != null
    }

    /** Lo que nunca es dinero que va a la cartera. */
    private val NO_SON_INVERSION = setOf(TipoOperacion.PAGO_TARJETA, TipoOperacion.RETIRADA_EFECTIVO, TipoOperacion.COMISION)

    /** Los códigos ISO 20022, en este orden: una comisión o un impuesto por algo siguen siendo una comisión o un impuesto. */
    private fun porCodigos(partes: Set<String>): TipoOperacion? = when {
        partes.any { it in COMISIONES } -> TipoOperacion.COMISION
        "TAXE" in partes -> TipoOperacion.IMPUESTOS
        partes.any { it in EFECTIVO } -> TipoOperacion.RETIRADA_EFECTIVO
        "INTR" in partes -> TipoOperacion.INTERESES
        partes.any { it in DIVIDENDOS } -> TipoOperacion.DIVIDENDOS
        "SECU" in partes || ("SETT" in partes && partes.any { it in OPERACIONES_DE_VALORES }) -> TipoOperacion.VALORES
        "SALA" in partes -> TipoOperacion.NOMINA
        partes.any { it in TARJETA } -> TipoOperacion.PAGO_TARJETA
        partes.any { it in RECIBOS } -> TipoOperacion.RECIBO
        partes.any { it in TRANSFERENCIAS } -> TipoOperacion.TRANSFERENCIA
        else -> null
    }

    /** Cargos, comisiones y honorarios. */
    private val COMISIONES = setOf("CHRG", "COMM", "FEES")

    /** Retirada de efectivo, también en el extranjero. */
    private val EFECTIVO = setOf("CWDL", "XBCW")

    /** Dividendo en efectivo y con opción. */
    private val DIVIDENDOS = setOf("DVCA", "DVOP")

    /** Con la familia `SETT` (compensación y liquidación de valores): compraventa, suscripción, reembolso y traspaso de fondos. */
    private val OPERACIONES_DE_VALORES = setOf("TRAD", "SUBS", "REDM", "SWIC")

    /** Operaciones con tarjeta del cliente o del comercio, en un comercio, con tarjeta de crédito o con chip. */
    private val TARJETA = setOf("CCRD", "MCRD", "POSD", "POSC", "SMRT")

    /** Adeudos directos: emitidos, recibidos, SEPA básicos y de empresa, de una vez y sus devoluciones. */
    private val RECIBOS = setOf("IDDT", "RDDT", "ESDD", "BBDD", "PMDD", "OODD", "UPDD", "PRDD")

    /** Transferencias emitidas y recibidas, inmediatas, SEPA, nacionales, internacionales y periódicas. */
    private val TRANSFERENCIAS = setOf("ICDT", "RCDT", "IRCT", "RRCT", "ESCT", "DMCT", "XBCT", "STDO", "SDVA")

    /** Palabras de la descripción, como palabra entera y sin tildes, en el mismo orden que [porCodigos]. */
    private val POR_TEXTO: List<Pair<TipoOperacion, List<String>>> = listOf(
        TipoOperacion.COMISION to listOf("comision", "comisiones", "fee", "fees", "gebuhr", "gebuhren", "entgelt"),
        TipoOperacion.IMPUESTOS to listOf(
            "impuesto", "impuestos", "tax", "taxes", "steuer", "steuern", "kapitalertragsteuer", "quellensteuer",
        ),
        TipoOperacion.RETIRADA_EFECTIVO to listOf(
            "retirada de efectivo", "retirada efectivo", "reintegro", "reintegros", "cajero", "cajeros", "disposicion de efectivo",
            "cash withdrawal", "atm", "bargeld", "bargeldabhebung", "bargeldauszahlung", "geldautomat",
        ),
        TipoOperacion.INTERESES to listOf("interes", "intereses", "interest", "zins", "zinsen", "zinszahlung", "habenzinsen"),
        TipoOperacion.DIVIDENDOS to listOf("dividendo", "dividendos", "dividend", "dividends", "dividende", "ausschuttung"),
        TipoOperacion.VALORES to listOf(
            "valores", "securities", "wertpapier", "wertpapiere", "wertpapierkauf", "wertpapierverkauf", "sparplan",
            "savings plan", "plan de inversion",
        ),
        TipoOperacion.NOMINA to listOf("nomina", "nominas", "salario", "payroll", "salary", "gehalt", "lohn"),
        TipoOperacion.BIZUM to listOf("bizum"),
        TipoOperacion.PAGO_TARJETA to listOf(
            "tarjeta", "tarjetas", "card", "karte", "kartenzahlung", "kartentransaktion", "kartenumsatz", "tpv", "pos",
        ),
        TipoOperacion.RECIBO to listOf("recibo", "recibos", "adeudo", "adeudos", "domiciliacion", "direct debit", "lastschrift"),
        TipoOperacion.TRANSFERENCIA to listOf("transferencia", "transferencias", "transfer", "uberweisung", "traspaso", "traspasos"),
    )
}
