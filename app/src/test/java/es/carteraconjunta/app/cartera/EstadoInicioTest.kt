package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.datos.db.CuentaE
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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

        // Las cifras y la rentabilidad de cada vista son las de Panel, y las cifras no cambian mientras llega lo demás.
        val valoracion = Panel.valorar(datos, hoy, conEstimadas = true)
        Vista.entries.forEach { vista ->
            assertEquals(Panel.cifras(valoracion, datos.cuentas, vista, datos.nombres), estados[0].cifras[vista])
            assertEquals(Panel.rentabilidadAnual(datos, valoracion, vista, hoy, conEstimadas = true), estados.last().rentabilidad[vista])
        }
        assertNotNull(estados.last().rentabilidad[Vista.P1])
        assertNull(estados.last().rentabilidad[Vista.CONJUNTA])
        assertEquals(estados[0].cifras, estados.last().cifras)
    }

    @Test
    fun sinEstimacionesLaRentabilidadSoloCuentaLaPartida() = runTest {
        val estado = estadosDeInicio(flowOf(datos), hoy, conEstimaciones = false) { Vista.TOTAL }.toList().last()

        val soloPartida = Panel.valorar(datos, hoy, conEstimadas = false)
        assertEquals(Panel.cifras(soloPartida, datos.cuentas, Vista.P1, datos.nombres), estado.cifras[Vista.P1])
        assertEquals(Panel.rentabilidadAnual(datos, soloPartida, Vista.P1, hoy, conEstimadas = false), estado.rentabilidad[Vista.P1])
        // Y no son las mismas cifras que con las compras deducidas.
        val conCompras = Panel.cifras(Panel.valorar(datos, hoy, conEstimadas = true), datos.cuentas, Vista.P1, datos.nombres)
        assertNotEquals(conCompras.valor, estado.cifras.getValue(Vista.P1).valor)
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
        assertEquals(
            Panel.cifras(Panel.valorar(sinCompra, hoy, true), sinCompra.cuentas, Vista.P1, sinCompra.nombres),
            estados[4].cifras[Vista.P1],
        )
        assertEquals(
            Panel.cifras(Panel.valorar(datos, hoy, true), datos.cuentas, Vista.P1, datos.nombres),
            estados[5].cifras[Vista.P1],
        )
        assertNotEquals(estados[4].cifras, estados[5].cifras)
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

    @Test
    fun soloHayEstimacionesQueQuitarSiHayComprasDeducidas() = runTest {
        val conCompras = estadosDeInicio(flowOf(datos), hoy, conEstimaciones = true) { Vista.TOTAL }.first()
        val sinCompras = estadosDeInicio(flowOf(datos.copy(compras = emptyList())), hoy, conEstimaciones = true) { Vista.TOTAL }.first()

        assertTrue(conCompras.hayEstimaciones)
        assertFalse(sinCompras.hayEstimaciones)
        // Aunque estén quitadas: el interruptor tiene que seguir ahí para volver a ponerlas.
        assertTrue(estadosDeInicio(flowOf(datos), hoy, conEstimaciones = false) { Vista.TOTAL }.first().hayEstimaciones)
    }

    private fun cuenta(id: String, titular: Titular, leida: Long?, estado: EstadoCuenta = EstadoCuenta.ACTIVA) = CuentaE(
        id, "Banco Inventado", "ES", "Cuenta inventada", null, "EUR", titular.id, "p1", null, 100, null, null,
        estado.id, leida, "hash-$id", null, 1, "movil-a",
    )

    @Test
    fun laFrescuraEsLaLecturaMasAntiguaDeLasCuentasDeLaVista() {
        val cuentas = listOf(
            cuenta("casa", Titular.CONJUNTA, leida = 5_000),
            cuenta("ana", Titular.P1, leida = 3_000),
            cuenta("luis", Titular.P2, leida = 9_000),
        )

        // El total lleva las tres: tan fresco como la que hace más que no se lee.
        assertEquals(3_000L, frescura(cuentas, Vista.TOTAL))
        assertEquals(3_000L, frescura(cuentas, Vista.P1))
        assertEquals(9_000L, frescura(cuentas, Vista.P2))
        assertEquals(5_000L, frescura(cuentas, Vista.CONJUNTA))
    }

    @Test
    fun enLaFrescuraNoCuentanLasCaducadasNiLasQueAunNoSeHanLeido() {
        val cuentas = listOf(
            cuenta("vieja", Titular.P1, leida = 10, estado = EstadoCuenta.CADUCADA),
            cuenta("nueva", Titular.P1, leida = null),
            cuenta("casa", Titular.CONJUNTA, leida = 7_000),
        )

        assertEquals(7_000L, frescura(cuentas, Vista.TOTAL))
        // En la vista de Ana solo quedan la caducada y la que no se ha leído nunca: no hay frescura de la que hablar.
        assertNull(frescura(cuentas, Vista.P1))
        assertNull(frescura(emptyList(), Vista.TOTAL))
    }
}
