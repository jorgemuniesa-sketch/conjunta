package es.carteraconjunta.app.capturas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.componentes.EsqueletoDePestana
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.SavebackYRedondeos
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Las capturas de la pestaña Cartera y de la pantalla de un ETF, con los datos inventados de [DatosCapturas]: dos ETF,
 * un plan, compras, y, donde toca, una compra sin asignar y un plan detectado. Cómo ejecutarlas, en [CapturasBase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasCarteraTest : CapturasBase() {

    @Test
    fun pestana() {
        configurar()
        sembrar()
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            foto("cartera", alta = true)
            arriba("Vuestros ETF")
            foto("cartera-etf")
            arriba("¿Y si seguimos así?")
            foto("cartera-proyeccion")
            pulsar("30 años")
            pulsar("7\u00A0%")
            arriba("¿Y si seguimos así?")
            foto("cartera-proyeccion-30-anos")
        }
    }

    @Test
    fun cuadrar() {
        configurar()
        sembrar()
        escena {
            pestana("Cartera")
            esperar("Participaciones por cuadrar")
            foto("cartera-con-compras")
            pulsar("Participaciones por cuadrar")
            esperar("Cuadrar con Trade Republic")
            foto("cartera-cuadrar", alta = true)
            escribir(null, "147,05")
            esperar("de las que calculaba la app", subcadena = true)
            foto("cartera-cuadrar-escrito")
        }
    }

    @Test
    fun vistas() {
        configurar()
        sembrar()
        escena {
            pestana("Cartera")
            // La vista elegida se recuerda de una pasada a la siguiente: se empieza siempre por el total.
            esperar("Gestión")
            pulsar("Total")
            esperar("Vuestros ETF")
            pulsar("Luis")
            esperar("ETF de Luis")
            foto("cartera-luis", alta = true)
            pulsar("Ana")
            esperar("ETF de Ana")
            foto("cartera-ana", alta = true)
            pulsar("Conjunta")
            esperar("La cuenta conjunta no tiene ETF")
            foto("cartera-conjunta", alta = true)
        }
    }

    @Test
    fun gestion() {
        configurar()
        sembrar()
        escena {
            irAGestion()
            pulsar("Planes semanales")
            esperar("Luis · MSCI World Acc")
            pulsar("Participaciones de partida")
            esperar("Importar partida y planes")
            arriba("Gestión")
            foto("cartera-gestion-planes-y-partida")
        }
        escena {
            irAGestion()
            pulsar("Compras")
            esperar("Salidas de inversión de Trade Republic", subcadena = true)
            arriba("Compras")
            foto("cartera-compras")
        }
        escena {
            irAGestion()
            pulsar("Extracto de Trade Republic")
            pulsar("Precios")
            esperar("Última lectura:", subcadena = true)
            arriba("Extracto de Trade Republic")
            foto("cartera-gestion-csv-y-precios")
            pulsar("Importar PDF o CSV")
            esperar("¿De quién es el extracto?")
            foto("cartera-importar-csv")
        }
    }

    /**
     * Baja hasta la gestión y espera a que la pantalla se quede quieta (con la foto): un toque dado mientras la pantalla
     * aún se desplaza la para, en vez de pulsar.
     */
    /** Despliega lo pendiente, que sale plegado en una línea («2 cosas por decidir · Ver»). */
    private fun Escena.desplegarLoPendiente() {
        esperar("por decidir · Ver", subcadena = true)
        val linea = pantalla.onAllNodesWithText("por decidir · Ver", substring = true).fetchSemanticsNodes().first()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }
        pulsar(linea)
    }

    private fun Escena.irAGestion() {
        pestana("Cartera")
        esperar("Vuestros ETF")
        arriba("Gestión")
        foto("cartera-gestion")
    }

    /** Abre una sección de la gestión y espera a que acabe de desplegarse (con la foto) antes de tocar nada de dentro. */
    private fun Escena.abrirSeccion(titulo: String, dentro: String) {
        pulsar(titulo)
        esperar(dentro)
        arriba(titulo)
        foto("cartera-gestion-abierta")
    }

    @Test
    fun dialogosDeGestion() {
        configurar()
        sembrar()
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("Añadir ETF")
            fotoDeDialogoConCampos("cartera-anadir-etf")
        }
        escena {
            irAGestion()
            abrirSeccion("Planes semanales", "Añadir plan")
            pulsar("Añadir plan")
            fotoDeDialogoConCampos("cartera-plan-nuevo")
        }
        escena {
            irAGestion()
            abrirSeccion("Participaciones de partida", "Añadir participaciones")
            pulsar("Añadir participaciones")
            fotoDeDialogoConCampos("cartera-participaciones-de-partida")
        }
        escena {
            irAGestion()
            abrirSeccion("Participaciones de partida", "Importar partida y planes")
            pulsar("Importar partida y planes")
            fotoDeDialogoConCampos("cartera-importar-datos-de-partida")
        }
        escena {
            irAGestion()
            abrirSeccion("Planes semanales", "Importar un archivo")
            pulsar("Importar un archivo")
            escribir("Texto", "ETF;IE00BK5BQT80;VWCE;Vanguard FTSE All-World UCITS ETF USD Acc;otro;0,22\nPLAN;p1;IE00BK5BQT80;25;cualquiera;04/01/2027")
            fotoDeDialogoConCampos("cartera-importar-planes")
        }
    }

    @Test
    fun unEtf() {
        configurar()
        sembrar()
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("MSCI World Acc")
            esperar("De cada uno")
            foto("cartera-un-etf", alta = true)
            arriba("Precio")
            foto("cartera-un-etf-precio")
            pulsar("el último año")
            arriba("Precio")
            foto("cartera-un-etf-precio-un-ano")
            arriba("Compras")
            foto("cartera-un-etf-compras")
            pulsar("Borrar")
            esperar("¿Borrar MSCI World Acc?")
            foto("cartera-un-etf-borrar")
        }
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("S&P 500 Acc")
            esperar("De cada uno")
            foto("cartera-otro-etf", alta = true)
            pulsar("Precio a mano")
            fotoDeDialogoConCampos("cartera-un-etf-precio-a-mano")
        }
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("MSCI World Acc")
            esperar("De cada uno")
            pulsar("Editar")
            fotoDeDialogoConCampos("cartera-un-etf-editar")
        }
    }

    /**
     * Lo de la revisión del Tester visual (25/10), con sus cifras inventadas: «Aportado y valor» con la primera foto de
     * antes de tener cartera (0 €) y 30 € aportados, y un plan detectado de cualquier día con tres ETF de nombre largo.
     */
    @Test
    fun revisionTester() {
        configurar()
        escena(contenido = { RevisionTester() }) {
            esperar("Aportado")
            foto("cartera-revision-aportado-y-valor")
            arriba("Planes detectados")
            foto("cartera-revision-planes-detectados")
        }
    }

    @Composable
    private fun RevisionTester() {
        val hoy = java.time.LocalDate.of(2026, 10, 25)
        val dia = { d: Int -> java.time.LocalDate.of(2026, 10, d) }
        val valores = listOf(13 to 0L, 14 to 453_317L, 15 to 455_210L, 16 to 451_980L, 17 to 451_980L, 18 to 451_980L, 19 to 452_640L,
            20 to 455_500L, 21 to 453_120L, 22 to 450_870L, 23 to 452_260L, 24 to 451_741L)
        val datos = es.carteraconjunta.app.cartera.DatosPanel(
            compras = listOf(
                es.carteraconjunta.core.modelo.Compra(
                    "m1", Persona.P1, "IE00B4L5Y983", "plan", dia(20), Dinero(3_000), java.math.BigDecimal("100"), dia(20),
                    java.math.BigDecimal("0.3"), es.carteraconjunta.core.modelo.AsignacionCompra.PLAN,
                ),
            ),
            fotos = valores.map { (d, v) ->
                es.carteraconjunta.core.modelo.Foto(dia(d), Dinero(v), Dinero(if (v == 0L) 0 else if (d < 20) 393_107 else 396_107), Dinero(v), Dinero.CERO, Dinero.CERO, false)
            },
        )
        val puntos = es.carteraconjunta.app.cartera.EstadoCartera.de(datos, emptyList(), emptyList(), hoy, java.time.Instant.parse("2026-10-25T10:00:00Z"))
            .vistas.getValue(es.carteraconjunta.core.modelo.Vista.TOTAL).evolucion
        val fondos = listOf(
            es.carteraconjunta.core.modelo.Fondo("IE000BI8OT95", "MWRD", "Amundi Core MSCI World UCITS ETF Acc", es.carteraconjunta.core.modelo.Indice.WORLD, null),
            es.carteraconjunta.core.modelo.Fondo("IE00B4L5Y983", "EUNL", "iShares Core MSCI World UCITS ETF USD (Acc)", es.carteraconjunta.core.modelo.Indice.WORLD, null),
            es.carteraconjunta.core.modelo.Fondo("IE00B5BMR087", "SXR8", "iShares Core S&P 500 UCITS ETF USD (Acc)", es.carteraconjunta.core.modelo.Indice.SP500, null),
        )
        val plan = es.carteraconjunta.core.modelo.Plan(
            "detectado", Persona.P1, null, Dinero(3_000), es.carteraconjunta.core.modelo.Plan.CUALQUIER_DIA, dia(1).withMonth(8).plusDays(2), null,
            es.carteraconjunta.core.modelo.OrigenPlan.DETECTADO,
        )
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(Espacio.margen),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            es.carteraconjunta.app.cartera.AportadoYValor(puntos, hoy)
            es.carteraconjunta.app.cartera.PlanesDetectados(
                listOf(plan), { "Ana" }, { es.carteraconjunta.app.cartera.OpcionesEtf(fondos = fondos) }, { _, _ -> }, {}, {},
                        salidas = { 12 },
            )
        }
    }

    @Test
    fun conPendientes() {
        configurar()
        sembrar()
        runBlocking {
            DatosCapturas.conPlanDetectado(app)
            DatosCapturas.conCompraSinAsignar(app)
        }
        escena {
            pestana("Cartera")
            desplegarLoPendiente()
            esperar("Planes detectados")
            // Al plan de Luis le falta un ETF que no compre ya otro plan suyo: el S&P 500, propuesto. Su compra suelta no
            // tiene propuesta (tiene dos ETF y ningún cuadre): sus ETF salen como chips.
            esperar("Lo más probable")
            foto("cartera-con-pendientes", alta = true)
            pulsar("Otro ETF")
            esperar("¿Qué ETF compra este plan?")
            foto("cartera-plan-detectado-elegir-etf")
        }
    }

    /**
     * Revisión del tester (A26) y la línea discontinua: Cartera con dos cosas pendientes (un plan detectado y una compra
     * sin ETF), plegadas en una línea debajo del resumen y desplegadas; el aviso de Inicio y los dos gráficos de la
     * cartera, el de Inicio y «Aportado y valor», con el mismo periodo y la misma vista. También con la letra al 130 %.
     */
    @Test
    fun pendientesYAportado() {
        configurar()
        sembrar()
        runBlocking {
            DatosCapturas.conPlanDetectado(app)
            DatosCapturas.conCompraSinAsignar(app)
        }
        for (escala in listOf("", "-letra-130")) {
            escena(contenido = { if (escala.isEmpty()) PantallaPrincipal(app) else LetraGrande { PantallaPrincipal(app) } }) {
                esperar("Pendiente en Cartera")
                foto("a26-inicio$escala")
                pestana("Cartera")
                esperar("Vuestros ETF")
                foto("a26-cartera$escala")
                // Lo pendiente, desplegado ahí mismo.
                pulsar("2 cosas por decidir · Ver")
                esperar("Planes detectados")
                foto("a26-cartera-desplegada$escala")
            }
        }
    }

    /**
     * Compras que van solas a su ETF por su concepto: dos ejecuciones de un plan de un ETF que aún no está en Cartera, una
     * compra suelta del S&P 500 con sus participaciones y su precio, y otra elegida a mano.
     */
    @Test
    fun porElConcepto() {
        configurar()
        sembrar()
        runBlocking { conComprasPorConcepto() }
        escena {
            pestana("Cartera")
            desplegarLoPendiente()
            esperar("ETF por dar de alta")
            foto("cartera-pendiente-etf-nuevo")
            arriba("Vuestros ETF")
            foto("cartera-etf-sin-alta")
            arriba("Gestión")
            pulsar("Compras")
            esperar("Salidas de inversión de Trade Republic", subcadena = true)
            arriba("Compras")
            foto("cartera-compras-motivos")
        }
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("S&P 500 Acc")
            esperar("De cada uno")
            arriba("Compras")
            foto("cartera-un-etf-compras-motivos")
        }
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("MSCI World Acc")
            esperar("De cada uno")
            arriba("Compras")
            foto("cartera-un-etf-compras-plan")
        }
    }

    /**
     * El Saveback y los redondeos de Luis van al MSCI World (mejoras de octubre): su ajuste en los planes, la hoja para
     * elegirlo y las compras, con un Saveback (invertido 0) y un redondeo.
     */
    @Test
    fun savebackYRedondeos() {
        configurar()
        sembrar()
        runBlocking { conSavebackYRedondeo() }
        escena {
            irAGestion()
            abrirSeccion("Planes semanales", "Saveback y redondeos")
            arriba("Saveback y redondeos")
            foto("cartera-saveback-ajuste")
            pulsar("Van a MSCI World Acc")
            esperar("Saveback y redondeos de Luis")
            foto("cartera-saveback-elegir")
        }
        escena {
            irAGestion()
            pulsar("Compras")
            esperar("Saveback: lo regala Trade Republic", subcadena = true)
            arriba("Compras")
            foto("cartera-compras-saveback")
        }
        escena(contenido = { LetraGrande { PantallaPrincipal(app) } }) {
            irAGestion()
            abrirSeccion("Planes semanales", "Saveback y redondeos")
            arriba("Saveback y redondeos")
            pulsar("Van a MSCI World Acc")
            esperar("Saveback y redondeos de Luis")
            foto("cartera-saveback-elegir-letra-130")
        }
    }

    private suspend fun conSavebackYRedondeo() {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        val mundo = "IE00B4L5Y983"
        val dia = hoy.minusDays(3).toString()
        val precio = app.db.cartera().leerPrecios().filter { it.isin == mundo && it.date <= dia }.maxBy { it.date }
        val saveback = SavebackYRedondeos.Saveback(Persona.P2, java.time.LocalDate.parse(dia), Dinero(1_237))
        app.ajustesCompartidos.guardar(SavebackYRedondeos.idEtf(Persona.P2), mundo)
        app.ajustesCompartidos.guardar(saveback.id, "1237")
        app.ajustesCompartidos.asentar()
        app.db.bancos().guardarMovimientos(
            listOf(MovimientoE(DatosCapturas.BROKER, "cap-redondeo", dia, -73L, "Redondeo del plan de inversión", null, "banco", "inversion", "auto", null, ahora, "movil-capturas")),
        )
        fun partes(centimos: Long) = java.math.BigDecimal.valueOf(centimos, 2).divide(java.math.BigDecimal(precio.price), 6, java.math.RoundingMode.HALF_UP).toPlainString()
        app.db.cartera().guardarCompras(
            listOf(
                CompraE(saveback.compraId, "p2", mundo, null, dia, 0, precio.price, precio.date, partes(1_237), "plan", ahora, "movil-capturas"),
                CompraE("cap-redondeo", "p2", mundo, null, dia, 73, precio.price, precio.date, partes(73), "plan", ahora, "movil-capturas"),
            ),
        )
    }

    /**
     * Lo que pide atención arriba de Cartera tras los arreglos de octubre: un posible split del World (su último cierre es
     * la décima parte del anterior) y un plan dado de alta a mano que lleva semanas sin ejecutarse.
     */
    @Test
    fun splitYPlanParado() {
        configurar()
        sembrar()
        runBlocking { conSplitYPlanParado() }
        escena {
            pestana("Cartera")
            // Con un posible split, lo pendiente sale ya desplegado.
            esperar("Hay que cuadrar: el precio ha dado un salto")
            esperar("Planes que ya no se ejecutan")
            foto("cartera-split-y-plan-parado", alta = true)
        }
    }

    /**
     * Las tres decisiones del dueño sobre lo pendiente: con un posible split sale desplegado y la línea lo nombra; dos
     * planes iguales de los que la app ya ha elegido cuál sigue no piden nada (línea en gris, sin aviso en Inicio); y al
     * tocar «Pendiente en Cartera» en Inicio, Cartera se abre con lo pendiente desplegado.
     */
    @Test
    fun loPendienteSegunElDueno() {
        configurar()
        sembrar()
        runBlocking { conSplitYPlanParado() }
        for (escala in listOf("", "-letra-130")) {
            escena(contenido = { if (escala.isEmpty()) PantallaPrincipal(app) else LetraGrande { PantallaPrincipal(app) } }) {
                pestana("Cartera")
                esperar("Vuestros ETF")
                foto("dueno-split$escala")
            }
        }
    }

    @Test
    fun soloPlanesGemelos() {
        configurar()
        sembrar()
        runBlocking { conPlanesGemelos() }
        escena {
            esperar("Todo lo demás")
            foto("dueno-gemelos-inicio")
            pestana("Cartera")
            esperar("Vuestros ETF")
            foto("dueno-gemelos")
            pulsar("1 plan dado por terminado · Ver")
            esperar("Planes que ya no se ejecutan")
            foto("dueno-gemelos-desplegado")
        }
    }

    @Test
    fun desdeInicio() {
        configurar()
        sembrar()
        runBlocking {
            DatosCapturas.conPlanDetectado(app)
            DatosCapturas.conCompraSinAsignar(app)
        }
        escena {
            esperar("Pendiente en Cartera")
            pulsar("Pendiente en Cartera")
            esperar("Vuestros ETF")
            esperar("Planes detectados")
            foto("dueno-desde-inicio")
        }
    }

    /**
     * Dos planes detectados de Luis iguales (40 € los miércoles): el del World se dio por terminado hace diez días porque
     * desde entonces solo se ejecuta uno, y sigue el del S&P 500.
     */
    private suspend fun conPlanesGemelos() {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        val inicio = hoy.minusDays(120).toString()
        app.db.planes().guardar(
            es.carteraconjunta.app.datos.db.PlanE(
                "cap-gemelo-parado", "p2", "IE00B4L5Y983", 4_000, 3, inicio, hoy.minusDays(10).toString(), "detectado", ahora, "movil-capturas",
            ),
        )
        app.db.planes().guardar(
            es.carteraconjunta.app.datos.db.PlanE("cap-gemelo-sigue", "p2", "IE00B5BMR087", 4_000, 3, inicio, null, "detectado", ahora, "movil-capturas"),
        )
    }

    private suspend fun conSplitYPlanParado() {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        val ultimo = app.db.cartera().leerPrecios().filter { it.isin == "IE00B4L5Y983" }.maxBy { it.date }
        app.db.cartera().guardarPrecios(
            listOf(ultimo.copy(price = java.math.BigDecimal(ultimo.price).divide(java.math.BigDecimal(10)).toPlainString(), actualizadoEn = ahora)),
        )
        // Un plan de 30 € los viernes que se ejecutó cinco semanas y lleva otras cinco parado.
        val ultimoViernes = hoy.minusDays(35).with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.FRIDAY))
        val viernes = (0L..4L).map { ultimoViernes.minusWeeks(it) }
        app.db.planes().guardar(
            es.carteraconjunta.app.datos.db.PlanE(
                "cap-plan-parado", "p2", "IE00B5BMR087", 3_000, 5, viernes.last().toString(), null, "manual", ahora, "movil-capturas",
            ),
        )
        app.db.bancos().guardarMovimientos(
            viernes.map { MovimientoE(DatosCapturas.BROKER, "cap-parado-$it", it.toString(), -3_000L, "", null, "banco", "inversion", "auto", null, ahora, "movil-capturas") },
        )
    }

    private suspend fun conComprasPorConcepto() {
        val hoy = AppConjunta.hoyMadridFecha()
        val ahora = System.currentTimeMillis()
        fun dia(atras: Long) = hoy.minusDays(atras).toString()
        val movimientos = listOf(
            Triple("cap-todo-1", dia(9), -2_500L) to "Savings plan execution IE00BK5BQT80 Vanguard FTSE All-World, quantity: 0.207152",
            Triple("cap-todo-2", dia(2), -2_500L) to "Savings plan execution IE00BK5BQT80 Vanguard FTSE All-World, quantity: 0.205761",
            Triple("cap-sp-concepto", dia(6), -59_910L) to "Buy trade IE00B5BMR087 iShares Core S&P 500, 1 × 598.10 EUR",
            Triple("cap-sp-mano", dia(20), -20_000L) to "",
        )
        app.db.bancos().guardarMovimientos(
            movimientos.map { (m, texto) ->
                MovimientoE(DatosCapturas.BROKER, m.first, m.second, m.third, texto, null, "banco", "inversion", "auto", null, ahora, "movil-capturas")
            },
        )
        app.db.cartera().guardarCompras(
            listOf(
                CompraE("cap-todo-1", "p2", "IE00BK5BQT80", null, dia(9), 2_500, "120.6843", dia(9), "0.207152", "plan", ahora, "movil-capturas"),
                CompraE("cap-todo-2", "p2", "IE00BK5BQT80", null, dia(2), 2_500, "121.5000", dia(2), "0.205761", "plan", ahora, "movil-capturas"),
                CompraE("cap-sp-concepto", "p2", "IE00B5BMR087", null, dia(6), 59_910, "598.10", dia(6), "1.000000", "plan", ahora, "movil-capturas"),
                CompraE("cap-sp-mano", "p2", "IE00B5BMR087", null, dia(20), 20_000, "590.12", dia(20), "0.337219", "manual", ahora, "movil-capturas"),
            ),
        )
    }

    /**
     * Luis vende 3 de sus participaciones del S&P 500 (decisión del dueño del 24 de octubre de 2026): de lo invertido
     * sale el coste medio de lo vendido y lo ganado con la venta se ve aparte, en Inicio, en Cartera y en el ETF.
     */
    @Test
    fun conVenta() {
        configurar()
        sembrar()
        runBlocking { DatosCapturas.conVentaDeLuis(app) }
        escena {
            esperar("Todo lo demás")
            foto("venta-inicio")
            pulsar("Luis")
            esperar("Todo lo demás")
            foto("venta-inicio-luis")
        }
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            foto("venta-cartera", alta = true)
            pulsar("Luis")
            esperar("ETF de Luis")
            foto("venta-cartera-luis")
        }
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("S&P 500 Acc")
            esperar("De cada uno")
            foto("venta-un-etf", alta = true)
        }
    }

    /** Ocho ETF de nombre largo, uno sin precio, y la cartera perdiendo: el total, uno, y su letra al 130 %. */
    @Test
    fun muchosEtfYPerdidas() {
        configurar()
        sembrar()
        runBlocking { DatosCapturas.conMuchosEtfYPerdidas(app) }
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            foto("perdidas-cartera", alta = true)
            pulsar("Un mes")
            arriba("Cómo va la bolsa")
            foto("perdidas-bolsa")
            pulsar("iShares Core MSCI Emerging Markets IMI USD (Acc)")
            esperar("Precio")
            foto("perdidas-un-etf", alta = true)
        }
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            pulsar("Amundi Prime All Country World Acc")
            esperar("Precio")
            foto("perdidas-sin-precio", alta = true)
        }
        escena(contenido = { LetraGrande { PantallaPrincipal(app) } }) {
            pestana("Cartera")
            esperar("Vuestros ETF")
            foto("perdidas-cartera-130", alta = true)
        }
    }

    /** Un día elegido en el gráfico: arriba, qué día es y lo que había; el gráfico no se mueve de su sitio. */
    @Test
    fun unDiaElegido() {
        configurar()
        sembrar()
        escena {
            pestana("Cartera")
            esperar("Vuestros ETF")
            pantalla.onNode(hasContentDescription("Al tocar el gráfico se ve el valor", substring = true)).performTouchInput { click(Offset(width * 0.42f, centerY)) }
            foto("dia-elegido-cartera")
        }
        // La curva de lo gastado, en Inicio, con el dedo puesto: la cifra es la de ese día y el selector sigue arriba.
        escena {
            esperar("Todo lo demás")
            arriba("Este mes")
            foto("dia-elegido-este-mes-sin-tocar")
            val curva = pantalla.onNode(hasContentDescription("Gasto del mes", substring = true))
            curva.performTouchInput {
                down(Offset(width * 0.4f, centerY))
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
                move()
            }
            foto("dia-elegido-este-mes")
            curva.performTouchInput { up() }
        }
        escena {
            esperar("Todo lo demás")
            pulsar("Vuestro patrimonio")
            esperar("En qué está hoy")
            pantalla.onNode(hasContentDescription("Al tocar el gráfico se ve el valor", substring = true)).performTouchInput { click(Offset(width * 0.42f, centerY)) }
            foto("dia-elegido-patrimonio")
            pulsar("Por cuenta")
            foto("patrimonio-por-cuenta", alta = true)
        }
        escena {
            esperar("Todo lo demás")
            pulsar("Cuentas y bancos")
            pulsar("Cuenta nómina")
            esperar("Diferencia")
            pantalla.onNode(hasContentDescription("Al tocar el gráfico se ve el saldo", substring = true)).performTouchInput { click(Offset(width * 0.42f, centerY)) }
            foto("dia-elegido-cuenta")
        }
    }

    @Test
    fun recienInstalada() {
        configurar()
        escena {
            pestana("Cartera")
            esperar("Aún no hay ETF")
            foto("cartera-vacia", alta = true)
        }
    }

    /** La pestaña, un ETF y el cuadre con la letra del móvil al 130 %: nada se corta y las cifras grandes se encogen. */
    @Test
    fun conLetraGrande() {
        configurar()
        sembrar()
        escena(contenido = { LetraGrande { PantallaPrincipal(app) } }) {
            pestana("Cartera")
            esperar("Vuestros ETF")
            foto("cartera-letra-130", alta = true)
            pulsar("MSCI World Acc")
            esperar("De cada uno")
            foto("cartera-un-etf-letra-130", alta = true)
        }
        escena(contenido = { LetraGrande { PantallaPrincipal(app) } }) {
            pestana("Cartera")
            esperar("Participaciones por cuadrar")
            pulsar("Participaciones por cuadrar")
            esperar("Cuadrar con Trade Republic")
            foto("cartera-cuadrar-letra-130", alta = true)
        }
    }

    /** El esqueleto de la pestaña mientras llega el primer cálculo, sobre el lienzo como en la app. */
    @Test
    fun esqueleto() {
        configurar()
        escena(contenido = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                EsqueletoDePestana(Modifier.padding(horizontal = Espacio.margen, vertical = Espacio.m))
            }
        }) {
            foto("cartera-esqueleto")
        }
    }
}

/** La letra del móvil al 130 %, como la pone quien la tiene grande en Accesibilidad. */
@Composable
private fun LetraGrande(contenido: @Composable () -> Unit) {
    val densidad = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
}
