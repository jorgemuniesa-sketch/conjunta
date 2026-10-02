package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.MarcaDeAgua
import es.carteraconjunta.core.sincronizacion.ResultadoSincronizacion
import es.carteraconjunta.core.sincronizacion.Rol
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Desemparejar un móvil: olvida al otro y deja de pasar cambios con él, sin borrar datos ni claves de bancos. Dos
 * móviles enteros (Room y secretos en memoria) emparejados por un canal en memoria. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DesemparejarTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()

    @After
    fun cerrar() {
        a.cerrar()
        b.cerrar()
    }

    private fun emparejarYSincronizar() {
        val (ca, cb) = CanalEnCola.par(ConexionNearby.MAXIMO_BYTES)
        val (ra, rb) = enParalelo(
            { ca.cerrar(); cb.cerrar() },
            {
                a.sincronizador.emparejar(ca, Rol.INICIADOR) { true }
                a.sincronizador.sincronizar(ca, Rol.INICIADOR, Via.NEARBY, ConexionNearby.MAXIMO_MENSAJE)
            },
            {
                b.sincronizador.emparejar(cb, Rol.RESPONDEDOR) { true }
                b.sincronizador.sincronizar(cb, Rol.RESPONDEDOR, Via.NEARBY, ConexionNearby.MAXIMO_MENSAJE)
            },
        )
        ra.getOrThrow()
        rb.getOrThrow()
    }

    private fun directa(): Pair<Result<ResultadoSincronizacion>, Result<ResultadoSincronizacion>> {
        val (ca, cb) = CanalEnCola.par(Int.MAX_VALUE)
        return enParalelo(
            { ca.cerrar(); cb.cerrar() },
            { a.sincronizador.sincronizar(ca, Rol.RESPONDEDOR, Via.WIFI) },
            { b.sincronizador.sincronizar(cb, Rol.INICIADOR, Via.WIFI) },
        )
    }

    private fun datos(m: Movil) = TABLAS_SINCRONIZADAS.associateWith { m.volcar(it) }

    /** Los dos móviles emparejados, con datos, claves y sesiones, y ya sincronizados también por el buzón. */
    private fun emparejadosYAlDia() {
        a.insertar("plans", filaInventada(a, "plans", 1, 5_000, a.id))
        b.insertar("funds", filaInventada(b, "funds", 2, 6_000, b.id))
        a.secretos.guardar(mapOf("eb.p1.app_id" to "app-inventada", "eb.p1.pkcs8" to "clave-inventada"))
        b.secretos.guardar("sesion.ibercaja", "sesion-inventada")
        emparejarYSincronizar()
        repeat(3) {
            a.sincronizador.porBuzon(servicio)
            b.sincronizador.porBuzon(servicio)
        }
    }

    @Test
    fun desemparejarOlvidaAlOtroMovilYNoBorraDatosNiClaves() {
        emparejadosYAlDia()
        assertTrue(a.emparejados.emparejado)
        assertNotNull(a.emparejados.claveDe(b.id))
        assertNotEquals(MarcaDeAgua(), a.emparejados.marcaDeAgua(b.id))
        assertNotNull(a.emparejados.estadoBuzon.leer())
        assertNotNull(a.sincronizador.ultima.value)
        assertTrue(a.sincronizador.buzon.value.ultimaBien > 0)
        val antes = datos(a)
        val vueltas = a.sincronizador.emparejamientos.value

        a.sincronizador.desemparejar()

        // Como antes de emparejar: ni el otro móvil, ni la clave, ni lo recibido de él, ni lo recordado del buzón.
        assertFalse(a.emparejados.emparejado)
        assertNull(a.emparejados.idOtro())
        assertNull(a.emparejados.claveDe(b.id))
        assertEquals(MarcaDeAgua(), a.emparejados.marcaDeAgua(b.id))
        assertNull(a.emparejados.estadoBuzon.leer())
        assertTrue(a.secretos.claves().none { it.startsWith("local.sinc.") })
        assertNull(a.sincronizador.ultima.value)
        assertEquals(EstadoPasadaBuzon(false, 0L, null), a.sincronizador.buzon.value)
        assertEquals(vueltas + 1, a.sincronizador.emparejamientos.value)

        // Los datos, las claves de los bancos y las sesiones se quedan: las de este móvil y las que llegaron del otro.
        assertEquals(antes, datos(a))
        assertEquals("clave-inventada", a.secretos.leer("eb.p1.pkcs8"))
        assertEquals("sesion-inventada", a.secretos.leer("sesion.ibercaja"))
        // Y en el otro móvil no cambia nada.
        assertTrue(b.emparejados.emparejado)
        assertEquals(antes, datos(b))
        assertEquals("clave-inventada", b.secretos.leer("eb.p1.pkcs8"))
    }

    @Test
    fun unMovilDesemparejadoYaNoPasaCambiosNiPorElBuzonNiDirectamente() {
        emparejadosYAlDia()
        a.sincronizador.desemparejar()
        val antes = datos(a)
        val subidas = servicio.subidas

        a.insertar("plans", filaInventada(a, "plans", 7, 9_000, a.id))
        b.insertar("funds", filaInventada(b, "funds", 8, 9_500, b.id))

        // Por el buzón, A ni mira ni sube. B sigue dejando su bloque, que A ya no puede leer.
        assertNull(a.sincronizador.porBuzon(servicio))
        assertEquals(subidas, servicio.subidas)
        b.sincronizador.porBuzon(servicio)
        assertNull(a.sincronizador.porBuzon(servicio))

        // Directamente, A no reconoce a B y B se entera de que ya no están emparejados.
        val (ra, rb) = directa()
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.OtroMovilDesconocido)
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.OtroMovilDesconocido)

        assertEquals(antes.getValue("funds"), a.volcar("funds"))
        assertEquals(1, b.volcar("plans").size)
    }

    @Test
    fun trasVolverAEmparejarTodoVuelveAViajarEnLosDosSentidos() {
        emparejadosYAlDia()
        a.sincronizador.desemparejar()
        a.insertar("plans", filaInventada(a, "plans", 7, 9_000, a.id))
        b.insertar("funds", filaInventada(b, "funds", 8, 9_500, b.id))

        emparejarYSincronizar()

        assertTrue(a.emparejados.emparejado)
        assertEquals(datos(a), datos(b))
        assertEquals(2, a.volcar("funds").size)
        assertEquals(2, b.volcar("plans").size)
        // Con la clave nueva el buzón es otro, y también funciona.
        a.insertar("plans", filaInventada(a, "plans", 9, 9_900, a.id))
        repeat(3) {
            a.sincronizador.porBuzon(servicio)
            b.sincronizador.porBuzon(servicio)
        }
        assertEquals(datos(a), datos(b))
        assertEquals(2, servicio.buzones)
    }

    @Test
    fun conUnaSincronizacionEnMarchaNoSeDesemparejaAMedias() {
        emparejadosYAlDia()
        val dentro = CountDownLatch(1)
        val salir = CountDownLatch(1)
        // Como una sincronización que tarda: nadie más puede entrar mientras dura.
        val ocupada = thread {
            a.sincronizador.enExclusiva(0) {
                dentro.countDown()
                salir.await(30, TimeUnit.SECONDS)
            }
        }
        try {
            assertTrue(dentro.await(10, TimeUnit.SECONDS))
            assertThrows(SincronizacionOcupada::class.java) { a.sincronizador.desemparejar() }
            // No ha cambiado nada: sigue emparejado y con su estado.
            assertTrue(a.emparejados.emparejado)
            assertNotNull(a.sincronizador.ultima.value)
        } finally {
            salir.countDown()
            ocupada.join(10_000)
        }
        // Cuando termina, esperando un poco sí se puede.
        a.sincronizador.desemparejar(esperaMs = 5_000)
        assertFalse(a.emparejados.emparejado)
    }

    @Test
    fun desemparejarUnMovilSinEmparejarNoRompeNada() {
        a.insertar("plans", filaInventada(a, "plans", 1, 5_000, a.id))
        a.secretos.guardar("eodhd.token", "token-inventado")
        a.sincronizador.desemparejar()
        assertFalse(a.emparejados.emparejado)
        assertEquals(1, a.volcar("plans").size)
        assertEquals("token-inventado", a.secretos.leer("eodhd.token"))
    }
}
