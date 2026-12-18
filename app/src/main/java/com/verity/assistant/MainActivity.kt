package com.verity.assistant

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var mascotPreview: ImageView
    private lateinit var pillOverlay: TextView
    private lateinit var pillCamera: TextView
    private lateinit var pillAcc: TextView
    private lateinit var pillNotif: TextView
    private lateinit var moodBadge: TextView
    private lateinit var moodHint: TextView
    private lateinit var launchBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val d = resources.displayMetrics.density
        val curMood = MoodManager.getMood(this)
        val curTheme = MoodManager.getThemeColor(this)

        val root = ScrollView(this).apply {
            background = MoodManager.makeRootBackground(curTheme)
            isFillViewport = true
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((16 * d).toInt(), (18 * d).toInt(), (16 * d).toInt(), (24 * d).toInt())
        }

        // ==================== TOP BAR: TITLE + v4.5 + SETTINGS GEAR ====================
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
        }
        val title = TextView(this).apply {
            text = CharacterManager.getActiveCharacter(this@MainActivity)?.name?.takeIf { it.isNotBlank() } ?: "Верити Ассистент"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val verBadge = TextView(this).apply {
            text = "v4.7.1"
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(curTheme, d, 99f, highlight = true)
            setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = (8 * d).toInt()
            }
        }
        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        val gearBtn = TextView(this).apply {
            text = "⚙️"
            textSize = 20f
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(curTheme, d, 14f)
            setPadding((11 * d).toInt(), (7 * d).toInt(), (11 * d).toInt(), (7 * d).toInt())
            setOnClickListener { openAllSettingsDialog() }
        }
        topBar.addView(title)
        topBar.addView(verBadge)
        topBar.addView(spacer)
        topBar.addView(gearBtn)
        container.addView(topBar)

        // ==================== HERO GLASS CARD ====================
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = MoodManager.makeGlassCard(curTheme, d, 24f)
            setPadding((18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt(), (16 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
        }

        val heroTopRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (12 * d).toInt()
            }
        }
        val currentSizeDp = prefs.getInt("mascot_size_dp", 68).coerceIn(56, 86)
        mascotPreview = ImageView(this).apply {
            setImageResource(MoodManager.getIdleDrawable(curMood))
            val px = (currentSizeDp * d).toInt()
            layoutParams = LinearLayout.LayoutParams(px, px)
            setOnClickListener {
                val p = getSharedPreferences("verity_prefs", MODE_PRIVATE)
                if (p.getBoolean("pinned_chat_sprite_hidden", false)) {
                    p.edit().putBoolean("pinned_chat_sprite_hidden", false).apply()
                    sendBroadcast(Intent(FloatingVerityService.ACTION_RETURN_FROM_CHAT).setPackage(packageName))
                    refreshMoodUi()
                    Toast.makeText(this@MainActivity, "Верити вернулся на экран везде! Напиши «стоп», чтобы перестал писать в чате.", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this@MainActivity, MoodManager.getHint(MoodManager.getMood(this@MainActivity)), Toast.LENGTH_SHORT).show()
                }
            }
        }
        val heroSpacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        moodBadge = TextView(this).apply {
            text = MoodManager.getLabel(curMood)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = MoodManager.makeGlassButton(curTheme, d, 99f, highlight = true)
            setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        heroTopRow.addView(mascotPreview)
        heroTopRow.addView(heroSpacer)
        heroTopRow.addView(moodBadge)

        val heroGreeting = TextView(this).apply {
            text = "Привет! Чем могу помочь?"
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        moodHint = TextView(this).apply {
            text = ""
            textSize = 11.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            visibility = View.GONE
            setPadding(0, (4 * d).toInt(), 0, 0)
        }
        heroCard.addView(heroTopRow)
        heroCard.addView(heroGreeting)
        heroCard.addView(moodHint)
        container.addView(heroCard)

        // ==================== 4 GLASS STATUS PILLS ====================
        val pillsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
        }
        pillOverlay = makeStatusPill("Окно") { openPermissionsFlow() }
        pillCamera = makeStatusPill("Камера") { openPermissionsFlow() }
        pillAcc = makeStatusPill("Экран") { openPermissionsFlow() }
        pillNotif = makeStatusPill("Чаты") { openPermissionsFlow() }
        pillsRow.addView(pillOverlay)
        pillsRow.addView(pillCamera)
        pillsRow.addView(pillAcc)
        pillsRow.addView(pillNotif)
        container.addView(pillsRow)

        // ==================== PRIMARY GLASS LAUNCH BUTTON ====================
        launchBtn = Button(this).apply {
            text = if (FloatingVerityService.isRunning) "■ Остановить Верити" else "▶ Запустить Верити"
            textSize = 16f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(curTheme, d, 18f, highlight = true)
            setPadding((16 * d).toInt(), (15 * d).toInt(), (16 * d).toInt(), (15 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
            setOnClickListener {
                if (FloatingVerityService.isRunning) {
                    stopService(Intent(this@MainActivity, FloatingVerityService::class.java))
                    text = "▶ Запустить Верити"
                } else {
                    startVerityOverlay()
                }
            }
        }
        container.addView(launchBtn)

        // ==================== 2x2 FROSTED GLASS TILES ====================
        val gridRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (10 * d).toInt()
            }
        }
        gridRow1.addView(makeGridTile("🎮", "Игры", "", curTheme) {
            startActivity(Intent(this, GamesActivity::class.java))
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = (5 * d).toInt()
        })
        gridRow1.addView(makeGridTile("⏰", "Напоминание", "", curTheme) {
            openRemindersDialog()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).leftMargin = (5 * d).toInt()
        })
        container.addView(gridRow1)

        val gridRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
        }
        gridRow2.addView(makeGridTile("✨", "ИИ и Модели", "", curTheme) {
            openAiSettingsDialog()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = (5 * d).toInt()
        })
        gridRow2.addView(makeGridTile("🧠", "Память", "", curTheme) {
            openMemoryDialog()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).leftMargin = (5 * d).toInt()
        })
        container.addView(gridRow2)

        // ==================== MOOD / GLASS TINT BAR (ЗОЛОТО, КРАСНЫЙ, ЦИАН, СИНИЙ) ====================
        val moodBarCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = MoodManager.makeGlassCard(curTheme, d, 20f)
            setPadding((8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val themeButtons = listOf(
            listOf("Золото", MoodManager.THEME_GOLD, "#33FFFFFF", "#AAFFFFFF"),
            listOf("Красный", MoodManager.THEME_RED, "#38EF4444", "#AAFCA5A5"),
            listOf("Циан", MoodManager.THEME_CYAN, "#3822D3EE", "#AA67E8F9"),
            listOf("Синий", MoodManager.THEME_BLUE, "#383B82F6", "#AA93C5FD")
        )
        themeButtons.forEachIndexed { idx, item ->
            val label = item[0]
            val themeVal = item[1]
            val tintHex = item[2]
            val strokeHex = item[3]
            val isActive = curTheme == themeVal
            val pill = TextView(this).apply {
                text = label
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(tintHex))
                    cornerRadius = 99f * d
                    setStroke(
                        ((if (isActive) 1.8f else 1.0f) * d).toInt().coerceAtLeast(1),
                        Color.parseColor(if (isActive) "#FFFFFFFF" else strokeHex)
                    )
                }
                setPadding((6 * d).toInt(), (9 * d).toInt(), (6 * d).toInt(), (9 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) rightMargin = (6 * d).toInt()
                }
                setOnClickListener {
                    MoodManager.setThemeColor(this@MainActivity, themeVal)
                    sendBroadcast(Intent(FloatingVerityService.ACTION_THEME_CHANGED).setPackage(packageName))
                    recreate()
                }
            }
            moodBarCard.addView(pill)
        }
        container.addView(moodBarCard)

        root.addView(container)
        setContentView(root)
        refreshPermissionStatus()

        if (intent.getBooleanExtra("open_settings", false)) {
            openAllSettingsDialog()
        } else if (intent.getBooleanExtra("open_reminders", false)) {
            openRemindersDialog()
        }
    }

    override fun onResume() {
        super.onResume()
        VerityNotificationListener.ensureRebind(this)
        refreshPermissionStatus()
        refreshMoodUi()
        if (::launchBtn.isInitialized) {
            launchBtn.text = if (FloatingVerityService.isRunning) "■ Остановить Верити" else "▶ Запустить Верити"
        }
    }

    private fun refreshPermissionStatus() {
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasCam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasAcc = VerityAccessibilityService.instance != null
        val hasNotif = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)

        updatePill(pillOverlay, "Окно", hasOverlay)
        updatePill(pillCamera, "Камера", hasCam && hasMic)
        updatePill(pillAcc, "Экран", hasAcc)
        updatePill(pillNotif, "Чаты", hasNotif)
    }

    private fun updatePill(tv: TextView, label: String, ok: Boolean) {
        val d = resources.displayMetrics.density
        val curTheme = MoodManager.getThemeColor(this)
        tv.text = if (ok) "✓ $label" else "✕ $label"
        tv.setTextColor(Color.parseColor(if (ok) "#FFFFFF" else "#FCA5A5"))
        tv.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (ok) MoodManager.getGlassCardTopHex(curTheme) else "#22FB7185"))
            cornerRadius = 99f * d
            setStroke((1f * d).toInt().coerceAtLeast(1), Color.parseColor(if (ok) "#AAFFFFFF" else "#66FB7185"))
        }
    }

    private fun makeStatusPill(label: String, onClick: () -> Unit): TextView {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            text = label
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding((6 * d).toInt(), (7 * d).toInt(), (6 * d).toInt(), (7 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = (3 * d).toInt()
                rightMargin = (3 * d).toInt()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeGridTile(icon: String, titleText: String, subText: String, mood: String, onClick: () -> Unit): LinearLayout {
        val d = resources.displayMetrics.density
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = MoodManager.makeGlassCard(mood, d, 20f)
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }

            addView(TextView(this@MainActivity).apply {
                text = icon
                textSize = 22f
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (6 * d).toInt()
                }
            })
            addView(TextView(this@MainActivity).apply {
                text = titleText
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            if (subText.isNotBlank()) {
                addView(TextView(this@MainActivity).apply {
                    text = subText
                    textSize = 11f
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setPadding(0, (3 * d).toInt(), 0, 0)
                })
            }
        }
    }

    private fun makeToggleRow(label: String, checked: Boolean, onChanged: (Boolean) -> Unit): CheckBox {
        return CheckBox(this).apply {
            text = label
            isChecked = checked
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setPadding(8, 10, 8, 10)
            setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
        }
    }

    private fun roundRect(bgHex: String, radiusDp: Float, strokeHex: String? = null, strokeDp: Float = 0f): GradientDrawable {
        val d = resources.displayMetrics.density
        return GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = radiusDp * d
            if (strokeHex != null && strokeDp > 0f) {
                setStroke((strokeDp * d).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
            }
        }
    }

    // ==================== ALL SETTINGS DIALOG (FROM GEAR BUTTON) ====================
    private fun openAllSettingsDialog() {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val d = resources.displayMetrics.density
        val curTheme = MoodManager.getThemeColor(this)

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = MoodManager.makeRootBackground(curTheme)
            setPadding((18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt())
        }

        fun addActionBtn(label: String, onClick: () -> Unit) {
            root.addView(Button(this).apply {
                text = label
                textSize = 13.5f
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = MoodManager.makeGlassButton(curTheme, d, 14f)
                setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (8 * d).toInt()
                }
                setOnClickListener { onClick() }
            })
        }

        addActionBtn("✨ ИИ, Модель, API-ключ и Промпт") { openAiSettingsDialog() }
        addActionBtn("🎙️ Озвучка и Fish Audio (свой голос)") { openVoiceSettingsDialog() }
        addActionBtn("🎭 Персонажи (ZIP / клеточки JSON + Промпты)") { openCharactersDialog() }
        addActionBtn("🔐 Разрешения и Защита от закрытия") { openPermissionsFlow() }
        addActionBtn("📱 Виджеты на рабочий стол (3 размера)") { openWidgetInfoDialog() }
        addActionBtn("🐞 Последний краш (показать / скопировать)") { openLastCrashDialog() }

        root.addView(makeToggleRow("🎨 Рисует сам (ИИ сам строит штрихи)", prefs.getBoolean("ai_free_draw", false)) { on ->
            prefs.edit().putBoolean("ai_free_draw", on).apply()
        })
        root.addView(makeToggleRow("🔊 Озвучка ответов голосом (TTS)", prefs.getBoolean("tts_enabled", true)) { on ->
            prefs.edit().putBoolean("tts_enabled", on).apply()
        })
        root.addView(makeToggleRow("💬 Разговаривает сам (Auto-Talk)", prefs.getBoolean("auto_talk_enabled", true)) { on ->
            prefs.edit().putBoolean("auto_talk_enabled", on).apply()
        })
        root.addView(makeToggleRow("👀 Реакции на экран", prefs.getBoolean("screen_react_enabled", true)) { on ->
            prefs.edit().putBoolean("screen_react_enabled", on).apply()
        })
        root.addView(makeToggleRow("📩 Озвучивать входящие сообщения", prefs.getBoolean("notif_read_enabled", true)) { on ->
            prefs.edit().putBoolean("notif_read_enabled", on).apply()
        })
        root.addView(makeToggleRow("⚡ Отскакивать от краёв экрана", prefs.getBoolean("wall_bump_enabled", true)) { on ->
            prefs.edit().putBoolean("wall_bump_enabled", on).apply()
        })

        val sizeLabel = TextView(this).apply {
            text = "Размер Верити на экране: ${prefs.getInt("mascot_size_dp", 68)} dp"
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(0, (10 * d).toInt(), 0, (4 * d).toInt())
        }
        val sizeBar = SeekBar(this).apply {
            max = 72
            progress = (prefs.getInt("mascot_size_dp", 68) - 44).coerceIn(0, 72)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    val dpVal = 44 + progress
                    sizeLabel.text = "Размер Верити на экране: $dpVal dp"
                    prefs.edit().putInt("mascot_size_dp", dpVal).apply()
                    if (FloatingVerityService.isRunning) {
                        startService(Intent(this@MainActivity, FloatingVerityService::class.java))
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(sizeLabel)
        root.addView(sizeBar)

        val devBtn = Button(this).apply {
            text = "🛠️ Режим разработчика (GitHub APK)"
            textSize = 12.5f
            isAllCaps = false
            setTextColor(Color.parseColor("#CBD5E1"))
            background = MoodManager.makeGlassButton(curTheme, d, 14f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (10 * d).toInt()
            }
            setOnClickListener { openDeveloperPasswordDialog() }
        }
        root.addView(devBtn)

        scroll.addView(root)
        AlertDialog.Builder(this)
            .setTitle("⚙️ Настройки Верити 4.5")
            .setView(scroll)
            .setPositiveButton("Готово", null)
            .show()
    }

    // ==================== REMINDERS MANAGER (09:00: больница) ====================
    private fun openRemindersDialog() {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val d = resources.displayMetrics.density
        val curTheme = MoodManager.getThemeColor(this)

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = MoodManager.makeRootBackground(curTheme)
            setPadding((16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt())
        }

        val hintTv = TextView(this).apply {
            text = "В нужное время Верити включит максимальную громкость и будет громко напоминать голосом, пока ты на него не нажмёшь."
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (10 * d).toInt()
            }
        }
        root.addView(hintTv)

        val addRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (12 * d).toInt()
            }
        }
        val timeInput = EditText(this).apply {
            hint = "09:00"
            setText("09:00")
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            background = MoodManager.makeGlassButton(curTheme, d, 12f)
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams((76 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = (6 * d).toInt()
            }
        }
        val textInput = EditText(this).apply {
            hint = "больница"
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            background = MoodManager.makeGlassButton(curTheme, d, 12f)
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = (6 * d).toInt()
            }
        }
        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun renderList() {
            listContainer.removeAllViews()
            val arr = try { JSONArray(prefs.getString("verity_reminders", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
            if (arr.length() == 0) {
                listContainer.addView(TextView(this).apply {
                    text = "Пока нет напоминаний. Добавь сверху или скажи Верити!"
                    textSize = 12.5f
                    setTextColor(Color.parseColor("#94A3B8"))
                    setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())
                })
                return
            }
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val t = obj.optString("time", "09:00")
                val txt = obj.optString("text", "")
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = MoodManager.makeGlassCard(curTheme, d, 14f)
                    setPadding((12 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = (6 * d).toInt()
                    }
                }
                row.addView(TextView(this).apply {
                    text = "⏰ $t: $txt"
                    textSize = 13.5f
                    setTextColor(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(Button(this).apply {
                    text = "🗑️"
                    textSize = 13f
                    setTextColor(Color.parseColor("#FCA5A5"))
                    background = MoodManager.makeGlassButton(curTheme, d, 10f)
                    layoutParams = LinearLayout.LayoutParams((44 * d).toInt(), (36 * d).toInt())
                    setOnClickListener {
                        val updated = JSONArray()
                        for (j in 0 until arr.length()) {
                            if (j != i) updated.put(arr.get(j))
                        }
                        prefs.edit().putString("verity_reminders", updated.toString()).apply()
                        renderList()
                    }
                })
                listContainer.addView(row)
            }
        }

        val addBtn = Button(this).apply {
            text = "➕"
            textSize = 15f
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(curTheme, d, 12f, highlight = true)
            layoutParams = LinearLayout.LayoutParams((46 * d).toInt(), (42 * d).toInt())
            setOnClickListener {
                val rawTime = timeInput.text.toString().trim()
                val rawTxt = textInput.text.toString().trim()
                val match = Regex("""(\d{1,2}):(\d{2})""").find(rawTime)
                if (match == null || rawTxt.isBlank()) {
                    Toast.makeText(this@MainActivity, "Укажи время ЧЧ:ММ и текст!", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val hh = match.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 9
                val mm = match.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
                val normTime = "%02d:%02d".format(hh, mm)

                val arr = try { JSONArray(prefs.getString("verity_reminders", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
                arr.put(
                    JSONObject()
                        .put("id", System.currentTimeMillis())
                        .put("time", normTime)
                        .put("text", rawTxt)
                        .put("lastFiredDate", "")
                )
                prefs.edit().putString("verity_reminders", arr.toString()).apply()
                textInput.setText("")
                renderList()
                Toast.makeText(this@MainActivity, "Добавлено на $normTime!", Toast.LENGTH_SHORT).show()
            }
        }

        addRow.addView(timeInput)
        addRow.addView(textInput)
        addRow.addView(addBtn)
        root.addView(addRow)
        root.addView(listContainer)
        renderList()

        scroll.addView(root)
        AlertDialog.Builder(this)
            .setTitle("⏰ Напоминания Верити")
            .setView(scroll)
            .setPositiveButton("Закрыть", null)
            .show()
    }

    private fun openPermissionsFlow() {
        val items = arrayOf(
            "1. Поверх других окон (показывать Верити)",
            "2. Камера, Микрофон и Уведомления",
            "3. Спец. возможности (видеть экран, нажимать, рисовать)",
            "4. Доступ к уведомлениям (читать и отвечать в чатах)",
            "5. Без ограничений батареи (чтобы разрешения не слетали!)",
            "6. Все настройки приложения Верити"
        )
        AlertDialog.Builder(this)
            .setTitle("Разрешения Верити")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    1 -> {
                        val perms = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            perms.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)
                    }
                    2 -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    3 -> startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    4 -> {
                        try {
                            val pm = getSystemService(POWER_SERVICE) as PowerManager
                            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                            } else {
                                Toast.makeText(this, "Оптимизация батареи уже отключена ✓", Toast.LENGTH_SHORT).show()
                            }
                        } catch (_: Exception) {
                            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                    5 -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:$packageName")
                    })
                }
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun openMemoryDialog() {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val input = EditText(this).apply {
            hint = "Например: Люблю играть в шахматы, зовут Артём"
            minLines = 5
            gravity = Gravity.TOP or Gravity.START
            setText(prefs.getString("verity_memory", ""))
        }
        AlertDialog.Builder(this)
            .setTitle("🧠 Память и Конспекты")
            .setMessage("Верити автоматически запоминает важные факты о тебе, или ты можешь вписать их вручную:")
            .setView(input)
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.edit().putString("verity_memory", input.text.toString().trim()).apply()
                Toast.makeText(this, "Память обновлена!", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("📝 Конспекты") { _, _ ->
                openNotesDialog()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun openAiSettingsDialog() {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 28, 48, 12)
        }

        val providerLabel = TextView(this).apply { text = "Провайдер ИИ:"; textSize = 13f }
        val providerSpinner = Spinner(this)
        val providers = AiClient.PROVIDERS
        providerSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, providers)
        val savedProv = prefs.getString("ai_provider", "Gemini") ?: "Gemini"
        providerSpinner.setSelection(providers.indexOf(savedProv).coerceAtLeast(0))

        val modelLabel = TextView(this).apply { text = "Модель:"; textSize = 13f; setPadding(0, 16, 0, 0) }
        val modelSpinner = Spinner(this)
        val customModelInput = EditText(this).apply {
            hint = "Или впиши ID модели вручную"
            setText(prefs.getString("ai_model", "gemini-3.5-flash-lite"))
        }

        fun updateModels(prov: String) {
            val list = AiClient.PRESET_MODELS[prov].orEmpty() + listOf("Своя модель...")
            modelSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, list)
            val curModel = customModelInput.text.toString().trim()
            val idx = list.indexOf(curModel)
            modelSpinner.setSelection(if (idx >= 0) idx else list.size - 1)
        }
        updateModels(savedProv)

        providerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val p = providers[pos]
                val defaults = AiClient.PRESET_MODELS[p].orEmpty()
                if (defaults.isNotEmpty() && !defaults.contains(customModelInput.text.toString().trim())) {
                    customModelInput.setText(defaults[0])
                }
                updateModels(p)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        modelSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val selected = modelSpinner.selectedItem?.toString().orEmpty()
                if (selected != "Своя модель..." && selected.isNotBlank()) {
                    customModelInput.setText(selected)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val keyLabel = TextView(this).apply { text = "API-ключ:"; textSize = 13f; setPadding(0, 16, 0, 0) }
        val keyInput = EditText(this).apply {
            hint = "AIza... / sk-... / gsk_... / nvapi-..."
            setText(prefs.getString("ai_key", ""))
        }
        val customUrlLabel = TextView(this).apply { text = "Custom Endpoint URL (только для Custom OpenAI API):"; textSize = 12f; setPadding(0, 12, 0, 0) }
        val customUrlInput = EditText(this).apply {
            hint = "https://your-server/v1/chat/completions"
            setText(prefs.getString("ai_custom_url", ""))
        }

        val tutorialBtn = Button(this).apply {
            text = "📖 Где взять бесплатный API-ключ?"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.parseColor("#FFFFFF"))
            background = roundRect("#1E293B", 12f)
            setPadding(16, 10, 16, 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 8
            }
            setOnClickListener { openApiTutorialDialog() }
        }

        val promptLabel = TextView(this).apply { text = "Характер Верити (системный промпт):"; textSize = 13f; setPadding(0, 16, 0, 0) }
        val promptInput = EditText(this).apply {
            minLines = 3
            setText(prefs.getString("ai_prompt", "Ты Верити — живой, умный и забавный экранный помощник на Android."))
        }

        layout.addView(providerLabel)
        layout.addView(providerSpinner)
        layout.addView(modelLabel)
        layout.addView(modelSpinner)
        layout.addView(customModelInput)
        layout.addView(keyLabel)
        layout.addView(keyInput)
        layout.addView(customUrlLabel)
        layout.addView(customUrlInput)
        layout.addView(tutorialBtn)
        layout.addView(promptLabel)
        layout.addView(promptInput)
        scroll.addView(layout)

        AlertDialog.Builder(this)
            .setTitle("Настройки ИИ и Модели")
            .setView(scroll)
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.edit()
                    .putString("ai_provider", providers[providerSpinner.selectedItemPosition])
                    .putString("ai_model", customModelInput.text.toString().trim().ifBlank { "gemini-3.5-flash-lite" })
                    .putString("ai_key", keyInput.text.toString().trim())
                    .putString("ai_custom_url", customUrlInput.text.toString().trim())
                    .putString("ai_prompt", promptInput.text.toString().trim())
                    .apply()
                AiClient.customEndpointUrl = customUrlInput.text.toString().trim()
                Toast.makeText(this, "Настройки ИИ сохранены!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun startVerityOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Сначала выдай разрешение «Поверх других окон»!", Toast.LENGTH_LONG).show()
            openPermissionsFlow()
            return
        }
        try {
            val intent = Intent(this, FloatingVerityService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            launchBtn.text = "■ Остановить Верити"
            Toast.makeText(this, "Верити запущен на экране!", Toast.LENGTH_SHORT).show()
        } catch (e: Throwable) {
            AlertDialog.Builder(this)
                .setTitle("Ошибка запуска Верити")
                .setMessage(e.toString())
                .setPositiveButton("Ок", null)
                .show()
        }
    }

    private fun openDeveloperPasswordDialog() {
        val input = EditText(this).apply {
            hint = "Введите пароль разработчика"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("🔒 Режим разработчика")
            .setView(input)
            .setPositiveButton("Войти") { _, _ ->
                if (input.text.toString() == "gg1234567890gg") {
                    openDeveloperBuildDialog()
                } else {
                    Toast.makeText(this, "Неверный пароль", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun openDeveloperBuildDialog() {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val repoInput = EditText(this).apply {
            hint = "Репозиторий (например: verity-assistant-apk)"
            setText(prefs.getString("gh_repo", "verity-assistant-apk"))
        }
        val tokenInput = EditText(this).apply {
            hint = "GitHub Token (ghp_...)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("gh_token", ""))
        }
        layout.addView(repoInput)
        layout.addView(tokenInput)

        AlertDialog.Builder(this)
            .setTitle("🛠️ Режим разработчика — Сборка APK")
            .setMessage("Запускает workflow сборки APK прямо в вашем репозитории GitHub.")
            .setView(layout)
            .setPositiveButton("Запустить сборку") { _, _ ->
                val repo = repoInput.text.toString().trim()
                val token = tokenInput.text.toString().trim()
                prefs.edit().putString("gh_repo", repo).putString("gh_token", token).apply()
                triggerGitHubApkBuild(repo, token)
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun triggerGitHubApkBuild(repo: String, token: String) {
        if (repo.isBlank() || token.isBlank()) {
            Toast.makeText(this, "Укажите репозиторий и GitHub Token", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "Запускаю GitHub Actions сборку...", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val userConn = (URL("https://api.github.com/user").openConnection() as HttpURLConnection).apply {
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                val userJson = JSONObject(userConn.inputStream.bufferedReader().readText())
                val owner = userJson.getString("login")
                val dispatchUrl = URL("https://api.github.com/repos/$owner/$repo/actions/workflows/build-apk.yml/dispatches")
                val conn = (dispatchUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }
                conn.outputStream.use { it.write("""{"ref":"main"}""".toByteArray()) }
                val code = conn.responseCode
                runOnUiThread {
                    if (code in 200..299) {
                        Toast.makeText(this, "Сборка запущена в $owner/$repo!", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this, "Ошибка GitHub ($code)", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Ошибка: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun refreshMoodUi() {
        val mood = MoodManager.getMood(this)
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        mascotPreview.setImageResource(MoodManager.getIdleDrawable(mood))
        moodBadge.text = MoodManager.getLabel(mood)
        if (prefs.getBoolean("pinned_chat_sprite_hidden", false)) {
            val who = prefs.getString("pinned_chat_sender", "").orEmpty()
            val label = if (who.isNotBlank()) "в чате ($who)" else "в чате"
            moodHint.text = "💬 Верити остался $label! Нажми на его спрайт выше, чтобы вернуть его везде."
            moodHint.visibility = View.VISIBLE
        } else {
            moodHint.visibility = View.GONE
        }
        VerityWidgetHelper.updateAllWidgets(this)
    }

    private fun openNotesDialog() {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("verity_notes", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        if (arr.length() == 0) {
            AlertDialog.Builder(this)
                .setTitle("📝 Конспекты экрана")
                .setMessage("Пока нет сохранённых конспектов.")
                .setPositiveButton("Понятно", null)
                .show()
            return
        }
        val sb = StringBuilder()
        for (i in arr.length() - 1 downTo 0) {
            val obj = arr.optJSONObject(i) ?: continue
            sb.append("📌 ").append(obj.optString("title", "Конспект"))
                .append(" (").append(obj.optString("time", "")).append(")\n")
                .append(obj.optString("body", "")).append("\n\n")
        }
        AlertDialog.Builder(this)
            .setTitle("📝 Конспекты экрана (${arr.length()})")
            .setMessage(sb.toString().trim())
            .setPositiveButton("Закрыть", null)
            .setNeutralButton("Очистить все") { _, _ ->
                prefs.edit().putString("verity_notes", "[]").apply()
                Toast.makeText(this, "Конспекты очищены", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun openWidgetInfoDialog() {
        val options = arrayOf(
            "➕ Добавить: Квадрат 2×2",
            "➕ Добавить: Средний 3×2",
            "➕ Добавить: Большой 4×3 (с настроением)",
            "ℹ️ Как добавить вручную (Xiaomi / MIUI / HyperOS)"
        )
        AlertDialog.Builder(this)
            .setTitle("📱 Виджеты Верити (3 размера)")
            .setItems(options) { _, which ->
                val result = when (which) {
                    0 -> VerityWidgetHelper.requestPinWidget(this, VerityWidgetSmallProvider::class.java)
                    1 -> VerityWidgetHelper.requestPinWidget(this, VerityWidgetMediumProvider::class.java)
                    2 -> VerityWidgetHelper.requestPinWidget(this, VerityWidgetLargeProvider::class.java)
                    else -> false to "Удерживай пустое место на рабочем столе → «Виджеты» → «Верити Ассистент».\n\nНа Xiaomi / MIUI / HyperOS также проверь: Настройки → Приложения → Верити Ассистент → Другие разрешения → «Ярлыки на рабочем столе»."
                }
                AlertDialog.Builder(this)
                    .setTitle(if (result.first) "Готово" else "Инструкция")
                    .setMessage(result.second)
                    .setPositiveButton("Ок", null)
                    .show()
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun openLastCrashDialog() {
        val log = CrashLogger.readLastCrash(this)
        if (log.isBlank()) {
            AlertDialog.Builder(this)
                .setTitle("🐞 Лог крашей")
                .setMessage("Пока ни одного краша не записано ✓")
                .setPositiveButton("Ок", null)
                .show()
            return
        }
        val scroll = ScrollView(this)
        val tv = TextView(this).apply {
            text = log
            textSize = 11f
            setTextIsSelectable(true)
            setPadding(36, 20, 36, 20)
        }
        scroll.addView(tv)
        AlertDialog.Builder(this)
            .setTitle("🐞 Последний краш")
            .setView(scroll)
            .setPositiveButton("Копировать") { _, _ -> copyText("Лог краша", log) }
            .setNeutralButton("Очистить") { _, _ ->
                CrashLogger.clearLastCrash(this)
                Toast.makeText(this, "Лог краша очищен", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun openApiTutorialDialog() {
        val text =
            "1️⃣ Gemini (Google AI Studio — бесплатно):\n" +
            "• Сайт: https://aistudio.google.com/apikey\n" +
            "• Войди через Google -> нажми «Create API key» -> скопируй ключ (AIza...).\n\n" +
            "2️⃣ OpenRouter (есть бесплатные модели :free):\n" +
            "• Сайт: https://openrouter.ai/keys\n" +
            "• Войди -> «Create Key» -> скопируй ключ (sk-or-...).\n\n" +
            "3️⃣ NVIDIA NIM:\n" +
            "• Сайт: https://build.nvidia.com/explore/discover\n" +
            "• Выбери модель -> «Get API Key» -> скопируй (nvapi-...).\n\n" +
            "4️⃣ Groq (сверхбыстрый ИИ, бесплатно):\n" +
            "• Сайт: https://console.groq.com/keys\n" +
            "• Войди -> «Create API Key» -> скопируй (gsk_...)."
        AlertDialog.Builder(this)
            .setTitle("📖 Где взять API-ключ?")
            .setMessage(text)
            .setPositiveButton("Понятно", null)
            .show()
    }

    private val REQ_IMPORT_CHAR = 7001
    private val REQ_EXPORT_CHAR = 7002

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri = data.data!!
        when (requestCode) {
            REQ_IMPORT_CHAR -> {
                val (ok, msg) = CharacterManager.importFromUri(this, uri)
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                if (ok && FloatingVerityService.isRunning) {
                    sendBroadcast(Intent(FloatingVerityService.ACTION_THEME_CHANGED).setPackage(packageName))
                    startService(Intent(this, FloatingVerityService::class.java))
                }
            }
            REQ_EXPORT_CHAR -> {
                val (_, msg) = CharacterManager.exportToUri(this, uri)
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun copyText(label: String, text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, "Скопировано: $label", Toast.LENGTH_SHORT).show()
    }

    private fun openVoiceSettingsDialog() {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 28, 48, 12)
        }

        val engines = listOf("Встроенный TTS (Android)", "Fish Audio (свой голос)")
        val engineSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, engines)
            setSelection(if (prefs.getString("voice_engine", "tts") == "fish") 1 else 0)
        }

        val fishModelLabel = TextView(this).apply { text = "Модель Fish Audio:"; textSize = 13f; setPadding(0, 18, 0, 0) }
        val fishModelSpinner = Spinner(this)
        val fishModels = FishAudioClient.PRESET_MODELS + listOf("Своя модель...")
        val fishModelInput = EditText(this).apply {
            hint = "s3-pro-free / s1 / speech-1.6 / speech-1.5"
            setText(prefs.getString("fish_model", "s3-pro-free"))
        }
        fishModelSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, fishModels)
        val curM = fishModelInput.text.toString().trim()
        val mIdx = fishModels.indexOf(curM)
        fishModelSpinner.setSelection(if (mIdx >= 0) mIdx else fishModels.size - 1)
        fishModelSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val sel = fishModels[pos]
                if (sel != "Своя модель...") fishModelInput.setText(sel)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val fishKeyLabel = TextView(this).apply { text = "API-ключ Fish Audio:"; textSize = 13f; setPadding(0, 16, 0, 0) }
        val fishKeyInput = EditText(this).apply {
            hint = "Вставь ключ с fish.audio"
            setText(prefs.getString("fish_api_key", ""))
        }

        val fishVoiceLabel = TextView(this).apply { text = "Код голоса (reference_id):"; textSize = 13f; setPadding(0, 16, 0, 0) }
        val fishVoiceInput = EditText(this).apply {
            hint = "Например: 7f92f8afb8ec43bf81429cc1c9199cb1"
            setText(prefs.getString("fish_voice_id", ""))
        }

        val note = TextView(this).apply {
            text = "Если у активного персонажа в chr.json указан свой fish_audio (ключ и код голоса), он автоматически подставится. При сбое сети сработает обычный TTS."
            textSize = 12f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(0, 14, 0, 0)
        }

        layout.addView(TextView(this).apply { text = "Движок озвучки:"; textSize = 13f })
        layout.addView(engineSpinner)
        layout.addView(fishModelLabel)
        layout.addView(fishModelSpinner)
        layout.addView(fishModelInput)
        layout.addView(fishKeyLabel)
        layout.addView(fishKeyInput)
        layout.addView(fishVoiceLabel)
        layout.addView(fishVoiceInput)
        layout.addView(note)
        scroll.addView(layout)

        AlertDialog.Builder(this)
            .setTitle("Озвучка и Fish Audio")
            .setView(scroll)
            .setPositiveButton("Сохранить") { _, _ ->
                val engine = if (engineSpinner.selectedItemPosition == 1) "fish" else "tts"
                prefs.edit()
                    .putString("voice_engine", engine)
                    .putString("fish_model", fishModelInput.text.toString().trim().ifBlank { "s3-pro-free" })
                    .putString("fish_api_key", fishKeyInput.text.toString().trim())
                    .putString("fish_voice_id", fishVoiceInput.text.toString().trim())
                    .apply()
                Toast.makeText(this, if (engine == "fish") "Fish Audio включён!" else "Встроенный TTS включён!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun openCharactersDialog() {
        val d = resources.displayMetrics.density
        val active = CharacterManager.getActiveCharacter(this)
        val savedList = CharacterManager.listCharacters(this)

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(42, 24, 42, 16)
        }

        layout.addView(TextView(this).apply {
            text = "Активный персонаж: " + (active?.name ?: "Верити (стандартный)")
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, (10 * d).toInt())
        })

        fun addBtn(label: String, bgHex: String = "#1E293B", onClick: () -> Unit) {
            layout.addView(Button(this).apply {
                text = label
                textSize = 13f
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = roundRect(bgHex, 12f)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (8 * d).toInt()
                }
                setOnClickListener { onClick() }
            })
        }

        addBtn("📥 Импортировать персонажа (.zip или .json)", "#0F766E") {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/json", "application/octet-stream"))
            }
            startActivityForResult(intent, REQ_IMPORT_CHAR)
        }

        addBtn("📤 Экспортировать текущего / шаблон (.zip)", "#1D4ED8") {
            val fileName = ((active?.name ?: "verity_character").replace(Regex("[^a-zA-Z0-9а-яА-Я_-]"), "_")) + ".zip"
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
                putExtra(Intent.EXTRA_TITLE, fileName)
            }
            startActivityForResult(intent, REQ_EXPORT_CHAR)
        }

        addBtn("🤖 Промпт для ИИ: ZIP + PNG-спрайты + пример", "#334155") {
            openCharacterPromptDialog(
                title = "Промпт: ZIP-персонаж (sprite/ + chr.json)",
                template = CharacterManager.ZIP_PROMPT_TEMPLATE,
                example = CharacterManager.ZIP_PROMPT_EXAMPLE
            )
        }

        addBtn("🧩 Промпт для ИИ: Клеточки в одном JSON + пример", "#334155") {
            openCharacterPromptDialog(
                title = "Промпт: Спрайты из клеточек (один JSON)",
                template = CharacterManager.PIXEL_JSON_PROMPT_TEMPLATE,
                example = CharacterManager.PIXEL_JSON_PROMPT_EXAMPLE
            )
        }

        if (active != null) {
            addBtn("↩️ Вернуть стандартного Верити", "#475569") {
                CharacterManager.setActiveCharacterId(this, "")
                if (FloatingVerityService.isRunning) {
                    sendBroadcast(Intent(FloatingVerityService.ACTION_THEME_CHANGED).setPackage(packageName))
                    startService(Intent(this, FloatingVerityService::class.java))
                }
                Toast.makeText(this, "Возвращён стандартный Верити", Toast.LENGTH_SHORT).show()
                openCharactersDialog()
            }
        }

        if (savedList.isNotEmpty()) {
            layout.addView(TextView(this).apply {
                text = "Импортированные персонажи:"
                textSize = 13f
                setPadding(0, (8 * d).toInt(), 0, (4 * d).toInt())
            })
            for ((cid, cname) in savedList) {
                val mark = if (active?.id == cid) "✓ " else ""
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = (6 * d).toInt()
                    }
                }
                val selectBtn = Button(this).apply {
                    text = mark + cname
                    textSize = 12.5f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    background = roundRect(if (active?.id == cid) "#0284C7" else "#1E293B", 10f)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        CharacterManager.setActiveCharacterId(this@MainActivity, cid)
                        if (FloatingVerityService.isRunning) {
                            sendBroadcast(Intent(FloatingVerityService.ACTION_THEME_CHANGED).setPackage(packageName))
                            startService(Intent(this@MainActivity, FloatingVerityService::class.java))
                        }
                        Toast.makeText(this@MainActivity, "Выбран: $cname", Toast.LENGTH_SHORT).show()
                        openCharactersDialog()
                    }
                }
                val delBtn = Button(this).apply {
                    text = "🗑"
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    background = roundRect("#7F1D1D", 10f)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        leftMargin = (6 * d).toInt()
                    }
                    setOnClickListener {
                        CharacterManager.deleteCharacter(this@MainActivity, cid)
                        if (FloatingVerityService.isRunning) {
                            sendBroadcast(Intent(FloatingVerityService.ACTION_THEME_CHANGED).setPackage(packageName))
                            startService(Intent(this@MainActivity, FloatingVerityService::class.java))
                        }
                        Toast.makeText(this@MainActivity, "Удалён: $cname", Toast.LENGTH_SHORT).show()
                        openCharactersDialog()
                    }
                }
                row.addView(selectBtn)
                row.addView(delBtn)
                layout.addView(row)
            }
        }

        scroll.addView(layout)
        AlertDialog.Builder(this)
            .setTitle("Свои персонажи")
            .setView(scroll)
            .setPositiveButton("Закрыть", null)
            .show()
    }

    private fun openCharacterPromptDialog(title: String, template: String, example: String) {
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 12)
        }
        layout.addView(TextView(this).apply {
            text = CharacterManager.PROMPT_ADVICE
            textSize = 12.5f
            setTextColor(Color.parseColor("#B45309"))
            setPadding(0, 0, 0, 14)
        })
        layout.addView(TextView(this).apply {
            text = "Шаблон промпта (замени строки в скобках):"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
        })
        layout.addView(TextView(this).apply {
            text = template
            textSize = 11.5f
            setTextIsSelectable(true)
            setPadding(0, 8, 0, 10)
        })
        layout.addView(Button(this).apply {
            text = "📋 Копировать шаблон промпта"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundRect("#0F766E", 10f)
            setOnClickListener { copyText("Шаблон промпта", template) }
        })
        layout.addView(TextView(this).apply {
            text = "Пример заполненного промпта:"
            setPadding(0, 16, 0, 0)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
        })
        layout.addView(TextView(this).apply {
            text = example
            textSize = 11.5f
            setTextIsSelectable(true)
            setPadding(0, 8, 0, 10)
        })
        layout.addView(Button(this).apply {
            text = "📋 Копировать пример"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundRect("#1D4ED8", 10f)
            setOnClickListener { copyText("Пример промпта", example) }
        })
        scroll.addView(layout)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton("Закрыть", null)
            .show()
    }

}
