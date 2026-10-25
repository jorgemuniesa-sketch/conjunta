package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.PorRevisar
import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.TR_P1
import es.carteraconjunta.core.categorias.Datos.TR_P2
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.ReglaCategoria
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Los casos de la revisión de octubre de 2026 (segunda tanda): palabras aprendidas demasiado genéricas, traspasos sin
 * su otra pata o que no lo son, ventas de ETF, devoluciones sin comercio y palabras clave cortas que aciertan con
 * nombres. Cuentas, nombres (Ana y Luis) e IBAN inventados.
 */
class RevisionDeOctubreTest {

    // La conjunta acaba en 1111; el Trade Republic de Ana, en 2222, y el de Luis, en 3333. La hipoteca (4444) no está.
    private val conjunta = IBERCAJA.copy(ibanUltimos4 = "1111")
    private val trAna = TR_P1.copy(ibanUltimos4 = "2222")
    private val trLuis = TR_P2.copy(ibanUltimos4 = "3333")
    private val cuentas = listOf(conjunta, trAna, trLuis)
    private val aAna = "ES00 1234 1234 1234 1234 2222"
    private val hipoteca = "ES00 9999 9999 9999 9999 4444"
    private val octubre = YearMonth.of(2026, 10)

    private fun categorizar(vararg movimientos: Movimiento, reglas: List<ReglaCategoria> = ReglasIniciales.reglas): Map<String, Movimiento> =
        Categorizador.aplicar(movimientos.toList(), cuentas, emptyList(), reglas).associateBy { it.id }

    private fun propia(palabra: String, categoria: Categoria) =
        ReglaCategoria("propia-${categoria.id}-$palabra", palabra, categoria, ReglasIniciales.prioridadDe(categoria))

    private fun categoria(texto: String, centimos: Long = -3_000, cuenta: Cuenta = conjunta, contraparte: String? = null): Categoria? =
        categorizar(mov("m", cuenta, "2026-10-01", centimos, texto, contraparte)).getValue("m").categoria

    // ---- 1. Palabras aprendidas demasiado genéricas ----

    @Test
    fun laClaseDeUnaTransferenciaNoEsUnComercio() {
        for (texto in listOf("Transferencia Interna", "TRANSF. INTERNA 0000000100000067D834790", "TRANSFERENCIA INTERNA", "Transferencia enviada · ES12 3456", "TRANSFERENCIA SEPA EMITIDA")) {
            assertNull("«$texto»", NombreComercio.de(texto))
        }
        assertEquals("luis garcia", NombreComercio.de("Transferencia enviada · LUIS GARCIA")?.palabra)
        assertEquals("Comunidad Prop C Mayor", NombreComercio.de("TRANSFERENCIA A FAVOR DE COMUNIDAD PROP C/ MAYOR 3")?.nombre)
        // Lo que se propone en «Por revisar»: nada, ni el texto entero.
        val h = mov("h", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca)
        assertEquals("", PorRevisar.palabraPara(listOf(h)))
        val grupo = PorRevisar.bandeja(listOf(categorizar(h).getValue("h")), cuentas, Vista.CONJUNTA, LocalDate.parse("2026-10-23")).single()
        assertEquals("", grupo.palabra)
        assertEquals("comunidad prop", PorRevisar.palabraPropuesta("TRANSFERENCIA A FAVOR DE COMUNIDAD PROP C/ MAYOR 3"))
    }

    @Test
    fun unaPalabraVuestraDeTraspasoNoConvierteEnTraspasoLoQueVaFuera() {
        // Alguien enseñó «interna» → traspaso. Los 400 € de la hipoteca (el banco dice que van fuera) siguen siendo gasto,
        // y «INTERNACIONAL» no lleva «interna» como palabra entera.
        val reglas = ReglasIniciales.reglas + propia("interna", Categoria.TRASPASO)
        val r = categorizar(
            mov("h", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca),
            mov("c", conjunta, "2026-10-03", -1_500, "COMISION TRANSFERENCIA INTERNACIONAL"),
            reglas = reglas,
        )
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("h").categoria)
        assertEquals(Categoria.COMISIONES, r.getValue("c").categoria)
        assertEquals(Dinero(41_500), Totales.delMes(r.values.toList(), cuentas, Vista.CONJUNTA, octubre).gastos)
        // Una palabra vuestra de otra categoría tampoco encaja dentro de otra palabra.
        val vivienda = categorizar(mov("c", conjunta, "2026-10-03", -1_500, "COMISION TRANSFERENCIA INTERNACIONAL"), reglas = ReglasIniciales.reglas + propia("interna", Categoria.VIVIENDA))
        assertEquals(Categoria.COMISIONES, vivienda.getValue("c").categoria)
    }

    // ---- 2. Traspaso sin su otra pata ----

    @Test
    fun loQueElBancoDiceQueVaAOtraCuentaDeLaAppEsTraspasoAunqueNoHayaLlegado() {
        val salida = mov("s", conjunta, "2026-10-01", -100_000, "Transferencia Interna").copy(cuentaOtraParte = aAna)
        val sola = categorizar(salida).getValue("s")
        assertEquals(Categoria.TRASPASO, sola.categoria)
        assertEquals(Traspasos.parIdSinPareja(salida), sola.parId)
        assertTrue(Categorizador.vaAOtraCuentaDeLaApp(salida, cuentas))
        assertEquals(Dinero.CERO, Totales.delMes(listOf(sola), cuentas, Vista.TOTAL, octubre).gastos)
        assertEquals(Dinero.CERO, Totales.delMes(listOf(sola), cuentas, Vista.CONJUNTA, octubre).gastos)

        // La otra pata llega una semana después (5 días hábiles): con el IBAN que lo confirma, se empareja con ella.
        val entrada = mov("e", trAna, "2026-10-08", 100_000, "Transferencia recibida · ANA")
        val r = categorizar(salida, entrada)
        assertEquals(Categoria.TRASPASO, r.getValue("e").categoria)
        assertEquals(Traspasos.parId(salida, entrada), r.getValue("s").parId)
        assertEquals(r.getValue("s").parId, r.getValue("e").parId)
        val total = Totales.delMes(r.values.toList(), cuentas, Vista.TOTAL, octubre)
        assertEquals(Dinero.CERO, total.ingresos)
        assertEquals(Dinero.CERO, total.gastos)
        // Igual en los dos móviles, lleguen en el orden que lleguen.
        assertEquals(r, Categorizador.aplicar(listOf(entrada, salida), cuentas, emptyList(), ReglasIniciales.reglas).associateBy { it.id })

        // Sin el IBAN, una semana es demasiado para un traspaso.
        val sinIban = categorizar(salida.copy(cuentaOtraParte = null), entrada)
        assertNull(sinIban.getValue("s").parId)
        assertNull(sinIban.getValue("e").parId)
        // Con el IBAN, hasta 10 días hábiles; 12 ya no.
        assertEquals(Traspasos.parIdSinPareja(salida), categorizar(salida, entrada.copy(fecha = LocalDate.parse("2026-10-19"))).getValue("s").parId)
        assertEquals(r.getValue("s").parId, categorizar(salida, entrada.copy(fecha = LocalDate.parse("2026-10-15"))).getValue("s").parId)
    }

    @Test
    fun aIgualDistanciaGanaLaPataQueElBancoConfirma() {
        // El mismo día salen 1.000 € de la conjunta (sin decir adónde) y 1.000 € del Trade Republic de Luis, que dice
        // que van al de Ana; en el de Ana entran 1.000 €. Es la de Luis; la de la conjunta se queda sin pareja.
        val r = categorizar(
            mov("conj", conjunta, "2026-10-01", -100_000, "TRANSFERENCIA A FAVOR DE ALGUIEN"),
            mov("luis", trLuis, "2026-10-01", -100_000).copy(cuentaOtraParte = aAna),
            mov("ana", trAna, "2026-10-01", 100_000),
        )
        assertEquals(r.getValue("luis").parId, r.getValue("ana").parId)
        assertEquals(Categoria.TRASPASO, r.getValue("luis").categoria)
        assertNull(r.getValue("conj").parId)
    }

    @Test
    fun laEntradaQueVieneDeOtraCuentaDeLaAppTambienEsTraspasoSinSuSalida() {
        val entrada = mov("e", conjunta, "2026-10-02", 50_000, "TRANSFERENCIA RECIBIDA").copy(cuentaOtraParte = aAna)
        assertEquals(Categoria.TRASPASO, categorizar(entrada).getValue("e").categoria)
        // De una cuenta de fuera, o sin cuenta, es un ingreso.
        assertEquals(Categoria.OTROS_INGRESOS, categorizar(entrada.copy(cuentaOtraParte = hipoteca)).getValue("e").categoria)
        assertEquals(Categoria.OTROS_INGRESOS, categorizar(entrada.copy(cuentaOtraParte = null)).getValue("e").categoria)
    }

    // ---- 3. Lo que no es un traspaso por su tipo ----

    @Test
    fun unPagoConTarjetaUnReciboOUnaRetiradaNoSonLaPataDeUnTraspaso() {
        val entrada = mov("e", conjunta, "2026-10-07", 4_210, "TRANSFERENCIA DE PEPE GARCIA", contraparte = "PEPE GARCIA")
        for (salida in listOf(
            mov("s", trAna, "2026-10-06", -4_210, "Pago con tarjeta · MERCADONA"),
            mov("s", trAna, "2026-10-06", -4_210).copy(mcc = "5411"),
            mov("s", trAna, "2026-10-06", -4_210).copy(codigoBanco = "PMNT-CCRD-POSD"),
            mov("s", trAna, "2026-10-06", -4_210, "Retirada de efectivo"),
            mov("s", trAna, "2026-10-06", -4_210, "RECIBO GIMNASIO INVENTADO"),
            mov("s", trAna, "2026-10-06", -4_210, "COMISION MANTENIMIENTO"),
        )) {
            val r = categorizar(salida, entrada)
            assertNotEquals("«${salida.descripcion}» ${salida.mcc} ${salida.codigoBanco}", Categoria.TRASPASO, r.getValue("s").categoria)
            assertNull(r.getValue("e").parId)
        }
        // La devolución de un pago con tarjeta tampoco es la otra pata de una transferencia.
        val r = categorizar(
            mov("s", conjunta, "2026-10-06", -2_000, "TRANSFERENCIA A FAVOR DE LUIS"),
            mov("e", trAna, "2026-10-07", 2_000, "Devolución de un pago con tarjeta"),
        )
        assertNull(r.getValue("s").parId?.takeIf { it.startsWith("traspaso") })
        // Si el banco dice que el dinero va a esa cuenta, sí lo es aunque se llame recibo.
        val confirmado = categorizar(
            mov("s", conjunta, "2026-10-06", -30_000, "RECIBO TRADE REPUBLIC").copy(cuentaOtraParte = aAna),
            mov("e", trAna, "2026-10-07", 30_000),
        )
        assertEquals(Categoria.TRASPASO, confirmado.getValue("e").categoria)
        assertEquals(confirmado.getValue("s").parId, confirmado.getValue("e").parId)
    }

    // ---- 5. Ventas de ETF y devoluciones sin comercio ----

    @Test
    fun loQueVuelveDeLaCarteraNoEsUnIngreso() {
        val r = categorizar(
            mov("venta", trAna, "2026-10-06", 50_000, "Venta de valores · IE00B4L5Y983 iShares Core MSCI World"),
            mov("dividendo", trAna, "2026-10-06", 321, "Dividendo · US0378331005 Apple"),
            mov("intereses", trAna, "2026-10-06", 812, "Intereses de Trade Republic"),
            mov("saveback", trAna, "2026-10-06", -150, "Saveback"),
            mov("redondeo", trAna, "2026-10-06", -73, "Redondeo del plan de inversión"),
            // Ese día salen 500 € de la conjunta: la venta no es la otra pata.
            mov("sale", conjunta, "2026-10-06", -50_000, "TRANSFERENCIA A FAVOR DE LUIS"),
        )
        assertEquals(Categoria.INVERSION, r.getValue("venta").categoria)
        assertNull(r.getValue("venta").parId)
        assertEquals(Categoria.INTERESES, r.getValue("dividendo").categoria)
        assertEquals(Categoria.INTERESES, r.getValue("intereses").categoria)
        assertEquals(Categoria.INVERSION, r.getValue("saveback").categoria)
        assertEquals(Categoria.INVERSION, r.getValue("redondeo").categoria)
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("sale").categoria)
        val p1 = Totales.delMes(r.values.toList(), cuentas, Vista.P1, octubre)
        assertEquals(Dinero(1_133), p1.ingresos)
        assertEquals(Dinero(223), p1.invertido)
        assertTrue(Categorizador.esInversionPorTexto(r.getValue("venta")))
        assertEquals(Categoria.INVERSION, categoria("VERKAUF IE00B4L5Y983", 20_000, trAna))
        assertEquals(Categoria.INVERSION, categoria("Sell trade IE00B4L5Y983", 20_000, trAna))
    }

    @Test
    fun laDevolucionDeUnPagoConTarjetaSinComercioBuscaSuGastoPorElImporte() {
        val r = categorizar(
            mov("otro", trAna, "2026-10-02", -1_000, "Transferencia enviada · LUIS"),
            mov("pago", trAna, "2026-10-01", -1_000, "Pago con tarjeta · AMAZON"),
            mov("devol", trAna, "2026-10-05", 1_000, "Devolución de un pago con tarjeta"),
        )
        assertEquals(Categoria.COMPRAS, r.getValue("devol").categoria)
        assertEquals(Devoluciones.parId(r.getValue("pago")), r.getValue("devol").parId)
        assertEquals("", Devoluciones.comercio(r.getValue("devol")))
        // De menos no: sin comercio, solo el mismo importe.
        val parcial = categorizar(
            mov("pago", trAna, "2026-10-01", -3_000, "Pago con tarjeta · ZARA"),
            mov("devol", trAna, "2026-10-05", 1_000, "Devolución de un pago con tarjeta"),
        )
        assertEquals(Devoluciones.parId(null), parcial.getValue("devol").parId)
        // Sin su gasto, resta de compras como devolución sin gasto conocido: no es un ingreso.
        val sola = categorizar(mov("devol", trAna, "2026-10-05", 1_000, "Devolución de un pago con tarjeta")).getValue("devol")
        assertEquals(Categoria.COMPRAS, sola.categoria)
        assertEquals(Devoluciones.parId(null), sola.parId)
        assertTrue(Devoluciones.esDevolucion(sola))
        val totales = Totales.delMes(listOf(sola), cuentas, Vista.P1, octubre)
        assertEquals(Dinero.CERO, totales.gastos)
        assertEquals(Dinero(1_000), totales.ingresosPorCategoria[Categoria.COMPRAS])
    }

    // ---- 6. Palabras clave cortas que aciertan con nombres ----

    @Test
    fun enUnaTransferenciaLasPalabrasCorrientesNoAciertanConUnNombre() {
        assertEquals(Categoria.RESTAURANTES, categoria("TRANSFERENCIA A FAVOR DE ANA CENA DIA 12"))
        assertEquals(Categoria.OTROS_GASTOS, categoria("TRANSFERENCIA A FAVOR DE LUZ MARIA PEREZ"))
        assertEquals(Categoria.OTROS_GASTOS, categoria("TRANSF. A FAVOR DE DOLORES DIA"))
        assertEquals(Categoria.REGALOS, categoria("RECIBO REGALO DE CUMPLEANOS DIA DEL PADRE"))
        // El nombre que da el banco aparte no cuenta: solo el concepto.
        assertEquals(Categoria.DEPORTE, categoria("TRANSFERENCIA A FAVOR DE LUIS GARCIA PADEL", contraparte = "LUIS GARCIA"))
        assertEquals(Categoria.OTROS_INGRESOS, categoria("Transferencia recibida · LUZ MARIA ROPA", 7_000, trAna))
        assertEquals(Categoria.OTROS_GASTOS, categoria("TRANSFERENCIA A FAVOR DE ANA", contraparte = "ANA LUZ ROPA"))
        // Salvo los organismos y las empresas que dicen de qué es el dinero.
        assertEquals(Categoria.AYUDAS, categoria("TRANSFERENCIA RECIBIDA", 80_000, contraparte = "TESORERIA GENERAL DE LA SEGURIDAD SOCIAL"))
        assertEquals(Categoria.IMPUESTOS, categoria("TRANSFERENCIA EMITIDA", contraparte = "AGENCIA TRIBUTARIA"))
        // Como comercio sí cuentan: detrás de «COMPRA TARJ.», «PAGO MOVIL» o «Pago con tarjeta ·».
        assertEquals(Categoria.SUPERMERCADO, categoria("COMPRA TARJ. 5402XXXX DIA 4521 ZARAGOZA"))
        assertEquals(Categoria.SUPERMERCADO, categoria("PAGO MOVIL EN DIA %ESTRELLA"))
        assertEquals(Categoria.SUPERMERCADO, categoria("Pago con tarjeta · DIA", cuenta = trAna))
        assertEquals(Categoria.OCIO, categoria("COMPRA TARJ. CUPON ONCE"))
        assertEquals(Categoria.SUMINISTROS, categoria("RECIBO LUZ ENERGIA INVENTADA"))
        // Un Bizum sigue yendo a Bizum diga lo que diga.
        assertEquals(Categoria.BIZUM, categoria("BIZUM A FAVOR DE LUZ MARIA CENA"))
        // Una palabra vuestra se busca en todo, también en el nombre: la habéis puesto para eso.
        val reglas = ReglasIniciales.reglas + propia("luz maria", Categoria.HOGAR)
        assertEquals(
            Categoria.HOGAR,
            categorizar(mov("m", conjunta, "2026-10-01", -5_000, "TRANSFERENCIA A FAVOR DE LUZ MARIA PEREZ"), reglas = reglas).getValue("m").categoria,
        )
    }

    @Test
    fun frasesTipicasDeLosExtractos() {
        val casos = listOf(
            "COMPRA TARJ. 5402XXXX TALLER DE CERAMICA" to Categoria.COMPRAS,
            "COMPRA TARJ. 5402XXXX TALLER MECANICO HNOS PEREZ" to Categoria.COCHE,
            "COMPRA TARJ. 5402XXXX TALLERES GARCIA" to Categoria.COCHE,
            "COMPRA TARJ. 5402XXXXXXXX1234 E.S. CARREFOUR ZARAGOZA" to Categoria.COCHE,
            "RECIBO PRESTAMO PERSONAL IBERCAJA" to Categoria.COMISIONES,
            "LIQUIDACION PRESTAMO 0012345" to Categoria.VIVIENDA,
            "RECIBO PRESTAMO HIPOTECARIO" to Categoria.VIVIENDA,
            "RECIBO CETELEM FINANCIACION" to Categoria.COMISIONES,
            "TRANSFERENCIA A FAVOR DE COMUNIDAD PROP C/ MAYOR 3" to Categoria.VIVIENDA,
            "TRANSFERENCIA A FAVOR DE LUIS ALQUILER OCTUBRE" to Categoria.VIVIENDA,
            "RECIBO DIGI SPAIN TELECOM" to Categoria.TELEFONO,
            "COMPRA TARJ. 5402XXXX FARMACIA DEL PARQUE ZOO" to Categoria.SALUD,
            "COMPRA TARJ. 5402XXXX MANGO ZARAGOZA" to Categoria.ROPA,
            "TRANSFERENCIA A FAVOR DE ANA MANGO" to Categoria.OTROS_GASTOS,
            "PAGO MOVIL EN GOOGLE *YOUTUBE" to Categoria.SUSCRIPCIONES,
        )
        for ((texto, esperada) in casos) assertEquals("«$texto»", esperada, categoria(texto))
    }
}
