package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** Los recibos y suscripciones de una vista y los cargos de cada año. Datos inventados (ver [Casa]). */
class RecibosTest {

    private val hoy = LocalDate.parse("2026-10-03")

    private fun dia(texto: String): LocalDate = LocalDate.parse(texto)

    private fun prever(movs: List<Movimiento>, dia: LocalDate = hoy, vista: Vista = Vista.TOTAL, ocultos: Set<String> = emptySet()) =
        ProximosCargos.calcular(movs, Casa.CUENTAS, vista, dia, ocultos = ocultos)

    private fun recibos(movs: List<Movimiento>, dia: LocalDate = hoy, vista: Vista = Vista.TOTAL) = prever(movs, dia, vista).recibos

    /** Los meses de [desde] a [hasta], los dos incluidos: `"2026-01"`… */
    private fun meses(desde: String, hasta: String): List<String> =
        generateSequence(YearMonth.parse(desde)) { it.plusMonths(1) }.takeWhile { !it.isAfter(YearMonth.parse(hasta)) }.map { it.toString() }.toList()

    private fun List<Recibo>.de(nombre: String): Recibo = single { it.nombre == nombre }

    private fun seguro(fecha: String, centimos: Long) = Casa.mov(Casa.CONJUNTA, fecha, -centimos, "SEGURO COCHE INVENTADO", Categoria.SEGUROS)

    /** El seguro del coche: 412,60 € en octubre de 2024 y 455,00 € en octubre de 2025. */
    private val seguro = listOf(seguro("2024-10-20", 41_260), seguro("2025-10-17", 45_500))

    @Test
    fun cadaReciboDiceCadaCuantoCuandoLlegaElSiguienteYLoQueCuestaAlMesYAlAno() {
        val movs = Casa.cadaMes(Casa.ANA, Casa.DE_JUNIO_A_SEPTIEMBRE, 4, -1_399, "STREAMFLIX.COM", Categoria.SUSCRIPCIONES) +
            listOf("2026-04-15", "2026-06-15", "2026-08-14").map { Casa.mov(Casa.CONJUNTA, it, -5_100, "GAS INVENTADO", Categoria.HOGAR) } +
            listOf("2026-01-19", "2026-04-20", "2026-07-19").map { Casa.mov(Casa.CONJUNTA, it, -4_700, "RECIBO AGUA INVENTADA", Categoria.HOGAR) } +
            seguro
        val r = recibos(movs)
        // Por secciones y, dentro, de lo que más cuesta al mes a lo que menos.
        assertEquals(listOf("STREAMFLIX.COM", "GAS INVENTADO", "RECIBO AGUA INVENTADA", "SEGURO COCHE INVENTADO"), r.map { it.nombre })

        val tele = r.de("STREAMFLIX.COM")
        assertEquals(1, tele.cadaMeses)
        assertEquals(dia("2026-10-04"), tele.siguiente)
        assertEquals(Dinero(1_399), tele.importe)
        assertEquals(Dinero(1_399), tele.alMes)
        assertEquals(Dinero(16_788), tele.alAno)
        assertEquals(TipoRecibo.SUSCRIPCIONES, tele.tipo)
        assertEquals("ana", tele.cuentaId)
        assertEquals(EstadoRecibo.ACTIVO, tele.estado)
        assertFalse(tele.retrasado)
        assertNull(tele.cambio)
        assertEquals(listOf(6, 7, 8, 9), tele.cobros.map { it.fecha.monthValue })

        val gas = r.de("GAS INVENTADO")
        assertEquals(2, gas.cadaMeses)
        assertEquals(dia("2026-10-15"), gas.siguiente)
        assertEquals(Dinero(2_550), gas.alMes)
        assertEquals(Dinero(30_600), gas.alAno)
        assertEquals(TipoRecibo.CASA, gas.tipo)

        val agua = r.de("RECIBO AGUA INVENTADA")
        assertEquals(3, agua.cadaMeses)
        assertEquals(dia("2026-10-19"), agua.siguiente)
        assertEquals(Dinero(18_800), agua.alAno)
        assertEquals(Dinero(1_567), agua.alMes)

        // El de cada año se espera por el último, y como cambió de un año a otro, es una aproximación.
        val coche = r.de("SEGURO COCHE INVENTADO")
        assertEquals(12, coche.cadaMeses)
        assertEquals(dia("2026-10-17"), coche.siguiente)
        assertEquals(Dinero(45_500), coche.importe)
        assertTrue(coche.variable)
        assertEquals(Dinero(45_500), coche.alAno)
        assertEquals(Dinero(3_792), coche.alMes)
        assertEquals(TipoRecibo.SEGUROS, coche.tipo)
        assertEquals(CambioDePrecio(Dinero(41_260), Dinero(45_500), dia("2025-10-17"), dia("2025-10-17"), 12), coche.cambio)
        assertFalse(coche.cambioReciente)
    }

    @Test
    fun unCargoDeCadaAnoEntraEnLaPrevisionYEnElSaldoDelMesEnQueToca() {
        val octubre = prever(seguro)
        val cargo = octubre.cargos.single()
        assertEquals(dia("2026-10-17"), cargo.fecha)
        assertEquals(Dinero(45_500), cargo.importe)
        assertEquals(12, cargo.cadaMeses)
        assertTrue(cargo.variable)
        assertTrue(octubre.aproximado)
        assertEquals(Dinero(300_000 - 45_500), octubre.saldos.first { it.cuentaId == "casa" }.finDeMes)
        assertEquals(12, octubre.series.single().cadaMeses)
        // En septiembre aún no toca.
        assertTrue(prever(seguro, dia("2026-09-20")).cargos.isEmpty())
        // Si se retrasa se sigue esperando veinte días, porque el día de lo que llega una vez al año baila más...
        assertTrue(prever(seguro, dia("2026-10-30")).cargos.single().atrasado)
        assertTrue(prever(seguro, dia("2026-11-05")).cargos.single().atrasado)
        // ...y después se espera el del año siguiente.
        assertTrue(prever(seguro, dia("2026-11-08")).cargos.isEmpty())
        // Cuando llega, ya no falta; y en noviembre no toca nada.
        val llegado = seguro + seguro("2026-10-16", 47_100)
        assertTrue(prever(llegado, dia("2026-10-20")).cargos.isEmpty())
        assertTrue(prever(llegado, dia("2026-11-03")).cargos.isEmpty())
        assertEquals(dia("2027-10-17"), recibos(llegado, dia("2026-11-03")).single().siguiente)
    }

    @Test
    fun conTreceMesesUnCargoDeHaceUnAnoYOtroDeAhoraYaSonUnaSerie() {
        // Lo que se lee de partida son trece meses: la cuota del año pasado y la de este mes ya son una serie de cada año.
        val cuota = listOf("2025-10-05", "2026-10-02").map { Casa.mov(Casa.CONJUNTA, it, -24_000, "CUOTA ANUAL CLUB INVENTADO") }
        val p = prever(cuota)
        assertTrue(p.cargos.isEmpty())
        assertEquals(12, p.series.single().cadaMeses)
        val r = p.recibos.single()
        assertEquals(dia("2027-10-02"), r.siguiente)
        assertEquals(Dinero(24_000), r.alAno)
        assertEquals(Dinero(2_000), r.alMes)
        assertFalse(r.variable)
        assertEquals(TipoRecibo.OTROS, r.tipo)
        // Una sola cuota no dice nada.
        assertTrue(recibos(cuota.takeLast(1)).isEmpty())
    }

    @Test
    fun loQueSeRepiteCadaMesOSeCompraDeVezEnCuandoNoEsDeCadaAno() {
        // Dos años de una suscripción de cada mes: el octubre de un año y el del siguiente no son algo de cada año.
        val streamflix = meses("2024-10", "2026-09").map { Casa.mov(Casa.ANA, "$it-04", -1_399, "STREAMFLIX.COM", Categoria.SUSCRIPCIONES) }
        assertEquals(listOf(1), recibos(streamflix).map { it.cadaMeses })
        // El teléfono llega dos agostos más caro (la itinerancia): sigue siendo de cada mes.
        val telefono = meses("2024-10", "2026-09").map { mes ->
            Casa.mov(Casa.CONJUNTA, "$mes-05", if (mes.endsWith("-08")) -5_200 else -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO)
        }
        assertEquals(listOf(1), recibos(telefono).map { it.cadaMeses })
        // Comer fuera por las mismas fechas cada año no es un recibo.
        val cumple = listOf("2025-09-20", "2026-09-19").map { Casa.mov(Casa.ANA, it, -8_500, "RESTAURANTE INVENTADO", Categoria.RESTAURANTES) }
        assertTrue(recibos(cumple).isEmpty())
        // A diez meses, o con un importe de más de vez y media, tampoco.
        assertTrue(recibos(listOf("2025-11-20", "2026-09-19").map { Casa.mov(Casa.ANA, it, -8_500, "ACADEMIA INVENTADA") }).isEmpty())
        val dispar = listOf(Casa.mov(Casa.ANA, "2025-09-20", -10_000, "ACADEMIA INVENTADA"), Casa.mov(Casa.ANA, "2026-09-19", -16_000, "ACADEMIA INVENTADA"))
        assertTrue(recibos(dispar).isEmpty())
        // Ni si entre medias el comercio ha cobrado otro importe parecido: es algo que se compra de vez en cuando.
        val libreria = listOf("2025-09-20" to -6_000L, "2026-02-11" to -5_500L, "2026-09-19" to -6_200L)
            .map { (fecha, c) -> Casa.mov(Casa.ANA, fecha, c, "LIBRERIA INVENTADA") }
        assertTrue(recibos(libreria).isEmpty())
        // Pero un importe que no se parece (el seguro de la casa de cada mes y el del coche, del mismo comercio) no estorba.
        val mismoComercio = meses("2025-10", "2026-09").map { Casa.mov(Casa.CONJUNTA, "$it-06", -2_785, "SEGURO COCHE INVENTADO", Categoria.SEGUROS) } + seguro
        assertEquals(listOf(1, 12), recibos(mismoComercio).map { it.cadaMeses }.sorted())
    }

    @Test
    fun unReciboDomiciliadoDeCadaAnoCuentaAunqueSeaDeUnaCategoriaDelDiaADia() {
        // La matrícula del aparcamiento llega domiciliada (el banco lo dice con su código): es un recibo.
        fun aparcamiento(fecha: String) =
            Casa.mov(Casa.CONJUNTA, fecha, -18_000, "PARKING INVENTADO ANUAL", Categoria.TRANSPORTE).copy(codigoBanco = "PMNT-IDDT-ESDD")
        val r = recibos(listOf(aparcamiento("2025-09-12"), aparcamiento("2026-09-11"))).single()
        assertEquals(12, r.cadaMeses)
        assertEquals("Recibo domiciliado", r.segunElBanco)
        // Pagado con tarjeta, no.
        assertTrue(recibos(listOf(aparcamiento("2025-09-12"), aparcamiento("2026-09-11")).map { it.copy(codigoBanco = null) }).isEmpty())
    }

    @Test
    fun losCargosSinConceptoSoloSeJuntanPorSuImporteExacto() {
        // Dos suscripciones pagadas con la tarjeta de Trade Republic: llegan sin concepto.
        val musica = Casa.cadaMes(Casa.BROKER, Casa.DE_JUNIO_A_SEPTIEMBRE, 11, -1_099, "")
        val anual = listOf("2025-09-28", "2026-09-26").map { Casa.mov(Casa.BROKER, it, -4_990, "").copy(mcc = "4899") }
        val r = recibos(musica + anual)
        val mensual = r.single { it.cadaMeses == 1 }
        assertEquals("", mensual.nombre)
        assertTrue(mensual.sinConcepto)
        assertEquals(Dinero(1_099), mensual.importe)
        assertEquals("broker|=1099|1", mensual.idBase)
        val deCadaAno = r.single { it.cadaMeses == 12 }
        assertEquals(Dinero(4_990), deCadaAno.importe)
        assertEquals("broker|=4990|12", deCadaAno.idBase)
        // De lo que no trae concepto, lo que diga el banco: la operación y el tipo de comercio.
        assertNotNull(deCadaAno.segunElBanco)
        assertTrue(deCadaAno.segunElBanco!!.startsWith("Pago con tarjeta"))
        // Con otro pago sin concepto de importe parecido entre medias, no se sabe qué es: no es de cada año.
        assertEquals(listOf(1), recibos(musica + anual + Casa.mov(Casa.BROKER, "2026-03-14", -4_500, "")).map { it.cadaMeses })
    }

    @Test
    fun unaSuscripcionQueSubeDePrecioLoDiceDesdeSuPrimerCargoNuevo() {
        val spotify = Casa.cadaMes(Casa.ANA, meses("2026-01", "2026-08"), 11, -1_099, "SPOTIFY", Categoria.SUSCRIPCIONES) +
            Casa.mov(Casa.ANA, "2026-09-11", -1_199, "SPOTIFY", Categoria.SUSCRIPCIONES)
        val r = recibos(spotify, dia("2026-09-15")).single()
        assertEquals(Dinero(1_199), r.importe)
        assertFalse(r.variable)
        assertEquals(CambioDePrecio(Dinero(1_099), Dinero(1_199), dia("2026-09-11"), dia("2026-09-11"), 1), r.cambio)
        val cambio = r.cambio!!
        assertTrue(cambio.sube)
        assertEquals(Dinero(100), cambio.diferencia)
        assertEquals(Dinero(1_200), cambio.alAno)
        assertEquals(BigDecimal("9.1"), cambio.porcentaje)
        assertTrue(r.subeHacePoco)
        assertFalse(r.bajaHacePoco)
        assertEquals(Dinero(14_388), r.alAno)
        // Octubre ya se espera al precio nuevo.
        assertEquals(Dinero(1_199), prever(spotify, dia("2026-10-01")).cargos.single().importe)
        // La marca de la lista dura tres meses; el cambio sigue en su historia.
        val diciembre = spotify + Casa.cadaMes(Casa.ANA, listOf("2026-10", "2026-11", "2026-12"), 11, -1_199, "SPOTIFY", Categoria.SUSCRIPCIONES)
        val despues = recibos(diciembre, dia("2026-12-20")).single()
        assertFalse(despues.cambioReciente)
        assertEquals(dia("2026-09-11"), despues.cambio!!.desde)
    }

    @Test
    fun unaSubidaGrandePartelaSerieYElReciboLaJunta() {
        // De 1,99 € a 2,99 €: con tanta diferencia son dos series, pero es el mismo recibo.
        val nube = Casa.cadaMes(Casa.ANA, meses("2026-01", "2026-06"), 2, -199, "GOOGLE STORAGE", Categoria.SUSCRIPCIONES) +
            Casa.cadaMes(Casa.ANA, listOf("2026-07", "2026-08", "2026-09"), 2, -299, "GOOGLE STORAGE", Categoria.SUSCRIPCIONES)
        val r = recibos(nube, dia("2026-09-20")).single()
        assertEquals(9, r.cobros.size)
        assertEquals(Dinero(299), r.importe)
        assertEquals(CambioDePrecio(Dinero(199), Dinero(299), dia("2026-07-02"), dia("2026-07-02"), 1), r.cambio)
        // No es nuevo, ni la serie de 1,99 € parece cancelada: el comercio ya cobraba.
        assertEquals(EstadoRecibo.ACTIVO, r.estado)
        assertTrue(r.subeHacePoco)
    }

    @Test
    fun fueraDeLasSuscripcionesElPrecioNuevoSeDaPorBuenoConElSegundoCargo() {
        val antes = Casa.cadaMes(Casa.CONJUNTA, meses("2026-01", "2026-08"), 5, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO)
        val septiembre = antes + Casa.mov(Casa.CONJUNTA, "2026-09-05", -4_500, "TELEFONO INVENTADO", Categoria.TELEFONO)
        // Con un solo cargo de 45 € puede ser un mes con más llamadas: aún no ha cambiado de precio.
        val r = recibos(septiembre, dia("2026-09-10")).single()
        assertNull(r.cambio)
        assertEquals(Dinero(3_600), r.importe)
        assertEquals(dia("2026-09-05"), r.ultimo.fecha)
        assertEquals(dia("2026-10-05"), r.siguiente)
        // Con el segundo, sí, y desde el primero.
        val octubre = septiembre + Casa.mov(Casa.CONJUNTA, "2026-10-05", -4_500, "TELEFONO INVENTADO", Categoria.TELEFONO)
        val r2 = recibos(octubre, dia("2026-10-10")).single()
        assertEquals(CambioDePrecio(Dinero(3_600), Dinero(4_500), dia("2026-09-05"), dia("2026-10-05"), 1), r2.cambio)
        assertEquals(Dinero(4_500), r2.importe)
        assertFalse(r2.variable)
        // Y noviembre se espera a 45 €, sin «≈».
        val noviembre = prever(octubre, dia("2026-11-02")).cargos.single()
        assertEquals(Dinero(4_500), noviembre.importe)
        assertFalse(noviembre.variable)
    }

    @Test
    fun losCentimosDeRedondeoYElCambioDeMonedaNoSonUnCambioDePrecio() {
        fun cobros(vararg centimos: Long) = centimos.mapIndexed { i, c -> CobroRecibo(LocalDate.of(2026, 1, 5).plusMonths(i.toLong()), Dinero(c), "c$i") }
        assertNull(Recibos.cambio(cobros(2_785, 2_785, 2_785, 2_786, 2_786), 1, Categoria.SEGUROS))
        // Una suscripción que cobra en dólares baila unos céntimos cada mes.
        assertNull(Recibos.cambio(cobros(1_840, 1_862, 1_855, 1_890, 1_871, 1_905), 1, Categoria.SUSCRIPCIONES))
        // 0,50 € y más de un 1 % ya es un cambio; 0,49 €, no.
        assertNotNull(Recibos.cambio(cobros(1_099, 1_099, 1_099, 1_149), 1, Categoria.SUSCRIPCIONES))
        assertNull(Recibos.cambio(cobros(1_099, 1_099, 1_099, 1_148), 1, Categoria.SUSCRIPCIONES))
        // Un precio de antes que no se ha repetido no es un precio: tres cargos cada mes, dos cada pocos meses, uno cada año.
        assertNull(Recibos.cambio(cobros(1_099, 1_099, 1_199), 1, Categoria.SUSCRIPCIONES))
        assertNotNull(Recibos.cambio(cobros(4_700, 4_700, 5_200, 5_200), 3, Categoria.HOGAR))
        assertNotNull(Recibos.cambio(cobros(41_260, 45_500), 12, Categoria.SEGUROS))
        // Bajar también es cambiar.
        val baja = Recibos.cambio(cobros(1_299, 1_299, 1_299, 999), 1, Categoria.SUSCRIPCIONES)!!
        assertFalse(baja.sube)
        assertEquals(Dinero(-300), baja.diferencia)
        // El alquiler sube con el IPC: 22 € de 890 € es un cambio; 9 € de 1.000 €, no.
        assertFalse(Recibos.mismoPrecio(Dinero(89_000), Dinero(91_200)))
        assertTrue(Recibos.mismoPrecio(Dinero(100_000), Dinero(100_900)))
        // La luz, que baila de verdad, no cambia de precio.
        assertNull(Recibos.cambio(cobros(6_000, 9_800, 7_200, 5_400, 8_000), 1, Categoria.HOGAR))
    }

    @Test
    fun unReciboEsNuevoSoloSiAntesNoHabiaNadaYHayDatosParaSaberlo() {
        val canal = Casa.cadaMes(Casa.ANA, listOf("2026-08", "2026-09", "2026-10"), 2, -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES)
        val desdeJunio = Casa.mov(Casa.ANA, "2026-06-28", 224_000, "NOMINA EMPRESA INVENTADA SL", Categoria.NOMINA)
        assertEquals(EstadoRecibo.NUEVO, recibos(canal + desdeJunio).single().estado)
        // Sin datos de antes no se sabe.
        assertEquals(EstadoRecibo.ACTIVO, recibos(canal).single().estado)
        // A los tres meses del primer cargo ya no es nuevo.
        val noviembre = canal + desdeJunio + Casa.mov(Casa.ANA, "2026-11-02", -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES)
        assertEquals(EstadoRecibo.ACTIVO, recibos(noviembre, dia("2026-11-05")).single().estado)
        // Lo que llega sin concepto también, por su importe.
        val broker = Casa.cadaMes(Casa.BROKER, listOf("2026-08", "2026-09", "2026-10"), 1, -999, "") +
            Casa.mov(Casa.BROKER, "2026-06-02", 25_000, "", Categoria.OTROS_INGRESOS)
        assertEquals(EstadoRecibo.NUEVO, recibos(broker).single().estado)
    }

    @Test
    fun loQueDejaDeLlegarPareceCanceladoUnTiempo() {
        val musica = Casa.cadaMes(Casa.ANA, meses("2026-01", "2026-06"), 10, -799, "MUSICA INVENTADA", Categoria.SUSCRIPCIONES)
        val streamflix = Casa.cadaMes(Casa.ANA, meses("2026-01", "2026-08"), 4, -1_399, "STREAMFLIX.COM", Categoria.SUSCRIPCIONES)
        val p = prever(musica + streamflix, dia("2026-09-01"))
        // La música ya no se espera.
        assertEquals(listOf("STREAMFLIX.COM"), p.cargos.map { it.nombre })
        val cancelada = p.recibos.de("MUSICA INVENTADA")
        assertEquals(EstadoRecibo.PARECE_CANCELADO, cancelada.estado)
        assertFalse(cancelada.activo)
        assertEquals(dia("2026-07-10"), cancelada.siguiente)
        assertEquals(Dinero(799), cancelada.importe)
        assertEquals(6, cancelada.cobros.size)
        val grupos = Recibos.agrupar(p.recibos, emptySet())
        assertEquals(listOf("MUSICA INVENTADA"), grupos.cancelados.map { it.nombre })
        assertEquals(listOf("STREAMFLIX.COM"), grupos.activos.map { it.nombre })
        // Lo que suman al mes y al año es solo lo que se cobra.
        assertEquals(Dinero(1_399), grupos.alMes)
        assertEquals(Dinero(16_788), grupos.alAno)
        // Se enseña hasta seis meses después de cuando tocaba.
        assertEquals(1, recibos(musica, dia("2027-01-09")).size)
        assertTrue(recibos(musica, dia("2027-01-11")).isEmpty())
        // Uno que lleva unos días de retraso sigue activo, con retraso.
        val tarde = recibos(streamflix, dia("2026-09-15")).single()
        assertEquals(EstadoRecibo.ACTIVO, tarde.estado)
        assertTrue(tarde.retrasado)
        assertEquals(dia("2026-09-04"), tarde.siguiente)
    }

    @Test
    fun loQueNoEsUnReciboNoSeEsperaPeroSigueALaVista() {
        val gimnasio = Casa.cadaMes(Casa.CONJUNTA, Casa.DE_JUNIO_A_SEPTIEMBRE, 8, -3_490, "GIMNASIO INVENTADO CUOTA")
        val streamflix = Casa.cadaMes(Casa.ANA, Casa.DE_JUNIO_A_SEPTIEMBRE, 4, -1_399, "STREAMFLIX.COM", Categoria.SUSCRIPCIONES)
        val movs = gimnasio + streamflix
        val gym = prever(movs).recibos.de("GIMNASIO INVENTADO CUOTA")
        assertEquals("casa|gimnasio inventado|1", gym.idBase)
        assertEquals(gym.idBase, gym.claveParaOcultar)

        val sin = prever(movs, ocultos = setOf(gym.claveParaOcultar))
        assertEquals(listOf("STREAMFLIX.COM"), sin.cargos.map { it.nombre })
        assertEquals(Dinero(300_000), sin.saldos.first { it.cuentaId == "casa" }.finDeMes)
        assertTrue(sin.series.none { it.clave == "gimnasio inventado" })
        assertEquals(setOf(gym.claveParaOcultar), sin.ocultos)
        // No se borra nada: sigue entre los recibos, aparte.
        assertEquals(2, sin.recibos.size)
        val grupos = Recibos.agrupar(sin.recibos, sin.ocultos)
        assertEquals(listOf(gym.id), grupos.ocultos.map { it.id })
        assertEquals(listOf("STREAMFLIX.COM"), grupos.activos.map { it.nombre })
        assertEquals(gym, grupos.recibo(gym.id))
        // Deshacer es volver a contarlo.
        assertEquals(2, prever(movs).cargos.size)
    }

    @Test
    fun dosSuscripcionesDelMismoComercioEnLaMismaCuentaSonDosRecibos() {
        val movs = Casa.cadaMes(Casa.ANA, Casa.DE_JUNIO_A_SEPTIEMBRE, 4, -1_399, "STREAMFLIX.COM", Categoria.SUSCRIPCIONES) +
            Casa.cadaMes(Casa.ANA, Casa.DE_JUNIO_A_SEPTIEMBRE, 17, -999, "STREAMFLIX.COM", Categoria.SUSCRIPCIONES)
        val r = recibos(movs)
        assertEquals(setOf("ana|streamflix|1|d4", "ana|streamflix|1|d17"), r.map { it.id }.toSet())
        val caro = r.single { it.dia == 4 }
        assertEquals(caro.idConDia, caro.claveParaOcultar)
        // Ocultar uno no oculta el otro.
        assertEquals(listOf(17), prever(movs, ocultos = setOf(caro.claveParaOcultar)).cargos.map { it.fecha.dayOfMonth })
        // Lo ocultado por el comercio entero sí oculta los dos.
        assertTrue(prever(movs, ocultos = setOf(caro.idBase)).cargos.isEmpty())
    }

    @Test
    fun lasSeccionesVanEnSuOrdenConLoQueSuman() {
        val movs = Casa.cadaMes(Casa.CONJUNTA, Casa.DE_JUNIO_A_SEPTIEMBRE, 3, -89_000, "RECIBO ALQUILER INVENTADO", Categoria.HOGAR) +
            Casa.cadaMes(Casa.CONJUNTA, Casa.DE_JUNIO_A_SEPTIEMBRE, 5, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO) +
            Casa.cadaMes(Casa.ANA, Casa.DE_JUNIO_A_SEPTIEMBRE, 4, -1_399, "STREAMFLIX.COM", Categoria.SUSCRIPCIONES) +
            Casa.cadaMes(Casa.ANA, Casa.DE_JUNIO_A_SEPTIEMBRE, 21, -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES) +
            seguro
        val grupos = Recibos.agrupar(recibos(movs), emptySet())
        assertEquals(listOf(TipoRecibo.SUSCRIPCIONES, TipoRecibo.CASA, TipoRecibo.TELEFONO, TipoRecibo.SEGUROS), grupos.secciones.map { it.tipo })
        assertEquals(listOf("STREAMFLIX.COM", "CANAL INVENTADO PLUS"), grupos.secciones.first().recibos.map { it.nombre })
        assertEquals(Dinero(2_298), grupos.secciones.first().alMes)
        assertEquals(Dinero(89_000 + 3_600 + 1_399 + 899 + 3_792), grupos.alMes)
        assertEquals(Dinero(12 * (89_000 + 3_600 + 1_399 + 899) + 45_500), grupos.alAno)
        assertTrue(grupos.aproximado)
        assertFalse(grupos.vacio)
        // En la vista de Ana, solo lo suyo.
        assertEquals(listOf("STREAMFLIX.COM", "CANAL INVENTADO PLUS"), Recibos.agrupar(recibos(movs, vista = Vista.P1), emptySet()).activos.map { it.nombre })
        assertTrue(Recibos.agrupar(emptyList(), emptySet()).vacio)
    }
}
