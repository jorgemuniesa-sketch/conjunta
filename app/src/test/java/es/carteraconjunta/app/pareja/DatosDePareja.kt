package es.carteraconjunta.app.pareja

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.Persona
import java.time.LocalDate

/**
 * Datos inventados para las pruebas del módulo de pareja, escritos en las tablas tal cual: una cuenta de casa
 * (conjunta), la cuenta de Ana y lo que entra y sale de ellas.
 */
internal object DatosDePareja {

    const val CASA = "casa"
    const val DE_ANA = "de-ana"

    fun nombres(app: AppConjunta) = app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")

    fun cuenta(app: AppConjunta, id: String, titular: String) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, 'EUR', ?, " +
                "'p1', NULL, 150000, NULL, NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', 0)",
            arrayOf<Any?>(id, titular, "hash-$id"),
        )
    }

    fun movimiento(
        app: AppConjunta,
        cuenta: String,
        id: String,
        fecha: LocalDate,
        centimos: Long,
        texto: String,
        categoria: String? = if (centimos > 0) "otros_ingresos" else "otros_gastos",
        par: String? = null,
        contraparte: String? = null,
    ) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, ?, 'banco', ?, ?, ?, 1, 'movil-a', 0)",
            arrayOf<Any?>(cuenta, id, fecha.toString(), centimos, texto, contraparte, categoria, if (par != null) "traspaso" else "auto", par),
        )
    }

    /** Las dos patas de un traspaso emparejado de la cuenta de Ana a la de casa. */
    fun traspasoDeAna(app: AppConjunta, id: String, fecha: LocalDate, centimos: Long) {
        movimiento(app, DE_ANA, "$id-sale", fecha, -centimos, "TRASPASO A CUENTA DE CASA", "traspaso", par = "par-$id")
        movimiento(app, CASA, "$id-entra", fecha, centimos, "TRASPASO A CUENTA DE CASA", "traspaso", par = "par-$id")
    }

    /**
     * Lo de un mes cualquiera, con fecha de hoy: Ana traspasa 850 € desde su cuenta, Luis manda 800 € desde un banco
     * que la app no ve, entra una transferencia de 300 € que no dice de quién es, unos intereses y un gasto.
     */
    fun mesEnCurso(app: AppConjunta, hoy: LocalDate = AppConjunta.hoyMadridFecha()) {
        cuenta(app, CASA, "conjunta")
        cuenta(app, DE_ANA, "p1")
        traspasoDeAna(app, "t1", hoy, 85_000)
        movimiento(app, CASA, "luis", hoy, 80_000, "TRANSFERENCIA DE LUIS GASTOS DE CASA")
        movimiento(app, CASA, "nadie", hoy, 30_000, "TRANSFERENCIA RECIBIDA")
        movimiento(app, CASA, "interes", hoy, 200, "LIQUIDACION INTERESES", "intereses")
        movimiento(app, CASA, "super", hoy, -1_250, "SUPER INVENTADO", "supermercado")
    }
}
