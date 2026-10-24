package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.avisos.ReglasInteligentes
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.inicio.AhorroPrevisto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuestos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Lo que se espera como ingreso (ver *Próximos cargos* en docs/PLAN.md, decidido por el dueño el 24 de octubre de 2026):
 * solo lo que *Totales* cuenta como ingreso. Un Bizum que entra es una devolución que resta de los gastos, y una
 * devolución no es un ingreso: aunque lleguen cada mes, no se esperan, ni en «Próximos cargos», ni en «Este mes» y su
 * ahorro previsto (también el del widget, que lee la misma previsión), ni en el calendario y los avisos del saldo, ni en
 * los recibos, ni en los destacados del análisis. La nómina se sigue esperando.
 *
 * Datos inventados: la cuenta de Ana cobra la nómina el 28 y, cada día 10, un Bizum de 30 € de Luis por el gimnasio.
 */
class IngresosQueSeEsperanTest {

    private val ana = Casa.cuenta("ana", Titular.P1, 200_000)
    private val cuentas = listOf(ana)
    private val octubre = YearMonth.of(2026, 10)
    private val meses = Casa.DE_JUNIO_A_SEPTIEMBRE

    private var n = 0
    private fun crudo(fecha: String, centimos: Long, texto: String) = Movimiento(
        ana.id, "i${n++}", LocalDate.parse(fecha), Dinero(centimos), texto, null, OrigenMovimiento.BANCO, null, null, null,
    )

    private fun bizum(fecha: String) = crudo(fecha, 3_000, "BIZUM ABONO DE LUIS GIMNASIO")

    /** De junio a septiembre: la compra (que varía y no se espera), el Bizum del 10 y la nómina del 28. */
    private val historia: List<Movimiento> = meses.flatMapIndexed { i, mes ->
        listOf(
            crudo("$mes-03", -(6_000L + 3_100 * i), "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"),
            bizum("$mes-10"),
            crudo("$mes-28", 224_000, "NOMINA EMPRESA INVENTADA SL"),
        )
    } + crudo("2026-10-03", -7_500, "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA")

    /** Categorizados como en la app. */
    private fun categorizar(movs: List<Movimiento>) = Categorizador.aplicar(movs, cuentas, emptyList(), ReglasIniciales.reglas)

    private fun prever(movs: List<Movimiento>, hoy: LocalDate) = ProximosCargos.calcular(movs, cuentas, Vista.P1, hoy)

    /** «Este mes» de Inicio y el widget: el ahorro previsto con la misma previsión y la previsión de gasto del análisis. */
    private fun ahorroPrevisto(movs: List<Movimiento>, hoy: LocalDate): AhorroPrevisto? {
        val sinGasto = prever(movs, hoy)
        val analisis = Analisis.calcular(movs, cuentas, Vista.P1, octubre, hoy, recibosQueFaltan = ProximosCargos.recibosQueFaltan(sinGasto))
        val prevision = sinGasto.copy(gastoPrevisto = analisis.acumulado.proyeccion?.estimada)
        return AhorroPrevisto.de(Totales.delMes(movs, cuentas, Vista.P1, octubre), prevision)
    }

    private fun destacados(movs: List<Movimiento>, hoy: LocalDate): List<Destacado> {
        val analisis = Analisis.calcular(movs, cuentas, Vista.P1, octubre, hoy)
        return Destacados.calcular(
            analisis,
            Totales.deLaVista(movs, cuentas, Vista.P1),
            Presupuestos.progreso(emptyList(), analisis.resumen, Vista.P1, hoy),
            prever(movs, hoy),
        )
    }

    private fun esElBizum(p: Previsto) = p.categoria == Categoria.BIZUM || p.nombre.contains("BIZUM")

    /** Lo que vale para todas las pantallas el día [hoy]: solo se espera la nómina del 28, y el Bizum en ningún sitio. */
    private fun soloLaNomina(movs: List<Movimiento>, hoy: LocalDate) {
        val p = prever(movs, hoy)
        // Próximos cargos: la nómina sigue esperándose como siempre; el Bizum, ni como ingreso ni como serie.
        val nomina = p.ingresos.single()
        assertEquals(Categoria.NOMINA, nomina.categoria)
        assertEquals(LocalDate.parse("2026-10-28"), nomina.fecha)
        assertEquals(Dinero(224_000), nomina.importe)
        assertTrue(p.series.none { it.categoria == Categoria.BIZUM || it.entra && it.categoria != Categoria.NOMINA })
        assertTrue(p.cargos.isEmpty() && p.otros.isEmpty())
        // El saldo previsto: el leído más la nómina, sin los 30 €.
        assertEquals(Dinero(200_000 + 224_000), p.saldoFinDeMes)
        // Recibos y suscripciones: el Bizum no es un recibo.
        assertTrue(p.recibos.isEmpty())

        // El calendario (y con él el aviso del saldo): la misma previsión, sin el Bizum en ningún día.
        val (delMes, calendario) = ProximosCargos.conCalendario(movs, cuentas, Vista.P1, hoy)
        assertEquals(p, delMes)
        assertTrue(calendario.previstos.none(::esElBizum))
        assertEquals(nomina, calendario.nomina)
        assertEquals(p.saldoFinDeMes, calendario.dia(octubre.atEndOfMonth())!!.saldo)
        assertTrue(ReglasInteligentes.saldosHastaLaNomina(calendario, setOf(ana.id), emptyMap()).isEmpty())

        // «Este mes» y el widget: falta la nómina, y solo ella.
        val ahorro = ahorroPrevisto(movs, hoy)!!
        assertEquals(listOf(nomina), ahorro.ingresos)
        assertTrue(ahorro.soloNominas)
        assertEquals(28, ahorro.diaDelUnico)

        // Los destacados: un Bizum que no llega no es un ingreso que no llega.
        assertTrue(destacados(movs, hoy).none { it is Destacado.IngresoRetrasado })
    }

    @Test
    fun unBizumQueEntraCadaMesNoSeEsperaNiAntesNiDespuesDeQueLlegue() {
        val antes = categorizar(historia)
        // Es un Bizum que entra: como lo categoriza la app, una devolución en Bizum.
        assertTrue(antes.filter { it.descripcion.startsWith("BIZUM") }.all { it.categoria == Categoria.BIZUM && Devoluciones.esDevolucion(it) })

        // El 8 de octubre, antes de que llegue el de octubre.
        soloLaNomina(antes, LocalDate.parse("2026-10-08"))
        // El 14, cuatro días después de su día y sin haber llegado: no hay nada que eche de menos.
        soloLaNomina(antes, LocalDate.parse("2026-10-14"))

        // El 12, cuando ya ha llegado el del 10: lo mismo, y el Bizum resta de los gastos del mes (nunca es un ingreso).
        val despues = categorizar(historia + bizum("2026-10-10"))
        soloLaNomina(despues, LocalDate.parse("2026-10-12"))
        val totalesAntes = Totales.delMes(antes, cuentas, Vista.P1, octubre)
        val totalesDespues = Totales.delMes(despues, cuentas, Vista.P1, octubre)
        assertEquals(totalesAntes.gastos - Dinero(3_000), totalesDespues.gastos)
        assertEquals(totalesAntes.ingresos, totalesDespues.ingresos)
        // Sin ningún ingreso esperado de más, el ahorro previsto sube lo mismo que el ahorro: los 30 € que ya han entrado.
        val previstoAntes = ahorroPrevisto(antes, LocalDate.parse("2026-10-12"))!!
        val previstoDespues = ahorroPrevisto(despues, LocalDate.parse("2026-10-12"))!!
        assertEquals(previstoAntes.ahorro + Dinero(3_000), previstoDespues.ahorro)

        // Cuando llega la nómina, ya no falta nada: «Este mes» no dice que falte un ingreso.
        val conNomina = categorizar(historia + bizum("2026-10-10") + crudo("2026-10-28", 224_000, "NOMINA EMPRESA INVENTADA SL"))
        assertTrue(prever(conNomina, LocalDate.parse("2026-10-29")).ingresos.isEmpty())
        assertNull(ahorroPrevisto(conNomina, LocalDate.parse("2026-10-29")))
    }

    @Test
    fun conLaNominaYaCobradaUnBizumQueFaltaNoDiceQueFalteUnIngreso() {
        // El Bizum llega el 30 y la nómina el 28: el 29 ya se ha cobrado y solo faltaría el Bizum, que no se espera.
        val movs = categorizar(
            meses.flatMap { mes -> listOf(bizum("$mes-30"), crudo("$mes-28", 224_000, "NOMINA EMPRESA INVENTADA SL")) } +
                crudo("2026-10-28", 224_000, "NOMINA EMPRESA INVENTADA SL"),
        )
        val p = prever(movs, LocalDate.parse("2026-10-29"))
        assertTrue(p.ingresos.isEmpty())
        assertTrue(p.series.none { it.categoria == Categoria.BIZUM })
        assertNull(ahorroPrevisto(movs, LocalDate.parse("2026-10-29")))
    }

    @Test
    fun unaDevolucionQueSeRepiteTampocoSeEspera() {
        // Pepe devuelve cada mes 20 € de una cena y Ana los pone a mano en restaurantes: devuelve un gasto, no es un ingreso.
        val pepe = meses.map { mes ->
            Casa.mov(ana, "$mes-15", 2_000, "TRANSFERENCIA DE PEPE", Categoria.RESTAURANTES).copy(origenCategoria = OrigenCategoria.MANUAL)
        }
        val movs = pepe + meses.map { Casa.mov(ana, "$it-28", 224_000, "NOMINA EMPRESA INVENTADA SL", Categoria.NOMINA) }
        assertTrue(pepe.all(Devoluciones::esDevolucion))
        val p = prever(movs, LocalDate.parse("2026-10-08"))
        assertEquals(listOf(Categoria.NOMINA), p.ingresos.map { it.categoria })
        assertTrue(p.series.none { it.categoria == Categoria.RESTAURANTES })
        // La misma transferencia puesta en otros ingresos sí es un ingreso que se repite, y se espera.
        val comoIngreso = pepe.map { it.copy(categoria = Categoria.OTROS_INGRESOS) }
        assertEquals(
            setOf(Categoria.NOMINA, Categoria.OTROS_INGRESOS),
            prever(comoIngreso + movs.drop(pepe.size), LocalDate.parse("2026-10-08")).ingresos.mapNotNull { it.categoria }.toSet(),
        )
    }
}
