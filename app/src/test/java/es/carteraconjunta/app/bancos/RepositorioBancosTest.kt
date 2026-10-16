package es.carteraconjunta.app.bancos

import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CuentaBanco
import es.carteraconjunta.core.banco.ImporteJson
import es.carteraconjunta.core.banco.LectorCuenta
import es.carteraconjunta.core.banco.NormalizarMovimientos
import es.carteraconjunta.core.banco.ParteJson
import es.carteraconjunta.core.banco.SaldoCuenta
import es.carteraconjunta.core.banco.SesionBanco
import es.carteraconjunta.core.banco.TransaccionBanco
import es.carteraconjunta.core.banco.VentanaBajas
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioBancosTest {

    private val e = Entorno()
    private val dao = e.db.bancos()

    @After
    fun cerrar() = e.close()

    private fun sesion(id: String, banco: String = "Ibercaja") =
        SesionBanco(id, banco, "ES", Instant.parse("2027-03-31T10:00:00Z"), emptyList())

    private fun cuenta(uid: String, hash: String = "hash-inventado") =
        CuentaBanco(uid, hash, "ES0099990000110000004321", "Titular Inventado", "Cuenta de prueba", null, "EUR")

    private fun mov(id: String, centimos: Long, descripcion: String = "COMPRA", cuenta: String = "cta-1") = Movimiento(
        cuenta, id, LocalDate.of(2026, 9, 28), Dinero(centimos), descripcion, "TIENDA INVENTADA",
        OrigenMovimiento.BANCO, null, null, null,
    )

    @Test
    fun guardarDosVecesNoDuplicaNiReescribe() = runTest {
        val lista = listOf(mov("er:1", -4567), mov("er:2", 200000), mov("h:abc", -150))
        assertEquals(3, e.repo.guardarMovimientos("cta-1", lista))
        val antes = dao.movimientosDeCuenta("cta-1")
        assertEquals(0, e.repo.guardarMovimientos("cta-1", lista))
        val despues = dao.movimientosDeCuenta("cta-1")
        assertEquals(3, despues.size)
        // Sin cambios no se vuelve a sellar: no genera tráfico de sincronización.
        assertEquals(antes, despues)
        assertTrue(despues.all { it.source == "banco" && it.origen == Entorno.ORIGEN })
    }

    @Test
    fun unCambioDelBancoConservaCategoriaYPar() = runTest {
        e.repo.guardarMovimientos("cta-1", listOf(mov("er:1", -4567)))
        // El módulo de movimientos categoriza y enlaza un traspaso.
        val categorizado = dao.movimientosDeCuenta("cta-1").single().copy(category = "supermercado", categorySource = "manual", pairId = "par-1")
        dao.guardarMovimientos(listOf(categorizado))

        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(mov("er:1", -4570, "COMPRA CORREGIDA"))))
        val fila = dao.movimientosDeCuenta("cta-1").single()
        assertEquals(-4570L, fila.amountCents)
        assertEquals("COMPRA CORREGIDA", fila.description)
        assertEquals("supermercado", fila.category)
        assertEquals("manual", fila.categorySource)
        assertEquals("par-1", fila.pairId)
        assertTrue(fila.actualizadoEn > categorizado.actualizadoEn)
    }

    @Test
    fun descripcionYContraparteVaciasDelBancoNoBorranLasDelCsv() = runTest {
        // Trade Republic: el banco solo da fecha e importe.
        val sinTexto = mov("tx:1", -5000, descripcion = "").copy(contraparte = null)
        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(sinTexto)))
        // El CSV de Trade Republic completa el concepto y la contraparte.
        val completado = dao.movimientosDeCuenta("cta-1").single().copy(description = "Plan de inversión", counterparty = "ETF INVENTADO")
        dao.guardarMovimientos(listOf(completado))

        // La siguiente lectura vuelve a traerlo sin texto: no se toca.
        assertEquals(0, e.repo.guardarMovimientos("cta-1", listOf(sinTexto)))
        assertEquals(completado, dao.movimientosDeCuenta("cta-1").single())

        // Si el banco corrige el importe, se actualiza el importe y se conserva el texto.
        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(sinTexto.copy(importe = Dinero(-5001)))))
        with(dao.movimientosDeCuenta("cta-1").single()) {
            assertEquals(-5001L, amountCents)
            assertEquals("Plan de inversión", description)
            assertEquals("ETF INVENTADO", counterparty)
        }

        // Si el banco sí trae texto, manda el del banco.
        e.repo.guardarMovimientos("cta-1", listOf(sinTexto.copy(importe = Dinero(-5001), descripcion = "TEXTO DEL BANCO", contraparte = "OTRA")))
        with(dao.movimientosDeCuenta("cta-1").single()) {
            assertEquals("TEXTO DEL BANCO", description)
            assertEquals("OTRA", counterparty)
        }
    }

    @Test
    fun respetaLosMovimientosBorrados() = runTest {
        e.repo.guardarMovimientos("cta-1", listOf(mov("er:1", -4567)))
        val borrado = dao.movimientosDeCuenta("cta-1").single().copy(borrado = true)
        dao.guardarMovimientos(listOf(borrado))
        assertEquals(0, e.repo.guardarMovimientos("cta-1", listOf(mov("er:1", -9999))))
        assertEquals(borrado, dao.movimientosDeCuenta("cta-1").single())
    }

    /** Ventana de bajas de una lectura completa del 2 de octubre: se pidió desde el 22 de septiembre. */
    private val ventana = VentanaBajas(LocalDate.of(2026, 9, 25), LocalDate.of(2026, 10, 2))

    /** Movimiento sin `entry_reference`: su identificador es el hash de sus datos, como lo calcula la lectura. */
    private fun sinReferencia(
        fecha: String,
        centimos: Long,
        descripcion: String = "COMPRA",
        contraparte: String? = "TIENDA INVENTADA",
        n: Int = 1,
        cuenta: String = "cta-1",
    ): Movimiento {
        val dia = LocalDate.parse(fecha)
        val id = NormalizarMovimientos.idPorHash(dia, Dinero(centimos), descripcion, contraparte, n)
        return Movimiento(cuenta, id, dia, Dinero(centimos), descripcion, contraparte, OrigenMovimiento.BANCO, null, null, null)
    }

    private suspend fun fila(id: String, cuenta: String = "cta-1") = dao.movimientosDeCuenta(cuenta).single { it.id == id }

    private suspend fun vivos(cuenta: String = "cta-1") = dao.movimientosDeCuenta(cuenta).filter { !it.borrado }

    @Test
    fun unaLecturaCompletaDaDeBajaSoloLoQueElBancoYaNoDevuelveDentroDeLaVentana() = runTest {
        val seQueda = sinReferencia("2026-09-30", -1000)
        val seVa = sinReferencia("2026-09-29", -2000, "PAGO")
        val conReferencia = mov("er:1", -3000)
        // El 24 queda en el margen del principio de la ventana, que no se toca.
        val antiguo = sinReferencia("2026-09-24", -4000, "ANTIGUO")
        assertEquals(4, e.repo.guardarMovimientos("cta-1", listOf(seQueda, seVa, conReferencia, antiguo)))
        // Uno que no vino del banco, aunque su identificador parezca de hash.
        dao.guardarMovimientos(listOf(fila(seVa.id).copy(id = "h:del-csv", source = "csv")))
        val antes = dao.movimientosDeCuenta("cta-1").associateBy { it.id }

        // El banco ya solo devuelve uno.
        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(seQueda), ventana))
        val despues = dao.movimientosDeCuenta("cta-1").associateBy { it.id }
        with(despues.getValue(seVa.id)) {
            assertTrue(borrado)
            assertEquals(Entorno.ORIGEN, origen)
            assertTrue(actualizadoEn > antes.getValue(seVa.id).actualizadoEn)
        }
        // Ni lo que tiene referencia del banco, ni lo de fuera de la ventana, ni lo que no vino del banco.
        listOf(seQueda.id, "er:1", antiguo.id, "h:del-csv").forEach { assertEquals(antes.getValue(it), despues.getValue(it)) }

        // Repetir la lectura no escribe nada.
        assertEquals(0, e.repo.guardarMovimientos("cta-1", listOf(seQueda), ventana))
        assertEquals(despues, dao.movimientosDeCuenta("cta-1").associateBy { it.id })
    }

    @Test
    fun laDescripcionNuevaLlegaAlReleerSinDuplicarNiDarDeBaja() = runTest {
        // Lo guardado por una versión anterior: solo el concepto, con su línea repetida y la referencia.
        val transaccion = TransaccionBanco(
            importe = ImporteJson("EUR", "20.00"), indicador = "CRDT", status = "BOOK", fechaContable = "2026-09-30",
            debtor = ParteJson("ANA GIL"), concepto = listOf("BIZUM DE ANA GIL", "0034600000000"),
        )
        val antes = NormalizarMovimientos.normalizar("cta-1", listOf(transaccion)).single()
            .let { it.copy(descripcion = "BIZUM DE ANA GIL 0034600000000") }
        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(antes)))
        // La lectura de ahora, con la nota del banco: mismo identificador, descripción nueva.
        val ahora = NormalizarMovimientos.normalizar("cta-1", listOf(transaccion.copy(nota = JsonPrimitive("Cena del viernes")))).single()
        assertEquals(antes.id, ahora.id)
        assertEquals("BIZUM DE ANA GIL · Cena del viernes", ahora.descripcion)
        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(ahora), ventana))
        val vivos = vivos()
        assertEquals(1, vivos.size)
        assertEquals("BIZUM DE ANA GIL · Cena del viernes", vivos.single().description)
        // Y la siguiente lectura igual ya no escribe nada.
        assertEquals(0, e.repo.guardarMovimientos("cta-1", listOf(ahora), ventana))
    }

    @Test
    fun sinVentanaNoSeDaDeBajaNada() = runTest {
        val uno = sinReferencia("2026-09-30", -1000)
        val otro = sinReferencia("2026-09-29", -2000, "PAGO")
        e.repo.guardarMovimientos("cta-1", listOf(uno, otro))
        // Una lectura cortada o el historial: no se sabe si lo que falta ha desaparecido o no ha llegado.
        assertEquals(0, e.repo.guardarMovimientos("cta-1", listOf(uno)))
        assertEquals(2, vivos().size)
    }

    @Test
    fun elMovimientoCorregidoHeredaLaCategoriaAManoYElConceptoDelCsv() = runTest {
        // Trade Republic: el banco solo da fecha e importe.
        val viejo = sinReferencia("2026-09-28", -5000, "", null)
        e.repo.guardarMovimientos("cta-1", listOf(viejo))
        // El CSV completa el concepto y alguien le pone la categoría a mano.
        dao.guardarMovimientos(
            listOf(
                fila(viejo.id).copy(
                    description = "Plan de inversión", counterparty = "ETF INVENTADO",
                    category = "inversion", categorySource = "manual",
                ),
            ),
        )

        // El banco lo pasa al día siguiente: llega con otro identificador y el antiguo ya no viene.
        val nuevo = sinReferencia("2026-09-29", -5000, "", null)
        assertEquals(2, e.repo.guardarMovimientos("cta-1", listOf(nuevo), ventana))
        assertTrue(fila(viejo.id).borrado)
        with(vivos().single()) {
            assertEquals(nuevo.id, id)
            assertEquals("2026-09-29", date)
            assertEquals("Plan de inversión", description)
            assertEquals("ETF INVENTADO", counterparty)
            assertEquals("inversion", category)
            assertEquals("manual", categorySource)
            assertNull(pairId)
        }
        assertEquals(0, e.repo.guardarMovimientos("cta-1", listOf(nuevo), ventana))
    }

    @Test
    fun unaCategoriaAutomaticaNoSeHereda() = runTest {
        val viejo = sinReferencia("2026-09-28", -5000, "COMPRA SUPER", "SUPER INVENTADO")
        e.repo.guardarMovimientos("cta-1", listOf(viejo))
        dao.guardarMovimientos(listOf(fila(viejo.id).copy(category = "supermercado", categorySource = "regla", pairId = "par-1")))

        val nuevo = sinReferencia("2026-09-29", -5000, "COMPRA SUPER", "SUPER INVENTADO")
        assertEquals(2, e.repo.guardarMovimientos("cta-1", listOf(nuevo), ventana))
        // Llega sin categoría, como cualquier movimiento nuevo: se la pone el módulo de movimientos al recalcular.
        with(vivos().single()) {
            assertEquals(nuevo.id, id)
            assertNull(category)
            assertNull(categorySource)
            assertNull(pairId)
        }
    }

    @Test
    fun unMovimientoDadoDeBajaQueElBancoVuelveADevolverSeRecuperaConSuCategoria() = runTest {
        val uno = sinReferencia("2026-09-30", -1000)
        val otro = sinReferencia("2026-09-29", -2000, "PAGO")
        e.repo.guardarMovimientos("cta-1", listOf(uno, otro))
        dao.guardarMovimientos(listOf(fila(otro.id).copy(category = "hogar", categorySource = "manual")))
        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(uno), ventana))
        assertEquals(listOf(uno.id), vivos().map { it.id })

        // Si el banco lo vuelve a devolver (le faltó en una respuesta), vuelve con lo que tenía.
        assertEquals(1, e.repo.guardarMovimientos("cta-1", listOf(uno, otro), ventana))
        with(fila(otro.id)) {
            assertFalse(borrado)
            assertEquals("hogar", category)
            assertEquals("manual", categorySource)
        }
        assertEquals(0, e.repo.guardarMovimientos("cta-1", listOf(uno, otro), ventana))
    }

    @Test
    fun losDosMovilesLleganALoMismoLeanComoLean() = runTest {
        val antes = listOf(
            sinReferencia("2026-09-29", -2340, "FERRETERIA"), mov("er:1", -6000),
            sinReferencia("2026-09-30", -150, "CAFE", n = 1), sinReferencia("2026-09-30", -150, "CAFE", n = 2),
        )
        // El banco pasa la ferretería al día 30 y deja un solo café.
        val despues = listOf(
            sinReferencia("2026-09-30", -2340, "FERRETERIA"), mov("er:1", -6000),
            sinReferencia("2026-09-30", -150, "CAFE", n = 1),
        )
        fun contenido(filas: List<MovimientoE>) = filas.map { it.copy(actualizadoEn = 0, origen = "") }

        Entorno().use { otro ->
            // Los dos tenían lo mismo guardado y la misma categoría puesta a mano.
            for (movil in listOf(e, otro)) {
                movil.repo.guardarMovimientos("cta-1", antes, ventana)
                val ferreteria = movil.db.bancos().movimientosDeCuenta("cta-1").single { it.id == antes.first().id }
                movil.db.bancos().guardarMovimientos(listOf(ferreteria.copy(category = "hogar", categorySource = "manual")))
            }
            // Este móvil lee una vez; el otro, dos veces y con los movimientos en otro orden.
            assertEquals(3, e.repo.guardarMovimientos("cta-1", despues, ventana))
            assertEquals(3, otro.repo.guardarMovimientos("cta-1", despues.reversed(), ventana))
            assertEquals(0, otro.repo.guardarMovimientos("cta-1", despues, ventana))

            val aqui = dao.movimientosDeCuenta("cta-1")
            assertEquals(contenido(aqui), contenido(otro.db.bancos().movimientosDeCuenta("cta-1")))
            assertEquals(3, aqui.count { !it.borrado })
            assertEquals(2, aqui.count { it.borrado })
            assertEquals("hogar", aqui.single { !it.borrado && it.amountCents == -2340L }.category)
        }
    }

    @Test
    fun unaLecturaCortadaGuardaLoQueLlegoPeroNoCuentaComoLeida() = runTest {
        val id = e.repo.guardarCuentaConectada(sesion("s-1"), cuenta("uid-1"), Persona.P1, emptyList())
        fun lectura(completa: Boolean, vararg movimientos: Movimiento) = LectorCuenta.Lectura(
            saldo = SaldoCuenta(Dinero(123456), "EUR", "ITBD", LocalDate.of(2026, 10, 2)),
            movimientos = movimientos.toList(),
            peticiones = 2,
            completa = completa,
            desde = LocalDate.of(2026, 9, 22),
            hasta = LocalDate.of(2026, 10, 2),
        )
        val uno = sinReferencia("2026-09-30", -1000, cuenta = id)
        val otro = sinReferencia("2026-09-29", -2000, "PAGO", cuenta = id)
        val tercero = sinReferencia("2026-10-01", -3000, "RECIBO", cuenta = id)
        assertEquals(2, e.repo.guardarLectura(id, lectura(true, uno, otro)))
        val leida = dao.cuenta(id)!!.lastSync!!
        dao.guardarCuenta(dao.cuenta(id)!!.copy(balanceCents = 1L))

        // Se cortó: llega un movimiento nuevo y falta uno de los guardados, que puede estar en la página que no se leyó.
        assertEquals(1, e.repo.guardarLectura(id, lectura(false, uno, tercero)))
        with(dao.cuenta(id)!!) {
            assertEquals(leida, lastSync)
            assertEquals(123456L, balanceCents)
            assertEquals("activa", status)
        }
        assertEquals(3, vivos(id).size)

        // La lectura entera sí cuenta: avanza la última lectura y da de baja el que el banco ya no devuelve.
        assertEquals(1, e.repo.guardarLectura(id, lectura(true, uno, tercero)))
        assertTrue(dao.cuenta(id)!!.lastSync!! > leida)
        assertEquals(setOf(uno.id, tercero.id), vivos(id).map { it.id }.toSet())
    }

    @Test
    fun muchosMovimientosEnUnaLecturaNoPasanDelLimiteDeSqlite() = runTest {
        val lista = (1..1500).map { mov("er:$it", -it.toLong()) }
        assertEquals(1500, e.repo.guardarMovimientos("cta-1", lista))
        assertEquals(0, e.repo.guardarMovimientos("cta-1", lista))
    }

    @Test
    fun reconectarEmparejaPorHashYConservaAliasYTitular() = runTest {
        val id = e.repo.guardarCuentaConectada(sesion("s-1"), cuenta("uid-1"), Persona.P1, listOf("Psu-Ip-Address"))
        assertEquals(RepositorioBancos.idDeHash("hash-inventado"), id)
        e.repo.cambiarAlias(id, "  Casa  ")
        e.repo.cambiarTitular(id, Titular.P2)
        e.repo.marcarEstado(id, EstadoCuenta.CADUCADA)

        val otra = e.repo.guardarCuentaConectada(sesion("s-2"), cuenta("uid-2"), Persona.P2, emptyList())
        assertEquals(id, otra)
        val filas = dao.leerCuentas()
        assertEquals(1, filas.size)
        with(filas.single()) {
            assertEquals("Casa", alias)
            assertEquals("p2", owner)
            assertEquals("p2", connectedBy)
            assertEquals("activa", status)
            assertEquals("4321", ibanLast4)
            assertEquals("Cuenta de prueba", name)
            assertEquals("[]", psuHeaders)
            assertEquals(Instant.parse("2027-03-31T10:00:00Z").toEpochMilli(), consentUntil)
        }
    }

    @Test
    fun titularPorDefecto() = runTest {
        val ibercaja = e.repo.guardarCuentaConectada(sesion("s-1"), cuenta("u-1", "h-1"), Persona.P1, emptyList())
        val tr = e.repo.guardarCuentaConectada(sesion("s-2", "Trade Republic"), cuenta("u-2", "h-2"), Persona.P2, emptyList())
        assertEquals("conjunta", dao.cuenta(ibercaja)!!.owner)
        assertEquals("p2", dao.cuenta(tr)!!.owner)
    }

    @Test
    fun aliasVacioQuitaElAliasYNoSeReescribeSiNoCambia() = runTest {
        val id = e.repo.guardarCuentaConectada(sesion("s-1"), cuenta("uid-1"), Persona.P1, emptyList())
        e.repo.cambiarAlias(id, "Casa")
        val antes = dao.cuenta(id)!!
        e.repo.cambiarAlias(id, "Casa")
        e.repo.cambiarTitular(id, Titular.CONJUNTA)
        assertEquals(antes, dao.cuenta(id))
        e.repo.cambiarAlias(id, "   ")
        assertNull(dao.cuenta(id)!!.alias)
    }

    @Test
    fun lasSesionesVanAlAlmacenCifradoConPrefijoSesion() {
        val sesion = SesionCuenta("id-secreto-inventado", Instant.parse("2027-03-31T10:00:00Z"), Persona.P1, "uid-1", "Ibercaja", "ES")
        e.sesiones.guardar("cta-1", sesion)
        assertEquals(setOf("sesion.cta-1"), e.secretos.claves())
        val leida = e.sesiones.leer("cta-1")!!
        assertEquals("id-secreto-inventado", leida.sessionId)
        assertEquals("uid-1", leida.uid)
        assertEquals(Persona.P1, leida.conectadaPor)
        assertTrue("id-secreto-inventado" !in leida.toString())
        // Viaja al otro móvil; la autorización pendiente, no.
        e.sesiones.guardarPendiente(AutorizacionPendiente("state-inventado", Persona.P1, "Ibercaja", "ES", emptyList(), 1))
        assertEquals(setOf("sesion.cta-1"), e.secretos.compartidos().keys)
    }

    /**
     * Cada lectura poda `sync_runs`: se va lo de más de un año, de todos los tipos, salvo la última fila buena y la
     * última fallida de cada tipo (los avisos las buscan aunque sean antiguas). Lo reciente se queda.
     */
    @Test
    fun registrarUnaLecturaBorraLasDeMasDeUnAno() = runTest {
        val dia = 24L * 60 * 60 * 1000
        val hoy = e.t
        val viejas = listOf(
            EjecucionE(kind = TIPO_EJECUCION, startedAt = hoy - 400 * dia, ok = true, note = "Leídas 1 de 1 cuentas; 0 movimientos nuevos o cambiados."),
            EjecucionE(kind = TIPO_EJECUCION, startedAt = hoy - 380 * dia, ok = false, note = "vieja fallida"),
            EjecucionE(kind = TIPO_EJECUCION, startedAt = hoy - 370 * dia, ok = false, note = "la última fallida, de hace más de un año"),
            EjecucionE(kind = "precios", startedAt = hoy - 500 * dia, ok = true, note = "precios viejos"),
            EjecucionE(kind = "precios", startedAt = hoy - 450 * dia, ok = true, note = "la última de precios"),
            EjecucionE(kind = TIPO_EJECUCION, startedAt = hoy - 300 * dia, ok = true, note = "de hace diez meses"),
        )
        viejas.forEach { dao.registrar(it) }

        e.repo.registrar(hoy, true, "Leídas 1 de 1 cuentas; 2 movimientos nuevos o cambiados.")

        val quedan = e.db.query(androidx.sqlite.db.SimpleSQLiteQuery("SELECT note FROM sync_runs ORDER BY started_at")).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        assertEquals(
            listOf(
                "la última de precios",
                "la última fallida, de hace más de un año",
                "de hace diez meses",
                "Leídas 1 de 1 cuentas; 2 movimientos nuevos o cambiados.",
            ),
            quedan,
        )
    }

    @Test
    fun elHistorialSoloTraeLasLecturasDeBancosDesdeLaFecha() = runTest {
        val hoy = e.t
        dao.registrar(EjecucionE(kind = TIPO_EJECUCION, startedAt = hoy - 100, ok = true, note = "todas"))
        dao.registrar(EjecucionE(kind = TIPO_EJECUCION_CUENTA, startedAt = hoy - 50, ok = false, note = "una"))
        dao.registrar(EjecucionE(kind = "precios", startedAt = hoy - 10, ok = true, note = "precios"))
        dao.registrar(EjecucionE(kind = TIPO_EJECUCION, startedAt = hoy - 10_000, ok = true, note = "antigua"))
        assertEquals(listOf("una", "todas"), e.repo.lecturasDesde(hoy - 1_000).first().map { it.note })
    }
}
