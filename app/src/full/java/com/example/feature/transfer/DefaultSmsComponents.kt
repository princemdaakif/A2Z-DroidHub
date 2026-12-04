package com.example.feature.transfer

import android.app.Activity
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.IBinder

/**
 * Minimum Android Default-SMS components required exclusively so the user can temporarily set
 * A2Z DroidHub as the default SMS app during Phone Clone SMS/MMS restoration, then switch back.
 */
class CloneSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Only active temporarily during Phone Clone SMS restore
    }
}

class CloneMmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Only active temporarily during Phone Clone MMS restore
    }
}

class CloneRespondViaMessageService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}

class CloneSmsComposeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }
}
