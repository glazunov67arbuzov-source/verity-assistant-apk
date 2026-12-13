package com.verity.assistant

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.ConcurrentHashMap

class VerityNotificationListener : NotificationListenerService() {

    data class ReplyTarget(
        val sender: String,
        val appName: String,
        val action: Notification.Action,
        val remoteInput: RemoteInput,
        val timestamp: Long
    )

    companion object {
        @Volatile
        var instance: VerityNotificationListener? = null

        const val ACTION_INCOMING_MSG = "com.verity.assistant.INCOMING_MSG"

        private val recentReplies = ConcurrentHashMap<String, ReplyTarget>()

        @Volatile
        var lastSenderKey: String? = null

        fun ensureRebind(ctx: Context) {
            try {
                val enabled = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
                if (enabled && instance == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    requestRebind(ComponentName(ctx, VerityNotificationListener::class.java))
                }
            } catch (_: Exception) {}
        }

        fun replyToSender(senderQuery: String, message: String): Boolean {
            val target = findReplyTarget(senderQuery) ?: return false
            return try {
                val intent = Intent()
                val bundle = Bundle().apply {
                    putCharSequence(target.remoteInput.resultKey, message)
                }
                RemoteInput.addResultsToIntent(arrayOf(target.remoteInput), intent, bundle)
                target.action.actionIntent.send(instance ?: return false, 0, intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        private fun findReplyTarget(query: String): ReplyTarget? {
            val q = query.trim().lowercase()
            if (q.isEmpty()) {
                return lastSenderKey?.let { recentReplies[it] }
            }
            recentReplies[q]?.let { return it }
            val partial = recentReplies.entries.firstOrNull { (k, _) ->
                k.contains(q) || q.contains(k)
            }?.value
            return partial ?: lastSenderKey?.let { recentReplies[it] }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) instance = null
        ensureRebind(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName || pkg == "android" || pkg == "com.android.systemui") return

        val notif = sbn.notification ?: return
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notif.extras ?: return
        val sender = (extras.getCharSequence(Notification.EXTRA_TITLE) ?: "").toString().trim()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = (if (bigText.isNotEmpty()) bigText else extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()).trim()

        if (sender.isEmpty() || text.isEmpty()) return

        val appName = friendlyAppName(pkg, notif.category) ?: return

        var replyAction: Notification.Action? = null
        var replyInput: RemoteInput? = null
        val actions = notif.actions
        if (actions != null) {
            for (act in actions) {
                val inputs = act.remoteInputs
                if (inputs != null && inputs.isNotEmpty()) {
                    replyAction = act
                    replyInput = inputs[0]
                    break
                }
            }
        }

        if (replyAction == null || replyInput == null) return
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().lowercase()
        if (subText.contains("канал") || subText.contains("channel")) return

        val key = sender.lowercase()
        recentReplies[key] = ReplyTarget(sender, appName, replyAction, replyInput, System.currentTimeMillis())
        lastSenderKey = key

        val prefs = getSharedPreferences("verity_prefs", MODE_PRIVATE)
        if (!prefs.getBoolean("notif_read_enabled", true)) return
        if (!FloatingVerityService.isRunning) return

        val hasQuestion = text.contains("?")
        val broadcast = Intent(ACTION_INCOMING_MSG).apply {
            setPackage(packageName)
            putExtra("sender", sender)
            putExtra("app", appName)
            putExtra("text", text)
            putExtra("has_question", hasQuestion)
        }
        sendBroadcast(broadcast)
    }

    private fun friendlyAppName(pkg: String, category: String?): String? {
        val p = pkg.lowercase()
        return when {
            p.contains("telegram") || p.contains("nekox") || p.contains("ayugram") -> "Телеграм"
            p.contains("whatsapp") -> "WhatsApp"
            p.contains("vkontakte") || p.contains("vk.im") -> "VK"
            p.contains("discord") -> "Discord"
            p.contains("viber") -> "Viber"
            p.contains("facebook.orca") -> "Messenger"
            p.contains("securesms") -> "Signal"
            p.contains("snapchat") -> "Snapchat"
            p.contains("instagram") -> "Instagram"
            p.contains("messaging") || p.contains("mms") -> "СМС"
            category == Notification.CATEGORY_MESSAGE -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            else -> null
        }
    }
}
