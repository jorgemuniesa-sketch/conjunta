package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Precio
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** Lecturas del panel y foto diaria (tabla `snapshots`, que no viaja: cada móvil hace la suya). */
class RepositorioPanel(private val db: BaseDatos, private val ahora: () -> Long) {

    private val dao get() = db.cartera()

    val precios: Flow<List<Precio>> = dao.precios().map { filas -> filas.mapNotNull { it.aModelo() } }
    val compras: Flow<List<Compra>> = dao.compras().map { filas -> filas.mapNotNull { it.aModelo() } }
    val cuentas: Flow<List<Cuenta>> = dao.cuentas().map { filas -> filas.mapNotNull { it.aModelo() } }
    val fotos: Flow<List<Foto>> = dao.fotos().map { filas -> filas.map { it.aModelo() } }

    /** Todo lo que pinta el panel, cada vez que cambia algo. */
    val datos: Flow<DatosPanel> = combine(
        db.participaciones().todas().map { filas -> filas.mapNotNull { it.aModelo() } },
        compras,
        precios,
        cuentas,
        combine(fotos, db.fondos().todos()) { f, fondos -> f to fondos.associate { it.isin to it.name } },
    ) { partida, compras, precios, cuentas, (fotos, nombres) ->
        DatosPanel(partida, compras, precios, cuentas, fotos, nombres)
    }

    suspend fun leerDatos(): DatosPanel = DatosPanel(
        partida = dao.participaciones().mapNotNull { it.aModelo() },
        compras = dao.leerCompras().mapNotNull { it.aModelo() },
        precios = dao.leerPrecios().mapNotNull { it.aModelo() },
        cuentas = dao.leerCuentas().mapNotNull { it.aModelo() },
    )

    suspend fun hayFoto(fecha: LocalDate): Boolean = dao.foto(fecha.toString()) != null

    /**
     * Foto de [fecha] con los datos de ahora. Repetirla el mismo día la sustituye, sin duplicar. Sin cartera ni
     * cuentas todavía no se hace (null), para que el gráfico no empiece con ceros.
     */
    suspend fun hacerFoto(fecha: LocalDate): Foto? {
        val datos = leerDatos()
        if (datos.partida.isEmpty() && datos.compras.isEmpty() && datos.cuentas.isEmpty()) return null
        val foto = Panel.foto(datos, fecha)
        dao.guardarFoto(foto.aFila())
        dao.registrar(EjecucionE(kind = TIPO_FOTO, startedAt = ahora(), ok = true, note = null))
        return foto
    }

    companion object {
        const val TIPO_FOTO = "foto"
    }
}
