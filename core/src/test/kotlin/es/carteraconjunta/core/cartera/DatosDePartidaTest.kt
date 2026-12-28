package es.carteraconjunta.core.cartera

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Datos inventados: los ETF existen, las participaciones y los precios no son de nadie. */
class DatosDePartidaTest {

    private val world = "IE00B4L5Y983"
    private val sp500 = "IE00B5BMR087"

    private fun valida(texto: String, yo: Persona? = Persona.P1, conocidos: Set<String> = emptySet()): DatosDePartida.Leidos {
        val r = DatosDePartida.leer(texto, yo, conocidos)
        assertTrue("Se esperaba válido y llegó $r", r is DatosDePartida.Lectura.Valida)
        return (r as DatosDePartida.Lectura.Valida).datos
    }

    private fun errores(texto: String, yo: Persona? = Persona.P1, conocidos: Set<String> = emptySet()): List<Pair<Int, String>> {
        val r = DatosDePartida.leer(texto, yo, conocidos)
        assertTrue("Se esperaban errores y llegó $r", r is DatosDePartida.Lectura.Errores)
        return (r as DatosDePartida.Lectura.Errores).porLinea
    }

    @Test
    fun leeLosEtfYLasParticipacionesComoLosFormularios() {
        val datos = valida(
            """
            # Datos de partida inventados
            ETF;$world;eunl;MSCI World inventado;world;0,20
            ETF; $sp500 ; SXR8.XETRA ; S&P 500 inventado ; SP500 ;

            PARTIDA;yo;$world;12,345678;98,76;30/09/2026
            partida;p2;$sp500;3;500;1-10-2026
            """.trimIndent(),
        )
        assertEquals(listOf(world, sp500), datos.fondos.map { it.isin })
        val primero = datos.fondos[0]
        assertEquals("EUNL", primero.ticker)
        assertEquals("MSCI World inventado", primero.nombre)
        assertEquals(Indice.WORLD, primero.indice)
        assertEquals(0, BigDecimal("0.20").compareTo(primero.ter!!))
        assertEquals("SXR8", datos.fondos[1].ticker)
        assertEquals(Indice.SP500, datos.fondos[1].indice)
        assertNull(datos.fondos[1].ter)

        val (mia, suya) = datos.participaciones
        assertEquals(Persona.P1, mia.persona)
        assertEquals(world, mia.isin)
        assertEquals(BigDecimal("12.345678"), mia.participaciones)
        assertEquals(BigDecimal("98.76"), mia.precioMedio)
        assertEquals(LocalDate.of(2026, 9, 30), mia.aFecha)
        assertEquals(OrigenParticipaciones.MANUAL, mia.origen)
        assertEquals(Persona.P2, suya.persona)
        assertEquals(LocalDate.of(2026, 10, 1), suya.aFecha)
    }

    @Test
    fun aceptaUnArchivoConMarcaDeInicioYFinalesDeLineaDeWindows() {
        val datos = valida("\uFEFFETF;$world;EUNL;MSCI World inventado;world;0,20\r\nPARTIDA;p1;$world;1;100;30/09/2026\r\n")
        assertEquals(1, datos.fondos.size)
        assertEquals(1, datos.participaciones.size)
    }

    @Test
    fun reconoceSuArchivoYNoElCsvDeTradeRepublic() {
        assertTrue(DatosDePartida.loParece("# comentario\n\nETF;$world;EUNL;MSCI World inventado;world;0,20"))
        assertTrue(DatosDePartida.loParece("\uFEFFpartida;yo;$world;1;100;30/09/2026\r\n"))
        assertFalse(DatosDePartida.loParece("datetime;date;category;type;name;symbol;shares;price;amount"))
        assertFalse(DatosDePartida.loParece("datetime,date,category,type"))
        assertFalse(DatosDePartida.loParece("ETF sin separador"))
        assertFalse(DatosDePartida.loParece("# solo comentarios\n"))
        assertFalse(DatosDePartida.loParece(""))
    }

    @Test
    fun yoEsQuienUsaElMovil() {
        val texto = "PARTIDA;yo;$world;1;100;30/09/2026"
        assertEquals(Persona.P2, valida(texto, yo = Persona.P2, conocidos = setOf(world)).participaciones.single().persona)
        assertTrue(errores(texto, yo = null, conocidos = setOf(world)).single().second.contains("p1 o p2"))
    }

    @Test
    fun unaParticipacionPuedeIrAntesQueSuEtfOSerDeUnoQueYaEstaEnLaApp() {
        val antes = valida("PARTIDA;p1;$world;1;100;30/09/2026\nETF;$world;EUNL;MSCI World inventado;world;0,20")
        assertEquals(1, antes.fondos.size)
        assertEquals(1, antes.participaciones.size)
        val conocida = valida("PARTIDA;p1;$sp500;2;50;30/09/2026", conocidos = setOf(sp500))
        assertTrue(conocida.fondos.isEmpty())
        assertEquals(sp500, conocida.participaciones.single().isin)
    }

    @Test
    fun siUnaLineaNoValeNoSeImportaNadaYSeDiceCual() {
        val e = errores(
            """
            ETF;$world;EUNL;MSCI World inventado;world;0,20
            ETF;IE00B4L5Y984;EUNL;ISIN con el control mal;world;0,20
            ETF;$sp500;SXR8;Índice que no existe;luna;0,07
            COMPRA;p1;$world;1;100;30/09/2026
            PARTIDA;p3;$world;1;100;30/09/2026
            PARTIDA;p1;$world;muchas;100;30/09/2026
            PARTIDA;p1;IE0031442068;1;100;30/09/2026
            PARTIDA;p1;$world;1;100
            """.trimIndent(),
        )
        assertEquals(listOf(2, 3, 4, 5, 6, 7, 8), e.map { it.first })
        assertTrue(e[0].second.contains("ISIN no válido"))
        assertTrue(e[1].second.contains("world"))
        assertTrue(e[2].second.contains("ETF, PARTIDA o PLAN"))
        assertTrue(e[3].second.contains("yo, p1 o p2"))
        assertTrue(e[4].second.contains("participaciones"))
        assertTrue(e[5].second.contains("no está en la app"))
        assertTrue(e[6].second.contains("PARTIDA;persona"))
    }

    @Test
    fun leeLosPlanesConSuDiaOCualquiera() {
        val datos = valida(
            """
            PLAN;yo;$world;25;cualquiera;04/01/2027
            PLAN;yo;$sp500;12,50;Miércoles;4/1/2027
            ETF;$world;EUNL;MSCI World inventado;world;0,20
            """.trimIndent(),
            yo = Persona.P2,
            conocidos = setOf(sp500),
        )
        val (variable, miercoles) = datos.planes
        assertEquals(listOf(Persona.P2, Persona.P2), datos.planes.map { it.persona })
        assertEquals(world, variable.isin)
        assertEquals(Plan.CUALQUIER_DIA, variable.diaSemana)
        assertEquals(LocalDate.of(2027, 1, 4), variable.inicio)
        assertNull(variable.fin)
        // Los lleva la app: si dejan de ejecutarse, terminan solos.
        assertEquals(OrigenPlan.DETECTADO, variable.origen)
        assertEquals(1_250L, miercoles.importe.centimos)
        assertEquals(3, miercoles.diaSemana)
        // El identificador sale de lo que dice la línea: importarla otra vez, o en el otro móvil, da el mismo plan.
        assertEquals(datos.planes, valida("PLAN;p2;$world;25,00;cualquier día;04/01/2027\nPLAN;p2;$sp500;12,5;miercoles;04/01/2027", conocidos = setOf(world, sp500)).planes)
        assertTrue(DatosDePartida.loParece("PLAN;yo;$world;25;cualquiera;04/01/2027"))
    }

    @Test
    fun unPlanMalEscritoDiceQueLePasa() {
        val e = errores(
            """
            PLAN;yo;$world;25;cualquiera;04/01/2027
            PLAN;p1;$sp500;25;algún día;04/01/2027
            PLAN;p1;$sp500;0;lunes;04/01/2027
            PLAN;p1;$sp500;25;lunes
            PLAN;p1;$sp500;25;lunes;04/01/2027
            PLAN;p1;$sp500;25;lunes;04/01/2027
            """.trimIndent(),
            conocidos = setOf(sp500),
        )
        assertEquals(listOf(1, 2, 3, 4, 6), e.map { it.first })
        assertTrue(e[0].second.contains("no está en la app"))
        assertTrue(e[1].second.contains("cualquiera"))
        assertTrue(e[2].second.contains("Importe no válido"))
        assertTrue(e[3].second.contains("PLAN;persona"))
        assertTrue(e[4].second.contains("dos veces"))
    }

    @Test
    fun losRepetidosYElTextoVacioSonErrores() {
        val repetidos = errores(
            """
            ETF;$world;EUNL;MSCI World inventado;world;0,20
            ETF;$world;EUNL;El mismo otra vez;world;0,20
            PARTIDA;p1;$world;1;100;30/09/2026
            PARTIDA;p1;$world;2;100;30/09/2026
            """.trimIndent(),
        )
        assertEquals(listOf(2, 4), repetidos.map { it.first })
        assertEquals(0, errores("# solo un comentario\n\n").single().first)
        assertEquals(0, errores((1..DatosDePartida.MAXIMO_LINEAS + 1).joinToString("\n") { "# $it" }).single().first)
    }
}
