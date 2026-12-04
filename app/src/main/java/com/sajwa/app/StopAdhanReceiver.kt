package com.sajwa.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class StopAdhanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val stopIntent = Intent(context, AdhanPlaybackService::class.java).setAction(AdhanPlaybackService.ACTION_STOP)
        try {
            context.startService(stopIntent)
        } catch (_: Exception) {
            context.stopService(Intent(context, AdhanPlaybackService::class.java))
        }
    }
}
