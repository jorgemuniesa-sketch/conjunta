package es.carteraconjunta.core.modelo

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/*
 * Modelo compartido por todos los módulos de core (ver *Modelo de datos y reglas* en docs/PLAN.md).
 * La app lo guarda en Room; core lo usa para calcular. Importes en Dinero (céntimos), participaciones
 * y precios en BigDecimal, fechas de negocio en LocalDate (hora de Madrid).
 */

/** Titular de una cuenta. La conjunta no se reparte entre las personas. */
enum class Titular(val id: String) {
    P1("p1"), P2("p2"), CONJUNTA("conjunta");

    companion object {
        fun deId(id: String) = entries.first { it.id == id }
        fun de(persona: Persona) = if (persona == Persona.P1) P1 else P2
    }
}

/** Las cuatro vistas de la app. */
enum class Vista { P1, P2, CONJUNTA, TOTAL;

    fun incluye(titular: Titular): Boolean = when (this) {
        TOTAL -> true
        P1 -> titular == Titular.P1
        P2 -> titular == Titular.P2
        CONJUNTA -> titular == Titular.CONJUNTA
    }
}

data class Fondo(
    val isin: String,
    /** Ticker de Xetra sin sufijo, por ejemplo `EUNL`. */
    val ticker: String,
    val nombre: String,
    val indice: Indice,
    /** Gastos corrientes en tanto por ciento, por ejemplo 0.20. */
    val ter: BigDecimal?,
)

enum class Indice(val id: String) {
    SP500("sp500"), WORLD("world"), EUROPE("europe"), EM("em"), WORLD_EW("worldew"), OTRO("otro");

    companion object {
        fun deId(id: String) = entries.firstOrNull { it.id == id } ?: OTRO
    }
}

enum class FuentePrecio(val id: String) { EODHD("eodhd"), MANUAL("manual") }

data class Precio(val isin: String, val fecha: LocalDate, val precio: BigDecimal, val fuente: FuentePrecio)

enum class OrigenPlan(val id: String) { MANUAL("manual"), DETECTADO("detectado") }

/** Plan semanal de Trade Republic. `isin` es null en un plan detectado al que aún no se le ha elegido ETF. */
data class Plan(
    val id: String,
    val persona: Persona,
    val isin: String?,
    val importe: Dinero,
    /**
     * 1 = lunes … 7 = domingo (ISO), o [CUALQUIER_DIA] si Trade Republic lo ejecuta cada semana en un día distinto:
     * entonces le toca como mucho una salida por semana ISO (lunes a domingo).
     */
    val diaSemana: Int,
    val inicio: LocalDate,
    val fin: LocalDate?,
    val origen: OrigenPlan,
) {
    init {
        require(diaSemana in CUALQUIER_DIA..7) { "Día de la semana fuera de rango: $diaSemana" }
        require(fin == null || !fin.isBefore(inicio)) { "El plan termina antes de empezar" }
    }

    /** Si tiene un día de la semana fijo (1..7) y no [CUALQUIER_DIA]. */
    val diaFijo: Boolean get() = diaSemana != CUALQUIER_DIA

    fun activoEn(fecha: LocalDate) = !fecha.isBefore(inicio) && (fin == null || !fecha.isAfter(fin))

    companion object {
        /** Plan semanal sin día fijo. */
        const val CUALQUIER_DIA = 0
    }
}

enum class OrigenParticipaciones(val id: String) { CSV("csv"), MANUAL("manual") }

/** Participaciones de partida de una persona en un ETF (manuales o de un CSV). */
data class Participaciones(
    val persona: Persona,
    val isin: String,
    val participaciones: BigDecimal,
    val precioMedio: BigDecimal,
    val aFecha: LocalDate,
    val origen: OrigenParticipaciones,
)

/**
 * Cuadre: las participaciones que una persona tiene de verdad en un ETF un día, copiadas de Trade Republic (ver
 * *Cuadrar con Trade Republic* en docs/PLAN.md). Desde ese día las participaciones dejan de ser una estimación: son
 * estas más las de las compras posteriores. Con [precioMedio] (el precio medio de compra que da Trade Republic ese
 * día) también lo invertido pasa a ser el que dice el bróker.
 */
data class Cuadre(
    val persona: Persona,
    val isin: String,
    val fecha: LocalDate,
    val participaciones: BigDecimal,
    val precioMedio: BigDecimal? = null,
)

enum class EstadoCuenta(val id: String) { ACTIVA("activa"), CADUCADA("caducada"), ERROR("error") }

data class Cuenta(
    /** Identificador estable de la app (no el `uid` de Enable Banking, que cambia al reconectar). */
    val id: String,
    /** Nombre del banco tal como lo da Enable Banking (`GET /aspsps`). */
    val banco: String,
    val pais: String,
    val nombre: String,
    val ibanUltimos4: String?,
    val moneda: String,
    val titular: Titular,
    val conectadaPor: Persona,
    val alias: String?,
    val saldo: Dinero?,
    val fechaSaldo: LocalDate?,
    val permisoHasta: Instant?,
    val estado: EstadoCuenta,
    val ultimaLectura: Instant?,
    /** `identification_hash` de Enable Banking: empareja la cuenta al reconectar. */
    val hashIdentificacion: String,
    /**
     * Lo que alguien ha elegido sobre si la cuenta es solo para invertir; null si nadie ha elegido, y entonces no lo
     * es ([paraInvertir]).
     */
    val soloInversion: Boolean? = null,
) {
    val esTradeRepublic: Boolean get() = esTradeRepublic(banco)

    /**
     * Cuenta solo para invertir: de ella no se paga nada, así que una salida sin texto que no es un traspaso es una
     * inversión y no un gasto (ver *Categorías* en docs/PLAN.md). De fábrica no lo es ninguna, tampoco las de Trade
     * Republic, con las que también se paga: lo es la que alguien marca en su pantalla.
     */
    val paraInvertir: Boolean get() = paraInvertir(soloInversion)

    companion object {
        fun esTradeRepublic(banco: String): Boolean = banco.contains("Trade Republic", ignoreCase = true)

        /** La regla de [Cuenta.paraInvertir] para quien solo tiene lo que se ha elegido. */
        fun paraInvertir(soloInversion: Boolean?): Boolean = soloInversion == true
    }
}

enum class OrigenMovimiento(val id: String) { BANCO("banco"), CSV("csv") }

enum class OrigenCategoria(val id: String) { AUTO("auto"), REGLA("regla"), MANUAL("manual"), TRASPASO("traspaso") }

/** Categorías fijas de la app; las palabras clave de cada una se editan en `ReglaCategoria`. */
enum class Categoria(val id: String, val nombre: String) {
    NOMINA("nomina", "Nómina"),
    INTERESES("intereses", "Intereses"),
    SUPERMERCADO("supermercado", "Supermercado"),
    RESTAURANTES("restaurantes", "Restaurantes"),
    TRANSPORTE("transporte", "Transporte"),
    HOGAR("hogar", "Hogar y suministros"),
    TELEFONO("telefono", "Teléfono e internet"),
    SUSCRIPCIONES("suscripciones", "Suscripciones"),
    COMPRAS("compras", "Compras"),
    SALUD("salud", "Salud"),
    SEGUROS("seguros", "Seguros"),
    IMPUESTOS("impuestos", "Impuestos y tasas"),
    EFECTIVO("efectivo", "Efectivo"),
    BIZUM("bizum", "Bizum"),
    INVERSION("inversion", "Inversión"),
    TRASPASO("traspaso", "Traspaso"),
    OTROS_INGRESOS("otros_ingresos", "Otros ingresos"),
    OTROS_GASTOS("otros_gastos", "Otros gastos");

    companion object {
        fun deId(id: String) = entries.first { it.id == id }
    }
}

data class Movimiento(
    val cuentaId: String,
    /** Identificador estable (ver *Movimientos de los bancos*): igual en los dos móviles. */
    val id: String,
    val fecha: LocalDate,
    /** Positivo si entra dinero, negativo si sale. */
    val importe: Dinero,
    val descripcion: String,
    val contraparte: String?,
    val origen: OrigenMovimiento,
    val categoria: Categoria?,
    val origenCategoria: OrigenCategoria?,
    /** Enlaza las dos patas de un traspaso entre cuentas vuestras. */
    val parId: String?,
    /** El tipo de comercio de un pago con tarjeta (MCC, ISO 18245), si lo da el banco. No forma parte del [id]. */
    val mcc: String? = null,
    /** El tipo de operación según el banco (`código/subcódigo: descripción`), si lo da. No forma parte del [id]. */
    val codigoBanco: String? = null,
)

data class ReglaCategoria(val id: String, val palabra: String, val categoria: Categoria, val prioridad: Int)

enum class AsignacionCompra(val id: String) { PLAN("plan"), MANUAL("manual") }

/** Compra de ETF deducida de una salida de inversión de Trade Republic. */
data class Compra(
    val movimientoId: String,
    val persona: Persona,
    /** null = sin asignar: cuenta a coste. */
    val isin: String?,
    val planId: String?,
    val fecha: LocalDate,
    /** Importe invertido, en positivo. */
    val importe: Dinero,
    val precio: BigDecimal?,
    val fechaPrecio: LocalDate?,
    val participaciones: BigDecimal?,
    val asignadaPor: AsignacionCompra,
)

data class Foto(
    val fecha: LocalDate,
    val valorCartera: Dinero,
    val invertido: Dinero,
    val valorP1: Dinero,
    val valorP2: Dinero,
    val efectivo: Dinero,
    val estimada: Boolean,
)
