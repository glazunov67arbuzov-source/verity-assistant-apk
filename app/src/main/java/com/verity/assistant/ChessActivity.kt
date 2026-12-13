package com.verity.assistant

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class ChessActivity : AppCompatActivity() {

    private enum class OpponentMode { AUTO_VERITY, AI_VERITY }

    private data class Move(
        val r1: Int,
        val c1: Int,
        val r2: Int,
        val c2: Int,
        val isCastling: Boolean = false,
        val isEnPassant: Boolean = false
    ) {
        fun toUci(): String = "${'a' + c1}${8 - r1}${'a' + c2}${8 - r2}"
    }

    private data class StateSnapshot(
        val board: Array<CharArray>,
        val whiteTurn: Boolean,
        val castlingRights: BooleanArray,
        val epRow: Int,
        val epCol: Int
    )

    private var board = Array(8) { CharArray(8) { '.' } }
    private var whiteTurn = true
    private var castling = booleanArrayOf(true, true, true, true)
    private var epRow = -1
    private var epCol = -1
    private var gameOver = false
    private var aiThinking = false
    private var opponentMode = OpponentMode.AUTO_VERITY

    private var selectedR = -1
    private var selectedC = -1
    private var lastFromR = -1
    private var lastFromC = -1
    private var lastToR = -1
    private var lastToC = -1
    private var legalTargets = listOf<Move>()
    private val history = mutableListOf<StateSnapshot>()

    private lateinit var statusBanner: TextView
    private lateinit var modeBadge: TextView
    private lateinit var verityLiveBadge: TextView
    private lateinit var capturedBlackTv: TextView
    private lateinit var capturedWhiteTv: TextView
    private lateinit var grid: GridLayout
    private val cellViews = Array(8) { arrayOfNulls<TextView>(8) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        val curMood = MoodManager.getMood(this)
        val d = resources.displayMetrics.density
        opponentMode = if (prefs.getString("chess_mode", "auto") == "ai") {
            OpponentMode.AI_VERITY
        } else {
            OpponentMode.AUTO_VERITY
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = MoodManager.makeRootBackground(MoodManager.getThemeColor(this@ChessActivity))
            setPadding((14 * d).toInt(), (18 * d).toInt(), (14 * d).toInt(), (16 * d).toInt())
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (8 * d).toInt()
            }
        }
        val title = TextView(this).apply {
            text = "♟️ Шахматы"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val settingsBtn = Button(this).apply {
            text = "⚙️"
            textSize = 15f
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(MoodManager.getThemeColor(this@ChessActivity), d, 14f)
            layoutParams = LinearLayout.LayoutParams((46 * d).toInt(), (40 * d).toInt()).apply {
                rightMargin = (8 * d).toInt()
            }
            setOnClickListener { openChessSettingsDialog() }
        }
        val closeBtn = Button(this).apply {
            text = "✕"
            textSize = 14f
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(MoodManager.getThemeColor(this@ChessActivity), d, 14f)
            layoutParams = LinearLayout.LayoutParams((46 * d).toInt(), (40 * d).toInt())
            setOnClickListener { finish() }
        }
        header.addView(title)
        header.addView(settingsBtn)
        header.addView(closeBtn)
        root.addView(header)

        verityLiveBadge = TextView(this).apply {
            textSize = 11.5f
            gravity = Gravity.CENTER
            background = MoodManager.makeGlassButton(MoodManager.getThemeColor(this@ChessActivity), d, 99f)
            setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (6 * d).toInt()
            }
        }
        root.addView(verityLiveBadge)
        updateLiveVerityBadge()

        modeBadge = TextView(this).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, (8 * d).toInt())
            setOnClickListener { openChessSettingsDialog() }
        }
        root.addView(modeBadge)
        updateModeBadge()

        statusBanner = TextView(this).apply {
            text = "Твой ход (Белые)! Выбери фигуру."
            textSize = 13.5f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = MoodManager.makeGlassCard(MoodManager.getThemeColor(this@ChessActivity), d, 18f)
            setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (10 * d).toInt()
            }
        }
        root.addView(statusBanner)

        capturedBlackTv = TextView(this).apply {
            text = "Взято чёрных: —"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
            gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (4 * d).toInt()
            }
        }
        root.addView(capturedBlackTv)

        val dm = resources.displayMetrics
        val rankColW = (18 * d).toInt()
        val boardPx = (dm.widthPixels - (36 * d).toInt() - rankColW).coerceAtMost((dm.heightPixels * 0.48f).toInt())
        val cellPx = boardPx / 8

        val boardFrame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = MoodManager.makeGlassCard(MoodManager.getThemeColor(this@ChessActivity), d, 16f)
            setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (6 * d).toInt()
            }
        }

        val boardWithRanks = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val ranksCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(rankColW, cellPx * 8)
        }
        for (r in 0 until 8) {
            ranksCol.addView(TextView(this).apply {
                text = "${8 - r}"
                textSize = 10.5f
                setTextColor(Color.parseColor("#94A3B8"))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(rankColW, cellPx)
            })
        }

        grid = GridLayout(this).apply {
            rowCount = 8
            columnCount = 8
            layoutParams = LinearLayout.LayoutParams(cellPx * 8, cellPx * 8)
        }

        for (r in 0 until 8) {
            for (c in 0 until 8) {
                val cell = TextView(this).apply {
                    gravity = Gravity.CENTER
                    textSize = 23f
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = cellPx
                        height = cellPx
                        rowSpec = GridLayout.spec(r)
                        columnSpec = GridLayout.spec(c)
                    }
                    setOnClickListener { onCellClicked(r, c) }
                }
                cellViews[r][c] = cell
                grid.addView(cell)
            }
        }

        boardWithRanks.addView(ranksCol)
        boardWithRanks.addView(grid)
        boardFrame.addView(boardWithRanks)

        val filesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(rankColW, (2 * d).toInt(), 0, 0)
        }
        for (c in 0 until 8) {
            filesRow.addView(TextView(this).apply {
                text = "${'a' + c}"
                textSize = 10.5f
                setTextColor(Color.parseColor("#94A3B8"))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(cellPx, ViewGroup.LayoutParams.WRAP_CONTENT)
            })
        }
        boardFrame.addView(filesRow)
        root.addView(boardFrame)

        capturedWhiteTv = TextView(this).apply {
            text = "Взято белых: —"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
            gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (10 * d).toInt()
            }
        }
        root.addView(capturedWhiteTv)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val undoBtn = Button(this).apply {
            text = "↩️ Назад"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(MoodManager.getThemeColor(this@ChessActivity), d, 14f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = (5 * d).toInt() }
            setOnClickListener { undoMove() }
        }
        val cfgBtn = Button(this).apply {
            text = "⚙️ Режим"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(MoodManager.getThemeColor(this@ChessActivity), d, 14f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = (5 * d).toInt()
                rightMargin = (5 * d).toInt()
            }
            setOnClickListener { openChessSettingsDialog() }
        }
        val newBtn = Button(this).apply {
            text = "🔄 Новая"
            textSize = 13f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = MoodManager.makeGlassButton(MoodManager.getThemeColor(this@ChessActivity), d, 14f, highlight = true)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = (5 * d).toInt() }
            setOnClickListener { resetGame() }
        }
        controls.addView(undoBtn)
        controls.addView(cfgBtn)
        controls.addView(newBtn)
        root.addView(controls)

        setContentView(root)
        resetGame()
    }

    override fun onResume() {
        super.onResume()
        updateLiveVerityBadge()
    }

    private fun updateLiveVerityBadge() {
        if (FloatingVerityService.isRunning) {
            verityLiveBadge.text = "🟢 Верити на экране — играем с ним вживую"
            verityLiveBadge.setTextColor(Color.parseColor("#A7F3D0"))
        } else {
            verityLiveBadge.text = "⚪ Запусти Верити на экран, чтобы он играл с тобой вживую"
            verityLiveBadge.setTextColor(Color.parseColor("#CBD5E1"))
        }
    }

    private fun notifyScreenVerity(say: String) {
        if (!FloatingVerityService.isRunning) return
        try {
            val intent = Intent(FloatingVerityService.ACTION_CHESS_EVENT).apply {
                setPackage(packageName)
                putExtra("say", say)
            }
            sendBroadcast(intent)
        } catch (_: Exception) {}
    }

    private fun updateModeBadge() {
        modeBadge.text = if (opponentMode == OpponentMode.AI_VERITY) {
            "Режим: 🧠 ИИ Верити (через модель ИИ)  •  нажми ⚙️"
        } else {
            "Режим: 🤖 Авто-Верити (быстрый движок)  •  нажми ⚙️"
        }
    }

    private fun openChessSettingsDialog() {
        val options = arrayOf(
            "🤖 Авто-Верити (встроенный быстрый движок)",
            "🧠 ИИ Верити (ходит и комментирует через ИИ)"
        )
        val checked = if (opponentMode == OpponentMode.AI_VERITY) 1 else 0
        AlertDialog.Builder(this)
            .setTitle("Настройки шахмат")
            .setSingleChoiceItems(options, checked) { dialog, which ->
                opponentMode = if (which == 1) OpponentMode.AI_VERITY else OpponentMode.AUTO_VERITY
                getSharedPreferences("verity_prefs", MODE_PRIVATE).edit()
                    .putString("chess_mode", if (opponentMode == OpponentMode.AI_VERITY) "ai" else "auto")
                    .apply()
                updateModeBadge()
                dialog.dismiss()
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun resetGame() {
        val initRows = arrayOf(
            "rnbqkbnr",
            "pppppppp",
            "........",
            "........",
            "........",
            "........",
            "PPPPPPPP",
            "RNBQKBNR"
        )
        for (r in 0 until 8) {
            for (c in 0 until 8) {
                board[r][c] = initRows[r][c]
            }
        }
        whiteTurn = true
        castling = booleanArrayOf(true, true, true, true)
        epRow = -1
        epCol = -1
        selectedR = -1
        selectedC = -1
        lastFromR = -1
        lastFromC = -1
        lastToR = -1
        lastToC = -1
        legalTargets = emptyList()
        gameOver = false
        aiThinking = false
        history.clear()
        statusBanner.text = "Твой ход (Белые)! Удачи ♟️"
        renderBoard()
        if (FloatingVerityService.isRunning) {
            notifyScreenVerity("Новая партия в шахматы! Я за чёрных, ходи!")
        }
    }

    private fun undoMove() {
        if (aiThinking || history.isEmpty()) return
        val snap = if (history.size >= 2 && whiteTurn) {
            history.removeAt(history.size - 1)
            history.removeAt(history.size - 1)
        } else {
            history.removeAt(history.size - 1)
        }
        for (r in 0 until 8) board[r] = snap.board[r].copyOf()
        whiteTurn = snap.whiteTurn
        castling = snap.castlingRights.copyOf()
        epRow = snap.epRow
        epCol = snap.epCol
        selectedR = -1
        selectedC = -1
        lastFromR = -1
        lastFromC = -1
        lastToR = -1
        lastToC = -1
        legalTargets = emptyList()
        gameOver = false
        statusBanner.text = "Ход отменён! Твой ход (Белые)."
        renderBoard()
    }

    private fun formatBoardText(): String = buildString {
        for (r in 0 until 8) {
            append(8 - r).append(" ")
            for (c in 0 until 8) append(board[r][c])
            append("\n")
        }
        append("  abcdefgh")
    }

    private fun animatePieceAt(r: Int, c: Int, captured: Boolean) {
        val cell = cellViews[r][c] ?: return
        cell.scaleX = if (captured) 0.55f else 0.72f
        cell.scaleY = if (captured) 0.55f else 0.72f
        cell.alpha = 0.6f
        cell.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(240L)
            .setInterpolator(OvershootInterpolator(1.6f))
            .start()
    }

    private fun onCellClicked(r: Int, c: Int) {
        if (gameOver || aiThinking || !whiteTurn) return

        val chosenMove = legalTargets.firstOrNull { it.r2 == r && it.c2 == c }
        if (chosenMove != null) {
            val wasCapture = board[chosenMove.r2][chosenMove.c2] != '.' || chosenMove.isEnPassant
            saveHistory()
            applyMove(board, castling, chosenMove)
            lastFromR = chosenMove.r1
            lastFromC = chosenMove.c1
            lastToR = chosenMove.r2
            lastToC = chosenMove.c2
            selectedR = -1
            selectedC = -1
            legalTargets = emptyList()
            whiteTurn = false
            renderBoard()
            animatePieceAt(chosenMove.r2, chosenMove.c2, wasCapture)

            if (checkEndState(forWhite = false)) return

            aiThinking = true
            statusBanner.text = if (opponentMode == OpponentMode.AI_VERITY) {
                "ИИ Верити анализирует позицию... 🧠"
            } else {
                "Верити думает над ходом... ♟️"
            }

            val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
            val provider = prefs.getString("ai_provider", "Gemini") ?: "Gemini"
            val model = prefs.getString("ai_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
            val apiKey = prefs.getString("ai_key", "") ?: ""

            thread {
                var customBanner: String? = null
                val aiMove: Move? = if (opponentMode == OpponentMode.AI_VERITY) {
                    val blackMoves = getLegalMoves(board, false, castling, epRow, epCol)
                    val moveMap = blackMoves.associateBy { it.toUci() }
                    val (uci, say) = AiClient.askChessMove(
                        provider, model, apiKey, formatBoardText(), moveMap.keys.toList()
                    )
                    customBanner = say
                    val matched = uci?.let { moveMap[it] }
                    matched ?: findBestMove(board, castling, epRow, epCol, depth = 3)
                } else {
                    Thread.sleep(280L)
                    findBestMove(board, castling, epRow, epCol, depth = 3)
                }

                runOnUiThread {
                    aiThinking = false
                    var aiCaptured = false
                    if (aiMove != null) {
                        aiCaptured = board[aiMove.r2][aiMove.c2] != '.' || aiMove.isEnPassant
                        saveHistory()
                        applyMove(board, castling, aiMove)
                        lastFromR = aiMove.r1
                        lastFromC = aiMove.c1
                        lastToR = aiMove.r2
                        lastToC = aiMove.c2
                    }
                    whiteTurn = true
                    renderBoard()
                    if (aiMove != null) animatePieceAt(aiMove.r2, aiMove.c2, aiCaptured)

                    if (!checkEndState(forWhite = true)) {
                        val inCheck = isKingInCheck(board, true)
                        val msg = when {
                            inCheck -> "Шах тебе! ⚡ ${customBanner ?: "Твой ход."}"
                            !customBanner.isNullOrBlank() -> customBanner!!
                            aiCaptured -> "Забрал фигуру! ♟️ Твой ход."
                            else -> "Мой ход ${aiMove?.toUci() ?: ""}! Теперь ты."
                        }
                        statusBanner.text = msg
                        if (inCheck || aiCaptured || !customBanner.isNullOrBlank()) {
                            notifyScreenVerity(msg)
                        }
                    }
                }
            }
            return
        }

        val piece = board[r][c]
        if (piece in 'A'..'Z') {
            selectedR = r
            selectedC = c
            legalTargets = getLegalMoves(board, true, castling, epRow, epCol).filter { it.r1 == r && it.c1 == c }
            renderBoard()
        } else {
            selectedR = -1
            selectedC = -1
            legalTargets = emptyList()
            renderBoard()
        }
    }

    private fun saveHistory() {
        val copy = Array(8) { r -> board[r].copyOf() }
        history.add(StateSnapshot(copy, whiteTurn, castling.copyOf(), epRow, epCol))
    }

    private fun checkEndState(forWhite: Boolean): Boolean {
        val moves = getLegalMoves(board, forWhite, castling, epRow, epCol)
        if (moves.isEmpty()) {
            gameOver = true
            if (MoodManager.cheerUpFromGame(this)) {
                Toast.makeText(this, "Верити подбодрился от шахмат! 😊", Toast.LENGTH_SHORT).show()
            }
            val inCheck = isKingInCheck(board, forWhite)
            val msg = when {
                inCheck && !forWhite -> "Мат! Ты победил Верити! 🏆"
                inCheck && forWhite -> "Мат! Верити победил! 👑"
                else -> "Пат — ничья! 🤝"
            }
            statusBanner.text = msg
            notifyScreenVerity(msg)
            return true
        }
        return false
    }

    private fun updateCapturedTray() {
        val startCounts = mapOf('P' to 8, 'N' to 2, 'B' to 2, 'R' to 2, 'Q' to 1, 'p' to 8, 'n' to 2, 'b' to 2, 'r' to 2, 'q' to 1)
        val cur = mutableMapOf<Char, Int>()
        for (r in 0 until 8) for (c in 0 until 8) {
            val p = board[r][c]
            if (p != '.') cur[p] = (cur[p] ?: 0) + 1
        }
        val capBlack = StringBuilder()
        for (ch in listOf('q', 'r', 'b', 'n', 'p')) {
            val missing = (startCounts[ch] ?: 0) - (cur[ch] ?: 0)
            repeat(missing.coerceAtLeast(0)) { capBlack.append(pieceSymbol(ch)) }
        }
        val capWhite = StringBuilder()
        for (ch in listOf('Q', 'R', 'B', 'N', 'P')) {
            val missing = (startCounts[ch] ?: 0) - (cur[ch] ?: 0)
            repeat(missing.coerceAtLeast(0)) { capWhite.append(pieceSymbol(ch)) }
        }
        capturedBlackTv.text = "Твои трофеи: ${if (capBlack.isEmpty()) "—" else capBlack.toString()}"
        capturedWhiteTv.text = "Трофеи Верити: ${if (capWhite.isEmpty()) "—" else capWhite.toString()}"
    }

    private fun renderBoard() {
        updateCapturedTray()
        val targetSet = legalTargets.map { it.r2 * 8 + it.c2 }.toSet()
        val whiteInCheck = isKingInCheck(board, true)
        val blackInCheck = isKingInCheck(board, false)

        for (r in 0 until 8) {
            for (c in 0 until 8) {
                val cell = cellViews[r][c] ?: continue
                val isLight = (r + c) % 2 == 0
                val isSelected = r == selectedR && c == selectedC
                val isTarget = (r * 8 + c) in targetSet
                val isLast = (r == lastFromR && c == lastFromC) || (r == lastToR && c == lastToC)
                val p = board[r][c]
                val isCheckKing = (p == 'K' && whiteInCheck) || (p == 'k' && blackInCheck)

                val bgColor = when {
                    isCheckKing -> Color.parseColor("#DC2626")
                    isSelected -> Color.parseColor("#F59E0B")
                    isTarget && p != '.' -> Color.parseColor("#B91C1C")
                    isLast && isLight -> Color.parseColor("#E9D699")
                    isLast && !isLight -> Color.parseColor("#A48B4B")
                    isLight -> Color.parseColor("#E6D5B8")
                    else -> Color.parseColor("#8B6244")
                }
                cell.setBackgroundColor(bgColor)

                if (isTarget && p == '.') {
                    cell.text = "•"
                    cell.setTextColor(Color.parseColor("#166534"))
                } else {
                    cell.text = pieceSymbol(p)
                    cell.setTextColor(
                        if (p in 'A'..'Z') Color.parseColor("#FFFFFF")
                        else Color.parseColor("#14171F")
                    )
                }
            }
        }
    }

    private fun pieceSymbol(p: Char): String = when (p) {
        'K' -> "♔"
        'Q' -> "♕"
        'R' -> "♖"
        'B' -> "♗"
        'N' -> "♘"
        'P' -> "♙"
        'k' -> "♚"
        'q' -> "♛"
        'r' -> "♜"
        'b' -> "♝"
        'n' -> "♞"
        'p' -> "♟"
        else -> ""
    }

    private fun isWhitePiece(p: Char) = p in 'A'..'Z'
    private fun isBlackPiece(p: Char) = p in 'a'..'z'

    private fun applyMove(b: Array<CharArray>, cast: BooleanArray, m: Move) {
        val piece = b[m.r1][m.c1]
        b[m.r2][m.c2] = piece
        b[m.r1][m.c1] = '.'

        if (m.isEnPassant) b[m.r1][m.c2] = '.'
        if (m.isCastling) {
            if (m.c2 == 6) {
                b[m.r1][5] = b[m.r1][7]
                b[m.r1][7] = '.'
            } else if (m.c2 == 2) {
                b[m.r1][3] = b[m.r1][0]
                b[m.r1][0] = '.'
            }
        }

        if (piece == 'P' && m.r2 == 0) b[m.r2][m.c2] = 'Q'
        if (piece == 'p' && m.r2 == 7) b[m.r2][m.c2] = 'q'

        if (piece == 'K') { cast[0] = false; cast[1] = false }
        if (piece == 'k') { cast[2] = false; cast[3] = false }
        if (m.r1 == 7 && m.c1 == 7 || m.r2 == 7 && m.c2 == 7) cast[0] = false
        if (m.r1 == 7 && m.c1 == 0 || m.r2 == 7 && m.c2 == 0) cast[1] = false
        if (m.r1 == 0 && m.c1 == 7 || m.r2 == 0 && m.c2 == 7) cast[2] = false
        if (m.r1 == 0 && m.c1 == 0 || m.r2 == 0 && m.c2 == 0) cast[3] = false

        if ((piece == 'P' || piece == 'p') && abs(m.r2 - m.r1) == 2) {
            epRow = (m.r1 + m.r2) / 2
            epCol = m.c1
        } else {
            epRow = -1
            epCol = -1
        }
    }

    private fun getLegalMoves(
        b: Array<CharArray>,
        forWhite: Boolean,
        cast: BooleanArray,
        epR: Int,
        epC: Int
    ): List<Move> {
        val pseudo = getPseudoMoves(b, forWhite, cast, epR, epC)
        val legal = mutableListOf<Move>()
        for (m in pseudo) {
            val nb = Array(8) { r -> b[r].copyOf() }
            val nc = cast.copyOf()
            val savedEpR = epRow
            val savedEpC = epCol
            applyMove(nb, nc, m)
            epRow = savedEpR
            epCol = savedEpC
            if (!isKingInCheck(nb, forWhite)) {
                legal.add(m)
            }
        }
        return legal
    }

    private fun getPseudoMoves(
        b: Array<CharArray>,
        forWhite: Boolean,
        cast: BooleanArray,
        epR: Int,
        epC: Int
    ): List<Move> {
        val moves = mutableListOf<Move>()
        for (r in 0 until 8) {
            for (c in 0 until 8) {
                val p = b[r][c]
                if (p == '.') continue
                if (forWhite && !isWhitePiece(p)) continue
                if (!forWhite && !isBlackPiece(p)) continue

                when (p.lowercaseChar()) {
                    'p' -> {
                        val dir = if (forWhite) -1 else 1
                        val startRow = if (forWhite) 6 else 1
                        val nr = r + dir
                        if (nr in 0..7 && b[nr][c] == '.') {
                            moves.add(Move(r, c, nr, c))
                            if (r == startRow && b[r + 2 * dir][c] == '.') {
                                moves.add(Move(r, c, r + 2 * dir, c))
                            }
                        }
                        for (dc in listOf(-1, 1)) {
                            val nc = c + dc
                            if (nr in 0..7 && nc in 0..7) {
                                val target = b[nr][nc]
                                if (target != '.' && isWhitePiece(target) != forWhite) {
                                    moves.add(Move(r, c, nr, nc))
                                } else if (nr == epR && nc == epC) {
                                    moves.add(Move(r, c, nr, nc, isEnPassant = true))
                                }
                            }
                        }
                    }
                    'n' -> {
                        val jumps = arrayOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
                        for ((dr, dc) in jumps) {
                            val nr = r + dr
                            val nc = c + dc
                            if (nr in 0..7 && nc in 0..7) {
                                val t = b[nr][nc]
                                if (t == '.' || isWhitePiece(t) != forWhite) moves.add(Move(r, c, nr, nc))
                            }
                        }
                    }
                    'b' -> addSliding(b, r, c, forWhite, arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1), moves)
                    'r' -> addSliding(b, r, c, forWhite, arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1), moves)
                    'q' -> addSliding(
                        b, r, c, forWhite,
                        arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1),
                        moves
                    )
                    'k' -> {
                        for (dr in -1..1) {
                            for (dc in -1..1) {
                                if (dr == 0 && dc == 0) continue
                                val nr = r + dr
                                val nc = c + dc
                                if (nr in 0..7 && nc in 0..7) {
                                    val t = b[nr][nc]
                                    if (t == '.' || isWhitePiece(t) != forWhite) moves.add(Move(r, c, nr, nc))
                                }
                            }
                        }
                        if (forWhite && r == 7 && c == 4 && !isSquareAttacked(b, 7, 4, false)) {
                            if (cast[0] && b[7][5] == '.' && b[7][6] == '.' && b[7][7] == 'R' &&
                                !isSquareAttacked(b, 7, 5, false) && !isSquareAttacked(b, 7, 6, false)
                            ) {
                                moves.add(Move(7, 4, 7, 6, isCastling = true))
                            }
                            if (cast[1] && b[7][3] == '.' && b[7][2] == '.' && b[7][1] == '.' && b[7][0] == 'R' &&
                                !isSquareAttacked(b, 7, 3, false) && !isSquareAttacked(b, 7, 2, false)
                            ) {
                                moves.add(Move(7, 4, 7, 2, isCastling = true))
                            }
                        } else if (!forWhite && r == 0 && c == 4 && !isSquareAttacked(b, 0, 4, true)) {
                            if (cast[2] && b[0][5] == '.' && b[0][6] == '.' && b[0][7] == 'r' &&
                                !isSquareAttacked(b, 0, 5, true) && !isSquareAttacked(b, 0, 6, true)
                            ) {
                                moves.add(Move(0, 4, 0, 6, isCastling = true))
                            }
                            if (cast[3] && b[0][3] == '.' && b[0][2] == '.' && b[0][1] == '.' && b[0][0] == 'r' &&
                                !isSquareAttacked(b, 0, 3, true) && !isSquareAttacked(b, 0, 2, true)
                            ) {
                                moves.add(Move(0, 4, 0, 2, isCastling = true))
                            }
                        }
                    }
                }
            }
        }
        return moves
    }

    private fun addSliding(
        b: Array<CharArray>,
        r: Int,
        c: Int,
        forWhite: Boolean,
        dirs: Array<Pair<Int, Int>>,
        out: MutableList<Move>
    ) {
        for ((dr, dc) in dirs) {
            var nr = r + dr
            var nc = c + dc
            while (nr in 0..7 && nc in 0..7) {
                val t = b[nr][nc]
                if (t == '.') {
                    out.add(Move(r, c, nr, nc))
                } else {
                    if (isWhitePiece(t) != forWhite) out.add(Move(r, c, nr, nc))
                    break
                }
                nr += dr
                nc += dc
            }
        }
    }

    private fun isKingInCheck(b: Array<CharArray>, whiteKing: Boolean): Boolean {
        val target = if (whiteKing) 'K' else 'k'
        for (r in 0 until 8) {
            for (c in 0 until 8) {
                if (b[r][c] == target) {
                    return isSquareAttacked(b, r, c, !whiteKing)
                }
            }
        }
        return true
    }

    private fun isSquareAttacked(b: Array<CharArray>, row: Int, col: Int, byWhite: Boolean): Boolean {
        val pawn = if (byWhite) 'P' else 'p'
        val pawnRow = if (byWhite) row + 1 else row - 1
        if (pawnRow in 0..7) {
            if (col - 1 >= 0 && b[pawnRow][col - 1] == pawn) return true
            if (col + 1 <= 7 && b[pawnRow][col + 1] == pawn) return true
        }
        val knight = if (byWhite) 'N' else 'n'
        val jumps = arrayOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
        for ((dr, dc) in jumps) {
            val nr = row + dr
            val nc = col + dc
            if (nr in 0..7 && nc in 0..7 && b[nr][nc] == knight) return true
        }
        val king = if (byWhite) 'K' else 'k'
        for (dr in -1..1) {
            for (dc in -1..1) {
                if (dr == 0 && dc == 0) continue
                val nr = row + dr
                val nc = col + dc
                if (nr in 0..7 && nc in 0..7 && b[nr][nc] == king) return true
            }
        }
        val rook = if (byWhite) 'R' else 'r'
        val queen = if (byWhite) 'Q' else 'q'
        for ((dr, dc) in arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
            var nr = row + dr
            var nc = col + dc
            while (nr in 0..7 && nc in 0..7) {
                val t = b[nr][nc]
                if (t != '.') {
                    if (t == rook || t == queen) return true
                    break
                }
                nr += dr
                nc += dc
            }
        }
        val bishop = if (byWhite) 'B' else 'b'
        for ((dr, dc) in arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)) {
            var nr = row + dr
            var nc = col + dc
            while (nr in 0..7 && nc in 0..7) {
                val t = b[nr][nc]
                if (t != '.') {
                    if (t == bishop || t == queen) return true
                    break
                }
                nr += dr
                nc += dc
            }
        }
        return false
    }

    private fun pieceValue(p: Char): Int = when (p) {
        'p' -> 100
        'n' -> 320
        'b' -> 330
        'r' -> 500
        'q' -> 900
        'k' -> 20000
        'P' -> -100
        'N' -> -320
        'B' -> -330
        'R' -> -500
        'Q' -> -900
        'K' -> -20000
        else -> 0
    }

    private fun evaluateBoard(b: Array<CharArray>): Int {
        var score = 0
        for (r in 0 until 8) {
            for (c in 0 until 8) {
                val p = b[r][c]
                if (p == '.') continue
                score += pieceValue(p)
                val centerBonus = (3.5 - abs(3.5 - r) + 3.5 - abs(3.5 - c)).toInt() * 4
                if (isBlackPiece(p)) score += centerBonus else score -= centerBonus
            }
        }
        return score
    }

    private fun findBestMove(
        b: Array<CharArray>,
        cast: BooleanArray,
        epR: Int,
        epC: Int,
        depth: Int
    ): Move? {
        val moves = getLegalMoves(b, false, cast, epR, epC).shuffled()
        var bestMove: Move? = null
        var bestScore = Int.MIN_VALUE
        for (m in moves) {
            val nb = Array(8) { r -> b[r].copyOf() }
            val nc = cast.copyOf()
            val savedEpR = epRow
            val savedEpC = epCol
            applyMove(nb, nc, m)
            val nextEpR = epRow
            val nextEpC = epCol
            epRow = savedEpR
            epCol = savedEpC

            val score = minimax(nb, nc, nextEpR, nextEpC, depth - 1, Int.MIN_VALUE / 2, Int.MAX_VALUE / 2, false)
            if (score > bestScore) {
                bestScore = score
                bestMove = m
            }
        }
        return bestMove
    }

    private fun minimax(
        b: Array<CharArray>,
        cast: BooleanArray,
        epR: Int,
        epC: Int,
        depth: Int,
        alphaInit: Int,
        betaInit: Int,
        maximizingBlack: Boolean
    ): Int {
        if (depth == 0) return evaluateBoard(b)
        val moves = getLegalMoves(b, !maximizingBlack, cast, epR, epC)
        if (moves.isEmpty()) {
            return if (isKingInCheck(b, !maximizingBlack)) {
                if (maximizingBlack) -99999 - depth else 99999 + depth
            } else 0
        }
        var alpha = alphaInit
        var beta = betaInit
        if (maximizingBlack) {
            var best = Int.MIN_VALUE / 2
            for (m in moves) {
                val nb = Array(8) { r -> b[r].copyOf() }
                val nc = cast.copyOf()
                val savedEpR = epRow
                val savedEpC = epCol
                applyMove(nb, nc, m)
                val nextEpR = epRow
                val nextEpC = epCol
                epRow = savedEpR
                epCol = savedEpC

                best = max(best, minimax(nb, nc, nextEpR, nextEpC, depth - 1, alpha, beta, false))
                alpha = max(alpha, best)
                if (beta <= alpha) break
            }
            return best
        } else {
            var best = Int.MAX_VALUE / 2
            for (m in moves) {
                val nb = Array(8) { r -> b[r].copyOf() }
                val nc = cast.copyOf()
                val savedEpR = epRow
                val savedEpC = epCol
                applyMove(nb, nc, m)
                val nextEpR = epRow
                val nextEpC = epCol
                epRow = savedEpR
                epCol = savedEpC

                best = min(best, minimax(nb, nc, nextEpR, nextEpC, depth - 1, alpha, beta, true))
                beta = min(beta, best)
                if (beta <= alpha) break
            }
            return best
        }
    }
}
