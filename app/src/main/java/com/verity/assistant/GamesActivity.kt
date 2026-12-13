package com.verity.assistant

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import kotlin.random.Random

class GamesActivity : AppCompatActivity() {

    private lateinit var contentFrame: FrameLayout
    private lateinit var verityComment: TextView
    private lateinit var verityAvatar: ImageView
    private val handler = Handler(Looper.getMainLooper())
    private var activeTab = 0

    // Tic-Tac-Toe state
    private val tttBoard = Array(9) { "" }
    private var tttOver = false
    private var tttThinking = false
    private var tttWins = 0
    private var tttLosses = 0
    private val tttCells = arrayOfNulls<Button>(9)

    // RPS state (3-second countdown, Verity picks blindly at round start & reveals after 3s)
    private var rpsPlayer = 0
    private var rpsVerity = 0
    private var rpsRoundActive = false
    private var rpsTimeLeft = 3
    private var rpsPlayerChoice = -1
    private var rpsVerityChoice = -1
    private var rpsTimerRunnable: Runnable? = null

    // Catch Verity state
    private var catchScore = 0
    private var catchBest = 0
    private var catchTimeLeft = 20
    private var catchRunning = false
    private var catchTimerRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (MoodManager.cheerUpFromGame(this)) { Toast.makeText(this, "Верити рад поиграть с тобой! 😊", Toast.LENGTH_SHORT).show() }
        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        catchBest = prefs.getInt("catch_best_score", 0)
        activeTab = intent.getIntExtra("game_tab", 0).coerceIn(0, 2)

        val d = resources.displayMetrics.density
        val curMood = MoodManager.getMood(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = MoodManager.makeRootBackground(MoodManager.getThemeColor(this@GamesActivity))
            setPadding((16 * d).toInt(), (18 * d).toInt(), (16 * d).toInt(), (16 * d).toInt())
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (12 * d).toInt())
        }
        val backBtn = Button(this).apply {
            text = "← Назад"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(MoodManager.getThemeColor(this@GamesActivity), d, 14f)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            setOnClickListener { finish() }
        }
        val title = TextView(this).apply {
            text = "🎮 Игры с Верити"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        topBar.addView(backBtn)
        topBar.addView(title)
        root.addView(topBar)

        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = MoodManager.makeGlassCard(MoodManager.getThemeColor(this@GamesActivity), d, 18f)
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (12 * d).toInt()
            }
        }
        verityAvatar = ImageView(this).apply {
            setImageResource(MoodManager.getIdleDrawable(MoodManager.getMood(this@GamesActivity)))
            val sz = (44 * d).toInt()
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply { rightMargin = (10 * d).toInt() }
        }
        verityComment = TextView(this).apply {
            text = "Выбирай игру — посмотрим, кто победит! ⚡"
            textSize = 13f
            setTextColor(Color.parseColor("#E2E8F0"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        banner.addView(verityAvatar)
        banner.addView(verityComment)
        root.addView(banner)

        val tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (12 * d).toInt()
            }
        }
        val tabLabels = listOf("⭕ Крестики", "✊ КНБ", "⚡ Поймай", "♟️ Шахматы")
        val tabBtns = mutableListOf<Button>()
        fun updateTabs() {
            tabBtns.forEachIndexed { idx, b ->
                val sel = idx == activeTab
                b.setTextColor(Color.WHITE)
                b.background = MoodManager.makeGlassButton(MoodManager.getThemeColor(this@GamesActivity), d, 14f, highlight = sel)
            }
        }
        tabLabels.forEachIndexed { idx, label ->
            val btn = Button(this).apply {
                text = label
                textSize = 11.5f
                isAllCaps = false
                setTypeface(null, Typeface.BOLD)
                setPadding((4 * d).toInt(), (8 * d).toInt(), (4 * d).toInt(), (8 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 3) rightMargin = (5 * d).toInt()
                }
                setOnClickListener {
                    if (idx == 3) {
                        startActivity(Intent(this@GamesActivity, ChessActivity::class.java))
                        return@setOnClickListener
                    }
                    stopCatchGame()
                    stopRpsTimer()
                    tttThinking = false
                    activeTab = idx
                    updateTabs()
                    renderActiveGame()
                }
            }
            tabBtns.add(btn)
            tabsRow.addView(btn)
        }
        updateTabs()
        root.addView(tabsRow)

        contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(contentFrame)

        setContentView(root)
        renderActiveGame()
    }

    private fun say(text: String) {
        verityComment.text = text
        verityAvatar.setImageResource(R.drawable.verity_mascot_talk)
        handler.postDelayed({
            try { verityAvatar.setImageResource(MoodManager.getIdleDrawable(MoodManager.getMood(this@GamesActivity))) } catch (_: Exception) {}
        }, 700L)
    }

    private fun renderActiveGame() {
        contentFrame.removeAllViews()
        when (activeTab) {
            0 -> renderTicTacToe()
            1 -> renderRps()
            else -> renderCatchGame()
        }
    }

    // ==================== 1. КРЕСТИКИ-НОЛИКИ (С ЗАДЕРЖКОЙ РАЗДУМИЙ) ====================
    private fun renderTicTacToe() {
        val d = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = MoodManager.makeGlassCard(MoodManager.getThemeColor(this@GamesActivity), d, 22f)
            setPadding((16 * d).toInt(), (18 * d).toInt(), (16 * d).toInt(), (18 * d).toInt())
        }
        val scoreTv = TextView(this).apply {
            text = "Ты (X): $tttWins   •   Верити (O): $tttLosses"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#9CE3FF"))
            setPadding(0, 0, 0, (14 * d).toInt())
        }
        card.addView(scoreTv)

        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        for (r in 0..2) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0..2) {
                val idx = r * 3 + c
                val cell = Button(this).apply {
                    text = tttBoard[idx]
                    textSize = 26f
                    setTypeface(null, Typeface.BOLD)
                    background = roundRect("#202738", 16f, "#333E57", 1f)
                    val sz = (86 * d).toInt()
                    layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                        setMargins((4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
                    }
                    setOnClickListener {
                        if (tttOver || tttThinking || tttBoard[idx].isNotEmpty()) return@setOnClickListener
                        tttBoard[idx] = "X"
                        refreshTttCells(scoreTv)
                        if (checkTttWinner("X")) {
                            tttOver = true
                            tttWins++
                            refreshTttCells(scoreTv)
                            say("Ого, ты победил! Красивая партия! 🎉")
                            return@setOnClickListener
                        }
                        if (tttBoard.none { it.isEmpty() }) {
                            tttOver = true
                            say("Ничья! Никто не уступил 🤝")
                            return@setOnClickListener
                        }
                        tttThinking = true
                        verityComment.text = "Думаю над ходом... 🤔"
                        handler.postDelayed({
                            if (activeTab != 0 || tttOver) {
                                tttThinking = false
                                return@postDelayed
                            }
                            val move = pickVerityTttMove()
                            if (move >= 0) {
                                tttBoard[move] = "O"
                                refreshTttCells(scoreTv)
                                if (checkTttWinner("O")) {
                                    tttOver = true
                                    tttLosses++
                                    refreshTttCells(scoreTv)
                                    say("Ха! Моя взяла! Реванш? 😎")
                                } else if (tttBoard.none { it.isEmpty() }) {
                                    tttOver = true
                                    say("Ничья! Давай ещё разок 🤝")
                                } else {
                                    say("Твой ход! Думай внимательно 👀")
                                }
                            }
                            tttThinking = false
                        }, 750L)
                    }
                }
                tttCells[idx] = cell
                row.addView(cell)
            }
            grid.addView(row)
        }
        card.addView(grid)

        val resetBtn = Button(this).apply {
            text = "🔄 Новая партия"
            textSize = 14f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#12141A"))
            background = roundRect("#FFFFFF", 14f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (16 * d).toInt()
            }
            setOnClickListener {
                tttThinking = false
                for (i in 0..8) tttBoard[i] = ""
                tttOver = false
                refreshTttCells(scoreTv)
                say("Чистая доска! Ты ходишь первым (X) ⭕")
            }
        }
        card.addView(resetBtn)
        contentFrame.addView(card)
        refreshTttCells(scoreTv)
    }

    private fun refreshTttCells(scoreTv: TextView) {
        scoreTv.text = "Ты (X): $tttWins   •   Верити (O): $tttLosses"
        for (i in 0..8) {
            val v = tttBoard[i]
            tttCells[i]?.apply {
                text = v
                setTextColor(
                    when (v) {
                        "X" -> Color.parseColor("#FFFFFF")
                        "O" -> Color.parseColor("#67E8F9")
                        else -> Color.WHITE
                    }
                )
            }
        }
    }

    private fun checkTttWinner(p: String): Boolean {
        val lines = arrayOf(
            intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
            intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
            intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
        )
        return lines.any { l -> tttBoard[l[0]] == p && tttBoard[l[1]] == p && tttBoard[l[2]] == p }
    }

    private fun pickVerityTttMove(): Int {
        for (i in 0..8) if (tttBoard[i].isEmpty()) {
            tttBoard[i] = "O"
            val win = checkTttWinner("O")
            tttBoard[i] = ""
            if (win) return i
        }
        for (i in 0..8) if (tttBoard[i].isEmpty()) {
            tttBoard[i] = "X"
            val block = checkTttWinner("X")
            tttBoard[i] = ""
            if (block) return i
        }
        if (tttBoard[4].isEmpty()) return 4
        val corners = listOf(0, 2, 6, 8).filter { tttBoard[it].isEmpty() }
        if (corners.isNotEmpty()) return corners.random()
        val empty = (0..8).filter { tttBoard[it].isEmpty() }
        return if (empty.isNotEmpty()) empty.random() else -1
    }

    // ==================== 2. КАМЕНЬ-НОЖНИЦЫ-БУМАГА (ТАЙМЕР 3 СЕК) ====================
    private fun renderRps() {
        val d = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = MoodManager.makeGlassCard(MoodManager.getThemeColor(this@GamesActivity), d, 22f)
            setPadding((16 * d).toInt(), (18 * d).toInt(), (16 * d).toInt(), (18 * d).toInt())
        }
        val scoreTv = TextView(this).apply {
            text = "Ты: $rpsPlayer   •   Верити: $rpsVerity"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, (6 * d).toInt())
        }
        val timerTv = TextView(this).apply {
            text = "⏱️ Нажми «Раунд», у тебя будет 3 секунды!"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#67E8F9"))
            setPadding(0, 0, 0, (14 * d).toInt())
        }
        val arenaTv = TextView(this).apply {
            text = "❓  vs  ❓"
            textSize = 36f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundRect("#202738", 18f)
            setPadding((20 * d).toInt(), (22 * d).toInt(), (20 * d).toInt(), (22 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
        }
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (14 * d).toInt()
            }
        }
        val choices = listOf("🪨 Камень", "✂️ Ножницы", "📄 Бумага")
        val emojis = listOf("🪨", "✂️", "📄")
        val choiceBtns = mutableListOf<Button>()
        fun highlightChoice(sel: Int) {
            choiceBtns.forEachIndexed { idx, btn ->
                val isSel = idx == sel
                btn.background = roundRect(
                    if (isSel) "#2B3B5E" else "#242C40",
                    14f,
                    if (isSel) "#FFFFFF" else "#3A4663",
                    if (isSel) 2f else 1f
                )
            }
        }
        choices.forEachIndexed { idx, label ->
            val b = Button(this).apply {
                text = label
                textSize = 13f
                isAllCaps = false
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = roundRect("#242C40", 14f, "#3A4663", 1f)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 2) rightMargin = (8 * d).toInt()
                }
                setPadding(6, (15 * d).toInt(), 6, (15 * d).toInt())
                setOnClickListener {
                    if (!rpsRoundActive) {
                        say("Сначала нажми «▶️ Раунд (3 сек)»!")
                        return@setOnClickListener
                    }
                    rpsPlayerChoice = idx
                    highlightChoice(idx)
                    arenaTv.text = "${emojis[idx]}  vs  🔒"
                    say("Выбор принят! Ждём окончания 3 секунд... ⏱️")
                }
            }
            choiceBtns.add(b)
            btnRow.addView(b)
        }

        val startRoundBtn = Button(this).apply {
            text = "▶️ Раунд (3 сек)"
            textSize = 14f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#12141A"))
            background = roundRect("#FFFFFF", 14f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnClickListener {
                stopRpsTimer()
                rpsRoundActive = true
                rpsTimeLeft = 3
                rpsPlayerChoice = -1
                // Верити выбирает вслепую ДО того, как выберет игрок!
                rpsVerityChoice = Random.nextInt(3)
                highlightChoice(-1)
                arenaTv.text = "❓  vs  🔒"
                timerTv.text = "⏱️ Осталось: 3 сек!"
                timerTv.setTextColor(Color.parseColor("#34D399"))
                say("Я уже загадала! У тебя 3 секунды выбрать ⏱️")
                rpsTimerRunnable = object : Runnable {
                    override fun run() {
                        if (!rpsRoundActive) return
                        rpsTimeLeft--
                        if (rpsTimeLeft <= 0) {
                            rpsRoundActive = false
                            val v = rpsVerityChoice
                            val p = rpsPlayerChoice
                            if (p < 0) {
                                rpsVerity++
                                arenaTv.text = "⌛  vs  ${emojis[v]}"
                                timerTv.text = "⏰ Время вышло!"
                                timerTv.setTextColor(Color.parseColor("#FB7185"))
                                say("Время вышло — ты не успел! Я выбрала ${emojis[v]} 😎")
                            } else {
                                arenaTv.text = "${emojis[p]}  vs  ${emojis[v]}"
                                timerTv.text = "⏱️ Стоп! Вскрываемся!"
                                timerTv.setTextColor(Color.WHITE)
                                when {
                                    p == v -> say("Ничья! Мы оба выбрали ${emojis[v]} 😄")
                                    (p == 0 && v == 1) || (p == 1 && v == 2) || (p == 2 && v == 0) -> {
                                        rpsPlayer++
                                        say("Ты победил! Я ставила на ${emojis[v]} 😉")
                                    }
                                    else -> {
                                        rpsVerity++
                                        say("Моя победа! Я загадала ${emojis[v]} ⚡")
                                    }
                                }
                            }
                            scoreTv.text = "Ты: $rpsPlayer   •   Верити: $rpsVerity"
                        } else {
                            timerTv.text = "⏱️ Осталось: $rpsTimeLeft сек!"
                            if (rpsTimeLeft == 1) timerTv.setTextColor(Color.parseColor("#FB7185"))
                            handler.postDelayed(this, 1000L)
                        }
                    }
                }
                handler.postDelayed(rpsTimerRunnable!!, 1000L)
            }
        }

        card.addView(scoreTv)
        card.addView(timerTv)
        card.addView(arenaTv)
        card.addView(btnRow)
        card.addView(startRoundBtn)
        contentFrame.addView(card)
    }

    private fun stopRpsTimer() {
        rpsRoundActive = false
        rpsTimerRunnable?.let { handler.removeCallbacks(it) }
        rpsTimerRunnable = null
    }

    // ==================== 3. ПОЙМАЙ ВЕРИТИ (РЕАКЦИЯ 20 СЕК) ====================
    private fun renderCatchGame() {
        val d = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = MoodManager.makeGlassCard(MoodManager.getThemeColor(this@GamesActivity), d, 22f)
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
        }
        val infoTv = TextView(this).apply {
            text = "Очки: 0   •   Время: 20с   •   Рекорд: $catchBest"
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#67E8F9"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        val arena = FrameLayout(this).apply {
            background = roundRect("#10141E", 18f, "#2E3852", 1f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val target = ImageView(this).apply {
            setImageResource(MoodManager.getIdleDrawable(MoodManager.getMood(this@GamesActivity)))
            val sz = (64 * d).toInt()
            layoutParams = FrameLayout.LayoutParams(sz, sz)
            visibility = View.INVISIBLE
        }
        arena.addView(target)

        fun moveTargetRandomly() {
            val maxW = (arena.width - target.width).coerceAtLeast(40)
            val maxH = (arena.height - target.height).coerceAtLeast(40)
            target.x = Random.nextInt(maxW).toFloat()
            target.y = Random.nextInt(maxH).toFloat()
        }

        target.setOnClickListener {
            if (!catchRunning) return@setOnClickListener
            catchScore++
            infoTv.text = "Очки: $catchScore   •   Время: ${catchTimeLeft}с   •   Рекорд: $catchBest"
            moveTargetRandomly()
        }

        val startBtn = Button(this).apply {
            text = "⚡ Старт (20 секунд)"
            textSize = 14f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#12141A"))
            background = roundRect("#FFFFFF", 14f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (10 * d).toInt()
            }
            setOnClickListener {
                stopCatchGame()
                catchScore = 0
                catchTimeLeft = 20
                catchRunning = true
                target.visibility = View.VISIBLE
                moveTargetRandomly()
                say("Лови меня быстрее! Я быстрая! ⚡")
                infoTv.text = "Очки: 0   •   Время: 20с   •   Рекорд: $catchBest"
                catchTimerRunnable = object : Runnable {
                    override fun run() {
                        if (!catchRunning) return
                        catchTimeLeft--
                        if (catchTimeLeft <= 0) {
                            catchRunning = false
                            target.visibility = View.INVISIBLE
                            if (catchScore > catchBest) {
                                catchBest = catchScore
                                getSharedPreferences("verity_prefs", MODE_PRIVATE).edit()
                                    .putInt("catch_best_score", catchBest).apply()
                            }
                            infoTv.text = "Финиш! Очки: $catchScore   •   Рекорд: $catchBest"
                            say("Время вышло! Ты поймал меня $catchScore раз(а)! 🏆")
                        } else {
                            infoTv.text = "Очки: $catchScore   •   Время: ${catchTimeLeft}с   •   Рекорд: $catchBest"
                            handler.postDelayed(this, 1000L)
                        }
                    }
                }
                handler.postDelayed(catchTimerRunnable!!, 1000L)
            }
        }

        card.addView(infoTv)
        card.addView(arena)
        card.addView(startBtn)
        contentFrame.addView(card)
    }

    private fun stopCatchGame() {
        catchRunning = false
        catchTimerRunnable?.let { handler.removeCallbacks(it) }
        catchTimerRunnable = null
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

    override fun onDestroy() {
        super.onDestroy()
        stopCatchGame()
        stopRpsTimer()
        handler.removeCallbacksAndMessages(null)
    }
}
