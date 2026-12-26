package es.carteraconjunta.app.ui

import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.AlVolverALaPantalla
import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.BuildInfo
import es.carteraconjunta.app.R
import es.carteraconjunta.app.avisos.Notificador
import es.carteraconjunta.app.avisos.PantallaAvisos
import es.carteraconjunta.app.avisos.PantallaCopias
import es.carteraconjunta.app.bancos.FormatoCuentas
import es.carteraconjunta.app.bancos.PantallaCuentasInterior
import es.carteraconjunta.app.bancos.bancos
import es.carteraconjunta.app.datos.ModoTema
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.presupuestos.PantallaPresupuestos
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.sincronizacion.PantallaSincronizacion
import es.carteraconjunta.app.sincronizacion.emparejado
import es.carteraconjunta.app.sincronizacion.falloEnPalabras
import es.carteraconjunta.app.sincronizacion.sincronizador
import es.carteraconjunta.app.sincronizacion.SincronizacionBreve
import es.carteraconjunta.app.sincronizacion.cuandoDicho
import es.carteraconjunta.app.sincronizacion.recordarSincronizacionBreve
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import es.carteraconjunta.app.ui.componentes.ConInterior
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.GrupoMenu
import es.carteraconjunta.app.ui.componentes.Hace
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.app.ui.componentes.textoHace
import es.carteraconjunta.app.ui.inicio.Paso
import es.carteraconjunta.app.ui.inicio.TarjetaPrimerosPasos
import es.carteraconjunta.app.ui.inicio.recordarPrimerosPasos
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.seguridad.EstadoClave
import es.carteraconjunta.core.seguridad.Secretos
import es.carteraconjunta.core.seguridad.SecretosIlegibles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Las pantallas a las que lleva el menú de Ajustes. */
enum class SeccionAjustes {
    NOMBRES,
    CUENTAS,
    PRESUPUESTOS,
    SINCRONIZAR,
    COPIAS,
    CLAVES,
    PRECIOS,
    APARIENCIA,
    AVISOS,
    PRIMEROS_PASOS,
    NOTIFICACIONES,
    ESTADO,
}

/** Pestaña Ajustes que lleva ella sola la cuenta de en qué pantalla está. */
@Composable
fun PantallaAjustes(app: AppConjunta, modifier: Modifier = Modifier) {
    var seccion by rememberSaveable { mutableStateOf<SeccionAjustes?>(null) }
    PantallaAjustes(app, seccion, { seccion = it }, modifier)
}

/**
 * Pestaña Ajustes: un menú de filas agrupadas, cada una con su estado, y la pantalla interior a la que lleva cada una.
 * [seccion] es la pantalla abierta (null, el menú) y [alIrA] la cambia: así quien monta la pestaña puede abrirla
 * directamente en una pantalla (los primeros pasos de Inicio). [alAbrirCartera] lleva a la pestaña Cartera.
 *
 * Lo de dentro de sincronizar, avisos, copias, presupuestos y cuentas es de sus módulos: aquí solo se llega a ello.
 * [secretos] es el almacén de claves que enseñan y cambian el menú y las pantallas de claves: el de la app, salvo en
 * una prueba.
 */
@Composable
fun PantallaAjustes(
    app: AppConjunta,
    seccion: SeccionAjustes?,
    alIrA: (SeccionAjustes?) -> Unit,
    modifier: Modifier = Modifier,
    alAbrirCartera: (() -> Unit)? = null,
    secretos: Secretos = app.secretos,
) {
    val context = LocalContext.current

    // Nada de capturas de pantalla ni miniaturas en la lista de apps recientes mientras se está en Ajustes, donde se
    // importan y se ven las claves.
    DisposableEffect(Unit) {
        val ventana = (context as Activity).window
        ventana.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // En Android 11 y 12 la ventana va protegida siempre (ver MainActivity): ahí no se quita al salir.
        onDispose { if (Build.VERSION.SDK_INT >= 33) ventana.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    val ajustes = stringResource(R.string.ajustes)
    val alMenu = { alIrA(null) }
    // Desde los primeros pasos, cada uno lleva a donde se hace: aquí mismo o en la pestaña Cartera.
    val abrirPaso: (Paso) -> Unit = { paso ->
        when (paso) {
            Paso.CLAVE -> alIrA(SeccionAjustes.CLAVES)
            Paso.BANCO -> alIrA(SeccionAjustes.CUENTAS)
            Paso.CARTERA -> alAbrirCartera?.invoke()
            Paso.EMPAREJAR -> alIrA(SeccionAjustes.SINCRONIZAR)
            Paso.AVISOS -> alIrA(SeccionAjustes.AVISOS)
        }
    }
    // Cada sección entra desde la derecha y vuelve al menú como las demás pantallas interiores de la app.
    ConInterior(seccion, modifier, principal = { MenuAjustes(app, secretos, alIrA, Modifier) }) { abierta ->
        when (abierta) {
            SeccionAjustes.NOMBRES -> PantallaNombres(app, ajustes, alMenu)
            SeccionAjustes.CUENTAS -> PantallaCuentasInterior(app, ajustes, alVolver = alMenu)
            SeccionAjustes.PRESUPUESTOS -> PantallaPresupuestos(app, ajustes, alVolver = alMenu)
            // Lo de dentro de estas tres es de sus módulos; el título, y la frase que dice qué son, van aquí como en las demás.
            SeccionAjustes.SINCRONIZAR -> PantallaInterior(ajustes, alMenu, titulo = stringResource(R.string.ajustes_sincronizar)) {
                PantallaSincronizacion(app)
            }
            SeccionAjustes.COPIAS -> PantallaInterior(
                ajustes,
                alMenu,
                titulo = stringResource(R.string.ajustes_copias),
                descripcion = stringResource(R.string.copias_explicacion),
            ) { PantallaCopias(app) }
            SeccionAjustes.AVISOS -> PantallaInterior(
                ajustes,
                alMenu,
                titulo = stringResource(R.string.ajustes_avisos),
                descripcion = stringResource(R.string.avisos_explicacion),
            ) { PantallaAvisos(app) }
            SeccionAjustes.CLAVES -> PantallaClaves(app, secretos, ajustes, alMenu)
            SeccionAjustes.PRECIOS -> PantallaPrecios(secretos, ajustes, alMenu)
            SeccionAjustes.APARIENCIA -> PantallaApariencia(app, ajustes, alMenu)
            SeccionAjustes.PRIMEROS_PASOS -> PantallaPrimerosPasos(app, ajustes, alMenu, abrirPaso)
            SeccionAjustes.NOTIFICACIONES -> es.carteraconjunta.app.notificaciones.PantallaNotificaciones(app, ajustes, alMenu)
            SeccionAjustes.ESTADO -> PantallaInterior(
                ajustes,
                alMenu,
                titulo = stringResource(R.string.estado_titulo),
                descripcion = stringResource(R.string.estado_descripcion),
            ) { es.carteraconjunta.app.avisos.PantallaEstadoMovil(app) }
        }
    }
}

/**
 * El menú. Arriba, la tarjeta de los dos (sus nombres y de quién es este móvil) y, mientras quede alguno, los primeros
 * pasos: lo que falta se ve antes que nada. Debajo, cuatro grupos de lo más usado a lo que se toca una vez: vuestro
 * dinero (cuentas y presupuestos), los datos (sincronizar y copias), las conexiones (claves y notificaciones) y este
 * móvil (avisos y apariencia). Cada fila dice cómo está eso ahora; lo que pide atención va en ámbar y con su icono.
 */
@Composable
private fun MenuAjustes(app: AppConjunta, secretos: Secretos, alIrA: (SeccionAjustes?) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val preferencias = app.preferencias
    // Al volver a la app se vuelve a mirar lo que pudo cambiar fuera: los avisos, en los ajustes del móvil.
    var vueltas by remember { mutableIntStateOf(0) }
    AlVolverALaPantalla {
        vueltas++
    }
    // Leer las claves descifra el almacén, y saber si está emparejado también lo lee: fuera del hilo de la pantalla.
    // Mientras se leen (null), sus filas no dicen nada todavía.
    val leidas by produceState<ClavesLeidas?>(null, vueltas) {
        value = withContext(Dispatchers.IO) { ClavesLeidas(ClavesGuardadas.leer(secretos)) }
    }
    val claves = leidas?.claves
    val cuentas by app.bancos.repo.cuentas.collectAsStateWithLifecycle(null)
    val presupuestos by app.presupuestos.presupuestos.collectAsStateWithLifecycle(null)
    val emparejamientos by app.sincronizador.emparejamientos.collectAsStateWithLifecycle()
    val emparejadoLeido by produceState<Boolean?>(null, emparejamientos, vueltas) {
        value = withContext(Dispatchers.IO) { app.emparejado() }
    }
    val emparejado = emparejadoLeido == true
    val ultimaSincronizacion by app.sincronizador.ultima.collectAsStateWithLifecycle()
    val breve = recordarSincronizacionBreve(app)
    val conAvisos = remember(vueltas) { Notificador(app).puedeAvisar() }
    val ultimaExportacion = remember(vueltas) { preferencias.ultimaExportacion }
    val tema by preferencias.tema.collectAsStateWithLifecycle()
    val importesOcultos by preferencias.importesOcultos.collectAsStateWithLifecycle()
    val pasos by recordarPrimerosPasos(app)
    // Lo que Android deja hacer a la app y cómo van sus tareas: su fila y la de las notificaciones de Trade Republic.
    val estadoMovil = es.carteraconjunta.app.avisos.recordarEstadoMovil(app, ultimaSincronizacion)
    val ahora by horaDeAhora()
    val yo = preferencias.yo
    val nombre = preferencias::nombre

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.s, bottom = Espacio.xxl),
        verticalArrangement = Arrangement.spacedBy(Espacio.xl),
    ) {
        if (leidas != null && claves == null) AvisoClavesIlegibles(alBorrar = { secretos.borrarTodo(); vueltas++ })

        GrupoConTitulo(stringResource(R.string.ajustes_grupo_vosotros)) {
            TarjetaPareja(nombre(Persona.P1), nombre(Persona.P2), yo?.let(nombre)) { alIrA(SeccionAjustes.NOMBRES) }
        }

        // Mientras quede algún paso, se llega a ellos aquí arriba aunque se cerrase su tarjeta de Inicio.
        pasos?.takeIf { !it.completos }?.let { p ->
            val siguiente = Paso.entries.firstOrNull { !p.hecho(it) }
            GrupoMenu(
                stringResource(R.string.ajustes_grupo_empezar),
                listOf(
                    EntradaMenu(
                        stringResource(R.string.pasos_titulo),
                        if (siguiente == null) {
                            stringResource(R.string.pasos_progreso, p.hechos.size, p.total)
                        } else {
                            stringResource(R.string.ajustes_pasos_siguiente, p.hechos.size, p.total, stringResource(tituloPaso(siguiente)))
                        },
                        R.drawable.ic_pasos,
                    ) { alIrA(SeccionAjustes.PRIMEROS_PASOS) },
                ),
            )
        }

        GrupoMenu(
            stringResource(R.string.ajustes_grupo_dinero),
            listOf(
                estadoCuentas(cuentas, ahora).let { (estado, atencion) ->
                    EntradaMenu(stringResource(R.string.cuentas), estado, R.drawable.ic_cuentas, atencion) { alIrA(SeccionAjustes.CUENTAS) }
                },
                EntradaMenu(
                    stringResource(R.string.presupuestos_titulo),
                    presupuestos?.let { lista ->
                        // Un límite es de una vista y una categoría: sus cambios de importe de otros meses no cuentan aparte.
                        val limites = lista.distinctBy { it.vista to it.categoria }.size
                        if (limites == 0) {
                            stringResource(R.string.ajustes_presupuestos_ninguno)
                        } else {
                            pluralStringResource(R.plurals.ajustes_presupuestos_limites, limites, limites)
                        }
                    } ?: SIN_SABER,
                    R.drawable.ic_calendario,
                ) { alIrA(SeccionAjustes.PRESUPUESTOS) },
            ),
        )

        GrupoMenu(
            stringResource(R.string.ajustes_grupo_datos),
            listOf(
                run {
                    val otra = yo?.otra
                    val falloLaUltima = emparejado && ultimaSincronizacion?.ok == false
                    val atrasada = emparejado && breve is SincronizacionBreve.Atrasada
                    val estado = when {
                        emparejadoLeido == null -> SIN_SABER
                        !emparejado -> stringResource(R.string.ajustes_sinc_sin_emparejar)
                        otra == null -> stringResource(R.string.ajustes_sinc_emparejado_otro)
                        // El motivo en palabras (otra versión, la hora, la conexión); si no lo hay, solo que falló.
                        falloLaUltima -> falloEnPalabras(ultimaSincronizacion) ?: stringResource(R.string.ajustes_sinc_emparejado_fallo, nombre(otra))
                        breve is SincronizacionBreve.AlDia -> stringResource(R.string.ajustes_sinc_ultima, nombre(otra), cuandoDicho(breve.cuando, ahora))
                        breve is SincronizacionBreve.Atrasada -> stringResource(R.string.ajustes_sinc_atrasada, nombre(otra), cuandoDicho(breve.desde, ahora))
                        else -> stringResource(R.string.ajustes_sinc_emparejado, nombre(otra))
                    }
                    EntradaMenu(stringResource(R.string.ajustes_sincronizar), estado, R.drawable.ic_sincronizar, falloLaUltima || atrasada) {
                        alIrA(SeccionAjustes.SINCRONIZAR)
                    }
                },
                EntradaMenu(
                    stringResource(R.string.ajustes_copias),
                    if (ultimaExportacion > 0) {
                        stringResource(R.string.ajustes_copias_ultima, textoHace(Hace.entre(ultimaExportacion, ahora)))
                    } else {
                        stringResource(R.string.ajustes_copias_sin_saber)
                    },
                    R.drawable.ic_archivo,
                ) { alIrA(SeccionAjustes.COPIAS) },
            ),
        )

        GrupoMenu(
            stringResource(R.string.ajustes_grupo_conexiones),
            listOf(
                run {
                    val conClave = claves?.bancos?.filterValues { it.presente }?.keys?.map(nombre).orEmpty()
                    val estado = when {
                        leidas == null -> SIN_SABER
                        claves == null -> stringResource(R.string.ajustes_claves_ilegibles)
                        conClave.isEmpty() -> stringResource(R.string.ajustes_claves_ninguna)
                        conClave.size == 1 -> stringResource(R.string.ajustes_claves_una, conClave[0])
                        else -> stringResource(R.string.ajustes_claves_dos, conClave[0], conClave[1])
                    }
                    EntradaMenu(stringResource(R.string.ajustes_bancos), estado, R.drawable.ic_llave, atencion = leidas != null && conClave.isEmpty()) {
                        alIrA(SeccionAjustes.CLAVES)
                    }
                },
                EntradaMenu(
                    stringResource(R.string.ajustes_precios),
                    when {
                        leidas == null -> SIN_SABER
                        claves == null -> stringResource(R.string.ajustes_claves_ilegibles)
                        claves.eodhd.presente -> stringResource(R.string.ajustes_precios_con_clave)
                        else -> stringResource(R.string.ajustes_precios_sin_clave)
                    },
                    R.drawable.ic_grafico,
                    // Sin la clave no llegan los precios de cierre: la cartera se queda sin valorar.
                    atencion = leidas != null && claves?.eodhd?.presente != true,
                ) { alIrA(SeccionAjustes.PRECIOS) },
                run {
                    // Si Android las ha dejado de pasar, eso es lo que se dice, en ámbar; si no, cómo están.
                    val parado = es.carteraconjunta.app.avisos.estadoLectorEnAjustes(estadoMovil)
                    EntradaMenu(
                        stringResource(R.string.notificaciones_titulo),
                        parado ?: es.carteraconjunta.app.notificaciones.estadoEnAjustes(app),
                        R.drawable.ic_bancos_tarjeta,
                        atencion = parado != null,
                    ) { alIrA(SeccionAjustes.NOTIFICACIONES) }
                },
            ),
        )

        GrupoMenu(
            stringResource(R.string.ajustes_grupo_app),
            listOf(
                EntradaMenu(
                    stringResource(R.string.ajustes_avisos),
                    stringResource(if (conAvisos) R.string.ajustes_avisos_activados else R.string.ajustes_avisos_desactivados),
                    R.drawable.ic_avisos,
                ) { alIrA(SeccionAjustes.AVISOS) },
                es.carteraconjunta.app.avisos.resumenEstadoMovil(estadoMovil).let { (estado, atencion) ->
                    EntradaMenu(stringResource(R.string.estado_titulo), estado, R.drawable.ic_cat_telefono, atencion) {
                        alIrA(SeccionAjustes.ESTADO)
                    }
                },
                run {
                    val suTema = stringResource(nombreDeTema(tema))
                    EntradaMenu(
                        stringResource(R.string.ajustes_apariencia),
                        if (importesOcultos) stringResource(R.string.ajustes_apariencia_ocultos, suTema) else suTema,
                        R.drawable.ic_apariencia,
                    ) { alIrA(SeccionAjustes.APARIENCIA) }
                },
            ),
        )

        // Solo si la app se cerró por un error: el informe, para copiarlo o borrarlo.
        es.carteraconjunta.app.cierres.FilaUltimoCierre()
        // Y si algo que hacía por detrás falló sin cerrarla.
        es.carteraconjunta.app.cierres.FilaUltimoFallo()

        // El pie: el icono de la app, lo que la app promete y su versión, para cuando haya que decir cuál se tiene.
        Column(
            Modifier.fillMaxWidth().padding(top = Espacio.s).semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Espacio.s),
        ) {
            LogoConjunta(32.dp)
            Text(
                stringResource(R.string.ajustes_pie),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Espacio.xl),
            )
            Text(
                stringResource(R.string.ajustes_version, BuildInfo.versionName(context)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * La tarjeta de arriba del menú: las iniciales de los dos, una junto a otra y del color que distingue a cada uno en los
 * gráficos, sus nombres y de quién es este móvil. Lleva a cambiar los nombres.
 */
@Composable
private fun TarjetaPareja(uno: String, otro: String, esteMovil: String?, alTocar: () -> Unit) {
    // El relleno de las filas de menú de debajo: iniciales y flecha caen en la misma vertical que sus iconos y flechas.
    // Para los lectores de pantalla, delante de los nombres, a qué lleva: «Nombres, Ana y Luis…».
    val queEs = stringResource(R.string.ajustes_nombres)
    Tarjeta(Modifier.semantics { contentDescription = queEs }, alTocar = alTocar, relleno = Espacio.l) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
            Row(horizontalArrangement = Arrangement.spacedBy(-SOLAPE_INICIALES)) {
                Inicial(uno, Conjunta.colores.serie(0), TAMANO_INICIAL)
                Inicial(otro, Conjunta.colores.serie(1), TAMANO_INICIAL, conBorde = true)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.ajustes_pareja_nombres, uno, otro),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (esteMovil != null) {
                    Text(
                        stringResource(R.string.ajustes_este_movil, esteMovil),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Un grupo del menú que no es una lista de filas: su nombre encima, como en [GrupoMenu], y debajo lo suyo. */
@Composable
private fun GrupoConTitulo(titulo: String, contenido: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Text(
            titulo,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // En el margen, como los de `GrupoMenu`.
            modifier = Modifier.semantics { heading() },
        )
        contenido()
    }
}

private val TAMANO_INICIAL = 44.dp
private val SOLAPE_INICIALES = 10.dp

/** El nombre corto de cada primer paso, para decir en el menú cuál toca ahora. */
@StringRes
private fun tituloPaso(paso: Paso): Int = when (paso) {
    Paso.CLAVE -> R.string.pasos_clave
    Paso.BANCO -> R.string.pasos_banco
    Paso.CARTERA -> R.string.pasos_cartera
    Paso.EMPAREJAR -> R.string.pasos_emparejar
    Paso.AVISOS -> R.string.pasos_avisos
}

/** Lo que ocupa el sitio del estado de una fila mientras se lee, para que la fila no cambie de alto al llegar. */
private const val SIN_SABER = " "

/** El estado de la fila de cuentas y si pide atención: cuántas hay conectadas y cuántas piden renovar su permiso. */
@Composable
private fun estadoCuentas(cuentas: List<CuentaE>?, ahora: Long): Pair<String, Boolean> {
    if (cuentas == null) return SIN_SABER to false
    if (cuentas.isEmpty()) return stringResource(R.string.ajustes_cuentas_ninguna) to false
    val conectadas = pluralStringResource(R.plurals.ajustes_cuentas_conectadas, cuentas.size, cuentas.size)
    val porRenovar = cuentasPorRenovar(cuentas, ahora)
    if (porRenovar == 0) return conectadas to false
    val renovar = pluralStringResource(R.plurals.ajustes_cuentas_por_renovar, porRenovar, porRenovar)
    return stringResource(R.string.ajustes_dos_estados, conectadas, renovar) to true
}

/**
 * Cuántas cuentas piden que se renueve su permiso: caducadas, con error o a [FormatoCuentas.DIAS_AVISO] días o menos de
 * caducar. Es la misma regla con la que la tarjeta de cada cuenta enseña «Reconectar».
 */
internal fun cuentasPorRenovar(cuentas: List<CuentaE>, ahora: Long): Int = cuentas.count { c ->
    c.status == EstadoCuenta.CADUCADA.id || c.status == EstadoCuenta.ERROR.id ||
        c.consentUntil?.let { FormatoCuentas.diasRestantes(it, ahora) <= FormatoCuentas.DIAS_AVISO } == true
}

@StringRes
internal fun nombreDeTema(tema: ModoTema): Int = when (tema) {
    ModoTema.SISTEMA -> R.string.ajustes_tema_sistema
    ModoTema.CLARO -> R.string.ajustes_tema_claro
    ModoTema.OSCURO -> R.string.ajustes_tema_oscuro
}

/** Lo leído del almacén de claves: [claves] es null si ya no se puede descifrar ([ClavesGuardadas.leer]). */
private class ClavesLeidas(val claves: ClavesGuardadas?)

/** Qué claves hay guardadas en este móvil: nunca la clave, solo si está y desde cuándo. */
internal class ClavesGuardadas(val bancos: Map<Persona, EstadoClave>, val eodhd: EstadoClave) {
    companion object {
        /** null si el almacén cifrado ya no se puede descifrar en este móvil. */
        fun leer(secretos: Secretos): ClavesGuardadas? = try {
            ClavesGuardadas(Persona.entries.associateWith(secretos::estadoClaveBanco), secretos.estadoEodhd())
        } catch (e: SecretosIlegibles) {
            null
        }
    }
}

/** Las claves guardadas ya no se pueden descifrar: solo queda borrarlas y volver a importarlas. */
@Composable
internal fun AvisoClavesIlegibles(alBorrar: () -> Unit) {
    var confirmando by remember { mutableStateOf(false) }
    if (confirmando) {
        DialogoConfirmar(
            titulo = stringResource(R.string.ajustes_ilegibles_confirmar_titulo),
            texto = stringResource(R.string.ajustes_ilegibles_confirmar_texto),
            confirmar = stringResource(R.string.borrar),
            alConfirmar = { confirmando = false; alBorrar() },
            cancelar = stringResource(R.string.cancelar),
            alCancelar = { confirmando = false },
            destructivo = true,
        )
    }
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(R.drawable.ic_error_circulo, Conjunta.colores.negativo)
            Text(
                stringResource(R.string.ajustes_ilegibles_titulo),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        }
        Text(
            stringResource(R.string.ajustes_ilegibles_texto),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { confirmando = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Conjunta.colores.negativo, contentColor = MaterialTheme.colorScheme.surface),
        ) { Text(stringResource(R.string.ajustes_ilegibles_borrar)) }
    }
}

/** Los primeros pasos, a los que se llega desde Ajustes mientras quede alguno. */
@Composable
private fun PantallaPrimerosPasos(app: AppConjunta, volverA: String, alVolver: () -> Unit, alAbrir: (Paso) -> Unit) {
    val pasos by recordarPrimerosPasos(app)
    PantallaInterior(volverA, alVolver) {
        pasos?.let { TarjetaPrimerosPasos(it, alAbrir) }
    }
}
