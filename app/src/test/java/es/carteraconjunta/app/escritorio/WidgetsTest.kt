package es.carteraconjunta.app.escritorio

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.ParticipacionesE
import es.carteraconjunta.app.datos.db.PrecioE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.inicio.AhorroPrevisto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.PestanaEntrada
import java.time.YearMonth
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Los tres widgets pintados de verdad por el proveedor, con datos inventados (Ana, Luis y su cuenta conjunta): sus
 * cifras con la app desbloqueada, ninguna con ella bloqueada, los importes tapados con el ojo de Inicio y tocar abre la
 * pestaña que toca.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetsTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val gestor = app.getSystemService(AppWidgetManager::class.java)
    private val sombra = shadowOf(gestor)

    /** Viernes 9 de octubre de 2026, a las 10:00 en Madrid. */
    private val ahora = ZonedDateTime.parse("2026-10-09T10:00:00+02:00[Europe/Madrid]")
    private var reloj = 1_000_000L
    private val servicio = ServicioEscritorio(app, ahora = { ahora }, reloj = { reloj })
    private var siguienteId = 1

    @Before
    fun preparar() = runBlocking {
        sombra.setAlwaysRecreateViewsDuringUpdate(true)
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        sembrar()
    }

    private suspend fun sembrar() {
        val db = app.db
        val sello = ahora.toInstant().toEpochMilli()
        val leida = ahora.minusMinutes(20).toInstant().toEpochMilli()
        fun cuenta(id: String, banco: String, nombre: String, iban: String?, titular: String, saldo: Long) = CuentaE(
            id, banco, "ES", nombre, iban, "EUR", titular, "p1", null, saldo, "2026-10-09", null, "activa", leida,
            "hash-$id", null, sello, "prueba",
        )
        db.bancos().guardarCuenta(cuenta("w-casa", "Ibercaja", "Cuenta de casa", "7740", "conjunta", 345_678))
        db.bancos().guardarCuenta(cuenta("w-ana", "Trade Republic", "Efectivo Ana", null, "p1", 120_000))
        db.bancos().guardarCuenta(cuenta("w-luis", "Trade Republic", "Efectivo Luis", null, "p2", 98_765))
        var n = 0
        fun mov(cuenta: String, fecha: String, centimos: Long, categoria: String) =
            MovimientoE(cuenta, "w-${n++}", fecha, centimos, "Inventado", null, "banco", categoria, "auto", null, sello, "prueba")
        db.bancos().guardarMovimientos(
            listOf(
                mov("w-casa", "2026-10-01", 200_000, "nomina"),
                mov("w-casa", "2026-10-02", -10_000, "supermercado"),
                mov("w-ana", "2026-10-08", -5_000, "restaurantes"),
                mov("w-casa", "2026-09-03", -6_000, "supermercado"),
                mov("w-ana", "2026-09-09", -4_000, "restaurantes"),
                mov("w-casa", "2026-09-20", -30_000, "hogar"),
            ),
        )
        db.fondos().guardar(FondoE(ISIN, "EUNL", "MSCI World Acc", "world", "0.20", sello, "prueba"))
        db.participaciones().guardar(ParticipacionesE("p1", ISIN, "10", "90.00", "2026-09-01", "manual", sello, "prueba"))
        db.cartera().guardarPrecios(
            listOf("2026-09-08" to "98.00", "2026-09-21" to "99.50", "2026-10-07" to "100.00", "2026-10-08" to "101.00")
                .map { (dia, precio) -> PrecioE(ISIN, dia, precio, "eodhd", sello, "prueba") },
        )
    }

    private fun poner(tipo: TipoWidget): Int {
        val id = siguienteId++
        sombra.bindAppWidgetId(id, Widgets.componente(app, tipo))
        return id
    }

    private fun pintar() = runBlocking { servicio.actualizarAhora() }

    private fun desbloquear() {
        app.bloqueo.alDesbloquear()
        servicio.ventana.alVolver()
    }

    private fun vista(id: Int): View = sombra.getViewFor(id)

    private fun texto(id: Int, vistaId: Int): String = vista(id).findViewById<TextView>(vistaId).text.toString()

    /** Los textos que se ven en el widget, sin los de lo que está quitado. */
    private fun textos(v: View): List<String> = when {
        v.visibility != View.VISIBLE -> emptyList()
        v is TextView -> listOf(v.text.toString())
        v is ViewGroup -> (0 until v.childCount).flatMap { textos(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun visible(id: Int, vistaId: Int): Boolean = vista(id).findViewById<View>(vistaId).visibility == View.VISIBLE

    @Test
    fun conLaAppDesbloqueadaEnsenanSusCifras() {
        val mes = poner(TipoWidget.ESTE_MES)
        val cuentas = poner(TipoWidget.CUENTAS)
        val cartera = poner(TipoWidget.CARTERA)
        desbloquear()
        pintar()

        // Lo gastado con su signo, como «Gastos» en la tarjeta «Este mes» de Inicio.
        assertEquals("\u2212150,00\u00A0€", texto(mes, R.id.escritorio_cifra))
        assertEquals("50\u00A0% más que en septiembre", texto(mes, R.id.escritorio_comparacion_texto))
        assertEquals("Octubre · Total", texto(mes, R.id.escritorio_subtitulo))

        assertEquals("5.644,43\u00A0€", texto(cuentas, R.id.escritorio_cifra))
        val deCuentas = textos(vista(cuentas))
        assertTrue(deCuentas.toString(), deCuentas.containsAll(listOf("Cuenta de casa", "3.456,78\u00A0€", "Efectivo Luis", "987,65\u00A0€")))
        assertTrue(deCuentas.toString(), "Saldos de hoy a las 9:40" in deCuentas)

        assertEquals("1.010,00\u00A0€", texto(cartera, R.id.escritorio_cifra))
        assertEquals("+10,00\u00A0€ · +1,00\u00A0% ayer", texto(cartera, R.id.escritorio_sesion_texto))
        assertTrue(visible(cartera, R.id.escritorio_linea))
    }

    @Test
    fun conLaAppBloqueadaNoEnsenanNingunaCifra() {
        val ids = TipoWidget.entries.map(::poner)
        pintar()
        ids.forEach { id ->
            val vistos = textos(vista(id))
            assertTrue(vistos.toString(), "Tocad para ver las cifras" in vistos)
            assertFalse("Se ve una cifra: $vistos", vistos.any { t -> t.any(Char::isDigit) })
            assertTrue(vista(id).contentDescription.toString().contains("cifras tapadas"))
        }
    }

    /** Con los bancos sin leer en todo el mes, «0,00 €» sería mentira. */
    @Test
    fun unMesSinLeerNoSaleACero() {
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL("DELETE FROM movements WHERE date >= '2026-10-01'")
        sql.execSQL("UPDATE accounts SET last_sync = ?", arrayOf<Any>(ahora.minusDays(20).toInstant().toEpochMilli()))
        val mes = poner(TipoWidget.ESTE_MES)
        desbloquear()
        pintar()
        val vistos = textos(vista(mes))
        assertTrue(vistos.toString(), "Este mes no se han leído los bancos. En Inicio está el motivo." in vistos)
        assertFalse(vistos.toString(), vistos.any { "0,00" in it })
    }

    @Test
    fun trasSalirDeLaAppSeVenCincoMinutosYLuegoSeTapan() {
        val mes = poner(TipoWidget.ESTE_MES)
        desbloquear()
        servicio.ventana.alSalir(reloj, desbloqueada = true)
        reloj += 4 * 60_000L
        pintar()
        assertEquals("\u2212150,00\u00A0€", texto(mes, R.id.escritorio_cifra))

        reloj += 2 * 60_000L
        pintar()
        assertEquals("••••", texto(mes, R.id.escritorio_cifra))
        assertTrue("Tocad para ver las cifras" in textos(vista(mes)))
    }

    @Test
    fun elOjoDeInicioTapaLosImportesYDejaLosTantosPorCiento() {
        val ids = TipoWidget.entries.map(::poner)
        desbloquear()
        app.preferencias.ocultarImportes(true)
        pintar()

        val importe = Regex("""\d,\d\d\u00A0€""")
        ids.forEach { id ->
            assertEquals("••••", texto(id, R.id.escritorio_cifra))
            val vistos = textos(vista(id))
            assertFalse("Se ve un importe: $vistos", vistos.any { importe.containsMatchIn(it) })
        }
        assertEquals("50\u00A0% más que en septiembre", texto(ids[0], R.id.escritorio_comparacion_texto))
        assertEquals("+1,00\u00A0% ayer", texto(ids[2], R.id.escritorio_sesion_texto))
    }

    @Test
    fun siguenLaVistaDeLaApp() {
        val mes = poner(TipoWidget.ESTE_MES)
        val cartera = poner(TipoWidget.CARTERA)
        val cuentas = poner(TipoWidget.CUENTAS)
        desbloquear()
        app.preferencias.elegirVista(Vista.P1)
        pintar()
        assertEquals("\u221250,00\u00A0€", texto(mes, R.id.escritorio_cifra))
        assertEquals("Octubre · Ana", texto(mes, R.id.escritorio_subtitulo))

        // La conjunta no tiene cartera: el widget enseña la total y lo dice.
        app.preferencias.elegirVista(Vista.CONJUNTA)
        pintar()
        assertEquals("\u2212100,00\u00A0€", texto(mes, R.id.escritorio_cifra))
        assertEquals("1.010,00\u00A0€", texto(cartera, R.id.escritorio_cifra))
        assertEquals("Total", texto(cartera, R.id.escritorio_subtitulo_derecha))
        // Y el color dice lo mismo que el nombre: los círculos de «Este mes» y el bloque de «Cuentas».
        assertEquals(R.drawable.escritorio_circulos_conjunta, circulos(mes))
        assertEquals(R.drawable.escritorio_bloque_conjunta, shadowOf(vista(cuentas).findViewById<View>(android.R.id.background).background).createdFromResId)
    }

    private fun circulos(id: Int): Int =
        shadowOf(vista(id).findViewById<ImageView>(R.id.escritorio_circulos).drawable).createdFromResId

    @Test
    fun sinEstrenarInvitanAAbrirLaApp() {
        app.getSharedPreferences("preferencias", 0).edit().remove("yo").commit()
        val mes = poner(TipoWidget.ESTE_MES)
        desbloquear()
        pintar()
        assertEquals("Tocad para abrir la app y empezar.", texto(mes, R.id.escritorio_vacio_texto))
    }

    @Test
    fun enPequenoQuitanLoMenosImportante() {
        desbloquear()
        val calculo = runBlocking { servicio.leer() }
        val aspecto = servicio.aspecto()
        val contenido = calculo.contenido(TipoWidget.ESTE_MES, Vista.TOTAL)
        fun montar(ancho: Float, alto: Float): View =
            PintorEscritorio.paraTamano(app, contenido, aspecto, SizeF(ancho, alto)).apply(app, FrameLayout(app))

        val pequeno = montar(110f, 110f)
        assertEquals("\u2212150,00\u00A0€", pequeno.findViewById<TextView>(R.id.escritorio_cifra).text.toString())
        assertEquals(View.GONE, pequeno.findViewById<View>(R.id.escritorio_pie).visibility)
        assertEquals(View.GONE, pequeno.findViewById<View>(R.id.escritorio_cifra_etiqueta).visibility)
        assertEquals(View.GONE, pequeno.findViewById<View>(R.id.escritorio_columna_derecha).visibility)

        val grande = montar(320f, 220f)
        assertEquals(View.VISIBLE, grande.findViewById<View>(R.id.escritorio_columna_derecha).visibility)
        assertEquals("Septiembre a día 9: 100,00\u00A0€ · entero: 400,00\u00A0€", grande.findViewById<TextView>(R.id.escritorio_pie).text.toString())
        assertEquals("+1.850,00\u00A0€", grande.findViewById<TextView>(R.id.escritorio_ahorro).text.toString())
    }

    @Test
    fun antesDeCobrarElAhorroDiceLoPrevisto() {
        desbloquear()
        val aspecto = servicio.aspecto()
        val mes = YearMonth.of(2026, 10)
        val nomina = Previsto(
            ClasePrevisto.INGRESO, "c-ana", "NOMINA INVENTADA", "nomina inventada", Categoria.NOMINA, mes.atDay(28),
            Dinero(224_000), true, false, 1, false,
        )
        fun cifras(previsto: AhorroPrevisto?) = ContenidoWidget.EsteMes(
            CifrasEsteMes(Vista.TOTAL, mes, Dinero(248_567), Dinero(105_289), Dinero.CERO, null, previsto),
        )
        fun montar(contenido: ContenidoWidget): View =
            PintorEscritorio.paraTamano(app, contenido, aspecto, SizeF(320f, 220f)).apply(app, FrameLayout(app))

        // El rojo es de la cartera: lo que se gasta de más va en tinta, como en la app, y lo dice su signo.
        val sinPrevision = montar(cifras(null))
        assertEquals(app.getColor(R.color.escritorio_texto), sinPrevision.findViewById<TextView>(R.id.escritorio_ahorro).currentTextColor)
        assertEquals(View.GONE, sinPrevision.findViewById<View>(R.id.escritorio_ahorro_previsto).visibility)

        // Con la nómina del 28 por llegar, la misma previsión que «Este mes» de Inicio.
        val previsto = AhorroPrevisto(Dinero(-143_278), Dinero(80_722), listOf(nomina))
        val conPrevision = montar(cifras(previsto))
        assertEquals("\u2212" + "1.432,78\u00A0€", conPrevision.findViewById<TextView>(R.id.escritorio_ahorro).text.toString())
        assertEquals(app.getColor(R.color.escritorio_texto), conPrevision.findViewById<TextView>(R.id.escritorio_ahorro).currentTextColor)
        assertEquals(View.VISIBLE, conPrevision.findViewById<View>(R.id.escritorio_ahorro_previsto).visibility)
        assertEquals("Previsto +807,22\u00A0€", conPrevision.findViewById<TextView>(R.id.escritorio_ahorro_previsto).text.toString())
        // A lo ancho no cabe más; TalkBack lo dice entero, como la tarjeta de Inicio: con el gasto previsto.
        val voz = conPrevision.findViewById<View>(android.R.id.background).contentDescription.toString()
        assertTrue(voz, voz.contains("Con lo que falta por entrar y el gasto previsto, el ahorro del mes acabaría en +807,22"))

        // También si aun con la nómina acaba en negativo.
        val malo = montar(cifras(AhorroPrevisto(Dinero(-143_278), Dinero(-20_000), listOf(nomina))))
        assertEquals("Previsto \u2212" + "200,00\u00A0€", malo.findViewById<TextView>(R.id.escritorio_ahorro_previsto).text.toString())
    }

    @Test
    fun aCuatroPorDosLoPrevistoNoDejaElPieCortado() {
        // A 4 × 2 (352 × 180 dp) la línea de lo previsto alarga la columna de la derecha y el pie («Septiembre a día 24…»)
        // salía cortado por abajo: con lo previsto, el pie solo va si hay el alto que pide en estrecho.
        desbloquear()
        val aspecto = servicio.aspecto()
        val mes = YearMonth.of(2026, 10)
        val nomina = Previsto(
            ClasePrevisto.INGRESO, "c-ana", "NOMINA INVENTADA", "nomina inventada", Categoria.NOMINA, mes.atDay(28),
            Dinero(224_000), true, false, 1, false,
        )
        fun pie(previsto: AhorroPrevisto?, alto: Float): Int {
            val contenido = ContenidoWidget.EsteMes(
                CifrasEsteMes(Vista.TOTAL, mes, Dinero(248_567), Dinero(105_289), Dinero.CERO, null, previsto),
            )
            val vista = PintorEscritorio.paraTamano(app, contenido, aspecto, SizeF(352f, alto)).apply(app, FrameLayout(app))
            return vista.findViewById<View>(R.id.escritorio_pie).visibility
        }
        val previsto = AhorroPrevisto(Dinero(-143_278), Dinero(80_722), listOf(nomina))
        assertEquals(View.VISIBLE, pie(null, 180f))
        assertEquals(View.GONE, pie(previsto, 180f))
        assertEquals(View.VISIBLE, pie(previsto, 220f))
    }

    @Test
    fun lasCuentasLlevanSuBancoSiHaySitioYSiNoDicenCuantasFaltan() {
        desbloquear()
        val calculo = runBlocking { servicio.leer() }
        val contenido = calculo.contenido(TipoWidget.CUENTAS, Vista.TOTAL)
        fun montar(ancho: Float, alto: Float): List<String> =
            textos(PintorEscritorio.paraTamano(app, contenido, servicio.aspecto(), SizeF(ancho, alto)).apply(app, FrameLayout(app)))

        val alto = montar(300f, 260f)
        assertTrue(alto.toString(), alto.containsAll(listOf("Ibercaja ···7740", "Trade Republic", "Saldos de hoy a las 9:40")))
        val estrecho = montar(150f, 180f)
        assertTrue(estrecho.toString(), estrecho.containsAll(listOf("5.644,43\u00A0€", "Y 2 cuentas más")))
    }

    @Test
    fun tocarAbreLaPestanaQueToca() {
        fun destino(tipo: TipoWidget, cuenta: String? = null) =
            AperturaDesdeWidget.leer(shadowOf(Widgets.alTocar(app, tipo, 7, cuenta)).savedIntent)

        assertEquals(DestinoWidget(PestanaEntrada.MOVIMIENTOS), destino(TipoWidget.ESTE_MES))
        assertEquals(DestinoWidget(PestanaEntrada.INICIO), destino(TipoWidget.CUENTAS))
        assertEquals(DestinoWidget(PestanaEntrada.CARTERA), destino(TipoWidget.CARTERA))
        assertEquals(DestinoWidget(PestanaEntrada.INICIO, "w-casa"), destino(TipoWidget.CUENTAS, "w-casa"))

        val intent = shadowOf(Widgets.alTocar(app, TipoWidget.CARTERA)).savedIntent
        assertEquals(ComponentName(app, es.carteraconjunta.app.MainActivity::class.java), intent.component)
        assertEquals(DestinoWidget(PestanaEntrada.CARTERA), AperturaDesdeWidget.recoger(intent))
        assertEquals(DestinoWidget(PestanaEntrada.CARTERA), AperturaDesdeWidget.pedida.value)
        AperturaDesdeWidget.atendida()
        assertEquals(null, AperturaDesdeWidget.pedida.value)
    }

    private companion object {
        const val ISIN = "IE00B4L5Y983"
    }
}
