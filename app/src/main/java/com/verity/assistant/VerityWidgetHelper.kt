package com.verity.assistant

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar

object VerityWidgetHelper {

    fun pickPhrase(hour: Int, mood: String): String {
        val pool = when (hour) {
            in 0..4 -> listOf("Не спится, да?")
            in 5..8 -> listOf("Доброе утро!", "Как дела?")
            in 9..11 -> listOf("Доброе утро!", "Как дела?", "Чем займёмся?")
            in 12..14 -> listOf("Уже пообедали?", "Как дела?", "Чем займёмся?")
            in 15..17 -> listOf("Чем займёмся?", "Хотите пообщаться?", "Как дела?")
            in 18..21 -> listOf("Добрый вечер!", "Есть вопросы?", "Хотите пообщаться?")
            else -> listOf("Добрых снов!", "Есть вопросы?")
        }
        return when (MoodManager.normalize(mood)) {
            MoodManager.MOOD_SAD -> when (hour) {
                in 0..4 -> "Не спится, да?"
                in 22..23 -> "Добрых снов..."
                else -> "Поиграем? Грустно..."
            }
            MoodManager.MOOD_ANGRY -> "Я вообще-то жду!"
            else -> pool.random()
        }
    }

    fun updateAllWidgets(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val providers = listOf(
            VerityWidgetSmallProvider::class.java to R.layout.widget_verity_small,
            VerityWidgetMediumProvider::class.java to R.layout.widget_verity_medium,
            VerityWidgetLargeProvider::class.java to R.layout.widget_verity_large
        )
        for ((cls, layoutId) in providers) {
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, cls))
            if (ids.isNotEmpty()) {
                updateWidgets(ctx, mgr, ids, layoutId)
            }
        }
    }

    fun updateWidgets(ctx: Context, mgr: AppWidgetManager, ids: IntArray, layoutId: Int) {
        val mood = MoodManager.getMood(ctx)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val phrase = pickPhrase(hour, mood)
        val drawableRes = MoodManager.getIdleDrawable(mood)

        val launchIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            ctx,
            layoutId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        for (id in ids) {
            val views = RemoteViews(ctx.packageName, layoutId)
            views.setImageViewResource(R.id.widgetMascot, drawableRes)
            views.setTextViewText(R.id.widgetText, phrase)
            views.setOnClickPendingIntent(R.id.widgetRoot, pi)
            if (layoutId == R.layout.widget_verity_large) {
                views.setTextViewText(R.id.widgetMood, MoodManager.getLabel(mood))
                views.setViewVisibility(R.id.widgetMood, View.VISIBLE)
            }
            mgr.updateAppWidget(id, views)
        }
    }
}

class VerityWidgetSmallProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        VerityWidgetHelper.updateWidgets(context, appWidgetManager, appWidgetIds, R.layout.widget_verity_small)
    }
}

class VerityWidgetMediumProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        VerityWidgetHelper.updateWidgets(context, appWidgetManager, appWidgetIds, R.layout.widget_verity_medium)
    }
}

class VerityWidgetLargeProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        VerityWidgetHelper.updateWidgets(context, appWidgetManager, appWidgetIds, R.layout.widget_verity_large)
    }
}
