package com.verity.assistant

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import java.util.Locale

object MoodManager {
    const val MOOD_HAPPY = "happy"
    const val MOOD_ANGRY = "angry"
    const val MOOD_COOL = "cool"
    const val MOOD_SAD = "sad"

    const val THEME_GOLD = "gold"
    const val THEME_RED = "red"
    const val THEME_CYAN = "cyan"
    const val THEME_BLUE = "blue"

    fun normalize(raw: String?): String {
        return when (raw?.lowercase(Locale.getDefault())?.trim()) {
            MOOD_ANGRY, "сердитый", "злой" -> MOOD_ANGRY
            MOOD_COOL, "крутой", "roast" -> MOOD_COOL
            MOOD_SAD, "грустный", "печальный" -> MOOD_SAD
            else -> MOOD_HAPPY
        }
    }

    fun normalizeTheme(raw: String?): String {
        return when (raw?.lowercase(Locale.getDefault())?.trim()) {
            THEME_RED, "красный", MOOD_ANGRY -> THEME_RED
            THEME_CYAN, "циан", MOOD_COOL -> THEME_CYAN
            THEME_BLUE, "синий", MOOD_SAD -> THEME_BLUE
            else -> THEME_GOLD
        }
    }

    fun getMood(ctx: Context): String {
        val prefs = ctx.getSharedPreferences("verity_prefs", Context.MODE_PRIVATE)
        return normalize(prefs.getString("verity_mood", MOOD_HAPPY))
    }

    fun setMood(ctx: Context, mood: String) {
        val norm = normalize(mood)
        ctx.getSharedPreferences("verity_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("verity_mood", norm)
            .apply()
        VerityWidgetHelper.updateAllWidgets(ctx)
    }

    fun getThemeColor(ctx: Context): String {
        val prefs = ctx.getSharedPreferences("verity_prefs", Context.MODE_PRIVATE)
        return normalizeTheme(prefs.getString("verity_theme_color", THEME_GOLD))
    }

    fun setThemeColor(ctx: Context, theme: String) {
        val norm = normalizeTheme(theme)
        ctx.getSharedPreferences("verity_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("verity_theme_color", norm)
            .apply()
    }

    fun getIdleDrawable(mood: String): Int = when (normalize(mood)) {
        MOOD_ANGRY -> R.drawable.verity_angry
        MOOD_COOL -> R.drawable.verity_cool
        MOOD_SAD -> R.drawable.verity_sad
        else -> R.drawable.verity_mascot
    }

    fun getTalkDrawable(mood: String): Int = when (normalize(mood)) {
        MOOD_ANGRY -> R.drawable.verity_angry_talk
        MOOD_COOL -> R.drawable.verity_cool_talk
        MOOD_SAD -> R.drawable.verity_sad_talk
        else -> R.drawable.verity_mascot_talk
    }

    fun getLabel(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "😠 Сердитый"
        MOOD_COOL -> "😎 Крутой"
        MOOD_SAD -> "😢 Грустный"
        else -> "😊 Довольный"
    }

    fun getHint(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "Разозлился! Будет ворчать и обзываться."
        MOOD_COOL -> "На стиле и раздаёт факты!"
        MOOD_SAD -> "Обиделся и грустит... Подбодри игрой!"
        else -> "В отличном настроении!"
    }

    fun getColorHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#FCA5A5"
        MOOD_COOL -> "#7DD3FC"
        MOOD_SAD -> "#93C5FD"
        else -> "#FFFFFF"
    }

    // ==================== FROSTED GLASS PALETTE BY THEME COLOR ====================

    fun getGlassCardTopHex(theme: String): String = when (normalizeTheme(theme)) {
        THEME_RED -> "#38EF4444"
        THEME_CYAN -> "#3822D3EE"
        THEME_BLUE -> "#383B82F6"
        else -> "#36FFFFFF"
    }

    fun getGlassCardMidHex(theme: String): String = when (normalizeTheme(theme)) {
        THEME_RED -> "#20451A22"
        THEME_CYAN -> "#20163442"
        THEME_BLUE -> "#20172542"
        else -> "#222A2E38"
    }

    fun getGlassCardBottomHex(theme: String): String = when (normalizeTheme(theme)) {
        THEME_RED -> "#1C1A0E12"
        THEME_CYAN -> "#1C0E1B24"
        THEME_BLUE -> "#1C0F1626"
        else -> "#1C161920"
    }

    fun getGlassStrokeHex(theme: String): String = when (normalizeTheme(theme)) {
        THEME_RED -> "#BBFCA5A5"
        THEME_CYAN -> "#BBA5F3FC"
        THEME_BLUE -> "#BB93C5FD"
        else -> "#BBFFFFFF"
    }

    fun getGlassMenuBgTopHex(theme: String): String = when (normalizeTheme(theme)) {
        THEME_RED -> "#D93A1820"
        THEME_CYAN -> "#D917313E"
        THEME_BLUE -> "#D917243E"
        else -> "#D9262B35"
    }

    fun getGlassMenuBgBottomHex(theme: String): String = when (normalizeTheme(theme)) {
        THEME_RED -> "#E81A0E12"
        THEME_CYAN -> "#E80E1822"
        THEME_BLUE -> "#E80F1424"
        else -> "#E814171F"
    }

    fun getGlowOrbHex(theme: String): String = when (normalizeTheme(theme)) {
        THEME_RED -> "#36EF4444"
        THEME_CYAN -> "#3622D3EE"
        THEME_BLUE -> "#363B82F6"
        else -> "#2CFFF3C4"
    }

    fun makeRootBackground(theme: String): LayerDrawable {
        val t = normalizeTheme(theme)
        val base = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor("#11141B"),
                Color.parseColor("#0A0C10")
            )
        )
        val orb = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = 720f
            setGradientCenter(0.5f, 0.22f)
            colors = intArrayOf(
                Color.parseColor(getGlowOrbHex(t)),
                Color.parseColor("#000A0C10")
            )
        }
        return LayerDrawable(arrayOf(base, orb))
    }

    fun makeGlassCard(theme: String, density: Float, radiusDp: Float = 24f): GradientDrawable {
        val t = normalizeTheme(theme)
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor(getGlassCardTopHex(t)),
                Color.parseColor(getGlassCardMidHex(t)),
                Color.parseColor(getGlassCardBottomHex(t))
            )
        ).apply {
            cornerRadius = radiusDp * density
            setStroke((1.25f * density).toInt().coerceAtLeast(1), Color.parseColor(getGlassStrokeHex(t)))
        }
    }

    fun makeGlassButton(theme: String, density: Float, radiusDp: Float = 99f, highlight: Boolean = false): GradientDrawable {
        val t = normalizeTheme(theme)
        val colors = if (highlight) {
            when (t) {
                THEME_RED -> intArrayOf(Color.parseColor("#66FCA5A5"), Color.parseColor("#33EF4444"), Color.parseColor("#221E1216"))
                THEME_CYAN -> intArrayOf(Color.parseColor("#66A5F3FC"), Color.parseColor("#3322D3EE"), Color.parseColor("#220E1D26"))
                THEME_BLUE -> intArrayOf(Color.parseColor("#6693C5FD"), Color.parseColor("#333B82F6"), Color.parseColor("#22101829"))
                else -> intArrayOf(Color.parseColor("#66FFFFFF"), Color.parseColor("#38FFFFFF"), Color.parseColor("#22FFFFFF"))
            }
        } else {
            intArrayOf(
                Color.parseColor("#28FFFFFF"),
                Color.parseColor("#14FFFFFF")
            )
        }
        val stroke = if (highlight) "#E6FFFFFF" else getGlassStrokeHex(t)
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            cornerRadius = radiusDp * density
            setStroke((1.2f * density).toInt().coerceAtLeast(1), Color.parseColor(stroke))
        }
    }

    fun cheerUpFromGame(ctx: Context): Boolean {
        val cur = getMood(ctx)
        return if (cur == MOOD_ANGRY || cur == MOOD_SAD) {
            setMood(ctx, MOOD_HAPPY)
            true
        } else {
            false
        }
    }

    fun isKindMessage(text: String): Boolean {
        val q = text.lowercase(Locale.getDefault())
        val keys = listOf(
            "молодец", "красава", "красавчик", "умница", "люблю", "лучший",
            "не грусти", "прости", "извини", "спасибо", "хороший", "обожаю",
            "классный", "не злись", "ты супер", "крутой", "милый", "подбодр", "извиняюсь"
        )
        return keys.any { q.contains(it) }
    }

    fun isInsultText(text: String): Boolean {
        val q = text.lowercase(Locale.getDefault())
        val keys = listOf(
            "тупой", "идиот", "дурак", "ненавижу", "урод", "бесишь", "отстой",
            "мусор", "бесполезный", "заткнись", "дебил", "даун", "чмо", "конченый",
            "пошел", "пошёл", "ублюдок", "скотина", "тварь", "хуйня", "говно"
        )
        return keys.any { q.contains(it) }
    }

    fun isRoastText(text: String): Boolean {
        val q = text.lowercase(Locale.getDefault())
        val keys = listOf(
            "лох", "нуб", "кринж", "слабак", "слит", "клоун", "отдыхай",
            "позорище", "бездарь", "тупица", "иди поплачь", "легчайшая",
            "унижен", "развалил", "по фактам", "засрал", "тролл", "не вывез"
        )
        return keys.any { q.contains(it) }
    }
}
