package es.carteraconjunta.core.avisos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.avisos.AvisoInteligente.CargoRepetido
import es.carteraconjunta.core.avisos.AvisoInteligente.GastoFueraDeLoNormal
import es.carteraconjunta.core.avisos.AvisoInteligente.NominaRecibida
import es.carteraconjunta.core.avisos.AvisoInteligente.PresupuestoAlcanzado
import es.carteraconjunta.core.avisos.AvisoInteligente.ReciboMasCaro
import es.carteraconjunta.core.avisos.AvisoInteligente.SaldoEnNegativo
import es.carteraconjunta.core.avisos.Hogar.ANA
import es.carteraconjunta.core.avisos.Hogar.ANTERIORES
import es.carteraconjunta.core.avisos.Hogar.BROKER
import es.carteraconjunta.core.avisos.Hogar.CASA
import es.carteraconjunta.core.avisos.Hogar.HOY
import es.carteraconjunta.core.avisos.Hogar.datos
import es.carteraconjunta.core.avisos.Hogar.hace
import es.carteraconjunta.core.avisos.Hogar.mov
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** Cada regla de los avisos inteligentes, con lo que avisa y lo que no. Datos inventados. */
class ReglasInteligentesTest {

    private fun revisar(d: DatosRevision) = AvisosInteligentes.revisar(d)

    private inline fun <reified T : AvisoInteligente> solo(avisos: List<AvisoInteligente>): List<T> = avisos.filterIsInstance<T>()

    // ---- Qué movimientos pueden avisar ----

    @Test
    fun soloAvisanLosNuevosDeLasCuentasDeInteresDeLosUltimosTresDiasYYaCategorizados() {
        val deHoy = mov(CASA, HOY, -1_000, "A")
        val deHaceTres = mov(CASA, hace(3), -1_000, "B")
        val deHaceCuatro = mov(CASA, hace(4), -1_000, "C")
        val deOtraCuenta = mov(BROKER, HOY, -1_000, "D")
        val sinCategoria = mov(ANA, HOY, -1_000, "E", categoria = null)
        val elegibles = AvisosInteligentes.elegibles(
            listOf(deHoy, deHaceTres, deHaceCuatro, deOtraCuenta, sinCategoria), HOY, setOf(CASA.id, ANA.id),
        )
        assertEquals(listOf(deHoy, deHaceTres), elegibles)
    }

    // ---- Gasto fuera de lo normal ----

    private val mercadona = "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA"

    @Test
    fun unGastoQueTriplicaLoNormalEnSuComercioAvisa() {
        val grande = mov(CASA, HOY, -16_000, mercadona, Categoria.SUPERMERCADO)
        val aviso = solo<GastoFueraDeLoNormal>(revisar(datos(listOf(grande), Hogar.compraDeLaSemana()))).single()
        assertEquals(CASA.id, aviso.cuentaId)
        assertEquals(HOY, aviso.fecha)
        assertEquals(Dinero(16_000), aviso.importe)
        // La mediana de las 24 compras de los seis meses anteriores: 44,00 €.
        assertEquals(Dinero(4_400), aviso.habitual)
        assertTrue(aviso.porComercio)
        assertEquals(mercadona, aviso.comercio)
        assertEquals(Categoria.SUPERMERCADO, aviso.categoria)
        assertEquals("fuera:casa:$HOY:16000", aviso.clave)
    }

    @Test
    fun siNoLlegaAlTripleOA50EurosMasNoAvisa() {
        val compras = Hogar.compraDeLaSemana()
        // El triple de 44,00 € son 132,00 €.
        val casi = mov(CASA, HOY, -13_100, mercadona, Categoria.SUPERMERCADO)
        assertTrue(solo<GastoFueraDeLoNormal>(revisar(datos(listOf(casi), compras))).isEmpty())
        // En la cafetería lo normal son 3 €: 45 € es quince veces más, pero no llega a 50 € por encima.
        val cafes = ANTERIORES.flatMap { mes -> (1..3).map { mov(CASA, mes.atDay(it * 5), -300, "CAFETERIA LA TERTULIA", Categoria.RESTAURANTES) } }
        val comida = mov(CASA, HOY, -4_500, "CAFETERIA LA TERTULIA", Categoria.RESTAURANTES)
        assertTrue(solo<GastoFueraDeLoNormal>(revisar(datos(listOf(comida), cafes))).isEmpty())
        val celebracion = mov(CASA, HOY, -5_400, "CAFETERIA LA TERTULIA", Categoria.RESTAURANTES)
        assertEquals(Dinero(300), solo<GastoFueraDeLoNormal>(revisar(datos(listOf(celebracion), cafes))).single().habitual)
    }

    /** Seis compras de 20 a 30 € en tiendas distintas, una por mes: la mediana de la categoría es 24,50 €. */
    private val comprasPequenas: List<Movimiento> = listOf(2_000L, 2_500L, 3_000L, 2_200L, 2_800L, 2_400L).mapIndexed { i, c ->
        mov(ANA, ANTERIORES[i].atDay(8), -c, listOf("AMAZON MARKETPLACE", "ZARA", "DECATHLON")[i % 3], Categoria.COMPRAS)
    }

    @Test
    fun enUnComercioNuevoSeComparaConSuCategoria() {
        val tele = mov(ANA, hace(1), -40_000, "MEDIAMARKT ZARAGOZA", Categoria.COMPRAS)
        val aviso = solo<GastoFueraDeLoNormal>(revisar(datos(listOf(tele), comprasPequenas))).single()
        assertEquals(Dinero(2_450), aviso.habitual)
        assertFalse(aviso.porComercio)
    }

    @Test
    fun loDeSiempreEnUnaTiendaCaraNoEsRaroAunqueLoSeaEnSuCategoria() {
        val ikea = listOf(mov(ANA, ANTERIORES[1].atDay(15), -30_000, "IKEA ZARAGOZA", Categoria.COMPRAS), mov(ANA, ANTERIORES[4].atDay(15), -28_000, "IKEA ZARAGOZA", Categoria.COMPRAS))
        val otraVez = mov(ANA, HOY, -32_000, "IKEA ZARAGOZA", Categoria.COMPRAS)
        assertTrue(solo<GastoFueraDeLoNormal>(revisar(datos(listOf(otraVez), comprasPequenas + ikea))).isEmpty())
    }

    @Test
    fun losRecibosQueSeRepitenLaInversionYLosTraspasosNoCuentan() {
        // La luz de cada mes es un recibo: si sube mucho avisa «Recibo más caro», no «Gasto fuera de lo normal».
        val luz = listOf(6_000L, 7_200L, 5_500L, 6_800L, 6_400L, 6_100L).mapIndexed { i, c ->
            mov(CASA, ANTERIORES[i].atDay(12), -c, "ENDESA ENERGIA RECIBO LUZ", Categoria.HOGAR)
        }
        val factura = mov(CASA, hace(2), -30_000, "ENDESA ENERGIA RECIBO LUZ", Categoria.HOGAR)
        val avisos = revisar(datos(listOf(factura), luz))
        assertTrue(solo<GastoFueraDeLoNormal>(avisos).isEmpty())
        assertEquals(Dinero(30_000), solo<ReciboMasCaro>(avisos).single().importe)

        val inversion = mov(BROKER, HOY, -50_000, "", Categoria.INVERSION)
        val traspaso = mov(ANA, HOY, -100_000, "TRASPASO A CUENTA DE CASA", Categoria.TRASPASO, par = "par-1")
        val llegada = mov(CASA, HOY, 100_000, "TRASPASO A CUENTA DE CASA", Categoria.TRASPASO, par = "par-1")
        val pequenos = ANTERIORES.flatMap { listOf(mov(BROKER, it.atDay(9), -1_000, "", Categoria.INVERSION), mov(ANA, it.atDay(9), -500, "TRASPASO A CUENTA DE CASA", Categoria.TRASPASO)) }
        assertTrue(revisar(datos(listOf(inversion, traspaso, llegada), pequenos)).isEmpty())
    }

    @Test
    fun loDevueltoSeRestaDelGasto() {
        val compras = Hogar.compraDeLaSemana()
        val grande = mov(CASA, HOY, -16_000, mercadona, Categoria.SUPERMERCADO)
        // Devuelta entera: no es un gasto fuera de lo normal.
        val entera = mov(CASA, HOY, 16_000, "DEVOLUCION MERCADONA AVDA. GOYA", Categoria.SUPERMERCADO, par = Devoluciones.parId(grande))
        assertTrue(solo<GastoFueraDeLoNormal>(revisar(datos(listOf(grande, entera), compras))).isEmpty())
        // Devuelta en parte: cuenta lo que queda (40 €, menos del triple de lo normal).
        val parte = mov(CASA, HOY, 12_000, "DEVOLUCION MERCADONA AVDA. GOYA", Categoria.SUPERMERCADO, par = Devoluciones.parId(grande))
        assertTrue(solo<GastoFueraDeLoNormal>(revisar(datos(listOf(grande, parte), compras))).isEmpty())
        // Y con lo que se devolvió de las compras de antes, lo normal baja: 120 € pasan a ser fuera de lo normal.
        val devueltas = compras.filterIndexed { i, _ -> i % 2 == 0 }.map {
            mov(CASA, it.fecha, -it.importe.centimos - 2_000, "DEVOLUCION MERCADONA AVDA. GOYA", Categoria.SUPERMERCADO, par = Devoluciones.parId(it))
        }
        val media = mov(CASA, HOY, -12_000, mercadona, Categoria.SUPERMERCADO)
        assertTrue(solo<GastoFueraDeLoNormal>(revisar(datos(listOf(media), compras))).isEmpty())
        val aviso = solo<GastoFueraDeLoNormal>(revisar(datos(listOf(media), compras + devueltas))).single()
        assertTrue(aviso.habitual < Dinero(4_400))
    }

    @Test
    fun sinComercioYEnOtrosGastosNoHayConQueComparar() {
        // Los pagos con tarjeta de Trade Republic llegan sin concepto y en otros gastos.
        val pagos = ANTERIORES.flatMap { mes -> (1..4).map { mov(BROKER, mes.atDay(it * 6), -1_500, "") } }
        val grande = mov(BROKER, HOY, -30_000, "")
        assertTrue(solo<GastoFueraDeLoNormal>(revisar(datos(listOf(grande), pagos))).isEmpty())
    }

    @Test
    fun unGastoDeHaceMasDeTresDiasNoAvisa() {
        val grande = mov(CASA, hace(4), -16_000, mercadona, Categoria.SUPERMERCADO)
        assertTrue(revisar(datos(listOf(grande), Hogar.compraDeLaSemana())).isEmpty())
    }

    @Test
    fun conSuInterruptorApagadoNoAvisa() {
        val grande = mov(CASA, HOY, -16_000, mercadona, Categoria.SUPERMERCADO)
        val activos = TipoInteligente.entries.toSet() - TipoInteligente.FUERA_DE_LO_NORMAL
        assertTrue(revisar(datos(listOf(grande), Hogar.compraDeLaSemana(), activos = activos)).isEmpty())
    }

    @Test
    fun deUnaCuentaQueNoEsDeInteresNoAvisa() {
        val grande = mov(CASA, HOY, -16_000, mercadona, Categoria.SUPERMERCADO)
        assertTrue(revisar(datos(listOf(grande), Hogar.compraDeLaSemana(), cuentasDeInteres = setOf(ANA.id))).isEmpty())
    }

    // ---- Cargo repetido ----

    private fun repetidos(nuevos: List<Movimiento>, antes: List<Movimiento> = emptyList()) =
        ReglasInteligentes.cargosRepetidos(nuevos, antes + nuevos)

    @Test
    fun dosCargosIgualesDelMismoComercioEnDosDiasAvisan() {
        val ayer = mov(CASA, hace(1), -3_785, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA", Categoria.SUPERMERCADO)
        val hoy = mov(CASA, HOY, -3_785, "COMPRA TARJ. 9876 MERCADONA AVDA. GOYA", Categoria.SUPERMERCADO)
        val aviso = repetidos(listOf(hoy), listOf(ayer)).single()
        assertEquals(CASA.id, aviso.cuentaId)
        assertEquals(Dinero(3_785), aviso.importe)
        assertEquals(listOf(hace(1), HOY), aviso.fechas)
        assertEquals(2, aviso.veces)
        assertEquals("COMPRA TARJ. 1234 MERCADONA AVDA. GOYA", aviso.comercio)
        // Si llegan los dos a la vez es el mismo aviso.
        assertEquals(aviso.clave, repetidos(listOf(ayer, hoy)).single().clave)
        // Y lo ve la revisión entera.
        assertEquals(aviso, solo<CargoRepetido>(revisar(datos(listOf(hoy), listOf(ayer)))).single())
    }

    @Test
    fun unTercerCargoNoEsOtroAviso() {
        val primero = mov(CASA, hace(1), -3_785, mercadona, Categoria.SUPERMERCADO)
        val segundo = mov(CASA, HOY, -3_785, mercadona, Categoria.SUPERMERCADO)
        val tercero = mov(CASA, HOY, -3_785, mercadona, Categoria.SUPERMERCADO)
        val conDos = repetidos(listOf(segundo), listOf(primero)).single()
        val conTres = repetidos(listOf(tercero), listOf(primero, segundo)).single()
        assertEquals(conDos.clave, conTres.clave)
        assertEquals(3, conTres.veces)
    }

    @Test
    fun aDosDiasConOtroImporteEnOtraCuentaODeOtroComercioNoEsRepetido() {
        val antes = mov(CASA, hace(2), -3_785, mercadona, Categoria.SUPERMERCADO)
        assertTrue(repetidos(listOf(mov(CASA, HOY, -3_785, mercadona, Categoria.SUPERMERCADO)), listOf(antes)).isEmpty())
        val ayer = mov(CASA, hace(1), -3_785, mercadona, Categoria.SUPERMERCADO)
        assertTrue(repetidos(listOf(mov(CASA, HOY, -3_786, mercadona, Categoria.SUPERMERCADO)), listOf(ayer)).isEmpty())
        assertTrue(repetidos(listOf(mov(ANA, HOY, -3_785, mercadona, Categoria.SUPERMERCADO)), listOf(ayer)).isEmpty())
        assertTrue(repetidos(listOf(mov(CASA, HOY, -3_785, "LIDL SUPERMERCADOS", Categoria.SUPERMERCADO)), listOf(ayer)).isEmpty())
    }

    @Test
    fun conElMismoTextoSinComercioTambienAvisa() {
        // «TRANSFERENCIA 0042» no deja comercio: cuenta el texto entero.
        val ayer = mov(ANA, hace(1), -12_000, "TRANSFERENCIA 0042")
        val hoy = mov(ANA, HOY, -12_000, "TRANSFERENCIA 0042")
        assertEquals("transferencia 0042", repetidos(listOf(hoy), listOf(ayer)).single().texto)
        assertTrue(repetidos(listOf(mov(ANA, HOY, -12_000, "TRANSFERENCIA 0043")), listOf(ayer)).isEmpty())
    }

    @Test
    fun lasDosCuotasDeCadaMesNoSonUnError() {
        // Dos cuotas iguales del gimnasio el mismo día, una de cada uno: cada mes igual.
        val antes = ANTERIORES.takeLast(3).flatMap { mes -> List(2) { mov(CASA, mes.atDay(13), -3_490, "GIMNASIO DELICIAS CUOTA") } }
        val nuevas = List(2) { mov(CASA, hace(1), -3_490, "GIMNASIO DELICIAS CUOTA") }
        assertTrue(repetidos(nuevas, antes).isEmpty())
        // La primera vez sí avisa: aún no se sabe que son dos.
        assertEquals(1, repetidos(nuevas).size)
    }

    @Test
    fun dosCafesElCajeroLosBizumYElTransporteNoAvisan() {
        fun dos(centimos: Long, texto: String, categoria: Categoria) =
            repetidos(listOf(mov(CASA, HOY, centimos, texto, categoria)), listOf(mov(CASA, HOY, centimos, texto, categoria)))
        assertTrue(dos(-240, "CAFETERIA LA TERTULIA", Categoria.RESTAURANTES).isEmpty())
        assertTrue(dos(-5_000, "CAJERO RETIRADA EFECTIVO", Categoria.EFECTIVO).isEmpty())
        assertTrue(dos(-2_000, "BIZUM A PABLO REGALO", Categoria.BIZUM).isEmpty())
        assertTrue(dos(-2_590, "RENFE VIAJEROS", Categoria.TRANSPORTE).isEmpty())
        // Un mismo menú de 12,50 € sí: pasa del mínimo.
        assertEquals(1, dos(-1_250, "RESTAURANTE CASA PASCUAL", Categoria.RESTAURANTES).size)
    }

    @Test
    fun sinConceptoNoSeSabeSiEsElMismoComercio() {
        // Trade Republic sin CSV: dos pagos de 50 € el mismo día pueden ser dos compras o dos planes aún sin detectar.
        assertTrue(repetidos(listOf(mov(BROKER, HOY, -5_000, "")), listOf(mov(BROKER, HOY, -5_000, ""))).isEmpty())
    }

    @Test
    fun lasEjecucionesDeLosPlanesYLosTraspasosNoSonCargos() {
        val planes = List(2) { mov(BROKER, HOY, -5_000, "", Categoria.INVERSION) }
        assertTrue(repetidos(planes).isEmpty())
        val traspasos = List(2) { mov(ANA, HOY, -20_000, "TRASPASO A CUENTA DE CASA", Categoria.TRASPASO) }
        assertTrue(repetidos(traspasos).isEmpty())
    }

    @Test
    fun siYaSeHaDevueltoElCargoDeMasNoAvisa() {
        val ayer = mov(CASA, hace(1), -3_785, mercadona, Categoria.SUPERMERCADO)
        val hoy = mov(CASA, HOY, -3_785, mercadona, Categoria.SUPERMERCADO)
        val devolucion = mov(CASA, HOY, 3_785, "DEVOLUCION COMPRA MERCADONA", Categoria.SUPERMERCADO)
        assertTrue(repetidos(listOf(hoy, devolucion), listOf(ayer)).isEmpty())
    }

    @Test
    fun siUnoDeLosDosYaTieneSuDevolucionNoAvisa() {
        val ayer = mov(CASA, hace(1), -3_785, mercadona, Categoria.SUPERMERCADO)
        val hoy = mov(CASA, HOY, -3_785, mercadona, Categoria.SUPERMERCADO)
        // Una devolución parcial emparejada con el cargo de ayer: el banco ya lo está arreglando.
        val parcial = mov(CASA, HOY, 1_000, "DEVOLUCION MERCADONA", Categoria.SUPERMERCADO, par = Devoluciones.parId(ayer))
        assertTrue(repetidos(listOf(hoy, parcial), listOf(ayer)).isEmpty())
    }

    @Test
    fun dosCargosViejosNoAvisan() {
        val antes = mov(CASA, hace(5), -3_785, mercadona, Categoria.SUPERMERCADO)
        val viejo = mov(CASA, hace(4), -3_785, mercadona, Categoria.SUPERMERCADO)
        assertTrue(revisar(datos(listOf(viejo), listOf(antes))).isEmpty())
    }

    // ---- Recibo más caro ----

    private val streamflix = "STREAMFLIX.COM 0915"

    /** La suscripción, a 12,99 € el día 13 de cada mes de los seis anteriores. */
    private val suscripcion = Hogar.cadaMes(ANA, ANTERIORES, 13, -1_299, streamflix, Categoria.SUSCRIPCIONES)

    private fun recibos(nuevos: List<Movimiento>, antes: List<Movimiento>, hoy: LocalDate = HOY) =
        solo<ReciboMasCaro>(revisar(datos(nuevos, antes, activos = setOf(TipoInteligente.RECIBO_MAS_CARO), hoy = hoy)))

    @Test
    fun unaSuscripcionQueSubeUnEuroAvisaYElMesSiguienteNo() {
        val octubre = mov(ANA, hace(1), -1_399, streamflix, Categoria.SUSCRIPCIONES)
        val aviso = recibos(listOf(octubre), suscripcion).single()
        assertEquals(ANA.id, aviso.cuentaId)
        assertEquals(hace(1), aviso.fecha)
        assertEquals(Dinero(1_399), aviso.importe)
        assertEquals(Dinero(1_299), aviso.antes)
        assertEquals(Dinero(100), aviso.subida)
        assertFalse(aviso.variable)
        assertEquals(Categoria.SUSCRIPCIONES, aviso.categoria)
        assertEquals(streamflix, aviso.comercio)

        // En noviembre llega al precio nuevo: ya no es más caro que antes.
        val noviembre = mov(ANA, LocalDate.parse("2026-11-13"), -1_399, streamflix, Categoria.SUSCRIPCIONES)
        assertTrue(recibos(listOf(noviembre), suscripcion + octubre, hoy = LocalDate.parse("2026-11-14")).isEmpty())
    }

    @Test
    fun subirUnosCentimosNoEsNoticia() {
        val octubre = mov(ANA, hace(1), -1_329, streamflix, Categoria.SUSCRIPCIONES)
        assertTrue(recibos(listOf(octubre), suscripcion).isEmpty())
        // Ni bajar.
        assertTrue(recibos(listOf(mov(ANA, hace(1), -999, streamflix, Categoria.SUSCRIPCIONES)), suscripcion).isEmpty())
    }

    @Test
    fun unaSubidaGrandeDeUnPrecioFijoTambienAvisa() {
        // 15,99 € se sale de la serie (más de un 10 %), y aun así es el recibo de este mes.
        val octubre = mov(ANA, hace(1), -1_599, streamflix, Categoria.SUSCRIPCIONES)
        val aviso = recibos(listOf(octubre), suscripcion).single()
        assertEquals(Dinero(1_299), aviso.antes)
        assertEquals(Dinero(300), aviso.subida)
    }

    @Test
    fun laLuzSoloAvisaSiSubeMucho() {
        val luz = listOf(6_000L, 7_200L, 5_500L, 6_800L, 6_400L, 6_100L).mapIndexed { i, c ->
            mov(CASA, ANTERIORES[i].atDay(12), -c, "ENDESA ENERGIA RECIBO LUZ", Categoria.HOGAR)
        }
        // La mediana de las tres anteriores es 64,00 €: 92,00 € es un 44 % más.
        val cara = recibos(listOf(mov(CASA, hace(2), -9_200, "ENDESA ENERGIA RECIBO LUZ", Categoria.HOGAR)), luz).single()
        assertEquals(Dinero(6_400), cara.antes)
        assertTrue(cara.variable)
        // 75,00 € es un 17 % más: lo normal en la luz.
        assertTrue(recibos(listOf(mov(CASA, hace(2), -7_500, "ENDESA ENERGIA RECIBO LUZ", Categoria.HOGAR)), luz).isEmpty())
    }

    @Test
    fun elReciboDelUltimoDiaDelMesQueLlegaElUnoTambienAvisa() {
        val antes = Hogar.cadaMes(ANA, (6L downTo 1L).map { YearMonth.of(2026, 10).minusMonths(it) }, 30, -1_299, streamflix, Categoria.SUSCRIPCIONES)
        val octubre = mov(ANA, LocalDate.parse("2026-10-30"), -1_399, streamflix, Categoria.SUSCRIPCIONES)
        val aviso = recibos(listOf(octubre), antes, hoy = LocalDate.parse("2026-11-01")).single()
        assertEquals(LocalDate.parse("2026-10-30"), aviso.fecha)
    }

    @Test
    fun unReciboDevueltoNoAvisa() {
        val octubre = mov(ANA, hace(1), -1_599, streamflix, Categoria.SUSCRIPCIONES)
        val devuelto = mov(ANA, HOY, 1_599, "DEVOLUCION RECIBO STREAMFLIX.COM", Categoria.SUSCRIPCIONES, par = Devoluciones.parId(octubre))
        assertTrue(recibos(listOf(octubre, devuelto), suscripcion).isEmpty())
    }

    @Test
    fun elMismoPrecioNuevoEsElMismoAviso() {
        val octubre = mov(ANA, hace(1), -1_399, streamflix, Categoria.SUSCRIPCIONES)
        val otroDia = octubre.copy(id = "otro", fecha = HOY)
        assertEquals(recibos(listOf(octubre), suscripcion).single().clave, recibos(listOf(otroDia), suscripcion).single().clave)
    }

    // ---- Saldo en negativo ----

    private val anaConPoco = Hogar.cuenta("ana", Titular.P1, 10_000)

    /** El alquiler de Ana, 900 € el día 20 de cada mes de los cinco anteriores. */
    private val alquiler = Hogar.cadaMes(anaConPoco, ANTERIORES.takeLast(5), 20, -90_000, "RECIBO ALQUILER PISO", Categoria.HOGAR)

    private fun saldos(saldo: Long, avisados: Map<String, SaldoAvisado> = emptyMap(), deInteres: Set<String> = Hogar.TODAS) =
        solo<SaldoEnNegativo>(
            revisar(
                datos(
                    emptyList(), alquiler, activos = setOf(TipoInteligente.SALDO_EN_NEGATIVO), cuentasDeInteres = deInteres,
                    cuentas = listOf(CASA, Hogar.cuenta("ana", Titular.P1, saldo), BROKER), saldosAvisados = avisados,
                ),
            ),
        )

    @Test
    fun unaCuentaQueSeQuedariaEnNegativoAvisaUnaVezAlMesYOtraSiEmpeoraMucho() {
        val aviso = saldos(10_000).single()
        assertEquals(ANA.id, aviso.cuentaId)
        assertEquals(LocalDate.parse("2026-10-20"), aviso.dia)
        assertEquals(Dinero(-80_000), aviso.minimo)
        assertEquals(Dinero(10_000), aviso.saldoHoy)
        assertFalse(aviso.yaEnNegativo)
        assertFalse(aviso.empeora)
        assertEquals("saldo:ana:2026-10", aviso.clave)

        // Ya avisado: con lo mismo, o un poco peor, nada más ese mes.
        val dicho = mapOf(ANA.id to SaldoAvisado(Dinero(-80_000), peorAvisado = false))
        assertTrue(saldos(10_000, dicho).isEmpty())
        assertTrue(saldos(-50_000, dicho).isEmpty())
        // Mucho peor (el doble de negativo y 100 € más): un segundo aviso, con lo que se dijo antes.
        val peor = saldos(-90_000, dicho).single()
        assertTrue(peor.empeora)
        assertTrue(peor.yaEnNegativo)
        assertEquals(HOY, peor.dia)
        assertEquals(Dinero(-180_000), peor.minimo)
        assertEquals(Dinero(-80_000), peor.antes)
        assertEquals("saldo:ana:2026-10:peor", peor.clave)
        // Y ya ninguno más.
        assertTrue(saldos(-500_000, mapOf(ANA.id to SaldoAvisado(Dinero(-80_000), peorAvisado = true))).isEmpty())
    }

    @Test
    fun conSaldoDeSobraODeOtraCuentaNoAvisa() {
        assertTrue(saldos(100_000).isEmpty())
        assertTrue(saldos(10_000, deInteres = setOf(CASA.id)).isEmpty())
    }

    /**
     * Ana cobra la nómina el día 5 y paga un seguro de 150 € el día 2. Con 100 € hoy (14 de octubre), este mes llega,
     * pero el 2 de noviembre, tres días antes de la nómina, se quedaría en -50 €.
     */
    private fun hastaLaNomina(avisadosNoviembre: Map<String, SaldoAvisado> = emptyMap()): List<SaldoEnNegativo> {
        val meses = ANTERIORES + YearMonth.from(HOY)
        val movs = Hogar.cadaMes(anaConPoco, meses, 5, 200_000, "NOMINA TALLERES INVENTADOS", Categoria.NOMINA) +
            Hogar.cadaMes(anaConPoco, meses, 2, -15_000, "SEGURO INVENTADO", Categoria.SEGUROS)
        val d = datos(
            emptyList(), movs, activos = setOf(TipoInteligente.SALDO_EN_NEGATIVO),
            cuentas = listOf(CASA, anaConPoco, BROKER),
        ).copy(saldosAvisadosSiguiente = avisadosNoviembre)
        return solo(revisar(d))
    }

    @Test
    fun siLaNominaLlegaElMesQueVieneMiraHastaElDiaAntes() {
        val aviso = hastaLaNomina().single()
        assertEquals(ANA.id, aviso.cuentaId)
        assertEquals(LocalDate.parse("2026-11-02"), aviso.dia)
        assertEquals(Dinero(-5_000), aviso.minimo)
        assertEquals(LocalDate.parse("2026-11-05"), aviso.nomina)
        // Es del mes de su primer día en negativo: al empezar noviembre no se vuelve a decir.
        assertEquals("saldo:ana:2026-11", aviso.clave)
        assertTrue(hastaLaNomina(mapOf(ANA.id to SaldoAvisado(Dinero(-5_000), peorAvisado = false))).isEmpty())
    }

    @Test
    fun siLaNominaLlegaEsteMesMiraHastaFinDeMesComoSiempre() {
        // El alquiler del día 20 deja a Ana en negativo este mes; sin nómina, el aviso no dice ninguna.
        val aviso = saldos(10_000).single()
        assertNull(aviso.nomina)
        assertEquals(YearMonth.from(HOY), aviso.mes)
    }

    @Test
    fun empeorarMuchoEsElDobleDeNegativoYCienEurosMas() {
        assertTrue(ReglasInteligentes.empeoraMucho(Dinero(-5_000), Dinero(-15_000)))
        assertFalse(ReglasInteligentes.empeoraMucho(Dinero(-5_000), Dinero(-14_999)))
        assertTrue(ReglasInteligentes.empeoraMucho(Dinero(-50_000), Dinero(-100_000)))
        assertFalse(ReglasInteligentes.empeoraMucho(Dinero(-50_000), Dinero(-99_999)))
    }

    // ---- Presupuestos ----

    private val octubre = YearMonth.from(HOY)
    private val supermercado = Presupuesto(Presupuestos.id(Vista.TOTAL, Categoria.SUPERMERCADO, octubre), Vista.TOTAL, Categoria.SUPERMERCADO, Dinero(30_000), octubre)

    private fun presupuestos(gastado: Long, vistas: Set<Vista> = Vista.entries.toSet()) = solo<PresupuestoAlcanzado>(
        revisar(
            datos(
                listOf(mov(CASA, HOY, -gastado, mercadona, Categoria.SUPERMERCADO)), activos = setOf(TipoInteligente.PRESUPUESTO),
                presupuestos = listOf(supermercado), vistasDeInteres = vistas,
            ),
        ),
    )

    @Test
    fun alOchentaPorCientoYAlPasarDelLimite() {
        assertTrue(presupuestos(23_999).isEmpty())
        val al80 = presupuestos(24_500).single()
        assertEquals(PresupuestoAlcanzado.AL_LIMITE, al80.umbral)
        assertEquals(81, al80.porcentaje)
        assertEquals(Vista.TOTAL, al80.vista)
        assertEquals(Categoria.SUPERMERCADO, al80.categoria)
        assertEquals("presupuesto:total:supermercado:2026-10:80", al80.clave)
        assertTrue(al80.tambien.isEmpty())

        // Justo en el límite aún no se ha pasado.
        assertEquals(PresupuestoAlcanzado.AL_LIMITE, presupuestos(30_000).single().umbral)
        val pasado = presupuestos(31_000).single()
        assertEquals(PresupuestoAlcanzado.SUPERADO, pasado.umbral)
        assertEquals(Dinero(1_000), pasado.exceso)
        assertEquals(setOf(al80.clave), pasado.tambien)
    }

    @Test
    fun losPresupuestosCuentanDesdeElPrimerMovimientoGuardadoComoSuPantalla() {
        // La cuenta de casa tiene movimientos desde 2024, pero de los 24 meses leídos solo hay compras en los dos últimos
        // meses: sin las primeras fechas, la media de lo leído saldría de dos meses y no de seis, como en su pantalla.
        val primeras = mapOf(CASA.id to LocalDate.parse("2024-01-02"))
        val antes = Hogar.compraDeLaSemana(ANTERIORES.takeLast(2))
        val d = datos(
            listOf(mov(CASA, HOY, -10_000, mercadona, Categoria.SUPERMERCADO)), antes = antes,
            activos = setOf(TipoInteligente.PRESUPUESTO), presupuestos = listOf(supermercado),
        ).copy(primeras = primeras)
        val recibos = ProximosCargos.recibosQueFaltan(ProximosCargos.calcular(d.movimientos, d.cuentas, Vista.TOTAL, HOY, emptyList()))
        val pantalla = Presupuestos.progreso(
            listOf(supermercado), Analisis.resumen(d.movimientos, d.cuentas, Vista.TOTAL, octubre, primeras, recibos), Vista.TOTAL, HOY,
        ).single()
        val aviso = AvisosInteligentes.progresos(d, Vista.TOTAL).single()
        assertEquals(pantalla, aviso)
        assertNotEquals(pantalla.proyeccion, AvisosInteligentes.progresos(d.copy(primeras = null), Vista.TOTAL).single().proyeccion)
    }

    @Test
    fun soloLosPresupuestosDeLasVistasDeInteres() {
        assertTrue(presupuestos(31_000, vistas = setOf(Vista.P1, Vista.CONJUNTA)).isEmpty())
    }

    // ---- Nómina ----

    @Test
    fun laNominaAvisaSoloSiSeEnciende() {
        val nomina = mov(ANA, HOY, 224_000, "NOMINA TALLERES DEL EBRO SL", Categoria.NOMINA)
        assertTrue(revisar(datos(listOf(nomina), activos = TipoInteligente.deFabrica())).isEmpty())
        val aviso = solo<NominaRecibida>(revisar(datos(listOf(nomina)))).single()
        assertEquals(Dinero(224_000), aviso.importe)
        assertEquals(ANA.id, aviso.cuentaId)
        assertEquals("NOMINA TALLERES DEL EBRO SL", aviso.comercio)
        // Un ingreso que no es la nómina, no.
        assertTrue(revisar(datos(listOf(mov(ANA, HOY, 3_000, "BIZUM DE MARTA CENA", Categoria.BIZUM)))).isEmpty())
    }

    @Test
    fun deFabricaTodoEncendidoMenosLaNomina() {
        assertEquals(TipoInteligente.entries.toSet() - TipoInteligente.NOMINA, TipoInteligente.deFabrica())
        // Los ids se guardan en las preferencias: no se repiten.
        assertEquals(TipoInteligente.entries.size, TipoInteligente.entries.map { it.id }.toSet().size)
    }
}
