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
        val estados = estadosDeInicio(flowOf(datos), hoy) { Vista.P1 }.toList()

        // Un estado con las cifras, para pintar cuanto antes, otro con lo que espera una decisión en Cartera y uno más por
        // cada vista según llega su rentabilidad.
        assertEquals(6, estados.size)
        assertTrue(estados[0].rentabilidad.isEmpty())
        assertNull(estados[0].porDecidir)
        assertTrue(estados[1].rentabilidad.isEmpty())
        // Como lo cuenta Cartera: aquí, la compra de un ETF que no está dado de alta.
        val enCartera = EstadoCartera.porDecidir(datos, emptyList(), emptyList(), hoy, emptyList())
        assertEquals(1, enCartera)
        assertEquals(enCartera, estados[1].porDecidir)
        assertEquals(setOf(Vista.P1), estados[2].rentabilidad.keys)
        assertEquals(enCartera, estados.last().porDecidir)
        assertEquals(Vista.entries.toSet(), estados.last().rentabilidad.keys)

        // Las cifras y la rentabilidad de cada vista son las de Panel, y las cifras no cambian mientras llega lo demás.
        val valoracion = Panel.valorar(datos, hoy)
        Vista.entries.forEach { vista ->
            assertEquals(Panel.cifras(valoracion, datos.cuentas, vista, datos.nombres), estados[0].cifras[vista])
            assertEquals(Panel.rentabilidadAnual(datos, valoracion, vista, hoy), estados.last().rentabilidad[vista])
        }
        assertNotNull(estados.last().rentabilidad[Vista.P1])
        assertNull(estados.last().rentabilidad[Vista.CONJUNTA])
        assertEquals(estados[0].cifras, estados.last().cifras)
    }

    @Test
    fun lasCifrasCuentanSiempreLasComprasDeducidas() = runTest {
        val p1 = estadosDeInicio(flowOf(datos), hoy) { Vista.TOTAL }.toList().last().cifras.getValue(Vista.P1)
        // 10 de partida y 10 compradas hoy, a 110 €: 2.200 €. Invertido: 800 € de partida y 1.100 € de la compra.
        assertEquals(Dinero(220_000), p1.valor)
        assertEquals(Dinero(190_000), p1.invertido)
    }

    @Test
    fun conElDiaDeAyerLaCompraDeHoyNoCuenta() = runTest {
        // Por eso Inicio vuelve a calcular al cambiar el día (recordarHoy): una pantalla abierta desde ayer dejaría fuera
        // la compra de hoy y no daría lo mismo que el otro móvil con los mismos datos.
        val ayer = estadosDeInicio(flowOf(datos), hoy.minusDays(1)) { Vista.TOTAL }.first().cifras.getValue(Vista.P1)
        val deHoy = estadosDeInicio(flowOf(datos), hoy) { Vista.TOTAL }.first().cifras.getValue(Vista.P1)
        assertEquals(Dinero(80_000), ayer.invertido)
        assertNotEquals(ayer.valor, deHoy.valor)
    }

    @Test
    fun laEvolucionSaleOrdenadaPorFechaYMontadaParaCadaVista() = runTest {
        val estado = estadosDeInicio(flowOf(datos), hoy) { Vista.TOTAL }.first()

        assertEquals(
            listOf(LocalDate.parse("2026-09-29"), LocalDate.parse("2026-09-30")),
            estado.evolucionCartera.getValue(Vista.TOTAL).map { it.fecha },
        )
        // En cada vista, su valor y lo aportado desde el primer día, como «Aportado y valor» (la compra de hoy cae después
        // de la última foto); la conjunta no tiene cartera.
        assertEquals(listOf(Dinero(100), Dinero.CERO), estado.evolucionCartera.getValue(Vista.TOTAL).first().valores)
        assertEquals(listOf(Dinero(60), Dinero.CERO), estado.evolucionCartera.getValue(Vista.P1).first().valores)
        assertEquals(listOf(Dinero(100), Dinero.CERO), estado.evolucionCartera.getValue(Vista.P2).last().valores)
        assertTrue(estado.evolucionCartera.getValue(Vista.CONJUNTA).isEmpty())
    }

    @Test
    fun cadaPuntoDeLaCarteraLlevaLoAportadoEseDiaPorLasPersonasDeLaVista() = runTest {
        // La compra de hoy cae después de la última foto: no se marca. Una de Ana el día 30, sí; y en la vista de Luis, no.
        val conCompra = datos.copy(
            compras = datos.compras + Compra(
                "m2", Persona.P1, world, "plan", LocalDate.parse("2026-09-30"), Dinero(5_000), BigDecimal("100"),
                LocalDate.parse("2026-09-30"), BigDecimal("0.5"), AsignacionCompra.PLAN,
            ),
        )
        val estado = estadosDeInicio(flowOf(conCompra), hoy) { Vista.TOTAL }.first()
        assertEquals(listOf(Dinero.CERO, Dinero(5_000)), estado.evolucionCartera.getValue(Vista.TOTAL).map { it.aportado })
        assertEquals(listOf(Dinero.CERO, Dinero(5_000)), estado.evolucionCartera.getValue(Vista.P1).map { it.aportado })
        assertEquals(listOf(Dinero.CERO, Dinero.CERO), estado.evolucionCartera.getValue(Vista.P2).map { it.aportado })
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
        val estados = estadosDeInicio(cambios, hoy) { Vista.P1 }.toList()

        assertEquals(12, estados.size)
        // El primer estado de los datos nuevos ya trae sus cifras, y de rentabilidad, la que había.
        assertEquals(
            Panel.cifras(Panel.valorar(sinCompra, hoy), sinCompra.cuentas, Vista.P1, sinCompra.nombres),
            estados[5].cifras[Vista.P1],
        )
        assertEquals(
            Panel.cifras(Panel.valorar(datos, hoy), datos.cuentas, Vista.P1, datos.nombres),
            estados[6].cifras[Vista.P1],
        )
        assertNotEquals(estados[5].cifras, estados[6].cifras)
        assertEquals(estados[5].rentabilidad, estados[6].rentabilidad)
        assertEquals(Vista.entries.toSet(), estados[6].rentabilidad.keys)
    }

    @Test
    fun alVolverAEmpezarLaRentabilidadQueYaSeVeiaSigueDesdeElPrimerEstado() = runTest {
        val yaVista = estadosDeInicio(flowOf(datos), hoy) { Vista.P1 }.toList().last().rentabilidad

        val estados = estadosDeInicio(flowOf(datos), hoy, rentabilidadAnterior = { yaVista }) { Vista.P1 }.toList()

        assertEquals(6, estados.size)
        assertEquals(yaVista, estados.first().rentabilidad)
        assertEquals(yaVista, estados.last().rentabilidad)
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
