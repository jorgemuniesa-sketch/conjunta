package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.TR_P1
import es.carteraconjunta.core.categorias.Datos.TR_P2
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.ReglaCategoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reglas por la cuenta de destino (mejoras de octubre): una palabra clave que es un IBAN encaja con lo que va a (o viene
 * de) esa cuenta según el banco, gane a las palabras genéricas y no mire el texto. IBAN inventados.
 */
class ReglasPorCuentaTest {

    private val conjunta = IBERCAJA.copy(ibanUltimos4 = "1111")
    private val trAna = TR_P1.copy(ibanUltimos4 = "2222")
    private val trLuis = TR_P2.copy(ibanUltimos4 = "3333")
    private val cuentas = listOf(conjunta, trAna, trLuis)
    private val hipoteca = "ES00 0000 0000 0000 0000 4444"
    private val academia = "ES00 0000 0000 0000 0000 5555"
    private val aAna = "ES00 0000 0000 0000 0000 2222"

    /** La regla «Transferencia Interna → Vivienda» que puso el dueño, la de antes de las reglas por cuenta. */
    private val generica = ReglaCategoria("propia-vivienda-transferencia interna", "transferencia interna", Categoria.VIVIENDA, 10)

    private fun porCuenta(iban: String, categoria: Categoria) =
        ReglaCategoria("propia-${categoria.id}-${Categorizador.palabraDeCuenta(iban)}", Categorizador.palabraDeCuenta(iban)!!, categoria, 10)

    private fun aplicar(vararg movimientos: Movimiento, reglas: List<ReglaCategoria>, con: List<Cuenta> = cuentas) =
        Categorizador.aplicar(movimientos.toList(), con, emptyList(), ReglasIniciales.reglas + reglas).associateBy { it.id }

    @Test
    fun laPalabraDeUnaCuentaEsElIbanJuntoYEnMinusculas() {
        assertEquals("es0000000000000000004444", Categorizador.palabraDeCuenta(hipoteca))
        assertEquals("es0000000000000000004444", Categorizador.palabraDeCuenta("ES00-0000-0000-0000-0000-4444"))
        assertTrue(Categorizador.esPalabraDeCuenta("es0000000000000000004444"))
        assertEquals("4444", Categorizador.finalDeCuenta("es0000000000000000004444"))
        // Una palabra corriente, un trozo de IBAN o un IBAN con espacios (como lo escribe alguien) no son una regla por cuenta.
        for (palabra in listOf("mercadona", "es00", "transferencia interna", "es00 0000 0000 0000 0000 4444")) {
            assertFalse(palabra, Categorizador.esPalabraDeCuenta(palabra))
        }
        assertNull(Categorizador.palabraDeCuenta("Transferencia Interna"))
    }

    @Test
    fun laPalabraGenericaSobraCuandoLasReglasPorCuentaHacenSuTrabajo() {
        val hipotecaMov = mov("h", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca)
        val aTrAna = mov("t", conjunta, "2026-10-01", -100_000, "Transferencia Interna").copy(cuentaOtraParte = aAna)
        val entrada = mov("e", trAna, "2026-10-01", 100_000, "")
        val academiaMov = mov("a", conjunta, "2026-10-03", -6_000, "Transferencia Interna").copy(cuentaOtraParte = academia)
        fun sobra(movs: List<Movimiento>, reglas: List<ReglaCategoria>) =
            ReglaNueva.sobra(movs, cuentas, emptyList(), ReglasIniciales.reglas + generica + reglas, generica)

        // La hipoteca ya va por su cuenta y el traspaso a Trade Republic es traspaso: quitar la palabra no cambia nada.
        assertTrue(sobra(listOf(hipotecaMov, aTrAna, entrada), listOf(porCuenta(hipoteca, Categoria.VIVIENDA))))
        // Sin regla por cuenta, la palabra es la que hace el trabajo.
        assertFalse(sobra(listOf(hipotecaMov, aTrAna, entrada), emptyList()))
        // Si aún se lleva algo que ninguna regla por cuenta cubre (la academia), quitarla lo cambiaría: no sobra.
        assertFalse(sobra(listOf(hipotecaMov, academiaMov), listOf(porCuenta(hipoteca, Categoria.VIVIENDA))))
        assertTrue(sobra(listOf(hipotecaMov, academiaMov), listOf(porCuenta(hipoteca, Categoria.VIVIENDA), porCuenta(academia, Categoria.EDUCACION))))
        // Una palabra que nombra a alguien no es de estas.
        val nombra = ReglaCategoria("propia-vivienda-casero", "casero", Categoria.VIVIENDA, 10)
        assertFalse(ReglaNueva.sobra(listOf(hipotecaMov), cuentas, emptyList(), listOf(nombra, porCuenta(hipoteca, Categoria.VIVIENDA)), nombra))
    }

    @Test
    fun loQueVaALaCuentaDeLaHipotecaVaSoloAViviendaSinLaReglaGenerica() {
        // Los 400 € de la hipoteca, «Transferencia Interna» como todo lo de Ibercaja: con la regla por su cuenta van solos a
        // vivienda; otra transferencia interna a otra cuenta de fuera no se lleva esa regla.
        val movs = aplicar(
            mov("h", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca),
            mov("o", conjunta, "2026-10-03", -6_000, "Transferencia Interna").copy(cuentaOtraParte = academia),
            reglas = listOf(porCuenta(hipoteca, Categoria.VIVIENDA)),
        )
        assertEquals(Categoria.VIVIENDA, movs.getValue("h").categoria)
        assertEquals(Categoria.OTROS_GASTOS, movs.getValue("o").categoria)
    }

    @Test
    fun laReglaPorCuentaGanaALasPalabrasGenericas() {
        // Con la regla del dueño puesta, lo de la academia (fuera de la app) iría a vivienda; su regla por cuenta lo lleva a
        // educación. Y la hipoteca sigue en vivienda por su cuenta, no por la palabra.
        val reglas = listOf(generica, porCuenta(academia, Categoria.EDUCACION), porCuenta(hipoteca, Categoria.VIVIENDA))
        val movs = aplicar(
            mov("h", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca),
            mov("a", conjunta, "2026-10-03", -6_000, "Transferencia Interna").copy(cuentaOtraParte = academia),
            reglas = reglas,
        )
        assertEquals(Categoria.EDUCACION, movs.getValue("a").categoria)
        val h = movs.getValue("h")
        assertEquals(Categoria.VIVIENDA, h.categoria)
        assertEquals(Categorizador.palabraDeCuenta(hipoteca), Categorizador.porPalabras(h, ReglasIniciales.reglas + reglas, cuentas)?.palabra)
        // Le gana también a una palabra de fábrica que esté en el texto.
        val conTexto = aplicar(
            mov("m", conjunta, "2026-10-04", -6_000, "TRANSFERENCIA A FAVOR DE MERCADONA").copy(cuentaOtraParte = academia),
            reglas = reglas,
        )
        assertEquals(Categoria.EDUCACION, conTexto.getValue("m").categoria)
    }

    @Test
    fun noMiraElTextoNiGanaAUnTraspaso() {
        // El IBAN escrito en el concepto no cuenta: solo la cuenta que da el banco.
        val reglas = listOf(porCuenta(academia, Categoria.EDUCACION))
        val movs = aplicar(
            mov("t", conjunta, "2026-10-03", -6_000, "PAGO A ES0000000000000000005555"),
            reglas = reglas,
        )
        assertEquals(Categoria.OTROS_GASTOS, movs.getValue("t").categoria)
        // Lo que va a una cuenta de la app es un traspaso aunque alguien haya hecho una regla con su IBAN.
        val traspaso = aplicar(
            mov("s", conjunta, "2026-10-01", -100_000, "Transferencia Interna").copy(cuentaOtraParte = aAna),
            mov("e", trAna, "2026-10-01", 100_000),
            reglas = listOf(porCuenta(aAna, Categoria.VIVIENDA)),
        )
        assertEquals(Categoria.TRASPASO, traspaso.getValue("s").categoria)
        assertEquals(Categoria.TRASPASO, traspaso.getValue("e").categoria)
    }

    @Test
    fun vaEnElSentidoDeSuCategoria() {
        // Una regla de nómina por la cuenta de la empresa vale para lo que entra de ella, no para lo que se le paga.
        val empresa = "ES00 0000 0000 0000 0000 6666"
        val reglas = listOf(porCuenta(empresa, Categoria.NOMINA))
        val movs = aplicar(
            mov("n", conjunta, "2026-10-01", 180_000, "Transferencia recibida").copy(cuentaOtraParte = empresa),
            mov("p", conjunta, "2026-10-02", -2_000, "Transferencia emitida").copy(cuentaOtraParte = empresa),
            reglas = reglas,
        )
        assertEquals(Categoria.NOMINA, movs.getValue("n").categoria)
        assertEquals(Categoria.OTROS_GASTOS, movs.getValue("p").categoria)
    }

    @Test
    fun unaPalabraVuestraHechaSoloDeOperacionEncajaConCualquierTransferencia() {
        fun propia(palabra: String, categoria: Categoria = Categoria.VIVIENDA) = ReglaCategoria("propia-${categoria.id}-$palabra", palabra, categoria, 10)
        for (palabra in listOf("transferencia interna", "Transferencia Interna", "interna", "TRANSF. EMITIDA", "transferencia a favor de")) {
            assertTrue(palabra, Categorizador.encajaConCualquierTransferencia(propia(palabra)))
        }
        // Lo que nombra a alguien, una regla por cuenta, una de traspaso, una de fábrica o solo palabras de enlace: no.
        assertFalse(Categorizador.encajaConCualquierTransferencia(propia("transferencia hipoteca inventada")))
        assertFalse(Categorizador.encajaConCualquierTransferencia(propia("es0000000000000000004444")))
        assertFalse(Categorizador.encajaConCualquierTransferencia(propia("interna", Categoria.TRASPASO)))
        assertFalse(Categorizador.encajaConCualquierTransferencia(propia("a favor de")))
        assertFalse(Categorizador.encajaConCualquierTransferencia(ReglasIniciales.reglas.first { it.palabra == "mercadona" }))
        assertTrue(Categorizador.encajaConCualquierTransferencia(generica))
    }

    @Test
    fun laCuentaDeFueraSoloSiElBancoLaDaYNoEsDeLaApp() {
        assertEquals(
            "es0000000000000000004444",
            Categorizador.cuentaDeFuera(mov("h", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca), cuentas),
        )
        assertNull(Categorizador.cuentaDeFuera(mov("s", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = aAna), cuentas))
        assertNull(Categorizador.cuentaDeFuera(mov("x", conjunta, "2026-10-02", -40_000, "Transferencia Interna"), cuentas))
    }

    @Test
    fun loQueCambiaUnaReglaPorCuentaSeCuentaAntesDeGuardarla() {
        val movs = listOf(
            mov("h1", conjunta, "2026-09-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca),
            mov("h2", conjunta, "2026-10-02", -40_000, "Transferencia Interna").copy(cuentaOtraParte = hipoteca),
            mov("o", conjunta, "2026-10-03", -6_000, "Transferencia Interna").copy(cuentaOtraParte = academia),
        )
        val cambios = ReglaNueva.cambios(movs, cuentas, emptyList(), ReglasIniciales.reglas, porCuenta(hipoteca, Categoria.VIVIENDA))
        assertEquals(listOf("h1", "h2"), cambios.map { it.id })
    }
}
