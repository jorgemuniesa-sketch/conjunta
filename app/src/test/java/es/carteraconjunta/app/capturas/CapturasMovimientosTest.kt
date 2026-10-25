package es.carteraconjunta.app.capturas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.core.modelo.Categoria
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import es.carteraconjunta.app.notificaciones.notificaciones
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.LectorNotificaciones
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de lo que la pestaña Movimientos tiene además de la lista, el buscador y el análisis: el detalle de un
 * movimiento, crear una regla con su comercio, la bandeja «Por revisar», los movimientos de una categoría o de un
 * comercio y el resumen del año. Con los datos inventados de [DatosCapturas], ya clasificados como los clasifica la app.
 * Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasMovimientosTest : CapturasBase() {

    /**
     * Los datos de siempre, pasados por el categorizador: así cada movimiento tiene su motivo de verdad. Con
     * [conExtracto], además los movimientos de [sembrarExtracto].
     */
    private fun datos(conExtracto: Boolean = false) {
        configurar()
        sembrar()
        if (conExtracto) sembrarExtracto()
        runBlocking { app.alCambiarMovimientos() }
    }

    @Test
    fun detalleDeUnMovimiento() {
        datos()
        escena {
            pestana("Movimientos")
            esperar("sin saber de qué", subcadena = true)
            foto("movimientos-con-por-revisar")
            pulsar("Restaurante Casa Pascual", enLista = true)
            esperar("Categoría")
            foto("movimientos-detalle")
            pulsar("Categoría")
            esperar("Bizum")
            foto("movimientos-detalle-categorias")
        }
        escena {
            pestana("Movimientos")
            pulsar("Traspaso a Cuenta de Casa", enLista = true)
            esperar("Es un traspaso con", subcadena = true)
            foto("movimientos-detalle-traspaso")
        }
        escena {
            // Las compras del plan de Luis son de los lunes de septiembre: la primera «Sin concepto» es la más reciente.
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            // Hasta que llegan los movimientos de septiembre se siguen viendo los de octubre.
            esperar("Nomina Talleres del Ebro", enLista = true)
            pulsar("Sin concepto", enLista = true)
            esperar("ETF comprado")
            foto("movimientos-detalle-compra")
        }
    }

    @Test
    fun reglaConUnComercio() {
        datos(conExtracto = true)
        escena {
            pestana("Movimientos")
            pulsar("Artesania el Torno", enLista = true)
            pulsar("Crear una regla con este comercio")
            esperar("Regla nueva")
            foto("movimientos-regla")
            pulsar("Regalos y donaciones")
            esperar("pasan a Regalos y donaciones", subcadena = true)
            foto("movimientos-regla-con-categoria", alta = true)
        }
    }

    /**
     * Un extracto como los de verdad, con los formatos de Ibercaja: todo cae solo en su categoría, el Bizum que entra va
     * a Bizum y resta de lo gastado, y lo único sin saber (una transferencia sin concepto) enseña su IBAN.
     */
    @Test
    fun todoEnSuCategoria() {
        datos(conExtracto = true)
        escena {
            pestana("Movimientos")
            esperar("Bar la Esquina", enLista = true)
            foto("movimientos-extracto", alta = true)
            pulsar("Bizum de Marta Gil", enLista = true)
            esperar("Es un Bizum: todos van a Bizum")
            foto("movimientos-detalle-bizum")
        }
        escena {
            pestana("Movimientos")
            pulsar("Transferencia enviada · ES91 2100 0418 4502 0005 1332", enLista = true)
            esperar("Categoría")
            foto("movimientos-detalle-sin-concepto")
        }
        escena {
            // Poner a mano la categoría de un comercio que la app no conocía: lo aprende para los siguientes.
            pestana("Movimientos")
            pulsar("Artesania el Torno", enLista = true)
            pulsar("Categoría")
            esperar("Bizum")
            pulsar("Regalos y donaciones")
            esperar("A partir de ahora", subcadena = true)
            foto("movimientos-regla-aprendida")
            // Se deshace y se vuelve a la automática para que la pasada en oscuro empiece igual.
            pulsar("Deshacer")
            pulsar("Volver a automática")
            esperar("Automática: pago con tarjeta en un comercio que no se conoce")
        }
    }

    /** Las palabras clave: primero las vuestras (una aprendida de un cambio a mano) y unas pocas de las de fábrica. */
    @Test
    fun palabrasClave() {
        datos(conExtracto = true)
        runBlocking {
            val repo = app.movimientos
            val id = app.db.movimientos().movimientos().first { it.description == "COMPRA TARJ. 5402XXXX ARTESANIA EL TORNO" }.id
            repo.ponerManual(DatosCapturas.CASA, id, Categoria.REGALOS)
            repo.aprender(DatosCapturas.CASA, id, Categoria.REGALOS)
            app.alCambiarMovimientos()
        }
        escena {
            pestana("Movimientos")
            pulsar("Palabras clave", enLista = true)
            esperar("mercadona")
            foto("movimientos-palabras-clave-arriba")
            arriba("artesania el torno", enLista = true)
            arriba("Regalos y donaciones")
            foto("movimientos-palabras-clave-regalos")
        }
    }

    /** Los movimientos del extracto, inventados, en la cuenta de casa: de hoy y de ayer, para que salgan arriba. */
    private fun sembrarExtracto() = runBlocking {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        var n = 0
        fun mov(dias: Long, centimos: Long, texto: String, contraparte: String? = null, codigo: String? = null) = MovimientoE(
            DatosCapturas.CASA, "extracto-${n++}", hoy.minusDays(dias).toString(), centimos, texto, contraparte, "banco",
            null, null, null, ahora, "movil-capturas", bankCode = codigo,
        )
        app.db.bancos().guardarMovimientos(
            listOf(
                mov(0, -4_000, "PAGO MOVIL EN BAR LA ESQUINA"),
                mov(0, 2_000, "BIZUM DE MARTA GIL", contraparte = "MARTA GIL"),
                mov(0, -3_215, "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"),
                mov(0, -1_499, "PAYPAL *NETFLIX 35314369001"),
                mov(0, -2_450, "COMPRA TARJ. 5402XXXX ARTESANIA EL TORNO"),
                mov(1, -5_620, "RECIBO IBERDROLA CLIENTES SAU", codigo = "PMNT/IDDT: RECIBO IBERDROLA CLIENTES SAU"),
                mov(1, -4_850, "COMPRA TARJ. 5402XXXX PLENOIL ZARAGOZA"),
                mov(1, -2_390, "COMPRA INTERNET EN AMAZON.ES"),
                mov(1, -26_000, "", contraparte = "ES91 2100 0418 4502 0005 1332", codigo = "PMNT/ICDT: TRANSFERENCIA EMITIDA"),
                mov(1, -1_275, "COMPRA TARJ. FARMACIA LDO PEREZ"),
                mov(1, -300, "COMISION MANTENIMIENTO"),
                mov(2, -1_800, "PAGO MOVIL EN ARTESANIA EL TORNO"),
            ),
        )
    }

    @Test
    fun porRevisar() {
        datos()
        escena {
            pestana("Movimientos")
            pulsarLoQueContiene("sin saber de qué")
            esperar("Por revisar")
            // Casi todo cae solo en su categoría: queda lo que Luis manda a la cuenta de casa desde la suya.
            esperar("Transferencia de Luis Gastos de Casa")
            foto("movimientos-por-revisar", alta = true)
            pulsar("Transferencia de Luis Gastos de Casa")
            esperar("Es otros ingresos, dejarlo así")
            pulsar("Traspaso")
            esperar("pasan a Traspaso", subcadena = true)
            foto("movimientos-por-revisar-regla", alta = true)
        }
    }

    /**
     * Cada cifra de «Este mes» de Inicio abre sus movimientos: la tarjeta, los gastos (con lo que suma cada categoría),
     * los ingresos, cómo sale el ahorro (y, desde él, lo que no cuenta) y lo invertido por cuenta y por ETF.
     */
    @Test
    fun lasCifrasDeEsteMes() {
        datos()
        // Este mes aún no ha pasado ningún lunes del plan de Luis: se le añade una compra del plan de hoy y otra suelta,
        // aún sin ETF, para que haya algo invertido que abrir.
        runBlocking {
            DatosCapturas.conCompraSinAsignar(app)
            val hoy = AppConjunta.hoyMadridFecha()
            val ahora = System.currentTimeMillis()
            app.db.bancos().guardarMovimientos(
                listOf(MovimientoE(DatosCapturas.BROKER, "cap-este-mes-plan", hoy.toString(), -5_000, "", null, "banco", "inversion", "auto", null, ahora, "movil-capturas")),
            )
            app.db.cartera().guardarCompras(
                listOf(CompraE("cap-este-mes-plan", "p2", "IE00B4L5Y983", null, hoy.toString(), 5_000, null, null, null, "plan", ahora, "movil-capturas")),
            )
        }
        escena {
            esperar("Este mes")
            arriba("Este mes")
            foto("inicio-este-mes")
            pulsar("Gastos")
            esperar("Gastos por categoría")
            foto("este-mes-gastos", alta = true)
        }
        escena {
            esperar("Este mes")
            pulsar("Ingresos")
            esperar("Ingresos por categoría")
            foto("este-mes-ingresos", alta = true)
        }
        escena {
            esperar("Este mes")
            pulsar("Ahorro")
            esperar("Cómo sale")
            foto("este-mes-ahorro", alta = true)
            pulsar("Traspasos entre cuentas")
            esperar("Dinero que pasa de una cuenta a otra", subcadena = true)
            foto("este-mes-traspasos")
        }
        escena {
            esperar("Este mes")
            pulsar("Invertido")
            esperar("Por cuenta")
            foto("este-mes-invertido", alta = true)
        }
        escena {
            // El mismo resumen en el análisis del mes, con sus cifras que se tocan.
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Análisis")
            esperar("Gastos del mes", enLista = false)
            arriba("Gastos del mes")
            foto("movimientos-analisis-resumen")
            // Los presupuestos: el gasto del día a día, con lo que lo mide, y lo que se dice si no hay más.
            esperar("Gasto del día a día")
            arriba("Gasto del día a día")
            foto("movimientos-analisis-dia-a-dia")
            // En una vista sin presupuestos, el día a día se mide contra lo habitual y debajo se dice.
            pulsar("Ana")
            esperar("Gasto del día a día")
            arriba("Gasto del día a día")
            foto("movimientos-analisis-dia-a-dia-sin-presupuestos")
        }
    }

    /**
     * Los gastos del mes con más Bizum recibido que enviado: lo que sobra resta del total sin salir de ninguna categoría y
     * la leyenda del donut acaba con la fila «Bizum recibido», en negativo, para que cuadre con el centro.
     */
    @Test
    fun gastosConBizumRecibido() {
        datos()
        runBlocking {
            val hoy = AppConjunta.hoyMadridFecha()
            app.db.bancos().guardarMovimientos(
                listOf(
                    MovimientoE(
                        DatosCapturas.NOMINA, "cap-bizum-recibido", hoy.toString(), 4_500, "BIZUM DE LUCIA CUMPLE", null, "banco",
                        null, null, null, System.currentTimeMillis(), "movil-capturas",
                    ),
                ),
            )
            app.alCambiarMovimientos()
        }
        escena {
            esperar("Este mes")
            pulsar("Gastos")
            esperar("Gastos por categoría")
            esperar("Bizum recibido")
            foto("este-mes-gastos-bizum", alta = true)
        }
    }

    @Test
    fun delAnalisisALosMovimientos() {
        datos()
        escena {
            // En septiembre, que está entero.
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            foto("movimientos-analisis-con-ano")
            // Hogar no tiene presupuesto: su primera fila que se puede tocar es la del reparto de gastos.
            pulsar("Hogar")
            esperar("Septiembre de 2026 · Total")
            esperar("IKEA", enLista = true)
            foto("movimientos-categoria-del-mes", alta = true)
        }
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            // Lo de arriba (los presupuestos, los gráficos) llega poco a poco y mueve lo de abajo: la foto le da tiempo.
            esperar("Suscripciones y recibos")
            arriba("Dónde más gastáis")
            foto("movimientos-analisis-comercios")
            pulsar("Alquiler Vivienda")
            esperar("Septiembre de 2026 · Total")
            esperar("1 movimiento")
            foto("movimientos-comercio-del-mes")
        }
    }

    /**
     * La pantalla de una categoría con una devolución: la cifra grande es la del análisis, con lo devuelto restado. La
     * compra de IKEA del mes anterior va puesta aquí: los datos de siempre cambian con el mes en que se pasa la prueba, y
     * en algunos el mes anterior no tiene ningún gasto de Hogar (pasada en agosto, septiembre o noviembre de 2026, por
     * ejemplo). Entonces lo devuelto no tenía de qué restar, contaba como ingreso de Hogar (es la regla) y no salía
     * «devuelto».
     */
    @Test
    fun categoriaConDevolucion() {
        datos()
        runBlocking {
            val finDelAnterior = AppConjunta.hoyMadridFecha().withDayOfMonth(1).minusDays(1)
            app.db.bancos().guardarMovimientos(
                listOf(
                    MovimientoE(
                        DatosCapturas.CASA, "compra-ikea", finDelAnterior.withDayOfMonth(10).toString(), -4_590, "IKEA",
                        null, "banco", null, null, null, System.currentTimeMillis(), "movil-capturas",
                    ),
                    MovimientoE(
                        DatosCapturas.CASA, "devolucion-ikea", finDelAnterior.toString(), 1_000, "DEVOLUCION COMPRA TARJ. IKEA",
                        null, "banco", null, null, null, System.currentTimeMillis(), "movil-capturas",
                    ),
                ),
            )
            app.alCambiarMovimientos()
        }
        escena {
            pestana("Movimientos")
            esperar("Buscar")
            pulsar("Mes anterior")
            pulsar("Análisis")
            esperar("Dónde más gastáis")
            pulsar("Hogar")
            esperar("devuelto", subcadena = true)
            foto("movimientos-categoria-con-devolucion")
        }
    }

    @Test
    fun resumenDelAno() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("Análisis")
            pulsar("Resumen de 2026")
            esperar("Categorías del año")
            foto("movimientos-resumen-anual", alta = true)
            // Un toque en las barras de julio (el séptimo de doce meses) enseña sus cifras.
            pantalla.onNode(hasContentDescription("Ingresos y gastos de cada mes", substring = true))
                .performTouchInput { click(Offset(width * 6.5f / 12f * 0.9f, height / 2f)) }
            esperar("Ver el mes")
            arriba("Mes a mes")
            foto("movimientos-resumen-anual-mes")
            arriba("Media mensual")
            foto("movimientos-resumen-anual-categorias")
            pulsar("2025")
            esperar("Ahorro de 2025")
            foto("movimientos-resumen-anual-2025")
        }
    }

    // ---- Mejoras de octubre ----

    /**
     * Las dos salidas sin concepto de Trade Republic (un Bizum enviado desde allí no deja notificación) y las compras
     * supuestas de un comercio que se repite y de una compra grande, además de lo que la app no sabe de qué es. También
     * con la letra al 130 %.
     */
    private fun conSinConceptoYCompras() = runBlocking {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        fun mov(cuenta: String, id: String, dias: Long, centimos: Long, texto: String) = MovimientoE(
            cuenta, id, hoy.minusDays(dias).toString(), centimos, texto, null, "banco", null, null, null, ahora, "movil-capturas",
        )
        app.db.bancos().guardarMovimientos(
            listOf(
                mov(DatosCapturas.BROKER, "cap-sin-1", 1, -2_500, ""),
                mov(DatosCapturas.BROKER, "cap-sin-2", 3, -1_200, ""),
                mov(DatosCapturas.CASA, "cap-sup-1", 2, -1_850, "COMPRA TARJ. 5402XXXX ZOQUETE INVENTADO 02/10"),
                mov(DatosCapturas.CASA, "cap-sup-2", 9, -2_240, "PAGO MOVIL EN ZOQUETE INVENTADO"),
                mov(DatosCapturas.CASA, "cap-sup-3", 5, -6_490, "COMPRA TARJ. 5402XXXX ROLDAN Y GIL"),
            ),
        )
        app.alCambiarMovimientos()
    }

    @Test
    fun porRevisarConSinConceptoYComprasSupuestas() {
        datos()
        conSinConceptoYCompras()
        escena {
            pestana("Movimientos")
            // La fila de la lista dice aparte las compras supuestas, que ya cuentan en compras.
            esperar("compras supuestas", subcadena = true)
            foto("movimientos-fila-por-revisar")
            pulsarLoQueContiene("sin saber de qué")
            esperar("Compras supuestas", enLista = true)
            foto("movimientos-por-revisar-todo", alta = true)
        }
        escena(contenido = { LetraGrande { PantallaPrincipal(app) } }) {
            pestana("Movimientos")
            pulsarLoQueContiene("sin saber de qué")
            esperar("Es un Bizum", enLista = true)
            arriba("Sin concepto")
            foto("movimientos-por-revisar-sin-concepto-130")
        }
    }

    /** En el móvil de Luis, una salida de su Trade Republic con la notificación de su importe de hace ocho días. */
    @Test
    fun detalleConUnaNotificacionEnEspera() {
        datos()
        app.preferencias.guardarPrimerArranque(Persona.P2, "Ana", "Luis")
        runBlocking {
            val hoy = AppConjunta.hoyMadridFecha()
            app.db.bancos().guardarMovimientos(
                listOf(
                    MovimientoE(
                        DatosCapturas.BROKER, "cap-espera", hoy.toString(), -1_890, "", null, "banco", null, null, null,
                        System.currentTimeMillis(), "movil-capturas",
                    ),
                ),
            )
            val cuando = hoy.minusDays(8).atTime(18, 5).atZone(ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()
            app.notificaciones.anotar(
                FuenteNotificacion.TRADE_REPUBLIC, "k-libro", cuando,
                LectorNotificaciones.leer(FuenteNotificacion.TRADE_REPUBLIC, "Trade Republic", "Has pagado 18,90\u00A0€ en Casa del Libro"),
            )
            app.alCambiarMovimientos()
        }
        escena {
            pestana("Movimientos")
            pulsar("Sin concepto", enLista = true)
            esperar("¿Es de esta notificación?")
            foto("movimientos-detalle-notificacion-en-espera")
        }
    }

    /** Cambiar a mano una pata de un traspaso: antes se dice cómo quedaría la otra. */
    @Test
    fun cambiarUnaPataDeUnTraspaso() {
        datos()
        escena {
            pestana("Movimientos")
            pulsar("Traspaso a Cuenta de Casa", enLista = true)
            esperar("Es un traspaso con", subcadena = true)
            pulsar("Categoría")
            esperar("Bizum")
            pulsar("Vivienda")
            esperar("Es parte de un traspaso")
            foto("movimientos-detalle-traspaso-pregunta")
        }
    }

    /**
     * Lo que va a una cuenta de fuera de la app (la de la hipoteca, inventada): ponerlo a mano en vivienda aprende la cuenta,
     * y el detalle ofrece crear la regla con ella. Todas las cuentas de la app tienen sus últimas cifras.
     */
    @Test
    fun reglaPorLaCuentaDeDestino() {
        datos()
        runBlocking {
            val broker = app.db.bancos().cuenta(DatosCapturas.BROKER)!!
            app.db.bancos().guardarCuenta(broker.copy(ibanLast4 = "3104"))
            val hoy = AppConjunta.hoyMadridFecha()
            app.db.bancos().guardarMovimientos(
                listOf(
                    MovimientoE(
                        DatosCapturas.CASA, "cap-hipoteca", hoy.minusDays(1).toString(), -40_000, "Transferencia Interna", null, "banco",
                        null, null, null, System.currentTimeMillis(), "movil-capturas", counterpartyAccount = "ES12 2085 0000 0000 0000 4444",
                    ),
                ),
            )
            app.alCambiarMovimientos()
        }
        escena {
            pestana("Movimientos")
            pulsar("Transferencia Interna", enLista = true)
            esperar("Crear una regla con esta cuenta")
            foto("movimientos-detalle-cuenta-de-fuera")
            pulsar("Categoría")
            esperar("Bizum")
            pulsar("Vivienda")
            esperar("A partir de ahora, lo que vaya a la cuenta ···4444 irá a Vivienda")
            foto("movimientos-regla-por-cuenta-aprendida")
            // Se deshace y se vuelve a la automática para que la pasada en oscuro empiece igual.
            pulsar("Deshacer")
            pulsar("Volver a automática")
            esperar("Crear una regla con esta cuenta")
            pulsar("Crear una regla con esta cuenta")
            esperar("Regla nueva")
            foto("movimientos-regla-por-cuenta")
        }
    }

    /**
     * La palabra «Transferencia Interna → Vivienda» que puso el dueño, que encaja con cualquier transferencia: en ámbar en el
     * detalle de la de la hipoteca (inventada), con «Pasar a regla por cuenta», y en *Palabras clave*.
     */
    @Test
    fun palabraQueEncajaConCualquierTransferencia() {
        datos()
        runBlocking {
            val broker = app.db.bancos().cuenta(DatosCapturas.BROKER)!!
            app.db.bancos().guardarCuenta(broker.copy(ibanLast4 = "3104"))
            val hoy = AppConjunta.hoyMadridFecha()
            app.db.bancos().guardarMovimientos(
                listOf(
                    MovimientoE(
                        DatosCapturas.CASA, "cap-hipoteca", hoy.minusDays(1).toString(), -40_000, "Transferencia Interna", null, "banco",
                        null, null, null, System.currentTimeMillis(), "movil-capturas", counterpartyAccount = "ES12 2085 0000 0000 0000 4444",
                    ),
                ),
            )
            app.movimientos.anadirPalabra(Categoria.VIVIENDA, "Transferencia Interna")
            app.alCambiarMovimientos()
        }
        escena {
            pestana("Movimientos")
            pulsar("Transferencia Interna", enLista = true)
            esperar("Pasar a regla por cuenta")
            foto("movimientos-detalle-palabra-generica")
        }
        escena {
            pestana("Movimientos")
            pulsar("Palabras clave", enLista = true)
            esperar("mercadona")
            arriba("Vivienda", enLista = true)
            foto("movimientos-palabras-clave-generica")
        }
    }

    /** Pulsa lo que se puede pulsar y lleva ese trozo de texto (la fila de «por revisar» lleva delante cuántos son). */
    private fun pulsarLoQueContiene(texto: String) {
        val candidatos = pantalla.onAllNodes(hasText(texto, substring = true) and hasClickAction())
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            pantalla.mainClock.advanceTimeByFrame()
            candidatos.fetchSemanticsNodes().isNotEmpty()
        }
        candidatos.onFirst().performClick()
    }
}

/** La letra del móvil al 130 %, como la pone quien la tiene grande en Accesibilidad. */
@Composable
private fun LetraGrande(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
}
