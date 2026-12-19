package com.shahsara.segaclub

import android.app.Application
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONObject

class ClubPushApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseMessaging.getInstance().token.addOnSuccessListener { ClubAlerts.tokenChanged(this, it) }
    }
}

class ClubPushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) = ClubAlerts.tokenChanged(this, token)
    override fun onMessageReceived(message: RemoteMessage) {
        ClubAlerts.show(this, JSONObject(message.data))
    }
}
