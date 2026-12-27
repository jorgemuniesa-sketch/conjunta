package es.carteraconjunta.app.sincronizacion

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.Dato
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.FilaMenu
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.TiempoDicho
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.Instant

/** `hace 5 minutos`, `ayer a las 20:10`, `el 3 de octubre` ([TiempoDicho]). */
internal fun cuandoDicho(ms: Long, ahora: Long): String = TiempoDicho.hace(Instant.ofEpochMilli(ms), Instant.ofEpochMilli(ahora))

/**
 * Ajustes > Sincronizar: los dos círculos, uno por móvil, una frase que dice cómo vais y un solo botón, que busca al otro
 * móvil por Bluetooth y por la wifi de casa a la vez. Mientras se busca, los círculos se acercan y debajo se ve cómo va cada
 * camino; lo demás se aparta. Emparejados y sin nada en marcha, debajo quedan la última vez por cada camino y lo que toca
 * al cambiar de móvil. El título lo pone la pantalla interior de Ajustes.
 *
 * Con [soloEmparejar], solo lo de emparejar: es lo que se ve al estrenar un móvil trayéndoselo todo del otro.
 */
@Composable
internal fun PantallaSincronizacion(app: AppConjunta, soloEmparejar: Boolean = false) {
    val context = LocalContext.current
    val nearby = app.nearby
    val estado by nearby.estado.collectAsStateWithLifecycle()
    val ultima by app.sincronizador.ultima.collectAsStateWithLifecycle()
    val emparejamientos by app.sincronizador.emparejamientos.collectAsStateWithLifecycle()
    // Se vuelve a leer al cambiar el estado: tras emparejar o desemparejar, la pantalla lo refleja sin salir de Ajustes.
    val emparejado = remember(estado, emparejamientos) { app.emparejado() }
    val porVia = remember(ultima, emparejamientos) { EstadoSincronizacion(app).let { e -> Via.entries.associateWith(e::bienPor) } }
    val breve = recordarSincronizacionBreve(app)
    val ahora by horaDeAhora()
    val otro = nombreDelOtro(app)

    var explicandoPara by remember { mutableStateOf<Modo?>(null) }
    var pidiendoPara by rememberSaveable { mutableStateOf<Modo?>(null) }
    // Ya se han pedido los permisos y Android ha dicho que no a alguno: no se vuelve a preguntar cada vez; se busca por
    // donde se pueda y el camino que falta lo dice, con su botón.
    var yaPedidos by rememberSaveable { mutableStateOf(false) }
    var confirmandoDesemparejar by remember { mutableStateOf(false) }
    var desemparejando by remember { mutableStateOf(false) }
    var noSePudoDesemparejar by remember { mutableStateOf(false) }
    val ambitoPantalla = rememberCoroutineScope()

    val pedirPermisos = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val modo = pidiendoPara ?: return@rememberLauncherForActivityResult
        pidiendoPara = null
        yaPedidos = true
        nearby.empezar(modo, caminosSinPermiso(context))
    }

    fun pulsar(modo: Modo) {
        nearby.aceptarAviso()
        if (yaPedidos || permisosAPedir(context).isEmpty()) nearby.empezar(modo, caminosSinPermiso(context)) else explicandoPara = modo
    }

    val modo = nearby.modo ?: Modo.EMPAREJAR
    val enCurso = estado != EstadoNearby.Inactivo
    EncuentroDeMoviles(
        estado = estado,
        modo = modo,
        // Mientras se empareja otra vez, los círculos empiezan separados: el móvil de antes ya no cuenta.
        juntos = emparejado && !(enCurso && modo == Modo.EMPAREJAR),
        uno = deQuien(app, Persona.P1),
        dos = deQuien(app, Persona.P2),
        enReposo = {
            if (emparejado && !soloEmparejar) {
                EnReposo(otro, breve, ahora) { pulsar(Modo.SINCRONIZAR) }
            } else {
                PorEmparejar(soloEmparejar) { pulsar(Modo.EMPAREJAR) }
            }
        },
        alResponder = nearby::responder,
        alCancelar = nearby::cancelar,
        alAceptar = nearby::aceptarAviso,
        alReintentar = {
            nearby.cancelar()
            pulsar(modo)
        },
        alEmparejar = { pulsar(Modo.EMPAREJAR) },
    )

    if (emparejado && !soloEmparejar && !enCurso) {
        Seccion(stringResource(R.string.sinc_ultima_vez)) {
            UltimaVez(R.string.sinc_por_wifi, porVia.getValue(Via.WIFI), ahora, R.string.sinc_por_wifi_detalle)
            UltimaVez(R.string.sinc_por_bluetooth, porVia.getValue(Via.NEARBY), ahora, R.string.sinc_por_bluetooth_detalle)
        }
        Seccion(stringResource(R.string.sinc_cambio_de_movil)) {
            FilaMenu(
                EntradaMenu(
                    stringResource(R.string.sinc_volver_a_emparejar),
                    stringResource(R.string.sinc_volver_a_emparejar_texto),
                    R.drawable.ic_sincronizar,
                    alAbrir = { pulsar(Modo.EMPAREJAR) },
                ),
            )
            BotonTexto(
                onClick = {
                    noSePudoDesemparejar = false
                    confirmandoDesemparejar = true
                },
                enabled = !desemparejando,
                modifier = Modifier.padding(horizontal = Espacio.margen - 8.dp, vertical = Espacio.s).heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
            ) { Text(stringResource(if (desemparejando) R.string.sinc_desemparejando else R.string.sinc_desemparejar)) }
            if (noSePudoDesemparejar) {
                Nota(stringResource(R.string.sinc_desemparejar_no_se_pudo), Modifier.padding(horizontal = Espacio.margen).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }

    if (confirmandoDesemparejar) {
        DialogoConfirmar(
            titulo = stringResource(R.string.sinc_desemparejar_titulo),
            texto = stringResource(R.string.sinc_desemparejar_texto),
            confirmar = stringResource(R.string.sinc_desemparejar_confirmar),
            alConfirmar = {
                confirmandoDesemparejar = false
                desemparejando = true
                ambitoPantalla.launch {
                    // El trabajo va en el ámbito de la app: termina aunque se salga de Ajustes a medias.
                    noSePudoDesemparejar = !app.ambito.async { desemparejar(app) }.await()
                    desemparejando = false
                }
            },
            cancelar = stringResource(R.string.sinc_cancelar),
            alCancelar = { confirmandoDesemparejar = false },
            destructivo = true,
        )
    }

    explicandoPara?.let { para ->
        DialogoConfirmar(
            titulo = stringResource(R.string.sinc_permiso_titulo),
            texto = stringResource(R.string.sinc_permiso_texto),
            confirmar = stringResource(R.string.sinc_permiso_continuar),
            alConfirmar = {
                explicandoPara = null
                pidiendoPara = para
                pedirPermisos.launch(permisosAPedir(context).toTypedArray())
            },
            cancelar = stringResource(R.string.sinc_cancelar),
            alCancelar = { explicandoPara = null },
        )
    }
}

/** El nombre de la otra persona, para decir «al día con Luis»; «la otra persona» si este móvil aún no sabe de quién es. */
@Composable
private fun nombreDelOtro(app: AppConjunta): String {
    val otra = app.preferencias.yo?.let { yo -> Persona.entries.firstOrNull { it != yo } }
    return otra?.let(app.preferencias::nombre) ?: stringResource(R.string.sinc_tu_pareja)
}

/** Lo que va en el círculo de [persona]. Si este móvil aún no sabe de quién es, el izquierdo es este. */
@Composable
private fun deQuien(app: AppConjunta, persona: Persona): DeQuien {
    val yo = app.preferencias.yo
        ?: return DeQuien(stringResource(if (persona == Persona.P1) R.string.sinc_este_movil_solo else R.string.sinc_el_otro_movil), este = false)
    return DeQuien(app.preferencias.nombre(persona), este = persona == yo)
}

/**
 * Los dos círculos y, debajo, lo que toca en cada momento: en reposo, lo que diga [enReposo]; buscando, cómo va cada
 * camino; el código que hay que comparar, con sus dos respuestas; y cómo ha acabado. Todo en el mismo sitio, para no
 * perderlo de vista. Mientras dura, la pantalla no se apaga: con ella apagada, muchos móviles dejan de buscar por Bluetooth.
 */
@Composable
internal fun EncuentroDeMoviles(
    estado: EstadoNearby,
    modo: Modo,
    juntos: Boolean,
    uno: DeQuien,
    dos: DeQuien,
    enReposo: @Composable () -> Unit,
    alResponder: (Boolean) -> Unit,
    alCancelar: () -> Unit,
    alAceptar: () -> Unit,
    alReintentar: () -> Unit,
    alEmparejar: () -> Unit,
) {
    if (estado !is EstadoNearby.Inactivo && estado !is EstadoNearby.Hecho && estado !is EstadoNearby.Fallo) PantallaEncendida()
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
        ArosEmparejar(cercania(estado, juntos), uno, dos, codigo = (estado as? EstadoNearby.Codigo)?.codigo)
        // Los lectores de pantalla anuncian cada paso en cuanto cambia, sin interrumpir.
        Column(
            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            when (estado) {
                EstadoNearby.Inactivo -> enReposo()
                is EstadoNearby.Buscando -> {
                    Dicho(stringResource(R.string.sinc_buscando), stringResource(if (modo == Modo.EMPAREJAR) R.string.sinc_buscando_emparejar else R.string.sinc_buscando_sincronizar))
                    FilasDeCaminos(estado.caminos, alReintentar)
                    Cancelar(alCancelar)
                }
                EstadoNearby.Conectando -> {
                    Dicho(stringResource(R.string.sinc_conectando), stringResource(R.string.sinc_no_los_separeis))
                    Cancelar(alCancelar)
                }
                is EstadoNearby.Codigo -> {
                    Dicho(stringResource(R.string.sinc_codigo_titulo), null)
                    Respuestas(alResponder)
                }
                EstadoNearby.EsperandoAlOtro -> {
                    Dicho(stringResource(R.string.sinc_esperando_otro), null)
                    Cancelar(alCancelar)
                }
                EstadoNearby.Sincronizando -> {
                    Dicho(stringResource(R.string.sinc_sincronizando), stringResource(R.string.sinc_no_los_separeis))
                    Cancelar(alCancelar)
                }
                is EstadoNearby.Hecho -> {
                    Dicho(
                        stringResource(if (modo == Modo.EMPAREJAR) R.string.sinc_hecho_emparejar else R.string.sinc_hecho_sincronizar),
                        stringResource(R.string.sinc_hecho_detalle, estado.recibidos, estado.enviados),
                    )
                    Boton(onClick = alAceptar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sinc_vale)) }
                }
                is EstadoNearby.Fallo -> {
                    Dicho(stringResource(tituloFallo(estado.motivo)), textoFallo(estado.motivo, modo))
                    if (estado.caminos.isNotEmpty()) FilasDeCaminos(estado.caminos, alReintentar)
                    AlFallar(estado.motivo, modo, alAceptar, alReintentar, alEmparejar)
                }
            }
        }
    }
}

/** La frase de cada momento y, debajo, en gris, lo que haga falta saber. */
@Composable
private fun Dicho(frase: String, nota: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Frase(frase)
        if (nota != null) Nota(nota)
    }
}

@Composable
private fun Nota(texto: String, modifier: Modifier = Modifier) {
    Text(texto, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Emparejados y sin nada en marcha: cómo vais y el botón de hacerlo ya. */
@Composable
private fun EnReposo(otro: String, breve: SincronizacionBreve?, ahora: Long, alSincronizar: () -> Unit) {
    val (frase, nota) = when (breve) {
        is SincronizacionBreve.AlDia -> stringResource(R.string.sinc_frase_al_dia, otro) to stringResource(
            when (breve.via) {
                Via.NEARBY -> R.string.sinc_breve_juntos
                Via.WIFI -> R.string.sinc_breve_casa
            },
            cuandoDicho(breve.cuando, ahora),
        ) + "."
        is SincronizacionBreve.Atrasada ->
            stringResource(R.string.sinc_frase_atrasada, otro, cuandoDicho(breve.desde, ahora)) to stringResource(R.string.sinc_frase_atrasada_nota)
        else -> stringResource(R.string.sinc_frase_nunca, otro) to stringResource(R.string.sinc_frase_nunca_nota)
    }
    Dicho(frase, nota)
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Boton(onClick = alSincronizar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sinc_ahora)) }
        Nota(stringResource(R.string.sinc_ahora_nota))
    }
}

/** Sin emparejar: qué hay que tocar en cada móvil y el botón de este. */
@Composable
private fun PorEmparejar(estrenando: Boolean, alEmparejar: () -> Unit) {
    Dicho(
        stringResource(if (estrenando) R.string.sinc_frase_traer else R.string.sinc_frase_emparejar),
        stringResource(if (estrenando) R.string.sinc_frase_traer_nota else R.string.sinc_frase_emparejar_nota),
    )
    Boton(onClick = alEmparejar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sinc_emparejar)) }
}

@Composable
private fun Cancelar(alCancelar: () -> Unit) {
    BotonContorno(onClick = alCancelar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sinc_cancelar)) }
}

/** Las dos respuestas al código, iguales de grandes; «Coincide» da un toque de confirmación. */
@Composable
private fun Respuestas(alResponder: (Boolean) -> Unit) {
    val haptico = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        BotonContorno(onClick = { alResponder(false) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.sinc_no_coincide)) }
        Boton(
            onClick = {
                haptico.performHapticFeedback(HapticFeedbackType.Confirm)
                alResponder(true)
            },
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.sinc_coincide)) }
    }
}

/** Qué se puede hacer tras un fallo: volver a probar, emparejar el móvil nuevo si puede ser eso, o dejarlo. */
@Composable
private fun AlFallar(motivo: MotivoFallo, modo: Modo, alAceptar: () -> Unit, alReintentar: () -> Unit, alEmparejar: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        // Con dos versiones distintas, probar otra vez no cambia nada: hay que instalar la nueva.
        if (motivo == MotivoFallo.VERSION) {
            Boton(onClick = alAceptar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sinc_vale)) }
            return@Column
        }
        Boton(onClick = alReintentar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sinc_volver_a_probar)) }
        if (puedeSerUnMovilNuevo(motivo, modo)) {
            BotonContorno(onClick = alEmparejar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sinc_volver_a_emparejar)) }
            Nota(stringResource(R.string.sinc_fallo_movil_nuevo))
        }
        BotonTexto(onClick = alAceptar, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.sinc_dejarlo)) }
    }
}

/**
 * Cómo va cada camino, uno por fila: buscando, o qué le falta; la fila se toca para abrir el ajuste que lo arregla. Al volver del
 * ajuste se prueba otra vez sola ([alReintentar]).
 */
@Composable
private fun FilasDeCaminos(caminos: Map<Via, Camino>, alReintentar: () -> Unit) {
    val context = LocalContext.current
    // Se ha ido a arreglar algo a los ajustes de Android: al volver, se prueba otra vez.
    var arreglando by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (arreglando) {
            arreglando = false
            alReintentar()
        }
    }
    val activarBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) alReintentar()
    }
    fun arreglar(arreglo: Arreglo) {
        if (arreglo == Arreglo.ACTIVAR_BLUETOOTH) {
            try {
                activarBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                return
            } catch (e: RuntimeException) {
                // Sin el aviso de Android (o sin permiso para pedirlo), a los ajustes del Bluetooth.
            }
        }
        arreglando = true
        abrir(context, arreglo)
    }
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        for ((via, nombre) in listOf(Via.NEARBY to R.string.sinc_por_bluetooth, Via.WIFI to R.string.sinc_por_wifi)) {
            val camino = caminos[via] ?: continue
            val arreglo = arreglo(camino)
            Dato(
                stringResource(nombre),
                null,
                accion = arreglo?.let { stringResource(it.texto) },
                alTocar = arreglo?.let { { arreglar(it) } },
                extra = {
                    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        if (camino.motivo == null) CircularProgressIndicator(Modifier.padding(top = 2.dp).size(16.dp).align(Alignment.Top), strokeWidth = 2.dp)
                        Text(textoCamino(via, camino), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    }
                    // Lo que se puede hacer y, con el código exacto de Nearby, qué ha fallado si hay que preguntar.
                    val debajo = listOfNotNull(arreglo?.let { stringResource(it.texto) }, camino.codigo?.let { stringResource(R.string.sinc_camino_codigo, it) })
                    if (debajo.isNotEmpty()) Text(debajo.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
            )
        }
    }
}

/** Mantiene la pantalla encendida mientras está en la composición. */
@Composable
private fun PantallaEncendida() {
    val vista = LocalView.current
    DisposableEffect(vista) {
        vista.keepScreenOn = true
        onDispose { vista.keepScreenOn = false }
    }
}

/** Cuándo fue la última vez por un camino y cuándo se usa. */
@Composable
private fun UltimaVez(camino: Int, cuando: Long, ahora: Long, detalle: Int) {
    Dato(
        stringResource(camino),
        if (cuando > 0) cuandoDicho(cuando, ahora).replaceFirstChar { it.uppercase() } else stringResource(R.string.sinc_aun_no),
        detalle = stringResource(detalle),
    )
}

/**
 * Desempareja este móvil y cancela sus tareas de sincronización. Bloquea: desde un hilo de fondo. Devuelve false si no
 * se pudo (casi siempre, una sincronización en marcha que no terminó a tiempo); entonces no ha cambiado nada.
 */
private fun desemparejar(app: AppConjunta): Boolean = try {
    ProgramacionSincronizacion.desemparejar(app)
    true
} catch (e: Exception) {
    false
}
