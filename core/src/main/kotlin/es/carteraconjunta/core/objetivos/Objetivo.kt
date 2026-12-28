package es.carteraconjunta.core.objetivos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.inversiones.Cifras
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/*
 * Objetivos de ahorro compartidos (ver *Objetivos* en docs/PLAN.md): para qué se ahorra, cuánto y, si se quiere, para
 * cuándo. La app no mueve dinero ni aparta nada: solo mide cuánto hay hoy de lo que cuenta para cada objetivo.
 */

/** Qué cuenta para el progreso de un objetivo. El [id] es lo que se guarda: no se cambia. */
enum class QueCuenta(val id: String) {
    /** Todo el patrimonio de la vista: los saldos de sus cuentas más su cartera. */
    TODO("todo"),

    /** Solo los saldos de las cuentas de la vista. */
    CUENTAS("cuentas"),

    /** Solo la cartera de la vista. La conjunta no tiene. */
    CARTERA("cartera"),

    /** El saldo de una cuenta concreta ([Objetivo.cuentaId]). */
    CUENTA("cuenta");

    companion object {
        fun deId(id: String): QueCuenta? = entries.firstOrNull { it.id == id }
    }
}

/** El dibujo de un objetivo, de una lista corta; cada uno lleva su color. El [id] es lo que se guarda: no se cambia. */
enum class IconoObjetivo(val id: String) {
    META("meta"),
    CASA("casa"),
    COLCHON("colchon"),
    VIAJE("viaje"),
    COCHE("coche"),
    ESTUDIOS("estudios");

    companion object {
        /** Un icono que esta versión no conoce (lo puso una más nueva en el otro móvil) se pinta como [META]. */
        fun deId(id: String): IconoObjetivo = entries.firstOrNull { it.id == id } ?: META
    }
}

/** Un objetivo de ahorro. Es de una [vista] y cuenta para él lo que diga [queCuenta]. */
data class Objetivo(
    /** Aleatorio: dos objetivos creados a la vez en los dos móviles no chocan. */
    val id: String,
    val nombre: String,
    /** Cuánto se quiere reunir. */
    val importe: Dinero,
    /** Para cuándo, si se ha puesto fecha. */
    val fechaLimite: LocalDate?,
    /** De quién es: una persona, la conjunta o los dos (total). */
    val vista: Vista,
    val queCuenta: QueCuenta,
    /** La cuenta que cuenta, solo con [QueCuenta.CUENTA]. */
    val cuentaId: String?,
    val icono: IconoObjetivo,
    /** Hora (ms) en que se creó: da el orden de la lista y no cambia al editarlo. */
    val creadoEn: Long,
)

/**
 * Lo justo de un movimiento para rehacer el saldo que tenía su cuenta un día pasado. [devolucion] dice si es una
 * devolución de un gasto (no un Bizum que entra), y [gastoDevuelto], la cuenta y el id del gasto que devuelve, si se
 * sabe: con ellos el ritmo deja fuera las devoluciones de gastos de antes (ver [Objetivos.valorHace]).
 */
data class Apunte(
    val cuentaId: String,
    val fecha: LocalDate,
    val importe: Dinero,
    val id: String = "",
    val devolucion: Boolean = false,
    val gastoDevuelto: Pair<String, String>? = null,
) {
    companion object {
        /** El apunte de [m], con lo que dice si es una devolución y de qué gasto. */
        fun de(m: Movimiento): Apunte {
            val devolucion = Devoluciones.esDevolucion(m) && m.categoria != Categoria.BIZUM
            return Apunte(m.cuentaId, m.fecha, m.importe, m.id, devolucion, if (devolucion) Devoluciones.gastoDe(m) else null)
        }
    }
}

/**
 * Lo que hace falta para medir los objetivos. Los valores de hoy son los mismos que pinta Inicio: los saldos de
 * [cuentas] y la cartera de cada vista ([cartera], de la valoración del panel). Lo demás es para la estimación y puede
 * faltar: entonces no se da.
 */
class DatosObjetivos(
    /** Las cuentas vivas, con su titular y su saldo. */
    val cuentas: List<Cuenta>,
    /** La cartera de cada vista hoy. La que falte cuenta como cero. */
    val cartera: Map<Vista, Cifras> = emptyMap(),
    /** Las fotos diarias de este móvil: de ellas sale lo que valía la cartera hace tres meses. */
    val fotos: List<Foto> = emptyList(),
    /** Los movimientos de las cuentas desde antes de la fecha de referencia ([Objetivos.desdeCuando]). */
    val apuntes: List<Apunte> = emptyList(),
    /** La fecha del movimiento más antiguo que se conoce de cada cuenta. */
    val primerApunte: Map<String, LocalDate> = emptyMap(),
    /**
     * El día del último cambio en las participaciones de partida de cada persona. Una foto de ese día o anterior no
     * sabía lo que hoy se sabe de su cartera y no sirve para comparar.
     */
    val partidaCambiada: Map<Persona, LocalDate> = emptyMap(),
) {
    internal val apuntesPorCuenta: Map<String, List<Apunte>> by lazy { apuntes.groupBy { it.cuentaId } }
}

/** La fecha límite de un objetivo vista desde hoy. */
data class Plazo(
    val fecha: LocalDate,
    /** La fecha ya pasó. */
    val vencido: Boolean,
    /** Meses que quedan, contando entero el que está en curso (como poco uno); cero si la fecha ya pasó. */
    val meses: Int,
    /** Lo que hay que apartar cada mes que queda para llegar a tiempo. null si ya está conseguido o la fecha pasó. */
    val alMes: Dinero?,
)

/** A dónde lleva el ritmo de los últimos meses. Es una cuenta con lo pasado, no una previsión. */
sealed interface Estimacion {
    /** A ese ritmo se llega en [mes]. [aTiempo] es true si es antes de la fecha límite; null si no hay fecha que cumplir. */
    data class Llega(val mes: YearMonth, val aTiempo: Boolean?) : Estimacion

    /** A ese ritmo, el día de la fecha límite aún faltarían [faltarian]. */
    data class NoLlega(val faltarian: Dinero) : Estimacion

    /** En esos meses lo que cuenta no ha crecido. */
    data object SinCrecer : Estimacion

    /** Ha crecido, pero tan despacio que quedan más de [Objetivos.ANOS_LEJOS] años. */
    data object Lejos : Estimacion
}

/** Cuánto ha crecido al mes lo que cuenta para un objetivo desde [desde], y a dónde lleva ese ritmo. */
data class Ritmo(
    /** Crecimiento medio al mes; negativo si ha bajado. */
    val alMes: Dinero,
    /** El día con el que se compara: hace tres meses, o el de la foto más cercana. */
    val desde: LocalDate,
    val estimacion: Estimacion,
)

/** Cómo va un objetivo hoy. */
data class ProgresoObjetivo(
    val objetivo: Objetivo,
    /** Cuánto hay hoy de lo que cuenta para el objetivo. */
    val hay: Dinero,
    /** La cifra incluye compras deducidas de Trade Republic (participaciones estimadas). */
    val estimado: Boolean = false,
    /** El objetivo cuenta una cuenta concreta que ya no está: no se puede medir. */
    val sinCuenta: Boolean = false,
    /** null si el objetivo no tiene fecha. */
    val plazo: Plazo? = null,
    /** null si ya está conseguido o no hay datos para decirlo. */
    val ritmo: Ritmo? = null,
) {
    val cumplido: Boolean get() = !sinCuenta && hay >= objetivo.importe

    /** Lo que falta; cero si ya está conseguido. */
    val falta: Dinero get() = if (hay >= objetivo.importe) Dinero.CERO else objetivo.importe - hay

    /** Tanto por ciento conseguido, redondeado hacia abajo: 100 solo cuando está conseguido. Puede pasar de 100. */
    val porcentaje: Int
        get() {
            if (objetivo.importe.centimos <= 0 || hay.centimos <= 0) return 0
            return BigDecimal.valueOf(hay.centimos).multiply(BigDecimal(100))
                .divide(BigDecimal.valueOf(objetivo.importe.centimos), 0, RoundingMode.DOWN)
                .min(BigDecimal(Int.MAX_VALUE)).toInt()
        }

    /** Lo que se rellena de la barra, de 0 a 1: no pasa de llena aunque haya de más. No es dinero: es un ancho. */
    val fraccion: Float
        get() {
            if (objetivo.importe.centimos <= 0 || hay.centimos <= 0) return 0f
            if (cumplido) return 1f
            return BigDecimal.valueOf(hay.centimos).divide(BigDecimal.valueOf(objetivo.importe.centimos), 4, RoundingMode.DOWN).toFloat()
        }
}
