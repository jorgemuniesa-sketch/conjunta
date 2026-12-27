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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Lo que Inicio y Cartera calculan fuera del hilo de la pantalla: las cifras de las cuatro vistas, lo que espera una
 * decisión y la rentabilidad de cada una. Sin Android. Cifras inventadas y hechas a mano.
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
    fun primeroSalenLasCifrasYDespuesLoQueEsperaUnaDecision() = runTest {
        val estados = estadosDeInicio(flowOf(datos), hoy).toList()

        // Un estado con las cifras, para pintar cuanto antes, y otro con lo que espera una decisión en Cartera.
        assertEquals(2, estados.size)
        assertNull(estados[0].porDecidir)
        // Como lo cuenta Cartera: aquí, la compra de un ETF que no está dado de alta.
        val enCartera = EstadoCartera.porDecidir(datos, emptyList(), emptyList(), hoy, emptyList())
        assertEquals(1, enCartera)
        assertEquals(enCartera, estados[1].porDecidir)

        // Las cifras de cada vista son las de Panel, y no cambian mientras llega lo demás.
        val valoracion = Panel.valorar(datos, hoy)
        Vista.entries.forEach { vista -> assertEquals(Panel.cifras(valoracion, datos.cuentas, vista, datos.nombres), estados[0].cifras[vista]) }
        assertEquals(estados[0].cifras, estados[1].cifras)
    }

    @Test
    fun laRentabilidadDeCarteraLlegaVistaAVistaEmpezandoPorLaQueSeVe() = runTest {
        val pasos = rentabilidadesDeCartera(flowOf(datos), hoy) { Vista.P1 }.toList()

        assertEquals(4, pasos.size)
        assertEquals(setOf(Vista.P1), pasos[0].keys)
        assertEquals(Vista.entries.toSet(), pasos.last().keys)
        val valoracion = Panel.valorar(datos, hoy)
        Vista.entries.forEach { vista -> assertEquals(Panel.rentabilidadAnual(datos, valoracion, vista, hoy), pasos.last()[vista]) }
        assertNotNull(pasos.last()[Vista.P1])
        assertNull(pasos.last()[Vista.CONJUNTA])
    }

    @Test
    fun lasCifrasCuentanSiempreLasComprasDeducidas() = runTest {
        val p1 = estadosDeInicio(flowOf(datos), hoy).toList().last().cifras.getValue(Vista.P1)
        // 10 de partida y 10 compradas hoy, a 110 €: 2.200 €. Invertido: 800 € de partida y 1.100 € de la compra.
        assertEquals(Dinero(220_000), p1.valor)
        assertEquals(Dinero(190_000), p1.invertido)
    }

    @Test
    fun conElDiaDeAyerLaCompraDeHoyNoCuenta() = runTest {
        // Por eso Inicio vuelve a calcular al cambiar el día (recordarHoy): una pantalla abierta desde ayer dejaría fuera
        // la compra de hoy y no daría lo mismo que el otro móvil con los mismos datos.
        val ayer = estadosDeInicio(flowOf(datos), hoy.minusDays(1)).first().cifras.getValue(Vista.P1)
        val deHoy = estadosDeInicio(flowOf(datos), hoy).first().cifras.getValue(Vista.P1)
        assertEquals(Dinero(80_000), ayer.invertido)
        assertNotEquals(ayer.valor, deHoy.valor)
    }

    @Test
    fun alCambiarLosDatosLoAnteriorSeSigueViendoHastaQueLlegaLoNuevo() = runTest {
        val sinCompra = datos.copy(compras = emptyList())
        // El segundo cambio llega cuando el primero ya está calculado del todo.
        val cambios = flow {
            emit(sinCompra)
            delay(1)
            emit(datos)
        }
        val estados = estadosDeInicio(cambios, hoy).toList()
        assertEquals(4, estados.size)
        // El primer estado de los datos nuevos ya trae sus cifras y, de lo que espera una decisión, lo que había.
        assertEquals(Panel.cifras(Panel.valorar(datos, hoy), datos.cuentas, Vista.P1, datos.nombres), estados[2].cifras[Vista.P1])
        assertNotEquals(estados[1].cifras, estados[2].cifras)
        assertEquals(estados[1].porDecidir, estados[2].porDecidir)

        // Con la rentabilidad, igual: la de cada vista cambia cuando llega la suya. Aquí, porque sube el precio.
        val sube = flow {
            emit(datos)
            delay(1)
            emit(datos.copy(precios = datos.precios.dropLast(1) + Precio(world, hoy, BigDecimal("130"), FuentePrecio.EODHD)))
        }
        val rentabilidades = rentabilidadesDeCartera(sube, hoy) { Vista.P1 }.toList()
        assertEquals(8, rentabilidades.size)
        assertEquals(Vista.entries.toSet(), rentabilidades[4].keys)
        assertEquals(rentabilidades[3][Vista.TOTAL], rentabilidades[4][Vista.TOTAL])
        assertNotEquals(rentabilidades[3][Vista.TOTAL], rentabilidades.last()[Vista.TOTAL])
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
