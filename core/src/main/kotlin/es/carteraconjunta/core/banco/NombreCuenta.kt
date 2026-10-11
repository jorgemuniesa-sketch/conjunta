package es.carteraconjunta.core.banco

/**
 * El nombre de una cuenta para enseñar. Enable Banking da la descripción de la cuenta (`details`) y su producto
 * (`product`), pero algunos bancos mandan ahí solo un código del tipo de cuenta: Trade Republic manda
 * `checking_account`. Un código así no es un nombre: en su lugar va el nombre del banco (con «ahorro» si el código dice
 * que es una cuenta de ahorro). Lo que no parece un código se deja tal cual.
 */
object NombreCuenta {

    private val CODIGOS_AHORRO = setOf("savings_account", "saving_account", "savings", "svgs")
    private val CODIGOS_CORRIENTE = setOf(
        "checking_account", "current_account", "cash_account", "checking", "current", "cacc", "card", "cash",
        "transaction_account", "payment_account", "tran",
    )

    /** Palabras en minúscula unidas con guion bajo: `checking_account`, `investment_cash_account`… */
    private val CODIGO = Regex("^[a-z]+(_[a-z]+)+$")

    /** Si [texto] es un código del tipo de cuenta y no un nombre. */
    fun esCodigo(texto: String): Boolean {
        val t = texto.trim()
        val minusculas = t.lowercase()
        return minusculas in CODIGOS_AHORRO || minusculas in CODIGOS_CORRIENTE || CODIGO.matches(t)
    }

    /** [nombre] si es un nombre de verdad; si está vacío o es un código, el de [banco]. */
    fun legible(nombre: String?, banco: String): String {
        val n = nombre?.trim().orEmpty()
        if (n.isEmpty()) return banco
        if (!esCodigo(n)) return n
        return if (n.lowercase() in CODIGOS_AHORRO || n.lowercase().contains("saving")) "$banco (ahorro)" else banco
    }

    /** El primero de [candidatos] que es un nombre de verdad; si ninguno, el de [banco]. */
    fun elegir(banco: String, vararg candidatos: String?): String =
        candidatos.firstOrNull { !it.isNullOrBlank() && !esCodigo(it) }?.trim()
            ?: legible(candidatos.firstOrNull { !it.isNullOrBlank() }, banco)
}
