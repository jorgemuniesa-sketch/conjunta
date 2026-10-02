package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Lo que Inicio calcula fuera del hilo de la pantalla: las cifras de las cuatro vistas, la rentabilidad de cada una y
 * la evolución. Sin Android. Cifras inventadas y hechas a mano.
 */
class EstadoInicioTest {

    private val hoy = LocalDate.parse("2026-10-01")
    private val haceUnAno = hoy.minusDays(365)
    private val world = "IE00B4L5Y983"

    /**
     * p1: 10 participaciones que valían 1.000 € hace un año y otras 10 compradas hoy por 1.100 €. Hoy valen 2.200 €: lo
     * de hace un año ha ganado un 10 % y lo de hoy aún nada. p2 no tiene nada.
     */
    private val datos = DatosPanel(
        partida = listOf(Participaciones(Persona.P1, world, BigDecimal("10"), BigDecimal("80"), haceUnAno, OrigenParticipaciones.MANUAL)),
        compras = listOf(
            Compra("m1", Persona.P1, world, "plan", hoy, Dinero(110_000), BigDecimal("110"), hoy, BigDecimal("10"), AsignacionCompra.PLAN),
        ),
        precios = listOf(
            Precio(world, haceUnAno, BigDecimal("100"), FuentePrecio.EODHD),
            Precio(world, hoy, BigDecimal("110"), FuentePrecio.EODHD),
        ),
        cuentas = listOf(
            Cuenta(
                "ib", "Ibercaja", "ES", "Cuenta", null, "EUR", Titular.CONJUNTA, Persona.P1, null, Dinero(300_000), hoy, null,
                EstadoCuenta.ACTIVA, null, "hash-ib",
            ),
        ),
        // Desordenadas a propósito: la pantalla las quiere de la más antigua a la más reciente.
        fotos = listOf(
            Foto(LocalDate.parse("2026-09-30"), Dinero(300), Dinero(250), Dinero(200), Dinero(100), Dinero(5000), true),
            Foto(LocalDate.parse("2026-09-29"), Dinero(100), Dinero(90), Dinero(60), Dinero(40), Dinero(5000), false),
        ),
        nombres = mapOf(world to "MSCI World"),
    )

    @Test
    fun primeroSalenLasCifrasYDespuesLaRentabilidadEmpezandoPorLaVistaQueSeVe() = runTest {
        val estados = estadosDeInicio(flowOf(datos), hoy, conEstimaciones = true) { Vista.P1 }.toList()

        // Un estado con las cifras, para pintar cuanto antes, y uno más por cada vista según llega su rentabilidad.
        assertEquals(5, estados.size)
        assertTrue(estados[0].rentabilidad.isEmpty())
        assertEquals(setOf(Vista.P1), estados[1].rentabilidad.keys)
        assertEquals(Vista.entries.toSet(), estados.last().rentabilidad.keys)
        assertEquals(BigDecimal("10.00"), estados.last().rentabilidad[Vista.P1]?.anual)
        assertEquals(estados.last().rentabilidad[Vista.P1], estados.last().rentabilidad[Vista.TOTAL])
        assertNull(estados.last().rentabilidad[Vista.P2])
        assertNull(estados.last().rentabilidad[Vista.CONJUNTA])

        // Las cifras son las de Panel.cifras para cada vista y no cambian mientras llega la rentabilidad.
        val valoracion = Panel.valorar(datos, hoy, conEstimadas = true)
        Vista.entries.forEach { vista ->
            assertEquals(Panel.cifras(valoracion, datos.cuentas, vista, datos.nombres), estados[0].cifras[vista])
        }
        assertEquals(Dinero(220_000), estados[0].cifras.getValue(Vista.P1).valor)
        assertEquals(Dinero(300_000), estados[0].cifras.getValue(Vista.CONJUNTA).patrimonio)
        assertEquals(estados[0].cifras, estados.last().cifras)
    }

    @Test
    fun sinEstimacionesLaRentabilidadSoloCuentaLaPartida() = runTest {
        val estado = estadosDeInicio(flowOf(datos), hoy, conEstimaciones = false) { Vista.TOTAL }.toList().last()
        assertEquals(Dinero(110_000), estado.cifras.getValue(Vista.P1).valor)
        assertEquals(BigDecimal("10.00"), estado.rentabilidad[Vista.P1]?.anual)
    }

    @Test
    fun laEvolucionSaleOrdenadaPorFechaYMontadaParaCadaVista() = runTest {
        val estado = estadosDeInicio(flowOf(datos), hoy, conEstimaciones = true) { Vista.TOTAL }.first()

        assertEquals(
            listOf(LocalDate.parse("2026-09-29"), LocalDate.parse("2026-09-30")),
            estado.evolucionPatrimonio.map { it.fecha },
        )
        // El patrimonio es la cartera más el efectivo.
        assertEquals(listOf(listOf(Dinero(5100)), listOf(Dinero(5300))), estado.evolucionPatrimonio.map { it.valores })
        assertEquals(listOf(false, true), estado.evolucionPatrimonio.map { it.estimado })
        // En el total, valor e invertido; en cada persona, su valor; la conjunta no tiene cartera.
        assertEquals(listOf(Dinero(100), Dinero(90)), estado.evolucionCartera.getValue(Vista.TOTAL).first().valores)
        assertEquals(listOf(Dinero(60)), estado.evolucionCartera.getValue(Vista.P1).first().valores)
        assertEquals(listOf(Dinero(100)), estado.evolucionCartera.getValue(Vista.P2).last().valores)
        assertTrue(estado.evolucionCartera.getValue(Vista.CONJUNTA).isEmpty())
    }

    @Test
    fun alCambiarLosDatosLaRentabilidadAnteriorSeSigueViendoHastaQueLlegaLaNueva() = runTest {
        val sinCompra = datos.copy(compras = emptyList())
        // El segundo cambio llega cuando el primero ya está calculado del todo.
        val cambios = flow {
            emit(sinCompra)
            delay(1)
            emit(datos)
        }
        val estados = estadosDeInicio(cambios, hoy, conEstimaciones = true) { Vista.P1 }.toList()

        assertEquals(10, estados.size)
        // El primer estado de los datos nuevos ya trae sus cifras, y de rentabilidad, la que había.
        assertEquals(Dinero(110_000), estados[4].cifras.getValue(Vista.P1).valor)
        assertEquals(Dinero(220_000), estados[5].cifras.getValue(Vista.P1).valor)
        assertEquals(estados[4].rentabilidad, estados[5].rentabilidad)
        assertEquals(Vista.entries.toSet(), estados[5].rentabilidad.keys)
    }

    @Test
    fun alVolverAEmpezarLaRentabilidadQueYaSeVeiaSigueDesdeElPrimerEstado() = runTest {
        val yaVista = estadosDeInicio(flowOf(datos), hoy, conEstimaciones = true) { Vista.P1 }.toList().last().rentabilidad

        val estados = estadosDeInicio(flowOf(datos), hoy, conEstimaciones = true, rentabilidadAnterior = { yaVista }) { Vista.P1 }.toList()

        assertEquals(5, estados.size)
        assertEquals(yaVista, estados.first().rentabilidad)
        assertEquals(yaVista, estados.last().rentabilidad)
    }
}
