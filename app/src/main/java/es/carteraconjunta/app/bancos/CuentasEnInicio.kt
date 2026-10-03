package es.carteraconjunta.app.bancos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista

/*
 * Las cuentas fuera de su antigua pestaña: una tarjeta en Inicio con los saldos y la pantalla de siempre (conectar,
 * renovar, alias, titular) como pantalla interior de Inicio o de Ajustes.
 */

/**
 * Las cuentas vivas para la tarjeta de Inicio; null mientras llega la primera lectura. Inicio las recuerda una sola vez
 * para las cuatro vistas: al cambiar de vista ya están ahí.
 */
@Composable
fun recordarCuentasDeInicio(app: AppConjunta): State<List<CuentaE>?> =
    app.bancos.repo.cuentas.collectAsStateWithLifecycle(null)

/**
 * Tarjeta de Inicio con las cuentas de [vista]: nombre, saldo y, si hay que renovar su permiso, el aviso. [todas] son
 * las de [recordarCuentasDeInicio] (null si aún se están leyendo). [alGestionar] abre la pantalla de cuentas.
 */
@Composable
fun TarjetaCuentasInicio(
    todas: List<CuentaE>?,
    vista: Vista,
    modifier: Modifier = Modifier,
    alAbrirCuenta: ((String) -> Unit)? = null,
    alGestionar: () -> Unit,
) {
    val ahora = remember { System.currentTimeMillis() }
    val cuentas = remember(todas, vista) {
        todas.orEmpty().filter { c -> Titular.entries.firstOrNull { it.id == c.owner }?.let(vista::incluye) ?: false }
    }
    Tarjeta(modifier, separacion = Espacio.s) {
        CabeceraSeccion(
            stringResource(R.string.cuentas),
            icono = R.drawable.ic_cuentas,
            accion = { TextButton(onClick = alGestionar) { Text(stringResource(R.string.bancos_gestionar)) } },
        )
        // Mientras se leen las cuentas no se dice que no hay: todavía no se sabe.
        if (todas != null && cuentas.isEmpty()) {
            Text(
                stringResource(if (todas.isEmpty()) R.string.bancos_inicio_sin_cuentas else R.string.bancos_inicio_sin_cuentas_vista),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        cuentas.forEachIndexed { i, c ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            FilaCuentaInicio(c, ahora)
        }
    }
}

@Composable
private fun FilaCuentaInicio(c: CuentaE, ahora: Long) {
    val dias = c.consentUntil?.let { FormatoCuentas.diasRestantes(it, ahora) }
    val renovar = c.status == EstadoCuenta.CADUCADA.id || c.status == EstadoCuenta.ERROR.id ||
        (dias != null && dias <= FormatoCuentas.DIAS_AVISO)
    val esBroker = c.bank.contains("Trade Republic", ignoreCase = true)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(
            if (esBroker) R.drawable.ic_cat_inversion else R.drawable.ic_cuentas,
            if (esBroker) Conjunta.colores.serie(1) else MaterialTheme.colorScheme.primary,
            tamano = 36.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.alias?.takeIf { it.isNotBlank() } ?: c.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val banco = c.ibanLast4?.let { stringResource(R.string.bancos_iban, c.bank, it) } ?: c.bank
            if (renovar) {
                Text(
                    stringResource(R.string.bancos_inicio_renovar),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                Text(banco, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            c.balanceCents?.let { Dinero(it).formatear() } ?: stringResource(R.string.bancos_inicio_sin_saldo),
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

/**
 * La pantalla de cuentas como pantalla interior, con la vuelta arriba y el botón atrás del móvil. [volverA] es el
 * nombre de la pantalla a la que se vuelve.
 */
@Composable
fun PantallaCuentasInterior(
    app: AppConjunta,
    volverA: String,
    alVolver: () -> Unit,
    modifier: Modifier = Modifier,
    cuentaInicial: String? = null,
) {
    BackHandler(onBack = alVolver)
    Column(modifier.fillMaxSize()) {
        BotonVolver(volverA, alVolver, Modifier.padding(horizontal = Espacio.l))
        ContenidoCuentas(app, Modifier.weight(1f))
    }
}
