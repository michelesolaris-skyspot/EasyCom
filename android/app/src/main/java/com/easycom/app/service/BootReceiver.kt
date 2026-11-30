package com.easycom.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.easycom.app.EasyComApp
import com.easycom.app.data.AppRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            return
        }

        val pending = goAsync()
        val app = context.applicationContext as EasyComApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.prefs.getCurrent()
                if (settings.role == AppRole.SLAVE && settings.familyId.isNotBlank()) {
                    LocationTrackingService.start(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
