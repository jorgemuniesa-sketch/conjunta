package es.carteraconjunta.app.movimientos

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.bancos.RepositorioBancos
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.NotaMovimientoE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.banco.LectorCuenta
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.etiquetas.IdMovimiento
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import kotlinx.coroutines.flow.first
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
 * Las notas y las etiquetas en la base de datos: cada cambio se sella para viajar al otro móvil, quitar todo marca la
 * fila como borrada, las etiquetas se guardan como se escribieron la primera vez y lo escrito sobrevive a las lecturas
 * del banco. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioNotasTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private var reloj = 1_000L
    private val notas = RepositorioNotas(db, { ORIGEN }, { reloj++ })
    private val bancos = RepositorioBancos(db, { ORIGEN }, { reloj++ })
    private val movimientos = RepositorioMovimientos(db, { ORIGEN }, { reloj++ })

    @After
    fun cerrar() = db.close()

    private suspend fun fila(id: String, cuenta: String = CUENTA): NotaMovimientoE? = db.notas().buscar(cuenta, id)

    private suspend fun anotacion(id: String, cuenta: String = CUENTA): Anotacion? = notas.leer().de(IdMovimiento(cuenta, id))

    @Test
    fun laNotaSeGuardaSelladaYQuitarlaTodoMarcaLaFila() = runTest {
        notas.guardarNota(CUENTA, "m1", "  Cena del cumpleaños de Marta\n con Pablo ")
        val guardada = fila("m1")!!
        assertEquals("Cena del cumpleaños de Marta\n con Pablo", guardada.note)
        assertEquals("", guardada.tags)
        assertEquals(ORIGEN, guardada.origen)
        assertTrue(guardada.actualizadoEn >= 1_000L)

        // Guardar lo mismo no escribe: no hay nada que mandar al otro móvil.
        notas.guardarNota(CUENTA, "m1", "Cena del cumpleaños de Marta\n con Pablo")
        assertEquals(guardada, fila("m1"))

        // Sin nota ni etiquetas, la fila queda marcada como borrada (y vacía).
        notas.guardarNota(CUENTA, "m1", "   ")
        val borrada = fila("m1")!!
        assertTrue(borrada.borrado)
        assertEquals("", borrada.note)
        assertTrue(borrada.actualizadoEn > guardada.actualizadoEn)
        assertNull(anotacion("m1"))

        // Y se puede volver a escribir.
        notas.guardarNota(CUENTA, "m1", "Otra vez")
        assertFalse(fila("m1")!!.borrado)
        assertEquals("Otra vez", anotacion("m1")!!.nota)
    }

    @Test
    fun lasEtiquetasSePonenYSeQuitanSinTocarLaNota() = runTest {
        notas.guardarNota(CUENTA, "m1", "Cena")
        assertEquals("cumple Marta", notas.anadirEtiqueta(CUENTA, "m1", " #cumple   Marta "))
        notas.anadirEtiqueta(CUENTA, "m1", "cenas")
        // La misma escrita de otra forma no se repite.
        notas.anadirEtiqueta(CUENTA, "m1", "CUMPLE MARTA")
        assertEquals(Anotacion("Cena", listOf("cumple Marta", "cenas")), anotacion("m1"))
        assertEquals("cumple Marta\ncenas", fila("m1")!!.tags)
        assertNull(notas.anadirEtiqueta(CUENTA, "m1", " # "))

        // Cambiar la nota no toca las etiquetas, y al revés.
        notas.guardarNota(CUENTA, "m1", "Cena con amigos")
        notas.quitarEtiqueta(CUENTA, "m1", Etiquetas.clave("cumple marta"))
        assertEquals(Anotacion("Cena con amigos", listOf("cenas")), anotacion("m1"))

        // Sin nota y sin la última etiqueta, la fila se marca como borrada.
        notas.guardarNota(CUENTA, "m1", "")
        notas.quitarEtiqueta(CUENTA, "m1", Etiquetas.clave("cenas"))
        assertTrue(fila("m1")!!.borrado)
    }

    @Test
    fun unaEtiquetaQueYaExisteSeGuardaComoSeEscribioLaPrimeraVez() = runTest {
        notas.anadirEtiqueta(CUENTA, "m1", "Viaje a Lisboa")
        assertEquals("Viaje a Lisboa", notas.anadirEtiqueta(OTRA, "m2", "viaje a lisbóa"))
        assertEquals("Viaje a Lisboa", fila("m2", OTRA)!!.tags)
        assertEquals(listOf("Viaje a Lisboa"), notas.anotaciones.first().etiquetas.map { it.etiqueta })
    }

    @Test
    fun etiquetarEnLoteYDeshacerSinPisarLoEscritoDespues() = runTest {
        notas.anadirEtiqueta(CUENTA, "m2", "viaje-lisboa")
        val pedidos = listOf(IdMovimiento(CUENTA, "m1"), IdMovimiento(CUENTA, "m2"), IdMovimiento(OTRA, "m3"), IdMovimiento(CUENTA, "m1"))
        val lote = notas.etiquetarEnLote(pedidos, "#Viaje-Lisboa")!!
        // Se guarda como ya estaba escrita; el que ya la tenía se queda igual y uno repetido cuenta una vez.
        assertEquals("viaje-lisboa", lote.etiqueta)
        assertEquals(listOf(IdMovimiento(CUENTA, "m1"), IdMovimiento(OTRA, "m3")), lote.cambiados)
        assertEquals(1, lote.yaLaLlevaban)
        assertEquals(listOf("viaje-lisboa"), anotacion("m1")!!.etiquetas)
        assertEquals(listOf("viaje-lisboa"), anotacion("m3", OTRA)!!.etiquetas)

        // Después alguien escribe una nota en uno de ellos: deshacer solo quita la etiqueta.
        notas.guardarNota(CUENTA, "m1", "Hotel")
        notas.deshacer(lote)
        assertEquals(Anotacion("Hotel", emptyList()), anotacion("m1"))
        assertTrue(fila("m3", OTRA)!!.borrado)
        // El que ya la llevaba antes la sigue llevando.
        assertEquals(listOf("viaje-lisboa"), anotacion("m2")!!.etiquetas)
        assertNull(notas.etiquetarEnLote(pedidos, "  "))
    }

    @Test
    fun renombrarYBorrarUnaEtiquetaEnTodosSusMovimientos() = runTest {
        notas.anadirEtiqueta(CUENTA, "m1", "viaje")
        notas.anadirEtiqueta(CUENTA, "m1", "cenas")
        notas.anadirEtiqueta(CUENTA, "m2", "viaje")
        notas.anadirEtiqueta(OTRA, "m3", "Lisboa")
        notas.guardarNota(OTRA, "m4", "Sin etiquetas")

        // Al nombre de otra que ya existe: se juntan, escritas como el nombre nuevo.
        val renombrada = notas.renombrar(Etiquetas.clave("viaje"), "lisboa")!!
        assertEquals("viaje", renombrada.anterior)
        assertEquals(3, renombrada.cambiados.size)
        assertEquals(listOf("lisboa", "cenas"), anotacion("m1")!!.etiquetas)
        assertEquals(listOf("lisboa"), anotacion("m2")!!.etiquetas)
        assertEquals(listOf("lisboa"), anotacion("m3", OTRA)!!.etiquetas)
        assertEquals(setOf("lisboa", "cenas"), notas.leer().etiquetas.map { it.etiqueta }.toSet())
        assertNull(notas.renombrar(Etiquetas.clave("no-existe"), "otra"))

        val antes = fila("m4", OTRA)
        val lote = notas.borrarEtiqueta(Etiquetas.clave("LISBOA"))!!
        assertEquals("lisboa", lote.etiqueta)
        assertEquals(3, lote.cambiados.size)
        assertEquals(listOf("cenas"), anotacion("m1")!!.etiquetas)
        // El que se queda sin nada pierde su fila; el que no la llevaba no se toca.
        assertTrue(fila("m2")!!.borrado)
        assertEquals(antes, fila("m4", OTRA))
        assertNull(notas.borrarEtiqueta(Etiquetas.clave("lisboa")))

        // Y se puede deshacer: cada uno vuelve como estaba, en su orden.
        notas.deshacer(lote)
        assertEquals(listOf("lisboa", "cenas"), anotacion("m1")!!.etiquetas)
        assertEquals(listOf("lisboa"), anotacion("m2")!!.etiquetas)
        assertEquals(listOf("lisboa"), anotacion("m3", OTRA)!!.etiquetas)

        // También el renombrado: las que se juntaron se separan otra vez.
        notas.deshacer(renombrada)
        assertEquals(listOf("viaje", "cenas"), anotacion("m1")!!.etiquetas)
        assertEquals(listOf("viaje"), anotacion("m2")!!.etiquetas)
        assertEquals(listOf("Lisboa"), anotacion("m3", OTRA)!!.etiquetas)
    }

    @Test
    fun quitarUnaEtiquetaDeUnosResultadosYDeshacerlo() = runTest {
        notas.anadirEtiqueta(CUENTA, "m1", "obra")
        notas.anadirEtiqueta(CUENTA, "m2", "obra")
        notas.anadirEtiqueta(CUENTA, "m2", "cocina")
        notas.anadirEtiqueta(OTRA, "m3", "obra")
        val lote = notas.quitarEnLote(listOf(IdMovimiento(CUENTA, "m1"), IdMovimiento(CUENTA, "m2"), IdMovimiento(OTRA, "m4")), Etiquetas.clave("OBRA"))!!
        assertEquals(Operacion.QUITADA, lote.operacion)
        assertEquals(listOf(IdMovimiento(CUENTA, "m1"), IdMovimiento(CUENTA, "m2")), lote.cambiados)
        assertEquals(1, lote.yaLaLlevaban)
        assertTrue(fila("m1")!!.borrado)
        assertEquals(listOf("cocina"), anotacion("m2")!!.etiquetas)
        // El que no estaba entre los pedidos la sigue llevando.
        assertEquals(listOf("obra"), anotacion("m3", OTRA)!!.etiquetas)
        assertNull(notas.quitarEnLote(listOf(IdMovimiento(CUENTA, "m1")), Etiquetas.clave("no-existe")))

        notas.deshacer(lote)
        assertEquals(listOf("obra"), anotacion("m1")!!.etiquetas)
        assertEquals(listOf("obra", "cocina"), anotacion("m2")!!.etiquetas)
    }

    @Test
    fun unaNotaSobreviveAUnaNuevaLecturaDelBanco() = runTest {
        bancos.guardarMovimientos(CUENTA, listOf(mov("er:1", "RESTAURANTE INVENTADO"), mov("er:2", "OTRA COMPRA")))
        notas.guardarNota(CUENTA, "er:1", "Cena del cumpleaños de Marta")
        notas.anadirEtiqueta(CUENTA, "er:1", "cumple Marta")
        val antes = fila("er:1")

        // El banco devuelve el movimiento corregido: la lectura reescribe su fila de `movements`…
        val lectura = LectorCuenta.Lectura(
            saldo = null,
            movimientos = listOf(mov("er:1", "RESTAURANTE INVENTADO SL"), mov("er:2", "OTRA COMPRA")),
            peticiones = 1,
            completa = true,
            desde = DIA.minusDays(9),
            hasta = DIA,
        )
        assertEquals(1, bancos.guardarLectura(CUENTA, lectura))
        assertEquals("RESTAURANTE INVENTADO SL", db.movimientos().buscarMovimiento(CUENTA, "er:1")!!.description)

        // …y la nota sigue ahí, sin tocar.
        assertEquals(antes, fila("er:1"))
        assertEquals(Anotacion("Cena del cumpleaños de Marta", listOf("cumple Marta")), anotacion("er:1"))
        val anotados = movimientos.movimientosAnotados.first()
        assertEquals(listOf("RESTAURANTE INVENTADO SL"), anotados.map { it.descripcion })

        // Leer otra vez lo mismo no cambia nada.
        assertEquals(0, bancos.guardarLectura(CUENTA, lectura))
        assertEquals(antes, fila("er:1"))
    }

    @Test
    fun siElBancoCambiaElIdentificadorLaNotaPasaAlMovimientoNuevo() = runTest {
        notas.guardarNota(CUENTA, "h:viejo", "Regalo de Pablo")
        notas.anadirEtiqueta(CUENTA, "h:viejo", "regalos")
        notas.anadirEtiqueta(CUENTA, "h:nuevo", "navidad")

        notas.heredar(CUENTA, mapOf("h:nuevo" to "h:viejo", "h:otro" to "h:sin-nota"))
        assertEquals(Anotacion("Regalo de Pablo", listOf("navidad", "regalos")), anotacion("h:nuevo"))
        assertTrue(fila("h:viejo")!!.borrado)
        assertNull(fila("h:otro"))
    }

    @Test
    fun lasAnotacionesSeVenAlMomento() = runTest {
        assertEquals(0, notas.anotaciones.first().cantidad)
        notas.anadirEtiqueta(CUENTA, "m1", "obra")
        assertEquals(1, notas.anotaciones.first().cantidad)
    }

    private fun mov(id: String, descripcion: String) = Movimiento(
        CUENTA, id, DIA, Dinero(-4_550), descripcion, null, OrigenMovimiento.BANCO, null, null, null,
    )

    private companion object {
        const val ORIGEN = "movil-a"
        const val CUENTA = "cta-casa"
        const val OTRA = "cta-ana"
        val DIA: LocalDate = LocalDate.of(2026, 10, 2)
    }
}
