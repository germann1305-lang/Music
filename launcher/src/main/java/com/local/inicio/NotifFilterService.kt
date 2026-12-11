package com.local.inicio

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Filtro de notificaciones: quita de la barra las de las apps elegidas (o de apps
 * bloqueadas en este momento) y las guarda en Inicio para verlas cuando quieras.
 */
class NotifFilterService : NotificationListenerService() {
    override fun onListenerConnected() {
        Detox.init(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        Detox.init(this)
        val pkg = sbn.packageName
        if (pkg == packageName || sbn.isOngoing) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) {
            if (shouldFilter(pkg)) runCatching { cancelNotification(sbn.key) }
            return
        }
        if (!shouldFilter(pkg)) return
        runCatching { cancelNotification(sbn.key) }
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        Detox.addFiltered(FilteredNotif(pkg, title, text, sbn.postTime))
    }

    private fun shouldFilter(pkg: String): Boolean {
        val r = Detox.rule(pkg)
        return r.filterNotifs || (r.blockedUntil > System.currentTimeMillis() && r.strict)
    }
}
