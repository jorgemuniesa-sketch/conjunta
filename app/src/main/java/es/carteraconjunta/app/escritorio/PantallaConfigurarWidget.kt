package es.carteraconjunta.app.escritorio

import android.util.SizeF
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/** Lo que se elige de un widget: su vista y si tapa los importes. */
internal data class EleccionWidget(val vista: Vista, val ocultos: Boolean)

/**
 * La configuración de un widget: arriba, el widget tal como se va a ver en la pantalla de inicio, con las cifras de
 * verdad y del [tamano] (dp) que va a tener; debajo, la vista (de quién son las cifras; no cambia la de la app) y si
 * tapa los importes, con lo que hay que saber en una línea. [nuevo] dice si se está poniendo o se está cambiando.
 */
@Composable
internal fun PantallaConfigurarWidget(
    app: AppConjunta,
    tipo: TipoWidget,
    inicial: EleccionWidget,
    nuevo: Boolean,
    tamano: SizeF,
    alGuardar: (EleccionWidget) -> Unit,
    modifier: Modifier = Modifier,
) {
    var vista by rememberSaveable { mutableStateOf(inicial.vista) }
    var ocultos by rememberSaveable { mutableStateOf(inicial.ocultos) }
    val ojo by app.preferencias.importesOcultos.collectAsStateWithLifecycle()
    val hilo = LocalCalculo.current
    // Las cifras se leen una vez, fuera del hilo de la pantalla; mientras llegan, el widget se ve como al ponerlo.
    val calculo by produceState<CalculoEscritorio?>(null, app, hilo) {
        value = try {
            withContext(hilo) { app.escritorio.leer() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    val nombres = nombresVista { app.preferencias.nombre(it) }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = Espacio.l, vertical = Espacio.l),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                LogoConjunta(44.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(if (tipo == TipoWidget.ESTE_MES) R.string.escritorio_config_titulo_este_mes else R.string.escritorio_config_titulo_patrimonio),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.escritorio_config_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            VistaPrevia(tipo, calculo, EleccionWidget(vista, ocultos || ojo), nombres.getValue(vista), tamano)

            Tarjeta {
                CabeceraSeccion(stringResource(R.string.escritorio_config_vista), subtitulo = stringResource(R.string.escritorio_config_vista_ayuda))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    Vista.entries.forEach { v -> ChipOpcion(nombres.getValue(v), vista == v, { vista = v }) }
                }
            }

            Tarjeta {
                val ocultar = stringResource(R.string.escritorio_config_ocultar)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                        Text(ocultar, style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.escritorio_config_ocultar_ayuda),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = ocultos, onCheckedChange = { ocultos = it }, modifier = Modifier.semantics { contentDescription = ocultar })
                }
            }

            Button(
                onClick = { alGuardar(EleccionWidget(vista, ocultos)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Text(stringResource(if (nuevo) R.string.escritorio_config_anadir else R.string.escritorio_config_guardar))
            }
        }
    }
}

/**
 * El widget de verdad (sus `RemoteViews`, sin el toque que abre la app) sobre un fondo de escritorio, al tamaño que va a
 * tener o al que quepa en la pantalla. Sigue el modo claro u oscuro del móvil, como en el escritorio.
 */
@Composable
private fun VistaPrevia(tipo: TipoWidget, calculo: CalculoEscritorio?, eleccion: EleccionWidget, nombreVista: String, tamano: SizeF) {
    val context = LocalContext.current
    val esquema = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Text(stringResource(R.string.escritorio_config_vista_previa), style = MaterialTheme.typography.labelLarge, color = esquema.onSurfaceVariant)
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.extraLarge)
                .background(Brush.linearGradient(listOf(esquema.surfaceContainerHigh, esquema.outlineVariant)))
                .padding(vertical = Espacio.xl, horizontal = Espacio.l),
            contentAlignment = Alignment.Center,
        ) {
            val ancho = minOf(tamano.width, maxWidth.value)
            val remoto = remember(calculo, eleccion, nombreVista, tipo, ancho, tamano.height) {
                if (calculo == null) {
                    RemoteViews(context.packageName, if (tipo == TipoWidget.ESTE_MES) R.layout.escritorio_cargando_este_mes else R.layout.escritorio_cargando_patrimonio)
                } else {
                    PintorEscritorio.paraTamano(
                        context,
                        calculo.contenido(tipo, eleccion.vista),
                        AspectoWidget(nombreVista, eleccion.ocultos),
                        SizeF(ancho, tamano.height),
                        alTocar = null,
                    )
                }
            }
            AndroidView(
                factory = { FrameLayout(it) },
                update = { marco ->
                    marco.removeAllViews()
                    marco.addView(remoto.apply(marco.context, marco), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                },
                modifier = Modifier.size(ancho.dp, tamano.height.dp),
            )
        }
    }
}
