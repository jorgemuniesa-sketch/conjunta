package es.carteraconjunta.app.movimientos

import es.carteraconjunta.app.sincronizacion.Movil
import es.carteraconjunta.app.sincronizacion.ServicioDePrueba
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.etiquetas.IdMovimiento
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

/**
 * Las notas y las etiquetas entre los dos móviles, de punta a punta: lo que se escribe, se pone en lote, se renombra,
 * se borra o se deshace en un móvil llega al otro por el buzón cifrado y los dos acaban enseñando lo mismo. De cada
 * movimiento gana el último cambio, como en las demás tablas. Dos móviles enteros, cada uno con su base de datos en
 * memoria y su reloj. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotasEntreMovilesTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 5 + 1).toByte() }))

    // Un reloj para los dos, que siempre avanza: así «el último cambio» es el que se hizo después.
    private var reloj = 1_000L
    private val notasA = RepositorioNotas(a.db, { a.id }, { reloj++ })
    private val notasB = RepositorioNotas(b.db, { b.id }, { reloj++ })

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

    /** Lo que enseña cada móvil de cada movimiento y la lista de etiquetas, que tiene que ser lo mismo en los dos. */
    private fun mismoEnLosDos(): Anotaciones = runBlocking {
        val enA = notasA.leer()
        val enB = notasB.leer()
        assertEquals(enA.etiquetas.map { it.etiqueta to it.movimientos }, enB.etiquetas.map { it.etiqueta to it.movimientos })
        TODOS.forEach { assertEquals("$it", enA.de(it), enB.de(it)) }
        enA
    }

    @Test
    fun loEscritoYLoEtiquetadoEnLoteEnUnMovilSeVeIgualEnElOtro() = runBlocking {
        notasA.guardarNota(CASA, "m1", "Cena del cumpleaños de Marta")
        notasA.anadirEtiqueta(CASA, "m1", "cumple Marta")
        notasA.etiquetarEnLote(listOf(M1, M2, M3), "Lisboa")
        porElBuzon()
        val vistas = mismoEnLosDos()
        assertEquals(Anotacion("Cena del cumpleaños de Marta", listOf("cumple Marta", "Lisboa")), vistas.de(M1))
        assertEquals(listOf("Lisboa"), vistas.de(M3)!!.etiquetas)
        // Cada fila lleva el móvil que la escribió: el otro no la reescribe al recibirla.
        assertEquals(a.id, b.db.notas().buscar(CASA, "m1")!!.origen)

        // En el otro móvil se pone una que ya existe escrita de otra forma: se guarda como ya estaba.
        assertEquals("Lisboa", notasB.anadirEtiqueta(NOMINA, "m4", "lisbóa"))
        porElBuzon()
        assertEquals(4, mismoEnLosDos().etiqueta(Etiquetas.clave("lisboa"))!!.movimientos)
    }

    @Test
    fun renombrarBorrarYDeshacerViajanYDeshacerNoPisaLoDelOtroMovil() = runBlocking {
        notasA.etiquetarEnLote(listOf(M1, M2, M3), "viaje")
        notasA.anadirEtiqueta(CASA, "m1", "cenas")
        porElBuzon()

        // B la renombra; A lo recibe.
        val renombrada = notasB.renombrar(Etiquetas.clave("viaje"), "Lisboa 2026")!!
        porElBuzon()
        assertEquals(listOf("Lisboa 2026", "cenas"), mismoEnLosDos().de(M1)!!.etiquetas)

        // Mientras, en A se escribe una nota en uno de ellos; B deshace su renombrado y la nota de A se queda.
        notasA.guardarNota(CASA, "m2", "Hotel junto al río")
        porElBuzon()
        notasB.deshacer(renombrada)
        porElBuzon()
        val vistas = mismoEnLosDos()
        assertEquals(Anotacion("Hotel junto al río", listOf("viaje")), vistas.de(M2))
        assertEquals(listOf("viaje", "cenas"), vistas.de(M1)!!.etiquetas)

        // A la borra en todos; los que se quedan sin nada dejan de tener fila en los dos.
        val borrada = notasA.borrarEtiqueta(Etiquetas.clave("viaje"))!!
        porElBuzon()
        assertNull(mismoEnLosDos().de(M3))
        assertEquals(true, b.db.notas().buscar(OTRA, "m3")!!.borrado)

        // Deshacer es del móvil que lo hizo: A lo deshace y vuelve en los dos.
        notasA.deshacer(borrada)
        porElBuzon()
        assertEquals(listOf("viaje"), mismoEnLosDos().de(M3)!!.etiquetas)
    }

    @Test
    fun laMismaEtiquetaEscritaDistintaEnCadaMovilSeEnsenaIgualEnLosDos() = runBlocking {
        // Antes de pasarse nada, cada móvil escribe la suya.
        notasA.anadirEtiqueta(CASA, "m1", "lisboa")
        notasB.anadirEtiqueta(CASA, "m2", "Lisboa")
        notasB.anadirEtiqueta(OTRA, "m3", "Lisboa")
        porElBuzon()
        // Se enseña la que llevan más movimientos, en los dos móviles, también en el movimiento que la lleva escrita de otra forma.
        val vistas = mismoEnLosDos()
        assertEquals(listOf("Lisboa"), vistas.etiquetas.map { it.etiqueta })
        assertEquals(listOf("Lisboa"), vistas.de(M1)!!.etiquetas)
    }

    @Test
    fun siLosDosCambianElMismoMovimientoGanaElUltimo() = runBlocking {
        notasA.guardarNota(CASA, "m1", "Cena")
        porElBuzon()
        // Sin pasarse nada entre medias, A cambia la nota y después B pone una etiqueta: queda la fila de B entera.
        notasA.guardarNota(CASA, "m1", "Cena con los padres de Marta")
        notasB.anadirEtiqueta(CASA, "m1", "cumple Marta")
        porElBuzon()
        assertEquals(Anotacion("Cena", listOf("cumple Marta")), mismoEnLosDos().de(M1))
    }

    private companion object {
        const val CASA = "cuenta-casa"
        const val OTRA = "cuenta-ana"
        const val NOMINA = "cuenta-luis"
        val M1 = IdMovimiento(CASA, "m1")
        val M2 = IdMovimiento(CASA, "m2")
        val M3 = IdMovimiento(OTRA, "m3")
        val M4 = IdMovimiento(NOMINA, "m4")
        val TODOS = listOf(M1, M2, M3, M4)
    }
}
