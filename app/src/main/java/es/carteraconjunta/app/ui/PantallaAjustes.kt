package es.carteraconjunta.app.ui

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import es.carteraconjunta.app.sincronizacion.PantallaSincronizacion
import es.carteraconjunta.app.sincronizacion.SincronizacionBreve
import es.carteraconjunta.app.sincronizacion.cuandoDicho
import es.carteraconjunta.app.sincronizacion.emparejado
import es.carteraconjunta.app.sincronizacion.falloEnPalabras
import es.carteraconjunta.app.sincronizacion.recordarSincronizacionBreve
import es.carteraconjunta.app.sincronizacion.sincronizador
import es.carteraconjunta.app.ui.componentes.AlVolverALaPantalla
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BandaPendiente
import es.carteraconjunta.app.ui.componentes.BloqueDeColor
import es.carteraconjunta.app.ui.componentes.ConInterior
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.GrupoMenu
import es.carteraconjunta.app.ui.componentes.Hace
import es.carteraconjunta.app.ui.componentes.PantallaInterior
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
    SINCRONIZAR,
    COPIAS,
    CLAVES,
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
 * directamente en una pantalla (los primeros pasos de Inicio, un aviso); [volverA] es entonces el nombre de lo que hay detrás
 * de su flecha, si no es el menú. [alAbrirCartera] lleva a la pestaña Cartera.
 *
 * Lo de dentro de sincronizar, avisos, copias y cuentas es de sus módulos: aquí solo se llega a ello.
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
    volverA: String = stringResource(R.string.ajustes),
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

    val atras = { alIrA(null) }
    // Por dónde iba el menú, recordado fuera de él: al volver de una pantalla de abajo no se empieza otra vez por arriba.
    val desplazamiento = rememberScrollState()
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
    ConInterior(
        seccion,
        modifier,
        // De un paso se vuelve a los primeros pasos: es la única pantalla de aquí que abre otra.
        haciaDentro = { desde, hasta -> hasta != null && (desde == null || hasta != SeccionAjustes.PRIMEROS_PASOS) },
        principal = { MenuAjustes(app, secretos, alIrA, desplazamiento) },
    ) { abierta ->
        when (abierta) {
            SeccionAjustes.NOMBRES -> PantallaNombres(app, volverA, atras)
            SeccionAjustes.CUENTAS -> PantallaCuentasInterior(app, volverA, alVolver = atras)
            // Lo de dentro de estas es de sus módulos; el título va aquí como en las demás.
            SeccionAjustes.SINCRONIZAR -> PantallaInterior(volverA, atras, titulo = stringResource(R.string.ajustes_sincronizar)) {
                PantallaSincronizacion(app)
            }
            SeccionAjustes.COPIAS -> PantallaInterior(
                volverA,
                atras,
                titulo = stringResource(R.string.ajustes_copias),
            ) { PantallaCopias(app) }
            SeccionAjustes.AVISOS -> PantallaInterior(
                volverA,
                atras,
                titulo = stringResource(R.string.ajustes_avisos),
            ) { PantallaAvisos(app) }
            SeccionAjustes.CLAVES -> PantallaClaves(app, secretos, volverA, atras)
            SeccionAjustes.APARIENCIA -> PantallaApariencia(app, volverA, atras)
            SeccionAjustes.PRIMEROS_PASOS -> PantallaPrimerosPasos(app, volverA, atras, abrirPaso)
            SeccionAjustes.NOTIFICACIONES -> es.carteraconjunta.app.notificaciones.PantallaNotificaciones(app, volverA, atras)
            SeccionAjustes.ESTADO -> PantallaInterior(
                volverA,
                atras,
                titulo = stringResource(R.string.estado_titulo),
            ) { es.carteraconjunta.app.avisos.PantallaEstadoMovil(app) }
        }
    }
}

/**
 * El menú. Abre con una frase: todo en orden, o cuántas cosas hay que mirar, que van marcadas en su fila. Si queda algún
 * primer paso, se llega a él ahí mismo. Debajo, tres grupos: vosotros (los nombres, el otro móvil y las copias), de dónde
 * sale lo que se ve (cuentas, claves y notificaciones) y este móvil. Cada fila dice cómo está eso ahora.
 */
@Composable
private fun MenuAjustes(app: AppConjunta, secretos: Secretos, alIrA: (SeccionAjustes?) -> Unit, desplazamiento: ScrollState) {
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

    val c = Conjunta.colores
    val vosotros = listOf(
        EntradaMenu(
            stringResource(R.string.ajustes_nombres),
            listOfNotNull(
                stringResource(R.string.ajustes_pareja_nombres, nombre(Persona.P1), nombre(Persona.P2)),
                yo?.let { stringResource(R.string.ajustes_este_movil, nombre(it)) },
            ).joinToString(" · "),
            icono = R.drawable.ic_conjunta,
            bloque = c.uno,
        ) { alIrA(SeccionAjustes.NOMBRES) },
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
            EntradaMenu(stringResource(R.string.ajustes_sincronizar), estado, falloLaUltima || atrasada, R.drawable.ic_sincronizar, c.total) {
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
            icono = R.drawable.ic_archivo,
            bloque = c.dos,
        ) { alIrA(SeccionAjustes.COPIAS) },
    )
    val deDonde = listOf(
        estadoCuentas(cuentas, ahora).let { (estado, atencion) ->
            EntradaMenu(stringResource(R.string.cuentas), estado, atencion, R.drawable.ic_cuentas, c.conjunta) { alIrA(SeccionAjustes.CUENTAS) }
        },
        estadoClaves(leidas, nombre).let { (estado, atencion) ->
            EntradaMenu(stringResource(R.string.ajustes_claves), estado, atencion, R.drawable.ic_llave, c.dos) { alIrA(SeccionAjustes.CLAVES) }
        },
        run {
            // Si Android las ha dejado de pasar, eso es lo que se dice; si no, cómo están.
            val parado = es.carteraconjunta.app.avisos.estadoLectorEnAjustes(estadoMovil)
            EntradaMenu(
                stringResource(R.string.notificaciones_titulo),
                parado ?: es.carteraconjunta.app.notificaciones.estadoEnAjustes(app),
                atencion = parado != null,
                icono = R.drawable.ic_cat_telefono,
                bloque = c.menta,
            ) { alIrA(SeccionAjustes.NOTIFICACIONES) }
        },
    )
    val esteMovil = listOf(
        EntradaMenu(
            stringResource(R.string.ajustes_avisos),
            stringResource(if (conAvisos) R.string.ajustes_avisos_activados else R.string.ajustes_avisos_desactivados),
            icono = R.drawable.ic_avisos,
            bloque = c.serie(4),
        ) { alIrA(SeccionAjustes.AVISOS) },
        run {
            val suTema = stringResource(nombreDeTema(tema))
            EntradaMenu(
                stringResource(R.string.ajustes_apariencia),
                if (importesOcultos) stringResource(R.string.ajustes_apariencia_ocultos, suTema) else suTema,
                icono = R.drawable.ic_importes_visibles,
                bloque = c.total,
            ) { alIrA(SeccionAjustes.APARIENCIA) }
        },
        es.carteraconjunta.app.avisos.resumenEstadoMovil(estadoMovil).let { (estado, atencion) ->
            EntradaMenu(stringResource(R.string.estado_titulo), estado, atencion, R.drawable.ic_check_circulo, c.serie(6)) {
                alIrA(SeccionAjustes.ESTADO)
            }
        },
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(desplazamiento)
            .padding(horizontal = Espacio.margen)
            // La misma altura que en una pantalla interior: al entrar y salir la frase no salta.
            .padding(top = Espacio.xs, bottom = Espacio.xxl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
    ) {
        val porMirar = (vosotros + deDonde + esteMovil).count { it.atencion }
        val sabido = leidas != null && emparejadoLeido != null && cuentas != null
        BloqueDeColor(if (sabido && porMirar > 0) c.serie(4) else c.menta) {
            Frase(
                when {
                    !sabido -> SIN_SABER
                    porMirar == 0 -> stringResource(R.string.ajustes_todo_bien)
                    else -> pluralStringResource(R.plurals.ajustes_por_mirar, porMirar, porMirar)
                },
            )
        }

        if (leidas != null && claves == null) AvisoClavesIlegibles(alBorrar = { secretos.borrarTodo(); vueltas++ })

        // Mientras quede algún paso, se llega a ellos aquí arriba aunque se cerrase su tarjeta de Inicio.
        pasos?.takeIf { !it.completos }?.let { p ->
            val siguiente = Paso.entries.firstOrNull { !p.hecho(it) }
            BandaPendiente(
                stringResource(R.string.ajustes_pasos_progreso, p.hechos.size, p.total),
                siguiente?.let { stringResource(tituloPaso(it)) },
            ) { alIrA(SeccionAjustes.PRIMEROS_PASOS) }
        }

        GrupoMenu(stringResource(R.string.ajustes_grupo_vosotros), vosotros)
        GrupoMenu(stringResource(R.string.ajustes_grupo_de_donde), deDonde)
        GrupoMenu(stringResource(R.string.ajustes_grupo_app), esteMovil)

        // Solo si la app se cerró por un error: el informe, para copiarlo o borrarlo.
        es.carteraconjunta.app.cierres.FilaUltimoCierre()
        // Y si algo que hacía por detrás falló sin cerrarla.
        es.carteraconjunta.app.cierres.FilaUltimoFallo()

        // El pie: lo que la app promete y su versión, para cuando haya que decir cuál se tiene.
        Text(
            stringResource(R.string.ajustes_pie) + "\n" + stringResource(R.string.ajustes_version, BuildInfo.versionName(context)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** El estado de la fila de claves y si pide atención: lo que falta (la de los bancos, la de los precios) o de quién son. */
@Composable
private fun estadoClaves(leidas: ClavesLeidas?, nombre: (Persona) -> String): Pair<String, Boolean> {
    if (leidas == null) return SIN_SABER to false
    val claves = leidas.claves ?: return stringResource(R.string.ajustes_claves_ilegibles) to true
    val de = claves.bancos.filterValues { it.presente }.keys.map(nombre)
    if (de.isEmpty() && !claves.eodhd.presente) return stringResource(R.string.ajustes_claves_faltan) to true
    val bancos = when (de.size) {
        0 -> stringResource(R.string.ajustes_claves_ninguna)
        1 -> stringResource(R.string.ajustes_claves_una, de[0])
        else -> stringResource(R.string.ajustes_claves_dos, de[0], de[1])
    }
    // Sin la de EODHD no llegan los precios de cierre: la cartera se queda sin valorar.
    val precios = stringResource(if (claves.eodhd.presente) R.string.ajustes_precios_con_clave else R.string.ajustes_precios_sin_clave)
    return stringResource(R.string.ajustes_dos_estados, bancos, precios) to (de.isEmpty() || !claves.eodhd.presente)
}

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
    BandaAviso(
        texto = stringResource(R.string.ajustes_ilegibles_texto),
        titulo = stringResource(R.string.ajustes_ilegibles_titulo),
        gravedad = Gravedad.NEGATIVO,
        accion = stringResource(R.string.ajustes_ilegibles_borrar) to { confirmando = true },
    )
}

/** Los primeros pasos, a los que se llega desde Ajustes mientras quede alguno. */
@Composable
private fun PantallaPrimerosPasos(app: AppConjunta, volverA: String, alVolver: () -> Unit, alAbrir: (Paso) -> Unit) {
    val pasos by recordarPrimerosPasos(app)
    PantallaInterior(volverA, alVolver, titulo = stringResource(R.string.pasos_titulo)) {
        pasos?.let { TarjetaPrimerosPasos(it, alAbrir, conTitulo = false) }
    }
}
