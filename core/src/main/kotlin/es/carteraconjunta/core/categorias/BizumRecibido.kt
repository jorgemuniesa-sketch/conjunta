package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria

/**
 * Todo lo que es un Bizum va a Bizum (ver *Categorías*, regla 3 ter, en docs/PLAN.md), entre o salga y diga lo que diga
 * su concepto: «BIZUM DE ANA CENA» es Bizum, no restaurantes. Gana a las palabras clave, a lo que dice el banco y a la
 * devolución de la regla 3 bis.
 *
 * - El que **sale** es un gasto de Bizum.
 * - El que **entra** es una devolución sin gasto conocido (`pair_id` = `devolucion`): resta de lo
 *   gastado en Bizum hasta dejarlo en cero; si sobra, lo que sobra es ingreso de Bizum ([Totales]), nunca resta de
 *   otra categoría.
 *
 * Solo le ganan lo puesto a mano, el traspaso entre vuestras cuentas (un Bizum solo se empareja con otro Bizum) y la
 * inversión.
 */
object BizumRecibido {

    /** Si [m] es un Bizum, entre o salga: lo dice su texto o el banco. */
    fun esBizum(m: Movimiento): Boolean =
        Texto.contiene(Texto.normalizar(Categorizador.textoDe(m)), PALABRA, completa = true) ||
            SegunElBanco.operacion(m) == TipoOperacion.BIZUM

    /** Si [m] es un Bizum que entra. */
    fun esRecibido(m: Movimiento): Boolean = m.importe.centimos > 0 && esBizum(m)

    /**
     * [m], que es un Bizum que no es un traspaso ni una inversión, en Bizum: si entra, como devolución sin gasto conocido;
     * si sale, como gasto.
     */
    internal fun categorizar(m: Movimiento): Movimiento = m.copy(
        categoria = Categoria.BIZUM,
        origenCategoria = OrigenCategoria.AUTO,
        parId = if (m.importe.centimos > 0) Devoluciones.parId(null) else null,
    )

    private const val PALABRA = "bizum"
}
