package es.carteraconjunta.core.objetivos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.Resultado
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Lo que se escribe al crear o cambiar un objetivo. Datos inventados. */
class FormularioObjetivoTest {

    private val hoy = LocalDate.of(2026, 10, 3)

    private fun cuenta(id: String, titular: Titular) = Cuenta(
        id, "Banco Inventado", "ES", "Cuenta $id", null, "EUR", titular, Persona.P1, null, Dinero(100), hoy, null,
        EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    private val cuentas = listOf(cuenta("casa", Titular.CONJUNTA), cuenta("nomina", Titular.P1))

    private fun validar(
        nombre: String = "Entrada del piso",
        importe: String = "60.000",
        fecha: LocalDate? = null,
        vista: Vista = Vista.TOTAL,
        queCuenta: QueCuenta = QueCuenta.TODO,
        cuentaId: String? = null,
        anterior: Objetivo? = null,
    ) = FormularioObjetivo.validar(
        anterior?.id ?: "id-nuevo", anterior?.creadoEn ?: 77, nombre, importe, fecha, vista, queCuenta, cuentaId,
        IconoObjetivo.CASA, cuentas, hoy, anterior,
    )

    private fun errores(r: Resultado<Objetivo>) = (r as Resultado.Errores).porCampo

    private fun valido(r: Resultado<Objetivo>) = (r as Resultado.Valido).valor

    @Test
    fun leeLosImportesComoSeEscribenEnEspana() {
        assertEquals(Dinero(1_500_000), FormularioObjetivo.leerImporte("15000"))
        assertEquals(Dinero(1_500_000), FormularioObjetivo.leerImporte("15.000"))
        assertEquals(Dinero(1_500_050), FormularioObjetivo.leerImporte("15.000,50"))
        assertEquals(Dinero(1_500_050), FormularioObjetivo.leerImporte("15000,5"))
        assertEquals(Dinero(1_500_050), FormularioObjetivo.leerImporte("15000.50"))
        assertEquals(Dinero(1_500_000), FormularioObjetivo.leerImporte(" 15 000\u00A0€ "))
        assertEquals(Dinero(123_456_700), FormularioObjetivo.leerImporte("1.234.567"))
        assertEquals(Dinero(150), FormularioObjetivo.leerImporte("1.5"))
        assertEquals(Dinero(1), FormularioObjetivo.leerImporte("0,01"))
        assertEquals(FormularioObjetivo.MAXIMO, FormularioObjetivo.leerImporte("100000000"))
    }

    @Test
    fun rechazaLoQueNoEsUnImportePositivoConDosDecimales() {
        for (malo in listOf("", " ", "0", "0,00", "-5", "abc", "12,345", "1,2,3", "15.00.0", "100000000,01", "1e5", "€")) {
            assertNull("«$malo» no es un importe", FormularioObjetivo.leerImporte(malo))
        }
    }

    @Test
    fun elTextoDelCampoSeVuelveALeerIgual() {
        for (centimos in listOf(1L, 150L, 1_500_000L, 1_500_050L, 6_000_000L, 10_000_000_000L)) {
            val texto = FormularioObjetivo.textoImporte(Dinero(centimos))
            assertEquals(Dinero(centimos), FormularioObjetivo.leerImporte(texto))
        }
        assertEquals("60000", FormularioObjetivo.textoImporte(Dinero(6_000_000)))
        assertEquals("15000,05", FormularioObjetivo.textoImporte(Dinero(1_500_005)))
    }

    @Test
    fun unObjetivoBienEscritoSaleListoParaGuardar() {
        val o = valido(validar(nombre = "  Entrada del piso ", fecha = LocalDate.of(2028, 6, 30)))
        assertEquals(
            Objetivo("id-nuevo", "Entrada del piso", Dinero(6_000_000), LocalDate.of(2028, 6, 30), Vista.TOTAL, QueCuenta.TODO, null, IconoObjetivo.CASA, 77),
            o,
        )
        // La cuenta solo se guarda si es lo que cuenta.
        assertNull(valido(validar(queCuenta = QueCuenta.CUENTAS, cuentaId = "nomina")).cuentaId)
        assertEquals("nomina", valido(validar(queCuenta = QueCuenta.CUENTA, cuentaId = "nomina")).cuentaId)
    }

    @Test
    fun cadaCampoDiceSuError() {
        val e = errores(validar(nombre = "  ", importe = "", fecha = hoy, vista = Vista.CONJUNTA, queCuenta = QueCuenta.CARTERA))
        assertEquals(
            setOf(FormularioObjetivo.NOMBRE, FormularioObjetivo.IMPORTE, FormularioObjetivo.FECHA, FormularioObjetivo.CUENTA),
            e.keys,
        )
        assertEquals("Ponedle un nombre", e[FormularioObjetivo.NOMBRE])
        assertEquals("Escribid el importe del objetivo", e[FormularioObjetivo.IMPORTE])
        assertEquals("La fecha tiene que ser posterior a hoy", e[FormularioObjetivo.FECHA])
        assertTrue(e.getValue(FormularioObjetivo.CUENTA).contains("no tiene cartera"))

        assertEquals(setOf(FormularioObjetivo.NOMBRE), errores(validar(nombre = "x".repeat(41))).keys)
        assertTrue(validar(nombre = "x".repeat(40)) is Resultado.Valido)
        assertEquals("Importe no válido, por ejemplo 15000 o 15.000,50", errores(validar(importe = "12,345"))[FormularioObjetivo.IMPORTE])
        assertTrue(validar(fecha = hoy.plusDays(1)) is Resultado.Valido)
        assertEquals(setOf(FormularioObjetivo.FECHA), errores(validar(fecha = hoy.minusDays(1))).keys)
    }

    @Test
    fun laCuentaTieneQueExistirYSerDeLaVista() {
        assertEquals("Elegid una cuenta", errores(validar(queCuenta = QueCuenta.CUENTA))[FormularioObjetivo.CUENTA])
        assertEquals("Elegid una cuenta", errores(validar(queCuenta = QueCuenta.CUENTA, cuentaId = "otra"))[FormularioObjetivo.CUENTA])
        assertEquals(
            "Elegid una cuenta de esa vista",
            errores(validar(vista = Vista.CONJUNTA, queCuenta = QueCuenta.CUENTA, cuentaId = "nomina"))[FormularioObjetivo.CUENTA],
        )
        assertTrue(validar(vista = Vista.CONJUNTA, queCuenta = QueCuenta.CUENTA, cuentaId = "casa") is Resultado.Valido)
        assertTrue(validar(vista = Vista.CONJUNTA, queCuenta = QueCuenta.CUENTAS) is Resultado.Valido)
        assertTrue(validar(vista = Vista.TOTAL, queCuenta = QueCuenta.CUENTA, cuentaId = "casa") is Resultado.Valido)
        assertTrue(errores(validar(vista = Vista.CONJUNTA, queCuenta = QueCuenta.TODO)).containsKey(FormularioObjetivo.CUENTA))
    }

    @Test
    fun alCambiarUnObjetivoSeConservaLoQueYaTenia() {
        val vencido = Objetivo("id-1", "Viaje", Dinero(300_000), hoy.minusDays(20), Vista.P1, QueCuenta.CUENTA, "casa", IconoObjetivo.VIAJE, 5)
        // La fecha ya pasada y la cuenta que cambió de titular se pueden dejar como estaban; el id y la hora de creación no cambian.
        val mismo = valido(
            validar(nombre = "Viaje a Lisboa", importe = "3500", fecha = vencido.fechaLimite, vista = Vista.P1, queCuenta = QueCuenta.CUENTA, cuentaId = "casa", anterior = vencido),
        )
        assertEquals(vencido.copy(nombre = "Viaje a Lisboa", importe = Dinero(350_000), icono = IconoObjetivo.CASA), mismo)
        // Otra fecha pasada no vale, ni la misma cuenta si se cambia de vista.
        assertEquals(
            setOf(FormularioObjetivo.FECHA),
            errores(validar(fecha = hoy.minusDays(1), vista = Vista.P1, queCuenta = QueCuenta.CUENTA, cuentaId = "casa", anterior = vencido)).keys,
        )
        assertEquals(
            setOf(FormularioObjetivo.CUENTA),
            errores(validar(fecha = vencido.fechaLimite, vista = Vista.P2, queCuenta = QueCuenta.CUENTA, cuentaId = "casa", anterior = vencido)).keys,
        )
        // Quitar la fecha siempre se puede.
        assertNull(valido(validar(fecha = null, vista = Vista.P1, queCuenta = QueCuenta.CUENTAS, anterior = vencido)).fechaLimite)
    }
}
