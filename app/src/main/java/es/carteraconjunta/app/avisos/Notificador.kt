package es.carteraconjunta.app.avisos

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.recursoMotivo
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.escritorio.AperturaDesdeWidget
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.Atasco
import es.carteraconjunta.core.pantallas.PestanaEntrada

/**
 * Notificaciones locales del módulo. De fábrica son discretas: con el móvil bloqueado solo se ve una versión pública
 * genérica («Cartera conjunta: tienes un aviso»), sin bancos, cuentas ni importes, y el detalle al desbloquear. Con el
 * ajuste [Preferencias.avisosConDetalle] encendido se ven enteras también en la pantalla de bloqueo. Tocarlas abre la
 * app, que pide huella o PIN.
 *
 * Hay un canal por modo porque Android no deja cambiar la visibilidad de un canal ya creado: [CANAL] oculta el detalle
 * aunque el móvil enseñe el contenido de las notificaciones de las demás apps, y [CANAL_DETALLE] solo existe mientras
 * el ajuste está encendido.
 */
class Notificador(private val context: Context) {

    private val gestor = NotificationManagerCompat.from(context)
    private val preferencias = Preferencias(context)

    /** Crea el canal del modo elegido en Ajustes. Se puede llamar las veces que haga falta. */
    fun crearCanal() {
        gestor.createNotificationChannel(
            canal(CANAL, R.string.avisos_canal, R.string.avisos_canal_descripcion, Notification.VISIBILITY_PRIVATE),
        )
        if (preferencias.avisosConDetalle) {
            val descripcion = R.string.avisos_canal_detalle_descripcion
            gestor.createNotificationChannel(canal(CANAL_DETALLE, R.string.avisos_canal_detalle, descripcion, Notification.VISIBILITY_PUBLIC))
        } else {
            // Al apagar el ajuste, Android retira con el canal los avisos que seguían a la vista con su detalle.
            gestor.deleteNotificationChannel(CANAL_DETALLE)
        }
    }

    private fun canal(id: String, @StringRes nombre: Int, @StringRes descripcion: Int, visibilidad: Int): NotificationChannel {
        val nuevo = NotificationChannel(id, context.getString(nombre), NotificationManager.IMPORTANCE_DEFAULT)
        nuevo.description = context.getString(descripcion)
        nuevo.lockscreenVisibility = visibilidad
        return nuevo
    }

    private fun canalEnUso(): String = if (preferencias.avisosConDetalle) CANAL_DETALLE else CANAL

    /** Si el usuario ha bloqueado la categoría de avisos en los ajustes del móvil: Android no enseñaría nada. */
    private fun canalBloqueado(): Boolean =
        gestor.getNotificationChannel(canalEnUso())?.importance == NotificationManager.IMPORTANCE_NONE

    /**
     * Si Android deja publicar avisos: permiso concedido (Android 13 o posterior), avisos de la app activados y la
     * categoría de avisos sin bloquear.
     */
    fun puedeAvisar(): Boolean = permisoConcedido() && gestor.areNotificationsEnabled() && !canalBloqueado()

    fun permisoConcedido(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == CONCEDIDO

    /** Publica los avisos agrupados por tipo: una notificación por tipo, con una línea por aviso. */
    fun publicar(avisos: List<Aviso>) {
        for ((tipo, delTipo) in avisos.groupBy { it.tipo }) {
            // El de cuadrar la cartera abre la pantalla de cuadrar de quien usa el móvil; los demás, la app.
            val cuadrar = delTipo.filterIsInstance<Aviso.CarteraPorCuadrar>().firstOrNull()?.persona
            val texto = delTipo.joinToString("\n", transform = ::texto)
            publicar(tipo.idNotificacion) { construir(titulo(tipo), texto, cuadrar = cuadrar) }
        }
    }

    /** Quita de la barra las notificaciones de [tipos]: lo que avisaban ya está resuelto. Si no estaban, no pasa nada. */
    fun retirar(tipos: List<TipoAviso>) {
        for (tipo in tipos) gestor.cancel(tipo.idNotificacion)
    }

    /** Aviso de prueba desde Ajustes. Devuelve false si Android no deja publicarlo. */
    fun prueba(): Boolean =
        publicar(TipoAviso.PRUEBA, context.getString(R.string.avisos_prueba_titulo), context.getString(R.string.avisos_prueba_texto))

    private fun publicar(tipo: TipoAviso, titulo: String, texto: String): Boolean = publicar(tipo.idNotificacion) { construir(titulo, texto) }

    /** Un aviso inteligente suelto, con su [id] (cada uno el suyo, para que uno nuevo no tape a otro sin leer). */
    fun publicarInteligente(id: Int, titulo: String, texto: String): Boolean = publicar(id) { construir(titulo, texto) }

    /**
     * El aviso de «Y N avisos más» de hoy: los que no caben sueltos, una línea cada uno. Sustituye al anterior de hoy
     * (mismo [id]) sin volver a sonar si sigue a la vista.
     */
    fun publicarMas(id: Int, lineas: List<String>): Boolean = publicar(id) {
        val titulo = context.resources.getQuantityString(R.plurals.avisos_int_mas, lineas.size, lineas.size)
        construir(titulo, lineas.joinToString("\n"), lineas = lineas)
    }

    private fun publicar(id: Int, notificacion: () -> Notification): Boolean {
        crearCanal()
        if (!gestor.areNotificationsEnabled() || canalBloqueado()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != CONCEDIDO
        ) {
            return false
        }
        gestor.notify(id, notificacion())
        return true
    }

    /**
     * La notificación de un aviso. Suena también cuando sustituye a otra del mismo tipo que sigue en la barra: solo se
     * publica lo nuevo, y el aviso de los 3 días no debe llegar en silencio porque el de los 14 siga sin leer.
     */
    internal fun construir(titulo: String, texto: String, lineas: List<String>? = null, cuadrar: Persona? = null): Notification {
        val conDetalle = preferencias.avisosConDetalle
        val estilo = if (lineas == null) {
            NotificationCompat.BigTextStyle().bigText(texto)
        } else {
            NotificationCompat.InboxStyle().also { e -> lineas.forEach { e.addLine(it) } }
        }
        val aviso = NotificationCompat.Builder(context, if (conDetalle) CANAL_DETALLE else CANAL)
            .setSmallIcon(R.drawable.ic_cartera)
            .setContentTitle(titulo)
            .setContentText(texto.lineSequence().first())
            .setStyle(estilo)
            .setContentIntent(if (cuadrar != null) abrirCuadre(cuadrar) else abrirApp())
            .setAutoCancel(true)
            // El de «Y N avisos más» se rehace al llegar otro: si sigue a la vista, no vuelve a sonar.
            .setOnlyAlertOnce(lineas != null)
        if (conDetalle) {
            aviso.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        } else {
            aviso.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(publica())
        }
        return aviso.build()
    }

    /** Lo que se ve con el móvil bloqueado en el modo discreto: el nombre de la app y que hay un aviso, nada más. */
    private fun publica(): Notification = NotificationCompat.Builder(context, CANAL)
        .setSmallIcon(R.drawable.ic_cartera)
        .setContentTitle(context.getString(R.string.app_name))
        .setContentText(context.getString(R.string.avisos_publico))
        .setContentIntent(abrirApp())
        .setAutoCancel(true)
        .build()

    /** Abre la app como desde el icono: si ya estaba abierta vuelve a ella, y el bloqueo pide huella o PIN. */
    private fun abrirApp(): PendingIntent {
        // Explícito (componente concreto), igual que el del icono de la app.
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /**
     * Abre la app en Cartera con la pantalla de cuadrar de [persona], tras la huella como siempre (ver
     * [AperturaDesdeAviso]). Con su propio código de petición: si compartiera el 0 con [abrirApp], uno pisaría los
     * extras del otro.
     */
    private fun abrirCuadre(persona: Persona): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            .putExtra(AperturaDesdeWidget.EXTRA_DESTINO, PestanaEntrada.CARTERA.id)
            .putExtra(AperturaDesdeAviso.EXTRA_CUADRAR, persona.id)
        return PendingIntent.getActivity(
            context, TipoAviso.CUADRAR.idNotificacion, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    internal fun titulo(tipo: TipoAviso): String = context.getString(
        when (tipo) {
            TipoAviso.PERMISO -> R.string.avisos_titulo_permiso
            TipoAviso.CUENTA -> R.string.avisos_titulo_cuenta
            TipoAviso.LECTURAS -> R.string.avisos_titulo_lecturas
            TipoAviso.SINCRONIZAR -> R.string.avisos_titulo_sincronizar
            TipoAviso.RESUMEN -> R.string.avisos_titulo_resumen
            TipoAviso.PRUEBA -> R.string.avisos_prueba_titulo
            TipoAviso.NOTIFICACIONES -> R.string.avisos_titulo_notificaciones
            TipoAviso.CUADRAR -> R.string.avisos_titulo_cuadrar
        },
    )

    internal fun texto(aviso: Aviso): String {
        val r = context.resources
        return when (aviso) {
            // En el móvil de quien no conectó la cuenta no se pide reconectar: lo tiene que hacer la otra persona en el suyo.
            is Aviso.PermisoCaduca -> if (aviso.renueva == null) {
                r.getQuantityString(R.plurals.avisos_permiso, aviso.dias, aviso.cuenta, aviso.dias)
            } else {
                r.getQuantityString(R.plurals.avisos_permiso_otro, aviso.dias, aviso.cuenta, aviso.dias, aviso.renueva)
            }
            is Aviso.CuentaCaducada -> if (aviso.renueva == null) {
                r.getString(R.string.avisos_cuenta_caducada, aviso.cuenta)
            } else {
                r.getString(R.string.avisos_cuenta_caducada_otro, aviso.cuenta, aviso.renueva)
            }
            is Aviso.CuentaConError -> r.getString(R.string.avisos_cuenta_error, aviso.cuenta)
            is Aviso.LecturasFallidas -> {
                val motivo = aviso.motivo?.let(::recursoMotivo)?.let(r::getString)
                if (motivo == null) {
                    r.getQuantityString(R.plurals.avisos_lecturas, aviso.veces, aviso.veces)
                } else {
                    val porque = aviso.cuenta?.let { r.getString(R.string.avisos_lecturas_cuenta, it, motivo) } ?: motivo
                    r.getQuantityString(R.plurals.avisos_lecturas_motivo, aviso.veces, aviso.veces, porque)
                }
            }
            is Aviso.SinSincronizar -> r.getQuantityString(R.plurals.avisos_sin_sincronizar, aviso.dias, aviso.dias)
            is Aviso.SincronizacionAtascada -> textoAtasco(aviso)
            is Aviso.CuentaSinLeer -> if (aviso.lee == null) {
                r.getQuantityString(R.plurals.avisos_sin_leer, aviso.dias, aviso.cuenta, aviso.dias)
            } else {
                r.getQuantityString(R.plurals.avisos_sin_leer_otro, aviso.dias, aviso.cuenta, aviso.dias, aviso.lee)
            }
            is Aviso.NotificacionesParadas -> r.getString(
                R.string.avisos_notificaciones_paradas,
                r.getQuantityString(R.plurals.avisos_dias, aviso.dias, aviso.dias),
                r.getQuantityString(R.plurals.avisos_movimientos_sin_concepto, aviso.sinConcepto, aviso.sinConcepto),
            )
            is Aviso.CarteraPorCuadrar ->
                r.getQuantityString(R.plurals.avisos_cuadrar, aviso.compras, Fechas.corta(aviso.desde), aviso.compras)
            is Aviso.ResumenSemanal -> r.getString(
                R.string.avisos_resumen,
                Fechas.corta(aviso.desde),
                Fechas.corta(aviso.hasta),
                aviso.ingresos.formatear(),
                aviso.gastos.formatear(),
                aviso.ahorro.formatear(),
            )
        }
    }

    /**
     * Qué atasca la sincronización y qué hacer, dicho a los dos: con otra versión, cuál va por detrás si se sabe (los
     * dos tienen que acabar con la última); con la hora, ponerla automática en los dos.
     */
    private fun textoAtasco(aviso: Aviso.SincronizacionAtascada): String {
        val r = context.resources
        val otro = aviso.otro ?: r.getString(R.string.avisos_el_otro)
        return when (aviso.atasco) {
            Atasco.RELOJ -> r.getString(R.string.avisos_atasco_reloj)
            Atasco.VERSION -> {
                val su = aviso.suVersion
                val comparada = aviso.comparada
                when {
                    su == null || comparada == null -> r.getString(R.string.avisos_atasco_version, otro)
                    comparada < 0 -> r.getString(R.string.avisos_atasco_version_este, otro, su)
                    else -> r.getString(R.string.avisos_atasco_version_otro, otro, su)
                }
            }
        }
    }

    companion object {
        /** Canal discreto, el de fábrica: con el móvil bloqueado no enseña el detalle. */
        const val CANAL = "avisos"

        /** Canal de los avisos que se ven enteros con el móvil bloqueado (ajuste encendido). */
        const val CANAL_DETALLE = "avisos_detalle"
        private const val CONCEDIDO = PackageManager.PERMISSION_GRANTED
    }
}
