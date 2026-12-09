package com.verity.assistant

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

class FloatingVerityService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var mascotView: ImageView
    private lateinit var mascotParams: WindowManager.LayoutParams

    private var bubbleView: TextView? = null
    private var menuView: LinearLayout? = null

    private var torchOn = false
    private var autoTalkEnabled = true
    private var initialX = 0
    private var initialY = 0
    private var touchX = 0f
    private var touchY = 0f
    private var isDragging = false

    private val handler = Handler(Looper.getMainLooper())
    private val tapPhrases = listOf(
        "Привет! Я Верити, чем помочь?",
        "Ой, щекотно! Что откроем?",
        "Фонарик, настройки или просто поболтать?",
        "Я всегда тут, на самом видном месте!",
        "Нажми «Фонарик», если стало темно 🔦",
        "Хочешь, проверю заряд батареи?",
        "Двигай меня куда угодно по экрану!",
        "Отличного дня! Погнали делать дела!",
        "Я не просто смайлик, я твой помощник ✨",
        "Если я мешаю — нажми «Убрать с экрана»."
    )
    private val idlePhrases = listOf(
        "Скучновато... Нажми на меня!",
        "Не забудь дать мне отдохнуть или зарядить телефон 🔋",
        "Кстати, у меня есть фонарик и быстрые настройки!",
        "Всё под контролем! Я слежу за порядком 😎",
        "Пора сделать перерыв и попить воды 💧",
        "Тук-тук! Я всё ещё здесь!"
    )

    private val idleTalkRunnable = object : Runnable {
        override fun run() {
            if (autoTalkEnabled && menuView == null) {
                showSpeechBubble(idlePhrases.random(), 4200L)
            }
            handler.postDelayed(this, (25000L..45000L).random())
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val sizePx = (68 * resources.displayMetrics.density).toInt()
        mascotParams = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 260
        }

        mascotView = ImageView(this).apply {
            setImageResource(R.drawable.verity_mascot)
            setOnTouchListener { _, event -> handleTouch(event) }
        }

        windowManager.addView(mascotView, mascotParams)
        showSpeechBubble("Привет! Я Верити — теперь я на твоём экране!", 4000L)
        handler.postDelayed(idleTalkRunnable, 25000L)
    }

    private fun overlayType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun handleTouch(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                initialX = mascotParams.x
                initialY = mascotParams.y
                touchX = event.rawX
                touchY = event.rawY
                isDragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (event.rawX - touchX).toInt()
                val dy = (event.rawY - touchY).toInt()
                if (abs(dx) > 8 || abs(dy) > 8) {
                    isDragging = true
                    closeMenu()
                    hideSpeechBubble()
                }
                mascotParams.x = initialX + dx
                mascotParams.y = initialY + dy
                windowManager.updateViewLayout(mascotView, mascotParams)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!isDragging) {
                    showSpeechBubble(tapPhrases.random(), 4000L)
                    toggleMenu()
                }
                return true
            }
        }
        return false
    }

    private fun showSpeechBubble(text: String, durationMs: Long = 3500L) {
        hideSpeechBubble()
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#1E222D"))
            cornerRadius = 32f
            setStroke(3, Color.parseColor("#FFD60A"))
        }
        val bubble = TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(Color.WHITE)
            background = bg
            setPadding(28, 18, 28, 18)
            maxWidth = (240 * resources.displayMetrics.density).toInt()
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (mascotParams.x).coerceAtLeast(16)
            y = (mascotParams.y - 140).coerceAtLeast(40)
        }
        bubbleView = bubble
        windowManager.addView(bubble, params)
        handler.postDelayed({ hideSpeechBubble() }, durationMs)
    }

    private fun hideSpeechBubble() {
        bubbleView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            bubbleView = null
        }
    }

    private fun toggleMenu() {
        if (menuView != null) {
            closeMenu()
            return
        }

        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#181A20"))
            cornerRadius = 36f
            setStroke(2, Color.parseColor("#303543"))
        }

        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            setPadding(24, 24, 24, 24)
        }

        val header = TextView(this).apply {
            text = "Верити • Меню"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFD60A"))
            setPadding(8, 0, 8, 14)
        }
        menu.addView(header)

        menu.addView(makeMenuBtn(if (torchOn) "🔦 Фонарик: ВКЛ" else "🔦 Фонарик: ВЫКЛ") {
            toggleFlashlight()
            closeMenu()
        })

        menu.addView(makeMenuBtn("🔋 Батарея и время") {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            showSpeechBubble("Сейчас $now, заряд телефона: $pct% 🔋", 4500L)
            closeMenu()
        })

        menu.addView(makeMenuBtn(if (autoTalkEnabled) "💬 Болтать сама: ВКЛ" else "💬 Болтать сама: ВЫКЛ") {
            autoTalkEnabled = !autoTalkEnabled
            showSpeechBubble(if (autoTalkEnabled) "Ура, снова буду болтать!" else "Окей, буду молчать 🤐", 3000L)
            closeMenu()
        })

        menu.addView(makeMenuBtn("📶 Настройки Wi-Fi") {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closeMenu()
        })

        menu.addView(makeMenuBtn("📷 Открыть камеру") {
            startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closeMenu()
        })

        menu.addView(makeMenuBtn("🌐 Открыть браузер") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closeMenu()
        })

        menu.addView(makeMenuBtn("🏠 Главный экран Верити") {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closeMenu()
        })

        menu.addView(makeMenuBtn("❌ Убрать с экрана", "#FF5C77") {
            stopSelf()
        })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = mascotParams.x + 20
            y = mascotParams.y + 180
        }

        menuView = menu
        windowManager.addView(menu, params)
    }

    private fun makeMenuBtn(title: String, textColorHex: String = "#F5F7FA", onClick: () -> Unit): Button {
        return Button(this).apply {
            text = title
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.parseColor(textColorHex))
            setBackgroundColor(Color.parseColor("#242834"))
            setPadding(24, 16, 24, 16)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 8
            }
            setOnClickListener { onClick() }
        }
    }

    private fun closeMenu() {
        menuView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            menuView = null
        }
    }

    private fun toggleFlashlight() {
        try {
            val camManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camManager.cameraIdList.firstOrNull() ?: return
            torchOn = !torchOn
            camManager.setTorchMode(cameraId, torchOn)
            showSpeechBubble(if (torchOn) "Фонарик включён! 🔦" else "Фонарик выключен", 2500L)
        } catch (e: Exception) {
            Toast.makeText(this, "Фонарик недоступен: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startForegroundNotification() {
        val channelId = "verity_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Верити на экране",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Верити активна")
            .setContentText("Нажмите на смайлик на экране, чтобы поговорить или открыть меню")
            .setSmallIcon(R.drawable.verity_mascot)
            .build()
        startForeground(1, notification)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        if (torchOn) {
            try {
                val camManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
                camManager.cameraIdList.firstOrNull()?.let { camManager.setTorchMode(it, false) }
            } catch (_: Exception) {}
        }
        closeMenu()
        hideSpeechBubble()
        if (::mascotView.isInitialized) {
            try { windowManager.removeView(mascotView) } catch (_: Exception) {}
        }
    }
}
