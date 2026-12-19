package com.example.ioscenter

import android.app.Notification
import android.app.PendingIntent
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

data class NotifItem(
    val key: String,
    val pkg: String,
    val app: String,
    val title: String,
    val text: String,
    val time: Long,
    val icon: Drawable?,
    val intent: PendingIntent?,
    val autoCancel: Boolean,
    val clearable: Boolean
)

/** يقرأ إشعارات الهاتف الحقيقية ويخزّنها ليعرضها مركز الإشعارات. */
class NotifListener : NotificationListenerService() {

    companion object {
        var instance: NotifListener? = null
        var items: List<NotifItem> = emptyList()
        var onChange: (() -> Unit)? = null

        fun cancel(key: String) {
            try {
                instance?.cancelNotification(key)
            } catch (e: Exception) {
            }
        }

        fun cancelAll() {
            try {
                instance?.cancelAllNotifications()
            } catch (e: Exception) {
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())

    override fun onListenerConnected() {
        instance = this
        refresh()
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refresh()
    }

    private fun refresh() {
        val list: Array<StatusBarNotification> = try {
            activeNotifications
        } catch (e: Exception) {
            return
        }
        val pm = packageManager
        val out = ArrayList<NotifItem>()
        for (sbn in list) {
            if (sbn.packageName == packageName) continue
            val n = sbn.notification
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) continue
            val ex = n.extras
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
            val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
            if (title.isEmpty() && text.isEmpty()) continue
            val app = try {
                pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (e: Exception) {
                sbn.packageName
            }
            val icon = try {
                pm.getApplicationIcon(sbn.packageName)
            } catch (e: Exception) {
                null
            }
            out.add(
                NotifItem(
                    key = sbn.key,
                    pkg = sbn.packageName,
                    app = app,
                    title = title,
                    text = text,
                    time = sbn.postTime,
                    icon = icon,
                    intent = n.contentIntent,
                    autoCancel = n.flags and Notification.FLAG_AUTO_CANCEL != 0,
                    clearable = sbn.isClearable
                )
            )
        }
        out.sortByDescending { it.time }
        items = out
        main.post { onChange?.invoke() }
    }
}
