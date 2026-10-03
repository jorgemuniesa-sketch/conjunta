package es.carteraconjunta.app.bancos

import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Titular
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/**
 * Lo que la pantalla de una cuenta y la lista de cuentas calculan antes de pintar: el saldo de cada día con lo que hay
 * en Room, lo que entra y sale en el mes, los últimos movimientos, los grupos por titular y los avisos. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DetalleCuentaTest {

    private val e = Entorno()
    private val dao = e.db.bancos()
    private val hoy = LocalDate.parse("2026-10-03")

    @After
    fun cerrar() = e.close()

    private fun cuenta(
        id: String,
        titular: String = "conjunta",
        banco: String = "Banco Inventado",
        nombre: String = "Cuenta $id",
        saldo: Long? = 100_000,
        permisoHasta: Long? = null,
        estado: String = "activa",
        alias: String? = null,
    ) = CuentaE(
        id, banco, "ES", nombre, "4321", "EUR", titular, "p1", alias, saldo, hoy.toString(), permisoHasta, estado, null,
        "hash-$id", null, 1, Entorno.ORIGEN,
    )

    private var n = 0

    private fun mov(fecha: String, centimos: Long, cuenta: String = "cta", borrado: Boolean = false, texto: String = "MOVIMIENTO INVENTADO") =
        MovimientoE(cuenta, "m${n++}", fecha, centimos, texto, null, "banco", "otros_gastos", "auto", null, 1, Entorno.ORIGEN, borrado)

    // ---- El saldo de cada día y el mes ----

    @Test
    fun elDetalleSaleDeLosMovimientosVivosDeLaCuenta() = runTest {
        dao.guardarMovimientos(
            listOf(
                mov("2026-01-10", 500_000),
                mov("2026-09-28", 224_000),
                mov("2026-10-01", -85_000),
                mov("2026-10-02", -4_925),
                mov("2026-10-02", 1_500),
                // Ni los borrados ni los de otra cuenta cuentan.
                mov("2026-10-02", -99_999, borrado = true),
                mov("2026-10-01", -77_777, cuenta = "otra"),
            ),
        )
        val detalle = detalleDeCuenta(e.repo, "cta", Dinero(300_000), hoy, hoy).first()

        assertTrue(detalle.serie.completa)
        assertEquals(91, detalle.serie.dias.size)
        assertEquals(Dinero(300_000), detalle.serie.saldoEl(hoy))
        assertEquals(Dinero(303_425), detalle.serie.saldoEl(LocalDate.parse("2026-10-01")))
        assertEquals(Dinero(388_425), detalle.serie.saldoEl(LocalDate.parse("2026-09-30")))
        assertEquals(Dinero(164_425), detalle.serie.saldoEl(LocalDate.parse("2026-09-27")))
        assertEquals(YearMonth.of(2026, 10), detalle.mes)
        assertEquals(Dinero(1_500), detalle.delMes.entradas)
        assertEquals(Dinero(89_925), detalle.delMes.salidas)
    }

    @Test
    fun siElHistorialEsCortoLaSerieEmpiezaEnElPrimerMovimientoGuardado() = runTest {
        dao.guardarMovimientos(listOf(mov("2026-09-20", 60_000), mov("2026-09-25", -10_000)))
        val detalle = detalleDeCuenta(e.repo, "cta", Dinero(50_000), hoy, hoy).first()

        assertFalse(detalle.serie.completa)
        assertEquals(LocalDate.parse("2026-09-20"), detalle.serie.dias.first().fecha)
        assertEquals(Dinero(60_000), detalle.serie.dias.first().saldo)
    }

    @Test
    fun conUnSaldoAnteriorAlPeriodoSeCuentanTambienLosMovimientosDesdeSuFecha() = runTest {
        dao.guardarMovimientos(listOf(mov("2026-01-10", 500_000), mov("2026-05-20", -30_000), mov("2026-09-01", 5_000)))
        // El saldo guardado es del 1 de mayo: desde entonces han salido 300 € y han entrado 50 €.
        val detalle = detalleDeCuenta(e.repo, "cta", Dinero(100_000), LocalDate.parse("2026-05-01"), hoy).first()

        assertEquals(Dinero(70_000), detalle.serie.dias.first().saldo)
        assertEquals(Dinero(75_000), detalle.serie.saldoEl(hoy))
    }

    @Test
    fun sinSaldoOSinMovimientosNoHayGraficoQuePintar() = runTest {
        assertEquals(1, detalleDeCuenta(e.repo, "cta", Dinero(100_000), hoy, hoy).first().serie.dias.size)
        dao.guardarMovimientos(listOf(mov("2026-09-20", 60_000)))
        assertTrue(detalleDeCuenta(e.repo, "cta", null, null, hoy).first().serie.dias.isEmpty())
    }

    @Test
    fun unaFechaQueNoSeEntiendeNoTumbaElDetalle() = runTest {
        dao.guardarMovimientos(listOf(mov("2026-01-10", 500_000), mov("2026-10-01", -1_000), mov("2026-13-45", -5_000)))
        val detalle = detalleDeCuenta(e.repo, "cta", Dinero(100_000), hoy, hoy).first()

        assertEquals(Dinero(101_000), detalle.serie.saldoEl(LocalDate.parse("2026-09-30")))
        assertNull(fechaSaldoDe(cuenta("cta").copy(balanceDate = "no es una fecha")))
    }

    // ---- Los últimos movimientos ----

    @Test
    fun losUltimosMovimientosVanPorDiaDelMasRecienteAlMasAntiguoYAvisanSiHayMas() = runTest {
        dao.guardarMovimientos(
            (1..25).map { mov("2026-09-%02d".format(it), -100L * it) } +
                mov("2026-09-25", -7, texto = "SEGUNDO DEL DIA") +
                mov("2026-09-30", -1, borrado = true) +
                mov("2026-09-30", -2, cuenta = "otra"),
        )
        val veinte = ultimosDeCuenta(e.repo, "cta", 20).first()

        assertEquals(20, veinte.cantidad)
        assertTrue(veinte.hayMas)
        assertEquals(LocalDate.parse("2026-09-25"), veinte.porDia.first().first)
        assertEquals(2, veinte.porDia.first().second.size)
        assertEquals(LocalDate.parse("2026-09-07"), veinte.porDia.last().first)
        assertEquals(veinte.porDia.map { it.first }.sortedDescending(), veinte.porDia.map { it.first })

        val todos = ultimosDeCuenta(e.repo, "cta", 40).first()
        assertEquals(26, todos.cantidad)
        assertFalse(todos.hayMas)
        assertEquals(LocalDate.parse("2026-09-01"), todos.porDia.last().first)
    }

    @Test
    fun unaCuentaSinMovimientosNoTieneUltimos() = runTest {
        val ninguno = ultimosDeCuenta(e.repo, "cta", 20).first()

        assertEquals(0, ninguno.cantidad)
        assertFalse(ninguno.hayMas)
        assertTrue(ninguno.porDia.isEmpty())
    }

    // ---- La lista por titular ----

    @Test
    fun lasCuentasSeAgrupanPorTitularConLaConjuntaPrimeroYSuSubtotal() {
        val grupos = agruparPorTitular(
            listOf(
                cuenta("b", titular = "p2", saldo = 126_408),
                cuenta("n", titular = "p1", banco = "Ibercaja", nombre = "Nómina", saldo = 591_740),
                cuenta("c", titular = "conjunta", saldo = 348_215),
                cuenta("a", titular = "p1", banco = "Banco Azul", nombre = "Zeta", alias = "Ahorro", saldo = 10_000),
                cuenta("s", titular = "p1", banco = "Ibercaja", nombre = "Sin leer", saldo = null),
            ),
        )

        assertEquals(listOf(Titular.CONJUNTA, Titular.P1, Titular.P2), grupos.map { it.titular })
        assertEquals(listOf("c"), grupos[0].cuentas.map { it.id })
        // Dentro del grupo, por banco y por el nombre que se enseña (el alias, si lo tiene).
        assertEquals(listOf("a", "n", "s"), grupos[1].cuentas.map { it.id })
        assertEquals(Dinero(348_215), grupos[0].subtotal)
        // Una cuenta sin saldo todavía no suma ni resta.
        assertEquals(Dinero(601_740), grupos[1].subtotal)
        assertEquals(Dinero(126_408), grupos[2].subtotal)
    }

    @Test
    fun unGrupoSinCuentasNoSaleYUnTitularQueNoSeEntiendeVaAlFinal() {
        val grupos = agruparPorTitular(listOf(cuenta("x", titular = "otro"), cuenta("l", titular = "p2")))

        assertEquals(listOf(Titular.P2, null), grupos.map { it.titular })
        assertTrue(agruparPorTitular(emptyList()).isEmpty())
    }

    // ---- Los avisos ----

    @Test
    fun soloSeAvisaDeUnaCuentaSiSuPermisoCaducaProntoOHayUnError() {
        val ahora = 1_800_000_000_000L
        val dia = 24L * 60 * 60 * 1000

        assertNull(FormatoCuentas.aviso(cuenta("a", permisoHasta = ahora + 160 * dia), ahora))
        assertNull(FormatoCuentas.aviso(cuenta("a", permisoHasta = ahora + 15 * dia), ahora))
        // Sin fecha de caducidad conocida no se avisa de nada.
        assertNull(FormatoCuentas.aviso(cuenta("a", permisoHasta = null), ahora))
        assertEquals(AvisoCuenta.PorCaducar(14), FormatoCuentas.aviso(cuenta("a", permisoHasta = ahora + 14 * dia), ahora))
        // Los días se redondean hacia arriba: mientras quede algo, queda al menos un día.
        assertEquals(AvisoCuenta.PorCaducar(6), FormatoCuentas.aviso(cuenta("a", permisoHasta = ahora + 5 * dia + 1), ahora))
        assertEquals(AvisoCuenta.PorCaducar(1), FormatoCuentas.aviso(cuenta("a", permisoHasta = ahora + 60_000), ahora))
        // Caducado lo diga la fecha o el estado que deja la última lectura.
        assertEquals(AvisoCuenta.Caducada, FormatoCuentas.aviso(cuenta("a", permisoHasta = ahora), ahora))
        assertEquals(AvisoCuenta.Caducada, FormatoCuentas.aviso(cuenta("a", permisoHasta = ahora + 160 * dia, estado = "caducada"), ahora))
        assertEquals(AvisoCuenta.Error, FormatoCuentas.aviso(cuenta("a", permisoHasta = ahora + 160 * dia, estado = "error"), ahora))
    }

    @Test
    fun elNombreEsElAliasSiLoTieneYLasCifrasNuncaElIbanEntero() {
        assertEquals("Cuenta n", FormatoCuentas.nombre(cuenta("n")))
        assertEquals("Cuenta n", FormatoCuentas.nombre(cuenta("n", alias = "  ")))
        assertEquals("La de casa", FormatoCuentas.nombre(cuenta("n", alias = "La de casa")))
        assertTrue(FormatoCuentas.esBroker(cuenta("b", banco = "Trade Republic (DE)")))
        assertFalse(FormatoCuentas.esBroker(cuenta("i", banco = "Ibercaja")))
    }

    @Test
    fun laUltimaLecturaSeDiceComoLaDiriaUnaPersona() {
        val ahora = 1_800_000_000_000L
        assertEquals("hace 35 minutos", FormatoCuentas.hace(ahora - 35 * 60_000, ahora))
        assertEquals("ahora mismo", FormatoCuentas.hace(ahora - 5_000, ahora))
    }

    // ---- La conexión a medias ----

    @Test
    fun unaConexionEmpezadaQueNoHaVueltoSeOfreceMientrasVale() {
        val ahora = 1_800_000_000_000L
        assertNull(conexionAMedias(e.sesiones, ahora))

        e.sesiones.guardarPendiente(AutorizacionPendiente("estado-inventado", Persona.P1, "Ibercaja", "ES", emptyList(), ahora - 4 * 60_000))
        assertEquals("Ibercaja", conexionAMedias(e.sesiones, ahora))
        // Pasada la hora que vale la autorización, pegar la dirección ya no serviría: no se ofrece.
        assertNull(conexionAMedias(e.sesiones, ahora + SesionesBanco.VALIDEZ_PENDIENTE_MS))

        e.sesiones.borrarPendiente()
        assertNull(conexionAMedias(e.sesiones, ahora))
    }
}
