package es.carteraconjunta.core.objetivos

import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.cartera.Resultado
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate

/**
 * Validación de lo que se escribe al crear o cambiar un objetivo. Devuelve el objetivo listo para guardar o los errores
 * por campo ([NOMBRE], [IMPORTE], [FECHA], [CUENTA]), con mensajes para mostrar tal cual.
 */
object FormularioObjetivo {

    const val NOMBRE = "nombre"
    const val IMPORTE = "importe"
    const val FECHA = "fecha"
    const val CUENTA = "cuenta"

    const val LARGO_NOMBRE = 40

    /** Tope de un objetivo: cien millones de euros. */
    val MAXIMO = Dinero(10_000_000_000)

    private val CON_MILES = Regex("""\d{1,3}(\.\d{3})+""")

    /**
     * `15000`, `15.000`, `15000,50`, `15.000,50` o `15000.5`, con o sin `€`. Un punto seguido de tres cifras separa
     * los miles, como se escribe en España: `15.000` son quince mil. null si no es un importe mayor que cero con dos
     * decimales como mucho, o si pasa de [MAXIMO].
     */
    fun leerImporte(texto: String): Dinero? {
        val limpio = Decimales.sinEspacios(texto).removeSuffix("€")
        val numero = if (CON_MILES.matches(limpio)) limpio.replace(".", "").toBigDecimal() else Decimales.parsear(limpio)
        if (numero == null || numero.signum() <= 0 || numero.stripTrailingZeros().scale() > 2) return null
        if (numero > MAXIMO.aEuros()) return null
        return Dinero.deEuros(numero)
    }

    /** Para el campo de texto: `15000` o `15000,50`, sin separador de miles ni símbolo. */
    fun textoImporte(importe: Dinero): String {
        val euros = importe.centimos / 100
        val centimos = importe.centimos % 100
        return if (centimos == 0L) "$euros" else "$euros,${centimos.toString().padStart(2, '0')}"
    }

    /**
     * [cuentas] son las cuentas vivas, para comprobar la que se elige. [hoy] y [anterior] (el objetivo que se cambia)
     * deciden la fecha: una nueva tiene que ser posterior a hoy; la que el objetivo ya tenía se puede dejar aunque haya
     * pasado. Lo mismo la cuenta: una nueva tiene que ser de la vista; la que ya tenía se conserva aunque haya
     * cambiado de titular. Al cambiar un objetivo, [id] y [creadoEn] son los suyos.
     */
    fun validar(
        id: String,
        creadoEn: Long,
        nombre: String,
        importe: String,
        fecha: LocalDate?,
        vista: Vista,
        queCuenta: QueCuenta,
        cuentaId: String?,
        icono: IconoObjetivo,
        cuentas: List<Cuenta>,
        hoy: LocalDate,
        anterior: Objetivo? = null,
    ): Resultado<Objetivo> {
        val errores = linkedMapOf<String, String>()
        val nombreOk = nombre.trim()
        when {
            nombreOk.isEmpty() -> errores[NOMBRE] = "Ponedle un nombre"
            nombreOk.length > LARGO_NOMBRE -> errores[NOMBRE] = "El nombre es demasiado largo: $LARGO_NOMBRE letras como mucho"
        }
        val importeOk = leerImporte(importe)
        if (importeOk == null) {
            errores[IMPORTE] = if (importe.isBlank()) "Escribid el importe del objetivo" else "Importe no válido, por ejemplo 15000 o 15.000,50"
        }
        if (fecha != null && fecha != anterior?.fechaLimite && !fecha.isAfter(hoy)) {
            errores[FECHA] = "La fecha tiene que ser posterior a hoy"
        }
        when {
            queCuenta !in Objetivos.opciones(vista) -> errores[CUENTA] = "La cuenta conjunta no tiene cartera: elegid sus cuentas"
            queCuenta == QueCuenta.CUENTA && cuentas.none { it.id == cuentaId } -> errores[CUENTA] = "Elegid una cuenta"
            queCuenta == QueCuenta.CUENTA && (cuentaId != anterior?.cuentaId || vista != anterior?.vista) &&
                Objetivos.cuentasDe(cuentas, vista).none { it.id == cuentaId } -> errores[CUENTA] = "Elegid una cuenta de esa vista"
        }
        if (errores.isNotEmpty()) return Resultado.Errores(errores)
        return Resultado.Valido(
            Objetivo(
                id = id,
                nombre = nombreOk,
                importe = importeOk!!,
                fechaLimite = fecha,
                vista = vista,
                queCuenta = queCuenta,
                cuentaId = cuentaId.takeIf { queCuenta == QueCuenta.CUENTA },
                icono = icono,
                creadoEn = creadoEn,
            ),
        )
    }
}
