package es.carteraconjunta.app.bancos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista

/*
 * Las cuentas fuera de su antigua pestaña: una tarjeta en Inicio con los saldos, desde la que se abre cada cuenta, y la
 * lista de cuentas (conectar, actualizar) como pantalla interior de Inicio o de Ajustes.
 */

/**
 * Las cuentas vivas para la tarjeta de Inicio; null mientras llega la primera lectura. Inicio las recuerda una sola vez
 * para las cuatro vistas: al cambiar de vista ya están ahí.
 */
@Composable
fun recordarCuentasDeInicio(app: AppConjunta): State<List<CuentaE>?> =
    app.bancos.repo.cuentas.collectAsStateWithLifecycle(null)

/**
 * La cuenta de [vista] cuya tarjeta solo repetiría la cifra de la portada, o null: una sola cuenta, sin nada que avisar
 * de ella (un permiso por renovar sí se enseña). Inicio deja fuera la tarjeta de las cuentas en una vista sin cartera,
 * donde el patrimonio es justo el saldo de esa cuenta (la conjunta con su Ibercaja), y la portada abre esa cuenta.
 */
fun cuentaQueRepiteElPatrimonio(todas: List<CuentaE>?, vista: Vista, ahora: Long = System.currentTimeMillis()): String? {
    val deLaVista = todas.orEmpty().filter { c -> Titular.entries.firstOrNull { it.id == c.owner }?.let(vista::incluye) ?: false }
    return deLaVista.singleOrNull()?.takeIf { FormatoCuentas.aviso(it, ahora) == null }?.id
}

/**
 * Tarjeta de Inicio con las cuentas de [vista]: nombre, saldo y, si hay que renovar su permiso, el aviso. [todas] son
 * las de [recordarCuentasDeInicio] (null si aún se están leyendo). Tocar una cuenta abre su pantalla con
 * [alAbrirCuenta] (recibe su identificador); [alGestionar] abre la lista de cuentas.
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
    // Sin relleno: cada fila llega hasta los bordes de la tarjeta, para que se vea entera al tocarla.
    Tarjeta(modifier, relleno = 0.dp, separacion = 0.dp) {
        CabeceraSeccion(
            stringResource(R.string.cuentas),
            Modifier.padding(start = Espacio.relleno, end = Espacio.relleno, top = Espacio.relleno, bottom = Espacio.xs),
            icono = R.drawable.ic_cuentas,
            accion = { BotonTexto(onClick = alGestionar, Modifier.accionDeCabecera()) { Text(stringResource(R.string.bancos_gestionar)) } },
        )
        // Mientras se leen las cuentas no se dice que no hay: todavía no se sabe.
        if (todas != null && cuentas.isEmpty()) {
            Text(
                stringResource(if (todas.isEmpty()) R.string.bancos_inicio_sin_cuentas else R.string.bancos_inicio_sin_cuentas_vista),
                Modifier.padding(start = Espacio.relleno, end = Espacio.relleno, bottom = Espacio.relleno),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        cuentas.forEachIndexed { i, c ->
            if (i > 0) Separador(Modifier.padding(start = SANGRIA_DIVISOR, end = Espacio.relleno))
            FilaCuentaInicio(c, ahora, alAbrirCuenta?.let { abrir -> { abrir(c.id) } })
        }
        if (cuentas.isNotEmpty()) Column(Modifier.padding(bottom = Espacio.s)) {}
    }
}

/**
 * Para el botón de texto de una [CabeceraSeccion] («Gestionar», «Ver todos»): ocupa en la fila lo que dice la guía
 * (32 dp), para que el título quede a la misma altura que en las tarjetas sin botón, pero se sigue tocando en sus 48 dp
 * (sobresale 8 dp por arriba y por abajo, dentro del relleno de la tarjeta). Y su texto acaba donde acaban las cifras de
 * debajo, no 12 dp antes.
 */
internal fun Modifier.accionDeCabecera(): Modifier = offset(x = Espacio.m).layout { medible, restricciones ->
    val colocable = medible.measure(restricciones.copy(minHeight = 0))
    val alto = 32.dp.roundToPx().coerceAtMost(colocable.height)
    layout(colocable.width, alto) { colocable.place(0, (alto - colocable.height) / 2) }
}

/** Icono de 36 dp, su separación y el relleno de la fila: el divisor empieza donde el texto. */
private val SANGRIA_DIVISOR = 68.dp

@Composable
private fun FilaCuentaInicio(c: CuentaE, ahora: Long, alAbrir: (() -> Unit)?) {
    val aviso = FormatoCuentas.aviso(c, ahora)
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (alAbrir != null) {
                    Modifier.clickable(onClickLabel = stringResource(R.string.bancos_abrir_cuenta), onClick = alAbrir)
                } else {
                    Modifier.semantics(mergeDescendants = true) {}
                },
            )
            .heightIn(min = 60.dp)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCuenta(c, tamano = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(FormatoCuentas.nombre(c), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (aviso != null) {
                LineaAviso(aviso)
            } else {
                Text(bancoYCifras(c), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            c.balanceCents?.let { Dinero(it).enPantalla() } ?: stringResource(R.string.bancos_inicio_sin_saldo),
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

/**
 * Las cuentas como pantalla interior, con la vuelta arriba y el botón atrás del móvil. [volverA] es el nombre de la
 * pantalla a la que se vuelve. Con [cuentaInicial] (el identificador de una cuenta) se abre directamente la pantalla
 * de esa cuenta, y al volver de ella se vuelve a [volverA], sin pasar por la lista.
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
    ContenidoCuentas(app, modifier, volverA = volverA, alVolver = alVolver, cuentaInicial = cuentaInicial)
}
