package com.sajwa.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class StopAdhanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val stopIntent = Intent(context, AdhanPlaybackService::class.java).setAction(AdhanPlaybackService.ACTION_STOP)
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(stopIntent) else context.startService(stopIntent)
        } catch (_: Exception) {
            context.stopService(Intent(context, AdhanPlaybackService::class.java))
        }
    }
}
