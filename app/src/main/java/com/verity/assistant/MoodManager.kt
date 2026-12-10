package com.verity.assistant

import android.content.Context
import java.util.Locale

object MoodManager {
    const val MOOD_HAPPY = "happy"
    const val MOOD_ANGRY = "angry"
    const val MOOD_COOL = "cool"
    const val MOOD_SAD = "sad"

    fun normalize(raw: String?): String {
        return when (raw?.lowercase(Locale.getDefault())?.trim()) {
            MOOD_ANGRY, "сердитый", "злой" -> MOOD_ANGRY
            MOOD_COOL, "крутой", "roast" -> MOOD_COOL
            MOOD_SAD, "грустный", "печальный" -> MOOD_SAD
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
        MOOD_ANGRY -> "Разозлился! Поиграй с ним или скажи что-то доброе."
        MOOD_COOL -> "На стиле и раздаёт факты!"
        MOOD_SAD -> "Загрустил... Подбодри его игрой или комплиментом!"
        else -> "В отличном настроении!"
    }

    fun getColorHex(mood: String): String = when (normalize(mood)) {
        MOOD_ANGRY -> "#F87171"
        MOOD_COOL -> "#38BDF8"
        MOOD_SAD -> "#94A3B8"
        else -> "#FFD60A"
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
            "классный", "не злись", "ты супер", "крутой", "милый", "подбодр"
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
