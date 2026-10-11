package es.carteraconjunta.core.banco

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * Cuerpos JSON de la API de Enable Banking, con los nombres de la referencia
 * (https://enablebanking.com/docs/api/reference/). Solo los campos que usa la app; el resto se ignora.
 */

/** Importe con su moneda; `amount` es texto con punto decimal. */
@Serializable
data class ImporteJson(val currency: String? = null, val amount: String)

@Serializable
internal data class AspspJson(
    val name: String,
    val country: String,
    @SerialName("maximum_consent_validity") val maximumConsentValidity: Long? = null,
    @SerialName("required_psu_headers") val requiredPsuHeaders: List<String> = emptyList(),
    @SerialName("psu_types") val psuTypes: List<String> = emptyList(),
    val beta: Boolean = false,
    val bic: String? = null,
)

@Serializable
internal data class AspspsJson(val aspsps: List<AspspJson>)

@Serializable
internal data class BancoRefJson(val name: String, val country: String)

@Serializable
internal data class AccesoJson(
    @SerialName("valid_until") val validUntil: String,
    val balances: Boolean? = null,
    val transactions: Boolean? = null,
)

@Serializable
internal data class InicioAutorizacionJson(
    val access: AccesoJson,
    val aspsp: BancoRefJson,
    val state: String,
    @SerialName("redirect_url") val redirectUrl: String,
    @SerialName("psu_type") val psuType: String,
    val language: String? = null,
)

@Serializable
internal data class RespuestaAutorizacionJson(
    val url: String,
    @SerialName("authorization_id") val authorizationId: String? = null,
)

@Serializable
internal data class CodigoJson(val code: String)

@Serializable
internal data class IdCuentaJson(val iban: String? = null)

@Serializable
internal data class CuentaJson(
    val uid: String? = null,
    @SerialName("identification_hash") val identificationHash: String,
    @SerialName("account_id") val accountId: IdCuentaJson? = null,
    val name: String? = null,
    val details: String? = null,
    val product: String? = null,
    val currency: String,
    @SerialName("cash_account_type") val cashAccountType: String? = null,
)

@Serializable
internal data class SesionJson(
    @SerialName("session_id") val sessionId: String,
    val accounts: List<CuentaJson>,
    val aspsp: BancoRefJson,
    val access: AccesoJson,
)

@Serializable
internal data class CuentaSesionJson(
    val uid: String,
    @SerialName("identification_hash") val identificationHash: String,
)

@Serializable
internal data class EstadoSesionJson(
    val status: String,
    val access: AccesoJson,
    @SerialName("accounts_data") val accountsData: List<CuentaSesionJson> = emptyList(),
)

@Serializable
internal data class SaldoJson(
    val name: String? = null,
    @SerialName("balance_amount") val balanceAmount: ImporteJson,
    @SerialName("balance_type") val balanceType: String,
    @SerialName("last_change_date_time") val lastChangeDateTime: String? = null,
    @SerialName("reference_date") val referenceDate: String? = null,
)

@Serializable
internal data class SaldosJson(val balances: List<SaldoJson>)

@Serializable
data class ParteJson(val name: String? = null)

/**
 * Movimiento tal como lo da `GET /accounts/{uid}/transactions`, antes de normalizarlo.
 *
 * [mcc] y [codigoBanco] los dan solo algunos bancos y no siempre con la misma forma: se leen tal cual llegan (texto,
 * número, objeto…) y [NormalizarMovimientos] se queda con lo que sirve. Así un valor raro no hace fallar la página.
 */
@Serializable
data class TransaccionBanco(
    @SerialName("entry_reference") val entryReference: String? = null,
    @SerialName("transaction_id") val transactionId: String? = null,
    @SerialName("transaction_amount") val importe: ImporteJson,
    @SerialName("credit_debit_indicator") val indicador: String,
    val status: String,
    @SerialName("booking_date") val fechaContable: String? = null,
    @SerialName("value_date") val fechaValor: String? = null,
    @SerialName("transaction_date") val fechaOperacion: String? = null,
    val creditor: ParteJson? = null,
    val debtor: ParteJson? = null,
    @SerialName("remittance_information") val concepto: List<String> = emptyList(),
    /** Tipo de comercio de un pago con tarjeta (MCC, ISO 18245). */
    @SerialName("merchant_category_code") val mcc: JsonElement? = null,
    /** Tipo de operación según el banco: `code`, `sub_code` y `description` (ver [CodigoBanco]). */
    @SerialName("bank_transaction_code") val codigoBanco: JsonElement? = null,
    /** Nota libre que algunos bancos dan aparte del concepto (`note`). Texto; cualquier otra forma se ignora. */
    @SerialName("note") val nota: JsonElement? = null,
    /**
     * La cuenta del acreedor (`creditor_account`: `iban` u `other.identification`). Si sale dinero, es a dónde va: se
     * enseña cuando no hay ni nombre ni concepto (ver [NormalizarMovimientos.contraparte]).
     */
    @SerialName("creditor_account") val cuentaAcreedor: JsonElement? = null,
    /** La cuenta del deudor (`debtor_account`): si entra dinero, de dónde viene. */
    @SerialName("debtor_account") val cuentaDeudor: JsonElement? = null,
)

@Serializable
internal data class TransaccionesJson(
    val transactions: List<TransaccionBanco> = emptyList(),
    @SerialName("continuation_key") val continuationKey: String? = null,
)

@Serializable
internal data class ErrorJson(
    val message: String? = null,
    val code: Int? = null,
    val error: String? = null,
)
