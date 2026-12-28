package es.carteraconjunta.core.objetivos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.inversiones.Resumen
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** Progreso, plazo y estimación de los objetivos de ahorro. Datos inventados. */
class ObjetivosTest {

    /** Sábado 3 de octubre de 2026: hace tres meses fue el 3 de julio, 92 días antes. */
    private val hoy = LocalDate.of(2026, 10, 3)
    private val hace3 = LocalDate.of(2026, 7, 3)

    private fun cuenta(id: String, titular: Titular, saldo: Long?, fechaSaldo: LocalDate? = hoy) = Cuenta(
        id, "Banco Inventado", "ES", "Cuenta $id", null, "EUR", titular, Persona.P1, null, saldo?.let(::Dinero), fechaSaldo, null,
        EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    private val casa = cuenta("casa", Titular.CONJUNTA, 300_000)
    private val nomina = cuenta("nomina", Titular.P1, 500_000)
    private val broker = cuenta("broker", Titular.P2, 100_000)
    private val sinSaldo = cuenta("sin-saldo", Titular.P2, null)
    private val cuentas = listOf(casa, nomina, broker, sinSaldo)

    /** La cartera de hoy: 10.000 € de la persona 1 y 4.000 € de la 2, estos con compras deducidas. */
    private val cartera = mapOf(
        Vista.P1 to Resumen(Dinero(1_000_000), Dinero(800_000), false),
        Vista.P2 to Resumen(Dinero(400_000), Dinero(350_000), true),
        Vista.TOTAL to Resumen(Dinero(1_400_000), Dinero(1_150_000), true),
    )

    private fun objetivo(
        importe: Long,
        vista: Vista = Vista.TOTAL,
        queCuenta: QueCuenta = QueCuenta.TODO,
        cuentaId: String? = null,
        fecha: LocalDate? = null,
        id: String = "obj",
        creadoEn: Long = 1,
    ) = Objetivo(id, "Objetivo inventado", Dinero(importe), fecha, vista, queCuenta, cuentaId, IconoObjetivo.META, creadoEn)

    private fun apunte(cuenta: Cuenta, fecha: String, centimos: Long) = Apunte(cuenta.id, LocalDate.parse(fecha), Dinero(centimos))

    private fun foto(fecha: String, p1: Long, p2: Long = 0) =
        Foto(LocalDate.parse(fecha), Dinero(p1 + p2), Dinero(0), Dinero(p1), Dinero(p2), Dinero(0), false)

    /** La nómina ha crecido 1.200 € desde el 3 de julio: 400 € al mes. */
    private val apuntesNomina = listOf(
        apunte(nomina, "2026-06-20", 77_700),
        apunte(nomina, "2026-07-03", 11_100),
        apunte(nomina, "2026-08-01", 100_000),
        apunte(nomina, "2026-09-01", 50_000),
        apunte(nomina, "2026-09-15", -30_000),
    )
    private val antiguos = mapOf("casa" to LocalDate.of(2025, 1, 10), "nomina" to LocalDate.of(2025, 1, 10), "broker" to LocalDate.of(2025, 3, 1))

    private fun datos(
        apuntes: List<Apunte> = apuntesNomina,
        primeros: Map<String, LocalDate> = antiguos,
        fotos: List<Foto> = emptyList(),
        cuentas: List<Cuenta> = this.cuentas,
        partidaCambiada: Map<Persona, LocalDate> = emptyMap(),
    ) = DatosObjetivos(cuentas, cartera, fotos, apuntes, primeros, partidaCambiada)

    private fun progreso(objetivo: Objetivo, datos: DatosObjetivos = datos()) = Objetivos.progreso(objetivo, datos, hoy)

    // ---- Lo que hay hoy ----

    @Test
    fun loQueHayEsLoMismoQuePintaInicioEnCadaVista() {
        for (vista in Vista.entries) {
            val valor = cartera[vista]?.valor ?: Dinero.CERO
            val patrimonio = Totales.patrimonio(cuentas, vista, valor)
            assertEquals(patrimonio, progreso(objetivo(1, vista, QueCuenta.TODO)).hay)
            assertEquals(patrimonio - valor, progreso(objetivo(1, vista, QueCuenta.CUENTAS)).hay)
            assertEquals(valor, progreso(objetivo(1, vista, QueCuenta.CARTERA)).hay)
        }
        assertEquals(Dinero(2_300_000), progreso(objetivo(1)).hay)
        assertEquals(Dinero(1_500_000), progreso(objetivo(1, Vista.P1)).hay)
        assertEquals(Dinero(300_000), progreso(objetivo(1, Vista.CONJUNTA, QueCuenta.CUENTAS)).hay)
        assertEquals(Dinero(100_000), progreso(objetivo(1, Vista.P2, QueCuenta.CUENTA, "broker")).hay)
        // Una cuenta sin saldo leído cuenta como cero, como en Inicio.
        assertEquals(Dinero.CERO, progreso(objetivo(1, Vista.P2, QueCuenta.CUENTA, "sin-saldo")).hay)
    }

    @Test
    fun seMarcaComoEstimadoSoloSiCuentaUnaCarteraConComprasDeducidas() {
        assertTrue(progreso(objetivo(1, Vista.TOTAL, QueCuenta.TODO)).estimado)
        assertTrue(progreso(objetivo(1, Vista.P2, QueCuenta.CARTERA)).estimado)
        assertFalse(progreso(objetivo(1, Vista.P1, QueCuenta.TODO)).estimado)
        assertFalse(progreso(objetivo(1, Vista.P2, QueCuenta.CUENTAS)).estimado)
        assertFalse(progreso(objetivo(1, Vista.P2, QueCuenta.CUENTA, "broker")).estimado)
        assertFalse(progreso(objetivo(1, Vista.CONJUNTA, QueCuenta.TODO)).estimado)
    }

    @Test
    fun porcentajeHaciaAbajoYBarraQueNoPasaDeLlena() {
        // 5.000 € en la nómina.
        val casi = progreso(objetivo(500_001, Vista.P1, QueCuenta.CUENTAS))
        assertEquals(99, casi.porcentaje)
        assertFalse(casi.cumplido)
        assertEquals(Dinero(1), casi.falta)
        assertTrue(casi.fraccion < 1f)

        val justo = progreso(objetivo(500_000, Vista.P1, QueCuenta.CUENTAS))
        assertEquals(100, justo.porcentaje)
        assertTrue(justo.cumplido)
        assertEquals(Dinero.CERO, justo.falta)
        assertEquals(1f, justo.fraccion)

        val deSobra = progreso(objetivo(200_000, Vista.P1, QueCuenta.CUENTAS))
        assertEquals(250, deSobra.porcentaje)
        assertTrue(deSobra.cumplido)
        assertEquals(Dinero.CERO, deSobra.falta)
        assertEquals(1f, deSobra.fraccion)
        assertNull(deSobra.ritmo)

        val tercio = progreso(objetivo(1_500_000, Vista.P1, QueCuenta.CUENTAS))
        assertEquals(33, tercio.porcentaje)
        assertEquals(0.3333f, tercio.fraccion, 0.0001f)
    }

    @Test
    fun conLaCuentaEnNumerosRojosElProgresoEsCeroYFaltaMasQueElObjetivo() {
        val rojos = listOf(cuenta("nomina", Titular.P1, -20_000))
        val p = progreso(objetivo(100_000, Vista.P1, QueCuenta.CUENTAS), datos(cuentas = rojos))
        assertEquals(Dinero(-20_000), p.hay)
        assertEquals(0, p.porcentaje)
        assertEquals(0f, p.fraccion)
        assertEquals(Dinero(120_000), p.falta)
        assertFalse(p.cumplido)
    }

    @Test
    fun siLaCuentaElegidaYaNoEstaNoSeMideNada() {
        val p = progreso(objetivo(100_000, Vista.P1, QueCuenta.CUENTA, "borrada", fecha = hoy.plusMonths(6)))
        assertTrue(p.sinCuenta)
        assertFalse(p.cumplido)
        assertEquals(Dinero.CERO, p.hay)
        assertNull(p.ritmo)
        assertNull(p.plazo!!.alMes)
    }

    // ---- La fecha límite ----

    @Test
    fun loQueHayQueApartarAlMesCuentaEnteroElMesEmpezadoYRedondeaHaciaArriba() {
        // Faltan 3.000 € y quedan 8 meses y 27 días hasta el 30 de junio: 9 meses.
        val p = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = LocalDate.of(2027, 6, 30)))
        val plazo = p.plazo!!
        assertFalse(plazo.vencido)
        assertEquals(9, plazo.meses)
        assertEquals(Dinero(33_334), plazo.alMes)
        // Nueve veces esa cantidad alcanza; un céntimo menos al mes, no.
        assertTrue(33_334L * 9 >= 300_000)
        assertTrue(33_333L * 9 < 300_000)

        // El mismo día del mes: meses justos.
        assertEquals(6, progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = LocalDate.of(2027, 4, 3))).plazo!!.meses)
        assertEquals(Dinero(50_000), progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = LocalDate.of(2027, 4, 3))).plazo!!.alMes)
    }

    @Test
    fun conLaFechaMuyCercaQuedaUnMesYConLaFechaPasadaNoSePideNada() {
        val manana = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = hoy.plusDays(1))).plazo!!
        assertEquals(1, manana.meses)
        assertEquals(Dinero(300_000), manana.alMes)

        val esHoy = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = hoy)).plazo!!
        assertFalse(esHoy.vencido)
        assertEquals(1, esHoy.meses)
        assertEquals(Dinero(300_000), esHoy.alMes)

        val ayer = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = hoy.minusDays(1))).plazo!!
        assertTrue(ayer.vencido)
        assertEquals(0, ayer.meses)
        assertNull(ayer.alMes)
    }

    @Test
    fun unObjetivoConseguidoNoPideApartarNada() {
        val p = progreso(objetivo(400_000, Vista.P1, QueCuenta.CUENTAS, fecha = LocalDate.of(2027, 6, 30)))
        assertTrue(p.cumplido)
        assertNull(p.plazo!!.alMes)
        assertEquals(9, p.plazo.meses)
    }

    @Test
    fun losMesesSeCuentanBienAFinDeMes() {
        val enero31 = LocalDate.of(2027, 1, 31)
        fun meses(fecha: LocalDate) = Objetivos.progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = fecha), datos(), enero31).plazo!!.meses
        assertEquals(1, meses(LocalDate.of(2027, 2, 28)))
        assertEquals(2, meses(LocalDate.of(2027, 3, 1)))
        assertEquals(2, meses(LocalDate.of(2027, 3, 31)))
        assertEquals(12, meses(LocalDate.of(2028, 1, 31)))
    }

    // ---- El ritmo, con los saldos y los movimientos de las cuentas ----

    private fun movimiento(id: String, fecha: String, centimos: Long, categoria: Categoria, par: String? = null) = Apunte.de(
        Movimiento("nomina", id, LocalDate.parse(fecha), Dinero(centimos), "", null, OrigenMovimiento.BANCO, categoria, OrigenCategoria.AUTO, par),
    )

    @Test
    fun laDevolucionDeUnGastoDeAntesNoAdelantaElPlazo() {
        // Lo mismo que en la prueba de abajo (1.200 € en tres meses: 400 € al mes) y, además, la devolución en septiembre
        // de 3.383 € de un seguro pagado en junio, antes de los tres meses. El saldo de hoy ya la lleva dentro: sin
        // quitarla, el ritmo sería de 1.527,67 € al mes y el objetivo se cumpliría en enero en vez de en mayo.
        val seguro = movimiento("seguro", "2026-06-25", -338_300, Categoria.SEGUROS)
        val devolucion = movimiento("devolucion", "2026-09-12", 338_300, Categoria.SEGUROS, "devolucion|nomina|seguro")
        // Una compra de agosto devuelta en agosto sí cuenta: lo que bajó al pagarla ya está en el ritmo.
        val compra = movimiento("compra", "2026-08-10", -5_000, Categoria.COMPRAS)
        val vuelta = movimiento("vuelta", "2026-08-20", 5_000, Categoria.COMPRAS, "devolucion|nomina|compra")
        assertTrue(devolucion.devolucion)
        val apuntes = apuntesNomina + seguro + devolucion + compra + vuelta
        val o = objetivo(800_000, Vista.P1, QueCuenta.CUENTA, "nomina")
        assertEquals(hace3 to Dinero(41_700), Objetivos.valorHace(o, datos(apuntes = apuntes), hoy))
        assertEquals(Dinero(338_300), Objetivos.devueltoDeAntes(o, hace3, datos(apuntes = apuntes)))
        val ritmo = progreso(o, datos(apuntes = apuntes)).ritmo!!
        assertEquals(Dinero(40_000), ritmo.alMes)
        assertEquals(Estimacion.Llega(YearMonth.of(2027, 5), aTiempo = null), ritmo.estimacion)
        // Lo mismo si el gasto devuelto es de antes de lo que la app guarda: no está en los apuntes.
        assertEquals(Dinero(40_000), progreso(o, datos(apuntes = apuntesNomina + devolucion)).ritmo!!.alMes)
        // Solo cuenta en las cuentas del objetivo: en la cartera, nada.
        assertEquals(Dinero.CERO, Objetivos.devueltoDeAntes(objetivo(800_000, Vista.P1, QueCuenta.CARTERA), hace3, datos(apuntes = apuntes)))
    }

    @Test
    fun elRitmoDeUnaCuentaSaleDeSuSaldoYSusMovimientos() {
        // Hoy 5.000 €; desde el 3 de julio han entrado 1.200 € netos: entonces había 3.800 €. Faltan 3.000 €.
        val o = objetivo(800_000, Vista.P1, QueCuenta.CUENTA, "nomina")
        assertEquals(hace3 to Dinero(380_000), Objetivos.valorHace(o, datos(), hoy))
        val ritmo = progreso(o).ritmo!!
        assertEquals(Dinero(40_000), ritmo.alMes)
        assertEquals(hace3, ritmo.desde)
        // 3.000 € a 1.200 € cada 92 días son 230 días: el 21 de mayo de 2027.
        assertEquals(Estimacion.Llega(YearMonth.of(2027, 5), aTiempo = null), ritmo.estimacion)
    }

    @Test
    fun conFechaSeDiceSiLlegaATiempoOCuantoFaltaria() {
        val aTiempo = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = LocalDate.of(2027, 6, 30)))
        assertEquals(Estimacion.Llega(YearMonth.of(2027, 5), aTiempo = true), aTiempo.ritmo!!.estimacion)

        // El 31 de marzo quedan 179 días: a ese ritmo habrían entrado 2.334,78 € y faltarían 665,22 €.
        val tarde = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = LocalDate.of(2027, 3, 31)))
        assertEquals(Estimacion.NoLlega(Dinero(66_522)), tarde.ritmo!!.estimacion)
        assertEquals(Dinero(50_000), tarde.plazo!!.alMes)

        // El último día que llega y el primero que no: el día 230.
        val justo = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = hoy.plusDays(230)))
        assertEquals(Estimacion.Llega(YearMonth.of(2027, 5), aTiempo = true), justo.ritmo!!.estimacion)
        val porUnDia = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = hoy.plusDays(229)))
        assertEquals(Estimacion.NoLlega(Dinero(1_305)), porUnDia.ritmo!!.estimacion)
    }

    @Test
    fun conLaFechaPasadaSeDaElMesEnQueSeLlegariaSinMas() {
        val p = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = hoy.minusDays(10)))
        assertEquals(Estimacion.Llega(YearMonth.of(2027, 5), aTiempo = null), p.ritmo!!.estimacion)
    }

    @Test
    fun siNoHaCrecidoSeDiceEsoYNoSeProyectaNada() {
        val baja = listOf(apunte(nomina, "2026-08-01", -90_000), apunte(nomina, "2026-09-01", 30_000))
        val p = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS, fecha = LocalDate.of(2027, 6, 30)), datos(apuntes = baja))
        assertEquals(Estimacion.SinCrecer, p.ritmo!!.estimacion)
        assertEquals(Dinero(-20_000), p.ritmo.alMes)

        val igual = progreso(objetivo(800_000, Vista.P1, QueCuenta.CUENTAS), datos(apuntes = emptyList()))
        assertEquals(Estimacion.SinCrecer, igual.ritmo!!.estimacion)
        assertEquals(Dinero.CERO, igual.ritmo.alMes)
    }

    @Test
    fun siQuedaMuyLejosNoSeDaUnMes() {
        // Faltan casi diez millones a 400 € al mes.
        val p = progreso(objetivo(1_000_000_000, Vista.P1, QueCuenta.CUENTAS))
        assertEquals(Estimacion.Lejos, p.ritmo!!.estimacion)
        // Con fecha, lo que importa es que no llega.
        val conFecha = progreso(objetivo(1_000_000_000, Vista.P1, QueCuenta.CUENTAS, fecha = hoy.plusDays(92)))
        assertEquals(Estimacion.NoLlega(Dinero(999_500_000 - 120_000)), conFecha.ritmo!!.estimacion)
        // Justo en el límite de los treinta años aún se da.
        val limite = Objetivos.ANOS_LEJOS * 365L
        val enElLimite = progreso(objetivo(500_000 + 120_000 * limite / 92, Vista.P1, QueCuenta.CUENTAS))
        assertTrue(enElLimite.ritmo!!.estimacion is Estimacion.Llega)
    }

    @Test
    fun sinHistorialHastaEntoncesNoSeEstima() {
        val o = objetivo(800_000, Vista.P1, QueCuenta.CUENTAS)
        // El historial empieza un día después de la referencia.
        assertNull(progreso(o, datos(primeros = antiguos + ("nomina" to hace3.plusDays(1)))).ritmo)
        // Con un movimiento del mismo día de la referencia ya vale.
        assertEquals(Dinero(40_000), progreso(o, datos(primeros = antiguos + ("nomina" to hace3))).ritmo!!.alMes)
        // Sin ningún movimiento no se sabe hasta dónde llega el historial.
        assertNull(progreso(o, datos(primeros = antiguos - "nomina")).ritmo)
        // Sin cuentas en la vista no hay nada que comparar.
        assertNull(progreso(o, datos(cuentas = listOf(casa))).ritmo)
        // Una sola cuenta sin historial deja sin estimación al objetivo que la cuenta, y no a los demás.
        val sinBroker = datos(primeros = antiguos - "broker")
        assertNull(progreso(objetivo(8_000_000, Vista.TOTAL, QueCuenta.CUENTAS), sinBroker).ritmo)
        assertEquals(Dinero(40_000), progreso(o, sinBroker).ritmo!!.alMes)
    }

    @Test
    fun elSaldoSeRehaceSoloConLosMovimientosHastaSuFecha() {
        // El saldo es del 1 de octubre: un movimiento del día 2 todavía no está en él.
        val antes = cuenta("nomina", Titular.P1, 500_000, fechaSaldo = LocalDate.of(2026, 10, 1))
        val conPosterior = apuntesNomina + apunte(nomina, "2026-10-02", 99_900)
        val o = objetivo(800_000, Vista.P1, QueCuenta.CUENTAS)
        assertEquals(Dinero(40_000), progreso(o, datos(apuntes = conPosterior, cuentas = listOf(antes))).ritmo!!.alMes)
        // Un saldo sin fecha cuenta todos los movimientos posteriores a la referencia.
        val sinFecha = cuenta("nomina", Titular.P1, 500_000, fechaSaldo = null)
        assertEquals(hace3 to Dinero(380_000 - 99_900), Objetivos.valorHace(o, datos(apuntes = conPosterior, cuentas = listOf(sinFecha)), hoy))
        // Un saldo de la fecha de referencia o anterior no dice nada de estos tres meses.
        val viejo = cuenta("nomina", Titular.P1, 500_000, fechaSaldo = hace3)
        assertNull(progreso(o, datos(cuentas = listOf(viejo))).ritmo)
    }

    @Test
    fun unaCuentaSinSaldoNoImpideLaEstimacion() {
        // Las cuentas de la persona 2: el bróker (1.000 €, sin movimientos en tres meses) y otra sin saldo ni historial.
        val p = progreso(objetivo(500_000, Vista.P2, QueCuenta.CUENTAS))
        assertEquals(Estimacion.SinCrecer, p.ritmo!!.estimacion)
    }

    // ---- El ritmo, con las fotos diarias ----

    @Test
    fun laCarteraDeHaceTresMesesSaleDeLaFotoDeEseDia() {
        // Hoy 10.000 €; en la foto del 3 de julio, 9.100 €: 300 € al mes. Faltan 3.000 €: 307 días, el 6 de agosto.
        val o = objetivo(1_300_000, Vista.P1, QueCuenta.CARTERA)
        val p = progreso(o, datos(fotos = listOf(foto("2026-07-03", 910_000, 123), foto("2026-07-04", 1, 1))))
        assertEquals(Dinero(30_000), p.ritmo!!.alMes)
        assertEquals(Estimacion.Llega(YearMonth.of(2027, 8), aTiempo = null), p.ritmo.estimacion)
        // La de la otra persona y la del total salen de sus columnas.
        val fotos = listOf(foto("2026-07-03", 910_000, 340_000))
        assertEquals(hace3 to Dinero(340_000), Objetivos.valorHace(objetivo(1, Vista.P2, QueCuenta.CARTERA), datos(fotos = fotos), hoy))
        assertEquals(hace3 to Dinero(1_250_000), Objetivos.valorHace(objetivo(1, Vista.TOTAL, QueCuenta.CARTERA), datos(fotos = fotos), hoy))
    }

    @Test
    fun sinFotoDeEntoncesNoSeEstimaLaCartera() {
        val o = objetivo(1_300_000, Vista.P1, QueCuenta.CARTERA)
        assertNull(progreso(o).ritmo)
        // Ocho días antes o después ya queda fuera.
        assertNull(progreso(o, datos(fotos = listOf(foto("2026-06-25", 900_000), foto("2026-07-11", 900_000), foto("2026-10-02", 990_000)))).ritmo)
        // Y tampoco se estima todo el patrimonio, aunque las cuentas sí se puedan rehacer.
        assertNull(progreso(objetivo(3_000_000, Vista.P1, QueCuenta.TODO)).ritmo)
    }

    @Test
    fun conLaFotoDeOtroDiaCercanoElRitmoSeAjustaALosDiasQueHanPasado() {
        val o = objetivo(1_300_000, Vista.P1, QueCuenta.CARTERA)
        // La del 30 de junio (a 3 días) gana a la del 8 de julio (a 5): 1.000 € en 95 días son 322,81 € al mes.
        val p = progreso(o, datos(fotos = listOf(foto("2026-06-30", 900_000), foto("2026-07-08", 950_000))))
        assertEquals(LocalDate.of(2026, 6, 30), p.ritmo!!.desde)
        assertEquals(Dinero(32_281), p.ritmo.alMes)
        // 3.000 € a 1.000 € cada 95 días: 285 días, el 15 de julio de 2027.
        assertEquals(Estimacion.Llega(YearMonth.of(2027, 7), aTiempo = null), p.ritmo.estimacion)
        // A la misma distancia, la anterior.
        val empate = progreso(o, datos(fotos = listOf(foto("2026-07-05", 950_000), foto("2026-07-01", 900_000))))
        assertEquals(LocalDate.of(2026, 7, 1), empate.ritmo!!.desde)
        // En el borde de la tolerancia todavía vale.
        assertEquals(LocalDate.of(2026, 7, 10), progreso(o, datos(fotos = listOf(foto("2026-07-10", 950_000)))).ritmo!!.desde)
    }

    @Test
    fun todoElPatrimonioJuntaLaFotoYLasCuentasDelMismoDia() {
        // Persona 1: cartera 9.100 € en la foto del 3 de julio y 3.800 € en la nómina ese día; hoy, 10.000 € y 5.000 €.
        val o = objetivo(3_000_000, Vista.P1, QueCuenta.TODO)
        val conFoto = datos(fotos = listOf(foto("2026-07-03", 910_000)))
        assertEquals(hace3 to Dinero(1_290_000), Objetivos.valorHace(o, conFoto, hoy))
        assertEquals(Dinero(70_000), progreso(o, conFoto).ritmo!!.alMes)

        // Con la foto del 30 de junio, la nómina se rehace también al 30 de junio: sale además lo del 3 de julio.
        val antes = datos(fotos = listOf(foto("2026-06-30", 900_000)))
        assertEquals(LocalDate.of(2026, 6, 30) to Dinero(900_000 + 380_000 - 11_100), Objetivos.valorHace(o, antes, hoy))

        // El total: la foto de las dos carteras y las tres cuentas con saldo.
        val total = objetivo(9_000_000, Vista.TOTAL, QueCuenta.TODO)
        val fotos = datos(fotos = listOf(foto("2026-07-03", 910_000, 340_000)))
        assertEquals(hace3 to Dinero(1_250_000 + 300_000 + 380_000 + 100_000), Objetivos.valorHace(total, fotos, hoy))
    }

    @Test
    fun unaFotoAnteriorAlUltimoCambioDeLasParticipacionesDePartidaNoVale() {
        val o = objetivo(1_300_000, Vista.P1, QueCuenta.CARTERA)
        val fotos = listOf(foto("2026-07-03", 100_000), foto("2026-07-06", 910_000))
        // Las participaciones de la persona 1 se metieron el 3 de julio: la foto de ese día no cuenta; la del 6, sí.
        val p = progreso(o, datos(fotos = fotos, partidaCambiada = mapOf(Persona.P1 to hace3)))
        assertEquals(LocalDate.of(2026, 7, 6), p.ritmo!!.desde)
        // Si se cambiaron después de todas las fotos cercanas, no hay estimación.
        assertNull(progreso(o, datos(fotos = fotos, partidaCambiada = mapOf(Persona.P1 to LocalDate.of(2026, 9, 1)))).ritmo)
        // Lo de la otra persona no afecta a su cartera, pero sí a la del total.
        val deLaOtra = datos(fotos = fotos, partidaCambiada = mapOf(Persona.P2 to LocalDate.of(2026, 9, 1)))
        assertEquals(hace3, progreso(o, deLaOtra).ritmo!!.desde)
        assertNull(progreso(objetivo(9_000_000, Vista.TOTAL, QueCuenta.CARTERA), deLaOtra).ritmo)
    }

    @Test
    fun laConjuntaNoNecesitaFotos() {
        val apuntes = listOf(apunte(casa, "2026-08-10", 60_000))
        // Un objetivo de la conjunta que diga «todo» o «cartera» (de otra versión) se mide igual, sin cartera.
        val todo = progreso(objetivo(500_000, Vista.CONJUNTA, QueCuenta.TODO), datos(apuntes = apuntes))
        assertEquals(Dinero(300_000), todo.hay)
        assertEquals(Dinero(20_000), todo.ritmo!!.alMes)
        val cartera = progreso(objetivo(500_000, Vista.CONJUNTA, QueCuenta.CARTERA), datos(apuntes = apuntes))
        assertEquals(Dinero.CERO, cartera.hay)
        assertEquals(Estimacion.SinCrecer, cartera.ritmo!!.estimacion)
    }

    // ---- La lista ----

    @Test
    fun ordenPrimeroLosPendientesPorFechaYAlFinalLosConseguidos() {
        val conseguido = objetivo(100_000, Vista.P1, QueCuenta.CUENTAS, id = "conseguido", creadoEn = 1)
        val sinFechaNuevo = objetivo(9_000_000, id = "sin-fecha-nuevo", creadoEn = 9)
        val sinFechaViejo = objetivo(9_000_000, id = "sin-fecha-viejo", creadoEn = 2)
        val lejano = objetivo(9_000_000, fecha = LocalDate.of(2030, 1, 1), id = "lejano", creadoEn = 3)
        val cercano = objetivo(9_000_000, fecha = LocalDate.of(2027, 1, 1), id = "cercano", creadoEn = 8)
        val lista = Objetivos.progresos(listOf(conseguido, sinFechaNuevo, sinFechaViejo, lejano, cercano), datos(), hoy)
        assertEquals(listOf("cercano", "lejano", "sin-fecha-viejo", "sin-fecha-nuevo", "conseguido"), lista.map { it.objetivo.id })
    }

    @Test
    fun enCadaVistaSalenSusObjetivosYEnElTotalTodos() {
        val lista = Objetivos.progresos(
            listOf(
                objetivo(1, Vista.P1, id = "de-p1"), objetivo(1, Vista.P2, id = "de-p2"),
                objetivo(1, Vista.CONJUNTA, QueCuenta.CUENTAS, id = "conjunta"), objetivo(1, Vista.TOTAL, id = "total"),
            ),
            datos(), hoy,
        )
        assertEquals(listOf("de-p1"), Objetivos.deLaVista(lista, Vista.P1).map { it.objetivo.id })
        assertEquals(listOf("de-p2"), Objetivos.deLaVista(lista, Vista.P2).map { it.objetivo.id })
        assertEquals(listOf("conjunta"), Objetivos.deLaVista(lista, Vista.CONJUNTA).map { it.objetivo.id })
        assertEquals(4, Objetivos.deLaVista(lista, Vista.TOTAL).size)
    }

    @Test
    fun laConjuntaSoloPuedeContarSusCuentas() {
        assertEquals(listOf(QueCuenta.CUENTAS, QueCuenta.CUENTA), Objetivos.opciones(Vista.CONJUNTA))
        for (vista in listOf(Vista.P1, Vista.P2, Vista.TOTAL)) assertEquals(QueCuenta.entries, Objetivos.opciones(vista))
        assertEquals(listOf("casa"), Objetivos.cuentasDe(cuentas, Vista.CONJUNTA).map { it.id })
        assertEquals(listOf("broker", "sin-saldo"), Objetivos.cuentasDe(cuentas, Vista.P2).map { it.id })
        assertEquals(4, Objetivos.cuentasDe(cuentas, Vista.TOTAL).size)
    }

    @Test
    fun losIdentificadoresNuevosNoSeRepiten() {
        val ids = List(1_000) { Objetivos.nuevoId() }
        assertEquals(1_000, ids.toSet().size)
        assertNotEquals(Objetivos.nuevoId(), Objetivos.nuevoId())
    }

    @Test
    fun loQueSeGuardaDeUnIconoOLoQueCuentaSeLeeDeVuelta() {
        for (icono in IconoObjetivo.entries) assertEquals(icono, IconoObjetivo.deId(icono.id))
        assertEquals(IconoObjetivo.META, IconoObjetivo.deId("de-otra-version"))
        for (q in QueCuenta.entries) assertEquals(q, QueCuenta.deId(q.id))
        assertNull(QueCuenta.deId("de-otra-version"))
    }
}
