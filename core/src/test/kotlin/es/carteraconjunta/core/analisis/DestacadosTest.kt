package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** Datos de prueba inventados (ver [Casa]). */
class DestacadosTest {

    private val octubre = YearMonth.of(2026, 10)

    private fun dia(texto: String): LocalDate = LocalDate.parse(texto)

    /**
     * De junio a septiembre: la compra los días 3, 10, 17 y 24 (100 €), el alquiler el 5 (890 €) y la nómina el 28; y el
     * traspaso de [inicioDeAna].
     */
    private fun historia(): List<Movimiento> =
        inicioDeAna() + Casa.DE_JUNIO_A_SEPTIEMBRE.flatMap { mes -> compra(mes, 3, 10, 17, 24) + alquiler(mes) + nomina(mes) }

    /**
     * Un traspaso el 1 de junio en la cuenta de Ana, que no cuenta en las cifras: así su cuenta tiene movimientos desde los
     * primeros días de junio y ese mes cuenta en las medias ([Analisis.primerMes]).
     */
    private fun inicioDeAna() = listOf(Casa.mov(Casa.ANA, "2026-06-01", 5_000, "TRASPASO INVENTADO", Categoria.TRASPASO))

    private fun compra(mes: String, vararg dias: Int): List<Movimiento> =
        dias.map { Casa.mov(Casa.CONJUNTA, "$mes-${it.toString().padStart(2, '0')}", -10_000, "SUPER INVENTADO", Categoria.SUPERMERCADO) }

    private fun alquiler(mes: String) = Casa.mov(Casa.CONJUNTA, "$mes-05", -89_000, "RECIBO ALQUILER INVENTADO", Categoria.HOGAR)

    private fun nomina(mes: String) = Casa.mov(Casa.ANA, "$mes-28", 224_000, "NOMINA EMPRESA INVENTADA SL", Categoria.NOMINA)

    private fun limite(categoria: Categoria?, centimos: Long, vista: Vista = Vista.TOTAL) =
        Presupuesto(Presupuestos.id(vista, categoria, YearMonth.of(2026, 6)), vista, categoria, Dinero(centimos), YearMonth.of(2026, 6))

    /** Los destacados como los monta la app: el análisis del mes, el progreso de los presupuestos y la previsión. */
    private fun destacados(
        movs: List<Movimiento>,
        hoy: LocalDate,
        vista: Vista = Vista.TOTAL,
        cuentas: List<Cuenta> = Casa.CUENTAS,
        presupuestos: List<Presupuesto> = emptyList(),
        planes: List<Plan> = emptyList(),
        mes: YearMonth = YearMonth.from(hoy),
        ocultos: Set<String> = emptySet(),
        leidaHasta: (String) -> LocalDate? = { null },
    ): List<Destacado> {
        val analisis = Analisis.calcular(movs, cuentas, vista, mes, hoy)
        return Destacados.calcular(
            analisis,
            Totales.deLaVista(movs, cuentas, vista),
            Presupuestos.progreso(presupuestos, analisis.resumen, vista, hoy),
            ProximosCargos.calcular(movs, cuentas, vista, hoy, planes, ocultos),
            leidaHasta,
        )
    }

    private inline fun <reified T : Destacado> List<Destacado>.de(): List<T> = filterIsInstance<T>()

    @Test
    fun elSaldoQueQuedaEnNegativoVaSiempreElPrimero() {
        // Con 100 € en la cuenta de casa, el alquiler del día 5 la deja en negativo.
        val cuentas = listOf(Casa.cuenta("casa", Titular.CONJUNTA, 10_000), Casa.ANA)
        val movs = historia() + compra("2026-10", 3)
        val lista = destacados(movs, dia("2026-10-03"), cuentas = cuentas, presupuestos = listOf(limite(Categoria.SUPERMERCADO, 5_000)))

        assertEquals(Destacado.SaldoNegativo("casa", dia("2026-10-05"), Dinero(-79_000), Dinero(10_000)), lista[0])
        assertEquals(Gravedad.ALERTA, lista[0].gravedad)
        assertEquals(Destacado.PresupuestoSuperado(Categoria.SUPERMERCADO, Dinero(10_000), Dinero(5_000)), lista[1])
        assertEquals(Dinero(5_000), (lista[1] as Destacado.PresupuestoSuperado).exceso)
        assertTrue(lista[2] is Destacado.CierreDelMesAnterior)
        // En la vista de Ana no hay cuenta en apuros ni ese gasto.
        val deAna = destacados(movs, dia("2026-10-03"), Vista.P1, cuentas)
        assertTrue(deAna.de<Destacado.SaldoNegativo>().isEmpty())
    }

    @Test
    fun unPresupuestoSuperadoEsAlertaYElQueSeVaASuperarAviso() {
        val movs = historia() + compra("2026-10", 3, 10) + alquiler("2026-10") +
            Casa.mov(Casa.CONJUNTA, "2026-10-12", -3_500, "BAR INVENTADO", Categoria.RESTAURANTES)
        val presupuestos = listOf(limite(Categoria.SUPERMERCADO, 30_000), limite(Categoria.RESTAURANTES, 2_000), limite(Categoria.HOGAR, 200_000))
        val lista = destacados(movs, dia("2026-10-15"), presupuestos = presupuestos)

        assertEquals(Destacado.PresupuestoSuperado(Categoria.RESTAURANTES, Dinero(3_500), Dinero(2_000)), lista[0])
        // Supermercado: 200 € gastados más 400 € de media por los 16 días que faltan de 31.
        val riesgo = Destacado.PresupuestoEnRiesgo(Categoria.SUPERMERCADO, Dinero(20_000), Dinero(30_000), Dinero(40_645))
        assertEquals(riesgo, lista[1])
        assertEquals(Gravedad.AVISO, riesgo.gravedad)
        // El de hogar va bien: no se dice nada de él.
        assertEquals(1, lista.de<Destacado.PresupuestoSuperado>().size)
        assertEquals(1, lista.de<Destacado.PresupuestoEnRiesgo>().size)
        // El presupuesto de otra vista no cuenta en esta.
        assertTrue(destacados(movs, dia("2026-10-15"), Vista.CONJUNTA, presupuestos = presupuestos).de<Destacado.PresupuestoSuperado>().isEmpty())
    }

    @Test
    fun elGastoDelMesSeComparaConLaMediaALasMismasAlturas() {
        val hoy = dia("2026-10-15")
        val base = historia() + compra("2026-10", 3, 10) + alquiler("2026-10")
        // Los meses previos llevaban 1.090 € el día 15; este lleva 400 € más.
        val mas = destacados(base + Casa.mov(Casa.CONJUNTA, "2026-10-12", -40_000, "MUEBLES INVENTADOS", Categoria.COMPRAS), hoy)
        val ritmo = mas.de<Destacado.RitmoDeGasto>().single()
        assertEquals(Destacado.RitmoDeGasto(Dinero(149_000), Dinero(109_000), 4), ritmo)
        assertEquals(BigDecimal("36.7"), ritmo.porcentaje)
        assertEquals(Dinero(40_000), ritmo.diferencia)
        assertEquals(Gravedad.AVISO, ritmo.gravedad)

        // Como los otros meses: nada que decir.
        assertTrue(destacados(base, hoy).de<Destacado.RitmoDeGasto>().isEmpty())
        // Antes del día 5 no se compara, por mucho que se lleve gastado.
        val temprano = historia() + Casa.mov(Casa.CONJUNTA, "2026-10-02", -80_000, "MUEBLES INVENTADOS", Categoria.COMPRAS)
        assertTrue(destacados(temprano, dia("2026-10-04")).de<Destacado.RitmoDeGasto>().isEmpty())
        // Con un solo mes previo no hay media de la que hablar.
        val unMes = compra("2026-09", 3, 10) + compra("2026-10", 3, 10) + Casa.mov(Casa.CONJUNTA, "2026-10-12", -40_000, "MUEBLES INVENTADOS", Categoria.COMPRAS)
        assertTrue(destacados(unMes, hoy).de<Destacado.RitmoDeGasto>().isEmpty())
    }

    /**
     * Lo que se gasta este mes es la cifra de *Totales*, con el Bizum recibido y lo devuelto restando: la media a estas
     * alturas de los meses previos se cuenta igual. Si cada mes llegan 300 € de Bizum por las cenas, un mes como los
     * demás no va «por debajo de lo habitual».
     */
    @Test
    fun elRitmoComparaElGastoConLaMediaContadaIgualConElBizumRecibido() {
        val hoy = dia("2026-10-15")
        val meses = Casa.DE_JUNIO_A_SEPTIEMBRE + "2026-10"
        val cenas = meses.map { Casa.mov(Casa.CONJUNTA, "$it-06", 30_000, "BIZUM DE LUIS CENAS", Categoria.BIZUM, par = "devolucion") }
        // Lo que no es gasto no cuenta en la media: un ingreso y un traspaso de cada mes antes del día 15.
        val ingresos = meses.map { Casa.mov(Casa.ANA, "$it-02", 50_000, "TRANSFERENCIA DE PADRES", Categoria.OTROS_INGRESOS) }
        val traspasos = meses.flatMap {
            listOf(
                Casa.mov(Casa.ANA, "$it-04", -20_000, "TRASPASO A CASA", Categoria.TRASPASO, par = "traspaso-$it"),
                Casa.mov(Casa.CONJUNTA, "$it-04", 20_000, "TRASPASO DE ANA", Categoria.TRASPASO, par = "traspaso-$it"),
            )
        }
        val base = historia() + compra("2026-10", 3, 10) + alquiler("2026-10") + cenas + ingresos + traspasos
        assertTrue(destacados(base, hoy).de<Destacado.RitmoDeGasto>().isEmpty())
        assertTrue(destacados(base, hoy).de<Destacado.CategoriaDesviada>().isEmpty())

        // Con 400 € más, la media a estas alturas es la de los gastos menos el Bizum: 1.090 € − 300 € = 790 €.
        val mas = destacados(base + Casa.mov(Casa.CONJUNTA, "2026-10-12", -40_000, "MUEBLES INVENTADOS", Categoria.COMPRAS), hoy)
        assertEquals(Destacado.RitmoDeGasto(Dinero(119_000), Dinero(79_000), 4), mas.de<Destacado.RitmoDeGasto>().single())
    }

    @Test
    fun gastarMenosDeLoHabitualEsUnaBuenaNoticia() {
        val taller = Casa.DE_JUNIO_A_SEPTIEMBRE.map { Casa.mov(Casa.CONJUNTA, "$it-08", -30_000, "TALLER INVENTADO", Categoria.TRANSPORTE) }
        val lista = destacados(historia() + taller + compra("2026-10", 3, 10) + alquiler("2026-10"), dia("2026-10-15"))
        val ritmo = lista.de<Destacado.RitmoDeGasto>().single()
        // Con la categoría que lo explica dentro: los 300 € del taller son toda la diferencia, y decirlo aparte sería
        // repetirlo.
        assertEquals(Destacado.RitmoDeGasto(Dinero(109_000), Dinero(139_000), 4, sobreTodo = Destacado.CategoriaDesviada(Categoria.TRANSPORTE, Dinero.CERO, Dinero(30_000))), ritmo)
        assertEquals(Gravedad.BUENO, ritmo.gravedad)
        assertEquals(BigDecimal("-21.6"), ritmo.porcentaje)
        assertTrue(lista.de<Destacado.CategoriaDesviada>().isEmpty())
    }

    @Test
    fun unReciboQueLlegaUnosDiasAntesNoEsUnaDesviacion() {
        // El taller se paga el 17; este mes ha llegado el 14. El día 15 se lleva más que otros meses, pero no más de
        // lo que se llevaba tres días después.
        val taller = Casa.DE_JUNIO_A_SEPTIEMBRE.map { Casa.mov(Casa.CONJUNTA, "$it-17", -30_000, "TALLER INVENTADO", Categoria.TRANSPORTE) }
        val movs = historia() + taller + compra("2026-10", 3, 10) + alquiler("2026-10") +
            Casa.mov(Casa.CONJUNTA, "2026-10-14", -30_000, "TALLER INVENTADO", Categoria.TRANSPORTE)
        val lista = destacados(movs, dia("2026-10-15"))
        assertTrue(lista.de<Destacado.RitmoDeGasto>().isEmpty())
        assertTrue(lista.de<Destacado.CategoriaDesviada>().isEmpty())
        assertEquals(0, Destacados.sentido(Dinero(139_000), Dinero(109_000), Dinero(149_000), Dinero(109_000), 15, Dinero(5_000)))
        assertEquals(1, Destacados.sentido(Dinero(139_000), Dinero(109_000), Dinero(119_000), Dinero(109_000), 15, Dinero(5_000)))
        // Poca diferencia en euros o en tanto por ciento tampoco cuenta, ni una media de cero.
        assertEquals(0, Destacados.sentido(Dinero(4_000), Dinero(1_000), Dinero(1_000), Dinero(1_000), 15, Dinero(5_000)))
        assertEquals(0, Destacados.sentido(Dinero(110_000), Dinero(100_000), Dinero(100_000), Dinero(100_000), 15, Dinero(5_000)))
        assertEquals(0, Destacados.sentido(Dinero(50_000), Dinero.CERO, Dinero.CERO, Dinero.CERO, 15, Dinero(5_000)))
        assertEquals(-1, Destacados.sentido(Dinero(50_000), Dinero(100_000), Dinero(120_000), Dinero(90_000), 15, Dinero(5_000)))
    }

    @Test
    fun laCategoriaQueMasSeDesviaDeSuMedia() {
        val bares = Casa.DE_JUNIO_A_SEPTIEMBRE.flatMapIndexed { i, mes ->
            listOf(Casa.mov(Casa.CONJUNTA, "$mes-0${4 + i}", -6_000 - 100L * i, "BAR INVENTADO", Categoria.RESTAURANTES))
        }
        val movs = historia() + bares + compra("2026-10", 3, 10) + alquiler("2026-10") +
            Casa.mov(Casa.CONJUNTA, "2026-10-07", -6_000, "BAR INVENTADO", Categoria.RESTAURANTES) +
            Casa.mov(Casa.CONJUNTA, "2026-10-09", -12_000, "ASADOR INVENTADO", Categoria.RESTAURANTES) +
            // Una categoría sin gasto otros meses no tiene media con la que compararse.
            Casa.mov(Casa.CONJUNTA, "2026-10-11", -4_000, "FARMACIA INVENTADA", Categoria.SALUD)
        val hoy = dia("2026-10-15")

        val desviada = destacados(movs, hoy).de<Destacado.CategoriaDesviada>().single()
        // Media de restaurantes a día 15: (60 + 61 + 62 + 63) / 4 = 61,50 €.
        assertEquals(Destacado.CategoriaDesviada(Categoria.RESTAURANTES, Dinero(18_000), Dinero(6_150)), desviada)
        assertEquals(Dinero(11_850), desviada.diferencia)
        assertEquals(Gravedad.AVISO, desviada.gravedad)

        // Si su presupuesto ya avisa, no se repite con otras palabras.
        val conLimite = destacados(movs, hoy, presupuestos = listOf(limite(Categoria.RESTAURANTES, 10_000)))
        assertEquals(1, conLimite.de<Destacado.PresupuestoSuperado>().size)
        assertTrue(conLimite.de<Destacado.CategoriaDesviada>().isEmpty())
    }

    @Test
    fun unReciboQueLlegaBastanteMasCaroQueDeCostumbre() {
        fun luz(importes: List<Long>) = importes.mapIndexed { i, c ->
            Casa.mov(Casa.ANA, "2026-${(5 + i).toString().padStart(2, '0')}-09", -c, "ELECTRICA INVENTADA RECIBO LUZ", Categoria.HOGAR)
        }
        val hoy = dia("2026-10-10")
        val caro = destacados(luz(listOf(6_000, 9_800, 7_200, 5_400, 8_000, 9_800)), hoy).de<Destacado.ReciboMasCaro>().single()
        // De costumbre, la mediana de los tres anteriores: 72 €, 54 € y 80 €.
        assertEquals(Destacado.ReciboMasCaro("ELECTRICA INVENTADA RECIBO LUZ", Categoria.HOGAR, Dinero(9_800), Dinero(7_200)), caro)
        assertEquals(BigDecimal("36.1"), caro.porcentaje)
        assertEquals(Gravedad.AVISO, caro.gravedad)
        // Un 11 % más no es noticia.
        assertTrue(destacados(luz(listOf(6_000, 9_800, 7_200, 5_400, 8_000, 8_000)), hoy).de<Destacado.ReciboMasCaro>().isEmpty())
        // Es de la cuenta de Ana: en la vista conjunta no sale.
        assertTrue(destacados(luz(listOf(6_000, 9_800, 7_200, 5_400, 8_000, 9_800)), hoy, Vista.CONJUNTA).isEmpty())
        assertEquals(1, destacados(luz(listOf(6_000, 9_800, 7_200, 5_400, 8_000, 9_800)), hoy, Vista.P1).de<Destacado.ReciboMasCaro>().size)

        // Un cargo fijo que sube de precio también: 45 € frente a los 36 € de siempre.
        val telefono = Casa.cadaMes(Casa.CONJUNTA, Casa.DE_JUNIO_A_SEPTIEMBRE, 5, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO) +
            Casa.mov(Casa.CONJUNTA, "2026-10-05", -4_500, "TELEFONO INVENTADO", Categoria.TELEFONO)
        assertEquals(
            Destacado.ReciboMasCaro("TELEFONO INVENTADO", Categoria.TELEFONO, Dinero(4_500), Dinero(3_600)),
            destacados(telefono, hoy).de<Destacado.ReciboMasCaro>().single(),
        )
    }

    @Test
    fun unCargoNuevoDeCadaMes() {
        // La nómina de Ana llega desde junio: de antes de agosto hay datos, y el canal no estaba.
        val canal = Casa.cadaMes(Casa.ANA, listOf("2026-08", "2026-09", "2026-10"), 2, -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES) +
            nomina("2026-06")
        val nuevo = destacados(canal, dia("2026-10-03")).de<Destacado.RecurrenteNuevo>().single()
        assertEquals(Destacado.RecurrenteNuevo("CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES, Dinero(899)), nuevo)
        assertEquals(Dinero(10_788), nuevo.alAno)
        assertEquals(Gravedad.NEUTRO, nuevo.gravedad)
        // Al mes siguiente ya no es nuevo.
        val despues = canal + Casa.mov(Casa.ANA, "2026-11-02", -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES)
        assertTrue(destacados(despues, dia("2026-11-03")).de<Destacado.RecurrenteNuevo>().isEmpty())
    }

    @Test
    fun aPrincipioDeMesSeCuentaComoCerroElAnterior() {
        val cierre = destacados(historia(), dia("2026-10-03")).de<Destacado.CierreDelMesAnterior>().single()
        // Septiembre: 2.240 € de ingresos y 1.290 € de gastos.
        assertEquals(Destacado.CierreDelMesAnterior(YearMonth.of(2026, 9), Dinero(224_000), Dinero(129_000), BigDecimal("42.4")), cierre)
        assertEquals(Dinero(95_000), cierre.ahorro)
        assertEquals(Gravedad.BUENO, cierre.gravedad)
        assertEquals(1, destacados(historia(), dia("2026-10-07")).de<Destacado.CierreDelMesAnterior>().size)
        // Pasada la primera semana deja de contarse.
        assertTrue(destacados(historia(), dia("2026-10-08")).de<Destacado.CierreDelMesAnterior>().isEmpty())

        // Un mes que cerró gastando más de lo que entró es un aviso, y sin ingresos no hay tasa de ahorro.
        val obra = Casa.mov(Casa.CONJUNTA, "2026-09-20", -200_000, "OBRA INVENTADA", Categoria.HOGAR)
        val malo = destacados(historia() + obra, dia("2026-10-03")).de<Destacado.CierreDelMesAnterior>().single()
        assertEquals(Dinero(-105_000), malo.ahorro)
        assertEquals(Gravedad.AVISO, malo.gravedad)
        val sinIngresos = destacados(historia().filter { it.importe.esNegativo }, dia("2026-10-03")).de<Destacado.CierreDelMesAnterior>().single()
        assertNull(sinIngresos.tasaAhorro)
        assertEquals(Dinero(-129_000), sinIngresos.ahorro)
        // La cuenta conjunta se llena con traspasos, que no son ingresos: de su cierre no se dice nada.
        assertTrue(destacados(historia(), dia("2026-10-03"), Vista.CONJUNTA).de<Destacado.CierreDelMesAnterior>().isEmpty())
        assertEquals(1, destacados(historia(), dia("2026-10-03"), Vista.P1).de<Destacado.CierreDelMesAnterior>().size)
    }

    @Test
    fun loInvertidoEnElMesVaElUltimo() {
        val movs = historia() +
            Casa.mov(Casa.BROKER, "2026-09-07", -20_000, "", Categoria.INVERSION) +
            Casa.mov(Casa.BROKER, "2026-10-01", -5_000, "", Categoria.INVERSION)
        val lista = destacados(movs, dia("2026-10-03"))
        assertEquals(Destacado.Invertido(Dinero(5_000), Dinero(20_000)), lista.last())
        assertEquals(Gravedad.NEUTRO, lista.last().gravedad)
        assertTrue(destacados(historia(), dia("2026-10-03")).de<Destacado.Invertido>().isEmpty())
        // La inversión es de la cuenta de la persona 2: en la conjunta no hay.
        assertTrue(destacados(movs, dia("2026-10-03"), Vista.CONJUNTA).de<Destacado.Invertido>().isEmpty())
    }

    @Test
    fun unGastoGrandeQueNoEsDeLosQueSeRepiten() {
        val muebles = Casa.mov(Casa.CONJUNTA, "2026-10-02", -45_000, "COMPRA TARJ. 1111 MUEBLES INVENTADOS", Categoria.COMPRAS)
        val lista = destacados(historia() + alquiler("2026-10") + muebles, dia("2026-10-06"))
        // El alquiler es mayor, pero es de los de todos los meses.
        assertEquals(
            Destacado.GastoGrande("COMPRA TARJ. 1111 MUEBLES INVENTADOS", Categoria.COMPRAS, Dinero(45_000), dia("2026-10-02")),
            lista.de<Destacado.GastoGrande>().single(),
        )
        // 100 € no llegan ni al mínimo ni al 10 % de lo que se gasta en un mes.
        assertTrue(destacados(historia() + compra("2026-10", 3), dia("2026-10-06")).de<Destacado.GastoGrande>().isEmpty())
    }

    @Test
    fun unIngresoQueSeRetrasaTresDias() {
        val retrasada = destacados(historia(), dia("2026-10-31")).de<Destacado.IngresoRetrasado>().single()
        assertEquals(Destacado.IngresoRetrasado("NOMINA EMPRESA INVENTADA SL", "ana", Dinero(224_000), false, dia("2026-10-28")), retrasada)
        assertEquals(Gravedad.AVISO, retrasada.gravedad)
        assertTrue(destacados(historia(), dia("2026-10-30")).de<Destacado.IngresoRetrasado>().isEmpty())
        // Si la cuenta no se ha leído pasado ese plazo, la nómina puede haber llegado y no saberse.
        assertTrue(destacados(historia(), dia("2026-10-31"), leidaHasta = { dia("2026-10-29") }).de<Destacado.IngresoRetrasado>().isEmpty())
        assertEquals(1, destacados(historia(), dia("2026-10-31"), leidaHasta = { dia("2026-10-31") }).de<Destacado.IngresoRetrasado>().size)

        // El traspaso que no llega a la conjunta se dice en su vista; en el total, donde están las dos patas, no.
        val traspasos = Casa.DE_JUNIO_A_SEPTIEMBRE.flatMap { mes ->
            listOf(
                Casa.mov(Casa.ANA, "$mes-05", -85_000, "TRASPASO A CUENTA DE CASA", Categoria.TRASPASO, par = "t-$mes"),
                Casa.mov(Casa.CONJUNTA, "$mes-05", 85_000, "TRASPASO DE ANA", Categoria.TRASPASO, par = "t-$mes"),
            )
        }
        val enConjunta = destacados(traspasos, dia("2026-10-09"), Vista.CONJUNTA).de<Destacado.IngresoRetrasado>().single()
        assertEquals("TRASPASO DE ANA", enConjunta.nombre)
        assertEquals(dia("2026-10-05"), enConjunta.dia)
        assertTrue(destacados(traspasos, dia("2026-10-09"), Vista.TOTAL).de<Destacado.IngresoRetrasado>().isEmpty())
    }

    @Test
    fun unPlanQueDejaSinEfectivoLaCuentaDeTradeRepublicEsUnaAlerta() {
        val plan = Plan("plan-1", Persona.P2, "IE00INVENTADO", Dinero(5_000), 1, dia("2026-01-05"), null, OrigenPlan.MANUAL)
        val lista = destacados(emptyList(), dia("2026-10-03"), planes = listOf(plan))
        assertEquals(listOf(Destacado.SaldoNegativo("broker", dia("2026-10-19"), Dinero(-8_000), Dinero(12_000))), lista)
    }

    @Test
    fun sinHistoricoSinCuentasOFueraDelMesEnCursoNoHayNadaQueDestacar() {
        val hoy = dia("2026-10-15")
        // El primer mes con la app: sin meses previos no hay medias, ni cierre, ni nada que se repita.
        assertTrue(destacados(compra("2026-10", 3, 10) + alquiler("2026-10"), hoy).isEmpty())
        // Sin movimientos ni cuentas.
        assertTrue(destacados(emptyList(), hoy, cuentas = emptyList()).isEmpty())
        // Una vista sin cuentas.
        assertTrue(destacados(historia(), dia("2026-10-03"), Vista.P2, cuentas = listOf(Casa.CONJUNTA, Casa.ANA)).isEmpty())
        // El análisis de un mes que no es el de hoy no tiene destacados.
        assertTrue(destacados(historia(), dia("2026-10-03"), mes = octubre.minusMonths(1)).isEmpty())
    }

    @Test
    fun elOrdenPoneLasAlertasLuegoLoPrimeroDeCadaTipoYAlFinalLoRepetido() {
        val rojaA = Destacado.SaldoNegativo("a", dia("2026-10-05"), Dinero(-100), Dinero(500))
        val rojaB = Destacado.SaldoNegativo("b", dia("2026-10-09"), Dinero(-100), Dinero(500))
        val superado = Destacado.PresupuestoSuperado(null, Dinero(300), Dinero(200))
        val riesgo = Destacado.PresupuestoEnRiesgo(Categoria.SALUD, Dinero(100), Dinero(200), Dinero(300))
        val ritmoMalo = Destacado.RitmoDeGasto(Dinero(300), Dinero(200), 3)
        val cierreBueno = Destacado.CierreDelMesAnterior(YearMonth.of(2026, 9), Dinero(300), Dinero(200), BigDecimal("33.3"))
        val nuevo = Destacado.RecurrenteNuevo("X", null, Dinero(100))
        val invertido = Destacado.Invertido(Dinero(100), Dinero.CERO)
        val otroRiesgo = Destacado.PresupuestoEnRiesgo(Categoria.COMPRAS, Dinero(100), Dinero(200), Dinero(250))
        val desordenados = listOf(invertido, nuevo, rojaA, rojaB, ritmoMalo, cierreBueno, riesgo, otroRiesgo, superado)
        assertEquals(
            // Las alertas, todas delante; el segundo presupuesto en riesgo, detrás de lo único que hay de cada cosa.
            listOf(rojaA, superado, rojaB, riesgo, ritmoMalo, cierreBueno, nuevo, invertido, otroRiesgo),
            Destacados.ordenar(desordenados),
        )
        assertEquals(3, Destacados.MAXIMO)
    }

    @Test
    fun loHabitualHastaElDiaCuentaCadaMesPrevioHastaEseDia() {
        val gastos = Analisis.gastos(historia(), Casa.CUENTAS, Vista.TOTAL)
        assertEquals(Dinero(109_000), Destacados.habitualHastaElDia(gastos, octubre, 4, 15, null))
        assertEquals(Dinero(20_000), Destacados.habitualHastaElDia(gastos, octubre, 4, 15, Categoria.SUPERMERCADO))
        assertEquals(Dinero(129_000), Destacados.habitualHastaElDia(gastos, octubre, 4, 31, null))
        assertEquals(Dinero.CERO, Destacados.habitualHastaElDia(gastos, octubre, 4, 0, null))
        // Con dos meses, lo habitual es la mediana de esos dos (agosto y septiembre).
        assertEquals(Dinero(10_000), Destacados.habitualHastaElDia(gastos, octubre, 2, 4, null))
    }

    private fun meses(desde: String, hasta: String): List<String> =
        generateSequence(YearMonth.parse(desde)) { it.plusMonths(1) }.takeWhile { !it.isAfter(YearMonth.parse(hasta)) }.map { it.toString() }.toList()

    @Test
    fun unaSuscripcionQueSubeDePrecioSeDiceElMesDeSuPrimerCargoNuevo() {
        val spotify = Casa.cadaMes(Casa.ANA, meses("2026-01", "2026-08"), 11, -1_099, "SPOTIFY", Categoria.SUSCRIPCIONES) +
            Casa.mov(Casa.ANA, "2026-09-11", -1_199, "SPOTIFY", Categoria.SUSCRIPCIONES)
        val sube = destacados(spotify, dia("2026-09-15")).de<Destacado.ReciboSube>().single()
        assertEquals(Destacado.ReciboSube("SPOTIFY", Categoria.SUSCRIPCIONES, Dinero(1_099), Dinero(1_199), 1, dia("2026-09-11")), sube)
        assertEquals(Gravedad.AVISO, sube.gravedad)
        assertEquals(Dinero(100), sube.diferencia)
        assertEquals(Dinero(1_200), sube.alAno)
        // Al mes siguiente ya no es noticia.
        val octubre = spotify + Casa.mov(Casa.ANA, "2026-10-11", -1_199, "SPOTIFY", Categoria.SUSCRIPCIONES)
        assertTrue(destacados(octubre, dia("2026-10-15")).de<Destacado.ReciboSube>().isEmpty())
        // Lo que alguien ha dicho que no es un recibo no se destaca.
        val idBase = Recibos.idBase("ana", "spotify", Dinero(1_199), 1)
        assertTrue(destacados(spotify, dia("2026-09-15"), ocultos = setOf(idBase)).de<Destacado.ReciboSube>().isEmpty())
    }

    @Test
    fun fueraDeLasSuscripcionesSeDiceQueLlegoMasCaroYAlMesSiguienteQueSubeSinRepetirse() {
        val telefono = Casa.cadaMes(Casa.CONJUNTA, meses("2026-01", "2026-08"), 5, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO) +
            Casa.mov(Casa.CONJUNTA, "2026-09-05", -4_500, "TELEFONO INVENTADO", Categoria.TELEFONO)
        val septiembre = destacados(telefono, dia("2026-09-10"))
        assertEquals(1, septiembre.de<Destacado.ReciboMasCaro>().size)
        assertTrue(septiembre.de<Destacado.ReciboSube>().isEmpty())
        val octubre = destacados(telefono + Casa.mov(Casa.CONJUNTA, "2026-10-05", -4_500, "TELEFONO INVENTADO", Categoria.TELEFONO), dia("2026-10-10"))
        assertEquals(
            Destacado.ReciboSube("TELEFONO INVENTADO", Categoria.TELEFONO, Dinero(3_600), Dinero(4_500), 1, dia("2026-09-05")),
            octubre.de<Destacado.ReciboSube>().single(),
        )
        // Es el mismo hecho: no se dice también que ha llegado más caro.
        assertTrue(octubre.de<Destacado.ReciboMasCaro>().isEmpty())
    }

    @Test
    fun unCargoDeCadaAnoQueSubeSeDiceEnLoQueSubeAlAno() {
        val seguro = listOf("2025-10-17" to 41_260L, "2026-10-16" to 45_500L)
            .map { (fecha, c) -> Casa.mov(Casa.CONJUNTA, fecha, -c, "SEGURO COCHE INVENTADO", Categoria.SEGUROS) }
        val sube = destacados(seguro, dia("2026-10-20")).de<Destacado.ReciboSube>().single()
        assertEquals(12, sube.cadaMeses)
        assertEquals(Dinero(4_240), sube.alAno)
        // Y un cargo de cada año no es un gasto grande: se esperaba.
        assertTrue(destacados(seguro, dia("2026-10-20")).de<Destacado.GastoGrande>().isEmpty())
    }

    @Test
    fun unCargoNuevoNoSeDestacaSinDatosDeAntesNiSiNoEsUnRecibo() {
        val canal = Casa.cadaMes(Casa.ANA, listOf("2026-08", "2026-09", "2026-10"), 2, -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES)
        assertTrue(destacados(canal, dia("2026-10-03")).de<Destacado.RecurrenteNuevo>().isEmpty())
        val conDatos = canal + nomina("2026-06")
        val idBase = Recibos.idBase("ana", "canal inventado", Dinero(899), 1)
        assertTrue(destacados(conDatos, dia("2026-10-03"), ocultos = setOf(idBase)).de<Destacado.RecurrenteNuevo>().isEmpty())
    }

    @Test
    fun laSubidaDeUnReciboVaDetrasDelReciboMasCaroYDelanteDeLaCategoria() {
        val caro = Destacado.ReciboMasCaro("LUZ", Categoria.HOGAR, Dinero(9_800), Dinero(7_200))
        val sube = Destacado.ReciboSube("SPOTIFY", Categoria.SUSCRIPCIONES, Dinero(1_099), Dinero(1_199), 1, dia("2026-10-11"))
        val categoria = Destacado.CategoriaDesviada(Categoria.COMPRAS, Dinero(30_000), Dinero(10_000))
        val nuevo = Destacado.RecurrenteNuevo("X", null, Dinero(100))
        assertEquals(listOf(caro, sube, categoria, nuevo), Destacados.ordenar(listOf(nuevo, categoria, sube, caro)))
    }

    @Test
    fun siCasiTodoElGastoEsDeUnaCategoriaSeDiceUnaVezConLaCategoriaDentro() {
        // Lo que vio el dueño: todo el gasto, sin clasificar. El gasto total y «Otros gastos» tenían las mismas cifras.
        val antes = Casa.DE_JUNIO_A_SEPTIEMBRE.flatMap { mes ->
            listOf(
                Casa.mov(Casa.CONJUNTA, "$mes-03", -10_000, "TIENDA INVENTADA"),
                Casa.mov(Casa.CONJUNTA, "$mes-09", -7_579, "OTRA TIENDA INVENTADA"),
                Casa.mov(Casa.CONJUNTA, "$mes-20", -20_000, "TIENDA INVENTADA"),
                nomina(mes),
            )
        }
        val octubre = (1..10).map { d -> Casa.mov(Casa.CONJUNTA, "2026-10-${d.toString().padStart(2, '0')}", if (d == 1) -4_514 else -4_510, "COMPRA INVENTADA $d") }
        val lista = destacados(inicioDeAna() + antes + octubre, dia("2026-10-11"))
        assertEquals(listOf(Destacado.RitmoDeGasto(Dinero(45_104), Dinero(17_579), 4, sobreTodo = Destacado.CategoriaDesviada(Categoria.OTROS_GASTOS, Dinero(45_104), Dinero(17_579)))), lista.de<Destacado.RitmoDeGasto>())
        assertTrue(lista.de<Destacado.CategoriaDesviada>().isEmpty())
        // Y ningún par de destacados dice el mismo importe frente al mismo importe.
        val pares = lista.mapNotNull(Destacados::cifras)
        assertEquals(pares.size, pares.toSet().size)
    }

    @Test
    fun siLaCategoriaSoloExplicaParteDelGastoSeDicenLasDos() {
        val antes = Casa.DE_JUNIO_A_SEPTIEMBRE.flatMap { mes ->
            listOf(
                Casa.mov(Casa.CONJUNTA, "$mes-03", -10_000, "SUPER INVENTADO", Categoria.SUPERMERCADO),
                Casa.mov(Casa.CONJUNTA, "$mes-04", -6_000, "BAR INVENTADO", Categoria.RESTAURANTES),
                nomina(mes),
            )
        }
        val octubre = listOf(
            Casa.mov(Casa.CONJUNTA, "2026-10-03", -10_000, "SUPER INVENTADO", Categoria.SUPERMERCADO),
            Casa.mov(Casa.CONJUNTA, "2026-10-05", -10_000, "SUPER INVENTADO", Categoria.SUPERMERCADO),
            Casa.mov(Casa.CONJUNTA, "2026-10-04", -8_000, "BAR INVENTADO", Categoria.RESTAURANTES),
            Casa.mov(Casa.CONJUNTA, "2026-10-06", -7_900, "BAR INVENTADO", Categoria.RESTAURANTES),
        )
        val lista = destacados(inicioDeAna() + antes + octubre, dia("2026-10-11"))
        // El gasto se aparta 199 €: 100 por el súper y 99 por los bares. Ninguna explica casi todo.
        assertEquals(listOf(Destacado.RitmoDeGasto(Dinero(35_900), Dinero(16_000), 4)), lista.de<Destacado.RitmoDeGasto>())
        assertEquals(listOf(Destacado.CategoriaDesviada(Categoria.SUPERMERCADO, Dinero(20_000), Dinero(10_000))), lista.de<Destacado.CategoriaDesviada>())
    }

    @Test
    fun unaCategoriaQueSeDisparaPorUnGastoGrandeNoSeRepite() {
        val antes = Casa.DE_JUNIO_A_SEPTIEMBRE.flatMap { mes ->
            listOf(
                Casa.mov(Casa.CONJUNTA, "$mes-03", -2_000, "TIENDA INVENTADA", Categoria.COMPRAS),
                Casa.mov(Casa.CONJUNTA, "$mes-05", -65_000, "SUPER INVENTADO", Categoria.SUPERMERCADO),
                nomina(mes),
            )
        }
        val octubre = listOf(
            Casa.mov(Casa.CONJUNTA, "2026-10-05", -10_000, "SUPER INVENTADO", Categoria.SUPERMERCADO),
            Casa.mov(Casa.CONJUNTA, "2026-10-07", -60_000, "SOFA INVENTADO", Categoria.COMPRAS),
        )
        val lista = destacados(antes + octubre, dia("2026-10-11"))
        // Compras se aparta 580 € y el sofá son 600: lo dice el gasto grande, no hace falta decirlo de la categoría.
        assertEquals(Dinero(60_000), lista.de<Destacado.GastoGrande>().single().importe)
        assertTrue(lista.de<Destacado.CategoriaDesviada>().isEmpty())
        assertTrue(lista.de<Destacado.RitmoDeGasto>().isEmpty())
    }

    @Test
    fun dosDestacadosNoDicenElMismoImporteFrenteAlMismoImporte() {
        val recibo = Destacado.ReciboMasCaro("LUZ INVENTADA", Categoria.HOGAR, Dinero(18_000), Dinero(6_000))
        // La luz es todo el gasto de hogar: la categoría diría lo mismo con otras palabras.
        val categoria = Destacado.CategoriaDesviada(Categoria.HOGAR, Dinero(18_000), Dinero(6_000))
        val invertido = Destacado.Invertido(Dinero(9_000), Dinero.CERO)
        val otroInvertido = Destacado.Invertido(Dinero(9_000), Dinero.CERO)
        assertEquals(listOf(recibo, invertido, otroInvertido), Destacados.sinRepetir(Destacados.ordenar(listOf(categoria, invertido, recibo, otroInvertido))))
        assertTrue(Destacados.explicaCasiTodo(Dinero(80), Dinero(100)))
        assertTrue(Destacados.explicaCasiTodo(Dinero(-120), Dinero(-100)))
        assertTrue(!Destacados.explicaCasiTodo(Dinero(79), Dinero(100)))
        assertTrue(!Destacados.explicaCasiTodo(Dinero(-100), Dinero(100)))
        assertTrue(!Destacados.explicaCasiTodo(Dinero(100), Dinero.CERO))
    }
}
