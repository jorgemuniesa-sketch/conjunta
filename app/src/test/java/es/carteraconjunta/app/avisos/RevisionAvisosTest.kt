package es.carteraconjunta.app.avisos

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.DIA
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.DOMINGO
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.LUNES
import es.carteraconjunta.app.avisos.DatosDePrueba.Companion.MIERCOLES
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.MotivoLectura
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
import java.time.LocalDateTime

/** Cada regla de aviso, que el mismo aviso no se repite y que lo resuelto se retira. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RevisionAvisosTest {
    private val datos = DatosDePrueba()
    private var ahora = MIERCOLES
    private var emparejado = false
    private var ultimaSincronizacion = 0L
    private val publicados = ArrayList<List<Aviso>>()
    private val retirados = ArrayList<List<TipoAviso>>()
    private var yo: Persona? = Persona.P1
    private val revision = RevisionAvisos(
        datos.db,
        MemoriaAvisos(ApplicationProvider.getApplicationContext()),
        { emparejado },
        { ultimaSincronizacion },
        { ahora },
        { yo },
        { if (it == Persona.P1) "Ana" else "Luis" },
    )

    @After
    fun cerrar() = datos.close()

    private suspend fun revisar(puedeAvisar: Boolean = true): List<Aviso> =
        revision.revisar(puedeAvisar, { retirados += it }) { publicados += it }

    @Test
    fun permisoQueCaducaAvisaA14YA3DiasUnaVezCadaUno() = runTest {
        val hasta = MIERCOLES + 10 * DIA
        datos.cuenta("c1", banco = "Ibercaja", permisoHasta = hasta, alias = "Nómina")
        val primero = revisar().single() as Aviso.PermisoCaduca
        assertEquals("Nómina", primero.cuenta)
        assertEquals(10, primero.dias)
        assertEquals(emptyList<Aviso>(), revisar())

        ahora += DIA
        assertEquals(emptyList<Aviso>(), revisar())

        ahora = hasta - 2 * DIA
        val segundo = revisar().single() as Aviso.PermisoCaduca
        assertEquals(2, segundo.dias)
        assertEquals(emptyList<Aviso>(), revisar())
    }

    @Test
    fun permisoRenovadoVuelveAAvisarCuandoCaducaOtraVez() = runTest {
        datos.cuenta("c1", permisoHasta = MIERCOLES + 5 * DIA)
        assertEquals(1, revisar().size)
        val renovado = MIERCOLES + 90 * DIA
        datos.cuenta("c1", permisoHasta = renovado)
        assertEquals(emptyList<Aviso>(), revisar())
        ahora = renovado - 13 * DIA
        assertEquals(13, (revisar().single() as Aviso.PermisoCaduca).dias)
    }

    /**
     * Caso del arreglo: el aviso del permiso salía en los dos móviles con «pulsa Reconectar», y en el de quien no conectó
     * la cuenta empujaba a reconectarla allí. Ahora en ese móvil dice quién tiene que renovarlo; en el suyo, lo de siempre.
     */
    @Test
    fun elPermisoLoRenuevaQuienConectoLaCuentaEnSuMovil() = runTest {
        datos.cuenta("c1", alias = "Casa", permisoHasta = MIERCOLES + 10 * DIA, conectadaPor = "p2")
        datos.cuenta("c2", alias = "Broker", permisoHasta = MIERCOLES - DIA, conectadaPor = "p2")
        datos.cuenta("c3", alias = "Nómina", permisoHasta = MIERCOLES + 2 * DIA, conectadaPor = "p1")
        val avisos = revisar().associateBy { (it as? Aviso.PermisoCaduca)?.cuenta ?: (it as Aviso.CuentaCaducada).cuenta }
        assertEquals("Luis", (avisos.getValue("Casa") as Aviso.PermisoCaduca).renueva)
        assertEquals("Luis", (avisos.getValue("Broker") as Aviso.CuentaCaducada).renueva)
        assertNull((avisos.getValue("Nómina") as Aviso.PermisoCaduca).renueva)
        // Sin saber de quién es el móvil, como hasta ahora.
        assertNull((ReglasAvisos.cuentas(datos.db.bancos().leerCuentas(), MIERCOLES).first() as Aviso.PermisoCaduca).renueva)
    }

    @Test
    fun permisoLejanoOCuentaBorradaNoAvisan() = runTest {
        datos.cuenta("c1", permisoHasta = MIERCOLES + 30 * DIA)
        datos.cuenta("c2", permisoHasta = MIERCOLES + 2 * DIA, borrado = true)
        datos.cuenta("c3", permisoHasta = null)
        assertEquals(emptyList<Aviso>(), revisar())
    }

    @Test
    fun cuentaCaducadaOConErrorAvisaUnaVezYOtraSiVuelveAPasar() = runTest {
        datos.cuenta("c1", banco = "Trade Republic", estado = "caducada")
        datos.cuenta("c2", banco = "Ibercaja", estado = "error")
        val avisos = revisar()
        assertEquals(2, avisos.size)
        assertTrue(avisos.any { it is Aviso.CuentaCaducada && it.cuenta == "Trade Republic (Cuenta c1)" })
        assertTrue(avisos.any { it is Aviso.CuentaConError && it.cuenta == "Ibercaja (Cuenta c2)" })
        assertEquals(emptyList<Aviso>(), revisar())

        datos.cuenta("c2", banco = "Ibercaja", estado = "activa")
        assertEquals(emptyList<Aviso>(), revisar())
        datos.cuenta("c2", banco = "Ibercaja", estado = "error")
        assertTrue(revisar().single() is Aviso.CuentaConError)
    }

    @Test
    fun permisoVencidoSinMarcarCuentaComoCaducada() = runTest {
        datos.cuenta("c1", permisoHasta = MIERCOLES - DIA)
        assertTrue(revisar().single() is Aviso.CuentaCaducada)
    }

    @Test
    fun lecturaFallidaDosVecesSeguidasAvisaUnaVezPorRacha() = runTest {
        datos.cuenta("c1")
        datos.ejecucion("bancos", MIERCOLES - 3 * DIA, ok = true)
        datos.ejecucion("bancos", MIERCOLES - 2 * DIA, ok = false)
        assertEquals(emptyList<Aviso>(), revisar())

        datos.ejecucion("bancos", MIERCOLES - DIA, ok = false)
        assertEquals(2, (revisar().single() as Aviso.LecturasFallidas).veces)
        datos.ejecucion("bancos", MIERCOLES - 1, ok = false)
        assertEquals(emptyList<Aviso>(), revisar())

        // Una lectura buena corta la racha; dos fallos más vuelven a avisar.
        datos.ejecucion("bancos", MIERCOLES + 1, ok = true)
        assertEquals(emptyList<Aviso>(), revisar())
        datos.ejecucion("bancos", MIERCOLES + 2, ok = false)
        datos.ejecucion("bancos", MIERCOLES + 3, ok = false)
        assertEquals(2, (revisar().single() as Aviso.LecturasFallidas).veces)
    }

    @Test
    fun lasLecturasFallidasDicenElMotivoDeLaUltimaSinContarLoQueNoEsUnFallo() = runTest {
        datos.cuenta("c1")
        val limite = "Leídas 0 de 2 cuentas; 0 movimientos nuevos o cambiados.\n" +
            "Casa ···9999: quedaron páginas sin leer; la siguiente pasada vuelve a pedirla entera\n" +
            "Casa ···9999: El banco no permite más lecturas por ahora; se reintentará más tarde"
        datos.ejecucion("bancos", MIERCOLES - 2 * DIA, ok = false, nota = "Leídas 0 de 1 cuentas; 0 movimientos nuevos o cambiados.\nCasa ···9999: No se pudo conectar con Enable Banking (sin red)")
        datos.ejecucion("bancos", MIERCOLES - DIA, ok = false, nota = limite)
        val aviso = revisar().single() as Aviso.LecturasFallidas
        assertEquals(2, aviso.veces)
        assertEquals(MotivoLectura.LIMITE_BANCO, aviso.motivo)
        assertEquals("Casa ···9999", aviso.cuenta)
    }

    @Test
    fun unaPasadaCortadaPorUnErrorDeLaAppSeAvisaConSuMotivo() = runTest {
        datos.cuenta("c1")
        val error = "Leídas 0 de 1 cuentas; 0 movimientos nuevos o cambiados.\n" +
            "La pasada se cortó por un error inesperado; lo que faltaba se lee en la siguiente"
        datos.ejecucion("bancos", MIERCOLES - 2 * DIA, ok = false, nota = error)
        datos.ejecucion("bancos", MIERCOLES - DIA, ok = false, nota = error)
        val aviso = revisar().single() as Aviso.LecturasFallidas
        assertEquals(MotivoLectura.ERROR_INESPERADO, aviso.motivo)
        assertEquals(null, aviso.cuenta)
        assertEquals(
            "La lectura de los bancos ha fallado 2 veces seguidas. La lectura se cortó por un error de la app. Se vuelve a intentar en la siguiente.",
            Notificador(androidx.test.core.app.ApplicationProvider.getApplicationContext()).texto(aviso),
        )
    }

    @Test
    fun fallosDeOtrasTareasNoCuentan() = runTest {
        datos.ejecucion("precios", MIERCOLES - 2, ok = false)
        datos.ejecucion("precios", MIERCOLES - 1, ok = false)
        assertEquals(emptyList<Aviso>(), revisar())
    }

    @Test
    fun sinSincronizarTresDiasAvisaSoloSiEstanEmparejados() = runTest {
        ultimaSincronizacion = MIERCOLES - 8 * DIA
        assertEquals(emptyList<Aviso>(), revisar())

        emparejado = true
        assertEquals(8, (revisar().single() as Aviso.SinSincronizar).dias)
        ahora += DIA
        assertEquals(emptyList<Aviso>(), revisar())

        // Tras sincronizar, el plazo empieza de nuevo.
        ultimaSincronizacion = ahora
        assertEquals(emptyList<Aviso>(), revisar())
        ahora += 2 * DIA
        assertEquals(emptyList<Aviso>(), revisar())
        ahora += DIA
        assertEquals(3, (revisar().single() as Aviso.SinSincronizar).dias)
    }

    @Test
    fun sincronizacionRegistradaEnSyncRunsTambienCuenta() = runTest {
        emparejado = true
        ultimaSincronizacion = MIERCOLES - 30 * DIA
        datos.ejecucion("sincronizar", MIERCOLES - 2 * DIA, ok = true)
        datos.ejecucion("sincronizar", MIERCOLES - DIA, ok = false)
        assertEquals(emptyList<Aviso>(), revisar())
    }

    @Test
    fun emparejadosSinNingunaSincronizacionCuentaDesdeQueSeVio() = runTest {
        emparejado = true
        assertEquals(emptyList<Aviso>(), revisar())
        ahora += 2 * DIA
        assertEquals(emptyList<Aviso>(), revisar())
        ahora += DIA
        assertEquals(3, (revisar().single() as Aviso.SinSincronizar).dias)
    }

    @Test
    fun resumenSemanalDelLunesEnLaVistaTotal() = runTest {
        // El domingo, con el día a medias, todavía no.
        ahora = DOMINGO
        datos.cuenta("p1", titular = "p1")
        datos.cuenta("p2", titular = "p2")
        datos.cuenta("conj", titular = "conjunta")
        datos.movimiento("p1", "m1", "2026-09-28", 250_000, "nomina")
        datos.movimiento("p2", "m2", "2026-10-02", -4_550, "supermercado")
        datos.movimiento("conj", "m3", "2026-10-04", -1_000, "restaurantes")
        // Ni traspasos ni inversión cuentan como gasto; ni lo de fuera de la semana ni lo borrado.
        datos.movimiento("p1", "m4", "2026-09-30", -50_000, "traspaso")
        datos.movimiento("conj", "m5", "2026-09-30", 50_000, "traspaso")
        datos.movimiento("p2", "m6", "2026-10-01", -10_000, "inversion")
        datos.movimiento("p1", "m7", "2026-09-27", -99_999, "compras")
        datos.movimiento("p1", "m8", "2026-10-03", -77_777, "compras", borrado = true)
        assertEquals(emptyList<Aviso>(), revisar())

        // El lunes, tras la lectura de la mañana, el de la semana que acabó el domingo.
        ahora = LUNES
        val resumen = revisar().single() as Aviso.ResumenSemanal
        assertEquals(LocalDate.parse("2026-09-28"), resumen.desde)
        assertEquals(LocalDate.parse("2026-10-04"), resumen.hasta)
        assertEquals(Dinero(250_000), resumen.ingresos)
        assertEquals(Dinero(5_550), resumen.gastos)
        assertEquals(Dinero(244_450), resumen.ahorro)
        assertEquals(emptyList<Aviso>(), revisar())

        // El martes no se repite.
        ahora += DIA
        assertEquals(emptyList<Aviso>(), revisar())
    }

    /** Sin haber leído los bancos en toda la semana, «0 € de gastos» sería mentira. */
    @Test
    fun sinLeerLosBancosEnLaSemanaNoHayResumen() = runTest {
        ahora = LUNES
        datos.cuenta("p1", titular = "p1", ultimaLectura = LUNES - 20 * DIA)
        assertTrue(revisar().none { it is Aviso.ResumenSemanal })
        // Con una leída, sí.
        ahora += 1
        datos.cuenta("conj", titular = "conjunta", ultimaLectura = LUNES - DIA)
        assertTrue(revisar().any { it is Aviso.ResumenSemanal })
    }

    @Test
    fun resumenElLunesDespuesDeLaLecturaDeLaMananaYSiNoSePudoElMartes() {
        val semana = LocalDate.parse("2026-09-28")..LocalDate.parse("2026-10-04")
        assertEquals(semana, ReglasAvisos.semanaDelResumen(LocalDateTime.parse("2026-10-05T09:30")))
        assertEquals(semana, ReglasAvisos.semanaDelResumen(LocalDateTime.parse("2026-10-06T20:00")))
        // Ni el lunes antes de la lectura de la mañana, ni el domingo a medias, ni el miércoles.
        assertNull(ReglasAvisos.semanaDelResumen(LocalDateTime.parse("2026-10-05T07:00")))
        assertNull(ReglasAvisos.semanaDelResumen(LocalDateTime.parse("2026-10-04T21:00")))
        assertNull(ReglasAvisos.semanaDelResumen(LocalDateTime.parse("2026-10-07T09:30")))
    }

    @Test
    fun sinCuentasNoHayResumen() = runTest {
        ahora = LUNES
        assertEquals(emptyList<Aviso>(), revisar())
    }

    @Test
    fun conAvisosDesactivadosNoSePublicaNadaNiSeDaPorAvisado() = runTest {
        datos.cuenta("c1", estado = "error")
        assertEquals(emptyList<Aviso>(), revisar(puedeAvisar = false))
        assertEquals(emptyList<List<Aviso>>(), publicados)
        assertTrue(revisar(puedeAvisar = true).single() is Aviso.CuentaConError)
        assertEquals(1, publicados.size)
    }

    @Test
    fun alResolverseLoAvisadoSeRetiraSuNotificacion() = runTest {
        datos.cuenta("c1", estado = "error")
        assertTrue(revisar().single() is Aviso.CuentaConError)
        // Sigue habiendo una cuenta con error: su notificación no se toca. De lo demás no hay nada que avisar.
        assertEquals(
            listOf(TipoAviso.PERMISO, TipoAviso.LECTURAS, TipoAviso.SINCRONIZAR, TipoAviso.NOTIFICACIONES, TipoAviso.CUADRAR),
            retirados.last(),
        )

        // La cuenta vuelve a leerse: se retira también la suya. El resumen y el aviso de prueba no se retiran nunca.
        datos.cuenta("c1", estado = "activa")
        assertEquals(emptyList<Aviso>(), revisar())
        assertEquals(
            listOf(TipoAviso.PERMISO, TipoAviso.CUENTA, TipoAviso.LECTURAS, TipoAviso.SINCRONIZAR, TipoAviso.NOTIFICACIONES, TipoAviso.CUADRAR),
            retirados.last(),
        )
    }

    @Test
    fun loResueltoSeRetiraAunqueLosAvisosEstenDesactivados() = runTest {
        emparejado = true
        ultimaSincronizacion = MIERCOLES - 8 * DIA
        assertTrue(revisar().single() is Aviso.SinSincronizar)
        assertFalse(TipoAviso.SINCRONIZAR in retirados.last())

        ultimaSincronizacion = ahora
        assertEquals(emptyList<Aviso>(), revisar(puedeAvisar = false))
        assertTrue(TipoAviso.SINCRONIZAR in retirados.last())
    }

    @Test
    fun unAvisoNuevoSePublicaConLoQueSigueVigenteDeSuTipo() = runTest {
        datos.cuenta("c1", alias = "Nómina", permisoHasta = MIERCOLES + 12 * DIA)
        datos.cuenta("c2", alias = "Conjunta", permisoHasta = MIERCOLES + 18 * DIA)
        datos.cuenta("c3", alias = "Antigua", estado = "error")
        assertEquals(2, revisar().size)
        assertEquals(2, publicados.single().size)

        // A los siete días la segunda cuenta ya está en los 14: solo ella es nueva, pero la notificación de permisos
        // sustituye a la anterior y lleva también la primera, que sigue pendiente. La de la cuenta con error no cambia.
        // Siete días y no cinco para caer en miércoles: el lunes y el martes saldría además el resumen de la semana, que
        // es otro aviso.
        ahora += 7 * DIA
        val nuevo = revisar().single() as Aviso.PermisoCaduca
        assertEquals("Conjunta", nuevo.cuenta)
        val permisos = publicados.last().map { it as Aviso.PermisoCaduca }
        assertEquals(listOf("Nómina" to 5, "Conjunta" to 11), permisos.map { it.cuenta to it.dias })

        // Sin nada nuevo no se vuelve a publicar.
        assertEquals(emptyList<Aviso>(), revisar())
        assertEquals(2, publicados.size)
    }

    @Test
    fun cadaRevisionQuedaEnSyncRunsSinContenido() = runTest {
        datos.cuenta("c1", banco = "Ibercaja", estado = "error")
        revisar()
        revisar(puedeAvisar = false)
        assertEquals(2, datos.contar("sync_runs", "kind = 'avisos'"))
        assertEquals(0, datos.contar("sync_runs", "kind = 'avisos' AND note LIKE '%Ibercaja%'"))
    }
}
