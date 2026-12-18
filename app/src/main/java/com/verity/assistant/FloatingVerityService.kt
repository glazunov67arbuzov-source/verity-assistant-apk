package com.verity.assistant

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.*
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.*
import android.widget.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class FloatingVerityService : Service() {

    companion object {
        const val MAX_AGENT_STEPS = 20
        const val ACTION_ASK_VOICE = "com.verity.assistant.ACTION_ASK_VOICE"
        const val ACTION_CHESS_EVENT = "com.verity.assistant.ACTION_CHESS_EVENT"
        const val ACTION_THEME_CHANGED = "com.verity.assistant.ACTION_THEME_CHANGED"
        const val ACTION_RETURN_FROM_CHAT = "com.verity.assistant.ACTION_RETURN_FROM_CHAT"
        private const val REMOTE_SYNC_BIN_ID = "6b1ef4dc75de94618d580c46"

        @Volatile
        var isRunning = false
    }

    private lateinit var windowManager: WindowManager
    private lateinit var mascotView: ImageView
    private lateinit var mascotParams: WindowManager.LayoutParams

    private var bubbleView: TextView? = null
    private var menuView: LinearLayout? = null

    private var torchOn = false
    private var autoTalkEnabled = true
    private var screenReactEnabled = true
    private var notifReadEnabled = true
    private var wallBumpEnabled = true
    private var lastWallBumpTime = 0L
    private var wallBumpCount = 0
    private var lastNotifSender = ""
    private val wallBumpPhrases = listOf("Ай!", "Ай больно!", "Хватит!", "Перестань!")

    private var initialX = 0
    private var initialY = 0
    private var touchX = 0f
    private var touchY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var velX = 0f
    private var velY = 0f
    private var isDragging = false

    private val handler = Handler(Looper.getMainLooper())
    private var talkAnimRunnable: Runnable? = null
    private var blinkAnimRunnable: Runnable? = null
    private var walkAnimRunnable: Runnable? = null
    private var isWalking = false
    private var isTalking = false
    private var fishPlayer: MediaPlayer? = null
    private val fishAudioQueue = ArrayDeque<String>()
    @Volatile private var isFishPlaying = false
    @Volatile private var isFishFetching = false
    private var physicsRunnable: Runnable? = null
    private var moveAnimRunnable: Runnable? = null
    private var autoScrollRunnable: Runnable? = null
    private var hideBubbleRunnable: Runnable? = null
    @Volatile private var isChatDialogueActive = false
    private var chatDialogueSessionId = 0
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    @Volatile private var isTtsSpeaking = false
    private val pendingTtsQueue = ArrayDeque<String>()
    private var lowBatteryWarned = false
    private var isReminderAlarmActive = false
    private var activeAlarmText = ""
    private var savedMusicVolume = -1
    private var alarmShoutRunnable: Runnable? = null
    @Volatile private var isAutoChatReplyActive = false
    @Volatile private var isSpriteLeftInChat = false
    private var pinnedChatSender = ""
    private var pinnedChatAppPkg = ""
    private var pinnedChatTopic = ""
    private val pinnedChatHistory = mutableListOf<String>()

    private val pinnedVisibilityRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            if (isSpriteLeftInChat && ::mascotView.isInitialized) {
                val activePkg = VerityAccessibilityService.instance?.getActivePackageName().orEmpty()
                val inPinnedChat = pinnedChatAppPkg.isNotBlank() && activePkg == pinnedChatAppPkg
                val desiredVis = if (inPinnedChat) View.VISIBLE else View.GONE
                if (mascotView.visibility != desiredVis) {
                    mascotView.visibility = desiredVis
                    if (desiredVis == View.GONE) {
                        closeMenu()
                        hideSpeechBubble()
                    }
                }
            } else if (::mascotView.isInitialized && mascotView.visibility != View.VISIBLE) {
                mascotView.visibility = View.VISIBLE
            }
            handler.postDelayed(this, 1000L)
        }
    }

    private val reminderTickerRunnable = object : Runnable {
        override fun run() {
            checkDueReminders()
            handler.postDelayed(this, 5000L)
        }
    }

    private val notifReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == ACTION_RETURN_FROM_CHAT) {
                isSpriteLeftInChat = false
                getSharedPreferences("verity_prefs", MODE_PRIVATE).edit()
                    .putBoolean("pinned_chat_sprite_hidden", false)
                    .apply()
                if (::mascotView.isInitialized) {
                    mascotView.visibility = View.VISIBLE
                }
                speak("Я вернулся! Напиши «стоп», чтобы перестал отвечать в чате.", 3600L)
                return
            }
            if (action == ACTION_THEME_CHANGED) {
                val mood = MoodManager.getMood(this@FloatingVerityService)
                if (::mascotView.isInitialized) {
                    applyIdleSprite(mood)
                }
                if (menuView != null) {
                    closeMenu()
                    toggleMenu()
                }
                return
            }
            if (action == ACTION_CHESS_EVENT) {
                val say = intent.getStringExtra("say").orEmpty()
                if (say.isNotBlank() && isRunning) {
                    animateMascotTo(mascotParams.x, (mascotParams.y - 35).coerceAtLeast(30))
                    speak(say, 3600L)
                }
                return
            }
            if (action != VerityNotificationListener.ACTION_INCOMING_MSG) return
            val sender = intent.getStringExtra("sender").orEmpty()
            val app = intent.getStringExtra("app").orEmpty()
            val text = intent.getStringExtra("text").orEmpty()
            val hasQuestion = intent.getBooleanExtra("has_question", false)
            if (sender.isBlank() || text.isBlank()) return
            lastNotifSender = sender

            if (isAutoChatReplyActive) {
                if (text.trim().lowercase(Locale.getDefault()) == "стоп" || text.trim().lowercase(Locale.getDefault()) == "stop") {
                    isAutoChatReplyActive = false
                    isChatDialogueActive = false
                    if (!isSpriteLeftInChat) speak("Окей, замолкаю в чате!", 3000L)
                    return
                }
                val matchSender = pinnedChatSender.isBlank() ||
                    sender.contains(pinnedChatSender, ignoreCase = true) ||
                    pinnedChatSender.contains(sender, ignoreCase = true)
                if (matchSender) {
                    val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
                    val provider = prefs.getString("ai_provider", "Gemini") ?: "Gemini"
                    val model = prefs.getString("ai_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
                    val apiKey = prefs.getString("ai_key", "") ?: ""
                    if (apiKey.isNotBlank()) {
                        thread {
                            val (reply, stop) = AiClient.askBackgroundChatReply(
                                provider, model, apiKey, pinnedChatTopic, "$sender: $text", pinnedChatHistory
                            )
                            if (reply.isNotBlank() && !stop && isAutoChatReplyActive) {
                                val sent = VerityNotificationListener.replyToSender(sender, reply)
                                if (sent) {
                                    pinnedChatHistory.add(reply)
                                    if (pinnedChatHistory.size > 12) pinnedChatHistory.removeAt(0)
                                }
                            } else if (stop) {
                                isAutoChatReplyActive = false
                            }
                        }
                    }
                    return
                }
            }

            if (!notifReadEnabled) return
            val msg = if (hasQuestion) {
                "Сообщение в $app от $sender: «$text». Ответишь ему?"
            } else {
                "Сообщение в $app от $sender: «$text»"
            }
            speak(msg, 7500L)
        }
    }

    private val tapPhrases = listOf(
        "Привет! Я Верити, чем помочь?",
        "Напиши мне в поле ниже, я отвечу!",
        "Могу нарисовать дом или котика, сыграть в шахматы или мини-игры!",
        "Двигай меня или скажи «иди в угол»!",
        "Я вижу экран, если включены спец. возможности ✨"
    )
    private val idlePhrases = listOf(
        "Скучновато... Нажми на меня!",
        "Всё под контролем! 😎",
        "Пора сделать перерыв и попить воды 💧",
        "Подбрось меня вверх — у меня есть физика!"
    )

    private val idleTalkRunnable = object : Runnable {
        override fun run() {
            if (autoTalkEnabled && menuView == null && !isTtsSpeaking && tts?.isSpeaking != true && !isReminderAlarmActive) {
                speak(idlePhrases.random())
            }
            handler.postDelayed(this, (35000L..55000L).random())
        }
    }

    private val remoteSyncRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            thread {
                try {
                    val conn = (URL("https://api.jsonbin.io/v3/b/$REMOTE_SYNC_BIN_ID/latest?meta=false").openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 5000
                        readTimeout = 5000
                        setRequestProperty("Cache-Control", "no-cache")
                    }
                    if (conn.responseCode in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val obj = JSONObject(body)
                        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
                        val lastTs = prefs.getLong("last_remote_msg_ts", 0L)
                        val candidates = mutableListOf<Triple<Long, String, String>>()
                        val arr = obj.optJSONArray("items")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val it = arr.optJSONObject(i) ?: continue
                                val id = it.optLong("id", 0L)
                                val txt = it.optString("text", "").trim()
                                val md = it.optString("mood", "").trim()
                                if (id > lastTs && txt.isNotBlank()) {
                                    candidates.add(Triple(id, txt, md))
                                }
                            }
                        } else {
                            val id = obj.optLong("id", 0L)
                            val txt = obj.optString("text", "").trim()
                            val md = obj.optString("mood", "").trim()
                            if (id > lastTs && txt.isNotBlank()) {
                                candidates.add(Triple(id, txt, md))
                            }
                        }
                        if (candidates.isNotEmpty()) {
                            candidates.sortBy { it.first }
                            val maxId = candidates.maxOf { it.first }
                            prefs.edit().putLong("last_remote_msg_ts", maxId).apply()
                            handler.post {
                                if (!isRunning) return@post
                                try {
                                    for ((_, msgText, msgMood) in candidates) {
                                    if (msgMood.isNotBlank()) {
                                        MoodManager.setMood(this@FloatingVerityService, msgMood)
                                        if (::mascotView.isInitialized && !isTtsSpeaking) {
                                            applyIdleSprite()
                                        }
                                    }
                                    speak(msgText, interrupt = false)
                                    }
                                } catch (e: Throwable) {
                                    CrashLogger.record(this@FloatingVerityService, "remoteSyncRunnable", e)
                                }
                            }
                        }
                    }
                    conn.disconnect()
                } catch (_: Exception) {}
            }
            handler.postDelayed(this, 15000L)
        }
    }

    private val screenReactionRunnable = object : Runnable {
        override fun run() {
            val acc = VerityAccessibilityService.instance
            val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
            val provider = prefs.getString("ai_provider", "Gemini") ?: "Gemini"
            val model = prefs.getString("ai_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
            val apiKey = prefs.getString("ai_key", "") ?: ""
            val sysPrompt = prefs.getString("ai_prompt", "Ты Верити — весёлый и умный экранный помощник.") ?: ""

            if (autoTalkEnabled && screenReactEnabled && menuView == null &&
                acc != null && apiKey.isNotBlank() &&
                (provider == "Gemini" || provider == "OpenRouter")
            ) {
                val summary = acc.describeScreen()
                acc.captureScreenshotBase64 { b64 ->
                    thread {
                        val reaction = try {
                            AiClient.askScreenReaction(provider, model, apiKey, summary, b64, sysPrompt)
                        } catch (_: Exception) {
                            null
                        }
                        if (!reaction.isNullOrBlank()) {
                            handler.post {
                                if (!isTtsSpeaking && tts?.isSpeaking != true && !isReminderAlarmActive) {
                                    speak(reaction, 5000L)
                                }
                            }
                        }
                    }
                }
            }
            handler.postDelayed(this, 55000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        isRunning = true
        try {
            startForegroundNotification()
        } catch (e: Throwable) {
            CrashLogger.record(this, "startForegroundNotification", e)
            isRunning = false
            Toast.makeText(this, "Ошибка запуска сервиса: ${e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        autoTalkEnabled = prefs.getBoolean("auto_talk_enabled", true)
        screenReactEnabled = prefs.getBoolean("screen_react_enabled", true)
        notifReadEnabled = prefs.getBoolean("notif_read_enabled", true)
        wallBumpEnabled = prefs.getBoolean("wall_bump_enabled", true)
        AiClient.customEndpointUrl = prefs.getString("ai_custom_url", "") ?: ""
        AiClient.activeCharacterName = CharacterManager.getActiveCharacter(this)?.name.orEmpty()
        val sizeDp = prefs.getInt("mascot_size_dp", 68)
        val sizePx = (sizeDp * resources.displayMetrics.density).toInt().coerceAtLeast(48)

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
            setOnTouchListener { _, event -> handleTouch(event) }
        }
        try {
            applyIdleSprite()
        } catch (e: Throwable) {
            CrashLogger.record(this, "applyIdleSprite", e)
            mascotView.setImageResource(R.drawable.verity_mascot)
        }

        try {
            windowManager.addView(mascotView, mascotParams)
        } catch (e: Throwable) {
            CrashLogger.record(this, "windowManager.addView", e)
            isRunning = false
            Toast.makeText(this, "Не удалось показать Верити поверх окон: ${e.javaClass.simpleName}. Проверь разрешение «Поверх других окон»!", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }

        try {
            val filter = IntentFilter().apply {
                addAction(VerityNotificationListener.ACTION_INCOMING_MSG)
                addAction(ACTION_CHESS_EVENT)
                addAction(ACTION_THEME_CHANGED)
                addAction(ACTION_RETURN_FROM_CHAT)
            }
            ContextCompat.registerReceiver(
                this,
                notifReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (e: Throwable) {
            CrashLogger.record(this, "registerReceiver", e)
        }

        try { initTts() } catch (e: Throwable) { CrashLogger.record(this, "initTts", e) }
        if (autoTalkEnabled) {
            try {
                val activeName = CharacterManager.getActiveCharacter(this)?.name?.takeIf { it.isNotBlank() }
                speak(if (activeName != null) "Привет! Я $activeName!" else "Привет! Я Верити 4.7.1 — стекло, напоминания, свой голос и персонажи!", 3800L)
            } catch (e: Throwable) {
                CrashLogger.record(this, "initialSpeak", e)
            }
        }
        handler.postDelayed(idleTalkRunnable, 35000L)
        handler.postDelayed(screenReactionRunnable, 40000L)
        handler.postDelayed(batteryMonitorRunnable, 15000L)
        handler.postDelayed(reminderTickerRunnable, 3000L)
        handler.postDelayed(pinnedVisibilityRunnable, 1200L)
        handler.postDelayed(remoteSyncRunnable, 2000L)
        try { startIdleBlinkLoopIfNeeded() } catch (_: Throwable) {}
        handler.postDelayed(idleWalkRunnable, 2500L)
        VerityWidgetHelper.updateAllWidgets(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        autoTalkEnabled = prefs.getBoolean("auto_talk_enabled", true)
        screenReactEnabled = prefs.getBoolean("screen_react_enabled", true)
        notifReadEnabled = prefs.getBoolean("notif_read_enabled", true)
        wallBumpEnabled = prefs.getBoolean("wall_bump_enabled", true)
        val sizeDp = prefs.getInt("mascot_size_dp", 68)
        val sizePx = (sizeDp * resources.displayMetrics.density).toInt()
        if (::mascotView.isInitialized) {
            mascotParams.width = sizePx
            mascotParams.height = sizePx
            try { windowManager.updateViewLayout(mascotView, mascotParams) } catch (_: Exception) {}
        }
        if (intent?.action == ACTION_ASK_VOICE) {
            handler.post { startVoiceInput() }
        }
        return START_STICKY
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
                stopPhysics()
                stopMoveAnim()
                initialX = mascotParams.x
                initialY = mascotParams.y
                touchX = event.rawX
                touchY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                velX = 0f
                velY = 0f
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
                velX = event.rawX - lastRawX
                velY = event.rawY - lastRawY
                lastRawX = event.rawX
                lastRawY = event.rawY

                mascotParams.x = initialX + dx
                mascotParams.y = initialY + dy
                windowManager.updateViewLayout(mascotView, mascotParams)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!isDragging) {
                    if (isReminderAlarmActive) {
                        stopLoudReminderAlarm()
                        return true
                    }
                    if (autoTalkEnabled) {
                        speak(tapPhrases.random(), interrupt = true)
                    }
                    toggleMenu()
                } else {
                    val dm = resources.displayMetrics
                    val nearEdge = mascotParams.x < 60 || mascotParams.x > dm.widthPixels - mascotParams.width - 60
                    if (abs(velX) > 6f || abs(velY) > 6f || nearEdge) {
                        startPhysicsDrop(velX * 0.9f, velY * 0.9f)
                    }
                }
                return true
            }
        }
        return false
    }

    private fun startPhysicsDrop(startVx: Float, startVy: Float) {
        stopPhysics()
        stopMoveAnim()
        val dm = resources.displayMetrics
        val maxX = (dm.widthPixels - mascotParams.width).coerceAtLeast(0)
        val maxY = (dm.heightPixels - mascotParams.height - 80).coerceAtLeast(0)
        var vx = startVx
        var vy = startVy
        val gravity = 2.6f

        val runnable = object : Runnable {
            override fun run() {
                vy += gravity
                vx *= 0.95f
                var nx = mascotParams.x + vx.toInt()
                var ny = mascotParams.y + vy.toInt()

                val activeCharForWall = CharacterManager.getActiveCharacter(this@FloatingVerityService)
                val allowWallBump = if (activeCharForWall != null) activeCharForWall.wallBump else wallBumpEnabled

                var hitWallHard = false
                if (nx < 0) {
                    if (abs(vx) > 9f) hitWallHard = true
                    nx = 0
                    vx = if (allowWallBump) -vx * 0.6f else 0f
                } else if (nx > maxX) {
                    if (abs(vx) > 9f) hitWallHard = true
                    nx = maxX
                    vx = if (allowWallBump) -vx * 0.6f else 0f
                }

                if (ny >= maxY) {
                    ny = maxY
                    if (abs(vy) > 13f) hitWallHard = true
                    if (allowWallBump && abs(vy) > 7f) {
                        vy = -vy * 0.52f
                    } else {
                        mascotParams.x = nx
                        mascotParams.y = ny
                        try { windowManager.updateViewLayout(mascotView, mascotParams) } catch (_: Exception) {}
                        physicsRunnable = null
                        return
                    }
                } else if (ny < 40) {
                    if (abs(vy) > 9f) hitWallHard = true
                    ny = 40
                    vy = if (allowWallBump) -vy * 0.5f else 0f
                }
                if (hitWallHard && allowWallBump) {
                    val now = System.currentTimeMillis()
                    if (now - lastWallBumpTime > 1800L) {
                        lastWallBumpTime = now
                        wallBumpCount++
                        try {
                            if (wallBumpCount >= 2) {
                                MoodManager.setMood(this@FloatingVerityService, MoodManager.MOOD_ANGRY)
                            }
                            speak(wallBumpPhrases.random(), 2400L)
                        } catch (e: Throwable) {
                            CrashLogger.record(this@FloatingVerityService, "wallBump", e)
                        }
                    }
                }

                mascotParams.x = nx
                mascotParams.y = ny
                try { windowManager.updateViewLayout(mascotView, mascotParams) } catch (_: Exception) {}
                handler.postDelayed(this, 16L)
            }
        }
        physicsRunnable = runnable
        handler.post(runnable)
    }

    private fun stopPhysics() {
        physicsRunnable?.let { handler.removeCallbacks(it) }
        physicsRunnable = null
    }

    private fun stopMoveAnim() {
        moveAnimRunnable?.let { handler.removeCallbacks(it) }
        moveAnimRunnable = null
    }

    private fun animateMascotTo(targetX: Int, targetY: Int) {
        stopPhysics()
        stopMoveAnim()
        val dm = resources.displayMetrics
        val maxX = (dm.widthPixels - mascotParams.width).coerceAtLeast(0)
        val maxY = (dm.heightPixels - mascotParams.height - 40).coerceAtLeast(0)
        val tx = targetX.coerceIn(0, maxX)
        val ty = targetY.coerceIn(40, maxY)
        val startX = mascotParams.x
        val startY = mascotParams.y
        val steps = 22
        var cur = 0

        val runnable = object : Runnable {
            override fun run() {
                cur++
                val t = cur / steps.toFloat()
                val ease = 1f - (1f - t) * (1f - t)
                mascotParams.x = (startX + (tx - startX) * ease).toInt()
                mascotParams.y = (startY + (ty - startY) * ease).toInt()
                try { windowManager.updateViewLayout(mascotView, mascotParams) } catch (_: Exception) {}
                if (cur < steps) {
                    handler.postDelayed(this, 16L)
                } else {
                    moveAnimRunnable = null
                }
            }
        }
        moveAnimRunnable = runnable
        handler.post(runnable)
    }

    private fun orbitMascotAround(centerX: Int, centerY: Int, loops: Int = 2) {
        stopPhysics()
        stopMoveAnim()
        val dm = resources.displayMetrics
        val maxX = (dm.widthPixels - mascotParams.width).coerceAtLeast(0)
        val maxY = (dm.heightPixels - mascotParams.height - 40).coerceAtLeast(0)
        val radius = (90 * dm.density).toInt()
        val totalSteps = loops * 40
        var step = 0

        val runnable = object : Runnable {
            override fun run() {
                val angle = (step.toDouble() / 40.0) * 2.0 * PI
                val nx = (centerX - mascotParams.width / 2 + cos(angle) * radius).toInt().coerceIn(0, maxX)
                val ny = (centerY - mascotParams.height / 2 + sin(angle) * radius).toInt().coerceIn(40, maxY)
                mascotParams.x = nx
                mascotParams.y = ny
                try { windowManager.updateViewLayout(mascotView, mascotParams) } catch (_: Exception) {}
                step++
                if (step <= totalSteps) {
                    handler.postDelayed(this, 22L)
                } else {
                    moveAnimRunnable = null
                }
            }
        }
        moveAnimRunnable = runnable
        handler.post(runnable)
    }

    private fun initTts() {
        try {
            tts?.stop()
            try { fishPlayer?.stop() } catch (_: Exception) {}
        try { fishPlayer?.release() } catch (_: Exception) {}
        fishPlayer = null
        tts?.shutdown()
        } catch (_: Exception) {}
        ttsReady = false
        isTtsSpeaking = false
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                try {
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                } catch (_: Exception) {}
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        isTtsSpeaking = true
                    }
                    override fun onDone(utteranceId: String?) {
                        handler.post {
                            try {
                                val still = try { tts?.isSpeaking == true } catch (_: Throwable) { false }
                                if (!still) {
                                    isTtsSpeaking = false
                                    if (::mascotView.isInitialized && talkAnimRunnable == null) {
                                        applyIdleSprite()
                                    }
                                }
                            } catch (_: Throwable) {
                                isTtsSpeaking = false
                            }
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        isTtsSpeaking = false
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        isTtsSpeaking = false
                    }
                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        isTtsSpeaking = false
                    }
                })
                ttsReady = true
                handler.post {
                    if (pendingTtsQueue.isNotEmpty()) {
                        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
                        tts?.setPitch(prefs.getFloat("tts_pitch", 1.1f))
                        tts?.setSpeechRate(prefs.getFloat("tts_rate", 1.05f))
                        while (pendingTtsQueue.isNotEmpty()) {
                            val next = pendingTtsQueue.removeFirst()
                            enqueueTtsChunks(next, TextToSpeech.QUEUE_ADD)
                        }
                    }
                }
            }
        }
    }

    private fun enqueueTtsChunks(clean: String, initialMode: Int) {
        val engine = tts ?: return
        val maxLen = 3500
        var idx = 0
        var first = true
        while (idx < clean.length) {
            var end = (idx + maxLen).coerceAtMost(clean.length)
            if (end < clean.length) {
                val breakAt = clean.lastIndexOf(' ', end).takeIf { it > idx + 500 } ?: end
                end = breakAt
            }
            val chunk = clean.substring(idx, end).trim()
            if (chunk.isNotEmpty()) {
                val mode = if (first) initialMode else TextToSpeech.QUEUE_ADD
                val res = engine.speak(chunk, mode, null, "verity_utt_${System.nanoTime()}")
                if (res == TextToSpeech.ERROR) {
                    CrashLogger.record(this, "enqueueTtsChunks", IllegalStateException("TTS speak returned ERROR"))
                    return
                }
                first = false
            }
            idx = end
        }
    }

    private val batteryMonitorRunnable = object : Runnable {
        override fun run() {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val charging = bm.isCharging
            if (pct in 1..15 && !charging && !lowBatteryWarned) {
                lowBatteryWarned = true
                if (autoTalkEnabled) {
                    speak("Внимание! Осталось всего $pct% заряда! Пора подключить зарядку 🔋", 5000L)
                }
            } else if (pct > 20 || charging) {
                lowBatteryWarned = false
            }
            handler.postDelayed(this, 60000L)
        }
    }

    private fun getDeviceTelemetry(): String {
        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = if (bm.isCharging) "заряжается" else "от батареи"

        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val freeRamMb = memInfo.availMem / (1024 * 1024)
        val totalRamMb = memInfo.totalMem / (1024 * 1024)

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = (stat.availableBytes / (1024.0 * 1024.0 * 1024.0))
        val totalGb = (stat.totalBytes / (1024.0 * 1024.0 * 1024.0))

        return String.format(
            Locale.US,
            "Устройство: %s (Android %s), Батарея: %d%% (%s), ОЗУ: %d/%d МБ свободно, Память: %.1f/%.1f ГБ свободно",
            Build.MODEL, Build.VERSION.RELEASE, pct, charging, freeRamMb, totalRamMb, freeGb, totalGb
        )
    }

    private fun applyIdleSprite(moodOverride: String? = null) {
        if (!::mascotView.isInitialized) return
        val mood = moodOverride ?: MoodManager.getMood(this)
        val ch = CharacterManager.getActiveCharacter(this)
        if (ch != null) {
            val frame = ch.getAnimFrames(mood).firstOrNull()
                ?: ch.getAnimFrames("idle").firstOrNull()
            val bmp = frame?.let { ch.getBitmap(it) }
            if (bmp != null) {
                mascotView.setImageBitmap(bmp)
                return
            }
        }
        mascotView.setImageResource(MoodManager.getIdleDrawable(mood))
    }

    private val idleWalkRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            val ch = CharacterManager.getActiveCharacter(this@FloatingVerityService)
            if (ch != null && ch.canWalk && !isDragging && !isTalking && !isWalking && menuView == null && physicsRunnable == null) {
                val leftFrames = ch.getAnimFrames("walk_left").ifEmpty { ch.getAnimFrames("walk") }
                val rightFrames = ch.getAnimFrames("walk_right").ifEmpty { ch.getAnimFrames("walk") }
                if (leftFrames.isNotEmpty() || rightFrames.isNotEmpty()) {
                    val dm = resources.displayMetrics
                    val maxX = (dm.widthPixels - mascotParams.width - 16).coerceAtLeast(24)
                    val targetX = (24..maxX).random()
                    if (kotlin.math.abs(targetX - mascotParams.x) > 36) {
                        startAutonomousWalkTo(targetX, ch)
                    }
                }
            }
            handler.postDelayed(this, (3500L..6000L).random())
        }
    }

    private fun startAutonomousWalkTo(targetX: Int, ch: CustomCharacter) {
        walkAnimRunnable?.let { handler.removeCallbacks(it) }
        isWalking = true
        val startX = mascotParams.x
        val goingRight = targetX >= startX
        val frames = if (goingRight) {
            ch.getAnimFrames("walk_right").ifEmpty { ch.getAnimFrames("walk") }.ifEmpty { ch.getAnimFrames("walk_left") }
        } else {
            ch.getAnimFrames("walk_left").ifEmpty { ch.getAnimFrames("walk") }.ifEmpty { ch.getAnimFrames("walk_right") }
        }
        val stepPx = 10
        var frameIdx = 0
        var lastFrameAt = 0L

        val stepper = object : Runnable {
            override fun run() {
                if (!isRunning || isDragging || isTalking || menuView != null) {
                    isWalking = false
                    walkAnimRunnable = null
                    applyIdleSprite()
                    return
                }
                val diff = targetX - mascotParams.x
                if (kotlin.math.abs(diff) <= stepPx) {
                    mascotParams.x = targetX
                    try { windowManager.updateViewLayout(mascotView, mascotParams) } catch (_: Exception) {}
                    isWalking = false
                    walkAnimRunnable = null
                    applyIdleSprite()
                    return
                }
                mascotParams.x += if (diff > 0) stepPx else -stepPx
                try { windowManager.updateViewLayout(mascotView, mascotParams) } catch (_: Exception) {}
                val now = System.currentTimeMillis()
                if (frames.isNotEmpty() && now - lastFrameAt >= ch.walkFrameMs) {
                    lastFrameAt = now
                    val bmp = ch.getBitmap(frames[frameIdx % frames.size])
                    if (bmp != null && ::mascotView.isInitialized) {
                        mascotView.setImageBitmap(bmp)
                    }
                    frameIdx++
                }
                handler.postDelayed(this, 32L)
            }
        }
        walkAnimRunnable = stepper
        handler.post(stepper)
    }

    private fun startIdleBlinkLoopIfNeeded() {
        blinkAnimRunnable?.let { handler.removeCallbacks(it) }
        val ch = CharacterManager.getActiveCharacter(this) ?: return
        val blinkFrames = ch.getAnimFrames("blink")
        val idleFrames = ch.getAnimFrames("idle")
        if (blinkFrames.isEmpty() || idleFrames.isEmpty()) return

        val loop = object : Runnable {
            override fun run() {
                if (!isRunning) return
                val active = CharacterManager.getActiveCharacter(this@FloatingVerityService)
                if (active == null || !active.hasAnim("blink")) return
                if (!isTalking && !isWalking && !isTtsSpeaking && !isFishPlaying && menuView == null) {
                    val blinkBmp = active.getAnimFrames("blink").firstOrNull()?.let { active.getBitmap(it) }
                    if (blinkBmp != null && ::mascotView.isInitialized) {
                        mascotView.setImageBitmap(blinkBmp)
                        handler.postDelayed({
                            if (!isTalking && !isWalking) applyIdleSprite()
                        }, active.blinkDurationMs)
                    }
                }
                handler.postDelayed(this, active.blinkIntervalMs)
            }
        }
        blinkAnimRunnable = loop
        handler.postDelayed(loop, ch.blinkIntervalMs)
    }

    private fun resolveFishConfig(): Triple<String, String, String>? {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val ch = CharacterManager.getActiveCharacter(this)
        val useFish = prefs.getString("voice_engine", "tts") == "fish" ||
            (ch != null && ch.fishApiKey.isNotBlank() && ch.fishVoiceId.isNotBlank())
        if (!useFish) return null
        val key = ch?.fishApiKey?.takeIf { it.isNotBlank() } ?: prefs.getString("fish_api_key", "")?.trim().orEmpty()
        val voiceId = ch?.fishVoiceId?.takeIf { it.isNotBlank() } ?: prefs.getString("fish_voice_id", "")?.trim().orEmpty()
        val model = ch?.fishModel?.takeIf { it.isNotBlank() } ?: prefs.getString("fish_model", "s3-pro-free")?.trim().orEmpty().ifBlank { "s3-pro-free" }
        if (key.isBlank()) return null
        return Triple(key, model, voiceId)
    }

    private fun enqueueFishAudio(cleanText: String, interrupt: Boolean) {
        if (interrupt) {
            fishAudioQueue.clear()
            try { fishPlayer?.stop() } catch (_: Exception) {}
            try { fishPlayer?.release() } catch (_: Exception) {}
            fishPlayer = null
            isFishPlaying = false
            isTtsSpeaking = false
        }
        fishAudioQueue.addLast(cleanText)
        drainFishAudioQueue()
    }

    private fun drainFishAudioQueue() {
        if (isFishPlaying || isFishFetching || fishAudioQueue.isEmpty()) return
        val cfg = resolveFishConfig() ?: run {
            while (fishAudioQueue.isNotEmpty()) {
                enqueueFallbackAndroidTts(fishAudioQueue.removeFirst(), false)
            }
            return
        }
        val nextText = fishAudioQueue.removeFirst()
        isFishFetching = true
        isTtsSpeaking = true
        thread {
            val mp3File = FishAudioClient.synthesizeToFile(this, cfg.first, cfg.second, cfg.third, nextText)
            handler.post {
                isFishFetching = false
                if (mp3File == null || !isRunning) {
                    mp3File?.delete()
                    enqueueFallbackAndroidTts(nextText, false)
                    drainFishAudioQueue()
                    return@post
                }
                playFishMp3(mp3File)
            }
        }
    }

    private fun playFishMp3(file: File) {
        try {
            fishPlayer?.release()
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener { mp ->
                    isFishPlaying = false
                    isTtsSpeaking = false
                    try { mp.release() } catch (_: Exception) {}
                    if (fishPlayer === mp) fishPlayer = null
                    file.delete()
                    if (talkAnimRunnable == null) applyIdleSprite()
                    drainFishAudioQueue()
                }
                setOnErrorListener { mp, _, _ ->
                    isFishPlaying = false
                    isTtsSpeaking = false
                    try { mp.release() } catch (_: Exception) {}
                    if (fishPlayer === mp) fishPlayer = null
                    file.delete()
                    drainFishAudioQueue()
                    true
                }
                prepare()
                start()
            }
            fishPlayer = player
            isFishPlaying = true
            isTtsSpeaking = true
        } catch (_: Exception) {
            isFishPlaying = false
            isTtsSpeaking = false
            file.delete()
            drainFishAudioQueue()
        }
    }

    private fun enqueueFallbackAndroidTts(clean: String, interrupt: Boolean) {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        if (!ttsReady || tts == null) {
            if (interrupt) pendingTtsQueue.clear()
            pendingTtsQueue.addLast(clean)
        } else {
            tts?.setPitch(prefs.getFloat("tts_pitch", 1.1f))
            tts?.setSpeechRate(prefs.getFloat("tts_rate", 1.05f))
            val mode = if (interrupt) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            enqueueTtsChunks(clean, mode)
        }
    }

    private fun speak(text: String, durationMs: Long = -1L, interrupt: Boolean = false) {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val clean = text.replace(Regex("""[^\p{L}\p{N}\p{P}\p{Z}]"""), "").trim()
        val baseMs = if (durationMs > 0L) durationMs else prefs.getInt("bubble_duration_sec", 8) * 1000L
        val minReadMs = (clean.length * 80L).coerceIn(4000L, 45000L)
        val actualMs = maxOf(baseMs, minReadMs)
        startTalkingAnimation(text)
        showSpeechBubble(text, actualMs)
        if (prefs.getBoolean("tts_enabled", true) && clean.isNotBlank()) {
            if (resolveFishConfig() != null) {
                enqueueFishAudio(clean, interrupt)
            } else {
                enqueueFallbackAndroidTts(clean, interrupt)
            }
        }
    }

    private fun startTalkingAnimation(text: String) {
        talkAnimRunnable?.let { handler.removeCallbacks(it) }
        val words = text.trim().split(Regex("""\s+""")).size.coerceAtLeast(1)
        val totalToggles = (words * 4).coerceIn(6, 48)
        var step = 0
        isTalking = true

        val mood = MoodManager.getMood(this)
        val ch = CharacterManager.getActiveCharacter(this)
        val idleRes = MoodManager.getIdleDrawable(mood)
        val talkRes = MoodManager.getTalkDrawable(mood)
        val frameDelay = ch?.talkFrameMs ?: 130L

        val runnable = object : Runnable {
            override fun run() {
                if (step >= totalToggles) {
                    isTalking = false
                    talkAnimRunnable = null
                    applyIdleSprite()
                    return
                }
                if (ch != null) {
                    val talkFrames = ch.getAnimFrames("talk")
                    val idleFrames = ch.getAnimFrames(mood).ifEmpty { ch.getAnimFrames("idle") }
                    val useName = if (step % 2 == 0 && talkFrames.isNotEmpty()) {
                        talkFrames[(step / 2) % talkFrames.size]
                    } else {
                        idleFrames.firstOrNull()
                    }
                    val bmp = useName?.let { ch.getBitmap(it) }
                    if (bmp != null && ::mascotView.isInitialized) {
                        mascotView.setImageBitmap(bmp)
                    } else if (::mascotView.isInitialized) {
                        mascotView.setImageResource(if (step % 2 == 0) talkRes else idleRes)
                    }
                } else if (::mascotView.isInitialized) {
                    mascotView.setImageResource(if (step % 2 == 0) talkRes else idleRes)
                }
                step++
                handler.postDelayed(this, frameDelay)
            }
        }
        talkAnimRunnable = runnable
        handler.post(runnable)
    }

    private fun showSpeechBubble(text: String, durationMs: Long = 4000L) {
        try {
            showSpeechBubbleSafe(text, durationMs)
        } catch (e: Throwable) {
            CrashLogger.record(this, "showSpeechBubble", e)
        }
    }

    private fun showSpeechBubbleSafe(text: String, durationMs: Long = 4000L) {
        hideSpeechBubble()
        val d = resources.displayMetrics.density
        val curMood = MoodManager.getMood(this)
        val bg = if (isReminderAlarmActive) {
            GradientDrawable().apply {
                setColor(Color.parseColor("#F07F1D1D"))
                cornerRadius = 22f * d
                setStroke((1.5f * d).toInt().coerceAtLeast(2), Color.WHITE)
            }
        } else {
            val strokeCol = Color.parseColor(MoodManager.getColorHex(curMood))
            GradientDrawable().apply {
                setColor(Color.parseColor("#E80B101D"))
                cornerRadius = 22f * d
                setStroke((1.3f * d).toInt().coerceAtLeast(2), Color.argb(140, Color.red(strokeCol), Color.green(strokeCol), Color.blue(strokeCol)))
            }
        }
        val bubble = TextView(this).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(Color.WHITE)
            background = bg
            setPadding(24, 14, 24, 14)
            maxWidth = (240 * resources.displayMetrics.density).toInt()
            setOnClickListener { hideSpeechBubble() }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = mascotParams.x.coerceAtLeast(16)
            y = (mascotParams.y - 120).coerceAtLeast(36)
        }
        bubbleView = bubble
        try { windowManager.addView(bubble, params) } catch (_: Exception) { return }
        val hideTask = Runnable { hideSpeechBubble() }
        hideBubbleRunnable = hideTask
        handler.postDelayed(hideTask, durationMs)
    }

    private fun hideSpeechBubble() {
        hideBubbleRunnable?.let { handler.removeCallbacks(it) }
        hideBubbleRunnable = null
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

        val density = resources.displayMetrics.density
        val curMood = MoodManager.getMood(this)
        val curTheme = MoodManager.getThemeColor(this)
        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor(MoodManager.getGlassMenuBgTopHex(curTheme)),
                Color.parseColor(MoodManager.getGlassMenuBgBottomHex(curTheme))
            )
        ).apply {
            cornerRadius = 26f * density
            setStroke((1.35f * density).toInt().coerceAtLeast(2), Color.parseColor(MoodManager.getGlassStrokeHex(curTheme)))
        }

        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (14 * density).toInt())
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "✨ Верити 4.5 • ${MoodManager.getLabel(curMood)}"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(this).apply {
            text = "✕"
            textSize = 16f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(12, 4, 8, 4)
            setOnClickListener { closeMenu() }
        }
        headerRow.addView(title)
        headerRow.addView(closeBtn)
        menu.addView(headerRow)

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
        }
        val aiInput = EditText(this).apply {
            hint = "Напиши команду..."
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            background = MoodManager.makeGlassButton(curTheme, density, 99f)
            setPadding((14 * density).toInt(), (9 * density).toInt(), (14 * density).toInt(), (9 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val micBtn = Button(this).apply {
            text = "🎙️"
            textSize = 13f
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(curTheme, density, 99f)
            layoutParams = LinearLayout.LayoutParams((38 * density).toInt(), (38 * density).toInt()).apply {
                leftMargin = (6 * density).toInt()
            }
            setOnClickListener {
                closeMenu()
                startVoiceInput()
            }
        }
        val sendBtn = Button(this).apply {
            text = "➤"
            textSize = 14f
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(curTheme, density, 99f, highlight = true)
            layoutParams = LinearLayout.LayoutParams((38 * density).toInt(), (38 * density).toInt()).apply {
                leftMargin = (6 * density).toInt()
            }
            setOnClickListener {
                val query = aiInput.text.toString().trim()
                if (query.isNotEmpty()) {
                    aiInput.setText("")
                    closeMenu()
                    handleAiCommand(query)
                }
            }
        }
        inputRow.addView(aiInput)
        inputRow.addView(micBtn)
        inputRow.addView(sendBtn)
        menu.addView(inputRow)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(makeChip("👁️ Экран") {
            closeMenu()
            handleAiCommand("Помоги с задачей на экране")
        })
        row1.addView(makeChip("🎨 Рисовать") {
            closeMenu()
            handleAiCommand("Нарисуй красивый рисунок")
        })
        menu.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (6 * density).toInt(), 0, 0)
        }
        row2.addView(makeChip("🎮 Игры") {
            startActivity(Intent(this, GamesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closeMenu()
        })
        row2.addView(makeChip("⏰ Напомнить") {
            closeMenu()
            startActivity(Intent(this, MainActivity::class.java).putExtra("open_reminders", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        menu.addView(row2)

        val row3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (6 * density).toInt(), 0, 0)
        }
        row3.addView(makeChip("⚡ Сценарии") {
            closeMenu()
            runScenario("morning")
        })
        row3.addView(makeChip("⚙️ Настройки") {
            startActivity(Intent(this, MainActivity::class.java).putExtra("open_settings", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closeMenu()
        })
        menu.addView(row3)

        val row4 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (6 * density).toInt(), 0, 0)
        }
        row4.addView(makeChip(if (torchOn) "🔦 Вкл" else "🔦 Свет") { toggleFlashlight(); closeMenu() })
        row4.addView(makeChip(if (autoTalkEnabled) "💬 Болтает" else "💬 Тихо") {
            autoTalkEnabled = !autoTalkEnabled
            getSharedPreferences("verity_prefs", MODE_PRIVATE).edit()
                .putBoolean("auto_talk_enabled", autoTalkEnabled)
                .apply()
            speak(if (autoTalkEnabled) "Буду болтать!" else "Окей, отвечаю только по делу", 2400L)
            closeMenu()
        })
        row4.addView(makeChip("❌ Убрать", "#FCA5A5") { stopSelf() })
        menu.addView(row4)

        val menuW = (272 * density).toInt()
        val dm = resources.displayMetrics
        val px = mascotParams.x.coerceIn(12, (dm.widthPixels - menuW - 12).coerceAtLeast(12))
        val py = if (mascotParams.y + mascotParams.height + 440 < dm.heightPixels) {
            mascotParams.y + mascotParams.height + 12
        } else {
            (mascotParams.y - 440).coerceAtLeast(40)
        }

        val menuFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        } else {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }
        val params = WindowManager.LayoutParams(
            menuW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            menuFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = px
            y = py
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                blurBehindRadius = (18f * density).toInt().coerceIn(16, 48)
            }
        }

        menuView = menu
        windowManager.addView(menu, params)
    }

    private fun makeChip(label: String, fgHex: String = "#FFFFFF", onClick: () -> Unit): Button {
        val density = resources.displayMetrics.density
        val curTheme = MoodManager.getThemeColor(this)
        return Button(this).apply {
            text = label
            textSize = 11.5f
            isAllCaps = false
            setTextColor(Color.parseColor(fgHex))
            background = MoodManager.makeGlassButton(curTheme, density, 99f)
            setPadding((6 * density).toInt(), (9 * density).toInt(), (6 * density).toInt(), (9 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = (3 * density).toInt()
                rightMargin = (3 * density).toInt()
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

    private fun startVoiceInput() {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            speak("Выдайте разрешение на микрофон в настройках!", 5000L)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("Голосовой ввод недоступен на устройстве", 4000L)
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { speak("Слушаю... 🎙️", 4000L) }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) { speak("Не расслышала, попробуй ещё раз", 3500L) }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) handleAiCommand(text)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
        }
        speechRecognizer?.startListening(intent)
    }

    private fun handleAiCommand(query: String) {
        val ql = query.lowercase(Locale.getDefault()).trim()
        val acc = VerityAccessibilityService.instance

        if (MoodManager.isKindMessage(ql)) {
            val cur = MoodManager.getMood(this)
            if (cur == MoodManager.MOOD_ANGRY || cur == MoodManager.MOOD_SAD) {
                MoodManager.setMood(this, MoodManager.MOOD_HAPPY)
                mascotView.setImageResource(MoodManager.getIdleDrawable(MoodManager.MOOD_HAPPY))
                wallBumpCount = 0
                speak("Спасибо! Ты меня правда подбодрил 😊", 3500L)
                return
            }
        }

        if (MoodManager.isInsultText(ql)) {
            MoodManager.setMood(this, MoodManager.MOOD_SAD)
            mascotView.setImageResource(MoodManager.getIdleDrawable(MoodManager.MOOD_SAD))
            speak("Обидно вообще-то... Я теперь грустный и не хочу тебе помогать 😢", 4500L)
            return
        }

        if (MoodManager.getMood(this) == MoodManager.MOOD_SAD && !ql.contains("игр") && !ql.contains("напомни")) {
            if ((0..9).random() < 5) {
                val sulk = listOf(
                    "Не буду отвечать... ты меня обидел 😢",
                    "Мне грустно, сам разбирайся 😔",
                    "Не хочу отвечать, сначала подбодри меня или поиграй со мной!"
                )
                speak(sulk.random(), 4000L)
                return
            }
        }

        // Точное время напоминания в формате ЧЧ:ММ (например: "напомни в 09:00 больница")
        val clockMatch = Regex("""(\b\d{1,2}:\d{2}\b)""").find(ql)
        if ((ql.contains("напомни") || ql.contains("будильник")) && clockMatch != null) {
            val timeStr = clockMatch.groupValues[1].let {
                val p = it.split(":")
                "%02d:%02d".format(p[0].toIntOrNull()?.coerceIn(0, 23) ?: 9, p[1].toIntOrNull()?.coerceIn(0, 59) ?: 0)
            }
            val label = query.replace(Regex("""(?i)(напомни|поставь|напоминание|будильник|в\s*\d{1,2}:\d{2}|\d{1,2}:\d{2}|:)"""), "").trim().ifBlank { "Напоминание!" }
            saveClockReminder(timeStr, label)
            speak("⏰ Записала напоминание на $timeStr: «$label». В это время разбужу тебя на всю громкость!", 4500L)
            return
        }

        if (ql.contains("напомни") || ql.contains("таймер")) {
            val numMatch = Regex("(\\d+)").find(ql)
            if (numMatch != null) {
                val n = numMatch.groupValues[1].toLongOrNull() ?: 1L
                val isMin = ql.contains("мин")
                val isHour = ql.contains("час")
                val secs = when {
                    isHour -> n * 3600L
                    isMin -> n * 60L
                    else -> n
                }.coerceIn(1L, 86400L)
                val label = query.replace(Regex("(?i)(напомни|поставь таймер|таймер|через|на|\\d+\\s*(сек[а-я]*|мин[а-я]*|час[а-я]*))"), "").trim().ifBlank { "Время вышло!" }
                scheduleReminder(secs, label)
                return
            }
        }

        if (ql.contains("конспект")) {
            summarizeScreenToNotes()
            return
        }

        if (ql.contains("помоги с задачей") || ql.contains("реши задачу") || ql.contains("объясни экран")) {
            helpWithScreen()
            return
        }

        if (ql.contains("режим сна") || ql == "сон") {
            runScenario("sleep")
            return
        }
        if (ql.contains("утренний брифинг") || ql.contains("брифинг")) {
            runScenario("morning")
            return
        }

        if (ql.contains("останься в этом чате") || ql.contains("останься в чате") || (ql.contains("выйду") && (ql.contains("поговори") || ql.contains("пообщайся")))) {
            enterStayInChatMode("", query)
            return
        }

        if (ql.contains("стоп") || ql.contains("хватит") || ql.contains("остановись")) {
            isAutoChatReplyActive = false
            isSpriteLeftInChat = false
            getSharedPreferences("verity_prefs", MODE_PRIVATE).edit()
                .putBoolean("pinned_chat_sprite_hidden", false)
                .apply()
            if (::mascotView.isInitialized) mascotView.visibility = View.VISIBLE
            var stopped = false
            if (autoScrollRunnable != null) {
                stopAutoScroll()
        stopChatDialogue()
                stopped = true
            }
            if (isChatDialogueActive) {
                stopChatDialogue()
                stopped = true
            }
            if (stopped) {
                speak("Остановилась!", 2200L, interrupt = true)
                return
            }
        }

        // Автономное общение в открытом чате (до 10 сообщений: ответить -> прочитать -> ответить...)
        if (ql.contains("пообщайся") || ql.contains("поговори с ним") || ql.contains("поговори с ней") ||
            ql.contains("попереписывайся") || ql.contains("поболтай с ним") || ql.contains("поболтай с ней")
        ) {
            if (acc == null) {
                speak("Включи Спец. возможности чтобы я могла читать и отправлять сообщения!", 4000L)
                return
            }
            startChatDialogueLoop(query, 10)
            return
        }

        // Быстрый прямой ответ на сообщение: "ответь Ване всё норм" или "ответь ему привет"
        val replyHimRegex = Regex("""^(?:ответь|напиши)\s+ему\s+(.+)$""", RegexOption.IGNORE_CASE)
        val replyHimMatch = replyHimRegex.find(query.trim())
        if (replyHimMatch != null && lastNotifSender.isNotBlank()) {
            val msg = replyHimMatch.groupValues[1].trim().trim('"', '«', '»', '\'')
            val ok = VerityNotificationListener.replyToSender(lastNotifSender, msg)
            speak(if (ok) "Отправила ответ для $lastNotifSender: «$msg» ✅" else "Не удалось ответить — включи доступ к уведомлениям", 3500L)
            return
        }
        val replyNamedRegex = Regex("""^(?:ответь|напиши)\s+([^\s,:]+)\s+(.+)$""", RegexOption.IGNORE_CASE)
        val replyNamedMatch = replyNamedRegex.find(query.trim())
        if (replyNamedMatch != null) {
            val who = replyNamedMatch.groupValues[1].trim()
            val whoLow = who.lowercase(Locale.getDefault())
            val reserved = setOf("и", "в", "на", "тут", "сюда", "сейчас", "ему", "ей", "им", "чат", "вчат")
            if (whoLow !in reserved) {
                val msg = replyNamedMatch.groupValues[2].trim().trim('"', '«', '»', '\'')
                if (VerityNotificationListener.replyToSender(who, msg)) {
                    speak("Ответила $who: «$msg» ✅", 3500L)
                    return
                }
            }
        }

        speak("Думаю...", 2000L)
        runAgentLoop(query, step = 0, history = mutableListOf())
    }

    private fun runAgentLoop(query: String, step: Int, history: MutableList<String>) {
        if (step >= MAX_AGENT_STEPS) {
            speak("Выполнила $MAX_AGENT_STEPS шагов! Если нужно ещё — скажи.", 4000L)
            return
        }
        val acc = VerityAccessibilityService.instance
        val telemetry = getDeviceTelemetry()
        val screenSummary = telemetry + "\n" + acc?.describeScreen().orEmpty()

        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val provider = prefs.getString("ai_provider", "Gemini") ?: "Gemini"
        val model = prefs.getString("ai_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        val apiKey = prefs.getString("ai_key", "") ?: ""
        val sysPrompt = prefs.getString("ai_prompt", "Ты Верити — весёлый и умный экранный помощник.") ?: ""
        val memoryText = prefs.getString("verity_memory", "") ?: ""

        val sendRequest: (String?) -> Unit = { screenshotB64 ->
            thread {
                val res = try {
                    val freeDraw = prefs.getBoolean("ai_free_draw", false)
                    AiClient.ask(provider, model, apiKey, query, sysPrompt, screenSummary, screenshotB64, history, memoryText, MoodManager.getMood(this@FloatingVerityService), freeDraw)
                } catch (e: Exception) {
                    AiResult("Ошибка сети: ${e.message}", done = true)
                }
                handler.post {
                    val targetMood = when {
                        MoodManager.isRoastText(res.replyText) -> MoodManager.MOOD_COOL
                        !res.mood.isNullOrBlank() -> MoodManager.normalize(res.mood)
                        else -> null
                    }
                    if (targetMood != null) {
                        MoodManager.setMood(this@FloatingVerityService, targetMood)
                    }
                    if (res.replyText.isNotBlank()) {
                        speak(res.replyText)
                    }
                    if (res.actions.length() > 0) {
                        executeActionsSequentially(res.actions, 0, history) {
                            if (!res.done && step + 1 < MAX_AGENT_STEPS) {
                                handler.postDelayed({ runAgentLoop(query, step + 1, history) }, 650L)
                            }
                        }
                    }
                }
            }
        }

        if (acc != null && (provider == "Gemini" || provider == "OpenRouter")) {
            acc.captureScreenshotBase64 { b64 -> sendRequest(b64) }
        } else {
            sendRequest(null)
        }
    }

    private fun executeActionsSequentially(
        actions: JSONArray,
        index: Int,
        history: MutableList<String>,
        onFinished: () -> Unit
    ) {
        if (index >= actions.length()) {
            onFinished()
            return
        }
        val act = actions.optJSONObject(index)
        if (act == null) {
            executeActionsSequentially(actions, index + 1, history, onFinished)
            return
        }
        val delayAfter = executeSingleAction(act, history)
        handler.postDelayed({
            executeActionsSequentially(actions, index + 1, history, onFinished)
        }, delayAfter)
    }

    private fun executeSingleAction(act: JSONObject, history: MutableList<String>): Long {
        val acc = VerityAccessibilityService.instance
        val type = act.optString("type")
        history.add("$type: ${act.toString().take(90)}")
        return when (type) {
            "open_app" -> {
                openAppByName(act.optString("name"))
                1100L
            }
            "flashlight" -> {
                val wantOn = act.optBoolean("on", !torchOn)
                if (wantOn != torchOn) toggleFlashlight()
                300L
            }
            "tap" -> {
                val target = act.optString("target")
                val tx = act.optInt("x", 0)
                val ty = act.optInt("y", 0)
                val norm = act.optBoolean("norm", tx in 1..1000 && ty in 1..1000)
                acc?.tapTarget(target, tx, ty, norm)
                450L
            }
            "long_press" -> {
                val target = act.optString("target")
                val tx = act.optInt("x", 500)
                val ty = act.optInt("y", 500)
                val dur = act.optLong("duration_ms", 1500L)
                val norm = act.optBoolean("norm", tx in 1..1000 && ty in 1..1000)
                acc?.longPress(target, tx, ty, dur, norm)
                dur.coerceIn(300L, 60000L) + 200L
            }
            "swipe" -> {
                val x1 = act.optDouble("x1", 500.0).toFloat()
                val y1 = act.optDouble("y1", 800.0).toFloat()
                val x2 = act.optDouble("x2", 500.0).toFloat()
                val y2 = act.optDouble("y2", 250.0).toFloat()
                val dur = act.optLong("duration_ms", 350L)
                val norm = act.optBoolean("norm", true)
                acc?.swipe(x1, y1, x2, y2, dur, norm)
                450L
            }
            "scroll" -> {
                acc?.scrollDirection(act.optString("direction", "down"))
                500L
            }
            "type" -> {
                val txt = act.optString("text")
                val submit = act.optBoolean("submit", false)
                if (txt.isNotEmpty()) acc?.typeText(txt, submit)
                if (submit) 800L else 450L
            }
            "press_enter" -> {
                acc?.pressEnter()
                650L
            }
            "global" -> {
                acc?.performGlobal(act.optString("action", "back"))
                450L
            }
            "wait" -> {
                act.optLong("ms", 1200L).coerceIn(100L, 10000L)
            }
            "draw" -> {
                val shape = act.optString("shape", "house")
                val norm = act.optBoolean("norm", true)
                val strokesJson = act.optJSONArray("strokes")
                val strokesList: List<List<Pair<Float, Float>>>? = if (strokesJson != null) {
                    (0 until strokesJson.length()).mapNotNull { sIdx ->
                        val poly = strokesJson.optJSONArray(sIdx) ?: return@mapNotNull null
                        (0 until poly.length()).mapNotNull { pIdx ->
                            val pt = poly.optJSONArray(pIdx)
                            if (pt != null && pt.length() >= 2) {
                                Pair(pt.optDouble(0).toFloat(), pt.optDouble(1).toFloat())
                            } else null
                        }
                    }
                } else {
                    val ptsArr = act.optJSONArray("points")
                    if (ptsArr != null) {
                        val single = (0 until ptsArr.length()).mapNotNull { idx ->
                            val p = ptsArr.optJSONArray(idx)
                            if (p != null && p.length() >= 2) {
                                Pair(p.optDouble(0).toFloat(), p.optDouble(1).toFloat())
                            } else null
                        }
                        listOf(single)
                    } else null
                }
                acc?.drawShape(shape, strokesList, norm)
                2600L
            }
            "reply_notif" -> {
                val sender = act.optString("sender").ifBlank { lastNotifSender }
                val text = act.optString("text")
                val ok = VerityNotificationListener.replyToSender(sender, text)
                if (!ok) {
                    speak("Не нашла чат для ответа «$sender». Проверь доступ к уведомлениям.", 3500L)
                }
                400L
            }
            "stay_in_chat" -> {
                val sender = act.optString("sender", "")
                val topic = act.optString("topic", "")
                handler.post { enterStayInChatMode(sender, topic) }
                300L
            }
            "chat_dialogue" -> {
                val turns = act.optInt("max_turns", 10).coerceIn(1, 100)
                val topic = act.optString("topic", "")
                handler.post { startChatDialogueLoop(topic, turns) }
                400L
            }
            "translate_screen" -> {
                handler.post {
                    runAgentLoop("Переведи весь текст с текущего экрана на русский язык, кратко и понятно.", MAX_AGENT_STEPS - 1, mutableListOf())
                }
                400L
            }
            "auto_scroll" -> {
                val intervalSec = act.optInt("interval_sec", 0)
                if (intervalSec > 0) {
                    startAutoScroll(intervalSec.coerceIn(2, 60) * 1000L)
                } else {
                    stopAutoScroll()
                }
                300L
            }
            "remember" -> {
                val fact = act.optString("fact").trim()
                if (fact.isNotEmpty()) {
                    val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
                    val cur = prefs.getString("verity_memory", "") ?: ""
                    if (!cur.contains(fact, ignoreCase = true)) {
                        val updated = if (cur.isBlank()) "• $fact" else "$cur\n• $fact"
                        prefs.edit().putString("verity_memory", updated.takeLast(2000)).apply()
                    }
                }
                250L
            }
            "volume" -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                when (act.optString("dir", "up")) {
                    "up" -> am.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    "down" -> am.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    "mute" -> am.adjustVolume(AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                }
                300L
            }
            "media" -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val code = when (act.optString("cmd", "play_pause")) {
                    "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                    "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                }
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                300L
            }
            "self" -> {
                val dm = resources.displayMetrics
                when (act.optString("cmd")) {
                    "move_to", "move" -> {
                        val corner = act.optString("corner", "")
                        val (tx, ty) = when (corner) {
                            "top_left" -> Pair(24, 90)
                            "top_right" -> Pair(dm.widthPixels - mascotParams.width - 24, 90)
                            "bottom_left" -> Pair(24, dm.heightPixels - mascotParams.height - 120)
                            "bottom_right" -> Pair(dm.widthPixels - mascotParams.width - 24, dm.heightPixels - mascotParams.height - 120)
                            "center" -> Pair((dm.widthPixels - mascotParams.width) / 2, (dm.heightPixels - mascotParams.height) / 2)
                            else -> {
                                val nx = act.optDouble("x", 650.0)
                                val ny = act.optDouble("y", 300.0)
                                val norm = act.optBoolean("norm", true)
                                val px = if (norm) (nx / 1000.0 * dm.widthPixels).toInt() else nx.toInt()
                                val py = if (norm) (ny / 1000.0 * dm.heightPixels).toInt() else ny.toInt()
                                Pair(px, py)
                            }
                        }
                        animateMascotTo(tx, ty)
                    }
                    "orbit" -> {
                        val target = act.optString("target")
                        val loops = act.optInt("loops", 2).coerceIn(1, 5)
                        val center = acc?.findNodeCenter(target)
                        if (center != null) {
                            orbitMascotAround(center.first, center.second, loops)
                        } else {
                            speak("Не нашла «$target» на экране, чтобы покружиться", 3000L)
                        }
                    }
                    "bounce" -> startPhysicsDrop(8f, -26f)
                    "hide" -> stopSelf()
                    "autotalk_on" -> {
                        autoTalkEnabled = true
                        getSharedPreferences("verity_prefs", MODE_PRIVATE).edit().putBoolean("auto_talk_enabled", true).apply()
                    }
                    "autotalk_off" -> {
                        autoTalkEnabled = false
                        getSharedPreferences("verity_prefs", MODE_PRIVATE).edit().putBoolean("auto_talk_enabled", false).apply()
                    }
                    "chess" -> startActivity(Intent(this, ChessActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                450L
            }
            "reminder" -> {
                val timeStr = act.optString("time", "").trim()
                val txt = act.optString("text", "Напоминание!")
                if (timeStr.matches(Regex("\\d{1,2}:\\d{2}"))) {
                    val p = timeStr.split(":")
                    val normTime = "%02d:%02d".format(p[0].toIntOrNull()?.coerceIn(0, 23) ?: 9, p[1].toIntOrNull()?.coerceIn(0, 59) ?: 0)
                    saveClockReminder(normTime, txt)
                } else {
                    val secs = act.optLong("seconds", 60L).coerceIn(1L, 86400L)
                    scheduleReminder(secs, txt)
                }
                300L
            }
            "save_note" -> {
                val title = act.optString("title", "Конспект")
                val txt = act.optString("text", "")
                if (txt.isNotBlank()) saveNoteItem(title, txt)
                300L
            }
            "explain_screen" -> {
                helpWithScreen()
                400L
            }
            "scenario" -> {
                runScenario(act.optString("name", "morning"))
                400L
            }
            else -> 200L
        }
    }

    private fun startAutoScroll(intervalMs: Long) {
        stopAutoScroll()
        val runnable = object : Runnable {
            override fun run() {
                VerityAccessibilityService.instance?.scrollDirection("down")
                handler.postDelayed(this, intervalMs)
            }
        }
        autoScrollRunnable = runnable
        handler.postDelayed(runnable, intervalMs)
    }

    private fun stopAutoScroll() {
        autoScrollRunnable?.let { handler.removeCallbacks(it) }
        autoScrollRunnable = null
    }

    private fun openAppByName(name: String) {
        if (name.isBlank()) return
        val pm = packageManager
        val apps = pm.getInstalledApplications(0)
        val match = apps.firstOrNull {
            val label = pm.getApplicationLabel(it).toString()
            label.contains(name, ignoreCase = true)
        }
        val intent = match?.let { pm.getLaunchIntentForPackage(it.packageName) }
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } else {
            Toast.makeText(this, "Приложение «$name» не найдено", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleFlashlight() {
        try {
            val camManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camManager.cameraIdList.firstOrNull() ?: return
            torchOn = !torchOn
            camManager.setTorchMode(cameraId, torchOn)
            speak(if (torchOn) "Фонарик включён! 🔦" else "Фонарик выключен", 2200L)
        } catch (e: Exception) {
            Toast.makeText(this, "Фонарик недоступен: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startForegroundNotification() {
        val channelId = "verity_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Верити на экране", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val voiceIntent = Intent(this, FloatingVerityService::class.java).apply {
            action = ACTION_ASK_VOICE
        }
        val voicePending = PendingIntent.getService(
            this,
            42,
            voiceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Верити Ассистент v4.6 активен")
            .setContentText("Нажмите на смайлик или кнопку «Спросить»")
            .setSmallIcon(R.drawable.verity_mascot)
            .addAction(0, "🎙️ Спросить", voicePending)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
    }

    private fun stopChatDialogue() {
        isChatDialogueActive = false
        chatDialogueSessionId++
    }

    private fun enterStayInChatMode(sender: String, topic: String) {
        val acc = VerityAccessibilityService.instance
        pinnedChatAppPkg = acc?.getActivePackageName().orEmpty()
        pinnedChatSender = sender.ifBlank { lastNotifSender }
        pinnedChatTopic = topic
        pinnedChatHistory.clear()
        isAutoChatReplyActive = true
        isSpriteLeftInChat = true
        getSharedPreferences("verity_prefs", MODE_PRIVATE).edit()
            .putBoolean("pinned_chat_sprite_hidden", true)
            .putString("pinned_chat_sender", pinnedChatSender)
            .apply()
        speak("Окей, остаюсь в этом чате! Можешь выходить — буду отвечать им сам. Чтобы вернуть меня, зайди в приложение и нажми на мой спрайт!", 5000L)
    }

    private fun startChatDialogueLoop(topic: String, maxMessages: Int = 10) {
        val acc = VerityAccessibilityService.instance
        if (acc == null) {
            speak("Включи Спец. возможности для общения в чате!", 3500L)
            return
        }
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val apiKey = prefs.getString("ai_key", "") ?: ""
        if (apiKey.isBlank()) {
            speak("Укажите API-ключ ИИ в настройках Верити!", 3500L)
            return
        }
        isChatDialogueActive = true
        chatDialogueSessionId++
        val sessionId = chatDialogueSessionId
        speak("Начинаю общение (до $maxMessages сообщений)! Скажи «стоп» чтобы остановить 💬", 3200L)
        runChatDialogueTurn(sessionId, topic, 0, maxMessages.coerceIn(1, 100), mutableListOf())
    }

    private fun runChatDialogueTurn(
        sessionId: Int,
        topic: String,
        sentCount: Int,
        maxMessages: Int,
        history: MutableList<String>
    ) {
        if (!isChatDialogueActive || sessionId != chatDialogueSessionId) return
        if (sentCount >= maxMessages) {
            isChatDialogueActive = false
            speak("Готово! Отправила $sentCount сообщений в чат 😊", 4000L)
            return
        }
        val acc = VerityAccessibilityService.instance ?: run {
            isChatDialogueActive = false
            return
        }
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val provider = prefs.getString("ai_provider", "Gemini") ?: "Gemini"
        val model = prefs.getString("ai_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        val apiKey = prefs.getString("ai_key", "") ?: ""
        val sysPrompt = prefs.getString("ai_prompt", "Ты Верити — весёлый и умный экранный помощник.") ?: ""
        val memoryText = prefs.getString("verity_memory", "") ?: ""

        val screenText = acc.readChatContextText().ifBlank { acc.describeScreen() }
        val sendTurn: (String?) -> Unit = { b64 ->
            thread {
                val reply = try {
                    AiClient.askChatDialogueReply(
                        provider, model, apiKey, topic, screenText, b64,
                        history, sentCount + 1, maxMessages, sysPrompt, memoryText
                    )
                } catch (_: Exception) { "" }

                handler.post {
                    if (!isChatDialogueActive || sessionId != chatDialogueSessionId) return@post
                    if (reply.isBlank() || reply.contains("STOP_CHAT", ignoreCase = true) || reply.startsWith("Ошибка ИИ")) {
                        isChatDialogueActive = false
                        speak(if (reply.startsWith("Ошибка ИИ")) reply else "Диалог завершён! Отправлено: $sentCount 💬", 3500L)
                        return@post
                    }
                    val typed = acc.typeText(reply, submit = true)
                    if (!typed) {
                        isChatDialogueActive = false
                        speak("Не нашла поле ввода в этом чате 😕", 3500L)
                        return@post
                    }
                    val nextCount = sentCount + 1
                    history.add(reply)
                    speak("💬 $nextCount/$maxMessages: ${reply.take(45)}", 2400L)
                    if (nextCount >= maxMessages) {
                        handler.postDelayed({
                            if (isChatDialogueActive && sessionId == chatDialogueSessionId) {
                                isChatDialogueActive = false
                                speak("Пообщалась! Отправила $nextCount сообщений 😊", 4000L)
                            }
                        }, 1500L)
                    } else {
                        handler.postDelayed({
                            if (!isChatDialogueActive || sessionId != chatDialogueSessionId) return@postDelayed
                            val baseline = acc.readChatContextText()
                            waitForReplyAndContinue(sessionId, topic, nextCount, maxMessages, history, baseline, 0)
                        }, 2600L)
                    }
                }
            }
        }

        if (provider == "Gemini" || provider == "OpenRouter") {
            acc.captureScreenshotBase64 { b64 -> sendTurn(b64) }
        } else {
            sendTurn(null)
        }
    }

    private fun waitForReplyAndContinue(
        sessionId: Int,
        topic: String,
        sentCount: Int,
        maxMessages: Int,
        history: MutableList<String>,
        baseline: String,
        attempt: Int
    ) {
        if (!isChatDialogueActive || sessionId != chatDialogueSessionId) return
        val acc = VerityAccessibilityService.instance ?: run {
            isChatDialogueActive = false
            return
        }
        val current = acc.readChatContextText()
        if (current != baseline && current.isNotBlank()) {
            handler.postDelayed({
                if (isChatDialogueActive && sessionId == chatDialogueSessionId) {
                    runChatDialogueTurn(sessionId, topic, sentCount, maxMessages, history)
                }
            }, 2500L)
            return
        }
        if (attempt >= 14) {
            runChatDialogueTurn(sessionId, topic, sentCount, maxMessages, history)
            return
        }
        handler.postDelayed({
            waitForReplyAndContinue(sessionId, topic, sentCount, maxMessages, history, baseline, attempt + 1)
        }, 2000L)
    }

    private fun scheduleReminder(seconds: Long, text: String) {
        val unit = if (seconds >= 60) "${seconds / 60} мин" else "$seconds сек"
        speak("⏰ Поставила напоминание через $unit: «$text»", 3200L)
        handler.postDelayed({
            if (!isRunning) return@postDelayed
            startLoudReminderAlarm(text)
        }, seconds * 1000L)
    }

    private fun saveClockReminder(timeStr: String, text: String) {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("verity_reminders", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        arr.put(
            JSONObject()
                .put("id", System.currentTimeMillis())
                .put("time", timeStr)
                .put("text", text)
                .put("lastFiredDate", "")
        )
        prefs.edit().putString("verity_reminders", arr.toString()).apply()
    }

    private fun checkDueReminders() {
        if (isReminderAlarmActive) return
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val raw = prefs.getString("verity_reminders", "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (_: Exception) { return }
        if (arr.length() == 0) return

        val nowCal = Calendar.getInstance()
        val curHHMM = "%02d:%02d".format(nowCal.get(Calendar.HOUR_OF_DAY), nowCal.get(Calendar.MINUTE))
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(nowCal.time)

        var changed = false
        var dueText: String? = null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val t = obj.optString("time", "")
            val last = obj.optString("lastFiredDate", "")
            if (t == curHHMM && last != todayStr) {
                obj.put("lastFiredDate", todayStr)
                changed = true
                dueText = obj.optString("text", "Напоминание!")
                break
            }
        }
        if (changed) {
            prefs.edit().putString("verity_reminders", arr.toString()).apply()
        }
        if (dueText != null) {
            startLoudReminderAlarm(dueText)
        }
    }

    private fun startLoudReminderAlarm(text: String) {
        if (isReminderAlarmActive) return
        isReminderAlarmActive = true
        activeAlarmText = text
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            savedMusicVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
        } catch (_: Exception) {}

        val shoutLoop = object : Runnable {
            override fun run() {
                if (!isReminderAlarmActive || !isRunning) return
                animateMascotTo(mascotParams.x, (mascotParams.y - 70).coerceAtLeast(50))
                speak("НАПОМИНАНИЕ! $activeAlarmText! Нажми на меня чтобы выключить!", 3200L)
                handler.postDelayed(this, 3600L)
            }
        }
        alarmShoutRunnable = shoutLoop
        handler.post(shoutLoop)
    }

    private fun stopLoudReminderAlarm() {
        isReminderAlarmActive = false
        alarmShoutRunnable?.let { handler.removeCallbacks(it) }
        alarmShoutRunnable = null
        tts?.stop()
        if (savedMusicVolume >= 0) {
            try {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVolume, 0)
            } catch (_: Exception) {}
            savedMusicVolume = -1
        }
        speak("Напоминание выключено ✓", 2400L, interrupt = true)
    }

    private fun saveNoteItem(title: String, body: String) {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("verity_notes", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val time = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
        arr.put(JSONObject().put("title", title).put("body", body).put("time", time))
        prefs.edit().putString("verity_notes", arr.toString()).apply()
    }

    private fun summarizeScreenToNotes() {
        val acc = VerityAccessibilityService.instance
        if (acc == null) {
            speak("Включи Спец. возможности, чтобы я могла прочитать экран для конспекта!", 3500L)
            return
        }
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val provider = prefs.getString("ai_provider", "Gemini") ?: "Gemini"
        val model = prefs.getString("ai_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        val apiKey = prefs.getString("ai_key", "") ?: ""
        val summary = acc.describeScreen()
        speak("Читаю экран и делаю конспект... 📝", 2500L)
        acc.captureScreenshotBase64 { b64 ->
            thread {
                val (title, noteBody) = AiClient.askScreenSummary(provider, model, apiKey, summary, b64)
                saveNoteItem(title, noteBody)
                handler.post {
                    speak("📝 Сохранила конспект «$title»:\n$noteBody", 7500L)
                }
            }
        }
    }

    private fun helpWithScreen() {
        val acc = VerityAccessibilityService.instance
        if (acc == null) {
            speak("Включи Спец. возможности, чтобы я видела задачу на экране!", 3500L)
            return
        }
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val provider = prefs.getString("ai_provider", "Gemini") ?: "Gemini"
        val model = prefs.getString("ai_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        val apiKey = prefs.getString("ai_key", "") ?: ""
        val summary = acc.describeScreen()
        speak("Разбираю экран... 🎓", 2500L)
        acc.captureScreenshotBase64 { b64 ->
            thread {
                val answer = AiClient.askScreenHelp(provider, model, apiKey, summary, b64)
                handler.post { speak("🎓 $answer", 8500L) }
            }
        }
    }

    private fun runScenario(name: String) {
        if (name == "sleep") {
            if (torchOn) toggleFlashlight()
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (curVol > 2) am.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
            MoodManager.setMood(this, MoodManager.MOOD_HAPPY)
            speak("🌙 Режим сна включён: фонарик выключен, звук тише. Добрых снов!", 4500L)
        } else {
            val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val moodLabel = MoodManager.getLabel(MoodManager.getMood(this))
            val lastMsg = if (lastNotifSender.isNotBlank()) "Последнее сообщение от $lastNotifSender." else "Новых сообщений пока нет."
            speak("☀️ Брифинг: время $now, заряд $pct%, настроение $moodLabel. $lastMsg", 6000L)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        try { unregisterReceiver(notifReceiver) } catch (_: Exception) {}
        stopAutoScroll()
        stopMoveAnim()
        stopPhysics()
        tts?.stop()
        try { fishPlayer?.stop() } catch (_: Exception) {}
        try { fishPlayer?.release() } catch (_: Exception) {}
        fishPlayer = null
        tts?.shutdown()
        speechRecognizer?.destroy()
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
