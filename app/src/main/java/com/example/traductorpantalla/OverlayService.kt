package com.example.traductorpantalla

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.IntentCompat
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * Muestra una "lente" flotante. Al arrastrarla sobre texto en inglés y dejarla quieta,
 * captura la pantalla, lee el texto bajo la lente (OCR) y muestra encima una ventana
 * con la traducción al español.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_START = "com.example.traductorpantalla.START"
        const val EXTRA_LOUD = "loud"
        const val ACTION_START_SUBS = "com.example.traductorpantalla.START_SUBS"
        const val ACTION_START_MIC = "com.example.traductorpantalla.START_MIC"
        const val ACTION_STOP = "com.example.traductorpantalla.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "traductor_pantalla"
        private const val NOTIFICATION_ID = 1
        private const val HOVER_DELAY_MS = 500L
        private const val AUTO_INTERVAL_MS = 1500L
        private const val AUTO_CAPTURE_DELAY_MS = 150L
        private const val AUTO_BUSY_TIMEOUT_MS = 6000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager

    // Captura de pantalla
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var latestImage: Image? = null
    private var screenW = 0
    private var screenH = 0

    // Lente y ventana de traducción
    private var lensView: FrameLayout? = null
    private lateinit var lensParams: WindowManager.LayoutParams
    private var popupView: TextView? = null

    // ML Kit
    private lateinit var recognizer: TextRecognizer
    private lateinit var translator: Translator

    // Control de gestos
    private var generation = 0
    private var dragStartX = 0
    private var dragStartY = 0
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var resizeStartW = 0
    private var resizeStartH = 0
    private var stopping = false

    private val translateRunnable = Runnable { translateUnderLens() }

    // Modo automático
    private var autoMode = false
    private var autoBusy = false
    private var autoBusySince = 0L
    private var touching = false
    private var lastSource: String? = null
    private var autoButton: TextView? = null
    private var speedButton: TextView? = null
    private var closeButton: TextView? = null
    private var voice: VoiceTranslator? = null
    private var subs: SubtitleTranslator? = null
    private var resizeHandle: TextView? = null
    private val speeds = longArrayOf(500L, 1000L, 1500L, 3000L)
    private var autoIntervalMs = AUTO_INTERVAL_MS

    private val autoRunnable = object : Runnable {
        override fun run() {
            if (!autoMode || lensView == null) return
            autoTick()
            handler.postDelayed(this, autoIntervalMs)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        translator = TranslatorHub.get(Prefs.foreign(this).code, Prefs.mine(this).code)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) return START_NOT_STICKY
        when (intent.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }

            // Modo 1: traductor de pantalla (inglés → español)
            ACTION_START -> if (projection == null) {
                translator = TranslatorHub.get(Prefs.foreign(this).code, Prefs.mine(this).code)
                updateForeground(screen = true, mic = voice != null || subs != null)
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
                if (data == null) {
                    refreshOrStop()
                    return START_NOT_STICKY
                }
                val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projection = manager.getMediaProjection(code, data)
                readScreenSize()
                setupCapture()
                showLens()
                voice?.onScreenChanged(screenW, screenH)
                subs?.onScreenChanged(screenW, screenH)
                // Descarga el idioma por adelantado para que la primera traducción sea rápida.
                TranslatorHub.prepare(Prefs.foreign(this).code, Prefs.mine(this).code)
            }

            // Modo 2: traductor con micrófono (español → inglés)
            ACTION_START_MIC -> if (voice == null) {
                subs?.let {
                    subs = null
                    it.destroy()
                }
                updateForeground(screen = projection != null, mic = true)
                readScreenSize()
                voice = VoiceTranslator(this, windowManager, intent.getBooleanExtra(EXTRA_LOUD, false)) { handler.post { stopMicMode() } }
                    .also { it.show(screenW, screenH) }
            }

            // Modo 3: subtítulos en vivo (lo que suena en otro idioma, traducido en pantalla)
            ACTION_START_SUBS -> if (subs == null) {
                voice?.let {
                    voice = null
                    it.destroy()
                }
                updateForeground(screen = projection != null, mic = true)
                readScreenSize()
                subs = SubtitleTranslator(this, windowManager, screenW, screenH) { handler.post { stopSubsMode() } }
                    .also { it.show() }
            }
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (virtualDisplay != null) {
            handler.postDelayed({ rebuildCapture() }, 300)
        } else if (voice != null || subs != null) {
            handler.postDelayed({
                readScreenSize()
                voice?.onScreenChanged(screenW, screenH)
                subs?.onScreenChanged(screenW, screenH)
            }, 300)
        }
    }

    // ---------------------------------------------------------------- Notificación

    /** Crea o actualiza la notificación y el tipo del servicio según los modos que estén activos. */
    private fun updateForeground(screen: Boolean, mic: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Traductor de pantalla", NotificationManager.IMPORTANCE_LOW)
        )
        val stopIntent = PendingIntent.getService(
            this, 0,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = when {
            screen && mic -> "Pantalla y micrófono activos"
            screen -> "Mueve la lente sobre el texto a traducir"
            subs != null -> "Subtítulos en vivo activos"
            else -> "Toca el 🎤 y habla"
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Traductor activo")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Detener todo", stopIntent)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            var type = 0
            if (screen) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            // El tipo "micrófono" solo se declara si el permiso ya fue concedido (Android 14 lo exige).
            if (mic && Build.VERSION.SDK_INT >= 30 &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            ) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            if (type != 0) startForeground(NOTIFICATION_ID, notification, type)
            else startForeground(NOTIFICATION_ID, notification)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /** Cierra solo el modo de pantalla; si el micrófono sigue activo, el servicio continúa. */
    private fun stopScreenMode() {
        val proj = projection ?: return
        projection = null
        autoMode = false
        handler.removeCallbacks(translateRunnable)
        handler.removeCallbacks(autoRunnable)
        removePopup()
        lensView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ya no estaba en pantalla
            }
        }
        lensView = null
        latestImage?.close()
        latestImage = null
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        try {
            proj.stop()
        } catch (e: Exception) {
            // ya estaba detenida
        }
        refreshOrStop()
    }

    /** Cierra solo el modo de micrófono; si la lente sigue activa, el servicio continúa. */
    private fun stopMicMode() {
        val v = voice ?: return
        voice = null
        v.destroy()
        refreshOrStop()
    }

    /** Cierra solo los subtítulos en vivo. */
    private fun stopSubsMode() {
        val sb = subs ?: return
        subs = null
        sb.destroy()
        refreshOrStop()
    }

    /** Si ya no queda ningún modo activo, apaga el servicio; si no, ajusta la notificación. */
    private fun refreshOrStop() {
        val screen = projection != null
        val mic = voice != null || subs != null
        if (!screen && !mic) stopSelf() else updateForeground(screen, mic)
    }

    // ---------------------------------------------------------------- Captura de pantalla

    private fun readScreenSize() {
        if (Build.VERSION.SDK_INT >= 30) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            screenW = bounds.width()
            screenH = bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            screenW = metrics.widthPixels
            screenH = metrics.heightPixels
        }
    }

    private fun createReader(): ImageReader {
        val reader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 3)
        reader.setOnImageAvailableListener({ r ->
            val image = try {
                r.acquireLatestImage()
            } catch (e: Exception) {
                null
            }
            if (image != null) {
                latestImage?.close()
                latestImage = image
            }
        }, handler)
        return reader
    }

    private fun setupCapture() {
        val proj = projection ?: return
        // Obligatorio desde Android 14: registrar el callback antes de crear la pantalla virtual.
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                handler.post { if (!stopping) stopScreenMode() }
            }
        }, handler)
        val reader = createReader()
        imageReader = reader
        virtualDisplay = proj.createVirtualDisplay(
            "traductor_pantalla",
            screenW, screenH, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface, null, handler
        )
    }

    /** Se llama al rotar la pantalla: ajusta el tamaño de la captura. */
    private fun rebuildCapture() {
        val display = virtualDisplay ?: return
        val oldW = screenW
        val oldH = screenH
        readScreenSize()
        if (oldW == screenW && oldH == screenH) return
        voice?.onScreenChanged(screenW, screenH)
        subs?.onScreenChanged(screenW, screenH)
        removePopup()
        latestImage?.close()
        latestImage = null
        val oldReader = imageReader
        val reader = createReader()
        imageReader = reader
        display.resize(screenW, screenH, resources.displayMetrics.densityDpi)
        display.surface = reader.surface
        oldReader?.close()
        // Mantiene la lente dentro de la pantalla.
        lensView?.let {
            lensParams.x = lensParams.x.coerceIn(0, (screenW - lensParams.width).coerceAtLeast(0))
            lensParams.y = lensParams.y.coerceIn(0, (screenH - lensParams.height).coerceAtLeast(0))
            windowManager.updateViewLayout(it, lensParams)
        }
    }

    private fun cropFromLatest(area: Rect): Bitmap? {
        val image = latestImage ?: return null
        val plane = image.planes[0]
        val pixelStride = plane.pixelStride
        val rowPadding = plane.rowStride - pixelStride * image.width
        val full = Bitmap.createBitmap(
            image.width + rowPadding / pixelStride, image.height, Bitmap.Config.ARGB_8888
        )
        plane.buffer.rewind()
        full.copyPixelsFromBuffer(plane.buffer)
        val clipped = Rect(area)
        if (!clipped.intersect(0, 0, image.width, image.height) || clipped.width() < 8 || clipped.height() < 8) {
            full.recycle()
            return null
        }
        val result = Bitmap.createBitmap(full, clipped.left, clipped.top, clipped.width(), clipped.height())
        if (result !== full) full.recycle()
        return result
    }

    // ---------------------------------------------------------------- Lente

    private fun showLens() {
        val width = dp(300)
        val height = dp(110)
        lensParams = WindowManager.LayoutParams(
            width, height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenW - width) / 2
            y = screenH / 2
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val root = FrameLayout(this)
        root.background = GradientDrawable().apply {
            setColor(Color.parseColor("#143B82F6"))
            setStroke(dp(2), Color.parseColor("#FF3B82F6"))
            cornerRadius = dp(8).toFloat()
        }

        // Botón de cerrar (arriba a la derecha)
        val close = TextView(this).apply {
            text = "✕"
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CCDC2626"))
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { stopScreenMode() }
        }
        root.addView(close, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END))
        closeButton = close

        // Botón de traducción automática (arriba a la izquierda)
        val auto = TextView(this).apply {
            text = "AUTO"
            textSize = 11f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setOnClickListener { setAutoMode(!autoMode) }
        }
        autoButton = auto
        updateAutoButton()
        root.addView(auto, FrameLayout.LayoutParams(dp(48), dp(28), Gravity.TOP or Gravity.START))

        // Botón de velocidad (junto a AUTO): cambia cada cuánto se actualiza la traducción
        val speed = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC3B82F6"))
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { cycleSpeed() }
        }
        speedButton = speed
        updateSpeedButton()
        root.addView(
            speed,
            FrameLayout.LayoutParams(dp(44), dp(28), Gravity.TOP or Gravity.START).apply {
                leftMargin = dp(52)
            }
        )

        // Tirador para cambiar el tamaño (abajo a la derecha)
        val handle = TextView(this).apply {
            text = "◢"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC3B82F6"))
                cornerRadius = dp(8).toFloat()
            }
            setOnTouchListener { _, event -> onResizeTouch(event) }
        }
        root.addView(handle, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.BOTTOM or Gravity.END))
        resizeHandle = handle

        // Arrastrar la lente tocando cualquier parte del recuadro
        root.setOnTouchListener { _, event -> onDragTouch(root, event) }

        lensView = root
        windowManager.addView(root, lensParams)
    }

    private fun onDragTouch(root: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStartX = lensParams.x
                dragStartY = lensParams.y
                touchStartX = event.rawX
                touchStartY = event.rawY
                touching = true
                cancelPendingTranslation()
            }
            MotionEvent.ACTION_MOVE -> {
                lensParams.x = (dragStartX + (event.rawX - touchStartX).toInt())
                    .coerceIn(0, (screenW - lensParams.width).coerceAtLeast(0))
                lensParams.y = (dragStartY + (event.rawY - touchStartY).toInt())
                    .coerceIn(0, (screenH - lensParams.height).coerceAtLeast(0))
                windowManager.updateViewLayout(root, lensParams)
                cancelPendingTranslation()
                scheduleTranslation()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                scheduleTranslation()
            }
        }
        return true
    }

    private fun onResizeTouch(event: MotionEvent): Boolean {
        val root = lensView ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resizeStartW = lensParams.width
                resizeStartH = lensParams.height
                touchStartX = event.rawX
                touchStartY = event.rawY
                touching = true
                cancelPendingTranslation()
            }
            MotionEvent.ACTION_MOVE -> {
                lensParams.width = (resizeStartW + (event.rawX - touchStartX).toInt())
                    .coerceIn(dp(120), (screenW - lensParams.x).coerceAtLeast(dp(120)))
                lensParams.height = (resizeStartH + (event.rawY - touchStartY).toInt())
                    .coerceIn(dp(60), (screenH - lensParams.y).coerceAtLeast(dp(60)))
                windowManager.updateViewLayout(root, lensParams)
                cancelPendingTranslation()
                scheduleTranslation()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                scheduleTranslation()
            }
        }
        return true
    }

    private fun cancelPendingTranslation() {
        generation++
        autoBusy = false
        lastSource = null
        handler.removeCallbacks(translateRunnable)
        removePopup()
    }

    private fun scheduleTranslation() {
        handler.removeCallbacks(translateRunnable)
        handler.postDelayed(translateRunnable, HOVER_DELAY_MS)
    }

    // ---------------------------------------------------------------- OCR + traducción

    private fun translateUnderLens() {
        val lens = lensView ?: return
        val myGeneration = ++generation
        autoBusy = false

        val location = IntArray(2)
        lens.getLocationOnScreen(location)
        val inset = dp(6)
        val area = Rect(
            location[0] + inset,
            location[1] + inset,
            location[0] + lens.width - inset,
            location[1] + lens.height - inset
        )

        val bitmap = try {
            cropFromLatest(area)
        } catch (e: Exception) {
            null
        }
        if (bitmap == null) {
            showPopup("No se pudo capturar la pantalla. Intenta mover la lente otra vez.")
            return
        }
        showPopup("Traduciendo…")

        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { text ->
                if (myGeneration != generation) return@addOnSuccessListener
                val source = joinText(text, excludedRects(area))
                if (source.isBlank()) {
                    showPopup("No encontré texto en inglés aquí.")
                } else {
                    translate(source, myGeneration)
                }
            }
            .addOnFailureListener {
                if (myGeneration == generation) showPopup("No pude leer el texto.")
            }
    }

    /** Une el texto leído, ignorando las palabras que caen encima de los botones de la lente. */
    private fun joinText(text: Text, excluded: List<Rect> = emptyList()): String =
        text.textBlocks.joinToString("\n") { block ->
            block.lines.joinToString(" ") { line ->
                line.elements.filter { element ->
                    val box = element.boundingBox
                    box == null || excluded.none { it.contains(box.centerX(), box.centerY()) }
                }.joinToString(" ") { it.text }
            }
        }.lines().filter { it.isNotBlank() }.joinToString("\n")

    /** Zonas de los botones (AUTO, velocidad, ✕ y ◢) en coordenadas de la imagen recortada. */
    private fun excludedRects(area: Rect): List<Rect> {
        val pad = dp(2)
        val loc = IntArray(2)
        return listOfNotNull(autoButton, speedButton, closeButton, resizeHandle).map { view ->
            view.getLocationOnScreen(loc)
            Rect(
                loc[0] - area.left - pad,
                loc[1] - area.top - pad,
                loc[0] + view.width - area.left + pad,
                loc[1] + view.height - area.top + pad
            )
        }
    }

    private fun translate(source: String, myGeneration: Int) {
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                translator.translate(source)
                    .addOnSuccessListener { spanish ->
                        if (myGeneration == generation) {
                            lastSource = source
                            autoBusy = false
                            showPopup(spanish)
                        }
                    }
                    .addOnFailureListener {
                        if (myGeneration == generation) {
                            autoBusy = false
                            showPopup("No pude traducir este texto.")
                        }
                    }
            }
            .addOnFailureListener {
                if (myGeneration == generation) {
                    autoBusy = false
                    showPopup("Falta descargar el idioma. Conéctate a internet e inténtalo de nuevo.")
                }
            }
    }

    // ---------------------------------------------------------------- Modo automático

    private fun updateAutoButton() {
        autoButton?.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (autoMode) "#CC16A34A" else "#CC6B7280"))
            cornerRadius = dp(14).toFloat()
        }
    }

    private fun setAutoMode(enabled: Boolean) {
        autoMode = enabled
        updateAutoButton()
        handler.removeCallbacks(autoRunnable)
        if (enabled) handler.post(autoRunnable)
    }

    private fun updateSpeedButton() {
        val seconds = autoIntervalMs / 1000f
        speedButton?.text = (if (seconds % 1f == 0f) seconds.toInt().toString() else seconds.toString()
            .replace('.', ',')) + " s"
    }

    private fun cycleSpeed() {
        val next = (speeds.indexOf(autoIntervalMs) + 1) % speeds.size
        autoIntervalMs = speeds[next]
        updateSpeedButton()
        if (autoMode) {
            handler.removeCallbacks(autoRunnable)
            handler.postDelayed(autoRunnable, autoIntervalMs)
        }
    }

    private fun lensArea(lens: View): Rect {
        val location = IntArray(2)
        lens.getLocationOnScreen(location)
        val inset = dp(6)
        return Rect(
            location[0] + inset,
            location[1] + inset,
            location[0] + lens.width - inset,
            location[1] + lens.height - inset
        )
    }

    /**
     * Cada 1,5 s: oculta un instante la ventana de traducción para ver el texto original,
     * lo lee y, solo si cambió, actualiza la traducción.
     */
    private fun autoTick() {
        val lens = lensView ?: return
        val now = SystemClock.uptimeMillis()
        if (touching) return
        if (autoBusy && now - autoBusySince < AUTO_BUSY_TIMEOUT_MS) return
        autoBusy = true
        autoBusySince = now

        val myGeneration = ++generation
        val hadPopup = popupView != null
        popupView?.alpha = 0f

        handler.postDelayed({
            if (myGeneration != generation || lensView == null) {
                popupView?.alpha = 1f
                return@postDelayed
            }
            val bitmap = try {
                cropFromLatest(lensArea(lens))
            } catch (e: Exception) {
                null
            }
            popupView?.alpha = 1f
            if (bitmap == null) {
                autoBusy = false
                return@postDelayed
            }
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { text ->
                    if (myGeneration != generation) return@addOnSuccessListener
                    val source = joinText(text, excludedRects(lensArea(lens)))
                    if (source.isBlank()) {
                        lastSource = null
                        removePopup()
                        autoBusy = false
                    } else if (source == lastSource && popupView != null) {
                        autoBusy = false
                    } else {
                        translate(source, myGeneration)
                    }
                }
                .addOnFailureListener {
                    if (myGeneration == generation) autoBusy = false
                }
        }, if (hadPopup) AUTO_CAPTURE_DELAY_MS else 0L)
    }

    // ---------------------------------------------------------------- Ventana de traducción

    private fun showPopup(message: String) {
        if (lensView == null) return
        // Si ya hay una ventana (modo automático), solo cambia el texto: sin parpadeo.
        popupView?.let { existing ->
            existing.text = message
            existing.alpha = 1f
            return
        }

        // La ventana ocupa exactamente el lugar de la lente: tapa el texto en inglés
        // y el recuadro azul. El texto se achica solo si la traducción es larga.
        val tv = TextView(this).apply {
            text = message
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F2111827"))
                cornerRadius = dp(8).toFloat()
            }
            setAutoSizeTextTypeUniformWithConfiguration(8, 20, 1, TypedValue.COMPLEX_UNIT_SP)
        }

        val params = WindowManager.LayoutParams(
            lensParams.width,
            lensParams.height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = lensParams.x
            y = lensParams.y
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        popupView = tv
        try {
            windowManager.addView(tv, params)
        } catch (e: Exception) {
            popupView = null
        }
    }

    private fun removePopup() {
        popupView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ya no estaba en pantalla
            }
        }
        popupView = null
    }

    // ---------------------------------------------------------------- Cierre

    override fun onDestroy() {
        stopping = true
        handler.removeCallbacksAndMessages(null)
        voice?.destroy()
        voice = null
        subs?.destroy()
        subs = null
        removePopup()
        lensView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ya no estaba en pantalla
            }
        }
        lensView = null
        latestImage?.close()
        latestImage = null
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        try {
            projection?.stop()
        } catch (e: Exception) {
            // ya estaba detenida
        }
        projection = null
        recognizer.close()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
