package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.pareja.DatosPareja.ANA_Y_LUIS
import es.carteraconjunta.core.pareja.DatosPareja.CASA
import es.carteraconjunta.core.pareja.DatosPareja.CUENTAS
import es.carteraconjunta.core.pareja.DatosPareja.DE_ANA
import es.carteraconjunta.core.pareja.DatosPareja.DE_LUIS
import es.carteraconjunta.core.pareja.DatosPareja.cuenta
import es.carteraconjunta.core.pareja.DatosPareja.mov
import es.carteraconjunta.core.pareja.DatosPareja.reglas
import es.carteraconjunta.core.pareja.DatosPareja.traspaso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AportacionesTest {

    private fun clasificar(movimientos: List<Movimiento>, reglas: ReglasPareja = ANA_Y_LUIS) =
        Aportaciones.clasificar(movimientos, CUENTAS, reglas)

    /** De quién es la única entrada de [movimientos] en la conjunta, y por qué. */
    private fun deQuien(movimientos: List<Movimiento>, reglas: ReglasPareja = ANA_Y_LUIS): Pair<Persona?, Pista> {
        val r = clasificar(movimientos, reglas)
        assertEquals("No tenía que quedar nada aparte", emptyList<EntradaAparte>(), r.aparte)
        return r.aportaciones.single().let { it.persona to it.pista }
    }

    private fun deQuien(texto: String, reglas: ReglasPareja = ANA_Y_LUIS, contraparte: String? = null) =
        deQuien(listOf(mov("m", CASA, "2026-10-01", 80_000, texto, contraparte)), reglas)

    private fun motivo(m: Movimiento, reglas: ReglasPareja = ANA_Y_LUIS): MotivoAparte {
        val r = clasificar(listOf(m), reglas)
        assertEquals("No tenía que contar como aportación", emptyList<Aportacion>(), r.aportaciones)
        return r.aparte.single().motivo
    }

    // ---- Qué entradas se miran ----

    @Test
    fun sinCuentaConjuntaNoHayAportaciones() {
        val soloPersonales = listOf(DE_ANA, DE_LUIS)
        val movimientos = listOf(mov("m", DE_ANA, "2026-10-01", 80_000, "TRANSFERENCIA DE LUIS"))
        assertFalse(Aportaciones.hayConjunta(soloPersonales))
        assertEquals(EntradasConjunta.VACIAS, Aportaciones.clasificar(movimientos, soloPersonales, ANA_Y_LUIS))
        assertTrue(Aportaciones.hayConjunta(CUENTAS))
    }

    @Test
    fun soloCuentanLasEntradasDeLaConjunta() {
        val r = clasificar(
            listOf(
                mov("gasto", CASA, "2026-10-02", -4_500, "MERCADONA LUIS", categoria = Categoria.SUPERMERCADO),
                mov("nomina", DE_ANA, "2026-10-01", 220_000, "NOMINA ANA", categoria = Categoria.NOMINA),
                mov("cero", CASA, "2026-10-01", 0, "AJUSTE ANA"),
                mov("otra", cuenta("no-esta", Titular.CONJUNTA), "2026-10-01", 5_000, "ANA"),
                mov("entra", CASA, "2026-10-01", 80_000, "TRANSFERENCIA DE LUIS"),
            ),
        )
        assertEquals(listOf("entra"), r.aportaciones.map { it.movimiento.id })
        assertEquals(emptyList<EntradaAparte>(), r.aparte)
    }

    @Test
    fun vanDeLaMasRecienteALaMasAntigua() {
        val r = clasificar(
            listOf(
                mov("b", CASA, "2026-09-01", 100, "ANA"),
                mov("c", CASA, "2026-10-01", 100, "LUIS"),
                mov("a", CASA, "2026-10-01", 100, "ANA"),
                mov("d", CASA, "2026-08-15", 100, "SIN NOMBRE"),
            ),
        )
        assertEquals(listOf("a", "c", "b", "d"), r.aportaciones.map { it.movimiento.id })
    }

    // ---- Traspasos emparejados ----

    @Test
    fun laEntradaDeUnTraspasoEsDeQuienLoHaceDigaLoQueDigaElTexto() {
        val deAna = traspaso("t1", DE_ANA, CASA, "2026-10-01", 85_000, "TRASPASO A CUENTA DE CASA")
        assertEquals(Persona.P1 to Pista.TRASPASO, deQuien(deAna))
        // Aunque el texto nombre a la otra persona, o hable de una devolución, manda de dónde sale el dinero.
        val deLuis = traspaso("t2", DE_LUIS, CASA, "2026-10-01", 80_000, "PARA ANA DEVOLUCION")
        assertEquals(Persona.P2 to Pista.TRASPASO, deQuien(deLuis))
    }

    @Test
    fun unTraspasoEntreDosConjuntasNoEsAportacion() {
        val ahorro = cuenta("ahorro", Titular.CONJUNTA)
        val movimientos = traspaso("t", ahorro, CASA, "2026-10-01", 50_000, "TRASPASO DE ANA")
        val r = Aportaciones.clasificar(movimientos, CUENTAS + ahorro, ANA_Y_LUIS)
        assertEquals(emptyList<Aportacion>(), r.aportaciones)
        assertEquals(listOf(MotivoAparte.ENTRE_CONJUNTAS), r.aparte.map { it.motivo })
    }

    @Test
    fun unTraspasoSinSuOtraPataSeMiraPorElTexto() {
        // La salida quedó fuera de lo leído.
        val entrada = traspaso("t", DE_ANA, CASA, "2026-10-01", 85_000, "TRASPASO LUIS").last()
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien(listOf(entrada)))

        // O su cuenta ya no está entre las de la app.
        val desconocida = cuenta("vieja", Titular.P1)
        val conSalidaHuerfana = traspaso("t", desconocida, CASA, "2026-10-01", 85_000, "TRASPASO")
        assertEquals(null to Pista.NINGUNA, deQuien(conSalidaHuerfana))
    }

    @Test
    fun unTraspasoPuestoAManoSinParSeMiraPorElTexto() {
        // Luis manda dinero desde un banco que la app no ve y alguien lo marcó como traspaso para que no cuente de ingreso.
        val m = mov("m", CASA, "2026-10-01", 80_000, "TRANSFERENCIA DE LUIS GASTOS DE CASA", categoria = Categoria.TRASPASO)
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien(listOf(m)))
    }

    // ---- Texto ----

    @Test
    fun elNombreEnElTextoIdentificaSinMayusculasNiTildes() {
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien("TRANSFERENCIA DE LUIS GASTOS DE CASA"))
        assertEquals(Persona.P1 to Pista.TEXTO, deQuien("transf. inmediata de: ana, casa"))
        val conTilde = reglas("Ángela", "José María")
        assertEquals(Persona.P1 to Pista.TEXTO, deQuien("TRANSFERENCIA ANGELA RUIZ", conTilde))
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien("Transferencia de   José  María", conTilde))
    }

    @Test
    fun laContraparteTambienCuenta() {
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien("TRANSFERENCIA RECIBIDA", contraparte = "LUIS GARCIA INVENTADO"))
    }

    @Test
    fun elNombreSoloCuentaComoPalabraCompleta() {
        assertEquals(null to Pista.NINGUNA, deQuien("TRANSFERENCIA DE MARIANA"))
        assertEquals(null to Pista.NINGUNA, deQuien("INGRESO SEMANA SANTA"))
        assertEquals(null to Pista.NINGUNA, deQuien("TRANSFERENCIA DE LUISA"))
        assertEquals(Persona.P1 to Pista.TEXTO, deQuien("TRANSF/ANA/CASA"))
    }

    @Test
    fun sinNingunNombreQuedaSinIdentificar() {
        assertEquals(null to Pista.NINGUNA, deQuien("TRANSFERENCIA RECIBIDA"))
        assertEquals(null to Pista.NINGUNA, deQuien(""))
    }

    @Test
    fun conLosDosNombresQuedaSinIdentificar() {
        assertEquals(null to Pista.LAS_DOS, deQuien("TRANSFERENCIA DE ANA Y LUIS"))
        assertEquals(null to Pista.LAS_DOS, deQuien("TRANSFERENCIA DE LUIS", contraparte = "ANA INVENTADA"))
    }

    @Test
    fun unNombreDentroDelOtroGanaElMasLargoDondeEsta() {
        val contenidos = reglas("Ana", "Ana María")
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien("TRANSFERENCIA DE ANA MARIA PEREZ", contenidos))
        assertEquals(Persona.P1 to Pista.TEXTO, deQuien("TRANSFERENCIA DE ANA PEREZ", contenidos))
        // Si además del nombre largo está el corto por su cuenta, son las dos.
        assertEquals(null to Pista.LAS_DOS, deQuien("DE ANA MARIA Y DE ANA", contenidos))
        // Con las personas cambiadas sale lo mismo.
        val alReves = reglas("Ana María", "Ana")
        assertEquals(Persona.P1 to Pista.TEXTO, deQuien("TRANSFERENCIA DE ANA MARIA PEREZ", alReves))
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien("TRANSFERENCIA DE ANA PEREZ", alReves))

        val parecidos = reglas("Luis", "Luisa")
        assertEquals(Persona.P1 to Pista.TEXTO, deQuien("TRANSFERENCIA DE LUIS", parecidos))
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien("TRANSFERENCIA DE LUISA", parecidos))
    }

    @Test
    fun conElMismoNombreNoSeDistinguenHastaQueHayPalabras() {
        val tocayos = reglas("Alex", "Alex")
        assertEquals(null to Pista.LAS_DOS, deQuien("TRANSFERENCIA DE ALEX", tocayos))
        val conPalabras = reglas("Alex", "Alex", palabrasP1 = listOf("alex ruiz"), palabrasP2 = listOf("alex soto"))
        assertEquals(Persona.P1 to Pista.TEXTO, deQuien("TRANSFERENCIA DE ALEX RUIZ", conPalabras))
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien("TRANSFERENCIA DE ALEX SOTO", conPalabras))
    }

    @Test
    fun lasPalabrasPropiasIdentifican() {
        val conPalabras = reglas("Ana", "Luis", palabrasP1 = listOf("Talleres del Ebro"), palabrasP2 = listOf("gastos casa", ""))
        assertEquals(Persona.P1 to Pista.TEXTO, deQuien("NOMINA TALLERES DEL EBRO SL", conPalabras))
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien("TRANSF. GASTOS CASA OCTUBRE", conPalabras))
        // Una palabra vacía no encaja con nada, y una palabra a medias tampoco.
        assertEquals(null to Pista.NINGUNA, deQuien("TRANSF. GASTOS CASAS", conPalabras))
        assertEquals(listOf("luis", "gastos casa"), conPalabras.pistasDe(Persona.P2))
    }

    @Test
    fun sinNombresNoSeIdentificaNada() {
        assertEquals(null to Pista.NINGUNA, deQuien("TRANSFERENCIA DE ANA", reglas("", "  ")))
        assertEquals(null to Pista.NINGUNA, deQuien("TRANSFERENCIA DE ANA", ReglasPareja(emptyMap())))
    }

    // ---- Lo que no es una aportación ----

    @Test
    fun losInteresesNoSonAportacion() {
        assertEquals(MotivoAparte.INTERESES, motivo(mov("m", CASA, "2026-10-01", 212, "LIQUIDACION INTERESES", categoria = Categoria.INTERESES)))
        // Aunque el texto nombre a alguien.
        assertEquals(MotivoAparte.INTERESES, motivo(mov("m", CASA, "2026-10-01", 212, "INTERESES CUENTA ANA", categoria = Categoria.INTERESES)))
    }

    @Test
    fun elAbonoDeUnComercioNoEsAportacion() {
        // Una entrada con categoría de gasto es el abono de un comercio o de un organismo.
        assertEquals(MotivoAparte.DEVOLUCION, motivo(mov("m", CASA, "2026-10-01", 2_999, "AMAZON MARKETPLACE", categoria = Categoria.COMPRAS)))
        assertEquals(MotivoAparte.DEVOLUCION, motivo(mov("m", CASA, "2026-10-01", 31_000, "AGENCIA TRIBUTARIA", categoria = Categoria.IMPUESTOS)))
        assertEquals(MotivoAparte.DEVOLUCION, motivo(mov("m", CASA, "2026-10-01", 1_500, "ABONO LUIS", categoria = Categoria.OTROS_GASTOS)))
    }

    @Test
    fun unaDevolucionPorSuTextoNoEsAportacion() {
        listOf(
            "DEVOLUCION RECIBO ENDESA",
            "Devolución compra",
            "DEVOLUCIONES VARIAS",
            "REEMBOLSO SEGURO",
            "REFUND 1234",
            "ANULACION OPERACION TARJETA",
            "RETROCESION COMISION",
            "BONIFICACION RECIBOS",
            "CASHBACK TARJETA",
            "DEVOLUCION DE LUIS",
        ).forEach { texto ->
            assertEquals(texto, MotivoAparte.DEVOLUCION, motivo(mov("m", CASA, "2026-10-01", 2_000, texto)))
        }
        assertEquals(MotivoAparte.DEVOLUCION, motivo(mov("m", CASA, "2026-10-01", 2_000, "ABONO", contraparte = "REEMBOLSOS SA", categoria = null)))
    }

    @Test
    fun nominaBizumEfectivoYSinCategoriaSiPuedenSerAportacion() {
        val conPalabra = reglas("Ana", "Luis", palabrasP2 = listOf("fontaneria inventada"))
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien(listOf(mov("m", CASA, "2026-10-01", 190_000, "NOMINA FONTANERIA INVENTADA", categoria = Categoria.NOMINA)), conPalabra))
        assertEquals(Persona.P1 to Pista.TEXTO, deQuien(listOf(mov("m", CASA, "2026-10-01", 2_000, "BIZUM DE ANA", categoria = Categoria.BIZUM))))
        assertEquals(null to Pista.NINGUNA, deQuien(listOf(mov("m", CASA, "2026-10-01", 30_000, "INGRESO EFECTIVO CAJERO", categoria = Categoria.EFECTIVO))))
        assertEquals(Persona.P2 to Pista.TEXTO, deQuien(listOf(mov("m", CASA, "2026-10-01", 30_000, "LUIS", categoria = null))))
    }

    // ---- A mano ----

    @Test
    fun loAsignadoAManoGanaATodo() {
        val deAna = traspaso("t", DE_ANA, CASA, "2026-10-01", 85_000)
        val movimientos = deAna + listOf(
            mov("texto", CASA, "2026-10-01", 80_000, "TRANSFERENCIA DE LUIS"),
            mov("nadie", CASA, "2026-10-02", 30_000, "TRANSFERENCIA RECIBIDA"),
            mov("interes", CASA, "2026-10-03", 300, "INTERESES", categoria = Categoria.INTERESES),
            mov("amigo", CASA, "2026-10-04", 2_500, "BIZUM DE MARTA CENA", categoria = Categoria.BIZUM),
        )
        val aMano = ANA_Y_LUIS.copy(
            asignaciones = mapOf(
                ClaveMovimiento(CASA.id, "t-entra") to AsignacionManual.P2,
                ClaveMovimiento(CASA.id, "texto") to AsignacionManual.P1,
                ClaveMovimiento(CASA.id, "nadie") to AsignacionManual.P2,
                ClaveMovimiento(CASA.id, "interes") to AsignacionManual.P1,
                ClaveMovimiento(CASA.id, "amigo") to AsignacionManual.NO_ES,
                // El mismo id en otra cuenta no es este movimiento.
                ClaveMovimiento(DE_ANA.id, "nadie") to AsignacionManual.P1,
            ),
        )
        val r = clasificar(movimientos, aMano)
        assertEquals(
            mapOf("t-entra" to Persona.P2, "texto" to Persona.P1, "nadie" to Persona.P2, "interes" to Persona.P1),
            r.aportaciones.associate { it.movimiento.id to it.persona },
        )
        assertTrue(r.aportaciones.all { it.pista == Pista.MANUAL })
        assertEquals(listOf("amigo" to MotivoAparte.MANUAL), r.aparte.map { it.movimiento.id to it.motivo })
        assertEquals(Dinero(85_000), r.aportaciones.first { it.movimiento.id == "t-entra" }.importe)
        assertEquals(ClaveMovimiento(CASA.id, "amigo"), r.aparte.single().clave)
    }

    @Test
    fun lasAsignacionesSeGuardanPorSuId() {
        AsignacionManual.entries.forEach { assertEquals(it, AsignacionManual.deId(it.id)) }
        assertEquals(null, AsignacionManual.deId("otra"))
        assertEquals(AsignacionManual.P1, AsignacionManual.de(Persona.P1))
        assertEquals(AsignacionManual.P2, AsignacionManual.de(Persona.P2))
        assertEquals(Persona.P2, AsignacionManual.P2.persona)
        assertEquals(null, AsignacionManual.NO_ES.persona)
    }
}
