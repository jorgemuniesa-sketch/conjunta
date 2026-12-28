package es.carteraconjunta.app.cartera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.bancos.AvisoCuenta
import es.carteraconjunta.app.bancos.FormatoCuentas
import es.carteraconjunta.app.bancos.deVista
import es.carteraconjunta.app.bancos.diaSinLeer
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.DatosFicha
import es.carteraconjunta.app.ui.componentes.Pastilla
import es.carteraconjunta.app.ui.componentes.Portada
import es.carteraconjunta.app.ui.componentes.RejillaDeFichas
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.componentes.vistaDe
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import java.math.BigDecimal

/**
 * Lo primero de Inicio y lo más grande: el dinero que hay en las cuentas de la vista, todas juntas, y debajo cada cuenta en su
 * ficha, del color de quien es, con su saldo. La cartera lleva la suya, y la portada dice cuánto suman con ella. Cada ficha
 * abre lo suyo, y la portada, el patrimonio. Si una cuenta no se está leyendo, lo dice una marca en su esquina.
 */
@Composable
internal fun ElDinero(
    app: AppConjunta,
    cuentas: List<CuentaE>,
    cifras: CifrasPanel,
    vista: Vista,
    nombres: Map<Vista, String>,
    alAbrirCuenta: (String) -> Unit,
    alAbrirCartera: (() -> Unit)?,
    alAbrirPatrimonio: () -> Unit,
) {
    val ahora = remember { System.currentTimeMillis() }
    val suyas = remember(cuentas, vista) { cuentas.deVista(vista) }
    val hayCartera = cifras.conCartera && (cifras.valor != Dinero.CERO || cifras.invertido != Dinero.CERO)
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones)) {
        Portada(
            etiqueta = when (vista) {
                Vista.TOTAL -> stringResource(R.string.dinero_total)
                Vista.CONJUNTA -> stringResource(R.string.dinero_conjunta)
                else -> stringResource(R.string.dinero_persona, nombres.getValue(vista))
            },
            cifra = cifras.efectivo.enPantalla(),
            vista = vista,
            accion = stringResource(R.string.inicio_ver_patrimonio),
            alTocar = alAbrirPatrimonio,
        ) {
            when {
                suyas.isEmpty() -> Pastilla(stringResource(if (vista == Vista.CONJUNTA) R.string.dinero_sin_conjunta else R.string.dinero_sin_cuentas))
                hayCartera -> Pastilla(stringResource(R.string.dinero_con_la_cartera, importeEnPantalla(FormatoAnalisis.eurosRedondos(cifras.patrimonio))), icono = R.drawable.ic_cartera)
            }
        }
        val c = Conjunta.colores
        val fichas = suyas.map { cuenta ->
            val titular = Titular.entries.firstOrNull { it.id == cuenta.owner }
            DatosFicha(
                titulo = FormatoCuentas.nombre(cuenta),
                detalle = deQuien(app, cuenta, titular, vista),
                cifra = cuenta.balanceCents?.let { Dinero(it).enPantalla() } ?: stringResource(R.string.bancos_inicio_sin_saldo),
                bloque = titular?.let { c.de(vistaDe(it)) } ?: c.total,
                icono = if (FormatoCuentas.esBroker(cuenta)) R.drawable.ic_cat_efectivo else R.drawable.ic_cuentas,
                marca = FormatoCuentas.aviso(cuenta, ahora)?.let { marcaDe(it) },
                accion = stringResource(R.string.bancos_abrir_cuenta),
                alTocar = { alAbrirCuenta(cuenta.id) },
            )
        } + listOfNotNull(
            DatosFicha(
                titulo = stringResource(R.string.cartera),
                detalle = textoGanancia(cifras.ganancia, cifras.rentabilidad),
                cifra = cifras.valor.enPantalla(),
                bloque = c.menta,
                icono = R.drawable.ic_cat_inversion,
                accion = stringResource(R.string.tenencia_abrir_cartera),
                alTocar = alAbrirCartera,
            ).takeIf { hayCartera },
        )
        RejillaDeFichas(fichas)
    }
}

/** De quién es una cuenta y de qué banco, sin repetir lo que ya dice su nombre: «Ana · Ibercaja», «Ibercaja ···7740». */
@Composable
private fun deQuien(app: AppConjunta, cuenta: CuentaE, titular: Titular?, vista: Vista): String {
    val quien = when (titular) {
        Titular.P1, Titular.P2 -> app.preferencias.nombre(if (titular == Titular.P1) es.carteraconjunta.core.Persona.P1 else es.carteraconjunta.core.Persona.P2)
        Titular.CONJUNTA -> stringResource(R.string.diseno_vista_conjunta)
        null -> null
    }.takeIf { vista == Vista.TOTAL }
    val banco = cuenta.bank.takeIf { !it.equals(FormatoCuentas.nombre(cuenta), ignoreCase = true) }
    val cifras = cuenta.ibanLast4?.takeIf { it.isNotBlank() && quien == null }?.let { "···$it" }
    return listOfNotNull(quien, listOfNotNull(banco, cifras).joinToString(" ").takeIf { it.isNotEmpty() }).joinToString(" · ").ifEmpty { cuenta.bank }
}

/** El aviso de una cuenta en dos palabras, para la esquina de su ficha: el resto está en su pantalla. */
@Composable
private fun marcaDe(aviso: AvisoCuenta): String = when (aviso) {
    is AvisoCuenta.SinLeer -> stringResource(R.string.dinero_marca_del, diaSinLeer(aviso.desde))
    AvisoCuenta.Caducada -> stringResource(R.string.dinero_marca_caducada)
    AvisoCuenta.Error -> stringResource(R.string.dinero_marca_error)
    is AvisoCuenta.PorCaducar -> stringResource(R.string.dinero_marca_por_caducar, aviso.dias)
}

/** «Gana 5.044 €, un 21,4 %», «Pierde…» o «Ni gana ni pierde»: con los importes ocultos, solo el tanto por ciento. */
@Composable
internal fun textoGanancia(ganancia: Dinero, rentabilidad: BigDecimal?): String {
    if (ganancia.centimos == 0L) return stringResource(R.string.tenencia_ni_gana)
    val porCiento = rentabilidad?.let { FormatoAnalisis.porcentaje(it.abs()) }
    val cuanto = importeEnPantalla(FormatoAnalisis.eurosRedondos(Dinero(Math.abs(ganancia.centimos))))
    return when {
        porCiento == null -> stringResource(if (ganancia.centimos > 0) R.string.tenencia_gana else R.string.tenencia_pierde, cuanto)
        else -> stringResource(if (ganancia.centimos > 0) R.string.tenencia_gana_con else R.string.tenencia_pierde_con, cuanto, porCiento)
    }
}

/** Lo ganado o perdido, en la pastilla de una portada: con su flecha, para que no dependa solo del signo. */
@Composable
internal fun PastillaDeGanancia(ganancia: Dinero, rentabilidad: BigDecimal?) = Pastilla(
    textoGanancia(ganancia, rentabilidad),
    icono = when {
        ganancia.centimos > 0 -> R.drawable.ic_flecha_subida
        ganancia.centimos < 0 -> R.drawable.ic_flecha_bajada
        else -> null
    },
)
