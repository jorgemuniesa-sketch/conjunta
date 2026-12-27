package es.carteraconjunta.app.avisos

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.DIA
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.MIERCOLES
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.ORIGEN
import es.carteraconjunta.app.sincronizacion.MotivoFallo
import es.carteraconjunta.app.sincronizacion.UltimaSincronizacion
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.Atasco
import kotlinx.coroutines.async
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

/**
 * Los avisos del estado de los móviles: la sincronización atascada, la cuenta que nadie lee, las notificaciones de
 * Trade Republic que dejan de llegar y la cartera por cuadrar, con el tope del día. Datos inventados (Ana y Luis).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EstadoAvisosTest {
    private val datos = DatosDePrueba()
    private var ahora = MIERCOLES
    private var emparejado = true
    private var ultimaBien = MIERCOLES - DIA
    private var intento: UltimaSincronizacion? = null
    private var lector: EstadoLector? = null
    private var libres = Int.MAX_VALUE
    private var gastados = 0
    private val publicados = ArrayList<List<Aviso>>()
    private val retirados = ArrayList<List<TipoAviso>>()
    private val memoria = MemoriaAvisos(ApplicationProvider.getApplicationContext())
    private val revision = RevisionAvisos(
        datos.db,
        memoria,
        { emparejado },
        { ultimaBien },
        { ahora },
        { Persona.P1 },
        { if (it == Persona.P1) "Ana" else "Luis" },
        ultimoIntento = { intento },
        versionApp = "1.0.42",
        lector = { lector },
        tope = object : TopeDelDia {
            override fun libres() = libres - gastados
            override fun gastar(cuantos: Int) {
                gastados += cuantos
            }
        },
    )

    @After
    fun cerrar() = datos.close()

    private suspend fun revisar(): List<Aviso> = revision.revisar(true, { retirados += it }) { publicados += it }

    private fun fallo(motivo: MotivoFallo, cuando: Long = ahora - 60_000, suya: String? = null) {
        intento = UltimaSincronizacion(cuando, Via.WIFI, false, 0, 0, motivo, suya)
    }

    @Test
    fun otraVersionAvisaUnaVezEnLugarDeLosDiasSinSincronizar() = runTest {
        ultimaBien = MIERCOLES - 5 * DIA
        fallo(MotivoFallo.VERSION, suya = "1.0.40")
        val aviso = revisar().single() as Aviso.SincronizacionAtascada
        assertEquals(Atasco.VERSION, aviso.atasco)
        assertEquals("Luis", aviso.otro)
        assertEquals("1.0.40", aviso.suVersion)
        // Este móvil va por delante: es Luis quien tiene que actualizar.
        assertTrue(aviso.comparada!! > 0)

        // Cada turno de la wifi vuelve a fallar igual: no se repite.
        ahora += DIA
        fallo(MotivoFallo.VERSION, suya = "1.0.40")
        assertEquals(emptyList<Aviso>(), revisar())

        // Un intento que no llega a conectar no lo resuelve: la notificación sigue.
        fallo(MotivoFallo.CONEXION)
        assertEquals(emptyList<Aviso>(), revisar())
        assertTrue(TipoAviso.SINCRONIZAR !in retirados.last())

        // En cuanto se sincronizan bien, se retira.
        ultimaBien = ahora
        intento = UltimaSincronizacion(ahora, Via.WIFI, true, 3, 2)
        assertEquals(emptyList<Aviso>(), revisar())
        assertTrue(TipoAviso.SINCRONIZAR in retirados.last())
    }

    @Test
    fun laHoraDeUnMovilYSinEmparejarNada() = runTest {
        fallo(MotivoFallo.RELOJ)
        assertEquals(Atasco.RELOJ, (revisar().single() as Aviso.SincronizacionAtascada).atasco)

        emparejado = false
        assertEquals(emptyList<Aviso>(), revisar())
        assertTrue(TipoAviso.SINCRONIZAR in retirados.last())
    }

    @Test
    fun unaCuentaQueNadieLeeDiceQuienTieneQueLeerla() = runTest {
        datos.cuenta("c1", alias = "Casa", conectadaPor = "p2", ultimaLectura = MIERCOLES - 3 * DIA)
        datos.cuenta("c2", alias = "Nómina", conectadaPor = "p1", ultimaLectura = MIERCOLES - 2 * DIA)
        datos.cuenta("c3", alias = "Al día", ultimaLectura = MIERCOLES - DIA)
        // La caducada ya tiene su aviso, que dice cómo se arregla.
        datos.cuenta("c4", alias = "Vieja", estado = "caducada", ultimaLectura = MIERCOLES - 9 * DIA)
        val avisos = revisar()
        val sinLeer = avisos.filterIsInstance<Aviso.CuentaSinLeer>().associateBy { it.cuenta }
        assertEquals(setOf("Casa", "Nómina"), sinLeer.keys)
        assertEquals("Luis", sinLeer.getValue("Casa").lee)
        assertEquals(3, sinLeer.getValue("Casa").dias)
        assertNull(sinLeer.getValue("Nómina").lee)
        assertEquals(1, avisos.count { it is Aviso.CuentaCaducada })

        // Se lee una: su aviso se resuelve; la otra sigue sin repetirse.
        datos.cuenta("c1", alias = "Casa", conectadaPor = "p2", ultimaLectura = MIERCOLES)
        assertEquals(emptyList<Aviso>(), revisar())
        assertEquals(1, revision.candidatos(ahora).count { it is Aviso.CuentaSinLeer })
    }

    private fun movimientoSinTexto(id: String, fecha: String) = datos.insertar(
        "movements",
        mapOf(
            "account_id" to "tr", "id" to id, "date" to fecha, "amount_cents" to -1_250L, "description" to "",
            "counterparty" to null, "source" to "banco", "category" to null, "category_source" to null, "pair_id" to null,
            "actualizado_en" to 1_000L, "origen" to ORIGEN, "borrado" to false,
        ),
    )

    @Test
    fun notificacionesDeTradeRepublicQueDejanDeLlegar() = runTest {
        datos.cuenta("tr", banco = "Trade Republic", titular = "p1", ultimaLectura = MIERCOLES - 3_600_000)
        movimientoSinTexto("m1", "2026-10-04")
        movimientoSinTexto("m2", "2026-10-06")
        // El permiso se vio dado hace una semana; la última leída, el viernes 2: desde entonces, dos pagos sin concepto.
        memoria.lectorDesde(true, MIERCOLES - 7 * DIA)
        lector = EstadoLector(permiso = true, ultimaLeida = MIERCOLES - 5 * DIA)
        val aviso = revisar().single() as Aviso.NotificacionesParadas
        assertEquals(5, aviso.dias)
        assertEquals(2, aviso.sinConcepto)
        assertEquals(TipoAviso.NOTIFICACIONES, publicados.last().single().tipo)

        // Llega una notificación: se retira.
        lector = EstadoLector(permiso = true, ultimaLeida = ahora - 60_000)
        assertEquals(emptyList<Aviso>(), revisar())
        assertTrue(TipoAviso.NOTIFICACIONES in retirados.last())

        // Sin permiso, esto no avisa: la pantalla de notificaciones ya dice que están desactivadas.
        lector = EstadoLector(permiso = false, ultimaLeida = MIERCOLES - 5 * DIA)
        assertEquals(emptyList<Aviso>(), revisar())
    }

    @Test
    fun laCarteraPorCuadrarAvisaSoloASuPersona() = runTest {
        datos.insertar(
            "holdings",
            mapOf(
                "person" to "p1", "isin" to "IE00BK5BQT80", "shares" to "10", "avg_price" to "90", "as_of" to "2026-09-01",
                "source" to "manual", "actualizado_en" to 1_000L, "origen" to ORIGEN, "borrado" to false,
            ),
        )
        for ((id, fecha) in listOf("a" to "2026-09-08", "b" to "2026-09-15", "c" to "2026-09-22")) {
            datos.insertar(
                "purchases",
                mapOf(
                    "movement_id" to id, "person" to "p1", "isin" to "IE00BK5BQT80", "plan_id" to "plan", "date" to fecha,
                    "amount_cents" to 5_000L, "price" to "100", "price_date" to fecha, "shares" to "0.5", "assigned_by" to "plan",
                    "actualizado_en" to 1_000L, "origen" to ORIGEN, "borrado" to false,
                ),
            )
        }
        val aviso = revisar().single() as Aviso.CarteraPorCuadrar
        assertEquals(Persona.P1, aviso.persona)
        assertEquals(LocalDate.parse("2026-09-01"), aviso.desde)
        assertEquals(3, aviso.compras)
        assertEquals(emptyList<Aviso>(), revisar())

        // Tras cuadrar, se retira.
        datos.insertar(
            "share_checks",
            mapOf(
                "person" to "p1", "isin" to "IE00BK5BQT80", "date" to "2026-10-06", "shares" to "11.5", "avg_price" to null,
                "actualizado_en" to 1_000L, "origen" to ORIGEN, "borrado" to false,
            ),
        )
        assertEquals(emptyList<Aviso>(), revisar())
        assertTrue(TipoAviso.CUADRAR in retirados.last())
    }

    @Test
    fun losDelEstadoRespetanElTopeDelDiaYEsperanAMañana() = runTest {
        // Un aviso del día libre: sale el más importante (la sincronización) y la cuenta sin leer espera.
        libres = 1
        fallo(MotivoFallo.RELOJ)
        datos.cuenta("c1", alias = "Casa", ultimaLectura = MIERCOLES - 3 * DIA)
        assertTrue(revisar().single() is Aviso.SincronizacionAtascada)
        assertEquals(1, gastados)

        // Mañana hay sitio otra vez: sale la que esperaba.
        gastados = 0
        ahora += DIA
        assertTrue(revisar().single() is Aviso.CuentaSinLeer)

        // Lo de los permisos sale aunque no quede sitio, y lleva con él lo de su tipo.
        gastados = 1
        datos.cuenta("c2", alias = "Nómina", estado = "error")
        datos.cuenta("c3", alias = "Broker", ultimaLectura = ahora - 4 * DIA)
        val avisos = revisar()
        assertEquals(setOf("Nómina", "Broker"), avisos.map { (it as? Aviso.CuentaConError)?.cuenta ?: (it as Aviso.CuentaSinLeer).cuenta }.toSet())
        assertEquals(1, gastados)
    }

    private suspend fun alAtascarse(): Aviso? = revision.revisarAtasco(true) { publicados += it }

    @Test
    fun elAtascoSeAvisaEnElMomentoUnaVezYLaRevisionDiariaNoLoRepite() = runTest {
        // Antes de fallar no hay nada que decir, y lo de los días sin sincronizar espera a la revisión diaria.
        ultimaBien = MIERCOLES - 5 * DIA
        assertNull(alAtascarse())
        assertTrue(publicados.isEmpty())

        fallo(MotivoFallo.VERSION, suya = "1.0.40")
        assertTrue(alAtascarse() is Aviso.SincronizacionAtascada)
        assertEquals(1, publicados.size)
        assertEquals(1, gastados)
        // El turno siguiente de la wifi vuelve a fallar igual: nada nuevo.
        assertNull(alAtascarse())
        assertEquals(emptyList<Aviso>(), revisar())
        assertEquals(1, publicados.size)
    }

    @Test
    fun elAtascoEnElMomentoRespetaElTopeDelDia() = runTest {
        libres = 0
        fallo(MotivoFallo.RELOJ)
        assertNull(alAtascarse())
        assertTrue(publicados.isEmpty())
        // Mañana, con sitio, lo da la revisión diaria: no se había dado por avisado.
        libres = 1
        ahora += DIA
        assertTrue(revisar().single() is Aviso.SincronizacionAtascada)
    }

    @Test
    fun elSincronizadorLlamaAlAvisoSoloConLosFallosQueNoSeArreglanSolos() {
        val movil = es.carteraconjunta.app.sincronizacion.Movil("movil-a")
        try {
            var llamadas = 0
            val sincronizador = es.carteraconjunta.app.sincronizacion.Sincronizador(
                movil.datos, movil.emparejados, { movil.id }, { 1L }, alAtascarse = { llamadas++ },
            )
            sincronizador.anotarFallo(Via.WIFI, java.io.IOException("se cortó"))
            assertEquals(0, llamadas)
            sincronizador.anotarFallo(Via.WIFI, es.carteraconjunta.core.sincronizacion.ErrorSincronizacion.RelojMalPuesto())
            sincronizador.anotarFallo(Via.NEARBY, es.carteraconjunta.core.sincronizacion.ErrorSincronizacion.VersionDistinta(10, 9, "1.0.40"))
            assertEquals(2, llamadas)
        } finally {
            movil.cerrar()
        }
    }

    /** Caso del arreglo: una revisión inteligente y la diaria a la vez podían ver las dos el mismo hueco del tope. */
    @Test
    fun lasRevisionesVanDeUnaEnUnaConElTurnoDeAvisos() = kotlinx.coroutines.runBlocking {
        turnoDeAvisos.lock()
        val enMarcha = async(kotlinx.coroutines.Dispatchers.Default) { revisar() }
        kotlinx.coroutines.delay(300)
        assertFalse(enMarcha.isCompleted)
        turnoDeAvisos.unlock()
        enMarcha.await()
        assertTrue(enMarcha.isCompleted)
    }
}
