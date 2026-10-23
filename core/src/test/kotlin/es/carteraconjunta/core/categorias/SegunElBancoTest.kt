package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.PorRevisar
import es.carteraconjunta.core.banco.CodigoBanco
import es.carteraconjunta.core.categorias.Datos.CUENTAS
import es.carteraconjunta.core.categorias.Datos.CUENTAS_DE_INVERSION
import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.TR_P1
import es.carteraconjunta.core.categorias.Datos.TR_P2
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.categorias.Datos.plan
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.ReglaCategoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lo que dice el banco además del texto (el tipo de comercio y el código de la operación) en las categorías: el paso 5,
 * detrás de las palabras clave, y la inversión por valores en la regla 3. Datos inventados; 2026-09-07 es lunes.
 */
class SegunElBancoTest {

    private fun Movimiento.con(mcc: String? = null, codigo: String? = null) = copy(mcc = mcc, codigoBanco = codigo)

    private fun categorizar(
        vararg movimientos: Movimiento,
        planes: List<Plan> = emptyList(),
        reglas: List<ReglaCategoria> = ReglasIniciales.reglas,
        cuentas: List<Cuenta> = CUENTAS,
    ) = Categorizador.aplicar(movimientos.toList(), cuentas, planes, reglas).associateBy { it.id }

    private fun categorizarLista(vararg movimientos: Movimiento) =
        Categorizador.aplicar(movimientos.toList(), CUENTAS, emptyList(), ReglasIniciales.reglas)

    private fun operacion(codigo: String) = SegunElBanco.operacion(CodigoBanco.deTexto(codigo))

    // ---- El tipo de operación ----

    @Test
    fun `los codigos ISO 20022 en cualquier campo y tambien juntos`() {
        assertEquals(TipoOperacion.PAGO_TARJETA, operacion("PMNT/CCRD: Card transaction"))
        assertEquals(TipoOperacion.PAGO_TARJETA, operacion("CCRD/POSD"))
        assertEquals(TipoOperacion.PAGO_TARJETA, operacion("/POSD"))
        assertEquals(TipoOperacion.RETIRADA_EFECTIVO, operacion("PMNT-CCRD-CWDL"))
        assertEquals(TipoOperacion.RETIRADA_EFECTIVO, operacion("CCRD/XBCW"))
        assertEquals(TipoOperacion.VALORES, operacion("SECU"))
        assertEquals(TipoOperacion.VALORES, operacion("SETT/TRAD"))
        assertEquals(TipoOperacion.INTERESES, operacion("INTR: Abono de intereses"))
        assertEquals(TipoOperacion.INTERESES, operacion("SECU/CORP-INTR"))
        assertEquals(TipoOperacion.DIVIDENDOS, operacion("SECU/DVCA"))
        assertEquals(TipoOperacion.NOMINA, operacion("RCDT/SALA"))
        assertEquals(TipoOperacion.TRANSFERENCIA, operacion("PMNT-RCDT-ESCT"))
        assertEquals(TipoOperacion.TRANSFERENCIA, operacion("ICDT/STDO"))
        assertEquals(TipoOperacion.RECIBO, operacion("RDDT/ESDD"))
        // Una comisión o un impuesto por algo siguen siendo una comisión o un impuesto.
        assertEquals(TipoOperacion.COMISION, operacion("CCRD/CHRG"))
        assertEquals(TipoOperacion.COMISION, operacion("SECU/CUST-FEES"))
        assertEquals(TipoOperacion.IMPUESTOS, operacion("SECU/TAXE"))
        // Con SETT solo si dice qué operación de valores: sola no basta.
        assertNull(operacion("SETT"))
    }

    @Test
    fun `sin codigo que se entienda, las palabras de la descripcion`() {
        assertEquals(TipoOperacion.PAGO_TARJETA, operacion(": Compra con tarjeta"))
        assertEquals(TipoOperacion.PAGO_TARJETA, operacion("017: Kartenzahlung"))
        assertEquals(TipoOperacion.RETIRADA_EFECTIVO, operacion(": REINTEGRO CAJERO"))
        assertEquals(TipoOperacion.RETIRADA_EFECTIVO, operacion(": Bargeldabhebung am Geldautomat"))
        assertEquals(TipoOperacion.INTERESES, operacion(": Liquidación de intereses"))
        assertEquals(TipoOperacion.INTERESES, operacion(": Zinszahlung"))
        assertEquals(TipoOperacion.VALORES, operacion(": Savings plan execution"))
        assertEquals(TipoOperacion.VALORES, operacion(": Compra de valores"))
        assertEquals(TipoOperacion.VALORES, operacion(": Wertpapierkauf"))
        assertEquals(TipoOperacion.IMPUESTOS, operacion(": Kapitalertragsteuer"))
        assertEquals(TipoOperacion.COMISION, operacion(": Comisión por reintegro en cajero"))
        assertEquals(TipoOperacion.TRANSFERENCIA, operacion(": Überweisung"))
        assertEquals(TipoOperacion.RECIBO, operacion(": Adeudo SEPA"))
        assertEquals(TipoOperacion.BIZUM, operacion(": BIZUM ENVIADO"))
        // Palabras enteras: «atm» no está en «atmósfera» ni «pos» en «posavasos».
        assertNull(operacion(": Tienda Atmósfera"))
        assertNull(operacion(": Posavasos"))
        assertNull(operacion("017/02: Liquidación periódica"))
        assertNull(SegunElBanco.operacion(null as CodigoBanco?))
    }

    @Test
    fun `sin codigo, un tipo de comercio dice que fue con tarjeta`() {
        val m = mov("m", TR_P1, "2026-09-10", -1_000)
        assertNull(SegunElBanco.operacion(m))
        assertEquals(TipoOperacion.PAGO_TARJETA, SegunElBanco.operacion(m.con(mcc = "5411")))
        assertEquals(TipoOperacion.RETIRADA_EFECTIVO, SegunElBanco.operacion(m.con(mcc = "6011")))
        // Un código que no está en la tabla no dice nada.
        assertNull(SegunElBanco.operacion(m.con(mcc = "1234")))
        // Con código, manda el código.
        assertEquals(TipoOperacion.VALORES, SegunElBanco.operacion(m.con(mcc = "5411", codigo = "SECU")))
    }

    @Test
    fun `los nombres segun entre o salga el dinero`() {
        assertEquals("Pago con tarjeta", TipoOperacion.PAGO_TARJETA.nombre(entra = false))
        assertEquals("Devolución de un pago con tarjeta", TipoOperacion.PAGO_TARJETA.nombre(entra = true))
        assertEquals("Transferencia recibida", TipoOperacion.TRANSFERENCIA.nombre(entra = true))
        assertEquals("Compra de valores", TipoOperacion.VALORES.nombre(entra = false))
        assertEquals("retirada de efectivo", TipoOperacion.RETIRADA_EFECTIVO.enFrase(entra = false))
        assertEquals("Bizum enviado", TipoOperacion.BIZUM.enFrase(entra = false))
    }

    @Test
    fun `un concepto para lo que llega sin el`() {
        val m = mov("m", TR_P1, "2026-09-10", -3_800)
        assertNull(SegunElBanco.concepto(m))
        assertEquals("Pago con tarjeta · Restaurantes", SegunElBanco.concepto(m.con(mcc = "5812", codigo = "CCRD/POSD")))
        assertEquals("Pago con tarjeta · Restaurantes", SegunElBanco.concepto(m.con(mcc = "5812")))
        assertEquals("Retirada de efectivo", SegunElBanco.concepto(m.con(mcc = "6011")))
        // Si el tipo de comercio no dice más que la categoría, no se repite.
        assertEquals("Pago con tarjeta", SegunElBanco.concepto(m.con(mcc = "5812").copy(categoria = Categoria.RESTAURANTES)))
        assertEquals("Pago con tarjeta", SegunElBanco.concepto(m.con(mcc = "5411").copy(categoria = Categoria.SUPERMERCADO)))
        assertEquals("Pago con tarjeta · Gasolineras", SegunElBanco.concepto(m.con(mcc = "5541").copy(categoria = Categoria.COCHE)))
        assertEquals("Compra de valores", SegunElBanco.concepto(m.con(codigo = "SECU")))
        assertEquals("Devolución de un pago con tarjeta · Supermercados", SegunElBanco.concepto(m.copy(importe = es.carteraconjunta.core.Dinero(500)).con(mcc = "5411")))
        // Lo que no se reconoce: la descripción del banco, en frase si viene en mayúsculas; un código suelto, nada.
        assertEquals("Liquidación periódica", SegunElBanco.concepto(m.con(codigo = "017/02: LIQUIDACIÓN PERIÓDICA")))
        assertEquals("Cargo Visa ref. 22", SegunElBanco.concepto(m.con(codigo = ": Cargo Visa ref. 22")))
        assertNull(SegunElBanco.concepto(m.con(codigo = "017/02")))
    }

    // ---- La categoría que dan: el paso 5 ----

    @Test
    fun `un pago con tarjeta sin concepto va a la categoria de su tipo de comercio`() {
        val r = categorizar(
            mov("super", TR_P1, "2026-09-10", -4_210).con(mcc = "5411", codigo = "CCRD/POSD: Card transaction"),
            mov("cena", TR_P1, "2026-09-11", -3_800).con(mcc = "5812"),
            mov("gasolina", TR_P2, "2026-09-11", -5_000).con(mcc = "5541"),
            mov("parking", IBERCAJA, "2026-09-11", -350, "PAGO TPV 4412 APARC. CENTRO").con(mcc = "7523"),
            mov("hotel", TR_P1, "2026-09-12", -12_000).con(mcc = "7011"),
            mov("banco", TR_P1, "2026-09-12", -12_000).con(mcc = "6012"),
            mov("nada", TR_P1, "2026-09-12", -990),
        )
        assertEquals(Categoria.SUPERMERCADO, r.getValue("super").categoria)
        assertEquals(Categoria.RESTAURANTES, r.getValue("cena").categoria)
        assertEquals(Categoria.COCHE, r.getValue("gasolina").categoria)
        assertEquals(Categoria.COCHE, r.getValue("parking").categoria)
        for (id in listOf("super", "cena", "gasolina", "parking")) assertEquals(id, OrigenCategoria.AUTO, r.getValue(id).origenCategoria)
        // Un hotel va a viajes; un tipo de comercio sin categoría en la app, o nada, sigue sin regla.
        assertEquals(Categoria.VIAJES, r.getValue("hotel").categoria)
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("banco").categoria)
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("nada").categoria)
    }

    @Test
    fun `el codigo de la operacion, cuando es claro`() {
        val r = categorizar(
            mov("cajero", TR_P1, "2026-09-10", -6_000).con(codigo = "PMNT-CCRD-CWDL"),
            mov("intereses", TR_P1, "2026-09-30", 312).con(codigo = "INTR: Interest"),
            mov("interes-pagado", IBERCAJA, "2026-09-30", -1_520).con(codigo = "INTR"),
            mov("nomina", IBERCAJA, "2026-09-28", 210_000).con(codigo = "RCDT/SALA"),
            mov("retencion", TR_P1, "2026-09-30", -59).con(codigo = "TAXE: Kapitalertragsteuer"),
            mov("bizum", IBERCAJA, "2026-09-12", -1_500).con(codigo = ": Bizum enviado"),
            mov("tarjeta", TR_P1, "2026-09-12", -2_500).con(codigo = "CCRD/POSD"),
            mov("transferencia", IBERCAJA, "2026-09-12", 4_000).con(codigo = "RCDT/ESCT"),
        )
        assertEquals(Categoria.EFECTIVO, r.getValue("cajero").categoria)
        assertEquals(Categoria.INTERESES, r.getValue("intereses").categoria)
        assertEquals(Categoria.NOMINA, r.getValue("nomina").categoria)
        assertEquals(Categoria.IMPUESTOS, r.getValue("retencion").categoria)
        assertEquals(Categoria.BIZUM, r.getValue("bizum").categoria)
        // Los intereses que se pagan (de un descubierto o un préstamo) van a comisiones del banco; un pago con tarjeta en
        // un comercio que no se conoce es una compra (paso 5 bis); una transferencia no dice de qué es: sin regla.
        assertEquals(Categoria.COMISIONES, r.getValue("interes-pagado").categoria)
        assertEquals(Categoria.COMPRAS, r.getValue("tarjeta").categoria)
        assertEquals(Motivo.PorPagoConTarjeta, Motivos.de(r.getValue("tarjeta"), r.values.toList(), CUENTAS, emptyList(), ReglasIniciales.reglas))
        assertEquals(Categoria.OTROS_INGRESOS, r.getValue("transferencia").categoria)
        // La descripción de la operación también la leen las palabras clave: «Interest» lleva la palabra «interest». Un
        // Bizum va a Bizum antes que por ninguna palabra (regla 3 ter).
        assertEquals(OrigenCategoria.REGLA, r.getValue("intereses").origenCategoria)
        assertEquals(Motivo.PorBizum, Motivos.de(r.getValue("bizum"), r.values.toList(), CUENTAS, emptyList(), ReglasIniciales.reglas))
        assertTrue(r.values.filter { it.id != "intereses" }.all { it.origenCategoria == OrigenCategoria.AUTO })
    }

    @Test
    fun `el tipo de comercio manda sobre la operacion`() {
        // Sacar dinero en la caja del súper: el tipo de comercio dice supermercado.
        val r = categorizar(mov("m", TR_P1, "2026-09-10", -2_000).con(mcc = "5411", codigo = "CCRD/CWDL"))
        assertEquals(Categoria.SUPERMERCADO, r.getValue("m").categoria)
    }

    // ---- El orden: manual > traspaso > inversión > palabra clave > banco > sin regla ----

    @Test
    fun `lo manual gana a todo lo que diga el banco`() {
        val aMano = mov("m", TR_P1, "2026-09-10", -4_210, categoria = Categoria.COMPRAS, origen = OrigenCategoria.MANUAL)
            .con(mcc = "5411", codigo = "SECU")
        assertEquals(aMano, categorizar(aMano).getValue("m"))
    }

    @Test
    fun `la palabra clave gana al tipo de comercio`() {
        // Una farmacia con el tipo de comercio de un restaurante: manda la palabra.
        val r = categorizar(mov("m", IBERCAJA, "2026-09-10", -1_250, "COMPRA TARJ. FARMACIA DEL PARQUE").con(mcc = "5812"))
        assertEquals(Categoria.SALUD, r.getValue("m").categoria)
        assertEquals(OrigenCategoria.REGLA, r.getValue("m").origenCategoria)
    }

    @Test
    fun `el tipo de comercio gana a la palabra de una cadena que vende de todo`() {
        // Mercadona con el tipo de comercio de un restaurante (su cafetería), la gasolinera de Carrefour y El Corte Inglés
        // como agencia de viajes: la cadena no dice de qué es el gasto, y el banco sí.
        val r = categorizar(
            mov("cafe", IBERCAJA, "2026-09-10", -1_250, "COMPRA TARJ. MERCADONA").con(mcc = "5812"),
            mov("gasolina", IBERCAJA, "2026-09-11", -4_000, "COMPRA TARJ. 5402XXXX CARREFOUR ZARAGOZA").con(mcc = "5541"),
            mov("viaje", IBERCAJA, "2026-09-12", -40_000, "COMPRA TARJ. 5402XXXX EL CORTE INGLES ZARAGOZA").con(mcc = "4722"),
            mov("super", IBERCAJA, "2026-09-13", -3_000, "COMPRA TARJ. 5402XXXX CARREFOUR ZARAGOZA").con(mcc = "5411"),
        )
        assertEquals(Categoria.RESTAURANTES, r.getValue("cafe").categoria)
        assertEquals(OrigenCategoria.AUTO, r.getValue("cafe").origenCategoria)
        assertEquals(Categoria.COCHE, r.getValue("gasolina").categoria)
        assertEquals(Categoria.VIAJES, r.getValue("viaje").categoria)
        // Con el tipo de comercio de un supermercado sigue siendo la palabra.
        assertEquals(Categoria.SUPERMERCADO, r.getValue("super").categoria)
        assertEquals(OrigenCategoria.REGLA, r.getValue("super").origenCategoria)
        // Una palabra vuestra de la cadena sí gana: lo habéis decidido vosotros.
        val propia = ReglaCategoria("propia-supermercado-mercadona", "mercadona", Categoria.SUPERMERCADO, ReglasIniciales.prioridadDe(Categoria.SUPERMERCADO))
        val conPropia = categorizar(mov("cafe", IBERCAJA, "2026-09-10", -1_250, "COMPRA TARJ. MERCADONA").con(mcc = "5812"), reglas = ReglasIniciales.reglas + propia)
        assertEquals(Categoria.SUPERMERCADO, conPropia.getValue("cafe").categoria)
    }

    @Test
    fun `dejar un comercio como esta tambien gana al tipo de comercio`() {
        val dejar = ReglaCategoria("propia-otros_gastos-artesania el torno", "artesania el torno", Categoria.OTROS_GASTOS, 0)
        val r = categorizar(
            mov("m", IBERCAJA, "2026-09-10", -1_200, "ARTESANIA EL TORNO").con(mcc = "5499"),
            reglas = ReglasIniciales.reglas + dejar,
        )
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("m").categoria)
        assertEquals(OrigenCategoria.REGLA, r.getValue("m").origenCategoria)
    }

    @Test
    fun `una compra de valores es inversion aunque su texto lleve una palabra clave`() {
        val r = categorizar(
            mov("fondo", IBERCAJA, "2026-09-10", -30_000, "SUSCRIPCION FONDO SEGURO RENTA").con(codigo = "SECU/SETT-SUBS"),
            mov("bolsa", IBERCAJA, "2026-09-11", -20_000, "COMPRA VALORES").con(codigo = ": Compra de valores"),
        )
        assertEquals(Categoria.INVERSION, r.getValue("fondo").categoria)
        assertEquals(Categoria.INVERSION, r.getValue("bolsa").categoria)
        assertEquals(OrigenCategoria.AUTO, r.getValue("fondo").origenCategoria)
    }

    @Test
    fun `una venta de valores por su codigo es dinero que vuelve de la cartera`() {
        // Lo que entra y el banco dice que es de valores vuelve de la cartera: inversión, no un ingreso.
        val todos = categorizarLista(mov("venta", TR_P1, "2026-09-10", 50_000).con(codigo = "SECU"))
        val venta = todos.single()
        assertEquals(Categoria.INVERSION, venta.categoria)
        assertEquals(Motivo.PorCodigoDelBanco(TipoOperacion.VALORES), Motivos.de(venta, todos, CUENTAS, emptyList(), ReglasIniciales.reglas))
        val totales = Totales.sumar(todos)
        assertEquals(Dinero.CERO, totales.ingresos)
        assertEquals(Dinero.CERO, totales.invertido)
    }

    @Test
    fun `un traspaso entre vuestras cuentas se empareja antes que la inversion por valores`() {
        val r = categorizar(
            mov("sale", TR_P1, "2026-09-10", -20_000).con(codigo = "SECU"),
            mov("llega", IBERCAJA, "2026-09-11", 20_000, "TRANSFERENCIA RECIBIDA"),
        )
        assertEquals(Categoria.TRASPASO, r.getValue("sale").categoria)
        assertEquals(r.getValue("sale").parId, r.getValue("llega").parId)
    }

    @Test
    fun `la ejecucion de un plan sigue siendo del plan aunque el banco diga que es de valores`() {
        val delPlan = plan("plan-1", Persona.P1, 5_000)
        val todos = Categorizador.aplicar(
            listOf(
                mov("ejecucion", TR_P1, "2026-09-07", -5_000).con(codigo = "SECU: Savings plan"),
                // El mismo día entra el mismo importe en la conjunta: la ejecución no se empareja.
                mov("entra", IBERCAJA, "2026-09-07", 5_000, "TRANSFERENCIA RECIBIDA"),
                mov("suelta", TR_P1, "2026-09-09", -12_345).con(codigo = "SECU"),
            ),
            CUENTAS, listOf(delPlan), ReglasIniciales.reglas,
        )
        val r = todos.associateBy { it.id }
        assertEquals(Categoria.INVERSION, r.getValue("ejecucion").categoria)
        assertNull(r.getValue("ejecucion").parId)
        assertEquals(Categoria.OTROS_INGRESOS, r.getValue("entra").categoria)
        assertEquals(Categoria.INVERSION, r.getValue("suelta").categoria)
        fun motivo(id: String) = Motivos.de(r.getValue(id), todos, CUENTAS, listOf(delPlan), ReglasIniciales.reglas)
        assertEquals(Motivo.PorPlan(delPlan), motivo("ejecucion"))
        assertEquals(Motivo.PorCodigoDelBanco(TipoOperacion.VALORES), motivo("suelta"))
    }

    @Test
    fun `un pago con tarjeta del importe y el dia de un plan no es su ejecucion`() {
        // El plan es de 50 € los lunes. El lunes se paga la gasolina con la tarjeta (50 € justos) antes de que se
        // apunte la ejecución, que el banco apunta el martes.
        val delPlan = plan("plan-1", Persona.P1, 5_000)
        val r = categorizar(
            mov("a-gasolina", TR_P1, "2026-09-07", -5_000).con(mcc = "5541", codigo = "CCRD/POSD"),
            mov("b-ejecucion", TR_P1, "2026-09-08", -5_000),
            planes = listOf(delPlan),
        )
        assertEquals(Categoria.COCHE, r.getValue("a-gasolina").categoria)
        assertEquals(Categoria.INVERSION, r.getValue("b-ejecucion").categoria)
        val todos = r.values.toList()
        assertEquals(delPlan, Categorizador.planDe(r.getValue("b-ejecucion"), todos, CUENTAS, listOf(delPlan)))
        assertNull(Categorizador.planDe(r.getValue("a-gasolina"), todos, CUENTAS, listOf(delPlan)))
        // Sin lo que dice el banco, la gasolina se habría llevado la ejecución (va antes por fecha).
        val sinBanco = categorizar(mov("a-gasolina", TR_P1, "2026-09-07", -5_000), mov("b-ejecucion", TR_P1, "2026-09-08", -5_000), planes = listOf(delPlan))
        assertEquals(Categoria.INVERSION, sinBanco.getValue("a-gasolina").categoria)
        assertEquals(Categoria.OTROS_GASTOS, sinBanco.getValue("b-ejecucion").categoria)
    }

    @Test
    fun `un tipo de comercio sin categoria no quita la ejecucion a su plan`() {
        // Si un banco pusiera el código de los bancos a todo, las ejecuciones de los planes siguen siendo suyas.
        val delPlan = plan("plan-1", Persona.P1, 5_000)
        val r = categorizar(mov("e", TR_P1, "2026-09-07", -5_000).con(mcc = "6012"), planes = listOf(delPlan))
        assertEquals(Categoria.INVERSION, r.getValue("e").categoria)
    }

    @Test
    fun `en una cuenta solo para invertir un pago con tarjeta no va a la cartera`() {
        val r = categorizar(
            mov("tarjeta", TR_P1, "2026-09-10", -3_800).con(mcc = "5812"),
            mov("cajero", TR_P1, "2026-09-10", -6_000).con(codigo = "CCRD/CWDL"),
            mov("sin-datos", TR_P1, "2026-09-11", -7_777),
            mov("comision", TR_P1, "2026-09-11", -100).con(codigo = "COMM"),
            cuentas = CUENTAS_DE_INVERSION,
        )
        assertEquals(Categoria.RESTAURANTES, r.getValue("tarjeta").categoria)
        assertEquals(Categoria.EFECTIVO, r.getValue("cajero").categoria)
        assertEquals(Categoria.INVERSION, r.getValue("sin-datos").categoria)
        // Una comisión del bróker es un gasto (comisiones del banco), no dinero que pasa a la cartera.
        assertEquals(Categoria.COMISIONES, r.getValue("comision").categoria)
        val todos = r.values.toList()
        assertEquals(Motivo.PorCuentaDeInversion, Motivos.de(r.getValue("sin-datos"), todos, CUENTAS_DE_INVERSION, emptyList(), ReglasIniciales.reglas))
        assertFalse(Categorizador.esInversionPorCuenta(r.getValue("tarjeta"), CUENTAS_DE_INVERSION))
    }

    // ---- El motivo ----

    @Test
    fun `el motivo dice que lo dijo el banco`() {
        val todos = Categorizador.aplicar(
            listOf(
                mov("super", TR_P1, "2026-09-10", -4_210).con(mcc = "5411"),
                mov("cajero", TR_P1, "2026-09-10", -6_000).con(codigo = "PMNT-CCRD-CWDL"),
                mov("intereses", TR_P1, "2026-09-30", 312).con(codigo = "INTR"),
                mov("valores", TR_P1, "2026-09-11", -15_000).con(codigo = "SECU"),
                mov("palabra", IBERCAJA, "2026-09-10", -1_250, "FARMACIA DEL PARQUE").con(mcc = "5812"),
                mov("cadena", IBERCAJA, "2026-09-10", -1_250, "MERCADONA").con(mcc = "5812"),
                mov("hotel", TR_P1, "2026-09-12", -12_000).con(mcc = "6012"),
            ),
            CUENTAS, emptyList(), ReglasIniciales.reglas,
        )
        fun motivo(id: String) = Motivos.de(todos.single { it.id == id }, todos, CUENTAS, emptyList(), ReglasIniciales.reglas)
        val porComercio = motivo("super") as Motivo.PorTipoDeComercio
        assertEquals("5411", porComercio.mcc)
        assertEquals("supermercados", porComercio.descripcion)
        assertEquals(Motivo.PorCodigoDelBanco(TipoOperacion.RETIRADA_EFECTIVO), motivo("cajero"))
        assertEquals(Motivo.PorCodigoDelBanco(TipoOperacion.INTERESES), motivo("intereses"))
        assertEquals(Motivo.PorCodigoDelBanco(TipoOperacion.VALORES), motivo("valores"))
        assertEquals("farmacia", (motivo("palabra") as Motivo.PorPalabra).regla.palabra)
        assertEquals("5812", (motivo("cadena") as Motivo.PorTipoDeComercio).mcc)
        assertEquals(Motivo.SinRegla, motivo("hotel"))
    }

    @Test
    fun `si lo que dice el banco ya no da esa categoria no se inventa el motivo`() {
        // Clasificado antes con otros datos, y aún sin recalcular.
        val viejo = mov("m", TR_P1, "2026-09-10", -4_210, categoria = Categoria.COMPRAS, origen = OrigenCategoria.AUTO).con(mcc = "5411")
        assertEquals(Motivo.Automatica, Motivos.de(viejo, listOf(viejo), CUENTAS, emptyList(), ReglasIniciales.reglas))
        val sinDatos = mov("n", TR_P1, "2026-09-10", -6_000, categoria = Categoria.EFECTIVO, origen = OrigenCategoria.AUTO)
        assertEquals(Motivo.Automatica, Motivos.de(sinDatos, listOf(sinDatos), CUENTAS, emptyList(), ReglasIniciales.reglas))
        val valoresSinCodigo = mov("v", TR_P1, "2026-09-10", -6_000, categoria = Categoria.INVERSION, origen = OrigenCategoria.AUTO)
        assertEquals(Motivo.Automatica, Motivos.de(valoresSinCodigo, listOf(valoresSinCodigo), CUENTAS, emptyList(), ReglasIniciales.reglas))
    }

    // ---- Lo demás sigue igual ----

    @Test
    fun `aplicarlo dos veces da lo mismo`() {
        val movimientos = listOf(
            mov("super", TR_P1, "2026-09-10", -4_210).con(mcc = "5411"),
            mov("cajero", TR_P1, "2026-09-10", -6_000).con(codigo = "PMNT-CCRD-CWDL"),
            mov("valores", TR_P1, "2026-09-11", -15_000).con(codigo = "SECU"),
            mov("plan", TR_P1, "2026-09-07", -5_000),
            mov("traspaso", IBERCAJA, "2026-09-14", -20_000, "TRANSFERENCIA").con(codigo = "ICDT/ESCT"),
            mov("llega", TR_P2, "2026-09-14", 20_000).con(codigo = "RCDT/ESCT"),
        )
        val planes = listOf(plan("plan-1", Persona.P1, 5_000))
        val primera = Categorizador.aplicar(movimientos, CUENTAS, planes, ReglasIniciales.reglas)
        assertEquals(primera, Categorizador.aplicar(primera, CUENTAS, planes, ReglasIniciales.reglas))
        assertEquals(primera.reversed().sortedBy { it.id }, Categorizador.aplicar(movimientos.reversed(), CUENTAS, planes, ReglasIniciales.reglas).sortedBy { it.id })
        val r = primera.associateBy { it.id }
        assertEquals(Categoria.TRASPASO, r.getValue("traspaso").categoria)
        assertEquals(Categoria.INVERSION, r.getValue("plan").categoria)
    }

    @Test
    fun `una palabra clave nueva cuenta los que tenian la categoria del banco`() {
        val todos = Categorizador.aplicar(
            listOf(
                mov("a", IBERCAJA, "2026-09-10", -1_200, "OBRADOR LA ESPIGA").con(mcc = "5462"),
                mov("b", IBERCAJA, "2026-09-12", -900, "OBRADOR LA ESPIGA"),
            ),
            CUENTAS, emptyList(), ReglasIniciales.reglas,
        )
        assertEquals(listOf(Categoria.SUPERMERCADO, Categoria.OTROS_GASTOS), todos.map { it.categoria })
        val nueva = ReglaCategoria("propia-restaurantes-obrador la espiga", "obrador la espiga", Categoria.RESTAURANTES, 100)
        val cambios = ReglaNueva.cambios(todos, CUENTAS, emptyList(), ReglasIniciales.reglas, nueva)
        assertEquals(listOf("a", "b"), cambios.map { it.id })
        // Y una de la misma categoría que ya le daba el banco no cambia la categoría: no se cuenta.
        val igual = ReglaCategoria("propia-supermercado-obrador la espiga", "obrador la espiga", Categoria.SUPERMERCADO, 100)
        assertEquals(listOf("b"), ReglaNueva.cambios(todos, CUENTAS, emptyList(), ReglasIniciales.reglas, igual).map { it.id })
    }

    @Test
    fun `lo que clasifica el banco ya no esta por revisar`() {
        val todos = Categorizador.aplicar(
            listOf(
                mov("con-mcc", IBERCAJA, "2026-09-10", -1_200, "PAGO TPV 1234 LA ESPIGA").con(mcc = "5462"),
                mov("sin-nada", IBERCAJA, "2026-09-10", -1_200, "PAGO TPV 1234 LA ESPIGA"),
            ),
            CUENTAS, emptyList(), ReglasIniciales.reglas,
        ).associateBy { it.id }
        assertFalse(PorRevisar.esPorRevisar(todos.getValue("con-mcc")))
        assertTrue(PorRevisar.esPorRevisar(todos.getValue("sin-nada")))
    }

    @Test
    fun `las compras cuentan lo mismo que las categorias`() {
        // Una compra suelta de un ETF (el banco dice que es de valores) es una compra sin asignar; la ejecución del plan,
        // una compra del plan; el pago con tarjeta del mismo importe y día, nada.
        val delPlan = plan("plan-1", Persona.P1, 5_000)
        val movimientos = Categorizador.aplicar(
            listOf(
                mov("suelta", TR_P1, "2026-09-09", -12_345).con(codigo = "SECU"),
                mov("a-tarjeta", TR_P1, "2026-09-07", -5_000).con(mcc = "5541"),
                mov("b-ejecucion", TR_P1, "2026-09-07", -5_000),
            ),
            CUENTAS, listOf(delPlan), ReglasIniciales.reglas,
        )
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, emptyList(), listOf(delPlan), HistoricoPrecios.VACIO)
            .associateBy { it.movimientoId }
        assertEquals(setOf("suelta", "b-ejecucion"), compras.keys)
        assertNull(compras.getValue("suelta").isin)
        assertNull(compras.getValue("suelta").planId)
        assertEquals(AsignacionCompra.PLAN, compras.getValue("suelta").asignadaPor)
        assertEquals(delPlan.id, compras.getValue("b-ejecucion").planId)
        // Y cada inversión por un plan tiene la compra de ese plan.
        for (m in movimientos.filter { it.categoria == Categoria.INVERSION }) {
            val suPlan = Categorizador.planDe(m, movimientos, CUENTAS, listOf(delPlan))
            assertEquals(m.id, suPlan?.id, compras.getValue(m.id).planId)
        }
    }
}
