package es.carteraconjunta.app.bancos

import es.carteraconjunta.app.ui.componentes.AlVolverALaPantalla
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.PastillaEnCurso
import es.carteraconjunta.app.ui.componentes.Portada
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.alineadoConPrimeraLinea
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ErrorBanco
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.seguridad.SecretosIlegibles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Lo que está pasando mientras se mira la pantalla: se abre el banco, se leen las cuentas (todas o la que está abierta)
 * o se espera a tener red.
 */
internal enum class EnCurso { ABRIENDO_BANCO, LEYENDO, ESPERANDO_RED, LEYENDO_CUENTA, CUENTA_ESPERANDO_RED }

/**
 * Cómo fue la última lectura de una sola cuenta (*Leer ahora*), si hay algo que decir: un fallo ([ok] false) o que no
 * se lee en este móvil. Solo mientras no se haya leído bien después.
 */
internal class AvisoLectura(val ok: Boolean, val texto: String)

/** El aviso de la última lectura de la cuenta en [infos] (su trabajo único), o null si no hay nada que decir. */
internal fun avisoLectura(infos: List<WorkInfo>, ultimaLecturaBuena: Long?): AvisoLectura? {
    if (infos.any { !it.state.isFinished }) return null
    val ultima = infos.filter { it.state == WorkInfo.State.SUCCEEDED }.maxByOrNull { it.outputData.getLong(TrabajoBancos.HECHA, 0) } ?: return null
    val texto = ultima.outputData.getString(TrabajoBancos.PROBLEMA) ?: return null
    if (ultima.outputData.getLong(TrabajoBancos.HECHA, 0) <= (ultimaLecturaBuena ?: 0)) return null
    return AvisoLectura(ultima.outputData.getBoolean(TrabajoBancos.OK, false), texto)
}

/** Las cuentas de un titular, con lo que suman. [titular] es null para las que tienen un titular que no se entiende. */
internal data class GrupoCuentas(val titular: Titular?, val cuentas: List<CuentaE>) {
    val subtotal: Dinero get() = Dinero(cuentas.sumOf { it.balanceCents ?: 0L })
}

/**
 * Las cuentas por titular, en el orden de la pantalla: la conjunta, la persona 1 y la persona 2. Dentro de cada grupo,
 * por banco y nombre. Un grupo sin cuentas no sale.
 */
internal fun agruparPorTitular(cuentas: List<CuentaE>): List<GrupoCuentas> {
    val orden = listOf(Titular.CONJUNTA, Titular.P1, Titular.P2)
    val porTitular = cuentas.groupBy { c -> orden.firstOrNull { it.id == c.owner } }
    return (orden + null).mapNotNull { t ->
        porTitular[t]?.let { delGrupo ->
            GrupoCuentas(t, delGrupo.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, CuentaE::bank).thenBy(String.CASE_INSENSITIVE_ORDER, FormatoCuentas::nombre).thenBy { it.id }))
        }
    }
}

/**
 * Las cuentas: la lista por titular y, al tocar una, su pantalla. Con [volverA] y [alVolver] lleva la vuelta arriba (es
 * una pantalla interior de Inicio o de Ajustes). Con [cuentaInicial] se abre directamente esa cuenta y al volver de
 * ella se sale; sin ella, de una cuenta se vuelve a la lista.
 *
 * Conectar un banco, reconectar una cuenta y pegar la dirección de vuelta son los mismos diálogos desde la lista y
 * desde la pantalla de una cuenta, y viven aquí.
 */
@Composable
internal fun ContenidoCuentas(
    app: AppConjunta,
    modifier: Modifier,
    volverA: String? = null,
    alVolver: (() -> Unit)? = null,
    cuentaInicial: String? = null,
) {
    val context = LocalContext.current
    val ambito = rememberCoroutineScope()
    val servicio = app.bancos
    // null mientras llega la primera lectura: hasta entonces no se sabe si hay cuentas.
    val cuentas by servicio.repo.cuentas.collectAsStateWithLifecycle(null)
    val ultima by servicio.repo.ultimaEjecucion.collectAsStateWithLifecycle(null)
    val trabajos = remember {
        try {
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(TrabajoBancos.AHORA)
        } catch (e: IllegalStateException) {
            flowOf(emptyList())
        }
    }
    val lectura by trabajos.collectAsStateWithLifecycle(emptyList())
    val estadoLectura = lectura.firstOrNull { !it.state.isFinished }?.state

    // La cuenta cuya pantalla está abierta, o ninguna (la lista).
    var abierta by rememberSaveable(cuentaInicial) { mutableStateOf(cuentaInicial) }
    // El historial de lecturas, abierto desde el final de la lista.
    var historial by rememberSaveable { mutableStateOf(false) }
    val estadoLista = rememberLazyListState()
    var conectar by remember { mutableStateOf<Conectar?>(null) }
    var abriendo by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var editandoAlias by remember { mutableStateOf<CuentaE?>(null) }
    var pegandoVuelta by remember { mutableStateOf(false) }
    // El banco de la conexión empezada en este móvil que aún no ha vuelto, si la hay: entonces se ofrece arriba pegar
    // la dirección de vuelta. Se mira al volver a la app, que es cuando el navegador puede haberse quedado a medias.
    var aMedias by remember { mutableStateOf<String?>(null) }
    fun mirarConexionAMedias() {
        aMedias = conexionAMedias(servicio.sesiones)
    }
    fun descartarConexionAMedias() {
        try {
            servicio.sesiones.borrarPendiente()
        } catch (e: SecretosIlegibles) {
            // Nada que descartar si no se puede leer.
        }
        mirarConexionAMedias()
    }
    AlVolverALaPantalla {
        mirarConexionAMedias()
    }

    // Al abrir la pantalla: lectura si la última tiene más de 3 horas, y la diaria por si aún no estaba programada.
    LaunchedEffect(Unit) { ProgramacionBancos.alAbrir(app) }

    val conClave = remember(conectar) {
        try {
            Persona.entries.filter { app.secretos.estadoClaveBanco(it).presente }
        } catch (e: SecretosIlegibles) {
            null
        }
    }

    val textoSinNavegador = stringResource(R.string.bancos_sin_navegador)
    val textoNoSegura = stringResource(R.string.bancos_url_no_segura)
    val textoNoSeAbre = stringResource(R.string.bancos_no_se_abre)
    fun irAlBanco(persona: Persona, banco: BancoConocido) {
        conectar = null
        abriendo = true
        ambito.launch {
            try {
                val url = servicio.conexion.iniciar(persona, banco)
                // Solo se abre una página https: nunca otro esquema (intent:, file:, javascript:…) aunque llegue en la respuesta.
                if (EnlaceBanco.esSeguro(url)) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
                } else {
                    mensaje = textoNoSegura
                }
            } catch (e: ActivityNotFoundException) {
                mensaje = textoSinNavegador
            } catch (e: ErrorBanco) {
                mensaje = e.message
            } catch (e: SinClaveBanco) {
                mensaje = e.message
            } catch (e: BancoNoEncontrado) {
                mensaje = e.message
            } catch (e: SecretosIlegibles) {
                mensaje = e.message
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Una clave guardada que no se entiende o el Keystore que falla: se dice, en vez de cerrar la app.
                mensaje = textoNoSeAbre
            } finally {
                abriendo = false
                mirarConexionAMedias()
            }
        }
    }

    val enCurso = when {
        abriendo -> EnCurso.ABRIENDO_BANCO
        estadoLectura == WorkInfo.State.RUNNING -> EnCurso.LEYENDO
        estadoLectura != null -> EnCurso.ESPERANDO_RED
        else -> null
    }
    val todas = cuentas
    val cuentaAbierta = abierta?.let { id -> todas?.firstOrNull { it.id == id } }
    // La lectura de la cuenta abierta sola (*Leer ahora* en su pantalla), que va en su propio trabajo.
    val trabajosCuenta = remember(cuentaAbierta?.id) {
        cuentaAbierta?.id?.let { id ->
            try {
                WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(TrabajoBancos.deCuenta(id))
            } catch (e: IllegalStateException) {
                null
            }
        } ?: flowOf(emptyList())
    }
    val lecturaCuenta by trabajosCuenta.collectAsStateWithLifecycle(emptyList())
    val estadoLecturaCuenta = lecturaCuenta.firstOrNull { !it.state.isFinished }?.state
    // Si se llegó directamente a una cuenta (desde Inicio), de ella se sale; si se llegó desde la lista, se vuelve a la lista.
    val directa = cuentaInicial != null && alVolver != null

    when {
        todas == null -> Column(
            modifier.fillMaxSize().padding(horizontal = Espacio.margen).padding(top = Espacio.s),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            if (volverA != null && alVolver != null) BotonVolver(volverA, alVolver)
            TituloPantalla(stringResource(R.string.cuentas))
            Cargando()
        }

        cuentaAbierta != null -> PantallaCuenta(
            app = app,
            cuenta = cuentaAbierta,
            volverA = if (directa && volverA != null) volverA else stringResource(R.string.cuentas),
            alVolver = { if (directa) alVolver() else abierta = null },
            // La lectura de todas, si la hay, también lee esta: manda sobre la de la cuenta sola.
            enCurso = enCurso ?: when {
                estadoLecturaCuenta == WorkInfo.State.RUNNING -> EnCurso.LEYENDO_CUENTA
                estadoLecturaCuenta != null -> EnCurso.CUENTA_ESPERANDO_RED
                else -> null
            },
            puedeLeer = estadoLectura == null && estadoLecturaCuenta == null,
            avisoLectura = if (enCurso == null) avisoLectura(lecturaCuenta, cuentaAbierta.lastSync) else null,
            aMedias = aMedias,
            alPegarVuelta = { pegandoVuelta = true },
            alDescartarAMedias = ::descartarConexionAMedias,
            // Solo esta cuenta: la de todas es *Actualizar*, en la lista.
            alLeerAhora = { TrabajoBancos.leerCuenta(app, cuentaAbierta.id) },
            alReconectar = {
                conectar = Conectar(Persona.entries.firstOrNull { it.id == cuentaAbierta.connectedBy }, bancoConocido(cuentaAbierta.bank))
            },
            alEditarAlias = { editandoAlias = cuentaAbierta },
            // Se guarda aunque se salga de la pantalla nada más tocar.
            alCambiarTitular = { t -> app.ambito.launch { servicio.repo.cambiarTitular(cuentaAbierta.id, t) } },
            // Cambia qué salidas son inversión: después se vuelven a poner las categorías y a deducir las compras.
            alCambiarSoloInversion = { solo ->
                app.ambito.launch {
                    servicio.repo.cambiarSoloInversion(cuentaAbierta.id, solo)
                    app.alCambiarMovimientos()
                }
            },
            modifier = modifier,
        )

        historial -> PantallaLecturas(app, todas, alVolver = { historial = false }, modifier = modifier)

        else -> ListaCuentas(
            cuentas = todas,
            estado = estadoLista,
            nombre = app.preferencias::nombre,
            ultima = ultima,
            enCurso = enCurso,
            puedeLeer = estadoLectura == null,
            conClave = conClave,
            aMedias = aMedias,
            volverA = volverA,
            alVolver = alVolver,
            alActualizar = { TrabajoBancos.leerAhora(app) },
            alConectar = { conectar = Conectar(null, null) },
            alPegarVuelta = { pegandoVuelta = true },
            alDescartarAMedias = ::descartarConexionAMedias,
            alAbrir = { abierta = it.id },
            alVerHistorial = { historial = true },
            modifier = modifier,
        )
    }

    conectar?.let { inicial ->
        DialogoConectar(
            inicial = inicial,
            conClave = conClave.orEmpty(),
            nombre = app.preferencias::nombre,
            alCancelar = { conectar = null },
            alConectar = ::irAlBanco,
        )
    }

    editandoAlias?.let { c ->
        DialogoAlias(
            inicial = c.alias ?: c.name,
            alCancelar = { editandoAlias = null },
            alGuardar = { alias ->
                editandoAlias = null
                app.ambito.launch { servicio.repo.cambiarAlias(c.id, alias) }
            },
        )
    }

    if (pegandoVuelta) {
        DialogoPegarVuelta(
            alCancelar = { pegandoVuelta = false },
            alAceptar = { texto ->
                pegandoVuelta = false
                // La misma pantalla y el mismo proceso que cuando el navegador abre la app.
                context.startActivity(Intent(context, VueltaBancoActivity::class.java).setData(texto.trim().toUri()))
            },
        )
    }

    mensaje?.let {
        AlertDialog(
            onDismissRequest = { mensaje = null },
            containerColor = colorTarjeta(),
            shape = RoundedCornerShape(28.dp),
            icon = { IconoCirculo(R.drawable.ic_error_circulo, Conjunta.colores.atencion, tamano = 40.dp) },
            text = { Text(it, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { BotonTexto(onClick = { mensaje = null }) { Text(stringResource(R.string.aceptar)) } },
        )
    }
}

/**
 * El banco de la autorización empezada en este móvil que aún no ha vuelto y sigue valiendo, o null. Si el almacén de
 * secretos no se puede leer, como si no hubiera ninguna: ya se avisa de eso en la misma pantalla.
 */
internal fun conexionAMedias(sesiones: SesionesBanco, ahora: Long = System.currentTimeMillis()): String? = try {
    sesiones.pendiente()?.takeIf { ahora - it.creadaEn < SesionesBanco.VALIDEZ_PENDIENTE_MS }?.banco
} catch (e: SecretosIlegibles) {
    null
}

/** La lista de cuentas: el saldo total, actualizar y conectar, y cada cuenta en una fila, por titular. */
@Composable
private fun ListaCuentas(
    cuentas: List<CuentaE>,
    estado: LazyListState,
    nombre: (Persona) -> String,
    ultima: EjecucionE?,
    enCurso: EnCurso?,
    puedeLeer: Boolean,
    conClave: List<Persona>?,
    aMedias: String?,
    volverA: String?,
    alVolver: (() -> Unit)?,
    alActualizar: () -> Unit,
    alConectar: () -> Unit,
    alPegarVuelta: () -> Unit,
    alDescartarAMedias: () -> Unit,
    alAbrir: (CuentaE) -> Unit,
    alVerHistorial: () -> Unit,
    modifier: Modifier,
) {
    val ahora = ahoraVivo()
    val grupos = remember(cuentas) { agruparPorTitular(cuentas) }
    Column(modifier.fillMaxSize()) {
        if (volverA != null && alVolver != null) {
            BotonVolver(volverA, alVolver, Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.s))
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = estado,
            contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.xs, bottom = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            item(key = "titulo") { TituloPantalla(stringResource(R.string.cuentas)) }
            if (aMedias != null) item(key = "a-medias") { ConexionAMedias(aMedias, alPegarVuelta, alDescartarAMedias) }
            item(key = "resumen") {
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                    if (cuentas.isNotEmpty()) ResumenCuentas(cuentas)
                    // Sin cuentas, lo que hay que hacer es conectar un banco: ese botón va relleno y el de actualizar, de
                    // contorno (y apagado). Con cuentas, al revés: lo de cada día es actualizar.
                    val sinCuentas = cuentas.isEmpty()
                    // Con la letra grande, «Conectar banco» bajaba a dos líneas con el icono solo en el borde: los botones
                    // van uno debajo de otro, a lo ancho. Con la normal, uno al lado del otro y del mismo alto.
                    val apilados = LocalDensity.current.fontScale > 1.15f
                    val botones: @Composable (Modifier) -> Unit = { ancho ->
                        BotonDeLista(
                            stringResource(R.string.bancos_actualizar),
                            R.drawable.ic_refrescar,
                            principal = !sinCuentas,
                            activo = !sinCuentas && puedeLeer,
                            alPulsar = alActualizar,
                            modifier = ancho,
                        )
                        BotonDeLista(
                            stringResource(R.string.bancos_conectar),
                            R.drawable.ic_anadir,
                            principal = sinCuentas,
                            activo = enCurso != EnCurso.ABRIENDO_BANCO,
                            alPulsar = alConectar,
                            modifier = ancho,
                        )
                    }
                    if (apilados) {
                        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) { botones(Modifier.fillMaxWidth()) }
                    } else {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                            botones(Modifier.weight(1f))
                        }
                    }
                    LineaEnCurso(enCurso)
                    if (conClave == null) {
                        BandaAviso(stringResource(R.string.bancos_claves_ilegibles))
                    } else if (conClave.isEmpty()) {
                        BandaAviso(stringResource(R.string.bancos_sin_claves), gravedad = Gravedad.INFORMACION)
                    }
                }
            }
            if (cuentas.isEmpty()) {
                item(key = "vacio") {
                    Tarjeta {
                        EstadoVacio(
                            stringResource(R.string.bancos_vacio_titulo),
                            stringResource(R.string.bancos_sin_cuentas),
                            compacto = true,
                        )
                    }
                }
            }
            items(grupos, key = { it.titular?.id ?: "otras" }) { grupo ->
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    CabeceraGrupo(grupo.titular?.let { nombreTitular(it, nombre) } ?: stringResource(R.string.bancos_sin_titular), grupo.subtotal)
                    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
                        grupo.cuentas.forEachIndexed { i, c ->
                            if (i > 0) Separador(Modifier.padding(start = SANGRIA_FILA, end = Espacio.relleno))
                            FilaCuenta(c, FormatoCuentas.aviso(c, ahora)) { alAbrir(c) }
                        }
                    }
                }
            }
            if (ultima != null || cuentas.isNotEmpty()) {
                item(key = "ultima") {
                    Column {
                        if (ultima != null) UltimaLectura(ultima, ahora)
                        if (cuentas.isNotEmpty()) BotonHistorial(alVerHistorial)
                    }
                }
            }
            // Solo hace falta si el navegador no vuelve solo a la app al terminar en el banco: va al final y en pequeño.
            // Con una conexión a medias ya se ofrece arriba.
            if (aMedias == null) item(key = "pegar") { PegarVueltaDiscreto(alPegarVuelta) }
        }
    }
}

/** Un botón de los dos de arriba de la lista: relleno si es lo [principal] de la pantalla, de contorno si no. */
@Composable
private fun BotonDeLista(texto: String, @DrawableRes icono: Int, principal: Boolean, activo: Boolean, alPulsar: () -> Unit, modifier: Modifier) {
    val contenido: @Composable RowScope.() -> Unit = {
        Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.s), textAlign = TextAlign.Center)
    }
    val medida = modifier.fillMaxHeight().heightIn(min = 48.dp)
    val relleno = PaddingValues(horizontal = Espacio.m)
    if (principal) {
        Boton(onClick = alPulsar, enabled = activo, modifier = medida, contentPadding = relleno, content = contenido)
    } else {
        BotonContorno(onClick = alPulsar, enabled = activo, modifier = medida, contentPadding = relleno, content = contenido)
    }
}

/** Donde empieza el texto de una fila de cuenta (relleno, icono de 40 dp y su separación): ahí empieza la raya. */
private val SANGRIA_FILA = Espacio.relleno + 40.dp + Espacio.m

/**
 * Lo que se está haciendo con los bancos, en una pastilla discreta con un punto que late; quieto si se espera a tener
 * red. Nada si no se está haciendo nada.
 */
@Composable
internal fun LineaEnCurso(enCurso: EnCurso?, modifier: Modifier = Modifier) {
    val texto = when (enCurso) {
        EnCurso.ABRIENDO_BANCO -> stringResource(R.string.bancos_conectando)
        EnCurso.LEYENDO -> stringResource(R.string.bancos_leyendo)
        EnCurso.ESPERANDO_RED -> stringResource(R.string.bancos_esperando_red)
        EnCurso.LEYENDO_CUENTA -> stringResource(R.string.bancos_leyendo_cuenta)
        EnCurso.CUENTA_ESPERANDO_RED -> stringResource(R.string.bancos_esperando_red_cuenta)
        null -> return
    }
    PastillaEnCurso(texto, modifier, activo = enCurso != EnCurso.ESPERANDO_RED && enCurso != EnCurso.CUENTA_ESPERANDO_RED)
}

/** Saldo de todas las cuentas, al aire y grande, y cuántas son. */
@Composable
private fun ResumenCuentas(cuentas: List<CuentaE>) {
    val total = Dinero(cuentas.sumOf { it.balanceCents ?: 0L })
    Portada(
        etiqueta = stringResource(R.string.bancos_saldo_total),
        cifra = total.enPantalla(),
        modifier = Modifier.semantics(mergeDescendants = true) {},
        estilo = MaterialTheme.typography.displaySmall,
    ) {
        Text(
            pluralStringResource(R.plurals.bancos_numero_cuentas, cuentas.size, cuentas.size),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** El titular de un grupo de cuentas y lo que suman. */
@Composable
private fun CabeceraGrupo(titular: String, subtotal: Dinero) {
    Row(
        // En la misma vertical que el título y el saldo total de la pantalla (el margen), no unos dp dentro.
        Modifier.fillMaxWidth().padding(top = Espacio.xs).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            titular,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Text(subtotal.enPantalla(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Una cuenta en una fila: icono, nombre o alias, banco y cifras, el aviso si lo hay, y el saldo. Tocarla abre su pantalla. */
@Composable
private fun FilaCuenta(c: CuentaE, aviso: AvisoCuenta?, alAbrir: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.bancos_abrir_cuenta), onClick = alAbrir)
            .heightIn(min = 72.dp)
            .padding(start = Espacio.relleno, end = Espacio.m, top = Espacio.m, bottom = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCuenta(c, tamano = 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // El nombre, entero: con la letra grande baja a una segunda línea antes que cortarse.
            Text(FormatoCuentas.nombre(c), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(bancoYCifras(c), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (aviso != null) LineaAviso(aviso, Modifier.padding(top = 2.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                c.balanceCents?.let { Dinero(it).enPantalla() } ?: stringResource(R.string.bancos_inicio_sin_saldo),
                style = MaterialTheme.typography.titleSmall,
                color = if ((c.balanceCents ?: 0L) < 0L) Conjunta.colores.negativo else MaterialTheme.colorScheme.onSurface,
            )
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Espacio.xs).size(16.dp),
            )
        }
    }
}

/** Cuándo fue la última pasada de lectura y cómo fue; si falló algo, en ámbar y con su icono. */
@Composable
private fun UltimaLectura(e: EjecucionE, ahora: Long) {
    val cuando = stringResource(R.string.bancos_ultima_pasada, FormatoCuentas.hace(e.startedAt, ahora))
    val texto = listOfNotNull(cuando, e.note?.takeIf { it.isNotBlank() }).joinToString(" · ")
    val color = if (e.ok) MaterialTheme.colorScheme.onSurfaceVariant else Conjunta.colores.atencion
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Icon(
            painterResource(if (e.ok) R.drawable.ic_refrescar else R.drawable.ic_error_circulo),
            contentDescription = null,
            tint = color,
            modifier = Modifier.alineadoConPrimeraLinea(MaterialTheme.typography.bodySmall, 16.dp).size(16.dp),
        )
        Text(texto, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** Hay una conexión empezada que no ha vuelto del navegador: se ofrece pegar la dirección, o dejarlo. */
@Composable
internal fun ConexionAMedias(banco: String, alPegar: () -> Unit, alDescartar: () -> Unit) {
    Tarjeta(separacion = Espacio.m) {
        Row(
            Modifier.semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCirculo(R.drawable.ic_enlace, Conjunta.colores.atencion, tamano = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.bancos_a_medias_titulo, banco), style = MaterialTheme.typography.titleSmall, color = Conjunta.colores.atencion)
                Text(stringResource(R.string.bancos_a_medias_texto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            BotonContorno(onClick = alPegar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.bancos_a_medias_pegar)) }
            BotonTexto(onClick = alDescartar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.bancos_a_medias_descartar)) }
        }
    }
}

/** Abre el historial de lecturas: pequeño, debajo de la última lectura, como lo de pegar la vuelta. */
@Composable
private fun BotonHistorial(alAbrir: () -> Unit) {
    // El icono del botón, en la vertical del margen, como el texto de encima.
    BotonTexto(onClick = alAbrir, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(end = Espacio.s)) {
        Icon(painterResource(R.drawable.ic_calendario), contentDescription = null, modifier = Modifier.size(16.dp))
        Text(stringResource(R.string.bancos_historial_abrir), Modifier.padding(start = Espacio.s), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PegarVueltaDiscreto(alPegar: () -> Unit) {
    Column(Modifier.padding(top = Espacio.s)) {
        Text(
            stringResource(R.string.bancos_pegar_vuelta_cuando),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // El icono del botón, en la vertical del margen, como el texto de encima.
        BotonTexto(onClick = alPegar, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(end = Espacio.s)) {
            Icon(painterResource(R.drawable.ic_enlace), contentDescription = null, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.bancos_pegar_vuelta), Modifier.padding(start = Espacio.s), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Solo direcciones https con servidor: lo único que se abre en el navegador para ir al banco. */
internal object EnlaceBanco {
    fun esSeguro(url: String): Boolean {
        val uri = try {
            java.net.URI(url.trim())
        } catch (e: java.net.URISyntaxException) {
            return false
        }
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }
}

private fun bancoConocido(nombre: String): BancoConocido? =
    BancoConocido.entries.firstOrNull { nombre.contains(it.nombre, ignoreCase = true) }
