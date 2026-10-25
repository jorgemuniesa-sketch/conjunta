package es.carteraconjunta.core.notificaciones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.NombreComercio
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.inversiones.ConceptoInversion
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.Persona
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class CapturasYConceptoTest {

    private fun capturada(
        id: String,
        hora: Long,
        fuente: FuenteNotificacion,
        comercio: String?,
        centimos: Long = 1_250,
        clave: String = "k-$id",
        texto: String = "Has pagado 12,50 € en $comercio",
    ) = Capturada(id, clave, hora, fuente.id, TipoNotificacion.PAGO.id, centimos, "EUR", comercio, huella = Capturas.huella(texto))

    // ---- Lo que se guarda ----

    @Test
    fun laMismaNotificacionActualizadaNoSeGuardaDosVeces() {
        val una = capturada("a", 1_000, FuenteNotificacion.TRADE_REPUBLIC, "MERCADONA", clave = "k")
        val otraVez = capturada("b", 5_000, FuenteNotificacion.TRADE_REPUBLIC, "MERCADONA", clave = "k")
        assertEquals(listOf(una), Capturas().anadir(una).anadir(otraVez).entendidas)
        // Otra notificación (otra clave) del mismo importe sí: son dos cafés.
        val otroCafe = capturada("c", 5_000, FuenteNotificacion.TRADE_REPUBLIC, "MERCADONA", clave = "k2")
        assertEquals(2, Capturas().anadir(una).anadir(otroCafe).entendidas.size)
    }

    @Test
    fun dosPagosIgualesConLaMismaClaveYOtroTextoSonDos() {
        // Caso del arreglo: dos viajes de metro de 1,50 € en diez minutos que Trade Republic avisa con la misma clave.
        // Antes se quedaba uno y el segundo movimiento, sin concepto. Con otro texto (otra huella), son dos.
        val ida = capturada("a", 1_000, FuenteNotificacion.TRADE_REPUBLIC, "METRO", 150, clave = "k", texto = "Has pagado 1,50 € en METRO · 8:01")
        val vuelta = capturada("b", 300_000, FuenteNotificacion.TRADE_REPUBLIC, "METRO", 150, clave = "k", texto = "Has pagado 1,50 € en METRO · 8:06")
        assertEquals(listOf(ida, vuelta), Capturas().anadir(ida).anadir(vuelta).entendidas)
        // Sin huella (guardada con una versión anterior) tampoco se juntan por la clave.
        val antigua = ida.copy(huella = null)
        assertEquals(2, Capturas().anadir(antigua).anadir(vuelta.copy(huella = null)).entendidas.size)
        // Lo guardado no lleva el texto, solo su huella.
        assertTrue(Capturas().anadir(ida).aTexto().let { !it.contains("METRO · 8:01") && it.contains(ida.huella!!) })
    }

    @Test
    fun conGooglePayDosCafesSonDosAunqueCadaUnoSeAviseEnLasDosApps() {
        val walletUno = capturada("w1", 1_000, FuenteNotificacion.GOOGLE_WALLET, "Cafetería", 250)
        val trUno = capturada("t1", 2_000, FuenteNotificacion.TRADE_REPUBLIC, "CAFETERIA", 250, texto = "uno")
        val walletDos = capturada("w2", 120_000, FuenteNotificacion.GOOGLE_WALLET, "Cafetería", 250)
        // El primero ya junta las dos apps: el segundo café, del que solo avisa Google Wallet, no se mete en él.
        val juntas = Capturas().anadir(walletUno).anadir(trUno).anadir(walletDos).entendidas
        assertEquals(listOf("t1", "w2"), juntas.map { it.id })
        // Y cuando avisa Trade Republic del segundo, se junta con el suyo.
        val trDos = capturada("t2", 121_000, FuenteNotificacion.TRADE_REPUBLIC, "CAFETERIA", 250, texto = "dos")
        assertEquals(listOf("t1", "t2"), Capturas().anadir(walletUno).anadir(trUno).anadir(walletDos).anadir(trDos).entendidas.map { it.id })
    }

    @Test
    fun dosPlanesQueSeEjecutanALaVezSonDosAunqueTradeRepublicSustituyaLaNotificacion() {
        // Dos planes de 30 € el mismo viernes: Trade Republic avisa del segundo sustituyendo la notificación del primero
        // (la misma clave), sin nombre del ETF. Son dos ejecuciones y dos movimientos.
        fun plan(id: String, hora: Long) = Capturada(id, "k-tr", hora, FuenteNotificacion.TRADE_REPUBLIC.id, TipoNotificacion.PLAN.id, 3_000, "EUR")
        val primero = plan("p1", 1_000)
        val segundo = plan("p2", 3_000)
        val capturas = Capturas().anadir(primero).anadir(segundo)
        assertEquals(listOf(primero, segundo), capturas.entendidas)
        // La misma que Android vuelve a dar (mismo id) sigue sin repetirse.
        assertEquals(capturas, capturas.anadir(segundo))

        val dia = LocalDate.of(1970, 1, 1)
        val libres = listOf(EmparejarNotificaciones.Libre("tr", "m1", dia, -3_000), EmparejarNotificaciones.Libre("tr", "m2", dia, -3_000))
        assertEquals(setOf("m1", "m2"), EmparejarNotificaciones.emparejar(capturas.entendidas, libres).map { it.movimiento.id }.toSet())
    }

    @Test
    fun unPagoActualizadoMuchoDespuesConOtroComercioEsOtroPago() {
        val una = capturada("a", 1_000, FuenteNotificacion.TRADE_REPUBLIC, "MERCADONA", clave = "k")
        val luego = capturada("b", 1_000 + 11 * 60_000L, FuenteNotificacion.TRADE_REPUBLIC, "MERCADONA", clave = "k")
        assertEquals(2, Capturas().anadir(una).anadir(luego).entendidas.size)
        val otroComercio = capturada("c", 5_000, FuenteNotificacion.TRADE_REPUBLIC, "LIDL", clave = "k")
        assertEquals(2, Capturas().anadir(una).anadir(otroComercio).entendidas.size)
    }

    @Test
    fun elMismoPagoAvisadoPorLasDosAppsSeQuedaEnUnoConElComercioDeTradeRepublic() {
        val wallet = capturada("w", 1_000, FuenteNotificacion.GOOGLE_WALLET, "Mercadona Valencia")
        val tr = capturada("t", 61_000, FuenteNotificacion.TRADE_REPUBLIC, "MERCADONA")
        val juntas = Capturas().anadir(wallet).anadir(tr).entendidas
        assertEquals(1, juntas.size)
        assertEquals("t", juntas.single().id)
        assertEquals("MERCADONA", juntas.single().comercio)
        assertEquals(1_000L, juntas.single().hora)
        // Si Trade Republic no dice el comercio, se queda el de Google Wallet.
        val sinComercio = capturada("t", 61_000, FuenteNotificacion.TRADE_REPUBLIC, null)
        assertEquals("Mercadona Valencia", Capturas().anadir(sinComercio).anadir(wallet).entendidas.single().comercio)
        // A más de diez minutos son dos pagos.
        val luego = capturada("t", 1_000 + 11 * 60_000L, FuenteNotificacion.TRADE_REPUBLIC, "MERCADONA")
        assertEquals(2, Capturas().anadir(wallet).anadir(luego).entendidas.size)
    }

    @Test
    fun lasQueNoSeEntendieronSeVuelvenALeerConLasReglasDeAhora() {
        val antes = Capturas()
            .anadirSinEntender("Comercio Inventado · Gastaste 21,78 € en Comercio Inventado", FuenteNotificacion.TRADE_REPUBLIC, 1_000L)
            .anadirSinEntender("Algo raro · 3,00 € zzz", FuenteNotificacion.TRADE_REPUBLIC, 2_000L)
        val despues = antes.releer()
        val una = despues.entendidas.single()
        assertEquals(TipoNotificacion.PAGO.id, una.tipo)
        assertEquals(2_178L, una.centimos)
        assertEquals("Comercio Inventado", una.comercio)
        assertEquals(1_000L, una.hora)
        // La que sigue sin entenderse se queda, con su texto.
        assertEquals(listOf("Algo raro · 3,00 € zzz"), despues.sinEntender.map { it.texto })
        // Volver a leer no la añade otra vez, ni después de usarla.
        assertEquals(despues, despues.releer())
        val usada = despues.sinUsadas(setOf(una.id))
        assertTrue(usada.anadirSinEntender("Comercio Inventado · Gastaste 21,78 € en Comercio Inventado", FuenteNotificacion.TRADE_REPUBLIC, 1_000L)
            .releer().entendidas.isEmpty())
    }

    @Test
    fun seBorranALosSesentaDiasYAlUsarseYCabeUnMaximo() {
        val dia = 86_400_000L
        val vieja = capturada("vieja", 0, FuenteNotificacion.TRADE_REPUBLIC, "A")
        val nueva = capturada("nueva", 30 * dia, FuenteNotificacion.TRADE_REPUBLIC, "B")
        val capturas = Capturas().anadir(vieja).anadir(nueva).anadirSinEntender("Algo: 3,00 €", FuenteNotificacion.TRADE_REPUBLIC, 0)
        val limpias = capturas.limpiar(61 * dia)
        assertEquals(listOf("nueva"), limpias.entendidas.map { it.id })
        assertEquals(emptyList<SinEntender>(), limpias.sinEntender)
        val usada = limpias.sinUsadas(setOf("nueva"))
        assertEquals(emptyList<Capturada>(), usada.entendidas)
        // Si Android la vuelve a dar (sigue en la barra), no se guarda otra vez.
        assertEquals(emptyList<Capturada>(), usada.anadir(nueva).entendidas)

        var muchas = Capturas()
        repeat(Capturas.MAX_ENTENDIDAS + 5) { muchas = muchas.anadir(capturada("n$it", it.toLong(), FuenteNotificacion.TRADE_REPUBLIC, "X", centimos = it + 1L)) }
        assertEquals(Capturas.MAX_ENTENDIDAS, muchas.entendidas.size)
        assertEquals("n5", muchas.entendidas.first().id)
    }

    @Test
    fun seGuardaYSeLeeIgualYLoQueNoSeEntiendeEsVacio() {
        val capturas = Capturas()
            .anadir(capturada("a", 1_000, FuenteNotificacion.TRADE_REPUBLIC, "MERCADONA"))
            .anadirSinEntender("Movimiento: 3,00 €", FuenteNotificacion.TRADE_REPUBLIC, 2_000)
            .leida(FuenteNotificacion.GOOGLE_WALLET, 3_000)
        assertEquals(capturas, Capturas.deTexto(capturas.aTexto()))
        assertEquals(Capturas(), Capturas.deTexto("no es json"))
        assertEquals(Capturas(), Capturas.deTexto(null))
        // La última leída no va hacia atrás.
        assertEquals(3_000L, capturas.leida(FuenteNotificacion.TRADE_REPUBLIC, 2_500).ultima)
    }

    @Test
    fun elConceptoPuestoViajaSinElTexto() {
        val puesto = ConceptoPuesto("Pago con tarjeta · MERCADONA", 1_000, "tr", "pago")
        assertEquals(puesto, ConceptoPuesto.deTexto(puesto.aTexto()))
        assertNull(ConceptoPuesto.deTexto("{}"))
        assertEquals("notificaciones.mov:cta-1|h:abc", ConceptoPuesto.id("cta-1", "h:abc"))
        assertEquals("cta-1" to "h:abc|x", ConceptoPuesto.movimientoDe("cta-1|h:abc|x"))
        assertNull(ConceptoPuesto.movimientoDe("sin-barra"))
    }

    // ---- El concepto que se escribe, y que el resto de la app ya entiende ----

    private fun leida(tipo: TipoNotificacion, comercio: String?, isin: String? = null, part: String? = null, precio: String? = null) =
        NotificacionLeida(FuenteNotificacion.TRADE_REPUBLIC, tipo, Dinero(2_500), "EUR", comercio, isin, part?.let(::BigDecimal), precio?.let(::BigDecimal))

    private val cuenta = Cuenta(
        id = "cta-tr", banco = "Trade Republic", pais = "DE", nombre = "Cuenta", ibanUltimos4 = "0000", moneda = "EUR",
        titular = Titular.P1, conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
        estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "h",
    )

    private fun categoria(descripcion: String, centimos: Long): Categoria? {
        val m = Movimiento("cta-tr", "m", LocalDate.parse("2026-10-10"), Dinero(centimos), descripcion, null, OrigenMovimiento.BANCO, null, null, null)
        return Categorizador.aplicar(listOf(m), listOf(cuenta), emptyList(), ReglasIniciales.reglas).single().categoria
    }

    @Test
    fun conceptosYSuCategoria() {
        val pago = ConceptoDeNotificacion.de(leida(TipoNotificacion.PAGO, "MERCADONA"))
        assertEquals("Pago con tarjeta · MERCADONA", pago)
        assertEquals(Categoria.SUPERMERCADO, categoria(pago, -1_250))
        assertEquals("Mercadona", NombreComercio.de(pago)?.nombre)
        // Un comercio que no se conoce es un pago con tarjeta: compras.
        assertEquals(Categoria.COMPRAS, categoria(ConceptoDeNotificacion.de(leida(TipoNotificacion.PAGO, "Tienda Lunares")), -1_250))
        assertEquals(Categoria.COMPRAS, categoria(ConceptoDeNotificacion.de(leida(TipoNotificacion.PAGO, null)), -1_250))
        assertEquals("Devolución · ZARA", ConceptoDeNotificacion.de(leida(TipoNotificacion.DEVOLUCION, "ZARA")))
        assertEquals(Categoria.EFECTIVO, categoria(ConceptoDeNotificacion.de(leida(TipoNotificacion.RETIRADA, null)), -5_000))
        assertEquals(Categoria.INTERESES, categoria(ConceptoDeNotificacion.de(leida(TipoNotificacion.INTERESES, null)), 312))
    }

    @Test
    fun unPlanConSuEtfVaAInversionYAEseEtf() {
        val plan = ConceptoDeNotificacion.de(leida(TipoNotificacion.PLAN, "iShares Core MSCI World", "IE00B4L5Y983", "0.270833", "92.31"))
        assertEquals("Plan de inversión · IE00B4L5Y983 iShares Core MSCI World, 0,270833 participaciones a 92,31 €", plan)
        assertEquals(Categoria.INVERSION, categoria(plan, -2_500))
        val leido = ConceptoInversion.leer(plan, null)
        assertEquals(listOf("IE00B4L5Y983"), leido.isins)
        assertEquals(ConceptoInversion.Tipo.PLAN, leido.tipo)
        assertEquals(0, BigDecimal("0.270833").compareTo(leido.participaciones))
        assertEquals(0, BigDecimal("92.31").compareTo(leido.precio))
        assertEquals("iShares Core MSCI World", leido.nombre)

        val compra = ConceptoDeNotificacion.de(leida(TipoNotificacion.COMPRA, "Vanguard FTSE All-World"))
        assertEquals("Compra de valores · Vanguard FTSE All-World", compra)
        assertEquals(Categoria.INVERSION, categoria(compra, -31_660))
        assertTrue(ConceptoDeNotificacion.de(leida(TipoNotificacion.PAGO, "x".repeat(300))).length <= ConceptoDeNotificacion.MAX)
    }
}
