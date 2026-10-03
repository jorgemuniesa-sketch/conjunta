package es.carteraconjunta.app.ui.inicio

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.avisos.Notificador
import es.carteraconjunta.app.bancos.bancos
import es.carteraconjunta.app.cartera.cartera
import es.carteraconjunta.app.sincronizacion.emparejado
import es.carteraconjunta.app.sincronizacion.sincronizador
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/**
 * Los primeros pasos de este móvil, o null mientras se miran. Se vuelven a mirar con cada cambio en las cuentas o en
 * los ETF, al emparejar o desemparejar y al volver a la app (los avisos se activan en los ajustes del móvil). Leer las
 * claves descifra el almacén: va fuera del hilo de la pantalla.
 */
@Composable
fun recordarPrimerosPasos(app: AppConjunta): State<PrimerosPasos?> {
    val calculo = LocalCalculo.current
    var vueltas by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        vueltas++
        onPauseOrDispose { }
    }
    val emparejamientos by app.sincronizador.emparejamientos.collectAsStateWithLifecycle()
    val flujo = remember(app, calculo, vueltas, emparejamientos) {
        combine(app.bancos.repo.cuentas, app.cartera.fondos) { cuentas, fondos ->
            PrimerosPasos.de(
                conClave = hayClaveDeBanco(app),
                conBanco = cuentas.isNotEmpty(),
                conCartera = fondos.isNotEmpty(),
                emparejado = app.emparejado(),
                conAvisos = Notificador(app).puedeAvisar(),
            )
        }.flowOn(calculo)
    }
    return flujo.collectAsStateWithLifecycle(null)
}

/** Si en este móvil hay alguna clave de Enable Banking. Con el almacén ilegible, como si no la hubiera. */
private fun hayClaveDeBanco(app: AppConjunta): Boolean = try {
    Persona.entries.any { app.secretos.estadoClaveBanco(it).presente }
} catch (e: Exception) {
    false
}

/**
 * La lista de los primeros pasos con su estado: los hechos, con su marca; los que faltan, con una frase y un toque que
 * lleva a donde se hacen ([alAbrir]). Con [alCerrar] sale abajo «Ya lo haré».
 *
 * [compacta] es para cuando debajo hay más cosas que ver: solo los pasos que faltan, en una línea cada uno; los hechos
 * los cuentan la barra y el «Llevas 2 de 5».
 */
@Composable
fun TarjetaPrimerosPasos(
    pasos: PrimerosPasos,
    alAbrir: (Paso) -> Unit,
    modifier: Modifier = Modifier,
    alCerrar: (() -> Unit)? = null,
    compacta: Boolean = false,
) {
    Tarjeta(modifier, relleno = 0.dp, separacion = 0.dp) {
        Column(
            Modifier.padding(start = Espacio.l, end = Espacio.l, top = Espacio.l, bottom = Espacio.s),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(
                    stringResource(R.string.pasos_titulo),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.pasos_progreso, pasos.hechos.size, pasos.total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LinearProgressIndicator(
                progress = { pasos.hechos.size.toFloat() / pasos.total },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
        }
        Paso.entries.filter { !compacta || !pasos.hecho(it) }.forEach { paso ->
            FilaPaso(paso, pasos.hecho(paso), conDetalle = !compacta) { alAbrir(paso) }
        }
        if (alCerrar != null) {
            TextButton(onClick = alCerrar, modifier = Modifier.align(Alignment.End).padding(end = Espacio.s, bottom = Espacio.xs)) {
                Text(stringResource(R.string.pasos_cerrar))
            }
        } else {
            Column(Modifier.height(Espacio.s)) {}
        }
    }
}

@Composable
private fun FilaPaso(paso: Paso, hecho: Boolean, conDetalle: Boolean, alAbrir: () -> Unit) {
    val visual = visualDe(paso)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (hecho) Modifier else Modifier.clickable(role = Role.Button, onClick = alAbrir))
            .heightIn(min = if (hecho || !conDetalle) 52.dp else 64.dp)
            .padding(horizontal = Espacio.l, vertical = Espacio.s)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        if (hecho) {
            IconoCirculo(R.drawable.ic_check, Conjunta.colores.positivo, tamano = 36.dp, descripcion = stringResource(R.string.pasos_hecho))
        } else {
            IconoCirculo(visual.icono, MaterialTheme.colorScheme.primary, tamano = 36.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(visual.titulo),
                style = MaterialTheme.typography.titleSmall,
                color = if (hecho) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (!hecho && conDetalle) {
                Text(
                    stringResource(visual.detalle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!hecho) {
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private class VisualPaso(@DrawableRes val icono: Int, @StringRes val titulo: Int, @StringRes val detalle: Int)

private fun visualDe(paso: Paso): VisualPaso = when (paso) {
    Paso.CLAVE -> VisualPaso(R.drawable.ic_llave, R.string.pasos_clave, R.string.pasos_clave_detalle)
    Paso.BANCO -> VisualPaso(R.drawable.ic_cuentas, R.string.pasos_banco, R.string.pasos_banco_detalle)
    Paso.CARTERA -> VisualPaso(R.drawable.ic_cartera, R.string.pasos_cartera, R.string.pasos_cartera_detalle)
    Paso.EMPAREJAR -> VisualPaso(R.drawable.ic_sincronizar, R.string.pasos_emparejar, R.string.pasos_emparejar_detalle)
    Paso.AVISOS -> VisualPaso(R.drawable.ic_avisos, R.string.pasos_avisos, R.string.pasos_avisos_detalle)
}
