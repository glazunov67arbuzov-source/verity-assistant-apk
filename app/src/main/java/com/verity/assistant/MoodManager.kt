package com.verity.assistant

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import java.util.Locale

object MoodManager {
    const val MOOD_HAPPY = "happy"
    const val MOOD_ANGRY = "angry"
    const val MOOD_COOL = "cool"
    const val MOOD_SAD = "sad"

    fun normalize(raw: String?): String {
        return when (raw?.lowercase(Locale.getDefault())?.trim()) {
            MOOD_ANGRY, "сердитый", "злой", "красный", "red" -> MOOD_ANGRY
            MOOD_COOL, "крутой", "roast", "циан", "cyan" -> MOOD_COOL
            MOOD_SAD, "грустный", "печальный", "синий", "blue" -> MOOD_SAD
            else -> MOOD_HAPPY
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
        MOOD_ANGRY -> "Разозлился! Будет ворчать и обзываться, пока не задобришь."
        MOOD_COOL -> "На стиле и раздаёт факты!"
        MOOD_SAD -> "Обиделся и грустит... Может не отвечать. Подбодри игрой!"
        else -> "В отличном настроении! Готов помогать."
    }

    fun getColorHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#FCA5A5"
        MOOD_COOL -> "#7DD3FC"
        MOOD_SAD -> "#93C5FD"
        else -> "#FFFFFF"
    }

    // ==================== WHITE-ACCENT GLASS PALETTE BY MOOD ====================

    fun getRootTopHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#1D1014"
        MOOD_COOL -> "#0E1821"
        MOOD_SAD -> "#0F1422"
        else -> "#181816"
    }

    fun getRootBottomHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#0C090B"
        MOOD_COOL -> "#080D12"
        MOOD_SAD -> "#080A12"
        else -> "#0B0C10"
    }

    fun getGlassCardTopHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#30F87171"
        MOOD_COOL -> "#2E38BDF8"
        MOOD_SAD -> "#2E60A5FA"
        else -> "#28FFFFFF"
    }

    fun getGlassCardBottomHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#1A181216"
        MOOD_COOL -> "#1A0F1A24"
        MOOD_SAD -> "#1A101628"
        else -> "#1C1E2430"
    }

    fun getGlassStrokeHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#88FCA5A5"
        MOOD_COOL -> "#88BAE6FD"
        MOOD_SAD -> "#8893C5FD"
        else -> "#88FFFFFF"
    }

    fun getGlassMenuBgHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#EA1B1014"
        MOOD_COOL -> "#EA0D1922"
        MOOD_SAD -> "#EA0E1322"
        else -> "#EA151820"
    }

    fun getGlassButtonBgHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#26F87171"
        MOOD_COOL -> "#2638BDF8"
        MOOD_SAD -> "#2660A5FA"
        else -> "#26FFFFFF"
    }

    fun makeRootBackground(mood: String): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor(getRootTopHex(mood)),
                Color.parseColor(getRootBottomHex(mood))
            )
        )
    }

    fun makeGlassCard(mood: String, density: Float, radiusDp: Float = 24f): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor(getGlassCardTopHex(mood)),
                Color.parseColor(getGlassCardBottomHex(mood))
            )
        ).apply {
            cornerRadius = radiusDp * density
            setStroke((1.2f * density).toInt().coerceAtLeast(1), Color.parseColor(getGlassStrokeHex(mood)))
        }
    }

    fun makeGlassButton(mood: String, density: Float, radiusDp: Float = 16f, highlight: Boolean = false): GradientDrawable {
        val top = if (highlight) "#4DFFFFFF" else getGlassButtonBgHex(mood)
        val bot = if (highlight) "#22FFFFFF" else "#181A2230"
        val stroke = if (highlight) "#CCFFFFFF" else getGlassStrokeHex(mood)
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(top), Color.parseColor(bot))
        ).apply {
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
