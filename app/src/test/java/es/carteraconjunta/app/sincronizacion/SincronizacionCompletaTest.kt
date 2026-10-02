package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.ResultadoSincronizacion
import es.carteraconjunta.core.sincronizacion.Rol
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Emparejar y sincronizar dos móviles enteros (Room y secretos en memoria) por un canal en memoria, sin red. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SincronizacionCompletaTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")

    @After
    fun cerrar() {
        a.cerrar()
        b.cerrar()
    }

    private fun emparejarYSincronizar(coincideA: Boolean = true, coincideB: Boolean = true): Pair<Result<ResultadoSincronizacion>, Result<ResultadoSincronizacion>> {
        val (ca, cb) = CanalEnCola.par(ConexionNearby.MAXIMO_BYTES)
        return enParalelo(
            { ca.cerrar(); cb.cerrar() },
            {
                a.sincronizador.emparejar(ca, Rol.INICIADOR) { coincideA }
                a.sincronizador.sincronizar(ca, Rol.INICIADOR, Via.NEARBY, ConexionNearby.MAXIMO_MENSAJE)
            },
            {
                b.sincronizador.emparejar(cb, Rol.RESPONDEDOR) { coincideB }
                b.sincronizador.sincronizar(cb, Rol.RESPONDEDOR, Via.NEARBY, ConexionNearby.MAXIMO_MENSAJE)
            },
        )
    }

    /** Sincronización por "wifi": mismo protocolo, otro tamaño de mensaje. B inicia, como si tuviera el id menor. */
    private fun sincronizar(): Pair<ResultadoSincronizacion, ResultadoSincronizacion> {
        val (ca, cb) = CanalEnCola.par(Int.MAX_VALUE)
        val (ra, rb) = enParalelo(
            { ca.cerrar(); cb.cerrar() },
            { a.sincronizador.sincronizar(ca, Rol.RESPONDEDOR, Via.WIFI) },
            { b.sincronizador.sincronizar(cb, Rol.INICIADOR, Via.WIFI) },
        )
        return ra.getOrThrow() to rb.getOrThrow()
    }

    private fun mismosDatos() {
        for (tabla in TABLAS_SINCRONIZADAS) assertEquals(tabla, a.volcar(tabla), b.volcar(tabla))
    }

    @Test
    fun emparejarPasaLasClavesYLosDatosYLuegoSoloLoQueCambia() {
        a.insertar("plans", filaInventada(a, "plans", 1, 5_000, a.id))
        a.secretos.guardar(mapOf("eb.p1.app_id" to "app-inventada", "eb.p1.pkcs8" to "clave-inventada"))
        for (n in 1..300) b.insertar("movements", filaInventada(b, "movements", n, 4_000L + n, b.id))
        b.secretos.guardar("sesion.ibercaja", "sesion-inventada")

        val (ra, rb) = emparejarYSincronizar()
        val resultadoA = ra.getOrThrow()
        rb.getOrThrow()
        assertEquals(1, resultadoA.enviados)
        assertEquals(300, resultadoA.recibidos)
        mismosDatos()
        assertEquals("clave-inventada", b.secretos.leer("eb.p1.pkcs8"))
        assertEquals("sesion-inventada", a.secretos.leer("sesion.ibercaja"))
        assertEquals(b.id, a.emparejados.idOtro())
        assertEquals(a.id, b.emparejados.idOtro())
        assertEquals(a.emparejados.claveDe(b.id), b.emparejados.claveDe(a.id))
        assertTrue(a.sincronizador.ultima.value!!.ok)

        // Un cambio en B (categoría puesta a mano, más reciente) llega a A en la siguiente.
        val cambiado = filaInventada(b, "movements", 7, 9_000, b.id) + mapOf("category" to "Restaurantes", "category_source" to "manual")
        b.insertar("movements", cambiado)
        val (sa, _) = sincronizar()
        assertEquals(1, sa.cambiados)
        mismosDatos()
        assertEquals("Restaurantes", a.volcar("movements").first { it["id"] == cambiado["id"] }["category"])

        // Sincronizar otra vez seguida no cambia nada.
        val (sa2, sb2) = sincronizar()
        assertEquals(0, sa2.cambiados)
        assertEquals(0, sb2.cambiados)
        mismosDatos()
    }

    @Test
    fun cambiosCruzadosYBorradosAcabanIgualEnLosDos() {
        emparejarYSincronizar().first.getOrThrow()
        a.insertar("category_rules", filaInventada(a, "category_rules", 1, 10_000, a.id))
        b.insertar("category_rules", filaInventada(b, "category_rules", 1, 11_000, b.id, borrado = true))
        a.insertar("funds", filaInventada(a, "funds", 2, 12_000, a.id))
        b.insertar("funds", filaInventada(b, "funds", 2, 11_500, b.id))
        sincronizar()
        mismosDatos()
        assertEquals(1L, a.volcar("category_rules").single()[COL_BORRADO])
        assertEquals(a.id, b.volcar("funds").single()[COL_ORIGEN])
    }

    @Test
    fun siUnoDiceQueNoCoincideNoSeEmparejaNada() {
        val (ra, rb) = emparejarYSincronizar(coincideB = false)
        assertTrue(ra.exceptionOrNull() is ErrorSincronizacion.Cancelado)
        assertTrue(rb.exceptionOrNull() is ErrorSincronizacion.Cancelado)
        assertNull(a.emparejados.idOtro())
        assertNull(b.emparejados.idOtro())
        assertFalse(b.emparejados.emparejado)
    }

    @Test
    fun unMovilNoEmparejadoNoPuedeSincronizar() {
        emparejarYSincronizar().first.getOrThrow()
        val intruso = Movil("movil-c")
        try {
            intruso.insertar("people", filaInventada(intruso, "people", 1, 99_000, intruso.id))
            val (ca, cc) = CanalEnCola.par(Int.MAX_VALUE)
            val (ra, rc) = enParalelo(
                { ca.cerrar(); cc.cerrar() },
                { a.sincronizador.sincronizar(ca, Rol.RESPONDEDOR, Via.WIFI) },
                { intruso.sincronizador.sincronizar(cc, Rol.INICIADOR, Via.WIFI) },
            )
            assertTrue(ra.isFailure)
            assertTrue(rc.isFailure)
            assertTrue(a.volcar("people").isEmpty())
            assertFalse(a.sincronizador.ultima.value!!.ok)
        } finally {
            intruso.cerrar()
        }
    }

    @Test
    fun registraCadaSincronizacionSinContenido() {
        val anotadas = mutableListOf<String?>()
        val conRegistro = Sincronizador(a.datos, a.emparejados, { a.id }, { 1L }, registrar = { anotadas += it.note })
        val (ca, cb) = CanalEnCola.par(ConexionNearby.MAXIMO_BYTES)
        a.secretos.guardar("eodhd.token", "token-inventado")
        enParalelo(
            { ca.cerrar(); cb.cerrar() },
            {
                conRegistro.emparejar(ca, Rol.INICIADOR) { true }
                conRegistro.sincronizar(ca, Rol.INICIADOR, Via.NEARBY, ConexionNearby.MAXIMO_MENSAJE)
            },
            {
                b.sincronizador.emparejar(cb, Rol.RESPONDEDOR) { true }
                b.sincronizador.sincronizar(cb, Rol.RESPONDEDOR, Via.NEARBY, ConexionNearby.MAXIMO_MENSAJE)
            },
        ).first.getOrThrow()
        val nota = anotadas.single()!!
        assertTrue(nota.startsWith("nearby: "))
        assertFalse(nota.contains("token-inventado"))
    }
}
