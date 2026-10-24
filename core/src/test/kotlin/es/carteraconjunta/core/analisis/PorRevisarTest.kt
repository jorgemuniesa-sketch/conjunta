package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.ReglaCategoria
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** La bandeja «Por revisar»: qué entra, cómo se agrupa por comercio y qué palabra clave se propone. Datos inventados. */
class PorRevisarTest {

    private val hoy = LocalDate.parse("2026-10-03")
    private val casa = cuenta("cta-casa", "Banco Inventado", Titular.CONJUNTA)
    private val deAna = cuenta("cta-ana", "Banco Inventado", Titular.P1)
    private val broker = cuenta("cta-broker", "Trade Republic", Titular.P2)
    private val cuentas = listOf(casa, deAna, broker)
    private var n = 0

    private fun cuenta(id: String, banco: String, titular: Titular) = Cuenta(
        id, banco, "ES", "Cuenta $id", null, "EUR", titular, Persona.P1, null, null, null, null, EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    private fun mov(
        fecha: String,
        centimos: Long,
        texto: String,
        cuenta: Cuenta = casa,
        contraparte: String? = null,
        categoria: Categoria? = if (centimos < 0) Categoria.OTROS_GASTOS else Categoria.OTROS_INGRESOS,
        origen: OrigenCategoria? = OrigenCategoria.AUTO,
    ) = Movimiento(
        cuenta.id, "m${n++}", LocalDate.parse(fecha), Dinero(centimos), texto, contraparte, OrigenMovimiento.BANCO, categoria, origen, null,
    )

    private fun bandeja(vararg movimientos: Movimiento, vista: Vista = Vista.TOTAL) =
        PorRevisar.bandeja(movimientos.toList(), cuentas, vista, hoy)

    // ---- Qué entra ----

    @Test
    fun entranLosOtrosGastosYOtrosIngresosAutomaticosConTexto() {
        val grupos = bandeja(
            mov("2026-10-01", -1_250, "FRUTERIA EL HUERTO"),
            mov("2026-10-01", 80_000, "TRANSFERENCIA DE LUIS GASTOS DE CASA"),
            // Clasificados por una regla o a mano, o que no son «otros»: no hay nada que revisar.
            mov("2026-10-01", -4_000, "MERCADONA", categoria = Categoria.SUPERMERCADO, origen = OrigenCategoria.REGLA),
            mov("2026-10-01", -900, "QUIOSCO LA ESQUINA", origen = OrigenCategoria.MANUAL),
            mov("2026-10-01", -900, "KIOSKO CENTRAL", origen = OrigenCategoria.REGLA),
            mov("2026-10-01", -50_000, "TRASPASO", categoria = Categoria.TRASPASO, origen = OrigenCategoria.TRASPASO),
            // Aún sin clasificar: lo hará el recálculo.
            mov("2026-10-01", -700, "RECIEN LLEGADO", categoria = null, origen = null),
        )
        assertEquals(listOf("TRANSFERENCIA DE LUIS GASTOS DE CASA", "FRUTERIA EL HUERTO"), grupos.map { it.nombre })
        assertEquals(listOf(Categoria.OTROS_INGRESOS, Categoria.OTROS_GASTOS), grupos.map { it.categoria })
        assertEquals(listOf(false, true), grupos.map { it.esGasto })
    }

    @Test
    fun tradeRepublicSinTextoNoEntra() {
        val grupos = bandeja(
            mov("2026-10-02", 25_000, "", cuenta = broker),
            mov("2026-10-02", -3_000, "", cuenta = broker),
            mov("2026-10-02", -3_000, "   ", cuenta = broker, contraparte = " "),
        )
        assertEquals(emptyList<GrupoPorRevisar>(), grupos)
        assertFalse(PorRevisar.esPorRevisar(mov("2026-10-02", -3_000, "", cuenta = broker)))
        // Con texto (por ejemplo, tras importar el CSV) sí hay comercio que revisar.
        assertTrue(PorRevisar.esPorRevisar(mov("2026-10-02", -3_000, "", cuenta = broker, contraparte = "Kiosko Berlin")))
    }

    @Test
    fun soloEntranLosUltimosNoventaDiasHastaHoy() {
        val grupos = bandeja(
            mov("2026-07-06", -100, "DENTRO POR POCO"),
            mov("2026-07-05", -100, "FUERA POR POCO"),
            mov("2026-10-03", -100, "LLEGA HOY"),
            mov("2026-10-04", -100, "VIENE MANANA"),
        )
        assertEquals(LocalDate.parse("2026-07-06"), PorRevisar.desde(hoy))
        assertEquals(setOf("DENTRO POR POCO", "LLEGA HOY"), grupos.map { it.nombre }.toSet())
    }

    @Test
    fun respetaLaVista() {
        val movimientos = arrayOf(
            mov("2026-10-01", -1_000, "LIBRERIA CALAMO", cuenta = casa),
            mov("2026-10-01", -2_000, "PELUQUERIA NUEVO ESTILO", cuenta = deAna),
        )
        assertEquals(listOf("LIBRERIA CALAMO"), bandeja(*movimientos, vista = Vista.CONJUNTA).map { it.nombre })
        assertEquals(listOf("PELUQUERIA NUEVO ESTILO"), bandeja(*movimientos, vista = Vista.P1).map { it.nombre })
        assertEquals(emptyList<String>(), bandeja(*movimientos, vista = Vista.P2).map { it.nombre })
        assertEquals(2, bandeja(*movimientos).size)
    }

    // ---- Cómo se agrupa ----

    @Test
    fun unComercioConSufijosDistintosEsUnSoloGrupo() {
        val grupos = bandeja(
            mov("2026-09-01", -1_000, "PANADERIA SANTA ENGRACIA 0123456"),
            mov("2026-09-08", -1_500, "PANADERIA SANTA ENGRACIA 7788990 ZARAGOZA"),
            mov("2026-09-15", -500, "COMPRA TARJ. 4821 PANADERIA SANTA ENGRACIA 15/09"),
            mov("2026-09-20", -700, "PANADERIA SANTA ENGRACIA"),
            mov("2026-09-21", -700, "PANADERIA SANTA ENGRACIA"),
        )
        val grupo = grupos.single()
        assertEquals(5, grupo.cantidad)
        assertEquals(Dinero(4_400), grupo.total)
        // El nombre es el texto más repetido, tal cual lo da el banco.
        assertEquals("PANADERIA SANTA ENGRACIA", grupo.nombre)
        assertEquals("panaderia santa", grupo.clave)
        assertEquals("panaderia santa", grupo.palabra)
        // Del más reciente al más antiguo.
        assertEquals(
            listOf("2026-09-21", "2026-09-20", "2026-09-15", "2026-09-08", "2026-09-01"),
            grupo.movimientos.map { it.fecha.toString() },
        )
    }

    @Test
    fun losTextosCasiIgualesVanJuntos() {
        val grupos = bandeja(
            mov("2026-09-01", -1_000, "Frutería El Huerto"),
            mov("2026-09-08", -1_500, "FRUTERIA EL HUERTO S.L."),
            mov("2026-09-15", -500, "PAGO EN FRUTERIA  EL   HUERTO, ZARAGOZA"),
        )
        assertEquals(1, grupos.size)
        assertEquals(3, grupos.single().cantidad)
        assertEquals("fruteria el huerto", grupos.single().palabra)
        // Ningún texto se repite: el nombre es el más corto, el que menos relleno lleva.
        assertEquals("Frutería El Huerto", grupos.single().nombre)
    }

    @Test
    fun laContraparteMandaSobreLaDescripcion() {
        val grupos = bandeja(
            mov("2026-09-01", -1_000, "RECIBO 000123 SEPTIEMBRE", contraparte = "Gimnasio Delicias SL"),
            mov("2026-08-01", -1_000, "RECIBO 000098 AGOSTO", contraparte = "GIMNASIO DELICIAS SL"),
        )
        assertEquals(1, grupos.size)
        assertEquals("gimnasio delicias", grupos.single().clave)
        assertEquals("gimnasio delicias", grupos.single().palabra)
    }

    @Test
    fun losGastosYLosIngresosDeUnMismoComercioVanAparte() {
        val grupos = bandeja(
            mov("2026-09-01", -5_000, "TIENDA LA COMETA"),
            mov("2026-09-03", 5_000, "TIENDA LA COMETA"),
        )
        assertEquals(2, grupos.size)
        assertEquals(setOf(Categoria.OTROS_GASTOS, Categoria.OTROS_INGRESOS), grupos.map { it.categoria }.toSet())
        assertEquals(listOf(Dinero(5_000), Dinero(5_000)), grupos.map { it.total })
    }

    @Test
    fun vanDeMayorAMenorImporteYDespuesPorNombre() {
        val grupos = bandeja(
            mov("2026-09-01", -1_000, "BAZAR ORIENTE"),
            mov("2026-09-02", -1_000, "BAZAR ORIENTE"),
            mov("2026-09-03", -9_000, "TALLER RUEDAS"),
            mov("2026-09-04", -2_000, "ACADEMIA IDIOMAS"),
        )
        assertEquals(listOf("TALLER RUEDAS", "ACADEMIA IDIOMAS", "BAZAR ORIENTE"), grupos.map { it.nombre })
        assertEquals(listOf(1, 1, 2), grupos.map { it.cantidad })
    }

    @Test
    fun unTextoSinLetrasSeAgrupaPorSuTextoYSeProponeEntero() {
        val grupos = bandeja(
            mov("2026-09-01", -3_000, "0049 1234"),
            mov("2026-09-02", -3_000, "0049 1234"),
            mov("2026-09-03", -2_000, "7781"),
            // Demasiado corto para servir de regla: no se propone nada.
            mov("2026-09-04", -1_000, "77"),
        )
        assertEquals(listOf("0049 1234", "7781", "77"), grupos.map { it.clave })
        assertEquals(listOf("0049 1234", "7781", ""), grupos.map { it.palabra })
        assertEquals(listOf(2, 1, 1), grupos.map { it.cantidad })
    }

    // ---- La palabra clave que se propone ----

    @Test
    fun laPalabraPropuestaEsElComercioSinRellenoNiNumeros() {
        assertEquals("fruteria el huerto", PorRevisar.palabraPropuesta("COMPRA TARJ. 4821 FRUTERIA EL HUERTO 03/10"))
        // Las equis de una tarjeta tapada no son el comercio (ni una palabra que encajaría con todas las compras con tarjeta).
        assertEquals("mercadona valencia", PorRevisar.palabraPropuesta("COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA VALENCIA"))
        assertEquals("mercadona valencia", PorRevisar.palabraPropuesta("COMPRA TARJ. 5402XXXX MERCADONA VALENCIA 02/10"))
        assertEquals("mercadona valencia", Comercios.clave("COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA VALENCIA"))
        assertEquals("gimnasio delicias", PorRevisar.palabraPropuesta("GIMNASIO DELICIAS CUOTA"))
        assertEquals("libreria calamo", PorRevisar.palabraPropuesta("Librería Cálamo"))
        assertEquals("luis gastos", PorRevisar.palabraPropuesta("TRANSFERENCIA DE LUIS GASTOS DE CASA"))
        // Un signo o una cifra cortan el comercio: se queda la primera palabra.
        assertEquals("netflix", PorRevisar.palabraPropuesta("Netflix.com 0915"))
        assertEquals("taller", PorRevisar.palabraPropuesta("TALLER 24H RUEDAS"))
        assertEquals("amzn mktp", PorRevisar.palabraPropuesta("AMZN MKTP ES*2K4LL0"))
        // Un artículo al final no se queda colgando.
        assertEquals("bodega", PorRevisar.palabraPropuesta("BODEGA LA 22"))
    }

    @Test
    fun sinPalabrasQueValganNoSeProponeNada() {
        assertEquals("", PorRevisar.palabraPropuesta("0049 1234 5678"))
        assertEquals("", PorRevisar.palabraPropuesta("PAGO CON TARJETA"))
        assertEquals("", PorRevisar.palabraPropuesta(""))
    }

    @Test
    fun laPalabraPropuestaNoPasaDelLargoDeUnaRegla() {
        assertEquals(
            "asociaciondevecinosdelbarrio",
            PorRevisar.palabraPropuesta("ASOCIACIONDEVECINOSDELBARRIO COMUNIDADDEPROPIETARIOSUNIDOS"),
        )
        assertEquals(PorRevisar.LARGO_MAXIMO, PorRevisar.palabraPropuesta("A".repeat(60)).length)
    }

    @Test
    fun laPalabraDelGrupoEsLaQueEstaEnMasMovimientos() {
        val grupo = bandeja(
            mov("2026-09-01", -1_000, "FRUTERIA EL HUERTO"),
            mov("2026-09-02", -1_000, "FRUTERIA EL HUERTO"),
            // El mismo comercio escrito sin el artículo: la palabra larga ya no vale para todos.
            mov("2026-09-03", -1_000, "FRUTERIA HUERTO"),
        ).single()
        assertEquals("fruteria", grupo.palabra)

        val todosIguales = bandeja(
            mov("2026-09-01", -1_000, "FRUTERIA EL HUERTO"),
            mov("2026-09-02", -1_000, "FRUTERIA EL HUERTO 123"),
        ).single()
        assertEquals("fruteria el huerto", todosIguales.palabra)
    }

    @Test
    fun conLaReglaDeLaPalabraPropuestaTodoElGrupoSaleDeLaBandeja() {
        val movimientos = listOf(
            mov("2026-09-01", -1_000, "COMPRA TARJ. 4821 PELUQUERIA NUEVO ESTILO 01/09"),
            mov("2026-09-20", -1_800, "PELUQUERIA NUEVO ESTILO"),
            mov("2026-09-25", -2_300, "ENCUADERNACION CALAMO"),
        )
        val grupo = PorRevisar.bandeja(movimientos, cuentas, Vista.TOTAL, hoy).first { it.clave == "peluqueria nuevo" }
        val regla = ReglaCategoria("propia-salud-${grupo.palabra}", grupo.palabra, Categoria.SALUD, 100)
        val recalculados = Categorizador.aplicar(movimientos, cuentas, emptyList(), ReglasIniciales.reglas + regla)
        assertEquals(listOf("ENCUADERNACION CALAMO"), PorRevisar.bandeja(recalculados, cuentas, Vista.TOTAL, hoy).map { it.nombre })
    }

    // ---- Sin concepto y compras supuestas (mejoras de octubre) ----

    @Test
    fun lasSalidasSinConceptoVanAparteDeLaMasRecienteYSeEnsenanCinco() {
        val sinTexto = (1..7).map { mov("2026-09-2$it", -1_000L * it, "", cuenta = broker) }
        val revision = PorRevisar.revision(
            sinTexto + listOf(
                // Lo que entra sin texto (unos intereses) no: «Es un Bizum» no tiene sentido ahí.
                mov("2026-10-02", 2_500, "", cuenta = broker),
                // Lo que ya se dijo a mano, o lo que la app sabe qué es (inversión), tampoco.
                mov("2026-10-02", -3_000, "", cuenta = broker, categoria = Categoria.BIZUM, origen = OrigenCategoria.MANUAL),
                mov("2026-10-02", -5_000, "", cuenta = broker, categoria = Categoria.INVERSION),
                mov("2026-10-01", -1_250, "FRUTERIA EL HUERTO"),
            ),
            cuentas, Vista.TOTAL, hoy,
        )
        assertEquals(listOf("FRUTERIA EL HUERTO"), revision.grupos.map { it.nombre })
        assertEquals(sinTexto.reversed().map { it.id }, revision.sinConcepto.map { it.id })
        assertEquals(sinTexto.reversed().take(5).map { it.id }, revision.sinConceptoALaVista.map { it.id })
        assertEquals(1 + 7, revision.cantidad)
        // Solo los de la vista: la cuenta de Trade Republic es de Luis.
        assertTrue(PorRevisar.revision(sinTexto, cuentas, Vista.P1, hoy).isEmpty())
        assertTrue(PorRevisar.esSinConcepto(sinTexto.first()))
    }

    @Test
    fun lasComprasSupuestasSeAgrupanPorComercioSoloLasQueMerecenUnaRegla() {
        fun compra(fecha: String, centimos: Long, texto: String) = mov(fecha, centimos, texto, categoria = Categoria.COMPRAS)
        val revision = PorRevisar.revision(
            listOf(
                // Dos pagos en la misma tienda, aunque el banco lo escriba de dos formas: un grupo, con su palabra.
                compra("2026-09-20", -1_200, "COMPRA TARJ. 5402XXXX TIENDA INVENTADA ZARAGOZA 20/09"),
                compra("2026-09-28", -800, "PAGO MOVIL EN TIENDA INVENTADA"),
                // Una sola compra de 60 €: sale; una sola de 9 €, no (una regla no merece la pena).
                compra("2026-09-25", -6_000, "COMPRA TARJ. 5402XXXX FERRETERIA INVENTADA"),
                compra("2026-09-26", -900, "COMPRA TARJ. 5402XXXX QUIOSCO INVENTADO"),
                // En compras por una palabra clave o por su tipo de comercio, o puesta a mano: no es supuesta.
                compra("2026-09-27", -3_000, "COMPRA TARJ. 5402XXXX ZARA").copy(origenCategoria = OrigenCategoria.REGLA),
                compra("2026-09-27", -3_000, "COMPRA TARJ. 5402XXXX GRANDES ALMACENES").copy(mcc = "5311"),
                compra("2026-09-27", -3_000, "COMPRA TARJ. 5402XXXX OTRA TIENDA").copy(origenCategoria = OrigenCategoria.MANUAL),
            ),
            cuentas, Vista.TOTAL, hoy,
        )
        assertEquals(emptyList<GrupoPorRevisar>(), revision.grupos)
        assertEquals(2, revision.supuestos.size)
        val (tienda, ferreteria) = revision.supuestos
        assertEquals(2, tienda.cantidad)
        assertEquals("tienda inventada", tienda.palabra)
        assertEquals(Categoria.COMPRAS, tienda.categoria)
        assertTrue(tienda.esGasto)
        assertEquals(Dinero(2_000), tienda.total)
        assertEquals("ferreteria inventada", ferreteria.palabra)
        assertEquals(3, revision.cantidad)
    }

    @Test
    fun comoMuchoOchoComerciosDeComprasSupuestasLosQueMasSeRepiten() {
        val compras = (1..12).flatMap { i ->
            (1..(if (i <= 9) 2 else 3)).map { mov("2026-09-1$it", -500, "COMPRA TARJ. 5402XXXX TIENDA ${"ABCDEFGHIJKL"[i - 1]}X", categoria = Categoria.COMPRAS) }
        }
        val supuestos = PorRevisar.revision(compras, cuentas, Vista.TOTAL, hoy).supuestos
        assertEquals(PorRevisar.MAX_SUPUESTOS, supuestos.size)
        assertEquals(listOf(3, 3, 3), supuestos.take(3).map { it.cantidad })
    }
}
