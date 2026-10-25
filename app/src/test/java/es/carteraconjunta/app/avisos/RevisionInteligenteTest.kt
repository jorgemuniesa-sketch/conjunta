package es.carteraconjunta.app.avisos

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.MIERCOLES
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.AvisoInteligente.CargoRepetido
import es.carteraconjunta.core.avisos.AvisoInteligente.GastoFueraDeLoNormal
import es.carteraconjunta.core.avisos.AvisoInteligente.PresupuestoAlcanzado
import es.carteraconjunta.core.avisos.TipoInteligente
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/**
 * La revisión de los avisos inteligentes sobre Room: tras una lectura con movimientos nuevos salen los avisos que
 * tocan, una sola vez y con el tope del día; no salen con su interruptor apagado, ni de movimientos viejos, ni al
 * restaurar una copia o llegar el historial de una cuenta. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RevisionInteligenteTest {
    private val contexto = ApplicationProvider.getApplicationContext<Application>()
    private val datos = DatosDePrueba()
    private val memoria = MemoriaInteligente(contexto)
    private val ajustes = AjustesInteligentes(contexto)
    private var ahora = MIERCOLES
    private val hoy = LocalDate.parse("2026-10-07")

    private class Publicado(val id: Int, val titulo: String, val texto: String)

    private val sueltos = mutableListOf<Publicado>()
    private var mas: List<String>? = null
    private var dejaPublicar = true

    private val publicador = object : PublicadorInteligente {
        override fun suelto(id: Int, titulo: String, texto: String): Boolean {
            if (dejaPublicar) sueltos += Publicado(id, titulo, texto)
            return dejaPublicar
        }

        override fun mas(id: Int, lineas: List<String>): Boolean {
            if (dejaPublicar) mas = lineas
            return dejaPublicar
        }
    }

    private val revision = RevisionInteligente(datos.db, memoria, ajustes, { Persona.P1 }, { ahora }) { cuentas ->
        TextosInteligentes(contexto, cuentas, Persona.P1) { if (it == Persona.P1) "Ana" else "Luis" }
    }

    @After
    fun cerrar() = datos.close()

    private suspend fun revisar(puedeAvisar: Boolean = true) = revision.revisar(puedeAvisar, publicador)

    private var n = 0

    private fun gasto(cuenta: String, fecha: LocalDate, centimos: Long, texto: String, categoria: String? = "supermercado") =
        datos.movimiento(cuenta, "n${n++}", fecha.toString(), -centimos, categoria, texto)

    /** La cuenta de casa con la compra de cada semana de los seis meses anteriores (lo normal, unos 44 €). */
    private suspend fun casaConHistoria() {
        datos.cuenta("casa", banco = "Ibercaja", titular = "conjunta", alias = "Cuenta de casa")
        (6L downTo 1L).map { YearMonth.from(hoy).minusMonths(it) }.forEachIndexed { i, mes ->
            listOf(3, 10, 17, 24).forEachIndexed { j, dia ->
                gasto("casa", mes.atDay(dia), 4_000L + ((i * 7 + j * 3) % 10) * 100, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
            }
        }
        // La primera revisión no avisa: lo que hay ya estaba.
        val primera = revisar()
        assertTrue(primera.sueltos.isEmpty())
        assertTrue(sueltos.isEmpty())
    }

    @Test
    fun trasUnaLecturaSaleCadaAvisoUnaSolaVez() = runTest {
        casaConHistoria()
        gasto("casa", hoy, 16_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
        gasto("casa", hoy.minusDays(1), 3_785, "LIDL SUPERMERCADOS")
        gasto("casa", hoy, 3_785, "LIDL SUPERMERCADOS")

        val r = revisar()
        assertEquals(listOf(CargoRepetido::class, GastoFueraDeLoNormal::class), r.sueltos.map { it::class })
        assertEquals(listOf("Cargo repetido", "Gasto fuera de lo normal"), sueltos.map { it.titulo })
        assertEquals(
            "Lidl Supermercados ha cobrado 2 veces 37,85\u00A0€ en Cuenta de casa, el 6\u00A0oct 2026 y el 7\u00A0oct 2026.",
            sueltos[0].texto,
        )
        assertEquals(
            "160,00\u00A0€ en Mercadona Avda. Goya, desde Cuenta de casa. Lo normal ahí son unos 44,00\u00A0€.",
            sueltos[1].texto,
        )
        // Cada aviso con su notificación.
        assertEquals(2, sueltos.map { it.id }.toSet().size)

        // Otra revisión sin nada nuevo no repite nada; con un tercer cargo igual, tampoco.
        assertTrue(revisar().sueltos.isEmpty())
        gasto("casa", hoy, 3_785, "LIDL SUPERMERCADOS")
        assertTrue(revisar().sueltos.isEmpty())
        assertEquals(2, sueltos.size)
    }

    @Test
    fun conSuInterruptorApagadoNoSale() = runTest {
        casaConHistoria()
        ajustes.activar(TipoInteligente.FUERA_DE_LO_NORMAL, false)
        gasto("casa", hoy, 16_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
        assertTrue(revisar().sueltos.isEmpty())
        // Y al volver a encenderlo no avisa de lo que ya se miró.
        ajustes.activar(TipoInteligente.FUERA_DE_LO_NORMAL, true)
        assertTrue(revisar().sueltos.isEmpty())
        assertTrue(sueltos.isEmpty())
    }

    @Test
    fun deMovimientosDeHaceMasDeTresDiasNoSale() = runTest {
        casaConHistoria()
        gasto("casa", hoy.minusDays(4), 16_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
        assertTrue(revisar().sueltos.isEmpty())
    }

    @Test
    fun alRestaurarUnaCopiaNoSaleNada() = runTest {
        casaConHistoria()
        // Restaurar sustituye las filas: llegan como nuevas, también las de estos días.
        gasto("casa", hoy, 16_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
        memoria.olvidarMarca()
        val r = revisar()
        assertTrue(r.sueltos.isEmpty())
        assertTrue(sueltos.isEmpty())
        // Lo que llega después sí avisa.
        gasto("casa", hoy, 17_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
        assertEquals(1, revisar().sueltos.size)
    }

    @Test
    fun elHistorialDeUnaCuentaQueLlegaAlEmparejarNoAvisa() = runTest {
        casaConHistoria()
        // La cuenta de Ana llega entera del otro móvil, con un presupuesto ya pasado y gastos de estos días.
        datos.cuenta("ana", titular = "p1", alias = "Cuenta de Ana")
        (6L downTo 1L).map { YearMonth.from(hoy).minusMonths(it) }.forEach { mes ->
            (1..4).forEach { gasto("ana", mes.atDay(it * 6), 1_000, "FARMACIA PASEO SAGASTA", "salud") }
        }
        gasto("ana", hoy, 30_000, "FARMACIA PASEO SAGASTA", "salud")
        datos.insertar(
            "budgets",
            mapOf(
                "id" to "total:salud:2026-10", "scope" to "total", "category" to "salud", "amount_cents" to 5_000L,
                "desde" to "2026-10", "actualizado_en" to 1L, "origen" to DatosDePrueba.ORIGEN, "borrado" to false,
            ),
        )
        val r = revisar()
        assertTrue(r.sueltos.isEmpty())
        assertTrue(r.callados.any { it is PresupuestoAlcanzado })
        assertTrue(sueltos.isEmpty())
        // El presupuesto quedó dicho: no sale con lo siguiente.
        gasto("ana", hoy, 900, "FARMACIA PASEO SAGASTA", "salud")
        assertTrue(revisar().sueltos.none { it is PresupuestoAlcanzado })
    }

    @Test
    fun deLasCuentasDeLaOtraPersonaSoloConTodas() = runTest {
        casaConHistoria()
        datos.cuenta("luis", titular = "p2", alias = "Cuenta de Luis")
        (6L downTo 1L).map { YearMonth.from(hoy).minusMonths(it) }.forEach { mes ->
            (1..4).forEach { gasto("luis", mes.atDay(it * 6), 1_000, "FARMACIA PASEO SAGASTA", "salud") }
        }
        revisar()
        gasto("luis", hoy, 30_000, "FARMACIA PASEO SAGASTA", "salud")
        assertTrue(revisar().sueltos.isEmpty())

        ajustes.todasLasCuentas = true
        gasto("luis", hoy, 31_000, "FARMACIA PASEO SAGASTA", "salud")
        assertEquals("luis", (revisar().sueltos.single() as GastoFueraDeLoNormal).cuentaId)
        assertTrue(sueltos.single().texto.contains("desde Cuenta de Luis"))
    }

    @Test
    fun comoMuchoTresAlDiaYLosDemasJuntos() = runTest {
        casaConHistoria()
        listOf("LIDL SUPERMERCADOS", "ALDI SUPERMERCADOS", "EROSKI CENTER", "CONSUM MERCADO", "BONPREU CENTRE").forEach { tienda ->
            gasto("casa", hoy.minusDays(1), 2_500, tienda)
            gasto("casa", hoy, 2_500, tienda)
        }
        val r = revisar()
        assertEquals(3, r.sueltos.size)
        assertEquals(2, r.juntos.size)
        assertEquals(3, sueltos.size)
        assertEquals(2, mas?.size)
        assertTrue(mas.orEmpty().all { it.startsWith("Cargo repetido: 25,00\u00A0€ en ") })

        // Lo que llega después ese día va al mismo «Y N avisos más».
        gasto("casa", hoy.minusDays(1), 2_600, "CARREFOUR EXPRESS")
        gasto("casa", hoy, 2_600, "CARREFOUR EXPRESS")
        assertEquals(1, revisar().juntos.size)
        assertEquals(3, mas?.size)
        assertEquals(3, sueltos.size)

        // Al día siguiente, otra vez caben tres.
        ahora += 24L * 60 * 60 * 1000
        gasto("casa", hoy, 2_700, "DIA SUPERMERCADO")
        gasto("casa", hoy.plusDays(1), 2_700, "DIA SUPERMERCADO")
        assertEquals(1, revisar().sueltos.size)
        assertEquals(4, sueltos.size)
    }

    @Test
    fun loQueAunNoTieneCategoriaEsperaALaSiguiente() = runTest {
        casaConHistoria()
        gasto("casa", hoy, 16_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA", categoria = null)
        assertTrue(revisar().sueltos.isEmpty())
        // Ya categorizado (el recálculo llega después), sí avisa.
        datos.sql.execSQL("UPDATE movements SET category = 'supermercado' WHERE category IS NULL")
        assertEquals(1, revisar().sueltos.size)
    }

    @Test
    fun siLosRecibosOcultosNoSeLeenNoSeQuedaConElTurno() = runTest {
        // Caso: `shared_settings` no se llega a leer. Antes, la revisión esperaba sin fin con el turno cogido, y con ella
        // la diaria de avisos y cada recálculo. Ahora no revisa, no mueve la marca y suelta el turno.
        casaConHistoria()
        val marca = memoria.marca
        gasto("casa", hoy, 16_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
        val atascada = RevisionInteligente(
            datos.db, memoria, ajustes, { Persona.P1 }, { ahora },
            ocultos = { kotlinx.coroutines.awaitCancellation() },
            esperaOcultosMs = 50,
        ) { cuentas -> TextosInteligentes(contexto, cuentas, Persona.P1) { if (it == Persona.P1) "Ana" else "Luis" } }
        assertTrue(atascada.revisar(true, publicador).sueltos.isEmpty())
        assertFalse(turnoDeAvisos.isLocked)
        assertEquals(marca, memoria.marca)
        // La siguiente, con los recibos leídos, ve el gasto.
        assertEquals(1, revisar().sueltos.size)
    }

    @Test
    fun siAndroidNoDejaAvisarNoSeDaNadaPorVisto() = runTest {
        casaConHistoria()
        gasto("casa", hoy, 16_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
        assertTrue(revisar(puedeAvisar = false).sueltos.isEmpty())
        assertEquals(1, revisar().sueltos.size)
    }

    @Test
    fun conLasNotificacionesDeVerdadDiscretasODetalladas() = runTest {
        shadowOf(contexto).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val gestor = contexto.getSystemService(NotificationManager::class.java)
        val notificador = Notificador(contexto)
        val deVerdad = object : PublicadorInteligente {
            override fun suelto(id: Int, titulo: String, texto: String) = notificador.publicarInteligente(id, titulo, texto)
            override fun mas(id: Int, lineas: List<String>) = notificador.publicarMas(id, lineas)
        }
        casaConHistoria()
        gasto("casa", hoy, 16_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
        revision.revisar(true, deVerdad)
        val n = shadowOf(gestor).allNotifications.single()
        assertEquals("Gasto fuera de lo normal", n.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertTrue(n.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString().contains("160,00\u00A0€"))
        // Con el móvil bloqueado: «Hay un aviso nuevo» y nada más.
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        val publica = checkNotNull(n.publicVersion).extras
        assertEquals("Hay un aviso nuevo", publica.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
        assertNull(publica.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT))
        assertFalse(publica.toString().contains("160"))

        // Con el detalle encendido, entera.
        Preferencias(contexto).avisosConDetalle = true
        gasto("casa", hoy, 17_000, "COMPRA TARJ. 1234 MERCADONA AVDA. GOYA")
        revision.revisar(true, deVerdad)
        val detallada = shadowOf(gestor).allNotifications.first { it.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString().contains("170,00\u00A0€") }
        assertEquals(Notification.VISIBILITY_PUBLIC, detallada.visibility)
        assertEquals(Notificador.CANAL_DETALLE, detallada.channelId)
        assertNull(detallada.publicVersion)
        // Tocarla abre la app.
        assertTrue(shadowOf(detallada.contentIntent).isActivity)
    }
}
