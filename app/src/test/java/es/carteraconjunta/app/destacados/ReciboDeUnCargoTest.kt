package es.carteraconjunta.app.destacados

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDate

/** Un cargo de «Próximos cargos» se toca y abre su recibo: cada uno el suyo, sin confundirse con otros. Datos inventados. */
class ReciboDeUnCargoTest {

    private val hoy = LocalDate.parse("2026-10-10")
    private val casa = Cuenta(
        "casa", "Banco Inventado", "ES", "Cuenta de casa", "1111", "EUR", Titular.CONJUNTA, Persona.P1, null, Dinero(100_000), hoy,
        null, EstadoCuenta.ACTIVA, null, "hash-casa",
    )
    private var n = 0

    private fun cadaMes(dia: Int, centimos: Long, texto: String, categoria: Categoria) = (5..9).map { mes ->
        Movimiento(
            casa.id, "m${n++}", LocalDate.of(2026, mes, dia), Dinero(centimos), texto, null, OrigenMovimiento.BANCO, categoria,
            OrigenCategoria.AUTO, null,
        )
    }

    @Test
    fun cadaCargoEncuentraSuRecibo() {
        val movimientos = cadaMes(18, -4_500, "SEGUROS INVENTADOS", Categoria.SEGUROS) +
            cadaMes(21, -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES) +
            // Sin concepto (Trade Republic): dos series que solo se distinguen por el importe.
            cadaMes(24, -1_500, "", Categoria.SUSCRIPCIONES) +
            cadaMes(26, -2_300, "", Categoria.SUSCRIPCIONES)
        val prevision = ProximosCargos.calcular(movimientos, listOf(casa), Vista.CONJUNTA, hoy, emptyList())
        assertEquals(4, prevision.cargos.size)
        prevision.cargos.forEach { cargo ->
            val recibo = reciboDe(cargo, prevision.recibos)
            assertNotNull(cargo.nombre, recibo)
            assertEquals(cargo.importe, recibo!!.importe)
            assertEquals(cargo.fecha, recibo.siguiente)
        }
    }
}
