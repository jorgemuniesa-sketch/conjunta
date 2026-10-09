package es.carteraconjunta.core.etiquetas

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Las notas de todos los movimientos, las etiquetas que hay y las que se proponen al poner una. Datos inventados. */
class AnotacionesTest {

    private fun nota(cuenta: String, id: String, nota: String, vararg etiquetas: String, en: Long) =
        NotaMovimiento(cuenta, id, nota, etiquetas.toList(), en)

    private fun mov(cuenta: String, id: String) = Movimiento(
        cuentaId = cuenta, id = id, fecha = LocalDate.parse("2026-07-03"), importe = Dinero(-1000), descripcion = "Inventado",
        contraparte = null, origen = OrigenMovimiento.BANCO, categoria = null, origenCategoria = null, parId = null,
    )

    @Test
    fun cadaMovimientoConSuNotaYSusEtiquetas() {
        val anotaciones = Anotaciones.de(
            listOf(
                nota("casa", "m1", "Cena del cumpleaños de Marta", "cumple Marta", "cenas", en = 10),
                nota("nomina", "m1", "", "viaje-lisboa", en = 20),
                // Una fila sin texto ni etiquetas (no debería quedar ninguna viva, pero puede llegar así) no cuenta.
                nota("casa", "m2", "  ", en = 30),
            ),
        )
        assertEquals(Anotacion("Cena del cumpleaños de Marta", listOf("cumple Marta", "cenas")), anotaciones.de(mov("casa", "m1")))
        // El mismo identificador en otra cuenta es otro movimiento.
        assertEquals(Anotacion("", listOf("viaje-lisboa")), anotaciones.de(IdMovimiento("nomina", "m1")))
        assertNull(anotaciones.de(mov("casa", "m2")))
        assertEquals(2, anotaciones.cantidad)
        assertTrue(anotaciones.tiene(mov("casa", "m1"), Etiquetas.clave("CENAS")))
        assertFalse(anotaciones.tiene(mov("casa", "m1"), Etiquetas.clave("viaje-lisboa")))
        assertTrue(Anotacion(" ", emptyList()).vacia)
    }

    @Test
    fun lasEtiquetasQueHayDeLaUsadaMasRecientementeALaQueMenos() {
        val anotaciones = Anotaciones.de(
            listOf(
                nota("casa", "m1", "", "reforma cocina", en = 10),
                nota("casa", "m2", "", "reforma cocina", "regalos", en = 40),
                nota("casa", "m3", "", "viaje-lisboa", en = 30),
                nota("casa", "m4", "", "viaje-lisboa", en = 25),
                nota("casa", "m5", "", "cenas", en = 30),
            ),
        )
        assertEquals(
            listOf("reforma cocina", "regalos", "viaje-lisboa", "cenas"),
            anotaciones.etiquetas.map { it.etiqueta },
        )
        val reforma = anotaciones.etiquetas.first()
        assertEquals(EtiquetaUsada("reforma cocina", "reforma cocina", movimientos = 2, ultimoUso = 40), reforma)
        // A igualdad de uso reciente, la que está en más movimientos.
        assertEquals(2, anotaciones.etiqueta("viaje-lisboa")!!.movimientos)
        assertNull(anotaciones.etiqueta("no-existe"))
    }

    @Test
    fun unaEtiquetaEscritaDeDosFormasSeEnsenaDeUnaSola() {
        // Cada móvil la escribió a su manera antes de pasarse los cambios.
        val anotaciones = Anotaciones.de(
            listOf(
                nota("casa", "m1", "", "Lisboa", en = 50),
                nota("casa", "m2", "", "lisboa", en = 20),
                nota("casa", "m3", "", "lisbóa", en = 30),
                nota("casa", "m4", "", "LISBOA", en = 10),
                nota("casa", "m5", "", "Lisboa", en = 60),
            ),
        )
        // Gana la que llevan más movimientos.
        assertEquals(listOf("Lisboa"), anotaciones.etiquetas.map { it.etiqueta })
        assertEquals(5, anotaciones.etiquetas.single().movimientos)
        assertEquals(listOf("Lisboa"), anotaciones.de(IdMovimiento("casa", "m4"))!!.etiquetas)

        // A igualdad, la que se escribió antes; y si aún empatan, la primera por orden alfabético.
        val empate = Anotaciones.de(listOf(nota("casa", "m1", "", "lisboa", en = 20), nota("casa", "m2", "", "Lisboa", en = 10)))
        assertEquals("Lisboa", empate.forma("lisboa"))
        val mismoMomento = Anotaciones.de(listOf(nota("casa", "m1", "", "lisboa", en = 10), nota("casa", "m2", "", "Lisboa", en = 10)))
        assertEquals("Lisboa", mismoMomento.forma("lisboa"))
        // Los dos móviles llegan a lo mismo aunque lean las notas en otro orden.
        val alReves = Anotaciones.de(listOf(nota("casa", "m2", "", "Lisboa", en = 10), nota("casa", "m1", "", "lisboa", en = 10)))
        assertEquals(mismoMomento.etiquetas, alReves.etiquetas)
    }

    @Test
    fun unaEtiquetaQueYaExisteSeGuardaComoSeEscribioLaPrimeraVez() {
        val anotaciones = Anotaciones.de(listOf(nota("casa", "m1", "", "Viaje a Lisboa", en = 10)))
        assertEquals("Viaje a Lisboa", anotaciones.comoSeGuarda("#viaje a lisbóa"))
        assertEquals("cena con amigos", anotaciones.comoSeGuarda("  cena   con amigos "))
        assertNull(anotaciones.comoSeGuarda(" # "))
        assertEquals("cena", Anotaciones.NINGUNA.comoSeGuarda("cena"))
    }

    @Test
    fun sugerenciasSinLasQueYaLlevaYConLoEscritoDelante() {
        val anotaciones = Anotaciones.de(
            listOf(
                nota("casa", "m1", "", "viaje-lisboa", en = 50),
                nota("casa", "m2", "", "cenas", en = 40),
                nota("casa", "m3", "", "vacaciones", en = 30),
                nota("casa", "m4", "", "cumpleaños", en = 20),
                nota("casa", "m5", "", "Escapada a Viana", en = 60),
            ),
        )
        // Sin nada escrito: las usadas más recientemente, sin las que ya lleva el movimiento.
        assertEquals(
            listOf("Escapada a Viana", "cenas", "vacaciones", "cumpleaños"),
            anotaciones.sugerencias("", puestas = listOf("Viaje-Lisboa")).map { it.etiqueta },
        )
        // Primero las que empiezan por lo escrito y después las que lo llevan dentro, sin tildes ni mayúsculas.
        assertEquals(listOf("viaje-lisboa", "vacaciones", "Escapada a Viana"), anotaciones.sugerencias("V").map { it.etiqueta })
        assertEquals(listOf("viaje-lisboa", "Escapada a Viana"), anotaciones.sugerencias("vi").map { it.etiqueta })
        assertEquals(listOf("cumpleaños"), anotaciones.sugerencias("#CUMPLEAÑ").map { it.etiqueta })
        assertEquals(emptyList<EtiquetaUsada>(), anotaciones.sugerencias("playa"))
        assertEquals(2, anotaciones.sugerencias("", limite = 2).size)
    }
}
