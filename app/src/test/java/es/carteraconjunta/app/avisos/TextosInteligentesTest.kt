package es.carteraconjunta.app.avisos

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.AvisoInteligente
import es.carteraconjunta.core.avisos.AvisoInteligente.CargoRepetido
import es.carteraconjunta.core.avisos.AvisoInteligente.GastoFueraDeLoNormal
import es.carteraconjunta.core.avisos.AvisoInteligente.NominaRecibida
import es.carteraconjunta.core.avisos.AvisoInteligente.PresupuestoAlcanzado
import es.carteraconjunta.core.avisos.AvisoInteligente.ReciboMasCaro
import es.carteraconjunta.core.avisos.AvisoInteligente.SaldoEnNegativo
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/** Las frases de cada aviso inteligente: cortas, con el importe, el comercio y la cuenta. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TextosInteligentesTest {
    private val contexto = ApplicationProvider.getApplicationContext<Application>()
    private val casa = Cuenta("casa", "Ibercaja", "ES", "Cuenta corriente", null, "EUR", Titular.CONJUNTA, Persona.P1, "Cuenta de casa", null, null, null, EstadoCuenta.ACTIVA, null, "h1")
    private val broker = Cuenta("broker", "Trade Republic", "DE", "Efectivo", null, "EUR", Titular.P2, Persona.P2, null, null, null, null, EstadoCuenta.ACTIVA, null, "h2")
    private val textos = TextosInteligentes(contexto, listOf(casa, broker), Persona.P1) { if (it == Persona.P1) "Ana" else "Luis" }
    private val dia = LocalDate.parse("2026-10-20")
    private val mes = YearMonth.of(2026, 10)

    @Test
    fun cadaAvisoConSuTituloYSuFrase() {
        val casos: List<Pair<AvisoInteligente, Pair<String, String>>> = listOf(
            GastoFueraDeLoNormal("broker", dia, "", Categoria.RESTAURANTES, Dinero(30_000), Dinero(2_500), false) to
                ("Gasto fuera de lo normal" to "300,00\u00A0€ en Restaurantes, desde Trade Republic (Efectivo). Lo normal en Restaurantes son unos 25,00\u00A0€."),
            CargoRepetido("casa", "NETFLIX.COM", Dinero(1_399), listOf(dia, dia, dia), "netflix") to
                ("Cargo repetido" to "Netflix.com ha cobrado 3 veces 13,99\u00A0€ en Cuenta de casa, el 20\u00A0oct 2026."),
            ReciboMasCaro("casa", dia, "ENDESA ENERGIA RECIBO LUZ", Categoria.HOGAR, Dinero(9_200), Dinero(6_400), true, "endesa energia") to
                ("Recibo más caro" to "Endesa Energia Recibo Luz ha cobrado 92,00\u00A0€ en Cuenta de casa. Lo normal son unos 64,00\u00A0€ (un 44\u00A0% más)."),
            ReciboMasCaro("casa", dia, "NETFLIX.COM", Categoria.SUSCRIPCIONES, Dinero(1_399), Dinero(1_299), false, "netflix") to
                ("Recibo más caro" to "Netflix.com ha cobrado 13,99\u00A0€ en Cuenta de casa. Antes eran 12,99\u00A0€ (1,00\u00A0€ más)."),
            SaldoEnNegativo("casa", mes, dia, Dinero(-80_000), Dinero(10_000)) to
                ("Saldo previsto en negativo" to "Con los recibos que faltan este mes, Cuenta de casa bajaría a -800,00\u00A0€ el 20\u00A0oct 2026."),
            SaldoEnNegativo("casa", mes, dia, Dinero(-3_520), Dinero(-3_520)) to ("Cuenta en negativo" to "Cuenta de casa está en -35,20\u00A0€."),
            SaldoEnNegativo("casa", mes, dia, Dinero(-5_000), Dinero(10_000), nomina = dia.plusDays(10)) to
                ("Saldo previsto en negativo" to "Con los recibos que faltan hasta la nómina del 30\u00A0oct 2026, Cuenta de casa bajaría a -50,00\u00A0€ el 20\u00A0oct 2026."),
            SaldoEnNegativo("casa", mes, dia, Dinero(-9_000), Dinero(-1_000), nomina = dia.plusDays(10)) to
                ("Cuenta en negativo" to "Cuenta de casa está en -10,00\u00A0€ y, con los recibos que faltan hasta la nómina del 30\u00A0oct 2026, bajaría a -90,00\u00A0€."),
            SaldoEnNegativo("casa", mes, dia, Dinero(-180_000), Dinero(10_000), antes = Dinero(-80_000)) to
                ("El saldo previsto empeora" to "Cuenta de casa bajaría ahora a -1.800,00\u00A0€ el 20\u00A0oct 2026. Antes se preveían -800,00\u00A0€."),
            PresupuestoAlcanzado(Vista.TOTAL, Categoria.RESTAURANTES, mes, 80, Dinero(24_600), Dinero(30_000), 82, dia) to
                ("Restaurantes: 82\u00A0% del presupuesto" to "Lleváis 246,00\u00A0€ de 300,00\u00A0€ este mes."),
            PresupuestoAlcanzado(Vista.CONJUNTA, null, mes, 100, Dinero(31_200), Dinero(30_000), 104, dia) to
                ("Presupuesto del mes superado" to "En la cuenta conjunta lleváis 312,00\u00A0€ de 300,00\u00A0€ este mes: 12,00\u00A0€ por encima."),
            PresupuestoAlcanzado(Vista.P1, Categoria.COMPRAS, mes, 100, Dinero(31_200), Dinero(30_000), 104, dia) to
                ("Presupuesto de Compras superado" to "Van 312,00\u00A0€ de 300,00\u00A0€ este mes: 12,00\u00A0€ por encima."),
            PresupuestoAlcanzado(Vista.P2, Categoria.COMPRAS, mes, 80, Dinero(24_000), Dinero(30_000), 80, dia) to
                ("Compras: 80\u00A0% del presupuesto" to "En las cuentas de Luis van 240,00\u00A0€ de 300,00\u00A0€ este mes."),
            NominaRecibida("casa", dia, "NOMINA TALLERES DEL EBRO SL", Dinero(224_000)) to
                ("Ha llegado la nómina" to "Han entrado 2.240,00\u00A0€ en Cuenta de casa: Nomina Talleres del Ebro."),
        )
        for ((aviso, esperado) in casos) {
            assertEquals(esperado.first, textos.titulo(aviso))
            assertEquals(esperado.second, textos.texto(aviso))
            // Nada de quién aporta o quién debe.
            val todo = textos.titulo(aviso) + textos.texto(aviso) + textos.linea(aviso)
            for (palabra in listOf("aporta", "debe", "le falta", "a la par")) assertFalse(todo, todo.contains(palabra))
        }
        assertEquals("Cargo repetido: 13,99\u00A0€ en Netflix.com", textos.linea(casos[1].first))
    }
}
