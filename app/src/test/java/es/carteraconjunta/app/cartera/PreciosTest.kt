package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.cartera.BaseDePrueba.Companion.SP500
import es.carteraconjunta.app.cartera.BaseDePrueba.Companion.WORLD
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.precios.CalendarioXetra
import es.carteraconjunta.core.precios.ErrorEodhd
import es.carteraconjunta.core.precios.PlanificadorPrecios
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PreciosTest {

    private val base = BaseDePrueba()
    private val repo = RepositorioPrecios(base.db, base.origen, base.ahora)
    private val cartera = RepositorioCartera(base.db, base.origen, base.ahora)

    /** Jueves 1 de octubre de 2026 a las 19:00 de Madrid: el cierre de ese día ya está publicado. */
    private val ahora = Instant.parse("2026-10-01T17:00:00Z")

    private class ContadorEnMemoria : ContadorLlamadas {
        val porDia = mutableMapOf<LocalDate, Int>()
        override fun hechas(dia: LocalDate) = porDia[dia] ?: 0
        override fun sumar(dia: LocalDate) {
            porDia[dia] = hechas(dia) + 1
        }
    }

    private val contador = ContadorEnMemoria()
    private val pedidas = mutableListOf<String>()
    private var fallo: ((Fondo) -> ErrorEodhd?) = { null }

    /** Respuesta inventada de EODHD: un cierre de 100 € por cada día de negociación del tramo. */
    private val pasada = PasadaPrecios(base.db, repo, contador, { "token-de-prueba" }) { token, fondo, desde, hasta ->
        assertEquals("token-de-prueba", token)
        pedidas += fondo.isin
        fallo(fondo)?.let { throw it }
        CalendarioXetra.diasDeNegociacion(desde, hasta).map { Precio(fondo.isin, it, BigDecimal("100.5"), FuentePrecio.EODHD) }
    }

    @After
    fun cerrar() = base.close()

    private fun precio(isin: String, fecha: String, valor: String, fuente: FuentePrecio = FuentePrecio.EODHD) =
        Precio(isin, LocalDate.parse(fecha), BigDecimal(valor), fuente)

    @Test
    fun guardarDosVecesLoMismoNoEscribeNada() = runTest {
        val lista = listOf(precio(WORLD.isin, "2026-09-30", "98.25"), precio(WORLD.isin, "2026-10-01", "99"))
        assertEquals(2, repo.guardar(lista))
        val sello = base.db.cartera().preciosDe(WORLD.isin, listOf("2026-09-30")).single().actualizadoEn
        assertEquals(0, repo.guardar(listOf(precio(WORLD.isin, "2026-09-30", "98.250"))))
        assertEquals(sello, base.db.cartera().preciosDe(WORLD.isin, listOf("2026-09-30")).single().actualizadoEn)
        assertEquals(2, base.contar("prices"))
    }

    @Test
    fun eodhdGanaAlPrecioAManoDelMismoDia() = runTest {
        repo.guardar(listOf(precio(WORLD.isin, "2026-09-30", "97", FuentePrecio.MANUAL)))
        assertEquals(1, repo.guardar(listOf(precio(WORLD.isin, "2026-09-30", "98.25"))))
        val fila = base.db.cartera().preciosDe(WORLD.isin, listOf("2026-09-30")).single()
        assertEquals("eodhd", fila.source)
        assertEquals("98.25", fila.price)
        assertEquals(1, base.contar("prices"))
    }

    @Test
    fun cargaInicialDeUnAnioYLuegoNoPideNadaMas() = runTest {
        cartera.guardarFondo(WORLD)
        val r = pasada.ejecutar(ahora)
        assertEquals(1, r.llamadas)
        assertTrue(r.guardados > 200)
        assertEquals(LocalDate.parse("2026-10-01"), repo.ultimasFechas()[WORLD.isin])

        // Repetir la pasada no gasta llamadas ni duplica precios.
        val total = base.contar("prices")
        val otra = pasada.ejecutar(ahora)
        assertEquals(0, otra.llamadas)
        assertEquals(total, base.contar("prices"))
        assertEquals(1, contador.hechas(PlanificadorPrecios.diaDelContador(ahora)))
        assertEquals(2, base.contar("sync_runs", "kind = 'precios'"))
    }

    @Test
    fun recuperaLosDiasPerdidos() = runTest {
        cartera.guardarFondo(WORLD)
        repo.guardar(listOf(precio(WORLD.isin, "2026-09-25", "90")))
        pasada.ejecutar(ahora)
        val fechas = base.db.cartera().leerPrecios().map { it.date }
        assertEquals(listOf("2026-09-25", "2026-09-28", "2026-09-29", "2026-09-30", "2026-10-01"), fechas)
    }

    @Test
    fun unPrecioAManoNoImpideBajarLosCierresQueFaltan() = runTest {
        cartera.guardarFondo(WORLD)
        // Último cierre descargado: viernes 25 de septiembre. Alguien mete a mano el precio del miércoles 30.
        repo.guardar(listOf(precio(WORLD.isin, "2026-09-25", "90"), precio(WORLD.isin, "2026-09-30", "97", FuentePrecio.MANUAL)))
        assertEquals(LocalDate.parse("2026-09-25"), repo.ultimasFechas()[WORLD.isin])

        val r = pasada.ejecutar(ahora)
        assertEquals(1, r.llamadas)
        // Llegan los cierres del 28, el 29, el 30 y el 1; el del 30 sustituye al precio a mano.
        assertEquals(4, r.guardados)
        val filas = base.db.cartera().leerPrecios()
        assertEquals(listOf("2026-09-25", "2026-09-28", "2026-09-29", "2026-09-30", "2026-10-01"), filas.map { it.date })
        assertTrue(filas.all { it.source == "eodhd" })
        assertEquals("100.5", filas.single { it.date == "2026-09-30" }.price)

        // Repetir la pasada ya no pide nada.
        assertEquals(0, pasada.ejecutar(ahora).llamadas)
    }

    @Test
    fun elPrecioAManoDeHoyNoTapaElCierreDeAyerYLuegoLoSustituyeElDeHoy() = runTest {
        cartera.guardarFondo(WORLD)
        repo.guardar(listOf(precio(WORLD.isin, "2026-09-29", "90"), precio(WORLD.isin, "2026-10-01", "97", FuentePrecio.MANUAL)))
        suspend fun fuentes() = base.db.cartera().leerPrecios().map { it.date to it.source }

        // Jueves 1 a las 10:00 de Madrid: el último cierre publicado es el del miércoles 30, y se pide.
        assertEquals(1, pasada.ejecutar(Instant.parse("2026-10-01T08:00:00Z")).llamadas)
        assertEquals(listOf("2026-09-29" to "eodhd", "2026-09-30" to "eodhd", "2026-10-01" to "manual"), fuentes())

        // Por la tarde ya está el cierre de hoy: sustituye al precio a mano.
        assertEquals(1, pasada.ejecutar(ahora).llamadas)
        assertEquals(listOf("2026-09-29" to "eodhd", "2026-09-30" to "eodhd", "2026-10-01" to "eodhd"), fuentes())
        assertEquals(0, pasada.ejecutar(ahora.plusSeconds(60)).llamadas)
        assertEquals(2, contador.hechas(PlanificadorPrecios.diaDelContador(ahora)))
    }

    @Test
    fun unFondoQueSoloTienePreciosAManoSeCargaEntero() = runTest {
        cartera.guardarFondo(WORLD)
        repo.guardar(listOf(precio(WORLD.isin, "2026-10-01", "97", FuentePrecio.MANUAL)))
        // Aunque el precio a mano sea de hoy, no hay ningún cierre descargado.
        assertTrue(repo.ultimasFechas().isEmpty())

        val r = pasada.ejecutar(ahora)
        assertEquals(1, r.llamadas)
        assertTrue(r.guardados > 200)
        assertEquals("eodhd", base.db.cartera().preciosDe(WORLD.isin, listOf("2026-10-01")).single().source)
        assertEquals(0, pasada.ejecutar(ahora).llamadas)
    }

    @Test
    fun noPasaDeDiezLlamadasAlDia() = runTest {
        repeat(12) { i -> cartera.guardarFondo(Fondo("XX00000000%02d".format(i), "T$i", "Fondo $i", WORLD.indice, null)) }
        val r = pasada.ejecutar(ahora)
        assertEquals(PlanificadorPrecios.LLAMADAS_MAXIMAS_DIA, r.llamadas)
        assertEquals(2, r.aplazados)
        // El mismo día UTC ya no queda cupo.
        assertEquals(0, pasada.ejecutar(ahora.plusSeconds(60)).llamadas)
    }

    @Test
    fun unErrorQueDetieneLaPasadaParaYSeRegistraSinLaClave() = runTest {
        cartera.guardarFondo(WORLD)
        cartera.guardarFondo(SP500)
        fallo = { ErrorEodhd.TokenInvalido() }
        val r = pasada.ejecutar(ahora)
        assertEquals(1, r.llamadas)
        assertEquals(1, pedidas.size)
        val nota = base.db.cartera().ultimaEjecucion(PasadaPrecios.TIPO)!!
        assertFalse(nota.ok)
        assertFalse(nota.note.orEmpty().contains("token-de-prueba"))
    }

    @Test
    fun unFondoNoEncontradoNoParaLosDemas() = runTest {
        cartera.guardarFondo(WORLD)
        cartera.guardarFondo(SP500)
        fallo = { f -> if (f.isin == WORLD.isin) ErrorEodhd.FondoNoEncontrado(f.ticker) else null }
        val r = pasada.ejecutar(ahora)
        assertEquals(2, r.llamadas)
        assertTrue(repo.ultimasFechas().containsKey(SP500.isin))
        assertFalse(repo.ultimasFechas().containsKey(WORLD.isin))
    }

    @Test
    fun sinClaveNoLlamaAEodhd() = runTest {
        cartera.guardarFondo(WORLD)
        val sinClave = PasadaPrecios(base.db, repo, contador, { null }) { _, _, _, _ -> error("no debería llamar") }
        val r = sinClave.ejecutar(ahora)
        assertTrue(r.sinClave)
        assertEquals(0, r.llamadas)
    }

    /** Memoria de «pedido sin cierre nuevo» en memoria, como la de las preferencias. */
    private class MemoriaEnMemoria : MemoriaSinCierre {
        val pedidos = mutableMapOf<String, Instant>()
        override fun pedidos(): Map<String, Instant> = pedidos.toMap()
        override fun anotar(isin: String, cuando: Instant) {
            pedidos[isin] = cuando
        }
        override fun quitar(isin: String) {
            pedidos.remove(isin)
        }
    }

    @Test
    fun sinElCierreDeHoyNoSeVuelveAPedirEnDosHoras() = runTest {
        cartera.guardarFondo(WORLD)
        repo.guardar(listOf(precio(WORLD.isin, "2026-09-30", "90")))
        val memoria = MemoriaEnMemoria()
        // EODHD aún no tiene el cierre del jueves 1 de octubre: responde sin él.
        val sinHoy = PasadaPrecios(base.db, repo, contador, { "token-de-prueba" }, memoria) { _, fondo, desde, hasta ->
            pedidas += fondo.isin
            CalendarioXetra.diasDeNegociacion(desde, hasta.minusDays(1)).map { Precio(fondo.isin, it, BigDecimal("100.5"), FuentePrecio.EODHD) }
        }
        assertEquals(1, sinHoy.ejecutar(ahora).llamadas)
        // Al abrir la app media hora después no se gasta otra llamada.
        assertEquals(0, sinHoy.ejecutar(ahora.plusSeconds(30 * 60)).llamadas)
        // Pasadas dos horas, sí.
        assertEquals(1, sinHoy.ejecutar(ahora.plusSeconds(2 * 3600 + 60)).llamadas)
        // Cuando por fin llega el cierre, se guarda y se olvida que faltaba.
        val conHoy = PasadaPrecios(base.db, repo, contador, { "token-de-prueba" }, memoria) { _, fondo, desde, hasta ->
            CalendarioXetra.diasDeNegociacion(desde, hasta).map { Precio(fondo.isin, it, BigDecimal("100.5"), FuentePrecio.EODHD) }
        }
        assertEquals(1, conHoy.ejecutar(ahora.plusSeconds(4 * 3600 + 120)).llamadas)
        assertEquals(LocalDate.parse("2026-10-01"), repo.ultimasFechas()[WORLD.isin])
        assertTrue(memoria.pedidos.isEmpty())
    }

    @Test
    fun dicenLosDiasDeLosCierresNuevos() = runTest {
        cartera.guardarFondo(WORLD)
        repo.guardar(listOf(precio(WORLD.isin, "2026-09-29", "90")))
        val r = pasada.ejecutar(ahora)
        assertEquals(setOf(LocalDate.parse("2026-09-30"), LocalDate.parse("2026-10-01")), r.dias)
    }
}
