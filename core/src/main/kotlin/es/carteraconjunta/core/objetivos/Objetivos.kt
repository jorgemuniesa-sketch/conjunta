package es.carteraconjunta.core.objetivos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.abs

/**
 * Las cuentas de los objetivos de ahorro (ver *Objetivos* en docs/PLAN.md). Sin efectos secundarios y sin `Double`:
 * todo se cuenta en céntimos.
 */
object Objetivos {

    /** Los meses que se miran hacia atrás para saber a qué ritmo crece lo que cuenta para un objetivo. */
    const val MESES_RITMO = 3L

    /** Días que la foto puede separarse, antes o después, del día de hace [MESES_RITMO] meses. */
    const val TOLERANCIA_FOTO = 7L

    /** A partir de cuántos años no se da el mes de llegada: se dice solo que queda muy lejos. */
    const val ANOS_LEJOS = 30

    /** Identificador de un objetivo nuevo: aleatorio, para que los que se crean a la vez en los dos móviles no choquen. */
    fun nuevoId(): String = UUID.randomUUID().toString()

    /** Los objetivos que tocan a [vista]: los suyos y, en el total, todos. */
    fun deLaVista(objetivos: List<ProgresoObjetivo>, vista: Vista): List<ProgresoObjetivo> =
        if (vista == Vista.TOTAL) objetivos else objetivos.filter { it.objetivo.vista == vista }

    /** Lo que puede contar para un objetivo de [vista]. La conjunta no tiene cartera: sus cuentas o una de ellas. */
    fun opciones(vista: Vista): List<QueCuenta> =
        if (vista == Vista.CONJUNTA) listOf(QueCuenta.CUENTAS, QueCuenta.CUENTA) else QueCuenta.entries

    /** Las cuentas que se pueden elegir para un objetivo de [vista]: las de esa vista. */
    fun cuentasDe(cuentas: List<Cuenta>, vista: Vista): List<Cuenta> = cuentas.filter { vista.incluye(it.titular) }

    /** El día con el que se compara para el ritmo: hace [MESES_RITMO] meses. */
    fun referencia(hoy: LocalDate): LocalDate = hoy.minusMonths(MESES_RITMO)

    /** Hacen falta los movimientos posteriores a este día para rehacer los saldos de la fecha de referencia. */
    fun desdeCuando(hoy: LocalDate): LocalDate = referencia(hoy).minusDays(TOLERANCIA_FOTO)

    /**
     * Cómo van [objetivos] hoy, en el orden de la lista: primero los que aún no están conseguidos (los que tienen
     * fecha, por fecha, y después los demás por antigüedad) y al final los conseguidos.
     */
    fun progresos(objetivos: List<Objetivo>, datos: DatosObjetivos, hoy: LocalDate): List<ProgresoObjetivo> =
        ordenar(objetivos.map { progreso(it, datos, hoy) })

    fun ordenar(progresos: List<ProgresoObjetivo>): List<ProgresoObjetivo> = progresos.sortedWith(
        compareBy<ProgresoObjetivo> { it.cumplido }
            .thenBy { it.objetivo.fechaLimite == null }
            .thenBy { it.objetivo.fechaLimite ?: LocalDate.MAX }
            .thenBy { it.objetivo.creadoEn }
            .thenBy { it.objetivo.id },
    )

    /** Cómo va un objetivo hoy: lo que hay, lo que falta, lo que pide la fecha y a dónde lleva el ritmo. */
    fun progreso(objetivo: Objetivo, datos: DatosObjetivos, hoy: LocalDate): ProgresoObjetivo {
        val hay = hay(objetivo, datos)
            ?: return ProgresoObjetivo(objetivo, Dinero.CERO, sinCuenta = true, plazo = plazo(objetivo, Dinero.CERO, hoy))
        val cumplido = hay >= objetivo.importe
        val falta = if (cumplido) Dinero.CERO else objetivo.importe - hay
        val plazo = plazo(objetivo, falta, hoy)
        return ProgresoObjetivo(
            objetivo = objetivo,
            hay = hay,
            estimado = cuentaLaCartera(objetivo) && datos.cartera[objetivo.vista]?.estimada == true,
            plazo = plazo,
            ritmo = if (cumplido) null else ritmo(objetivo, hay, falta, plazo, datos, hoy),
        )
    }

    /**
     * Cuánto hay hoy de lo que cuenta para [objetivo], con las mismas cifras que Inicio: el patrimonio de la vista
     * ([Totales.patrimonio]), solo sus cuentas, solo su cartera o el saldo de una cuenta. null si cuenta una cuenta
     * concreta que ya no está.
     */
    fun hay(objetivo: Objetivo, datos: DatosObjetivos): Dinero? {
        val cartera = datos.cartera[objetivo.vista]?.valor ?: Dinero.CERO
        return when (objetivo.queCuenta) {
            QueCuenta.TODO -> Totales.patrimonio(datos.cuentas, objetivo.vista, cartera)
            QueCuenta.CUENTAS -> Totales.patrimonio(datos.cuentas, objetivo.vista, Dinero.CERO)
            QueCuenta.CARTERA -> cartera
            QueCuenta.CUENTA -> datos.cuentas.firstOrNull { it.id == objetivo.cuentaId }?.let { it.saldo ?: Dinero.CERO }
        }
    }

    private fun cuentaLaCartera(objetivo: Objetivo) =
        objetivo.vista != Vista.CONJUNTA && (objetivo.queCuenta == QueCuenta.TODO || objetivo.queCuenta == QueCuenta.CARTERA)

    /**
     * Meses que quedan hasta la fecha límite, contando entero el que está en curso, y lo que hay que apartar en cada
     * uno para llegar: lo que [falta] entre esos meses, redondeado al céntimo hacia arriba para que alcance.
     */
    private fun plazo(objetivo: Objetivo, falta: Dinero, hoy: LocalDate): Plazo? {
        val fecha = objetivo.fechaLimite ?: return null
        if (fecha.isBefore(hoy)) return Plazo(fecha, vencido = true, meses = 0, alMes = null)
        val enteros = ChronoUnit.MONTHS.between(hoy, fecha)
        val meses = (if (hoy.plusMonths(enteros).isBefore(fecha)) enteros + 1 else enteros).coerceAtLeast(1)
        val alMes = if (falta.centimos <= 0) null else Dinero(Math.floorDiv(falta.centimos + meses - 1, meses))
        return Plazo(fecha, vencido = false, meses = meses.toInt(), alMes = alMes)
    }

    /**
     * El ritmo de los últimos [MESES_RITMO] meses: lo que hay hoy menos lo que había entonces ([valorHace]) y menos las
     * devoluciones de gastos de antes ([devueltoDeAntes]), repartido por mes, y a dónde lleva. null si no se sabe lo que había: no se inventa.
     *
     * Con fecha límite por delante, se llega a tiempo si al mismo ritmo lo que falta se cubre antes de ese día; si no,
     * se dice cuánto faltaría ese día. Sin fecha (o ya pasada), se da el mes en que se llegaría.
     */
    private fun ritmo(objetivo: Objetivo, hay: Dinero, falta: Dinero, plazo: Plazo?, datos: DatosObjetivos, hoy: LocalDate): Ritmo? {
        val (desde, habia) = valorHace(objetivo, datos, hoy) ?: return null
        val dias = ChronoUnit.DAYS.between(desde, hoy)
        if (dias <= 0) return null
        // Una devolución de un gasto de antes (la de un seguro pagado hace meses) es extraordinaria: no adelanta el plazo.
        val crecido = (hay - habia - devueltoDeAntes(objetivo, desde, datos)).centimos
        // Al mes: lo crecido en esos días, llevado a los días de los tres meses y partido entre tres. Con la referencia
        // en su día exacto es lo crecido entre tres.
        val diasVentana = ChronoUnit.DAYS.between(referencia(hoy), hoy)
        val alMes = Dinero(dividirRedondeando(big(crecido) * big(diasVentana), big(MESES_RITMO) * big(dias)))
        if (crecido <= 0) return Ritmo(alMes, desde, Estimacion.SinCrecer)

        // Días que faltan al mismo ritmo, hacia arriba: el primer día en que ya se habría llegado.
        val diasParaLlegar = dividirHaciaArriba(big(falta.centimos) * big(dias), big(crecido))
        val estimacion = if (plazo != null && !plazo.vencido) {
            val hastaLaFecha = ChronoUnit.DAYS.between(hoy, plazo.fecha)
            if (diasParaLlegar <= big(hastaLaFecha)) {
                Estimacion.Llega(YearMonth.from(hoy.plusDays(diasParaLlegar.toLong())), aTiempo = true)
            } else {
                val crecera = (big(crecido) * big(hastaLaFecha)).divide(big(dias)).toLong()
                Estimacion.NoLlega(falta - Dinero(crecera))
            }
        } else if (diasParaLlegar > big(ANOS_LEJOS * 365L)) {
            Estimacion.Lejos
        } else {
            Estimacion.Llega(YearMonth.from(hoy.plusDays(diasParaLlegar.toLong())), aTiempo = null)
        }
        return Ritmo(alMes, desde, estimacion)
    }

    /**
     * Lo que había hace [MESES_RITMO] meses de lo que cuenta para [objetivo], y el día al que corresponde. null si
     * con lo que la app guarda no se puede saber.
     *
     * - **Cuentas.** El saldo de entonces es el de hoy menos los movimientos posteriores a ese día. Hace falta que el
     *   historial de cada cuenta con saldo llegue hasta entonces: algún movimiento suyo de ese día o anterior.
     * - **Cartera.** Lo que valía en la foto diaria de ese día o, si no la hay, en la más cercana a [TOLERANCIA_FOTO]
     *   días como mucho; las cuentas se rehacen entonces al día de esa foto. La foto recoge lo que la app sabía ese
     *   día: si las participaciones de partida de esa vista se cambiaron ese día o después, no vale.
     */
    fun valorHace(objetivo: Objetivo, datos: DatosObjetivos, hoy: LocalDate): Pair<LocalDate, Dinero>? {
        val referencia = referencia(hoy)
        val conCartera = cuentaLaCartera(objetivo)
        val foto = if (conCartera) fotoDe(datos, objetivo.vista, referencia) ?: return null else null
        val fecha = foto?.fecha ?: referencia
        val cartera = if (foto == null) Dinero.CERO else carteraEn(foto, objetivo.vista)
        val valor = when (objetivo.queCuenta) {
            QueCuenta.CARTERA -> cartera
            QueCuenta.TODO -> cartera + (saldosEn(cuentasDe(datos.cuentas, objetivo.vista), fecha, datos) ?: return null)
            QueCuenta.CUENTAS -> {
                val cuentas = cuentasDe(datos.cuentas, objetivo.vista)
                if (cuentas.isEmpty()) return null
                saldosEn(cuentas, fecha, datos) ?: return null
            }
            QueCuenta.CUENTA -> {
                val cuenta = datos.cuentas.firstOrNull { it.id == objetivo.cuentaId } ?: return null
                saldosEn(listOf(cuenta), fecha, datos) ?: return null
            }
        }
        return fecha to valor
    }

    /** La foto más cercana a [referencia] que vale para la cartera de [vista]; con dos a la misma distancia, la anterior. */
    private fun fotoDe(datos: DatosObjetivos, vista: Vista, referencia: LocalDate): Foto? {
        val personas = when (vista) {
            Vista.P1 -> listOf(Persona.P1)
            Vista.P2 -> listOf(Persona.P2)
            else -> Persona.entries
        }
        val cambio = personas.mapNotNull { datos.partidaCambiada[it] }.maxOrNull()
        return datos.fotos
            .filter { abs(ChronoUnit.DAYS.between(referencia, it.fecha)) <= TOLERANCIA_FOTO }
            .filter { cambio == null || it.fecha.isAfter(cambio) }
            .minWithOrNull(compareBy<Foto> { abs(ChronoUnit.DAYS.between(referencia, it.fecha)) }.thenBy { it.fecha })
    }

    private fun carteraEn(foto: Foto, vista: Vista): Dinero = when (vista) {
        Vista.P1 -> foto.valorP1
        Vista.P2 -> foto.valorP2
        Vista.TOTAL -> foto.valorCartera
        Vista.CONJUNTA -> Dinero.CERO
    }

    private fun saldosEn(cuentas: List<Cuenta>, fecha: LocalDate, datos: DatosObjetivos): Dinero? {
        return cuentas.map { saldoEn(it, fecha, datos) ?: return null }.suma()
    }

    /**
     * El saldo de [cuenta] al acabar el día [fecha]: el de hoy menos lo que entró y salió después. Una cuenta sin saldo
     * leído cuenta como cero, hoy y entonces. null si su historial no llega hasta [fecha] o si su saldo es de ese día
     * o anterior.
     */
    private fun saldoEn(cuenta: Cuenta, fecha: LocalDate, datos: DatosObjetivos): Dinero? {
        val saldo = cuenta.saldo ?: return Dinero.CERO
        val primero = datos.primerApunte[cuenta.id] ?: return null
        if (primero.isAfter(fecha)) return null
        val hasta = cuenta.fechaSaldo
        if (hasta != null && !hasta.isAfter(fecha)) return null
        val despues = datos.apuntesPorCuenta[cuenta.id].orEmpty()
            .filter { it.fecha.isAfter(fecha) && (hasta == null || !it.fecha.isAfter(hasta)) }
        return saldo - despues.map { it.importe }.suma()
    }

    /**
     * Lo que han devuelto, después de [desde], gastos de ese día o anteriores (o de los que no se sabe cuál es) en las
     * cuentas que cuentan para [objetivo]: un ingreso extraordinario que no dice a qué ritmo se ahorra (decidido por el
     * dueño el 25 de octubre de 2026). Un Bizum que entra no cuenta aquí, ni lo que devuelve un gasto de después de
     * [desde], que ya bajó lo que hay. Lo que entra después de la fecha del saldo tampoco: no está en él.
     */
    fun devueltoDeAntes(objetivo: Objetivo, desde: LocalDate, datos: DatosObjetivos): Dinero {
        val cuentas = when (objetivo.queCuenta) {
            QueCuenta.CARTERA -> return Dinero.CERO
            QueCuenta.CUENTA -> datos.cuentas.filter { it.id == objetivo.cuentaId }
            QueCuenta.TODO, QueCuenta.CUENTAS -> cuentasDe(datos.cuentas, objetivo.vista)
        }
        val porId = datos.apuntes.associateBy { it.cuentaId to it.id }
        return cuentas.filter { it.saldo != null }.flatMap { cuenta ->
            val hasta = cuenta.fechaSaldo
            datos.apuntesPorCuenta[cuenta.id].orEmpty().filter { a ->
                a.devolucion && a.importe.centimos > 0 && a.fecha.isAfter(desde) && (hasta == null || !a.fecha.isAfter(hasta)) &&
                    a.gastoDevuelto?.let { porId[it] }?.fecha?.isAfter(desde) != true
            }
        }.map { it.importe }.suma()
    }

    private fun big(valor: Long): BigInteger = BigInteger.valueOf(valor)

    /** [a] entre [b] (positivo), redondeando al entero más cercano y las mitades alejándose de cero. */
    private fun dividirRedondeando(a: BigInteger, b: BigInteger): Long {
        val dos = big(2)
        val cociente = (a.abs() * dos + b).divide(b * dos)
        return (if (a.signum() < 0) cociente.negate() else cociente).toLong()
    }

    /** [a] entre [b], los dos positivos, hacia arriba. */
    private fun dividirHaciaArriba(a: BigInteger, b: BigInteger): BigInteger = (a + b - BigInteger.ONE).divide(b)
}
