package es.carteraconjunta.app.buscador

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.busqueda.Buscador
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.busqueda.Orden
import es.carteraconjunta.core.busqueda.Periodo
import es.carteraconjunta.core.busqueda.TipoMovimiento
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Lo que el buscador calcula fuera del hilo de la pantalla y cómo guarda su filtro al girar el móvil. Sin Android.
 * Datos inventados.
 */
class BusquedaTest {

    private val hoy = LocalDate.parse("2026-10-15")

    private fun cuenta(id: String, titular: Titular) = Cuenta(
        id = id, banco = "Banco Inventado", pais = "ES", nombre = "Cuenta $id", ibanUltimos4 = null, moneda = "EUR",
        titular = titular, conectadaPor = Persona.P1, alias = null, saldo = null, fechaSaldo = null, permisoHasta = null,
        estado = EstadoCuenta.ACTIVA, ultimaLectura = null, hashIdentificacion = "hash-$id",
    )

    private fun movimiento(cuenta: String, id: String, fecha: String, centimos: Long, descripcion: String, categoria: Categoria?) =
        Movimiento(
            cuentaId = cuenta, id = id, fecha = LocalDate.parse(fecha), importe = Dinero(centimos), descripcion = descripcion,
            contraparte = null, origen = OrigenMovimiento.BANCO, categoria = categoria,
            origenCategoria = categoria?.let { OrigenCategoria.AUTO }, parId = null,
        )

    private val cuentas = listOf(cuenta("conjunta", Titular.CONJUNTA), cuenta("tr-p1", Titular.P1))

    private val movimientos = listOf(
        movimiento("conjunta", "m1", "2026-10-02", -1250, "SUPER INVENTADO", Categoria.SUPERMERCADO),
        movimiento("conjunta", "m2", "2026-10-02", 200_000, "NOMINA INVENTADA", Categoria.NOMINA),
        movimiento("conjunta", "m3", "2026-10-05", -800, "FARMACIA INVENTADA", Categoria.SALUD),
        movimiento("tr-p1", "m4", "2026-10-06", -5000, "", Categoria.INVERSION),
    )

    @Test
    fun laBusquedaLlevaElResultadoSusTotalesSusGruposYElNetoDeCadaDia() {
        val filtro = Filtro(periodo = Periodo.TODO)
        val busqueda = buscar(movimientos, cuentas, filtro, hoy)

        assertEquals(filtro, busqueda.filtro)
        assertEquals(listOf("m4", "m3", "m1", "m2"), busqueda.resultado.map { it.id })
        assertEquals(Buscador.totales(busqueda.resultado), busqueda.totales)
        assertEquals(4, busqueda.totales.cantidad)
        assertEquals(
            listOf(LocalDate.parse("2026-10-06"), LocalDate.parse("2026-10-05"), LocalDate.parse("2026-10-02")),
            busqueda.grupos.map { it.fecha },
        )
        // El neto de cada día es el de su grupo, ya calculado para no sumarlo al pintar.
        assertEquals(3, busqueda.netos.size)
        busqueda.grupos.forEach { grupo -> assertEquals(grupo.neto, busqueda.netos[grupo.fecha]) }
        assertEquals(setOf("conjunta", "tr-p1"), busqueda.cuentasPorId.keys)
    }

    @Test
    fun elTextoLaVistaYElOrdenDelFiltroSeAplican() {
        val farmacia = buscar(movimientos, cuentas, Filtro(texto = "farmacia", periodo = Periodo.TODO), hoy)
        assertEquals(listOf("m3"), farmacia.resultado.map { it.id })

        val deP1 = buscar(movimientos, cuentas, Filtro(vista = Vista.P1, periodo = Periodo.TODO), hoy)
        assertEquals(listOf("m4"), deP1.resultado.map { it.id })

        // Por importe hay un solo grupo sin fecha, y no hay netos por día.
        val porImporte = buscar(movimientos, cuentas, Filtro(periodo = Periodo.TODO, orden = Orden.IMPORTE_MAYOR), hoy)
        assertEquals(listOf("m2", "m4", "m1", "m3"), porImporte.resultado.map { it.id })
        assertEquals(listOf<LocalDate?>(null), porImporte.grupos.map { it.fecha })
        assertTrue(porImporte.netos.isEmpty())

        // Sin resultados la búsqueda está hecha y vacía: no es lo mismo que no tenerla todavía.
        val nada = buscar(movimientos, cuentas, Filtro(texto = "no-existe", periodo = Periodo.TODO), hoy)
        assertTrue(nada.resultado.isEmpty())
        assertTrue(nada.grupos.isEmpty())
        assertEquals(0, nada.totales.cantidad)
    }

    @Test
    fun elFiltroSeGuardaYSeRecuperaEnteroMenosLaVista() {
        val filtro = Filtro(
            texto = "super inventado",
            vista = Vista.P2,
            cuentas = setOf("conjunta", "tr-p1"),
            categorias = setOf(Categoria.SUPERMERCADO, Categoria.SALUD),
            tipos = setOf(TipoMovimiento.GASTO),
            periodo = Periodo.PERSONALIZADO,
            desde = LocalDate.parse("2026-09-01"),
            hasta = null,
            minimo = Dinero(500),
            maximo = Dinero(123_456),
            orden = Orden.IMPORTE_MENOR,
        )
        // La vista no se guarda con el filtro: es la de toda la app.
        assertEquals(filtro.copy(vista = Vista.TOTAL), filtroDeTextos(filtroATextos(filtro)))
        assertEquals(Filtro(), filtroDeTextos(filtroATextos(Filtro())))
    }

    @Test
    fun loGuardadoQueNoSeReconoceQuedaComoEnUnFiltroNuevo() {
        val textos = filtroATextos(Filtro(texto = "algo")).toMutableList()
        textos[2] = "categoria-que-ya-no-existe"
        textos[4] = "PERIODO_RARO"
        textos[5] = "no-es-fecha"
        textos[7] = "no-es-numero"
        textos[9] = "ORDEN_RARO"
        assertEquals(Filtro(texto = "algo"), filtroDeTextos(textos))
        // Una lista que no es de las suyas no se intenta leer.
        assertNull(filtroDeTextos(listOf("algo")))
    }
}
