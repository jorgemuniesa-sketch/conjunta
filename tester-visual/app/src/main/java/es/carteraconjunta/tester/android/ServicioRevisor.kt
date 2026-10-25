package es.carteraconjunta.tester.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.core.graphics.get
import androidx.core.graphics.scale
import es.carteraconjunta.tester.logica.Captura
import es.carteraconjunta.tester.logica.Direccion
import es.carteraconjunta.tester.logica.Dispositivo
import es.carteraconjunta.tester.logica.Elemento
import es.carteraconjunta.tester.logica.Nodo
import es.carteraconjunta.tester.logica.Paquetes
import es.carteraconjunta.tester.logica.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * El servicio de accesibilidad: hace las capturas (`takeScreenshot`, Android 11+), lee el árbol de la app revisada y
 * pulsa, desplaza o vuelve atrás cuando se lo pide el agente. Solo actúa sobre el paquete elegido: su configuración
 * solo admite los dos paquetes de Cartera conjunta y, al empezar, se limita al elegido. Nunca escribe texto: no usa
 * ACTION_SET_TEXT ni ACTION_PASTE en ningún sitio.
 */
class ServicioRevisor : AccessibilityService(), Dispositivo {

    /** Los nodos de Android de la última captura; el índice es [Nodo.ref]. */
    private val nativos = ArrayList<AccessibilityNodeInfo>()
    private var elegido: String = Paquetes.REAL

    override fun onServiceConnected() {
        super.onServiceConnected()
        instancia = this
        Controlador.servicioActivo.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        desconectar()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        desconectar()
        super.onDestroy()
    }

    private fun desconectar() {
        if (instancia === this) instancia = null
        Controlador.servicioActivo.value = false
        Controlador.parar()
    }

    /** Desde ahora el servicio solo recibe y actúa sobre [paquete] (uno de los dos permitidos). */
    fun limitarA(paquete: String) {
        require(Paquetes.permitido(paquete))
        elegido = paquete
        serviceInfo?.let { info ->
            info.packageNames = arrayOf(paquete)
            serviceInfo = info
        }
    }

    override suspend fun paqueteDelante(): String? = withContext(Dispatchers.Main) {
        rootInActiveWindow?.packageName?.toString()
    }

    override fun testerDelante(): Boolean = EstadoTester.visible

    override suspend fun abrir(paquete: String): Boolean = withContext(Dispatchers.Main) {
        if (!Paquetes.permitido(paquete)) return@withContext false
        val intento = packageManager.getLaunchIntentForPackage(paquete) ?: return@withContext false
        intento.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intento)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** Abre la DemoActivity de «Cartera (pruebas)», que carga datos inventados y se cierra. */
    suspend fun cargarDemo(): Boolean = withContext(Dispatchers.Main) {
        val intento = Intent().setComponent(ComponentName(Paquetes.PRUEBAS, Paquetes.DEMO_ACTIVIDAD))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intento)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    override suspend fun capturar(): Captura {
        val (bitmap, protegidaPorError) = imagen()
        return withContext(Dispatchers.Main) {
            val raiz = rootInActiveWindow
            val paquete = raiz?.packageName?.toString()
            val pantalla = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
            val ancho = bitmap?.width ?: pantalla.width()
            val alto = bitmap?.height ?: pantalla.height()
            nativos.clear()
            val arbol = if (Paquetes.esElElegido(paquete, elegido)) raiz?.let { copiar(it, 0) } else null
            val negra = bitmap != null && casiNegra(bitmap) && arbol != null
            val jpeg = bitmap?.takeIf { !negra }?.let { aJpeg(it) }
            Captura(
                paquete = paquete,
                jpegBase64 = jpeg?.first,
                anchoImagen = jpeg?.second ?: ancho,
                altoImagen = jpeg?.third ?: alto,
                anchoPantalla = ancho,
                altoPantalla = alto,
                arbol = arbol,
                protegida = protegidaPorError || negra,
            )
        }
    }

    private fun copiar(n: AccessibilityNodeInfo, profundidad: Int): Nodo {
        val r = android.graphics.Rect()
        n.getBoundsInScreen(r)
        val ref = nativos.size
        nativos += n
        val hijos = if (profundidad < 60 && nativos.size < 2500) {
            (0 until n.childCount).mapNotNull { i -> n.getChild(i)?.let { copiar(it, profundidad + 1) } }
        } else {
            emptyList()
        }
        @Suppress("DEPRECATION")
        val marcado = n.isChecked
        return Nodo(
            limites = Rect(r.left, r.top, r.right, r.bottom),
            texto = if (n.isPassword) null else n.text?.toString(),
            descripcion = n.contentDescription?.toString(),
            estado = n.stateDescription?.toString(),
            pista = n.hintText?.toString(),
            etiquetaAccion = n.actionList.firstOrNull { it.id == AccessibilityNodeInfo.ACTION_CLICK }?.label?.toString(),
            clase = n.className?.toString(),
            rolDescripcion = n.extras?.getCharSequence(ROL_DESCRIPCION)?.toString(),
            enfocableLector = n.isScreenReaderFocusable || n.isFocusable,
            posicion = n.collectionItemInfo?.let { maxOf(it.rowIndex, it.columnIndex) + 1 },
            visible = n.isVisibleToUser,
            pulsable = n.isClickable,
            desplazable = n.isScrollable,
            editable = n.isEditable,
            marcable = n.isCheckable,
            marcado = marcado,
            contrasena = n.isPassword,
            seleccionado = n.isSelected,
            activo = n.isEnabled,
            hijos = hijos,
            ref = ref,
        )
    }

    override suspend fun pulsar(e: Elemento): Boolean = withContext(Dispatchers.Main) {
        if (!Paquetes.esElElegido(rootInActiveWindow?.packageName?.toString(), elegido)) return@withContext false
        val nodo = nativos.getOrNull(e.nodo.ref) ?: return@withContext false
        nodo.refresh()
        var actual: AccessibilityNodeInfo? = nodo
        while (actual != null && !actual.isClickable) actual = actual.parent
        // Nunca sobre un campo de texto ni un interruptor, aunque el filtro ya lo haya mirado.
        if (actual != null && (actual.isEditable || actual.isPassword || actual.isCheckable)) return@withContext false
        if (actual != null && actual.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return@withContext true
        // Sin acción de pulsar: un toque en su centro, solo si no lleva otros botones dentro.
        if (lleva(e.nodo) { it.pulsable || it.esCampo || it.esInterruptor }) return@withContext false
        gesto(e.nodo.limites.centroX.toFloat(), e.nodo.limites.centroY.toFloat(), null, null, 60)
    }

    override suspend fun desplazar(direccion: Direccion, zona: Elemento?): Boolean = withContext(Dispatchers.Main) {
        if (!Paquetes.esElElegido(rootInActiveWindow?.packageName?.toString(), elegido)) return@withContext false
        val objetivo = zona?.let { nativos.getOrNull(it.nodo.ref) }?.takeIf { it.isScrollable } ?: mayorDesplazable()
        if (objetivo != null) {
            val accion = when (direccion) {
                Direccion.ABAJO -> AccessibilityAction.ACTION_SCROLL_DOWN
                Direccion.ARRIBA -> AccessibilityAction.ACTION_SCROLL_UP
                Direccion.DERECHA -> AccessibilityAction.ACTION_SCROLL_RIGHT
                Direccion.IZQUIERDA -> AccessibilityAction.ACTION_SCROLL_LEFT
            }
            if (objetivo.performAction(accion.id)) return@withContext true
            val alternativa = if (direccion == Direccion.ABAJO || direccion == Direccion.DERECHA) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            if (objetivo.performAction(alternativa)) return@withContext true
        }
        // Gesto de reserva solo hacia abajo (deslizar hacia arriba): hacia arriba podría tirar de «deslizar para
        // actualizar», que lee los bancos, y de lado podría descartar una fila.
        if (direccion != Direccion.ABAJO) return@withContext false
        val p = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        gesto(p.width() / 2f, p.height() * 0.70f, p.width() / 2f, p.height() * 0.35f, 350)
    }

    override suspend fun atras(): Boolean = withContext(Dispatchers.Main) {
        if (!Paquetes.esElElegido(rootInActiveWindow?.packageName?.toString(), elegido)) return@withContext false
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    override suspend fun esperar(ms: Long) = delay(ms)

    private fun mayorDesplazable(): AccessibilityNodeInfo? = nativos
        .filter { it.isScrollable && it.isVisibleToUser }
        .maxByOrNull { n -> android.graphics.Rect().also { n.getBoundsInScreen(it) }.let { it.width().toLong() * it.height() } }

    private fun lleva(n: Nodo, condicion: (Nodo) -> Boolean): Boolean = n.hijos.any { condicion(it) || lleva(it, condicion) }

    private suspend fun gesto(x1: Float, y1: Float, x2: Float?, y2: Float?, duracion: Long): Boolean =
        suspendCancellableCoroutine { cont ->
            val camino = Path().apply {
                moveTo(x1, y1)
                if (x2 != null && y2 != null) lineTo(x2, y2)
            }
            val gesto = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(camino, 0, duracion))
                .build()
            val enviado = dispatchGesture(gesto, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            }, null)
            if (!enviado && cont.isActive) cont.resume(false)
        }

    /** La captura en bruto, y si falló por FLAG_SECURE. Reintenta una vez si Android dice que es demasiado seguido. */
    private suspend fun imagen(): Pair<Bitmap?, Boolean> {
        repeat(2) { intento ->
            val (bitmap, error) = withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                        override fun onSuccess(resultado: ScreenshotResult) {
                            val buffer = resultado.hardwareBuffer
                            val bmp = try {
                                Bitmap.wrapHardwareBuffer(buffer, resultado.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                            } finally {
                                buffer.close()
                            }
                            if (cont.isActive) cont.resume(bmp to null)
                        }

                        override fun onFailure(codigo: Int) {
                            if (cont.isActive) cont.resume(null to codigo)
                        }
                    })
                }
            }
            if (bitmap != null) return bitmap to false
            if (error == ERROR_INTERVALO && intento == 0) delay(500) else return null to (error == ERROR_VENTANA_SEGURA)
        }
        return null to false
    }

    /** Reducida a unos 1000 px de lado largo, en JPEG de calidad 80. Devuelve base64, ancho y alto. */
    private fun aJpeg(bitmap: Bitmap): Triple<String, Int, Int> {
        val f = LADO_LARGO.toDouble() / max(bitmap.width, bitmap.height)
        val reducida = if (f < 1) {
            bitmap.scale((bitmap.width * f).roundToInt(), (bitmap.height * f).roundToInt())
        } else {
            bitmap
        }
        val salida = ByteArrayOutputStream()
        reducida.compress(Bitmap.CompressFormat.JPEG, CALIDAD, salida)
        return Triple(Base64.getEncoder().encodeToString(salida.toByteArray()), reducida.width, reducida.height)
    }

    /** Una captura toda negra con contenido en el árbol es una ventana con FLAG_SECURE. */
    private fun casiNegra(b: Bitmap): Boolean {
        val pasosX = 16
        val pasosY = 32
        for (i in 0 until pasosX) for (j in 0 until pasosY) {
            val c = b[(b.width - 1) * i / (pasosX - 1), (b.height - 1) * j / (pasosY - 1)]
            val rojo = (c shr 16) and 0xFF
            val verde = (c shr 8) and 0xFF
            val azul = c and 0xFF
            if (rojo > 6 || verde > 6 || azul > 6) return false
        }
        return true
    }

    companion object {
        @Volatile
        var instancia: ServicioRevisor? = null
            private set

        /** Donde Compose deja la descripción del rol («Pestaña»…), la misma clave que lee TalkBack. */
        private const val ROL_DESCRIPCION = "AccessibilityNodeInfo.roleDescription"

        private const val LADO_LARGO = 1000
        private const val CALIDAD = 80

        /** AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT. */
        private const val ERROR_INTERVALO = 3

        /** AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW (Android 14+). */
        private const val ERROR_VENTANA_SEGURA = 5
    }
}
