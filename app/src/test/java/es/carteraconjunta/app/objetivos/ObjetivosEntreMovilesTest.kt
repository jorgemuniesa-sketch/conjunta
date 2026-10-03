package es.carteraconjunta.app.objetivos

import es.carteraconjunta.app.cartera.RepositorioPanel
import es.carteraconjunta.app.sincronizacion.CanalEnCola
import es.carteraconjunta.app.sincronizacion.Movil
import es.carteraconjunta.app.sincronizacion.ServicioDePrueba
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.app.sincronizacion.enParalelo
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.Objetivos
import es.carteraconjunta.core.objetivos.QueCuenta
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Base64

/**
 * Los objetivos viajan entre los dos móviles como las demás tablas: dos móviles enteros (cada uno con su base de datos
 * en memoria) que se ponen al día por el buzón cifrado o estando juntos. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ObjetivosEntreMovilesTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 5 + 2).toByte() }))

    private val enA = repositorio(a)
    private val enB = repositorio(b)

    private fun repositorio(m: Movil) = RepositorioObjetivos(m.db, { m.id }, { m.reloj++ }, RepositorioPanel(m.db, { m.id }, { m.reloj }))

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

    /** Pasadas alternas por el buzón hasta que ninguno de los dos tiene nada que bajar ni que subir. */
    private fun porElBuzon() {
        repeat(6) {
            val ra = a.sincronizador.porBuzon(servicio)!!
            val rb = b.sincronizador.porBuzon(servicio)!!
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Los móviles siguen subiendo o bajando bloques")
    }

    private fun nuevo(repo: RepositorioObjetivos, nombre: String, importe: Long, vista: Vista = Vista.TOTAL, fecha: LocalDate? = null) = Objetivo(
        Objetivos.nuevoId(), nombre, Dinero(importe), fecha, vista, QueCuenta.CUENTAS, null, IconoObjetivo.CASA, repo.horaDeCreacion(),
    )

    private fun vivos(repo: RepositorioObjetivos) = runBlocking { repo.objetivos.first() }

    private fun mismaTabla() = assertEquals(a.volcar("goals"), b.volcar("goals"))

    @Test
    fun unObjetivoCreadoEnUnMovilLlegaAlOtroPorElBuzon() = runBlocking {
        val piso = nuevo(enA, "Entrada del piso", 6_000_000, fecha = LocalDate.of(2028, 6, 30))
        enA.guardar(piso)
        assertTrue(vivos(enB).isEmpty())

        porElBuzon()

        assertEquals(listOf(piso), vivos(enB))
        mismaTabla()
        // Lo que guarda el servicio no se lee sin la clave: ni el nombre del objetivo.
        assertTrue(servicio.guardado().none { String(it, Charsets.ISO_8859_1).contains("Entrada del piso") })

        // B lo cambia y A recibe el cambio; el objetivo sigue siendo el mismo, con su hora de creación.
        b.reloj = 5_000
        enB.guardar(piso.copy(nombre = "Entrada y reforma", importe = Dinero(7_500_000), fechaLimite = null))
        porElBuzon()
        assertEquals(listOf(piso.copy(nombre = "Entrada y reforma", importe = Dinero(7_500_000), fechaLimite = null)), vivos(enA))
        assertEquals(b.id, a.volcar("goals").single()["origen"])
        mismaTabla()

        // A lo borra: en B deja de verse y la fila queda con su marca en los dos.
        a.reloj = 9_000
        assertTrue(enA.borrar(piso.id))
        porElBuzon()
        assertTrue(vivos(enB).isEmpty())
        assertEquals(1L, b.volcar("goals").single()["borrado"])
        mismaTabla()
    }

    @Test
    fun dosObjetivosCreadosALaVezEnLosDosMovilesNoChocan() = runBlocking {
        // Los dos escriben lo mismo, a la misma hora, sin haberse visto.
        val deA = nuevo(enA, "Viaje a Lisboa", 300_000)
        val deB = nuevo(enB, "Viaje a Lisboa", 300_000)
        assertNotEquals(deA.id, deB.id)
        assertEquals(deA.creadoEn, deB.creadoEn)
        enA.guardar(deA)
        enB.guardar(deB)

        porElBuzon()

        mismaTabla()
        assertEquals(2, a.volcar("goals").size)
        assertEquals(setOf(deA, deB), vivos(enA).toSet())
        // Y los dos móviles los enseñan en el mismo orden.
        assertEquals(vivos(enA).map { it.id }, vivos(enB).map { it.id })
    }

    @Test
    fun siLosDosCambianElMismoObjetivoGanaElCambioMasReciente() = runBlocking {
        val colchon = nuevo(enA, "Colchón", 1_200_000, Vista.CONJUNTA)
        enA.guardar(colchon)
        porElBuzon()

        a.reloj = 20_000
        b.reloj = 30_000
        enA.guardar(colchon.copy(importe = Dinero(1_500_000)))
        assertTrue(enB.borrar(colchon.id))
        porElBuzon()

        // El borrado de B es posterior: gana en los dos.
        assertTrue(vivos(enA).isEmpty())
        assertTrue(vivos(enB).isEmpty())
        mismaTabla()

        // Y un cambio todavía más reciente lo recupera en los dos.
        a.reloj = 40_000
        enA.guardar(colchon.copy(importe = Dinero(1_800_000)))
        porElBuzon()
        assertEquals(listOf(colchon.copy(importe = Dinero(1_800_000))), vivos(enB))
        mismaTabla()
    }

    @Test
    fun estandoJuntosTambienViajan() = runBlocking {
        val coche = nuevo(enB, "Coche", 1_800_000, Vista.P2)
        enB.guardar(coche)
        val (ca, cb) = CanalEnCola.par(Int.MAX_VALUE)
        val (ra, rb) = enParalelo(
            { ca.cerrar(); cb.cerrar() },
            { a.sincronizador.sincronizar(ca, Rol.RESPONDEDOR, Via.WIFI) },
            { b.sincronizador.sincronizar(cb, Rol.INICIADOR, Via.WIFI) },
        )
        assertEquals(1, ra.getOrThrow().recibidos)
        rb.getOrThrow()
        assertEquals(listOf(coche), vivos(enA))
        mismaTabla()
    }
}
