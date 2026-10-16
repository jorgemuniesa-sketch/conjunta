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

enum class OrigenCategoria(val id: String) {
    AUTO("auto"), REGLA("regla"), MANUAL("manual"), TRASPASO("traspaso");

    companion object {
        /** El origen de [id], o null si no se conoce. */
        fun deId(id: String?): OrigenCategoria? = id?.let { buscado -> entries.firstOrNull { it.id == buscado } }
    }
}

/** Si una categoría es de lo que se gasta, de lo que entra o de dinero que cambia de sitio sin dejar de ser vuestro. */
enum class TipoCategoria { GASTO, INGRESO, APARTE }

/**
 * Los grupos en los que se enseñan las categorías al elegir una (ver *Categorías* en docs/PLAN.md), en este orden: solo
 * sirven para encontrarlas antes; no cambian ninguna cuenta.
 */
enum class GrupoCategoria(val nombre: String) {
    COMIDA("Comida"),
    CASA("Casa"),
    MOVERSE("Moverse"),
    COMPRAS("Tiendas"),
    TIEMPO_LIBRE("Tiempo libre"),
    SALUD_Y_FAMILIA("Salud, estudios y mascotas"),
    DINERO("Bancos, impuestos y efectivo"),
    INGRESOS("Ingresos"),
    APARTE("Ni gasto ni ingreso"),
}

/**
 * Categorías fijas de la app; las palabras clave de cada una se editan en `ReglaCategoria`. El orden es el de los
 * selectores y las listas (primero los gastos, por grupos; luego los ingresos; al final la inversión y los traspasos).
 * La prioridad de las palabras clave de fábrica no sale de aquí, sino de la tabla de `ReglasIniciales`.
 *
 * Los ids se guardan en la base de datos y viajan entre los móviles: no cambian nunca. Un id que no se conoce (de una
 * versión más nueva) se lee con [deId], que no falla.
 */
enum class Categoria(val id: String, val nombre: String, val tipo: TipoCategoria, val grupo: GrupoCategoria) {
    SUPERMERCADO("supermercado", "Supermercado", TipoCategoria.GASTO, GrupoCategoria.COMIDA),
    RESTAURANTES("restaurantes", "Restaurantes", TipoCategoria.GASTO, GrupoCategoria.COMIDA),
    VIVIENDA("vivienda", "Vivienda", TipoCategoria.GASTO, GrupoCategoria.CASA),
    SUMINISTROS("suministros", "Luz, agua y gas", TipoCategoria.GASTO, GrupoCategoria.CASA),
    HOGAR("hogar", "Hogar", TipoCategoria.GASTO, GrupoCategoria.CASA),
    TELEFONO("telefono", "Teléfono e internet", TipoCategoria.GASTO, GrupoCategoria.CASA),
    SEGUROS("seguros", "Seguros", TipoCategoria.GASTO, GrupoCategoria.CASA),
    TRANSPORTE("transporte", "Transporte", TipoCategoria.GASTO, GrupoCategoria.MOVERSE),
    COCHE("coche", "Coche", TipoCategoria.GASTO, GrupoCategoria.MOVERSE),
    VIAJES("viajes", "Viajes", TipoCategoria.GASTO, GrupoCategoria.MOVERSE),
    COMPRAS("compras", "Compras", TipoCategoria.GASTO, GrupoCategoria.COMPRAS),
    ROPA("ropa", "Ropa y calzado", TipoCategoria.GASTO, GrupoCategoria.COMPRAS),
    CUIDADO_PERSONAL("cuidado_personal", "Cuidado personal", TipoCategoria.GASTO, GrupoCategoria.COMPRAS),
    OCIO("ocio", "Ocio", TipoCategoria.GASTO, GrupoCategoria.TIEMPO_LIBRE),
    DEPORTE("deporte", "Deporte", TipoCategoria.GASTO, GrupoCategoria.TIEMPO_LIBRE),
    SUSCRIPCIONES("suscripciones", "Suscripciones", TipoCategoria.GASTO, GrupoCategoria.TIEMPO_LIBRE),
    REGALOS("regalos", "Regalos y donaciones", TipoCategoria.GASTO, GrupoCategoria.TIEMPO_LIBRE),
    SALUD("salud", "Salud", TipoCategoria.GASTO, GrupoCategoria.SALUD_Y_FAMILIA),
    EDUCACION("educacion", "Educación", TipoCategoria.GASTO, GrupoCategoria.SALUD_Y_FAMILIA),
    MASCOTAS("mascotas", "Mascotas", TipoCategoria.GASTO, GrupoCategoria.SALUD_Y_FAMILIA),
    IMPUESTOS("impuestos", "Impuestos y tasas", TipoCategoria.GASTO, GrupoCategoria.DINERO),
    COMISIONES("comisiones", "Comisiones del banco", TipoCategoria.GASTO, GrupoCategoria.DINERO),
    EFECTIVO("efectivo", "Efectivo", TipoCategoria.GASTO, GrupoCategoria.DINERO),
    BIZUM("bizum", "Bizum", TipoCategoria.GASTO, GrupoCategoria.DINERO),
    OTROS_GASTOS("otros_gastos", "Otros gastos", TipoCategoria.GASTO, GrupoCategoria.DINERO),
    NOMINA("nomina", "Nómina", TipoCategoria.INGRESO, GrupoCategoria.INGRESOS),
    AYUDAS("ayudas", "Ayudas y prestaciones", TipoCategoria.INGRESO, GrupoCategoria.INGRESOS),
    INTERESES("intereses", "Intereses y dividendos", TipoCategoria.INGRESO, GrupoCategoria.INGRESOS),
    VENTAS("ventas", "Ventas", TipoCategoria.INGRESO, GrupoCategoria.INGRESOS),
    OTROS_INGRESOS("otros_ingresos", "Otros ingresos", TipoCategoria.INGRESO, GrupoCategoria.INGRESOS),
    INVERSION("inversion", "Inversión", TipoCategoria.APARTE, GrupoCategoria.APARTE),
    TRASPASO("traspaso", "Traspaso", TipoCategoria.APARTE, GrupoCategoria.APARTE);

    /** De lo que se gasta: una salida suya es un gasto y una entrada suya, una devolución (ver *Totales*). */
    val esGasto: Boolean get() = tipo == TipoCategoria.GASTO

    /** De lo que entra: sus palabras clave solo valen para lo que entra y no tiene presupuestos. */
    val esIngreso: Boolean get() = tipo == TipoCategoria.INGRESO

    companion object {
        /** Las categorías de gasto, en su orden. */
        val DE_GASTO: List<Categoria> = entries.filter { it.esGasto }

        /** Las categorías de ingreso, en su orden. */
        val DE_INGRESO: List<Categoria> = entries.filter { it.esIngreso }

        /** La categoría de [id], o null si no se conoce (vacío, roto o de una versión más nueva de la app). */
        fun deId(id: String?): Categoria? = id?.let { buscado -> entries.firstOrNull { it.id == buscado } }

        /**
         * La categoría de [id] para un importe de [centimos]: si no se conoce, otros ingresos si entra dinero (o es cero)
         * y otros gastos si sale, que es lo mismo que cuenta *Totales* para un movimiento sin categoría.
         */
        fun deId(id: String?, centimos: Long): Categoria = deId(id) ?: porSigno(centimos)

        /** Otros ingresos si entra dinero (o es cero) y otros gastos si sale: lo que queda cuando nada dice qué es. */
        fun porSigno(centimos: Long): Categoria = if (centimos >= 0) OTROS_INGRESOS else OTROS_GASTOS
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
    /**
     * El IBAN de la otra cuenta, en grupos de cuatro, si lo da el banco: a dónde va el dinero si sale y de dónde viene si
     * entra. Dice si una transferencia va a una cuenta vuestra o de fuera (ver `Traspasos`). No forma parte del [id].
     */
    val cuentaOtraParte: String? = null,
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
