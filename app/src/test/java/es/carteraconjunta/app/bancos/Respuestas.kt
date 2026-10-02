package es.carteraconjunta.app.bancos

/** Respuestas de Enable Banking para las pruebas, con el formato de la referencia. Todos los datos son inventados. */
internal object Respuestas {
    const val HASH_IBERCAJA = "hash-inventado-cuenta-conjunta"
    const val HASH_TR = "hash-inventado-trade-republic"
    const val SESION_ID = "5e55e55e-0000-4000-8000-5e55e55e0001"
    const val UID_IBERCAJA = "acc0000a-0000-4000-8000-00000000000a"

    val ASPSPS_ES = """
        {"aspsps": [
          {"name": "Banco Inventado", "country": "ES", "maximum_consent_validity": 7776000, "beta": true},
          {"name": "Ibercaja", "country": "ES", "maximum_consent_validity": 15552000, "beta": false,
           "required_psu_headers": ["Psu-Ip-Address", "Psu-User-Agent"]}
        ]}
    """.trimIndent()

    val ASPSPS_DE = """
        {"aspsps": [{"name": "Trade Republic", "country": "DE", "maximum_consent_validity": 7776000, "beta": false}]}
    """.trimIndent()

    val AUTH = """{"url": "https://example.invalid/ais/start?sessionid=inventada", "authorization_id": "a-1"}"""

    /** Una cuenta con acceso y otra que el banco devuelve sin `uid`. */
    val SESION_IBERCAJA = sesion(
        SESION_ID,
        "Ibercaja",
        "ES",
        """
        {"uid": "$UID_IBERCAJA", "identification_hash": "$HASH_IBERCAJA",
         "account_id": {"iban": "ES00 9999 0000 1100 0000 4321"}, "name": "Titular Inventado",
         "details": "Cuenta de prueba", "currency": "EUR"},
        {"identification_hash": "hash-inventado-cuenta-bloqueada", "currency": "EUR"}
        """,
    )

    /** La misma cuenta al reconectar: otra sesión y otro `uid`, el mismo hash. */
    val SESION_IBERCAJA_RECONECTADA = sesion(
        "5e55e55e-0000-4000-8000-5e55e55e0002",
        "Ibercaja",
        "ES",
        """
        {"uid": "acc0000b-0000-4000-8000-00000000000b", "identification_hash": "$HASH_IBERCAJA",
         "account_id": {"iban": "ES00 9999 0000 1100 0000 4321"}, "details": "Cuenta de prueba", "currency": "EUR"}
        """,
    )

    /** Dos cuentas legibles, para probar el máximo de peticiones. */
    val SESION_DOS_CUENTAS = sesion(
        "5e55e55e-0000-4000-8000-5e55e55e0003",
        "Ibercaja",
        "ES",
        """
        {"uid": "uid-uno", "identification_hash": "hash-inventado-uno", "details": "Uno", "currency": "EUR"},
        {"uid": "uid-dos", "identification_hash": "hash-inventado-dos", "details": "Dos", "currency": "EUR"}
        """,
    )

    val SESION_TR = sesion(
        "5e55e55e-0000-4000-8000-5e55e55e0004",
        "Trade Republic",
        "DE",
        """{"uid": "uid-tr", "identification_hash": "$HASH_TR", "product": "Cuenta de efectivo", "currency": "EUR"}""",
    )

    val SALDOS = """
        {"balances": [
          {"balance_amount": {"currency": "EUR", "amount": "3500.00"}, "balance_type": "ITAV", "reference_date": "2026-10-02"},
          {"balance_amount": {"currency": "EUR", "amount": "1234.565"}, "balance_type": "ITBD", "last_change_date_time": "2026-10-01T23:30:00Z"}
        ]}
    """.trimIndent()

    private val ER_0001 = """
        {"entry_reference": "ER-0001", "transaction_amount": {"currency": "EUR", "amount": "45.67"},
         "credit_debit_indicator": "DBIT", "status": "BOOK", "booking_date": "2026-09-28",
         "creditor": {"name": "SUPERMERCADO INVENTADO SL"}, "remittance_information": ["COMPRA TARJETA SUPERMERCADO"]}
    """

    /** ER-0001 corregido por el banco: otro importe y otro concepto. */
    private val ER_0001_CORREGIDO = """
        {"entry_reference": "ER-0001", "transaction_amount": {"currency": "EUR", "amount": "45.70"},
         "credit_debit_indicator": "DBIT", "status": "BOOK", "booking_date": "2026-09-28",
         "creditor": {"name": "SUPERMERCADO INVENTADO SL"}, "remittance_information": ["COMPRA TARJETA SUPER CORREGIDA"]}
    """

    /** Una nómina, un movimiento pendiente y dos cafés iguales, todos sin `entry_reference`. */
    private val RESTO_P1 = """
        {"transaction_amount": {"currency": "EUR", "amount": "2000.00"}, "credit_debit_indicator": "CRDT",
         "status": "BOOK", "booking_date": "2026-09-30", "debtor": {"name": "EMPRESA FICTICIA SA"},
         "remittance_information": ["NOMINA SEPTIEMBRE"]},
        {"entry_reference": "ER-PENDIENTE", "transaction_amount": {"currency": "EUR", "amount": "9.99"},
         "credit_debit_indicator": "DBIT", "status": "PDNG", "transaction_date": "2026-10-01"},
        {"transaction_amount": {"currency": "EUR", "amount": "1.50"}, "credit_debit_indicator": "DBIT",
         "status": "BOOK", "booking_date": "2026-09-29", "creditor": {"name": "CAFETERIA DE PRUEBA"},
         "remittance_information": ["CAFE"]},
        {"transaction_amount": {"currency": "EUR", "amount": "1.50"}, "credit_debit_indicator": "DBIT",
         "status": "BOOK", "booking_date": "2026-09-29", "creditor": {"name": "CAFETERIA DE PRUEBA"},
         "remittance_information": ["CAFE"]}
    """

    /** Primera página: un movimiento con `entry_reference`, una nómina, uno pendiente y dos cafés iguales. */
    val MOVIMIENTOS_P1 = movimientos("$ER_0001, $RESTO_P1", continuacion = "clave-pagina-2")

    /** Página vacía que aún trae clave: hay que seguir. */
    val MOVIMIENTOS_P2 = movimientos("", continuacion = "clave-pagina-3")

    val MOVIMIENTOS_P3 = movimientos(
        """
        {"transaction_id": "TX-SOLO-ID", "transaction_amount": {"currency": "EUR", "amount": "12.30"},
         "credit_debit_indicator": "DBIT", "status": "BOOK", "value_date": "2026-09-25"},
        {"transaction_amount": {"currency": "EUR", "amount": "50"}, "credit_debit_indicator": "CRDT",
         "status": "BOOK", "transaction_date": "2026-09-24"}
        """,
    )

    /** La primera página con ER-0001 corregido. Va seguida de las otras dos, como cualquier lectura de la ventana. */
    val MOVIMIENTOS_P1_CORREGIDO = movimientos("$ER_0001_CORREGIDO, $RESTO_P1", continuacion = "clave-pagina-2")

    /**
     * La primera página con una compra más, sin `entry_reference`, contabilizada en la [fecha] que diga el banco:
     * si el banco la corrige, el movimiento vuelve con otro identificador.
     */
    fun movimientosConFerreteria(fecha: String) = movimientos(
        """
        $ER_0001, $RESTO_P1,
        {"transaction_amount": {"currency": "EUR", "amount": "23.40"}, "credit_debit_indicator": "DBIT",
         "status": "BOOK", "booking_date": "$fecha", "creditor": {"name": "FERRETERIA INVENTADA"},
         "remittance_information": ["COMPRA TARJETA FERRETERIA"]}
        """,
        continuacion = "clave-pagina-2",
    )

    /** La tercera página con un movimiento que aún no estaba: es lo que se pierde si la lectura se corta antes. */
    val MOVIMIENTOS_P3_CON_RECIBO = movimientos(
        """
        {"transaction_id": "TX-SOLO-ID", "transaction_amount": {"currency": "EUR", "amount": "12.30"},
         "credit_debit_indicator": "DBIT", "status": "BOOK", "value_date": "2026-09-25"},
        {"transaction_amount": {"currency": "EUR", "amount": "50"}, "credit_debit_indicator": "CRDT",
         "status": "BOOK", "transaction_date": "2026-09-24"},
        {"entry_reference": "ER-0002", "transaction_amount": {"currency": "EUR", "amount": "61.20"},
         "credit_debit_indicator": "DBIT", "status": "BOOK", "booking_date": "2026-09-23",
         "creditor": {"name": "ELECTRICA INVENTADA SA"}, "remittance_information": ["RECIBO LUZ"]}
        """,
    )

    val ERROR_CADUCADA = """{"message": "Session is expired", "code": 401, "error": "EXPIRED_SESSION"}"""
    val ERROR_LIMITE = """{"message": "ASPSP Rate limit exceeded", "code": 429, "error": "ASPSP_RATE_LIMIT_EXCEEDED"}"""
    val ERROR_CLAVE = """{"message": "Unauthorized access", "code": 401, "error": "UNAUTHORIZED_ACCESS"}"""

    private fun sesion(id: String, banco: String, pais: String, cuentas: String) = """
        {"session_id": "$id", "accounts": [$cuentas], "aspsp": {"name": "$banco", "country": "$pais"},
         "psu_type": "personal", "access": {"valid_until": "2027-03-31T10:00:00.000000+00:00"}}
    """.trimIndent()

    private fun movimientos(lista: String, continuacion: String? = null) =
        """{"transactions": [$lista], "continuation_key": ${continuacion?.let { "\"$it\"" } ?: "null"}}"""
}
