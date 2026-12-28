package es.carteraconjunta.core.banco

import es.carteraconjunta.core.modelo.EstadoCuenta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** Las cuentas que llevan días sin leerse y los meses de los que no se sabe nada. Cuentas inventadas. */
class CuentasParadasTest {

    private val ahora = Instant.parse("2026-12-28T10:00:00Z")
    private val hace38Dias = Instant.parse("2026-11-20T07:30:00Z")
    private val casa = "Cuenta de casa ···7740"

    private fun cuenta(ultima: Instant?, estado: EstadoCuenta = EstadoCuenta.ACTIVA, id: String = "casa", enNotas: String = casa) =
        CuentaPorLeer(id, enNotas, ultima, estado)

    private fun lectura(momento: String, ok: Boolean, vararg avisos: String) = HistorialLecturas.leer(
        PasadaLectura(Instant.parse(momento), ok, (listOf("Leídas 0 de 1 cuentas; 0 movimientos nuevos o cambiados.") + avisos).joinToString("\n"), false),
        listOf(casa),
    )

    private fun una(c: CuentaPorLeer, vararg lecturas: LecturaDelHistorial) = CuentasParadas.de(listOf(c), lecturas.toList(), ahora).singleOrNull()

    @Test
    fun recienLeidaONuncaLeidaNoEstaParada() {
        assertNull(una(cuenta(Instant.parse("2026-12-27T18:00:00Z"))))
        assertNull(una(cuenta(null)))
    }

    @Test
    fun laQueLeeElOtroMovilLoDiceYNoSeArreglaReintentando() {
        val p = una(cuenta(hace38Dias), lectura("2026-12-28T07:00:00Z", true, "$casa: no hay sesión en este móvil; la lee el otro móvil y sus movimientos llegan al sincronizar"))!!
        assertEquals(LocalDate.of(2026, 11, 20), p.desde)
        assertEquals(MotivoLectura.SIN_SESION_AJENA, p.motivo)
        assertTrue(p.ajena)
        assertFalse(p.seReintenta)
    }

    @Test
    fun elMotivoEsElDeLaUltimaPasadaQueHablaDeEllaDesdeSuLecturaBuena() {
        val p = una(
            cuenta(hace38Dias),
            lectura("2026-11-19T07:00:00Z", false, "$casa: Enable Banking rechaza la clave"),
            lectura("2026-12-26T07:00:00Z", false, "$casa: No se pudo conectar con Enable Banking (tiempo agotado)"),
            lectura("2026-12-25T07:00:00Z", false, "$casa: el permiso ha caducado; hay que volver a conectarla"),
        )!!
        assertEquals(MotivoLectura.SIN_RED, p.motivo)
        assertTrue(p.seReintenta)
        // Lo de antes de la última lectura buena ya no vale.
        assertNull(una(cuenta(hace38Dias), lectura("2026-11-19T07:00:00Z", false, "$casa: Enable Banking rechaza la clave"))!!.motivo)
    }

    @Test
    fun unFalloDeLaPasadaEnteraValeParaTodas() {
        val p = una(cuenta(hace38Dias), HistorialLecturas.leer(PasadaLectura(Instant.parse("2026-12-28T07:00:00Z"), false, "No se pueden leer las claves guardadas; hay que volver a importarlas", false), listOf(casa)))!!
        assertEquals(MotivoLectura.OTRO, p.motivo)
        assertEquals("No se pueden leer las claves guardadas; hay que volver a importarlas", p.texto)
        assertFalse(p.seReintenta)
    }

    @Test
    fun elEstadoDeLaCuentaMandaSobreLoApuntado() {
        assertEquals(MotivoLectura.PERMISO_CADUCADO, una(cuenta(hace38Dias, EstadoCuenta.CADUCADA))!!.motivo)
        assertEquals(MotivoLectura.CLAVE_RECHAZADA, una(cuenta(hace38Dias, EstadoCuenta.ERROR))!!.motivo)
    }

    @Test
    fun primeroLaQueMasLleva() {
        val paradas = CuentasParadas.de(
            listOf(cuenta(Instant.parse("2026-12-20T08:00:00Z"), id = "b", enNotas = "B"), cuenta(hace38Dias)),
            emptyList(),
            ahora,
        )
        assertEquals(listOf("casa", "b"), paradas.map { it.id })
    }

    @Test
    fun unMesSinLeerNoEsUnMesSinGastos() {
        val diciembre = YearMonth.of(2026, 12)
        assertEquals(LocalDate.of(2026, 11, 20), CuentasParadas.mesSinLeer(listOf(hace38Dias, Instant.parse("2026-10-01T08:00:00Z"), null), diciembre, ahora))
        // Con una sola leída este mes ya se sabe algo.
        assertNull(CuentasParadas.mesSinLeer(listOf(hace38Dias, Instant.parse("2026-12-03T08:00:00Z")), diciembre, ahora))
        // De noviembre sí se sabe, hasta el día 20.
        assertNull(CuentasParadas.mesSinLeer(listOf(hace38Dias), diciembre.minusMonths(1), ahora))
        assertNull(CuentasParadas.mesSinLeer(listOf(null), diciembre, ahora))
    }

    @Test
    fun elDiaUnoPorLaMananaEsNormalNoHaberLeidoNada() {
        val enero = YearMonth.of(2027, 1)
        val anoche = Instant.parse("2026-12-31T18:00:00Z")
        assertNull(CuentasParadas.mesSinLeer(listOf(anoche), enero, Instant.parse("2027-01-01T07:00:00Z")))
        assertEquals(LocalDate.of(2026, 12, 31), CuentasParadas.mesSinLeer(listOf(anoche), enero, Instant.parse("2027-01-03T07:00:00Z")))
    }
}
