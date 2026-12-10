package com.verity.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val d = resources.displayMetrics.density

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0E1118"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((16 * d).toInt(), (20 * d).toInt(), (16 * d).toInt(), (28 * d).toInt())
        }

        // ==================== HERO HEADER CARD ====================
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#1B2233"), Color.parseColor("#131722"))
            ).apply {
                cornerRadius = 26f * d
                setStroke((1.2f * d).toInt().coerceAtLeast(1), Color.parseColor("#44FFD60A"))
            }
            setPadding((18 * d).toInt(), (20 * d).toInt(), (18 * d).toInt(), (18 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
        }

        val currentSizeDp = prefs.getInt("mascot_size_dp", 68)
        val avatarWrap = FrameLayout(this).apply {
            background = roundRect("#10141F", 99f, "#66FFD60A", 1.5f)
            setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (10 * d).toInt()
            }
        }
        mascotPreview = ImageView(this).apply {
            setImageResource(R.drawable.verity_mascot)
            val px = (currentSizeDp * d).toInt()
            layoutParams = FrameLayout.LayoutParams(px, px)
        }
        avatarWrap.addView(mascotPreview)

        val title = TextView(this).apply {
            text = "Верити Ассистент"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val subtitle = TextView(this).apply {
            text = "v4.0  •  Эмоции, Виджеты, Сценарии"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFD60A"))
            background = roundRect("#26FFD60A", 99f)
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6 * d).toInt()
                bottomMargin = (14 * d).toInt()
            }
        }

        val pillsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        pillOverlay = makeStatusPill("Окно") { openPermissionsFlow() }
        pillCamera = makeStatusPill("Камера") { openPermissionsFlow() }
        pillAcc = makeStatusPill("Экран") { openPermissionsFlow() }
        pillNotif = makeStatusPill("Чаты") { openPermissionsFlow() }
        pillsRow.addView(pillOverlay)
        pillsRow.addView(pillCamera)
        pillsRow.addView(pillAcc)
        pillsRow.addView(pillNotif)

        val curMood = MoodManager.getMood(this)
        moodBadge = TextView(this).apply {
            text = "Настроение: ${MoodManager.getLabel(curMood)}"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(MoodManager.getColorHex(curMood)))
            background = roundRect("#10141F", 99f, "#334155", 1f)
            setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (4 * d).toInt()
            }
        }
        moodHint = TextView(this).apply {
            text = MoodManager.getHint(curMood)
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (12 * d).toInt()
            }
        }
        heroCard.addView(avatarWrap)
        heroCard.addView(title)
        heroCard.addView(subtitle)
        heroCard.addView(moodBadge)
        heroCard.addView(moodHint)
        heroCard.addView(pillsRow)
        container.addView(heroCard)

        // ==================== ГЛАВНЫЕ КНОПКИ ====================
        val primaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
        }
        val btnAddOverlay = makeRoundedButton("✨  На экран", "#FFD60A", "#12141A", null) { startVerityOverlay() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f).apply {
                rightMargin = (8 * d).toInt()
            }
        }
        val btnPermissions = makeRoundedButton("🔐  Доступы", "#202738", "#FFFFFF", "#334155") { openPermissionsFlow() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        primaryRow.addView(btnAddOverlay)
        primaryRow.addView(btnPermissions)
        container.addView(primaryRow)

        // ==================== ИГРЫ С ВЕРИТИ (4 ИГРЫ) ====================
        val gamesCard = makeSectionCard("🎮  Игры с Верити")
        val gRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (8 * d).toInt()
            }
        }
        gRow1.addView(makeGridTile("♟️", "Шахматы", "Авто или ИИ", "#20283B", "#FFD60A") {
            startActivity(Intent(this, ChessActivity::class.java))
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = (8 * d).toInt()
        })
        gRow1.addView(makeGridTile("⭕", "Крестики", "Против Верити", "#20283B", "#67E8F9") {
            startActivity(Intent(this, GamesActivity::class.java).putExtra("game_tab", 0))
        })

        val gRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        gRow2.addView(makeGridTile("✊", "К-Н-Б", "Быстрый раунд", "#20283B", "#F9A8D4") {
            startActivity(Intent(this, GamesActivity::class.java).putExtra("game_tab", 1))
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = (8 * d).toInt()
        })
        gRow2.addView(makeGridTile("⚡", "Поймай", "Реакция 20с", "#20283B", "#6EE7B7") {
            startActivity(Intent(this, GamesActivity::class.java).putExtra("game_tab", 2))
        })

        gamesCard.addView(gRow1)
        gamesCard.addView(gRow2)
        container.addView(gamesCard)

        // ==================== ИНСТРУМЕНТЫ ====================
        val notesWidgetCard = makeSectionCard("⚡  Конспекты и Виджеты")
        val tRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        tRow1.addView(makeGridTile("📝", "Конспекты", "Заметки с экрана", "#20283B", "#A7F3D0") {
            openNotesDialog()
        }.apply { (layoutParams as LinearLayout.LayoutParams).rightMargin = (8 * d).toInt() })
        tRow1.addView(makeGridTile("📱", "Виджеты", "3 размера Duolingo", "#20283B", "#FDE68A") {
            openWidgetInfoDialog()
        })
        notesWidgetCard.addView(tRow1)
        container.addView(notesWidgetCard)


        // ==================== НАСТРОЙКИ ПОВЕДЕНИЯ ====================
        val settingsCard = makeSectionCard("⚙️  Поведение и Вид")

        val sizeLabel = TextView(this).apply {
            text = "Размер Верити на экране: ${currentSizeDp}dp"
            textSize = 13f
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        val sizeSeek = SeekBar(this).apply {
            max = 80
            progress = (currentSizeDp - 40).coerceIn(0, 80)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (10 * d).toInt()
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    val dp = progress + 40
                    sizeLabel.text = "Размер Верити на экране: ${dp}dp"
                    prefs.edit().putInt("mascot_size_dp", dp).apply()
                    val px = (dp * d).toInt()
                    mascotPreview.layoutParams = FrameLayout.LayoutParams(px, px)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val currentBubbleSec = prefs.getInt("bubble_duration_sec", 8)
        val bubbleLabel = TextView(this).apply {
            text = "Показывать сообщения: ${currentBubbleSec} сек"
            textSize = 13f
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        val bubbleSeek = SeekBar(this).apply {
            max = 17
            progress = (currentBubbleSec - 3).coerceIn(0, 17)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (10 * d).toInt()
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    val sec = progress + 3
                    bubbleLabel.text = "Показывать сообщения: ${sec} сек"
                    prefs.edit().putInt("bubble_duration_sec", sec).apply()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val notifyServiceUpdate = {
            if (FloatingVerityService.isRunning) {
                val svcIntent = Intent(this@MainActivity, FloatingVerityService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(svcIntent)
                } else {
                    startService(svcIntent)
                }
            }
        }

        val autoTalkSwitch = makeToggleRow("💬 Авто-сообщения (болтает сама)", prefs.getBoolean("auto_talk_enabled", true)) { isChecked ->
            prefs.edit().putBoolean("auto_talk_enabled", isChecked).apply()
            notifyServiceUpdate()
        }
        val screenReactSwitch = makeToggleRow("👀 ИИ комментирует экран (TikTok, игры)", prefs.getBoolean("screen_react_enabled", true)) { isChecked ->
            prefs.edit().putBoolean("screen_react_enabled", isChecked).apply()
            notifyServiceUpdate()
        }
        val notifReadSwitch = makeToggleRow("📩 Читать чаты вслух (без каналов)", prefs.getBoolean("notif_read_enabled", true)) { isChecked ->
            prefs.edit().putBoolean("notif_read_enabled", isChecked).apply()
            notifyServiceUpdate()
        }
        val wallBumpSwitch = makeToggleRow("💥 Реакция на удары об стены («Ай больно!»)", prefs.getBoolean("wall_bump_enabled", true)) { isChecked ->
            prefs.edit().putBoolean("wall_bump_enabled", isChecked).apply()
            notifyServiceUpdate()
        }

        settingsCard.addView(sizeLabel)
        settingsCard.addView(sizeSeek)
        settingsCard.addView(bubbleLabel)
        settingsCard.addView(bubbleSeek)
        settingsCard.addView(autoTalkSwitch)
        settingsCard.addView(screenReactSwitch)
        settingsCard.addView(notifReadSwitch)
        settingsCard.addView(wallBumpSwitch)
        container.addView(settingsCard)

        // ==================== ИИ, ПАМЯТЬ И РАЗРАБОТКА ====================
        val toolsCard = makeSectionCard("🧠  ИИ, Память и Сборка")
        toolsCard.addView(makeRoundedButton("🧠  Настроить ИИ, Модели и Голос", "#202636", "#FFD60A", "#33FFD60A") { openAiSettingsDialog() })
        toolsCard.addView(makeRoundedButton("🧩  Память и Привычки", "#202636", "#9CE3FF", "#3367E8F9") { openMemoryDialog() })
        toolsCard.addView(makeRoundedButton("🛠️  Для разработчика (APK)", "#1B202E", "#9AA3B2", "#2D3548") { openDeveloperPasswordDialog() }.apply {
            (layoutParams as LinearLayout.LayoutParams).bottomMargin = 0
        })
        container.addView(toolsCard)

        root.addView(container)
        setContentView(root)
        refreshPermissionStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshMoodUi()
        refreshPermissionStatus()
    }

    private fun refreshPermissionStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        val cameraOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val accOk = VerityAccessibilityService.instance != null
        val notifOk = VerityNotificationListener.instance != null

        fun updatePill(tv: TextView, label: String, ok: Boolean) {
            tv.text = "${if (ok) "●" else "○"} $label"
            tv.setTextColor(Color.parseColor(if (ok) "#34D399" else "#FB7185"))
            tv.background = roundRect(if (ok) "#1E34D399" else "#1EFB7185", 99f, if (ok) "#5534D399" else "#44FB7185", 1f)
        }
        updatePill(pillOverlay, "Окно", overlayOk)
        updatePill(pillCamera, "Камера", cameraOk)
        updatePill(pillAcc, "Экран", accOk)
        updatePill(pillNotif, "Чаты", notifOk)
    }

    private fun makeStatusPill(label: String, onClick: () -> Unit): TextView {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            text = "○ $label"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins((3 * d).toInt(), 0, (3 * d).toInt(), 0)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeSectionCard(header: String): LinearLayout {
        val d = resources.displayMetrics.density
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect("#161A25", 22f, "#272E42", 1f)
            setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
            addView(TextView(this@MainActivity).apply {
                text = header
                textSize = 14.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(0, 0, 0, (12 * d).toInt())
            })
        }
    }

    private fun makeGridTile(icon: String, title: String, sub: String, bgHex: String, accentHex: String, onClick: () -> Unit): LinearLayout {
        val d = resources.displayMetrics.density
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundRect(bgHex, 16f, "#334155", 1f)
            setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }

            addView(TextView(this@MainActivity).apply {
                text = "$icon  $title"
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(accentHex))
            })
            addView(TextView(this@MainActivity).apply {
                text = sub
                textSize = 11f
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding(0, (3 * d).toInt(), 0, 0)
            })
        }
    }

    private fun makeToggleRow(label: String, checked: Boolean, onChanged: (Boolean) -> Unit): CheckBox {
        val d = resources.displayMetrics.density
        return CheckBox(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.parseColor("#E2E8F0"))
            isChecked = checked
            setPadding((6 * d).toInt(), (6 * d).toInt(), 0, (6 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (4 * d).toInt()
            }
            setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
        }
    }

    private fun makeRoundedButton(label: String, bgHex: String, fgHex: String, strokeHex: String?, onClick: () -> Unit): Button {
        val d = resources.displayMetrics.density
        return Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(fgHex))
            background = roundRect(bgHex, 16f, strokeHex, if (strokeHex != null) 1f else 0f)
            setPadding((16 * d).toInt(), (13 * d).toInt(), (16 * d).toInt(), (13 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (10 * d).toInt()
            }
            setOnClickListener { onClick() }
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

    private fun openPermissionsFlow() {
        val items = arrayOf(
            "1. Поверх других окон (показывать Верити)",
            "2. Камера, Микрофон и Уведомления",
            "3. Спец. возможности (видеть экран, нажимать, рисовать, писать)",
            "4. Доступ к уведомлениям (читать и отвечать в чатах)",
            "5. Все настройки приложения Верити"
        )
        AlertDialog.Builder(this)
            .setTitle("Выдать настоящие разрешения")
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
                    4 -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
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
            .setTitle("Память и Привычки Верити")
            .setMessage("Верити автоматически запоминает важные факты из ваших команд, или вы можете вписать их вручную:")
            .setView(input)
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.edit().putString("verity_memory", input.text.toString().trim()).apply()
                Toast.makeText(this, "Память обновлена!", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Очистить") { _, _ ->
                prefs.edit().putString("verity_memory", "").apply()
                Toast.makeText(this, "Память очищена", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun openAiSettingsDialog() {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }

        val providerSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, AiClient.PROVIDERS)
            val savedProv = prefs.getString("ai_provider", "Gemini")
            setSelection(AiClient.PROVIDERS.indexOf(savedProv).coerceAtLeast(0))
        }

        val savedModel = prefs.getString("ai_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        val modelInput = EditText(this).apply {
            hint = "Модель (например gemini-3.5-flash-lite)"
            setText(savedModel)
        }

        val presetSpinner = Spinner(this)
        var initialBind = true
        providerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val prov = AiClient.PROVIDERS[pos]
                val models = AiClient.PRESET_MODELS[prov].orEmpty()
                presetSpinner.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, models)
                val idx = models.indexOf(modelInput.text.toString().trim())
                if (idx >= 0) presetSpinner.setSelection(idx)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        presetSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (initialBind) {
                    initialBind = false
                    return
                }
                val chosen = presetSpinner.selectedItem?.toString() ?: return
                modelInput.setText(chosen)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val keyInput = EditText(this).apply {
            hint = "API ключ от ИИ"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("ai_key", ""))
        }

        val promptInput = EditText(this).apply {
            hint = "Системный промт (характер Верити)"
            minLines = 3
            setText(prefs.getString("ai_prompt", "Ты Верити — весёлый и умный экранный помощник."))
        }

        val ttsSwitch = CheckBox(this).apply {
            text = "🔊 Озвучка голосом (Google TTS)"
            isChecked = prefs.getBoolean("tts_enabled", true)
        }

        val pitchSeek = SeekBar(this).apply {
            max = 15 // 0.5 .. 2.0
            progress = ((prefs.getFloat("tts_pitch", 1.1f) - 0.5f) * 10).toInt().coerceIn(0, 15)
        }

        box.addView(TextView(this).apply { text = "Провайдер ИИ:" })
        box.addView(providerSpinner)
        box.addView(TextView(this).apply { text = "Быстрый выбор модели:"; setPadding(0, 12, 0, 0) })
        box.addView(presetSpinner)
        box.addView(TextView(this).apply { text = "Название модели (можно вписать свою):"; setPadding(0, 12, 0, 0) })
        box.addView(modelInput)
        box.addView(TextView(this).apply { text = "API-ключ:"; setPadding(0, 12, 0, 0) })
        val tutorialBtn = Button(this).apply {
            text = "📖 Где взять API-ключ? (Тутор для 4 ИИ)"
            isAllCaps = false
            setOnClickListener { openApiTutorialDialog() }
        }
        box.addView(keyInput)
        box.addView(tutorialBtn)
        box.addView(TextView(this).apply { text = "Промт (личность Верити):"; setPadding(0, 12, 0, 0) })
        box.addView(promptInput)
        box.addView(ttsSwitch)
        box.addView(TextView(this).apply { text = "Тон голоса:"; setPadding(0, 8, 0, 0) })
        box.addView(pitchSeek)
        scroll.addView(box)

        AlertDialog.Builder(this)
            .setTitle("Настройки ИИ, Промта и Голоса")
            .setView(scroll)
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.edit()
                    .putString("ai_provider", providerSpinner.selectedItem.toString())
                    .putString("ai_model", modelInput.text.toString().trim())
                    .putString("ai_key", keyInput.text.toString().trim())
                    .putString("ai_prompt", promptInput.text.toString().trim())
                    .putBoolean("tts_enabled", ttsSwitch.isChecked)
                    .putFloat("tts_pitch", 0.5f + pitchSeek.progress / 10f)
                    .apply()
                Toast.makeText(this, "Настройки сохранены!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun startVerityOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Сначала выдайте разрешение «Поверх других окон»", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val intent = Intent(this, FloatingVerityService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        Toast.makeText(this, "Верити добавлена на экран!", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun openDeveloperPasswordDialog() {
        val input = EditText(this).apply {
            hint = "Введите пароль"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Режим разработчика")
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
        val prefs = getSharedPreferences("verity_dev", MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 10)
        }
        val repoInput = EditText(this).apply {
            hint = "Репозиторий (owner/repo)"
            setText(prefs.getString("repo", ""))
        }
        val tokenInput = EditText(this).apply {
            hint = "GitHub Token (ghp_...)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("token", ""))
        }
        box.addView(repoInput)
        box.addView(tokenInput)

        AlertDialog.Builder(this)
            .setTitle("Сборка APK через GitHub")
            .setView(box)
            .setPositiveButton("Сделать приложение APK") { _, _ ->
                val repo = repoInput.text.toString().trim()
                val token = tokenInput.text.toString().trim()
                prefs.edit().putString("repo", repo).putString("token", token).apply()
                triggerGitHubApkBuild(repo, token)
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun triggerGitHubApkBuild(repo: String, token: String) {
        if (repo.isEmpty() || token.isEmpty()) {
            Toast.makeText(this, "Укажите репозиторий и токен GitHub", Toast.LENGTH_SHORT).show()
            return
        }
        thread {
            try {
                val url = URL("https://api.github.com/repos/$repo/actions/workflows/build-apk.yml/dispatches")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }
                val body = JSONObject().put("ref", "main").toString()
                conn.outputStream.use { it.write(body.toByteArray()) }
                val code = conn.responseCode
                runOnUiThread {
                    if (code in 200..299) {
                        Toast.makeText(this, "Сборка APK запущена на GitHub!", Toast.LENGTH_LONG).show()
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$repo/actions")))
                    } else {
                        Toast.makeText(this, "Ошибка GitHub API: HTTP $code", Toast.LENGTH_LONG).show()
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
        mascotPreview.setImageResource(MoodManager.getIdleDrawable(mood))
        moodBadge.text = "Настроение: ${MoodManager.getLabel(mood)}"
        moodBadge.setTextColor(Color.parseColor(MoodManager.getColorHex(mood)))
        moodHint.text = MoodManager.getHint(mood)
        VerityWidgetHelper.updateAllWidgets(this)
    }

    private fun openNotesDialog() {
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("verity_notes", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        if (arr.length() == 0) {
            AlertDialog.Builder(this)
                .setTitle("📝 Конспекты экрана")
                .setMessage("Пока нет сохранённых конспектов. Открой любое окно, нажми на Верити -> «📝 Конспект», и он сохранится сюда!")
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
        AlertDialog.Builder(this)
            .setTitle("📱 Виджеты Верити (3 размера)")
            .setMessage(
                "Удерживай пустое место на рабочем столе -> «Виджеты» -> найди «Верити Ассистент».\n\n" +
                "Доступны 3 размера в стиле Duolingo (чёрный фон, Верити сверху, фраза по времени суток снизу):\n" +
                "• Верити (Квадрат 2×2)\n" +
                "• Верити (Средний Duolingo 3×2)\n" +
                "• Верити (Большой 4×3 с настроением)\n\n" +
                "Нажатие на виджет сразу открывает приложение!"
            )
            .setPositiveButton("Ок", null)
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
            "3️⃣ NVIDIA NIM (быстрые бесплатные лимиты):\n" +
            "• Сайт: https://build.nvidia.com/explore/discover\n" +
            "• Выбери модель (например Llama 3.1) -> «Get API Key» -> скопируй (nvapi-...).\n\n" +
            "4️⃣ Groq (сверхбыстрый ИИ, бесплатно):\n" +
            "• Сайт: https://console.groq.com/keys\n" +
            "• Войди -> «Create API Key» -> скопируй (gsk_...)."
        AlertDialog.Builder(this)
            .setTitle("📖 Где взять API-ключ?")
            .setMessage(text)
            .setPositiveButton("Понятно", null)
            .show()
    }

}
