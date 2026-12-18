package com.verity.assistant

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object CrashLogger {
    private const val TAG = "VerityCrash"
    private const val FILE_NAME = "crash.txt"
    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                val report = buildString {
                    append("=== Верити Ассистент v4.6 CRASH ===\n")
                    append("Время: ").append(ts).append("\n")
                    append("Поток: ").append(thread.name).append("\n")
                    append("Устройство: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                        .append(" (Android ").append(Build.VERSION.RELEASE).append(" / SDK ").append(Build.VERSION.SDK_INT).append(")\n\n")
                    append(sw.toString())
                }
                File(appCtx.filesDir, FILE_NAME).writeText(report, Charsets.UTF_8)
                Log.e(TAG, report)
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun record(context: Context, where: String, throwable: Throwable) {
        try {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val report = buildString {
                append("=== Верити Ассистент v4.6 ERROR ($where) ===\n")
                append("Время: ").append(ts).append("\n")
                append("Устройство: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                    .append(" (Android ").append(Build.VERSION.RELEASE).append(" / SDK ").append(Build.VERSION.SDK_INT).append(")\n\n")
                append(sw.toString())
            }
            File(context.applicationContext.filesDir, FILE_NAME).writeText(report, Charsets.UTF_8)
            Log.e(TAG, report)
        } catch (_: Throwable) {}
    }

    fun readLastCrash(context: Context): String {
        return try {
            val f = File(context.applicationContext.filesDir, FILE_NAME)
            if (f.exists()) f.readText(Charsets.UTF_8).trim() else ""
        } catch (_: Throwable) {
            ""
        }
    }

    fun clearLastCrash(context: Context) {
        try {
            val f = File(context.applicationContext.filesDir, FILE_NAME)
            if (f.exists()) f.delete()
        } catch (_: Throwable) {}
    }
}

object VerityWidgetHelper {
    private const val TAG = "VerityWidget"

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

    /**
     * Requests pinning a widget of the chosen provider onto the home screen (Android 8+).
     * Returns (requestedOk, userMessage).
     */
    fun requestPinWidget(ctx: Context, providerClass: Class<out AppWidgetProvider>): Pair<Boolean, String> {
        return try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                return false to "Удерживай пустое место на рабочем столе → Виджеты → Верити Ассистент."
            }
            val mgr = AppWidgetManager.getInstance(ctx)
            if (!mgr.isRequestPinAppWidgetSupported) {
                return false to "Автодобавление не поддерживается этим лаунчером.\n\nУдерживай пустое место на рабочем столе → Виджеты → Верити Ассистент."
            }
            val provider = ComponentName(ctx, providerClass)
            val callbackIntent = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val successCallback = PendingIntent.getActivity(
                ctx,
                providerClass.hashCode(),
                callbackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val ok = mgr.requestPinAppWidget(provider, null, successCallback)
            if (ok) {
                true to "Запрос отправлен! Подтверди добавление виджета на экран.\n(На Xiaomi / MIUI / HyperOS может понадобиться разрешение «Ярлыки на рабочем столе» в настройках приложения.)"
            } else {
                false to "Лаунчер отклонил запрос.\n\nДобавь вручную: удерживай рабочий стол → Виджеты → Верити Ассистент.\nНа Xiaomi включи «Ярлыки на рабочем столе» в «Других разрешениях»."
            }
        } catch (e: Throwable) {
            Log.e(TAG, "requestPinWidget failed", e)
            false to "Не удалось закрепить виджет (${e.javaClass.simpleName}).\n\nДобавь вручную: удерживай рабочий стол → Виджеты → Верити Ассистент."
        }
    }

    fun updateAllWidgets(ctx: Context) {
        try {
            val mgr = AppWidgetManager.getInstance(ctx)
            val providers = listOf(
                VerityWidgetSmallProvider::class.java to R.layout.widget_verity_small,
                VerityWidgetMediumProvider::class.java to R.layout.widget_verity_medium,
                VerityWidgetLargeProvider::class.java to R.layout.widget_verity_large
            )
            for ((cls, layoutId) in providers) {
                try {
                    val ids = mgr.getAppWidgetIds(ComponentName(ctx, cls))
                    if (ids != null && ids.isNotEmpty()) {
                        updateWidgets(ctx, mgr, ids, layoutId)
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed updating provider ${cls.simpleName}", e)
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "updateAllWidgets failed", e)
        }
    }

    fun updateWidgets(ctx: Context, mgr: AppWidgetManager, ids: IntArray, layoutId: Int) {
        try {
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
                try {
                    val views = RemoteViews(ctx.packageName, layoutId)
                    views.setImageViewResource(R.id.widgetMascot, drawableRes)
                    views.setTextViewText(R.id.widgetText, phrase)
                    views.setOnClickPendingIntent(R.id.widgetRoot, pi)
                    if (layoutId == R.layout.widget_verity_large) {
                        views.setTextViewText(R.id.widgetMood, MoodManager.getLabel(mood))
                        views.setViewVisibility(R.id.widgetMood, View.VISIBLE)
                    }
                    mgr.updateAppWidget(id, views)
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed updating widget id=$id layout=$layoutId", e)
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "updateWidgets failed", e)
        }
    }
}

class VerityWidgetSmallProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        try {
            VerityWidgetHelper.updateWidgets(context, appWidgetManager, appWidgetIds, R.layout.widget_verity_small)
        } catch (e: Throwable) {
            Log.e("VerityWidget", "Small onUpdate failed", e)
        }
    }
}

class VerityWidgetMediumProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        try {
            VerityWidgetHelper.updateWidgets(context, appWidgetManager, appWidgetIds, R.layout.widget_verity_medium)
        } catch (e: Throwable) {
            Log.e("VerityWidget", "Medium onUpdate failed", e)
        }
    }
}

class VerityWidgetLargeProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        try {
            VerityWidgetHelper.updateWidgets(context, appWidgetManager, appWidgetIds, R.layout.widget_verity_large)
        } catch (e: Throwable) {
            Log.e("VerityWidget", "Large onUpdate failed", e)
        }
    }
}
