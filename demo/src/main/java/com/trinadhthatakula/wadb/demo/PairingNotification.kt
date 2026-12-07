package com.trinadhthatakula.wadb.demo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent

internal class PairingNotification(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannels(listOf(
            NotificationChannel(STATUS, context.getString(R.string.status_channel), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(PROMPT, context.getString(R.string.prompt_channel), NotificationManager.IMPORTANCE_HIGH),
        ))
    }

    fun status(message: Int, ongoing: Boolean): Notification {
        val builder = builder(STATUS, message)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (ongoing) {
            val stop = PendingIntent.getService(context, 0, PairingService.intent(context, PairingService.STOP),
                PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(Notification.Action.Builder(null, context.getString(android.R.string.cancel), stop).build())
        }
        return builder.build()
    }

    fun showPrompt(port: Int, message: Int = R.string.enter_code) {
        val title = context.getString(R.string.reply_action)
        val intent = PairingService.intent(context, PairingService.SUBMIT).putExtra(PairingService.PORT, port)
        val pending = PendingIntent.getService(context, port, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
        val action = Notification.Action.Builder(null, title, pending)
            .addRemoteInput(RemoteInput.Builder(PairingService.CODE).setLabel(title).build())
            .setAllowGeneratedReplies(false)
            .build()
        manager.notify(PROMPT_ID, builder(PROMPT, message).addAction(action).build())
    }

    fun clearPrompt() = manager.cancel(PROMPT_ID)
    fun showResult(message: Int) = manager.notify(STATUS_ID, status(message, false))

    private fun builder(channel: String, message: Int): Notification.Builder {
        val open = PendingIntent.getActivity(context, 0, Intent(context, PairingActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(message))
            .setStyle(Notification.BigTextStyle().bigText(context.getString(message)))
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
    }

    companion object {
        const val STATUS_ID = 1
        private const val PROMPT_ID = 2
        private const val STATUS = "pairing_status"
        private const val PROMPT = "pairing_code_prompt"
    }
}
