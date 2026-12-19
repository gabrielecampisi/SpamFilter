package com.spamfilter.app.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.spamfilter.app.App
import com.spamfilter.app.R
import com.spamfilter.app.ui.MainActivity

/** Notifica quando il download del database offline CallFilter non riesce. */
object OfflineDbNotifier {
    private const val NOTIF_ID = 0x0FF0

    fun notifyUpdateFailed(context: Context, error: String?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val title = context.getString(R.string.ui_notifica_db_callfilter_titolo)
        val text = if (error.isNullOrBlank()) {
            context.getString(R.string.ui_notifica_db_callfilter_testo)
        } else {
            context.getString(R.string.ui_notifica_db_callfilter_testo_errore, error)
        }
        val pi = PendingIntent.getActivity(
            context,
            0x0FF0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_SECTION, 2),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, App.CHANNEL_DB_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setColor(0xFFDC2626.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
    }
}
