package com.netero.elo.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.firebase.auth.FirebaseAuth
import com.netero.elo.util.Perms

/** Religa o compartilhamento depois que o celular reinicia. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (FirebaseAuth.getInstance().currentUser == null) return
        // Sem "permitir o tempo todo", o Android não deixa iniciar a localização em segundo plano.
        if (!Perms.hasLocation(context) || !Perms.hasBackground(context)) return
        try {
            LocationService.start(context)
        } catch (_: Exception) {
        }
    }
}
