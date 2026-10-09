package es.carteraconjunta.app.datos.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/*
 * Tablas de Room (ver *Tablas* en docs/PLAN.md). Tipos simples a propósito: importes en céntimos (Long),
 * participaciones y precios como texto decimal (BigDecimal), fechas `YYYY-MM-DD` y marcas de tiempo en ms.
 *
 * Las tablas que viajan entre móviles llevan `actualizado_en` (ms), `origen` (id del móvil que hizo el
 * último cambio) y `borrado` (marca en vez de borrar la fila), para la unión de la fase 7.
 */

@Entity(tableName = "people", primaryKeys = ["id"])
data class PersonaE(
    val id: String,
    val name: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

@Entity(tableName = "funds", primaryKeys = ["isin"])
data class FondoE(
    val isin: String,
    val ticker: String,
    val name: String,
    @ColumnInfo(name = "index_key") val indexKey: String,
    /** Tanto por ciento como texto decimal, o null. */
    val ter: String?,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

@Entity(tableName = "prices", primaryKeys = ["isin", "date"])
data class PrecioE(
    val isin: String,
    val date: String,
    val price: String,
    val source: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

@Entity(tableName = "plans", primaryKeys = ["id"], indices = [Index("person")])
data class PlanE(
    val id: String,
    val person: String,
    /** null en un plan detectado al que aún no se le ha elegido ETF. */
    val isin: String?,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    val weekday: Int,
    val start: String,
    val end: String?,
    val source: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

/**
 * La clave lleva a la persona además del movimiento: el identificador de un movimiento solo es único dentro de su
 * cuenta, y dos personas que invierten lo mismo el mismo día en Trade Republic (que no da concepto) tienen movimientos
 * con el mismo identificador. Con la clave anterior, la compra de una pisaba a la de la otra.
 */
@Entity(tableName = "purchases", primaryKeys = ["person", "movement_id"], indices = [Index("person"), Index("isin")])
data class CompraE(
    @ColumnInfo(name = "movement_id") val movementId: String,
    val person: String,
    val isin: String?,
    @ColumnInfo(name = "plan_id") val planId: String?,
    val date: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    val price: String?,
    @ColumnInfo(name = "price_date") val priceDate: String?,
    val shares: String?,
    @ColumnInfo(name = "assigned_by") val assignedBy: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

@Entity(tableName = "tr_trades", primaryKeys = ["transaction_id"], indices = [Index("person"), Index("import_id")])
data class FilaTrE(
    @ColumnInfo(name = "transaction_id") val transactionId: String,
    val person: String,
    val date: String,
    val category: String,
    val type: String,
    val isin: String?,
    val shares: String?,
    val price: String?,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    @ColumnInfo(name = "fee_cents") val feeCents: Long,
    @ColumnInfo(name = "tax_cents") val taxCents: Long,
    val description: String?,
    @ColumnInfo(name = "import_id") val importId: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

@Entity(tableName = "imports", primaryKeys = ["id"])
data class ImportacionE(
    val id: String,
    val person: String,
    val filename: String,
    val rows: Int,
    @ColumnInfo(name = "first_date") val firstDate: String?,
    @ColumnInfo(name = "last_date") val lastDate: String?,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

@Entity(tableName = "holdings", primaryKeys = ["person", "isin"])
data class ParticipacionesE(
    val person: String,
    val isin: String,
    val shares: String,
    @ColumnInfo(name = "avg_price") val avgPrice: String,
    @ColumnInfo(name = "as_of") val asOf: String,
    val source: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

/**
 * La fila lleva dos cosas que cambian por separado: lo que viene del banco (saldo, estado, última lectura), con
 * `actualizado_en` y `origen`, y lo que elige una persona (`alias`, `owner` e `invest_only`), con su propia hora y su
 * propio móvil en `ajustes_en` y `ajustes_origen`. Así la unión entre móviles toma cada parte de quien la cambió más tarde: una lectura
 * del banco no devuelve un alias anterior, ni un cambio de alias un saldo anterior. Con `ajustes_en` a 0 nadie ha
 * cambiado el alias ni el titular aparte y siguen al resto de la fila.
 */
@Entity(
    tableName = "accounts",
    primaryKeys = ["id"],
    indices = [Index(value = ["identification_hash"], unique = true)],
)
data class CuentaE(
    val id: String,
    val bank: String,
    val country: String,
    val name: String,
    @ColumnInfo(name = "iban_last4") val ibanLast4: String?,
    val currency: String,
    val owner: String,
    @ColumnInfo(name = "connected_by") val connectedBy: String,
    val alias: String?,
    @ColumnInfo(name = "balance_cents") val balanceCents: Long?,
    @ColumnInfo(name = "balance_date") val balanceDate: String?,
    @ColumnInfo(name = "consent_until") val consentUntil: Long?,
    val status: String,
    @ColumnInfo(name = "last_sync") val lastSync: Long?,
    @ColumnInfo(name = "identification_hash") val identificationHash: String,
    /** Cabeceras PSU que exige el banco para lecturas con el usuario delante (JSON, de `GET /aspsps`). */
    @ColumnInfo(name = "psu_headers") val psuHeaders: String?,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
    /** Hora (ms) del último cambio de `alias` o de `owner` hecho por una persona; 0 si nadie los ha cambiado. */
    @ColumnInfo(name = "ajustes_en", defaultValue = "0") val ajustesEn: Long = 0,
    /** Móvil que hizo ese cambio; vacío si nadie los ha cambiado. */
    @ColumnInfo(name = "ajustes_origen", defaultValue = "''") val ajustesOrigen: String = "",
    /**
     * Si alguien ha dicho que la cuenta es solo para invertir (1) o que también se paga con ella (0). Sin valor,
     * nadie lo ha dicho y no lo es (ver `Cuenta.paraInvertir` en core). Es un ajuste más: lleva
     * la hora y el móvil de `ajustes_en` y `ajustes_origen`.
     */
    @ColumnInfo(name = "invest_only") val investOnly: Boolean? = null,
)

@Entity(
    tableName = "movements",
    primaryKeys = ["account_id", "id"],
    indices = [Index("date"), Index("pair_id")],
)
data class MovimientoE(
    @ColumnInfo(name = "account_id") val accountId: String,
    val id: String,
    val date: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    val description: String,
    val counterparty: String?,
    val source: String,
    val category: String?,
    @ColumnInfo(name = "category_source") val categorySource: String?,
    @ColumnInfo(name = "pair_id") val pairId: String?,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
    /**
     * Desde la versión 7: el tipo de operación según el banco (`bank_transaction_code` de Enable Banking), si lo da,
     * como `código/subcódigo: descripción`. Lo escribe la lectura del banco y no forma parte del identificador.
     */
    @ColumnInfo(name = "bank_code") val bankCode: String? = null,
    /**
     * Desde la versión 7: el tipo de comercio de un pago con tarjeta (MCC de cuatro cifras, ISO 18245), si lo da el
     * banco. Lo escribe la lectura del banco y no forma parte del identificador.
     */
    val mcc: String? = null,
)

/** Planes detectados que alguien descartó, para no volver a proponerlos (mismo id determinista). */
@Entity(tableName = "plan_rejections", primaryKeys = ["id"])
data class PlanDescartadoE(
    val id: String,
    val person: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

@Entity(tableName = "category_rules", primaryKeys = ["id"])
data class ReglaE(
    val id: String,
    val keyword: String,
    val category: String,
    val priority: Int,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

/**
 * Foto diaria del patrimonio. La hace cada móvil con sus datos y viaja al otro, para que los dos enseñen la misma
 * evolución aunque uno se instalara después: de cada día se queda la que se hizo más tarde. Las fotos de antes de la
 * versión 5 no tienen origen; el móvil las sella como suyas la primera vez que hace una foto.
 */
@Entity(tableName = "snapshots", primaryKeys = ["date"])
data class FotoE(
    val date: String,
    @ColumnInfo(name = "portfolio_value_cents") val portfolioValueCents: Long,
    @ColumnInfo(name = "invested_cents") val investedCents: Long,
    @ColumnInfo(name = "p1_value_cents") val p1ValueCents: Long,
    @ColumnInfo(name = "p2_value_cents") val p2ValueCents: Long,
    @ColumnInfo(name = "cash_cents") val cashCents: Long,
    val estimated: Boolean,
    @ColumnInfo(name = "actualizado_en", defaultValue = "0") val actualizadoEn: Long = 0,
    @ColumnInfo(defaultValue = "''") val origen: String = "",
    @ColumnInfo(defaultValue = "0") val borrado: Boolean = false,
) {
    /** Las mismas cifras del mismo día, las hiciera quien las hiciera y cuando fuera. */
    fun mismasCifras(otra: FotoE): Boolean =
        copy(actualizadoEn = 0, origen = "", borrado = false) == otra.copy(actualizadoEn = 0, origen = "", borrado = false)
}

/** Registro de cada tarea automática de este móvil; no viaja. */
@Entity(tableName = "sync_runs")
data class EjecucionE(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    val ok: Boolean,
    val note: String?,
)

/**
 * Presupuesto mensual de una categoría en una vista (`p1`, `p2`, `conjunta` o `total`). `category` es el id de una
 * [es.carteraconjunta.core.modelo.Categoria] o `todos` para el gasto total del mes. Vale desde el mes `desde`
 * (`YYYY-MM`) hasta el siguiente presupuesto de la misma vista y categoría. Viaja entre móviles.
 */
@Entity(tableName = "budgets", primaryKeys = ["id"])
data class PresupuestoE(
    val id: String,
    val scope: String,
    val category: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    val desde: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

/**
 * Objetivo de ahorro (ver *Objetivos* en docs/PLAN.md). `scope` es de quién es (`p1`, `p2`, `conjunta` o `total`) y
 * `counts` lo que cuenta para su progreso: `todo` (el patrimonio de esa vista), `cuentas`, `cartera` o `cuenta` (la de
 * `account_id`). `deadline` es la fecha límite (`YYYY-MM-DD`) o null, e `icon` uno de una lista corta. El `id` es
 * aleatorio: dos objetivos creados a la vez en los dos móviles no chocan. Viaja entre móviles.
 */
@Entity(tableName = "goals", primaryKeys = ["id"])
data class ObjetivoE(
    val id: String,
    val name: String,
    @ColumnInfo(name = "target_cents") val targetCents: Long,
    val deadline: String?,
    val scope: String,
    val counts: String,
    @ColumnInfo(name = "account_id") val accountId: String?,
    val icon: String,
    /** Hora (ms) en que se creó: da el orden de la lista y no cambia al editarlo. */
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

/**
 * Un ajuste de la pareja sobre la cuenta conjunta (ver *Cuenta conjunta de la pareja* en docs/PLAN.md): lo acordado y
 * lo marcado a mano, que tiene que verse igual en los dos móviles. El `id` dice qué es y `value` su valor:
 * `reparto` (el porcentaje de la persona 1), `palabra:<palabra>` (de quién es: `p1` o `p2`) y
 * `asignacion:<cuenta y movimiento>` (de quién es esa entrada, o que no es una aportación). Quitar es marcar. Viaja
 * entre móviles: de cada ajuste gana el último cambio.
 */
@Entity(tableName = "pair_settings", primaryKeys = ["id"])
data class AjusteParejaE(
    val id: String,
    val value: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

/**
 * Cuadre con Trade Republic (ver *Cuadrar con Trade Republic* en docs/PLAN.md): las participaciones que una persona
 * tiene de verdad en un ETF un día, copiadas del bróker, y si se apuntó, su precio medio de compra. Hay una fila por
 * persona, ETF y día; repetir el cuadre del mismo día lo sustituye. Viaja entre móviles.
 */
@Entity(tableName = "share_checks", primaryKeys = ["person", "isin", "date"])
data class CuadreE(
    val person: String,
    val isin: String,
    val date: String,
    val shares: String,
    @ColumnInfo(name = "avg_price") val avgPrice: String?,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

/**
 * Nota y etiquetas que alguien pone a un movimiento (ver *Notas y etiquetas* en docs/PLAN.md). Van aparte de
 * `movements` para que una lectura del banco, que reescribe la fila del movimiento, no pise lo escrito a mano en el
 * otro móvil. `note` es el texto libre (vacío si no hay) y `tags` las etiquetas, una por línea, tal como se
 * escribieron. Quitar la nota y todas las etiquetas es marcar `borrado`. Viaja entre móviles.
 */
@Entity(tableName = "movement_notes", primaryKeys = ["account_id", "movement_id"])
data class NotaMovimientoE(
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "movement_id") val movementId: String,
    val note: String,
    val tags: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

/**
 * Cuentas claras de la pareja (ver *Cuentas claras* en docs/PLAN.md): lo que uno pagó y es de los dos, y lo que se
 * pagan entre ellos para saldar. `kind` es `gasto` o `pago`. Si sale de un movimiento, `account_id` y `movement_id` lo
 * dicen y el `id` se calcula con ellos, para que marcarlo en los dos móviles dé la misma fila; si no (efectivo, un
 * Bizum desde una cuenta que no está en la app), van a null y el `id` es aleatorio. `payer` es quién pagó (`p1` o
 * `p2`), `amount_cents` el importe en positivo y `p1_share` la parte de la persona 1, en tanto por ciento (de 0 a
 * 100). `created_at` da el orden de la lista. Viaja entre móviles.
 */
@Entity(tableName = "couple_ledger", primaryKeys = ["id"], indices = [Index("account_id", "movement_id")])
data class CuentaClaraE(
    val id: String,
    val kind: String,
    @ColumnInfo(name = "account_id") val accountId: String?,
    @ColumnInfo(name = "movement_id") val movementId: String?,
    val date: String,
    @ColumnInfo(name = "amount_cents") val amountCents: Long,
    val payer: String,
    @ColumnInfo(name = "p1_share") val p1Share: Int,
    val note: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)

/**
 * Ajustes que tienen que ser iguales en los dos móviles y no tienen tabla propia (ver `AjustesCompartidos`). El `id`
 * empieza por el módulo que lo escribe (`buzon.url`, `recibos.oculto:<clave>`…) y `value` es su valor en texto. Quitar
 * un ajuste es marcar `borrado`. Viaja entre móviles: de cada ajuste gana el último cambio.
 */
@Entity(tableName = "shared_settings", primaryKeys = ["id"])
data class AjusteCompartidoE(
    val id: String,
    val value: String,
    @ColumnInfo(name = "actualizado_en") val actualizadoEn: Long,
    val origen: String,
    val borrado: Boolean = false,
)
