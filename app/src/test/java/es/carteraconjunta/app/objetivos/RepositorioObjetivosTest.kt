package es.carteraconjunta.app.objetivos

import es.carteraconjunta.app.cartera.BaseDePrueba
import es.carteraconjunta.app.cartera.Panel
import es.carteraconjunta.app.cartera.RepositorioCartera
import es.carteraconjunta.app.cartera.RepositorioPanel
import es.carteraconjunta.app.cartera.RepositorioPrecios
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.FotoE
import es.carteraconjunta.app.datos.db.ObjetivoE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.Estimacion
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** La tabla `goals` y el progreso de los objetivos con los datos de Room. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioObjetivosTest {

    private val base = BaseDePrueba()
    private val db = base.db
    private val hoy = LocalDate.of(2026, 10, 3)
    private val panel = RepositorioPanel(db, base.origen, base.ahora)
    private val repo = RepositorioObjetivos(db, base.origen, base.ahora, panel) { hoy }
    private val cartera = RepositorioCartera(db, base.origen, base.ahora)
    private val precios = RepositorioPrecios(db, base.origen, base.ahora)
    private val isin = BaseDePrueba.WORLD.isin

    @After
    fun cerrar() = base.close()

    private fun objetivo(
        id: String,
        importe: Long,
        vista: Vista = Vista.TOTAL,
        queCuenta: QueCuenta = QueCuenta.TODO,
        cuentaId: String? = null,
        fecha: LocalDate? = null,
        creadoEn: Long = 5,
    ) = Objetivo(id, "Objetivo $id", Dinero(importe), fecha, vista, queCuenta, cuentaId, IconoObjetivo.VIAJE, creadoEn)

    /** Tres cuentas, 10 participaciones de la persona 1 y una compra deducida de 2,5 de la persona 2, a 110,37 €. */
    private suspend fun sembrar() {
        base.cuenta("casa", "conjunta", banco = "Banco Inventado", saldoCentimos = 300_000)
        base.cuenta("nomina", "p1", banco = "Banco Inventado", saldoCentimos = 500_000)
        base.cuenta("broker", "p2", saldoCentimos = 100_000)
        cartera.guardarFondo(BaseDePrueba.WORLD)
        cartera.guardarParticipaciones(
            Participaciones(Persona.P1, isin, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(200), OrigenParticipaciones.MANUAL),
        )
        precios.guardar(listOf(Precio(isin, hoy.minusDays(1), BigDecimal("110.37"), FuentePrecio.EODHD)))
        db.cartera().guardarCompras(
            listOf(CompraE("m-compra", "p2", isin, null, hoy.minusDays(30).toString(), 25_000, "100", hoy.minusDays(30).toString(), "2.5", "manual", 1, "pruebas")),
        )
    }

    private suspend fun progresos() = repo.estado().first().progresos.associateBy { it.objetivo.id }

    @Test
    fun guardaSellaYLeeElObjetivo() = runTest {
        val o = objetivo("obj-1", 6_000_000, Vista.CONJUNTA, QueCuenta.CUENTA, "casa", LocalDate.of(2028, 6, 30))
        repo.guardar(o)
        val fila = db.objetivos().buscar("obj-1")!!
        assertEquals(ObjetivoE("obj-1", "Objetivo obj-1", 6_000_000, "2028-06-30", "conjunta", "cuenta", "casa", "viaje", 5, fila.actualizadoEn, "movil-a"), fila)
        assertTrue(fila.actualizadoEn >= 1_000L)
        assertEquals(listOf(o), repo.objetivos.first())

        // Sin fecha y sin cuenta, las columnas van a null.
        repo.guardar(objetivo("obj-2", 100, Vista.P2, QueCuenta.CARTERA, creadoEn = 6))
        val otra = db.objetivos().buscar("obj-2")!!
        assertNull(otra.deadline)
        assertNull(otra.accountId)
        assertEquals("p2", otra.scope)
        assertEquals("cartera", otra.counts)
        assertEquals(listOf("obj-1", "obj-2"), repo.objetivos.first().map { it.id })
    }

    @Test
    fun cambiarUnObjetivoConservaSuIdYSuHoraDeCreacionYSellaElCambio() = runTest {
        val o = objetivo("obj-1", 6_000_000, creadoEn = 5)
        repo.guardar(o)
        val antes = db.objetivos().buscar("obj-1")!!
        repo.guardar(o.copy(nombre = "Otro nombre", importe = Dinero(7_000_000), icono = IconoObjetivo.CASA))
        val despues = db.objetivos().buscar("obj-1")!!
        assertEquals(1, base.contar("goals"))
        assertEquals("Otro nombre", despues.name)
        assertEquals(7_000_000L, despues.targetCents)
        assertEquals("casa", despues.icon)
        assertEquals(5L, despues.createdAt)
        assertTrue(despues.actualizadoEn > antes.actualizadoEn)
    }

    @Test
    fun borrarEsMarcarYSellar() = runTest {
        repo.guardar(objetivo("obj-1", 6_000_000))
        val antes = db.objetivos().buscar("obj-1")!!
        assertTrue(repo.borrar("obj-1"))
        val fila = db.objetivos().buscar("obj-1")!!
        assertTrue(fila.borrado)
        assertTrue(fila.actualizadoEn > antes.actualizadoEn)
        assertEquals("movil-a", fila.origen)
        // La fila sigue ahí con su marca, para que el borrado viaje; la app ya no la enseña.
        assertEquals(1, base.contar("goals"))
        assertEquals(emptyList<Objetivo>(), repo.objetivos.first())
        // Borrar lo que ya está borrado, o lo que no existe, no cambia nada.
        assertFalse(repo.borrar("obj-1"))
        assertFalse(repo.borrar("no-existe"))
        assertEquals(fila, db.objetivos().buscar("obj-1"))
    }

    @Test
    fun unaFilaQueNoSeEntiendeSeSaltaSinTumbarLaLista() = runTest {
        repo.guardar(objetivo("bueno", 100))
        val buena = db.objetivos().buscar("bueno")!!
        db.objetivos().guardar(buena.copy(id = "vista-rara", scope = "p3"))
        db.objetivos().guardar(buena.copy(id = "cuenta-rara", counts = "criptos"))
        db.objetivos().guardar(buena.copy(id = "fecha-rara", deadline = "pronto"))
        db.objetivos().guardar(buena.copy(id = "sin-importe", targetCents = 0))
        db.objetivos().guardar(buena.copy(id = "sin-nombre", name = " "))
        // Un icono de una versión más nueva sí vale: se pinta con el de siempre.
        db.objetivos().guardar(buena.copy(id = "icono-nuevo", icon = "cohete"))
        val leidos = repo.objetivos.first()
        assertEquals(setOf("bueno", "icono-nuevo"), leidos.map { it.id }.toSet())
        assertEquals(IconoObjetivo.META, leidos.first { it.id == "icono-nuevo" }.icono)
    }

    @Test
    fun loQueHayCoincideAlCentimoConLasCifrasDeInicio() = runTest {
        sembrar()
        for (vista in Vista.entries) {
            for (que in listOf(QueCuenta.TODO, QueCuenta.CUENTAS, QueCuenta.CARTERA)) repo.guardar(objetivo("${vista.name}-${que.id}", 5_000_000, vista, que))
        }
        repo.guardar(objetivo("la-nomina", 5_000_000, Vista.P1, QueCuenta.CUENTA, "nomina"))
        val progresos = progresos()

        // Las cifras de Inicio, calculadas como las calcula su pestaña.
        val datos = panel.datos.first()
        val valoracion = Panel.valorar(datos, hoy)
        for (vista in Vista.entries) {
            val cifras = Panel.cifras(valoracion, datos.cuentas, vista, datos.nombres)
            assertEquals(cifras.patrimonio, progresos.getValue("${vista.name}-todo").hay)
            assertEquals(cifras.efectivo, progresos.getValue("${vista.name}-cuentas").hay)
            assertEquals(cifras.valor, progresos.getValue("${vista.name}-cartera").hay)
            // Si la cifra de Inicio es estimada, la del objetivo que cuenta esa cartera también.
            assertEquals(valoracion.vista(vista).estimada, progresos.getValue("${vista.name}-todo").estimado)
            assertEquals(valoracion.vista(vista).estimada, progresos.getValue("${vista.name}-cartera").estimado)
            assertFalse(progresos.getValue("${vista.name}-cuentas").estimado)
        }
        // 10 × 110,37 € y 2,5 × 110,37 € (275,925 €, que son 275,93 €), más 9.000 € en las tres cuentas.
        assertEquals(Dinero(110_370), progresos.getValue("P1-cartera").hay)
        assertEquals(Dinero(27_593), progresos.getValue("P2-cartera").hay)
        assertEquals(Dinero(1_037_963), progresos.getValue("TOTAL-todo").hay)
        assertEquals(Dinero(300_000), progresos.getValue("CONJUNTA-todo").hay)
        assertEquals(Dinero(500_000), progresos.getValue("la-nomina").hay)
        assertTrue(progresos.getValue("P2-cartera").estimado)
        assertFalse(progresos.getValue("P1-todo").estimado)
        // Y el estado se recuerda para pintarlo al momento la próxima vez.
        assertEquals(13, repo.ultimo!!.progresos.size)
        assertEquals(3, repo.ultimo!!.cuentas.size)
    }

    @Test
    fun elRitmoSaleDeLosMovimientosYDeLasFotosQueHayEnRoom() = runTest {
        sembrar()
        // La nómina tiene historial desde enero y ha crecido 600 € desde el 3 de julio; un movimiento borrado no cuenta.
        base.movimiento("nomina", "viejo", "2026-01-05", 100, categoria = null)
        base.movimiento("nomina", "ago", "2026-08-01", 100_000, categoria = null)
        base.movimiento("nomina", "sep", "2026-09-15", -40_000, categoria = null)
        base.movimiento("nomina", "borrado", "2026-09-20", 999_900, categoria = null)
        db.openHelper.writableDatabase.execSQL("UPDATE movements SET borrado = 1 WHERE id = 'borrado'")
        base.movimiento("casa", "viejo", "2026-02-01", -100, categoria = null)
        // El bróker no tiene ningún movimiento: no se sabe hasta dónde llega su historial.
        db.cartera().guardarFoto(FotoE("2026-07-03", 120_000, 0, 100_000, 20_000, 0, false))

        repo.guardar(objetivo("cuentas-p1", 800_000, Vista.P1, QueCuenta.CUENTAS))
        repo.guardar(objetivo("cartera-p1", 200_000, Vista.P1, QueCuenta.CARTERA))
        repo.guardar(objetivo("todo-p1", 2_000_000, Vista.P1, QueCuenta.TODO, fecha = LocalDate.of(2027, 10, 3)))
        repo.guardar(objetivo("cuentas-p2", 800_000, Vista.P2, QueCuenta.CUENTAS))
        repo.guardar(objetivo("todo-total", 9_000_000, Vista.TOTAL, QueCuenta.TODO))
        var progresos = progresos()

        // 600 € en tres meses: 200 € al mes. Faltan 3.000 €: 460 días, en enero de 2028.
        val cuentas = progresos.getValue("cuentas-p1").ritmo!!
        assertEquals(Dinero(20_000), cuentas.alMes)
        assertEquals(LocalDate.of(2026, 7, 3), cuentas.desde)
        assertEquals(Estimacion.Llega(YearMonth.of(2028, 1), aTiempo = null), cuentas.estimacion)
        // La cartera valía 1.000 € en la foto del 3 de julio y hoy 1.103,70 €: 34,57 € al mes.
        assertEquals(Dinero(3_457), progresos.getValue("cartera-p1").ritmo!!.alMes)
        // Todo: 703,70 € en tres meses. En un año, a ese ritmo, 2.791,85 €: de los 13.896,30 € que faltan, faltarían 11.104,45 €.
        val todo = progresos.getValue("todo-p1")
        assertEquals(Dinero(610_370), todo.hay)
        assertEquals(Dinero(23_457), todo.ritmo!!.alMes)
        assertEquals(Estimacion.NoLlega(Dinero(1_110_445)), todo.ritmo!!.estimacion)
        assertEquals(12, todo.plazo!!.meses)
        assertEquals(Dinero(115_803), todo.plazo!!.alMes)
        // Sin historial del bróker no se estima lo que lo cuenta.
        assertNull(progresos.getValue("cuentas-p2").ritmo)
        assertNull(progresos.getValue("todo-total").ritmo)

        // Si las participaciones de partida se cambian después de la foto, esa foto ya no sirve para comparar.
        val despues = RepositorioCartera(db, base.origen) { Instant.parse("2026-10-01T10:00:00Z").toEpochMilli() }
        despues.guardarParticipaciones(
            Participaciones(Persona.P1, isin, BigDecimal("10"), BigDecimal("81"), hoy.minusDays(200), OrigenParticipaciones.MANUAL),
        )
        progresos = progresos()
        assertNull(progresos.getValue("cartera-p1").ritmo)
        assertNull(progresos.getValue("todo-p1").ritmo)
        assertNotNull(progresos.getValue("cuentas-p1").ritmo)
    }

    @Test
    fun laPeticionDeUnObjetivoNuevoSeRecogeUnaSolaVez() {
        assertFalse(repo.tomarPeticionDeNuevo())
        repo.pedirNuevo()
        assertTrue(repo.tomarPeticionDeNuevo())
        assertFalse(repo.tomarPeticionDeNuevo())
    }
}
