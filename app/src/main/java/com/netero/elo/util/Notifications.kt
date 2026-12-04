package com.netero.elo.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.netero.elo.MainActivity
import com.netero.elo.R
import com.netero.elo.data.CircleEvent

object Notifications {
    const val CH_SERVICE = "elo_servico"
    const val CH_ALERTS = "elo_alertas"
    const val CH_SOS = "elo_sos"
    const val SERVICE_ID = 1

    const val EXTRA_CIRCLE = "circleId"
    const val EXTRA_MEMBER = "memberUid"
    const val EXTRA_LAT = "lat"
    const val EXTRA_LNG = "lng"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "Compartilhamento ativo", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Aviso fixo enquanto o Elo compartilha sua localização"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERTS, "Chegadas e saídas", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Quando alguém chega ou sai de um lugar"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SOS, "SOS", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alertas de emergência do seu círculo"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
        )
    }

    private fun openApp(
        ctx: Context,
        requestCode: Int,
        circleId: String? = null,
        memberUid: String? = null,
        lat: Double = 0.0,
        lng: Double = 0.0
    ): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (circleId != null) putExtra(EXTRA_CIRCLE, circleId)
            if (memberUid != null) putExtra(EXTRA_MEMBER, memberUid)
            putExtra(EXTRA_LAT, lat)
            putExtra(EXTRA_LNG, lng)
        }
        return PendingIntent.getActivity(
            ctx, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun serviceNotification(ctx: Context, text: String): Notification =
        NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Elo")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openApp(ctx, 0))
            .build()

    private fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun showEvent(ctx: Context, event: CircleEvent, circleId: String, circleName: String) {
        if (!canNotify(ctx)) return
        val isSos = event.type == CircleEvent.SOS
        val code = event.id.hashCode()
        val builder = NotificationCompat.Builder(ctx, if (isSos) CH_SOS else CH_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (isSos) "SOS de ${event.name}" else event.text())
            .setContentText(
                if (isSos) "Toque para ver onde ${event.name} está · $circleName"
                else "Círculo $circleName · ${Fmt.time(event.createdAt)}"
            )
            .setAutoCancel(true)
            .setContentIntent(
                // no SOS, o mapa vai direto ao ponto do alerta; nos outros, à pessoa
                if (isSos) openApp(ctx, code, circleId, event.uid, event.lat, event.lng)
                else openApp(ctx, code, circleId, event.uid)
            )
        if (isSos) {
            builder.setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setColor(0xFFD93025.toInt())
        }
        try {
            NotificationManagerCompat.from(ctx).notify(code, builder.build())
        } catch (_: SecurityException) {
        }
    }
}
