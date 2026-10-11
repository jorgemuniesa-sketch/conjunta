package es.carteraconjunta.app.datos

import es.carteraconjunta.app.sincronizacion.Movil
import es.carteraconjunta.app.sincronizacion.ServicioDePrueba
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

/**
 * Los presupuestos de «Hogar y suministros» de antes de la cuarta tanda pasan a luz, agua y gas una sola vez, y los dos
 * móviles llegan a lo mismo lo haga uno, el otro o los dos. Dos móviles enteros, con su base de datos en memoria, que
 * se pasan los cambios por el buzón cifrado. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PresupuestosHogarTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 3 + 1).toByte() }))

    @Before
    fun emparejar() {
        a.emparejados.guardar(Emparejado(b.id, clave))
        b.emparejados.guardar(Emparejado(a.id, clave))
    }

    @After
    fun cerrar() {
        a.cerrar()
        b.cerrar()
    }

    private fun porElBuzon() {
        repeat(6) {
            val ra = a.sincronizador.porBuzon(servicio)!!
            val rb = b.sincronizador.porBuzon(servicio)!!
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Los móviles siguen subiendo o bajando bloques")
    }

    private fun presupuesto(m: Movil, scope: String, categoria: String, centimos: Long, desde: String, cuando: Long, origen: String = m.id) =
        m.insertar(
            "budgets",
            mapOf(
                "id" to "$scope:$categoria:$desde", "scope" to scope, "category" to categoria, "amount_cents" to centimos,
                "desde" to desde, "actualizado_en" to cuando, "origen" to origen, "borrado" to false,
            ),
        )

    /** Los presupuestos vivos de [m]: id → límite. */
    private fun vivos(m: Movil): Map<String, Long> = m.sql.query("SELECT id, amount_cents FROM budgets WHERE borrado = 0 ORDER BY id").use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getLong(1)) }
    }

    private fun ajuste(m: Movil, id: String): String? =
        m.sql.query("SELECT value FROM shared_settings WHERE id = ? AND borrado = 0", arrayOf<Any>(id)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun pasar(m: Movil, ahora: Long): Int = runBlocking { Reparaciones.presupuestosDeHogarASuministros(m.db, m.id, ahora) }

    private fun mismasTablas() {
        assertEquals(a.volcar("budgets"), b.volcar("budgets"))
        assertEquals(a.volcar("shared_settings"), b.volcar("shared_settings"))
    }

    @Test
    fun cadaTramoDeHogarPasaALuzAguaYGasConSuSello() {
        presupuesto(a, "total", "hogar", 25_000, "2026-03", cuando = 100)
        presupuesto(a, "total", "hogar", 30_000, "2026-07", cuando = 200)
        presupuesto(a, "conjunta", "hogar", 18_000, "2026-05", cuando = 300)
        presupuesto(a, "total", "supermercado", 40_000, "2026-03", cuando = 100)

        assertEquals(3, pasar(a, ahora = 5_000))

        assertEquals(
            mapOf(
                "conjunta:suministros:2026-05" to 18_000L,
                "total:suministros:2026-03" to 25_000L,
                "total:suministros:2026-07" to 30_000L,
                "total:supermercado:2026-03" to 40_000L,
            ),
            vivos(a),
        )
        // Lo pasado y lo que deja de valer, sellados ahora con este móvil para que viajen.
        a.sql.query("SELECT actualizado_en, origen FROM budgets WHERE category IN ('hogar', 'suministros')").use { c ->
            while (c.moveToNext()) {
                assertEquals(5_000L, c.getLong(0))
                assertEquals("movil-a", c.getString(1))
            }
        }
        assertEquals("5000", ajuste(a, Reparaciones.AJUSTE_HOGAR_DESDE))
        // Una segunda vez no hay nada que pasar.
        assertEquals(0, pasar(a, ahora = 6_000))
        assertEquals("5000", ajuste(a, Reparaciones.AJUSTE_HOGAR_DESDE))
    }

    @Test
    fun siLaVistaYaTeniaLuzAguaYGasNoSeSumaNiSeDuplicaYSeAvisa() {
        presupuesto(a, "total", "hogar", 25_000, "2026-03", cuando = 100)
        presupuesto(a, "total", "suministros", 9_000, "2026-10", cuando = 150)
        presupuesto(a, "p1", "hogar", 7_000, "2026-04", cuando = 100)

        assertEquals(1, pasar(a, ahora = 5_000))

        assertEquals(
            mapOf("p1:suministros:2026-04" to 7_000L, "total:hogar:2026-03" to 25_000L, "total:suministros:2026-10" to 9_000L),
            vivos(a),
        )
        assertEquals("25000", ajuste(a, Reparaciones.AJUSTE_HOGAR_REVISAR + "total"))
        assertEquals(null, ajuste(a, Reparaciones.AJUSTE_HOGAR_REVISAR + "p1"))
    }

    @Test
    fun siLosDosMovilesLoPasanLleganALoMismo() {
        // Los dos tienen el mismo presupuesto, que viajó antes de actualizar.
        presupuesto(a, "total", "hogar", 25_000, "2026-03", cuando = 100, origen = "movil-a")
        a.reloj = 200
        porElBuzon()
        assertEquals(vivos(a), vivos(b))

        // Cada uno actualiza a su hora y lo pasa sin haber visto lo del otro.
        assertEquals(1, pasar(a, ahora = 5_000))
        assertEquals(1, pasar(b, ahora = 7_000))
        assertEquals(vivos(a), vivos(b))
        a.reloj = 8_000
        b.reloj = 8_000
        porElBuzon()

        assertEquals(mapOf("total:suministros:2026-03" to 25_000L), vivos(a))
        mismasTablas()
    }

    @Test
    fun loPasadoEnUnMovilLlegaAlOtroYUnHogarNuevoNoSeMueve() {
        presupuesto(a, "total", "hogar", 25_000, "2026-03", cuando = 100, origen = "movil-a")
        a.reloj = 200
        porElBuzon()

        // El primero actualiza y lo pasa; el otro lo recibe aunque aún no haya actualizado.
        assertEquals(1, pasar(a, ahora = 5_000))
        a.reloj = 5_001
        porElBuzon()
        assertEquals(mapOf("total:suministros:2026-03" to 25_000L), vivos(b))

        // Después alguien pone un presupuesto de Hogar (muebles, limpieza…) en el primero, y viaja.
        presupuesto(a, "total", "hogar", 12_000, "2026-10", cuando = 6_000)
        a.reloj = 6_001
        porElBuzon()

        // El segundo actualiza más tarde: el Hogar nuevo es de después del cambio y se queda donde está.
        b.reloj = 9_000
        assertEquals(0, pasar(b, ahora = 9_000))
        assertEquals(mapOf("total:hogar:2026-10" to 12_000L, "total:suministros:2026-03" to 25_000L), vivos(b))
        b.reloj = 9_001
        porElBuzon()
        mismasTablas()
    }

    @Test
    fun unCambioHechoDespuesDePasarloGanaAlPasoDelOtroMovil() {
        presupuesto(a, "total", "hogar", 25_000, "2026-03", cuando = 100, origen = "movil-a")
        a.reloj = 200
        porElBuzon()
        // El primero lo pasa y lo cambia al momento; el segundo lo pasa más tarde, sin haberse pasado los cambios.
        assertEquals(1, pasar(a, ahora = 5_000))
        a.insertar(
            "budgets",
            mapOf(
                "id" to "total:suministros:2026-03", "scope" to "total", "category" to "suministros", "amount_cents" to 20_000L,
                "desde" to "2026-03", "actualizado_en" to 5_500L, "origen" to "movil-a", "borrado" to false,
            ),
        )
        assertEquals(1, pasar(b, ahora = 5_200))
        a.reloj = 9_000
        b.reloj = 9_000
        porElBuzon()
        assertEquals(mapOf("total:suministros:2026-03" to 20_000L), vivos(b))
        mismasTablas()
    }
}
