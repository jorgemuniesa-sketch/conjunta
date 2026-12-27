package es.carteraconjunta.app.destacados

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Destacado
import es.carteraconjunta.core.inicio.TarjetaInicio
import es.carteraconjunta.core.modelo.Categoria
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * «Destacado» no repite lo que ya dice otra tarjeta de Inicio a la vista: lo gastado frente a lo habitual, la previsión del presupuesto del mes y lo
 * invertido van en «Este mes»; la cuenta que se quedaría en negativo, al pie de «Próximos cargos». Datos inventados.
 */
class SinRepetirTest {

    private val dia = LocalDate.of(2026, 10, 23)
    private val riesgoTotal = Destacado.PresupuestoEnRiesgo(null, Dinero(241_647), Dinero(260_000), Dinero(311_078))
    private val superadoTotal = Destacado.PresupuestoSuperado(null, Dinero(270_000), Dinero(260_000))
    private val riesgoSuper = Destacado.PresupuestoEnRiesgo(Categoria.SUPERMERCADO, Dinero(40_000), Dinero(48_000), Dinero(52_000))
    private val invertido = Destacado.Invertido(Dinero(10_000), Dinero(20_000))
    private val negativo = Destacado.SaldoNegativo("casa", dia.plusDays(3), Dinero(-4_000), Dinero(8_240))
    private val grande = Destacado.GastoGrande("Ayuntamiento Ibi", Categoria.IMPUESTOS, Dinero(28_450), dia.minusDays(3))
    private val todos = listOf(negativo, riesgoTotal, superadoTotal, riesgoSuper, grande, invertido)

    @Test
    fun conEsteMesALaVistaNoSeRepitenElPresupuestoDelTotalNiLoInvertido() {
        val quedan = sinRepetir(todos, listOf(TarjetaInicio.DESTACADOS, TarjetaInicio.ESTE_MES), emptySet())
        // El de una categoría sí sale: «Este mes» solo lleva el del gasto total.
        assertEquals(listOf(negativo, riesgoSuper, grande), quedan)
    }

    @Test
    fun loGastadoFrenteALoHabitualLoDiceLaFraseDelMesYAquiSeQuedaElPorque() {
        val salud = Destacado.CategoriaDesviada(Categoria.SALUD, Dinero(25_446), Dinero(9_223))
        val visibles = listOf(TarjetaInicio.DESTACADOS, TarjetaInicio.ESTE_MES)
        val deTodoUnPoco = Destacado.RitmoDeGasto(Dinero(66_219), Dinero(57_235), 6)
        val sobreTodoSalud = deTodoUnPoco.copy(sobreTodo = salud)
        assertEquals(listOf(grande), sinRepetir(listOf(deTodoUnPoco, grande), visibles, emptySet()))
        assertEquals(listOf(salud, grande), sinRepetir(listOf(sobreTodoSalud, grande), visibles, emptySet()))
        // Con «Este mes» oculto, es la única que lo cuenta.
        assertEquals(listOf(sobreTodoSalud), sinRepetir(listOf(sobreTodoSalud), listOf(TarjetaInicio.DESTACADOS), emptySet()))
    }

    @Test
    fun laCuentaEnNegativoNoSeRepiteSiElPieDeProximosCargosYaLoDice() {
        val visibles = listOf(TarjetaInicio.DESTACADOS, TarjetaInicio.PROXIMOS)
        assertEquals(todos - negativo, sinRepetir(todos, visibles, setOf("casa")))
        // Si «Próximos cargos» no avisa de esa cuenta (cae después de fin de mes), el destacado se queda.
        assertEquals(todos, sinRepetir(todos, visibles, setOf("otra")))
    }

    @Test
    fun conLasOtrasTarjetasOcultasSaleTodo() {
        assertEquals(todos, sinRepetir(todos, listOf(TarjetaInicio.DESTACADOS), setOf("casa")))
    }
}
